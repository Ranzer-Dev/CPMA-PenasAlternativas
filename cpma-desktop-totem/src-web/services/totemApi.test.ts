import { afterEach, describe, expect, it, vi } from 'vitest';
import prontuario from '@contracts/prontuario-apenado.json';
import { getTotemApiBaseUrl, normalizarFotoBase64, saveTotemConfig, totemApi, TotemApiError } from './totemApi';

const BASE = 'http://127.0.0.1:8080/api/v1';
const CHAVE = 'CPMA-TOTEM-KIOSK-TERMINAL-01-SP-GOV-AUTH-2026';

function resposta(status: number, corpo?: unknown, tipo = 'application/json') {
  return new Response(corpo === undefined ? null : typeof corpo === 'string' ? corpo : JSON.stringify(corpo), {
    status,
    headers: { 'content-type': tipo },
  });
}

function fetchFalso(rotas: Record<string, () => Response>) {
  const chamadas: Array<{ url: string; init: RequestInit }> = [];
  const fn = vi.fn(async (url: string, init: RequestInit) => {
    chamadas.push({ url, init });
    const rota = Object.keys(rotas).find((r) => url === BASE + r);
    if (!rota) return resposta(404, { message: `sem rota ${url}` });
    return rotas[rota]();
  });
  vi.stubGlobal('fetch', fn);
  return chamadas;
}

afterEach(() => vi.useRealTimers());

describe('configuracao', () => {
  it('monta a URL base com IP e porta', () => {
    expect(getTotemApiBaseUrl()).toBe(BASE);
    expect(getTotemApiBaseUrl({ serverIp: ' 10.0.0.5 ', serverPort: 9090 })).toBe('http://10.0.0.5:9090/api/v1');
    expect(getTotemApiBaseUrl({ serverIp: '' })).toBe(BASE);
  });

  it('chave legada ou vazia vira a chave oficial', async () => {
    expect((await saveTotemConfig({ terminalKey: 'CPMA-TOTEM-TERMINAL-SECRET-2026-KEY' })).terminalKey).toBe(CHAVE);
    expect((await saveTotemConfig({ terminalKey: '  ' })).terminalKey).toBe(CHAVE);
    expect(JSON.parse(localStorage.getItem('cpma_totem_config_v1')!).terminalKey).toBe(CHAVE);
  });

  it('foto sem prefixo ganha o data URI de JPEG', () => {
    expect(normalizarFotoBase64('abc')).toBe('data:image/jpeg;base64,abc');
    expect(normalizarFotoBase64('data:image/png;base64,abc')).toBe('data:image/png;base64,abc');
    expect(normalizarFotoBase64(null)).toBeUndefined();
  });
});

describe('etapas do 2FA', () => {
  it('etapa 1 envia o codigo sem espacos e o terminal, com a chave do terminal', async () => {
    const chamadas = fetchFalso({ '/totem/etapa1/validar-codigo': () => resposta(200, { sucesso: true, usuarioId: 1, mensagem: 'Codigo valido' }) });
    await totemApi.validarCodigoEtapa1(' 123456 ');
    expect(chamadas[0].init.method).toBe('POST');
    expect(JSON.parse(chamadas[0].init.body as string)).toEqual({ codigo: '123456', terminalId: 'TOTEM-DELEGACIA-01' });
    expect((chamadas[0].init.headers as Record<string, string>)['X-Totem-Terminal-Key']).toBe(CHAVE);
    expect((chamadas[0].init.headers as Record<string, string>).Authorization).toBeUndefined();
  });

  it('etapa 2 envia codigo, foto e terminal, e nao escolhe o limiar do rosto', async () => {
    const chamadas = fetchFalso({ '/totem/etapa2/validar-biometria': () => resposta(200, { sucesso: true }) });
    await totemApi.validarBiometriaEtapa2('123456', 'Zm90bw==');
    expect(JSON.parse(chamadas[0].init.body as string)).toEqual({
      codigo: '123456', fotoCapturadaBase64: 'Zm90bw==', terminalId: 'TOTEM-DELEGACIA-01',
    });
  });
});

describe('erros', () => {
  it('HTTP com corpo JSON vira TotemApiError com a mensagem e o codigo do backend', async () => {
    fetchFalso({ '/totem/status': () => resposta(403, { message: 'Terminal nao autorizado', code: 'UNAUTHORIZED_TERMINAL' }) });
    await expect(totemApi.verificarStatusServidor()).rejects.toMatchObject({
      name: 'TotemApiError', message: 'Terminal nao autorizado', status: 403, errorCode: 'UNAUTHORIZED_TERMINAL',
    });
  });

  it('HTTP sem mensagem usa o texto padrao', async () => {
    fetchFalso({ '/totem/status': () => resposta(500, 'falhou', 'text/plain') });
    await expect(totemApi.verificarStatusServidor()).rejects.toMatchObject({
      message: 'Erro HTTP 500 ao comunicar com o servidor da Delegacia.', status: 500,
    });
  });

  it('sem rede vira NETWORK_OFFLINE', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => { throw new TypeError('Failed to fetch'); }));
    await expect(totemApi.verificarStatusServidor()).rejects.toMatchObject({ status: 0, errorCode: 'NETWORK_OFFLINE' });
  });

  it('AbortError do fetch vira NETWORK_TIMEOUT', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => { throw new DOMException('aborted', 'AbortError'); }));
    const erro = await totemApi.verificarStatusServidor().catch((e) => e);
    expect(erro).toBeInstanceOf(TotemApiError);
    expect(erro.errorCode).toBe('NETWORK_TIMEOUT');
    expect(erro.status).toBe(0);
  });

  it.each([
    [{ motivo: 'Codigo expirado' }, 'Codigo expirado'],
    [{ mensagem: 'Pena encerrada' }, 'Pena encerrada'],
    [{ error: 'Forbidden' }, 'Forbidden'],
    [{ message: 'a', motivo: 'b' }, 'a'],
  ])('mensagem de erro vem de message, motivo, mensagem ou error: %j', async (corpo, msg) => {
    fetchFalso({ '/totem/status': () => resposta(400, { ...corpo, errorCode: 'X' }) });
    await expect(totemApi.verificarStatusServidor()).rejects.toMatchObject({ message: msg, errorCode: 'X' });
  });

  it('JSON invalido no erro usa o texto padrao', async () => {
    fetchFalso({ '/totem/status': () => resposta(500, '{quebrado') });
    await expect(totemApi.verificarStatusServidor()).rejects.toMatchObject({
      message: 'Erro HTTP 500 ao comunicar com o servidor da Delegacia.', status: 500,
    });
  });

  it('falha sem objeto de erro tambem vira NETWORK_OFFLINE', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => { throw undefined; }));
    await expect(totemApi.verificarStatusServidor()).rejects.toMatchObject({ status: 0, errorCode: 'NETWORK_OFFLINE' });
  });

  // B98 (L11-14): cada prazo e provado pelo temporizador, nao por um AbortError lancado direto
  it.each([
    ['etapa 1 (sem prazo informado)', () => totemApi.validarCodigoEtapa1('123456'), 12000],
    ['status do servidor', () => totemApi.verificarStatusServidor(), 3500],
    ['chave do terminal', () => totemApi.verificarTerminal(), 3500],
    ['etapa 2', () => totemApi.validarBiometriaEtapa2('123456', 'QUJD'), 20000],
  ] as const)('%s espera %i ms e entao e NETWORK_TIMEOUT', async (_nome, chamar, prazo) => {
    vi.useFakeTimers();
    vi.stubGlobal('fetch', vi.fn((_url: string, init: RequestInit) => new Promise((_ok, falha) => {
      init.signal!.addEventListener('abort', () => falha(new DOMException('aborted', 'AbortError')));
    })));
    const pedido = (chamar as () => Promise<unknown>)().catch((e) => e);
    await vi.advanceTimersByTimeAsync(prazo - 1);
    expect(vi.mocked(fetch).mock.calls[0][1].signal!.aborted).toBe(false);
    await vi.advanceTimersByTimeAsync(1);
    expect(await pedido).toMatchObject({ status: 0, errorCode: 'NETWORK_TIMEOUT' });
  });

  it('B76: 200 JSON com corpo vazio ou quebrado e erro INVALID_RESPONSE, nao sucesso nulo', async () => {
    fetchFalso({ '/totem/etapa1/validar-codigo': () => new Response('', { status: 200, headers: { 'content-type': 'application/json' } }) });
    await expect(totemApi.validarCodigoEtapa1('123456')).rejects.toMatchObject({ errorCode: 'INVALID_RESPONSE' });
    fetchFalso({ '/totem/etapa1/validar-codigo': () => new Response('{quebr', { status: 200, headers: { 'content-type': 'application/json' } }) });
    await expect(totemApi.validarCodigoEtapa1('123456')).rejects.toMatchObject({ errorCode: 'INVALID_RESPONSE' });
  });

  it('B76: tempo esgotado durante a leitura do corpo e NETWORK_TIMEOUT', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => ({
      status: 200, ok: true,
      headers: new Headers({ 'content-type': 'application/json' }),
      json: async () => { throw new DOMException('aborted', 'AbortError'); },
      text: async () => '',
    })));
    await expect(totemApi.validarCodigoEtapa1('123456')).rejects.toMatchObject({ errorCode: 'NETWORK_TIMEOUT' });
  });

  it('204 devolve undefined', async () => {
    fetchFalso({ '/totem/status': () => new Response(null, { status: 204 }) });
    expect(await totemApi.verificarStatusServidor()).toBeUndefined();
  });
});

describe('prontuario (contracts/prontuario-apenado.json)', () => {
  const rotasDoContrato = () => ({
    '/usuarios/10': () => resposta(200, prontuario.usuario.corpo),
    '/penas/usuario/10': () => resposta(200, prontuario.penas.corpo),
    '/penas/7/resumo': () => resposta(200, prontuario.resumo.corpo),
    '/registros-trabalho/pena/7': () => resposta(200, [...prontuario.registros.corpo].reverse()),
    '/penas/2/resumo': () => resposta(200, { ...prontuario.resumo.corpo, penaId: 2, minutosCumpridos: 3000 }),
    '/registros-trabalho/pena/2': () => resposta(200, []),
  });

  it('busca resumo e registros de cada pena, da mais recente para a mais antiga, sempre com o token da sessao', async () => {
    const chamadas = fetchFalso(rotasDoContrato());
    const p = await totemApi.carregarProntuarioApenado(10, 'jwt-sessao');

    expect(chamadas.map((c) => c.url.replace(BASE, '')).sort()).toEqual(
      ['/penas/2/resumo', '/penas/7/resumo', '/penas/usuario/10', '/registros-trabalho/pena/2', '/registros-trabalho/pena/7', '/usuarios/10']);
    for (const c of chamadas) {
      expect((c.init.headers as Record<string, string>).Authorization).toBe('Bearer jwt-sessao');
    }
    expect(p.penas.map((x) => [x.pena.idPena, x.resumo?.minutosCumpridos])).toEqual([[7, 3150], [2, 3000]]);
    expect(p.penas[0].registros.map((r) => r.idRegistro)).toEqual([31, 30]);
    expect(p.usuario.foto).toBe('data:image/jpeg;base64,aGVsbG8=');
  });

  it('resumo ou registros com erro nao derrubam o prontuario', async () => {
    fetchFalso({
      ...rotasDoContrato(),
      '/penas/7/resumo': () => resposta(403, { message: 'negado' }),
      '/registros-trabalho/pena/7': () => resposta(500, {}),
    });
    const p = await totemApi.carregarProntuarioApenado(10, 'jwt');
    expect(p.penas[0]).toMatchObject({ resumo: null, registros: [], registrosFalharam: true });
    expect(p.penas[1].resumo?.minutosCumpridos).toBe(3000);
    expect(p.penas[1].registrosFalharam).toBe(false);
  });

  it('sem penas nao busca resumo', async () => {
    const chamadas = fetchFalso({ ...rotasDoContrato(), '/penas/usuario/10': () => resposta(200, []) });
    const p = await totemApi.carregarProntuarioApenado(10, 'jwt');
    expect(p.penas).toEqual([]);
    expect(chamadas).toHaveLength(2);
  });

  it('erro no usuario derruba o prontuario', async () => {
    fetchFalso({ ...rotasDoContrato(), '/usuarios/10': () => resposta(403, { message: 'Acesso negado' }) });
    await expect(totemApi.carregarProntuarioApenado(10, 'jwt')).rejects.toMatchObject({ message: 'Acesso negado' });
  });
});

describe('origem da configuracao', () => {
  const carregar = async () => {
    vi.resetModules();
    return import('./totemApi');
  };

  it('sem nada salvo usa o padrao; config corrompida tambem', async () => {
    localStorage.clear();
    expect((await carregar()).getTotemConfig()).toEqual({
      serverIp: '127.0.0.1', serverPort: 8080, terminalId: 'TOTEM-DELEGACIA-01', terminalKey: CHAVE,
    });
    localStorage.setItem('cpma_totem_config_v1', '{quebrado');
    expect((await carregar()).getTotemConfig().serverIp).toBe('127.0.0.1');
  });

  it('config salva no navegador e normalizada', async () => {
    localStorage.setItem('cpma_totem_config_v1', JSON.stringify({ serverIp: ' 10.0.0.9 ', serverPort: '9090', terminalId: '', terminalKey: 'chave-x' }));
    expect((await carregar()).getTotemConfig()).toEqual({
      serverIp: '10.0.0.9', serverPort: 9090, terminalId: 'TOTEM-DELEGACIA-01', terminalKey: 'chave-x',
    });
    localStorage.clear();
  });

  it('no Electron, o arquivo do app prevalece e e copiado para o navegador; sem chave vale a oficial', async () => {
    localStorage.setItem('cpma_totem_config_v1', JSON.stringify({ serverIp: '10.0.0.9', terminalKey: 'chave-do-navegador' }));
    const modulo = await carregar();
    window.electronAPI = { getConfig: async () => ({ serverIp: '192.168.0.5', serverPort: 8081, terminalId: 'TOTEM-02' }) } as any;
    expect(await modulo.initTotemConfig()).toEqual({
      serverIp: '192.168.0.5', serverPort: 8081, terminalId: 'TOTEM-02', terminalKey: CHAVE,
    });
    expect(JSON.parse(localStorage.getItem('cpma_totem_config_v1')!).serverIp).toBe('192.168.0.5');
    delete window.electronAPI;
    localStorage.clear();
  });

  it('Electron sem IP ou com erro mantem a config do navegador', async () => {
    const modulo = await carregar();
    window.electronAPI = { getConfig: async () => ({ serverIp: '' }) } as any;
    expect((await modulo.initTotemConfig()).serverIp).toBe('127.0.0.1');
    window.electronAPI = { getConfig: async () => { throw new Error('ipc'); } } as any;
    expect((await modulo.initTotemConfig()).serverIp).toBe('127.0.0.1');
    delete window.electronAPI;
  });

  it('salvar: o que o Electron aceita vale aqui tambem; o que ele recusa nao muda nada', async () => {
    const modulo = await carregar();
    const gravado = vi.fn().mockResolvedValueOnce({ ok: true }).mockResolvedValueOnce({ ok: false, motivo: 'Digite o PIN do operador.' });
    window.electronAPI = { saveConfig: gravado } as any;
    await modulo.saveTotemConfig({ serverIp: ' 10.1.1.1 ', terminalId: ' T9 ' });
    expect(gravado).toHaveBeenCalledWith(expect.objectContaining({ serverIp: '10.1.1.1', terminalId: 'T9' }));
    await expect(modulo.saveTotemConfig({ serverIp: '10.9.9.9' })).rejects.toThrow('Digite o PIN do operador.');
    expect(modulo.getTotemConfig().serverIp).toBe('10.1.1.1');
    expect(JSON.parse(localStorage.getItem('cpma_totem_config_v1')!).serverIp).toBe('10.1.1.1');
    delete window.electronAPI;
    localStorage.clear();
  });

  it('porta 0 e terminal vazio voltam ao padrao, nao ao valor anterior', async () => {
    const modulo = await carregar();
    await modulo.saveTotemConfig({ serverPort: 9090, terminalId: 'T9' });
    expect(await modulo.saveTotemConfig({ serverPort: 0, terminalId: '' })).toMatchObject({ serverPort: 8080, terminalId: 'TOTEM-DELEGACIA-01' });
    localStorage.clear();
  });

  it('fora do Electron, ou sem getConfig e saveConfig, funciona como navegador', async () => {
    const modulo = await carregar();
    expect((await modulo.initTotemConfig()).serverIp).toBe('127.0.0.1');
    window.electronAPI = {} as any;
    expect((await modulo.initTotemConfig()).serverIp).toBe('127.0.0.1');
    expect((await modulo.saveTotemConfig({ serverIp: '10.1.1.1' })).serverIp).toBe('10.1.1.1');
    delete window.electronAPI;
    localStorage.clear();
  });

  it('teste de conexao com chave em branco usa a chave oficial, nao a salva', async () => {
    localStorage.setItem('cpma_totem_config_v1', JSON.stringify({ terminalKey: 'chave-x' }));
    const modulo = await carregar();
    const chamadas = fetchFalso({ '/totem/status': () => resposta(200, { online: true }) });
    await modulo.totemApi.verificarStatusServidor({ terminalKey: '' });
    expect((chamadas[0].init.headers as Record<string, string>)['X-Totem-Terminal-Key']).toBe(CHAVE);
    await modulo.totemApi.verificarStatusServidor();
    expect((chamadas[1].init.headers as Record<string, string>)['X-Totem-Terminal-Key']).toBe('chave-x');
    localStorage.clear();
  });
});
