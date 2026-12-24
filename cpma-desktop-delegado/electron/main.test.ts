// @vitest-environment node
import { EventEmitter } from 'node:events';
import { createRequire } from 'node:module';
import { join } from 'node:path';
import { afterEach, describe, expect, it, vi } from 'vitest';

/** Roda o main.cjs de verdade com um 'electron' falso; nada de Electron e aberto. */
const require = createRequire(import.meta.url);
const Module = require('module');
const carregarOriginal = Module._load;

let janela: any;

class BrowserWindow extends EventEmitter {
  opcoes: any;
  abrirJanela: any = null;
  pedirPermissao: any = null;
  conferirPermissao: any = null;
  webContents: any;
  constructor(opcoes: any) {
    super();
    this.opcoes = opcoes;
    this.webContents = Object.assign(new EventEmitter(), {
      setWindowOpenHandler: (f: any) => { this.abrirJanela = f; },
      session: { setPermissionRequestHandler: (f: any) => { this.pedirPermissao = f; }, setPermissionCheckHandler: (f: any) => { this.conferirPermissao = f; } },
      print() {},
    });
    janela = this;
  }
  static getAllWindows() { return [janela]; }
  loadFile() {}
  loadURL() { return Promise.resolve(); }
}

async function abrir(urlDoDev?: string) {
  vi.stubEnv('VITE_DEV_SERVER_URL', urlDoDev);
  janela = null;
  const electron = {
    app: Object.assign(new EventEmitter(), { isPackaged: false, getVersion: () => '1', quit() {}, whenReady: () => Promise.resolve() }),
    BrowserWindow,
    ipcMain: { handle() {}, on() {} },
    Menu: { buildFromTemplate: () => ({}), setApplicationMenu() {} },
    dialog: { showMessageBox() {} },
  };
  Module._load = function (nome: string, ...resto: any[]) {
    return nome === 'electron' ? electron : carregarOriginal.call(this, nome, ...resto);
  };
  const main = join(__dirname, 'main.cjs');
  delete require.cache[main];
  delete require.cache[join(__dirname, 'travas.cjs')];
  require(main);
  await new Promise((r) => setImmediate(r));
}

afterEach(() => {
  Module._load = carregarOriginal;
  vi.unstubAllEnvs();
});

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

describe('travas do Electron no painel (B78)', () => {
  it('tela isolada, sem janela nova e sem navegar para fora', async () => {
    await abrir();
    expect(janela.opcoes.webPreferences).toMatchObject({ sandbox: true, contextIsolation: true, nodeIntegration: false });
    expect(janela.abrirJanela({ url: 'https://exemplo.invalid' })).toEqual({ action: 'deny' });
    expect(navegar('https://exemplo.invalid/')).toBe(false);
    expect(navegar('file:///opt/cpma/dist/index.html')).toBe(true);
    expect(navegar('nao e um endereco')).toBe(false);
  });

  it('em desenvolvimento, a origem do Vite tambem vale', async () => {
    await abrir('http://localhost:3000/');
    expect(navegar('http://localhost:3000/x')).toBe(true);
    expect(navegar('http://localhost:3001/')).toBe(false);
  });

  it('de permissao, so a camera, sem microfone', async () => {
    await abrir();
    expect(pedir('media', { mediaTypes: ['video'] })).toBe(true);
    expect(pedir('media', { mediaTypes: ['audio'] })).toBe(false);
    expect(pedir('geolocation')).toBe(false);
    expect(janela.conferirPermissao(janela.webContents, 'notifications')).toBe(false);
  });
});
