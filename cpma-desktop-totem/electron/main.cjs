const { app, BrowserWindow, ipcMain, Menu, globalShortcut } = require('electron');
const path = require('path');
const fs = require('fs');
const http = require('http');
const net = require('net');
const os = require('os');
const { spawn, exec } = require('child_process');
const { criarOperador } = require('./operador.cjs');
const { aplicarTravas, origensDoDev } = require('./travas.cjs');

let mainWindow = null;
let pythonProcess = null;
let encerrando = false;
let operador = null;

const EM_QUIOSQUE = process.env.CPMA_KIOSK !== 'false';
const SEM_PERMISSAO = { ok: false, motivo: 'Digite o PIN do operador.' };

const DEFAULT_CONFIG = {
  serverIp: process.env.CPMA_SERVER_IP || '127.0.0.1',
  serverPort: Number(process.env.CPMA_SERVER_PORT || 8080),
  terminalId: process.env.CPMA_TERMINAL_ID || 'TOTEM-DELEGACIA-01',
  terminalKey: process.env.CPMA_TERMINAL_KEY || 'CPMA-TOTEM-KIOSK-TERMINAL-01-SP-GOV-AUTH-2026',
};

function getConfigFilePath() {
  return path.join(app.getPath('userData'), 'totem-config.json');
}

function readServerIpFallbackFile() {
  const candidates = [
    path.join(process.cwd(), 'cpma-server-ip.txt'),
    path.join(process.cwd(), '../cpma-server-ip.txt'),
    path.join(__dirname, '../../cpma-server-ip.txt'),
  ];
  for (const file of candidates) {
    try {
      if (fs.existsSync(file)) {
        const content = fs.readFileSync(file, 'utf8').trim();
        if (content) return content;
      }
    } catch {
      // ignora erro de leitura
    }
  }
  return null;
}

/** Endereco passado pelo script (start_totem): CPMA_API_URL ou CPMA_SERVER_IP/CPMA_SERVER_PORT. */
function enderecoDoAmbiente() {
  const endereco = {};
  if (process.env.CPMA_SERVER_IP) endereco.serverIp = process.env.CPMA_SERVER_IP.trim();
  if (process.env.CPMA_SERVER_PORT) endereco.serverPort = Number(process.env.CPMA_SERVER_PORT);
  // Se CPMA_API_URL foi passado no ambiente (ex.: http://127.0.0.1:8080/api/v1), extrai host e porta
  if (process.env.CPMA_API_URL) {
    try {
      const parsed = new URL(process.env.CPMA_API_URL);
      if (parsed.hostname) endereco.serverIp = parsed.hostname;
      if (parsed.port) endereco.serverPort = Number(parsed.port);
    } catch {
      // ignora URL inválida
    }
  }
  return endereco;
}

function loadTotemConfig() {
  let config = { ...DEFAULT_CONFIG };

  const fallbackIp = readServerIpFallbackFile();
  if (fallbackIp) {
    config.serverIp = fallbackIp;
  }

  try {
    const configPath = getConfigFilePath();
    if (fs.existsSync(configPath)) {
      const saved = JSON.parse(fs.readFileSync(configPath, 'utf8'));
      config = {
        ...config,
        ...saved,
      };
    }
  } catch (err) {
    console.warn('[Totem Config] Aviso ao ler totem-config.json:', err.message);
  }

  // O endereco que o script acabou de passar vence o IP salvo na tela, que pode ser velho (B52).
  // Sem o script, vale o salvo. A chave e o nome do terminal salvos continuam valendo.
  config = { ...config, ...enderecoDoAmbiente() };

  // O servidor escuta so em 127.0.0.1: o IP de rede deste mesmo PC, salvo por versao antiga, nao responderia.
  if (ipsDestePc().includes(config.serverIp)) {
    config.serverIp = '127.0.0.1';
  }
  return config;
}

function ipsDestePc() {
  return Object.values(os.networkInterfaces()).flatMap((placa) => (placa || []).map((endereco) => endereco.address));
}

function configInvalida({ serverIp, serverPort } = {}) {
  if (serverIp !== 'localhost' && !net.isIPv4(String(serverIp))) return 'IP do servidor inválido.';
  if (!Number.isInteger(serverPort) || serverPort < 1 || serverPort > 65535) return 'Porta inválida.';
  return null;
}

function saveTotemConfig(newConfig) {
  const current = loadTotemConfig();
  const merged = {
    ...current,
    ...(newConfig || {}),
    serverIp: String(newConfig?.serverIp || current.serverIp).trim(),
    serverPort: Number(newConfig?.serverPort || current.serverPort || 8080),
    terminalId: String(newConfig?.terminalId || current.terminalId).trim(),
    terminalKey: String(newConfig?.terminalKey || current.terminalKey).trim(),
  };

  try {
    const configPath = getConfigFilePath();
    fs.writeFileSync(configPath, JSON.stringify(merged, null, 2), 'utf8');
  } catch (err) {
    console.error('[Totem Config] Falha ao salvar totem-config.json:', err.message);
  }

  // Também atualiza cpma-server-ip.txt na raiz se possível
  try {
    const rootIpFile = path.join(__dirname, '../../cpma-server-ip.txt');
    fs.writeFileSync(rootIpFile, merged.serverIp, 'utf8');
  } catch {
    // ignora caso diretório seja somente leitura
  }

  return merged;
}

// Checa se o microserviço facial já está ativo na porta 8001
// Responde uma vez so (B75): sem isso, o prazo que estourava depois do 200 (corpo nunca lido, socket parado)
// chamava callback(false) de novo e subia um segundo servico facial.
function checkFacialServiceRunning(callback) {
  let respondido = false;
  const responder = (ativo) => {
    if (respondido) return;
    respondido = true;
    callback(ativo);
  };
  const req = http.get('http://127.0.0.1:8001/health', (res) => {
    res.resume(); // descarta o corpo e libera o socket
    responder(res.statusCode === 200);
  });
  req.on('error', () => responder(false));
  req.setTimeout(800, () => {
    req.destroy();
    responder(false);
  });
}

// Segredo das rotas /camera/* do servico facial (B79): o servico o grava ao subir; aqui ele so e lido e posto
// no cabecalho, no processo principal, para a tela nunca o ver. Lido a cada pedido: reiniciar o servico sorteia outro.
function arquivoDoSegredoDaCamera() {
  return process.env.CPMA_FACIAL_SEGREDO_ARQUIVO || path.join(os.tmpdir(), 'cpma-segredo-camera.txt');
}

function ehRotaDeCamera(url) {
  try {
    const alvo = new URL(url);
    return alvo.hostname === '127.0.0.1' && alvo.port === '8001' && alvo.pathname.startsWith('/camera/');
  } catch {
    return false;
  }
}

function porSegredoDaCamera(sessao) {
  sessao.webRequest.onBeforeSendHeaders((detalhes, responder) => {
    if (!ehRotaDeCamera(detalhes.url)) return responder({ requestHeaders: detalhes.requestHeaders });
    let segredo = '';
    try {
      segredo = fs.readFileSync(arquivoDoSegredoDaCamera(), 'utf8').trim();
    } catch {
      // servico ainda subindo ou de outra instalacao: vai sem, e ele responde 403
    }
    responder({ requestHeaders: segredo ? { ...detalhes.requestHeaders, 'X-CPMA-Camera': segredo } : detalhes.requestHeaders });
  });
}

// Localiza o diretório do cpma-facial-service tanto em desenvolvimento quanto empacotado
function resolveFacialServicePath() {
  const candidates = [
    path.join(process.resourcesPath, 'cpma-facial-service'),
    path.join(__dirname, '../../cpma-facial-service'),
    path.join(__dirname, '../../../cpma-facial-service'),
    path.join(process.cwd(), 'cpma-facial-service'),
    path.join(process.cwd(), '../cpma-facial-service'),
  ];
  for (const dir of candidates) {
    if (fs.existsSync(path.join(dir, 'app/main.py'))) {
      return dir;
    }
  }
  return null;
}

// Inicia o microserviço Python silenciosamente em segundo plano (se disponível na máquina do Totem)
function startPythonFacialService() {
  checkFacialServiceRunning((isAlreadyRunning) => {
    if (isAlreadyRunning) {
      console.log('[Sidecar] cpma-facial-service já está ativo na porta 8001.');
      return;
    }

    const serviceDir = resolveFacialServicePath();
    if (!serviceDir) {
      console.warn('[Sidecar] Diretório de cpma-facial-service não localizado. Usando webcam via WebRTC.');
      return;
    }

    console.log('[Sidecar] Disparando cpma-facial-service a partir de:', serviceDir);
    const mainPy = path.join(serviceDir, 'app/main.py');
    const env = {
      ...process.env,
      PYTHONPATH: serviceDir,
    };

    try {
      pythonProcess = spawn('python', [mainPy], {
        cwd: serviceDir,
        env,
        windowsHide: true,
        stdio: ['ignore', 'pipe', 'pipe'],
      });

      pythonProcess.stdout?.on('data', (chunk) => {
        console.log(`[Python Sidecar]: ${chunk.toString().trim()}`);
      });

      pythonProcess.stderr?.on('data', (chunk) => {
        console.warn(`[Python Sidecar Warning]: ${chunk.toString().trim()}`);
      });

      // Sem Python no PATH o spawn falha por evento, nao por excecao. Sem este
      // tratamento o Electron mostrava uma janela de erro tecnico na abertura, e
      // a webcam do navegador so entrava depois que alguem a fechasse (B43).
      pythonProcess.on('error', (err) => {
        console.error('[Sidecar] Nao foi possivel iniciar o Python. Usando webcam via WebRTC.', err.message);
        pythonProcess = null;
      });

      pythonProcess.on('exit', (code, signal) => {
        console.log(`[Sidecar] Processo Python finalizado com código ${code}, sinal ${signal}`);
        pythonProcess = null;
      });
    } catch (err) {
      console.error('[Sidecar] Erro ao iniciar processo Python:', err);
    }
  });
}

// Encerra o processo Python e libera a webcam e a porta 8001
function stopPythonFacialService() {
  if (pythonProcess && pythonProcess.pid) {
    console.log(`[Sidecar] Encerrando processo Python PID: ${pythonProcess.pid}`);
    if (process.platform === 'win32') {
      exec(`taskkill /pid ${pythonProcess.pid} /f /t`, (err) => {
        if (err) console.warn('[Sidecar] Aviso ao finalizar com taskkill:', err.message);
      });
    } else {
      pythonProcess.kill('SIGKILL');
    }
    pythonProcess = null;
  }
}

function createWindow() {
  mainWindow = new BrowserWindow({
    width: 1280,
    height: 800,
    fullscreen: EM_QUIOSQUE,
    kiosk: EM_QUIOSQUE,
    autoHideMenuBar: true,
    title: 'CPMA Totem - Autoatendimento Biométrico do Apenado',
    icon: path.join(__dirname, '../public/images/logoSP.png'),
    backgroundColor: '#020617',
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      nodeIntegration: false,
      contextIsolation: true,
      sandbox: true, // o preload so usa contextBridge e ipcRenderer (B78)
    },
  });

  const indexPath = path.join(__dirname, '../dist/index.html');
  const devServerUrl = process.env.VITE_DEV_SERVER_URL;
  const isDev = (process.env.NODE_ENV === 'development' || !app.isPackaged) && !!devServerUrl;
  aplicarTravas(mainWindow, { origens: isDev ? origensDoDev(devServerUrl) : [] });
  porSegredoDaCamera(mainWindow.webContents.session);

  mainWindow.webContents.on('did-fail-load', (event, errorCode, errorDescription) => {
    console.error('Falha ao carregar conteúdo da janela do totem:', errorCode, errorDescription);
  });

  // Tela que cai (falta de memoria, GPU) recarrega sozinha: no quiosque nao ha quem aperte F5 (B77).
  // A espera de 1 s evita recarregar sem parar se ela cair de novo logo ao abrir.
  mainWindow.webContents.on('render-process-gone', (_evento, detalhes) => {
    console.error('A tela do totem parou:', detalhes?.reason);
    setTimeout(() => {
      if (!encerrando && mainWindow) mainWindow.webContents.reload();
    }, 1000);
  });

  if (isDev) {
    mainWindow.loadURL(devServerUrl).catch(() => {
      mainWindow.loadFile(indexPath);
    });
  } else {
    mainWindow.loadFile(indexPath);
  }

  // Oculta menu no Totem Kiosk
  Menu.setApplicationMenu(null);

  // Alt+F4 nao fecha o quiosque. O operador fecha pela tela dele; o Windows, ao desligar.
  mainWindow.on('close', (evento) => {
    if (!encerrando && mainWindow.isKiosk()) evento.preventDefault();
  });
  const aoDesligar = () => {
    encerrando = true;
  };
  mainWindow.on('query-session-end', aoDesligar);
  mainWindow.on('session-end', aoDesligar);

  mainWindow.on('closed', () => {
    mainWindow = null;
  });
}

// IPC Handlers
ipcMain.handle('get-app-version', () => app.getVersion());
ipcMain.handle('get-totem-config', () => loadTotemConfig());
ipcMain.handle('save-totem-config', (_event, newConfig) => {
  if (!operador.liberado()) return SEM_PERMISSAO;
  const motivo = configInvalida(newConfig);
  return motivo ? { ok: false, motivo } : { ok: true, config: saveTotemConfig(newConfig) };
});

ipcMain.handle('operador-situacao', () => ({ definido: operador.definido() }));
ipcMain.handle('operador-definir-pin', (_event, pin) => operador.definir(pin));
ipcMain.handle('operador-entrar', (_event, pin) => operador.entrar(pin));
ipcMain.on('operador-sair', () => operador.sair());

ipcMain.on('totem-exit-kiosk', () => {
  if (mainWindow && operador.liberado()) {
    mainWindow.setKiosk(false);
    mainWindow.setFullScreen(false);
  }
});

ipcMain.on('totem-enter-kiosk', () => {
  if (mainWindow) {
    mainWindow.setFullScreen(true);
    mainWindow.setKiosk(true);
  }
});

// No quiosque vai direto para a impressora padrao: a janela de impressao do sistema seria uma saida.
ipcMain.handle('window-print', () => new Promise((resolver) => {
  if (!mainWindow) return resolver({ ok: false });
  mainWindow.webContents.print({ silent: EM_QUIOSQUE, printBackground: true }, (ok, motivo) => resolver({ ok, motivo }));
}));

function encerrar() {
  encerrando = true;
  stopPythonFacialService();
  app.quit();
}

ipcMain.on('app-quit', () => {
  if (operador.liberado()) encerrar();
});

// Um totem por PC (B77): o segundo disputaria a camera, a porta 8001 e o arquivo de configuracao.
const unicaInstancia = app.requestSingleInstanceLock();
if (!unicaInstancia) {
  app.quit();
}
app.on('second-instance', () => {
  if (!mainWindow) return;
  if (mainWindow.isMinimized()) mainWindow.restore();
  mainWindow.focus();
});

// Ciclo de Vida da Aplicação
app.whenReady().then(() => {
  if (!unicaInstancia) return;
  operador = criarOperador({ arquivo: path.join(app.getPath('userData'), 'totem-pin.json') });

  // Inicia o Sidecar Python automaticamente se presente
  startPythonFacialService();

  createWindow();

  // Atalhos so para quem desenvolve. Nao use app.isPackaged: o totem instalado roda por "npm run electron".
  if (process.env.CPMA_ATALHOS_DEV === 'true') {
    globalShortcut.register('CommandOrControl+Shift+Q', encerrar);
    globalShortcut.register('F11', () => mainWindow?.setKiosk(!mainWindow.isKiosk()));
    globalShortcut.register('F12', () => mainWindow?.webContents.toggleDevTools());
  }

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) {
      createWindow();
    }
  });
});

app.on('will-quit', () => {
  stopPythonFacialService();
  globalShortcut.unregisterAll();
});

app.on('window-all-closed', () => {
  stopPythonFacialService();
  if (process.platform !== 'darwin') {
    app.quit();
  }
});
