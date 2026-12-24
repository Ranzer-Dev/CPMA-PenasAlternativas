// @vitest-environment node
import { EventEmitter } from 'node:events';
import { copyFileSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterEach, beforeEach, describe, expect, it, onTestFinished, vi } from 'vitest';

/** Roda o main.cjs de verdade com um 'electron' falso, numa copia em pasta temporaria (ele grava na raiz do projeto). */
const require = createRequire(import.meta.url);
const Module = require('module');
const carregarOriginal = Module._load;
const CONFIG = { serverIp: '10.0.0.5', serverPort: 8080, terminalId: 'T1', terminalKey: 'k' };

let pasta: string;
let janela: any;
let app: any;
let atalhos: string[];
let handlers: Record<string, (...args: any[]) => any>;

let saudeDoSidecar: 'ok' | 'fora' | 'ok-e-depois-tempo' | 'calado' = 'ok';
let corpoDescartado = false;
let outraInstanciaAberta = false;
let processoPython: EventEmitter | null = null;

async function abrir(ambiente: Record<string, string> = {}) {
  for (const nome of ['CPMA_KIOSK', 'CPMA_ATALHOS_DEV', 'CPMA_API_URL', 'CPMA_SERVER_IP']) vi.stubEnv(nome, ambiente[nome]);
  atalhos = [];
  handlers = {};
  janela = null;
  app = Object.assign(new EventEmitter(), {
    isPackaged: false, getPath: () => pasta, getVersion: () => '1', quit: vi.fn(), whenReady: () => Promise.resolve(),
    requestSingleInstanceLock: () => !outraInstanciaAberta,
  });
  class BrowserWindow extends EventEmitter {
    quiosque: boolean;
    opcoes: any;
    abrirJanela: any = null;
    pedirPermissao: any = null;
    conferirPermissao: any = null;
    antesDeEnviar: any = null;
    webContents = Object.assign(new EventEmitter(), {
      print: vi.fn((_o: any, fim: any) => fim(false, 'sem impressora')), reload: vi.fn(),
      setWindowOpenHandler: (f: any) => { this.abrirJanela = f; },
      session: {
        setPermissionRequestHandler: (f: any) => { this.pedirPermissao = f; }, setPermissionCheckHandler: (f: any) => { this.conferirPermissao = f; },
        webRequest: { onBeforeSendHeaders: (f: any) => { this.antesDeEnviar = f; } },
      },
    });
    focus = vi.fn();
    isMinimized() { return false; }
    restore() {}
    constructor(opcoes: any) { super(); this.opcoes = opcoes; this.quiosque = opcoes.kiosk; janela = this; }
    static getAllWindows() { return [janela]; }
    loadFile() {}
    loadURL() { return Promise.resolve(); }
    isKiosk() { return this.quiosque; }
    setKiosk(v: boolean) { this.quiosque = v; }
    setFullScreen() {}
  }
  const registrar = (canal: string, fn: any) => { handlers[canal] = (...args) => fn({}, ...args); };
  const electron = {
    app, BrowserWindow, Menu: { setApplicationMenu() {} }, ipcMain: { handle: registrar, on: registrar },
    globalShortcut: { register: (tecla: string) => atalhos.push(tecla), unregisterAll() {} },
  };
  Module._load = function (nome: string, ...resto: any[]) {
    if (nome === 'electron') return electron;
    if (nome === 'http') return {
      get: (_url: string, fn: any) => {
        let aoEsgotar = () => {};
        const pedido = Object.assign(new EventEmitter(), { setTimeout(_ms: number, f: () => void) { aoEsgotar = f; }, abort() {}, destroy() {} });
        if (saudeDoSidecar === 'fora') setImmediate(() => pedido.emit('error', new Error('ECONNREFUSED')));
        else if (saudeDoSidecar === 'calado') setImmediate(() => aoEsgotar()); // nem responde nem recusa
        else {
          fn({ statusCode: 200, resume() { corpoDescartado = true; } });
          // sem ler o corpo, o socket fica parado e o prazo de 800 ms estoura depois da resposta
          if (saudeDoSidecar === 'ok-e-depois-tempo') setImmediate(() => aoEsgotar());
        }
        return pedido;
      },
    };
    if (nome === 'child_process') return {
      exec() {},
      spawn: () => {
        processoPython = Object.assign(new EventEmitter(), { pid: 99, stdout: null, stderr: null, kill() {} });
        return processoPython;
      },
    };
    if (nome === 'os') return { tmpdir: () => pasta, networkInterfaces: () => ({ eth0: [{ address: '192.168.0.10' }], lo: [{ address: '127.0.0.1' }] }) };
    return carregarOriginal.call(this, nome, ...resto);
  };
  const main = join(pasta, 'totem/electron/main.cjs');
  delete require.cache[main];
  require(main);
  await new Promise((r) => setImmediate(r));
}

/** true se a janela aceitou fechar (Alt+F4, X). */
function fechar(): boolean {
  let aceitou = true;
  janela.emit('close', { preventDefault: () => { aceitou = false; } });
  return aceitou;
}

beforeEach(() => {
  saudeDoSidecar = 'ok';
  corpoDescartado = false;
  outraInstanciaAberta = false;
  processoPython = null;
  pasta = mkdtempSync(join(tmpdir(), 'totem-'));
  mkdirSync(join(pasta, 'totem/electron'), { recursive: true });
  for (const arquivo of ['main.cjs', 'operador.cjs', 'travas.cjs']) copyFileSync(join(__dirname, arquivo), join(pasta, 'totem/electron', arquivo));
  vi.spyOn(console, 'log').mockImplementation(() => {});
});
afterEach(() => {
  Module._load = carregarOriginal;
  vi.unstubAllEnvs();
  vi.useRealTimers();
  rmSync(pasta, { recursive: true, force: true });
});

describe('quiosque', () => {
  it('sem PIN, nada muda a configuracao nem tira do quiosque, mesmo chamando os handlers direto', async () => {
    await abrir();
    expect(handlers['save-totem-config'](CONFIG)).toMatchObject({ ok: false });
    handlers['totem-exit-kiosk']();
    handlers['app-quit']();
    expect(janela.isKiosk()).toBe(true);
    expect(app.quit).not.toHaveBeenCalled();
    expect(fechar()).toBe(false);
    expect(atalhos).toEqual([]);
  });

  it('com o PIN, o operador salva, sai do quiosque e fecha; ao terminar, volta a pedir', async () => {
    await abrir();
    expect(handlers['operador-situacao']()).toEqual({ definido: false });
    expect(handlers['operador-definir-pin']('12345')).toMatchObject({ ok: false });
    expect(handlers['operador-definir-pin']('246810')).toEqual({ ok: true });
    expect(handlers['save-totem-config'](CONFIG)).toMatchObject({ ok: false });

    expect(handlers['operador-entrar']('246810')).toEqual({ ok: true });
    expect(handlers['save-totem-config'](CONFIG)).toMatchObject({ ok: true, config: CONFIG });
    expect(handlers['get-totem-config']()).toMatchObject(CONFIG);
    for (const invalida of [{ serverIp: 'http://mal' }, { serverPort: 0 }, { serverPort: 70000 }]) {
      expect(handlers['save-totem-config']({ ...CONFIG, ...invalida })).toMatchObject({ ok: false });
    }

    handlers['operador-sair']();
    expect(handlers['save-totem-config'](CONFIG)).toMatchObject({ ok: false });

    handlers['operador-entrar']('246810');
    handlers['totem-exit-kiosk']();
    expect(fechar()).toBe(true);
    handlers['totem-enter-kiosk']();
    handlers['app-quit']();
    expect(app.quit).toHaveBeenCalledTimes(1);
    expect(fechar()).toBe(true);
  });

  it('o PIN vale depois de reabrir, fica so o resumo no disco, e so o operador o troca', async () => {
    await abrir();
    handlers['operador-definir-pin']('246810');
    expect(readFileSync(join(pasta, 'totem-pin.json'), 'utf8')).not.toContain('246810');

    await abrir();
    expect(handlers['operador-situacao']()).toEqual({ definido: true });
    expect(handlers['operador-definir-pin']('111111')).toMatchObject({ ok: false });
    handlers['operador-entrar']('246810');
    expect(handlers['operador-definir-pin']('135790')).toEqual({ ok: true });
    expect(handlers['operador-entrar']('246810')).toMatchObject({ ok: false });
    expect(handlers['operador-entrar']('135790')).toEqual({ ok: true });

    writeFileSync(join(pasta, 'totem-pin.json'), 'estragado');
    await abrir();
    expect(handlers['operador-situacao']()).toEqual({ definido: true });
    expect(handlers['operador-definir-pin']('111111')).toMatchObject({ ok: false });
    expect(handlers['operador-entrar']('135790')).toMatchObject({ ok: false });
  });

  it('cinco erros bloqueiam por um minuto; a area liberada fecha em cinco', async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    await abrir();
    handlers['operador-definir-pin']('246810');
    for (let i = 0; i < 5; i++) expect(handlers['operador-entrar']('000000').motivo).toBe('PIN incorreto.');
    expect(handlers['operador-entrar']('246810').motivo).toBe('Muitas tentativas. Aguarde 60 segundos.');
    vi.setSystemTime(Date.now() + 60_000);
    expect(handlers['operador-entrar']('246810')).toEqual({ ok: true });
    vi.setSystemTime(Date.now() + 5 * 60_000);
    expect(handlers['save-totem-config'](CONFIG)).toMatchObject({ ok: false });
  });

  it('imprime direto, sem a janela do sistema, e informa quando falha', async () => {
    await abrir();
    expect(await handlers['window-print']()).toEqual({ ok: false, motivo: 'sem impressora' });
    expect(janela.webContents.print.mock.calls[0][0].silent).toBe(true);
  });

  it('o IP de rede do proprio PC, salvo por versao antiga, vira 127.0.0.1', async () => {
    writeFileSync(join(pasta, 'totem-config.json'), JSON.stringify({ ...CONFIG, serverIp: '192.168.0.10' }));
    await abrir();
    expect(handlers['get-totem-config']().serverIp).toBe('127.0.0.1');
  });

  it('o endereco que o script passa vence o IP salvo na tela; a chave salva continua (B52)', async () => {
    writeFileSync(join(pasta, 'totem-config.json'), JSON.stringify(CONFIG));
    await abrir({ CPMA_SERVER_IP: '127.0.0.1', CPMA_API_URL: 'http://127.0.0.1:8080/api/v1' });
    const config = handlers['get-totem-config']();
    expect([config.serverIp, config.serverPort, config.terminalKey]).toEqual(['127.0.0.1', 8080, 'k']);
  });

  it('aberto sem o script, vale o endereco salvo na tela', async () => {
    writeFileSync(join(pasta, 'totem-config.json'), JSON.stringify(CONFIG));
    await abrir();
    expect(handlers['get-totem-config']().serverIp).toBe('10.0.0.5');
  });

  it('atalhos de desenvolvimento so com a variavel; desligar o Windows fecha a janela', async () => {
    await abrir({ CPMA_ATALHOS_DEV: 'true' });
    expect(atalhos).toHaveLength(3);
    janela.emit('query-session-end');
    expect(fechar()).toBe(true);
  });
});

describe('travas do Electron (B78)', () => {
  const navegar = (url: string) => {
    const evento = { preventDefault: vi.fn() };
    janela.webContents.emit('will-navigate', evento, url);
    return !evento.preventDefault.mock.calls.length;
  };
  const pedir = (permissao: string, detalhes: any = {}) => {
    let resposta: boolean | undefined;
    janela.pedirPermissao(janela.webContents, permissao, (r: boolean) => { resposta = r; }, detalhes);
    return resposta;
  };

  it('tela isolada, sem janela nova e sem navegar para fora', async () => {
    await abrir();
    expect(janela.opcoes.webPreferences).toMatchObject({ sandbox: true, contextIsolation: true, nodeIntegration: false });
    expect(janela.abrirJanela({ url: 'https://exemplo.invalid' })).toEqual({ action: 'deny' });
    expect(navegar('https://exemplo.invalid/pagina')).toBe(false);
    expect(navegar('http://192.168.0.50:3001/')).toBe(false);
    expect(navegar('nao e um endereco')).toBe(false);
    expect(navegar('file:///opt/cpma/dist/index.html')).toBe(true);
  });

  it('em desenvolvimento, a origem do Vite tambem vale', async () => {
    vi.stubEnv('VITE_DEV_SERVER_URL', 'http://localhost:3001/');
    await abrir();
    expect(navegar('http://localhost:3001/outra')).toBe(true);
    expect(navegar('http://localhost:3002/')).toBe(false);
  });

  it('de permissao, so a camera: microfone, local e notificacao sao negados', async () => {
    await abrir();
    expect(pedir('media', { mediaTypes: ['video'] })).toBe(true);
    expect(pedir('media', { mediaTypes: ['video', 'audio'] })).toBe(false);
    expect(pedir('geolocation')).toBe(false);
    expect(pedir('notifications')).toBe(false);
    expect(janela.conferirPermissao(janela.webContents, 'media')).toBe(true);
    expect(janela.conferirPermissao(janela.webContents, 'clipboard-read')).toBe(false);
  });
});

describe('segredo da camera (B79)', () => {
  const cabecalhosEnviados = (url: string) => {
    let enviados: any;
    janela.antesDeEnviar({ url, requestHeaders: { Accept: '*/*' } }, (r: any) => { enviados = r.requestHeaders; });
    return enviados;
  };

  it('poe o segredo do arquivo so nos pedidos as rotas de camera do servico local', async () => {
    writeFileSync(join(pasta, 'cpma-segredo-camera.txt'), 'segredo-sorteado\n');
    await abrir();
    expect(cabecalhosEnviados('http://127.0.0.1:8001/camera/capture')).toEqual({ Accept: '*/*', 'X-CPMA-Camera': 'segredo-sorteado' });
    expect(cabecalhosEnviados('http://127.0.0.1:8001/camera/stream?camera_index=0')).toMatchObject({ 'X-CPMA-Camera': 'segredo-sorteado' });
    expect(cabecalhosEnviados('http://127.0.0.1:8001/health')).toEqual({ Accept: '*/*' });
    expect(cabecalhosEnviados('http://10.0.0.5:8080/api/v1/totem/status')).toEqual({ Accept: '*/*' });
    expect(cabecalhosEnviados('http://outro.invalid:8001/camera/capture')).toEqual({ Accept: '*/*' });
    expect(cabecalhosEnviados('nao e um endereco')).toEqual({ Accept: '*/*' });
  });

  it('le o arquivo a cada pedido (o servico sorteia outro ao reiniciar) e, sem arquivo, nao inventa', async () => {
    await abrir();
    expect(cabecalhosEnviados('http://127.0.0.1:8001/camera/capture')).toEqual({ Accept: '*/*' });
    writeFileSync(join(pasta, 'cpma-segredo-camera.txt'), 'novo');
    expect(cabecalhosEnviados('http://127.0.0.1:8001/camera/capture')).toMatchObject({ 'X-CPMA-Camera': 'novo' });
  });
});

describe('tela que cai e segunda instancia (B77)', () => {
  it('se o processo da tela morrer, a tela recarrega (sem dado da pessoa anterior); fechando, nao', async () => {
    await abrir();
    vi.useFakeTimers({ toFake: ['setTimeout'] });
    vi.spyOn(console, 'error').mockImplementation(() => {});

    janela.webContents.emit('render-process-gone', {}, { reason: 'crashed' });
    vi.advanceTimersByTime(1000);
    expect(janela.webContents.reload).toHaveBeenCalledTimes(1);

    handlers['operador-definir-pin']('246810');
    handlers['operador-entrar']('246810');
    handlers['app-quit']();
    janela.webContents.emit('render-process-gone', {}, { reason: 'killed' });
    vi.advanceTimersByTime(1000);
    expect(janela.webContents.reload).toHaveBeenCalledTimes(1);
  });

  it('com outro totem ja aberto, este sai sem abrir janela nem servico facial', async () => {
    outraInstanciaAberta = true;
    await abrir();
    expect(app.quit).toHaveBeenCalled();
    expect(janela).toBeNull();
    expect(processoPython).toBeNull();
  });

  it('abrir de novo traz a janela que ja existe para a frente', async () => {
    await abrir();
    app.emit('second-instance');
    expect(janela.focus).toHaveBeenCalled();
  });
});

describe('servico facial ja no ar (B75)', () => {
  it('responde uma vez so: o prazo que estoura depois do 200 nao sobe um segundo servico', async () => {
    mkdirSync(join(pasta, 'cpma-facial-service/app'), { recursive: true });
    writeFileSync(join(pasta, 'cpma-facial-service/app/main.py'), '');
    saudeDoSidecar = 'ok-e-depois-tempo';
    await abrir();
    await new Promise((r) => setImmediate(r));
    await new Promise((r) => setImmediate(r));

    expect(processoPython).toBeNull();
    expect(corpoDescartado).toBe(true);
  });

  it('servico que nao responde em 800 ms conta como fora: o totem sobe o seu', async () => {
    mkdirSync(join(pasta, 'cpma-facial-service/app'), { recursive: true });
    writeFileSync(join(pasta, 'cpma-facial-service/app/main.py'), '');
    vi.spyOn(console, 'log').mockImplementation(() => {});
    saudeDoSidecar = 'calado';
    const recursosAntes = (process as any).resourcesPath;
    (process as any).resourcesPath = join(pasta, 'recursos'); // so o Electron define
    onTestFinished(() => { (process as any).resourcesPath = recursosAntes; });
    await abrir();
    await new Promise((r) => setImmediate(r));
    await new Promise((r) => setImmediate(r));

    expect(processoPython).not.toBeNull();
  });
});

describe('sem Python no PC do totem (B43)', () => {
  it('a falha ao iniciar o servico facial e tratada, sem erro solto no processo principal', async () => {
    mkdirSync(join(pasta, 'cpma-facial-service/app'), { recursive: true });
    writeFileSync(join(pasta, 'cpma-facial-service/app/main.py'), '');
    vi.spyOn(console, 'warn').mockImplementation(() => {});
    const erro = vi.spyOn(console, 'error').mockImplementation(() => {});
    saudeDoSidecar = 'fora';
    const recursosAntes = (process as any).resourcesPath;
    (process as any).resourcesPath = join(pasta, 'recursos'); // so o Electron define
    onTestFinished(() => { (process as any).resourcesPath = recursosAntes; });
    await abrir();
    await new Promise((r) => setImmediate(r));
    expect(processoPython).not.toBeNull();

    const semPython = Object.assign(new Error('spawn python ENOENT'), { code: 'ENOENT' });
    expect(() => processoPython!.emit('error', semPython)).not.toThrow();
    expect(erro.mock.calls.flat().join(' ')).toMatch(/Python/);
  });
});
