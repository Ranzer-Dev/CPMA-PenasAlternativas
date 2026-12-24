import { beforeEach, describe, expect, it, vi } from 'vitest';
import {
  api,
  ApiError,
  carregarSessaoAdmin,
  comNovasTentativas,
  extrairBase64Puro,
  normalizarFotoBase64,
  obterTokenJwt,
  salvarSessaoAdmin,
  setOnUnauthorizedHandler,
} from './api';

const BASE = 'http://127.0.0.1:8080/api/v1';
const ADMIN = { adminId: 1, nome: 'Delegado', cpf: '52998224725', nivelPermissao: 1, token: 'jwt-admin' };

function resposta(status: number, corpo?: unknown, tipo = 'application/json') {
  return new Response(corpo === undefined ? null : typeof corpo === 'string' ? corpo : JSON.stringify(corpo), {
    status,
    headers: { 'content-type': tipo },
  });
}

function fetchRespondendo(r: () => Response) {
  const fn = vi.fn(async (_url: string, _init: RequestInit) => r());
  vi.stubGlobal('fetch', fn);
  return fn;
}

const cabecalhos = (fn: ReturnType<typeof fetchRespondendo>, i = 0) => fn.mock.calls[i][1].headers as Record<string, string>;

beforeEach(() => {
  localStorage.clear();
  setOnUnauthorizedHandler(null);
});

describe('sessao do administrador', () => {
  it('salva, carrega e devolve o token', () => {
    salvarSessaoAdmin(ADMIN);
    expect(carregarSessaoAdmin()).toEqual(ADMIN);
    expect(obterTokenJwt()).toBe('jwt-admin');
  });

  it('sessao sem token, sem adminId ou ilegivel e descartada', () => {
    localStorage.setItem('cpma_admin_session', JSON.stringify({ ...ADMIN, token: '' }));
    expect(carregarSessaoAdmin()).toBeNull();
    expect(localStorage.getItem('cpma_admin_session')).toBeNull();
    // B98 (L09-10): o caso sem adminId nao era exercitado
    const { adminId: _semId, ...semAdminId } = ADMIN;
    localStorage.setItem('cpma_admin_session', JSON.stringify(semAdminId));
    expect(carregarSessaoAdmin()).toBeNull();
    expect(localStorage.getItem('cpma_admin_session')).toBeNull();
    localStorage.setItem('cpma_admin_session', '{quebrado');
    expect(carregarSessaoAdmin()).toBeNull();
  });

  it('sem a chave do token usa o token da sessao', () => {
    localStorage.setItem('cpma_admin_session', JSON.stringify(ADMIN));
    expect(obterTokenJwt()).toBe('jwt-admin');
  });
});

describe('fotos', () => {
  it('normaliza para data URI e extrai o base64 puro', () => {
    expect(normalizarFotoBase64(' abc ')).toBe('data:image/jpeg;base64,abc');
    expect(normalizarFotoBase64('data:image/png;base64,abc')).toBe('data:image/png;base64,abc');
    expect(normalizarFotoBase64('  ')).toBeUndefined();
    expect(extrairBase64Puro('data:image/png;base64,abc')).toBe('abc');
    expect(extrairBase64Puro('abc')).toBe('abc');
    expect(extrairBase64Puro(null)).toBeUndefined();
    expect(extrairBase64Puro('a,b')).toBe('a,b');
    expect(extrairBase64Puro('data:image/png')).toBe('data:image/png');
    expect(extrairBase64Puro('data:image/png;base64,')).toBe('');
  });
});

describe('requisicoes', () => {
  it('GET com token, sem corpo e sem Content-Type', async () => {
    salvarSessaoAdmin(ADMIN);
    const fn = fetchRespondendo(() => resposta(200, [{ id: 1 }]));
    expect(await api.get('/usuarios')).toEqual([{ id: 1 }]);
    expect(fn.mock.calls[0][0]).toBe(`${BASE}/usuarios`);
    expect(cabecalhos(fn)).toEqual({ Accept: 'application/json', Authorization: 'Bearer jwt-admin' });
    expect(fn.mock.calls[0][1].body).toBeUndefined();
  });

  it('POST serializa o corpo em JSON; caminho sem barra ganha barra', async () => {
    const fn = fetchRespondendo(() => resposta(201, { ok: true }));
    await api.post('penas', { horasTotais: 120 });
    expect(fn.mock.calls[0][0]).toBe(`${BASE}/penas`);
    expect(fn.mock.calls[0][1].method).toBe('POST');
    expect(fn.mock.calls[0][1].body).toBe('{"horasTotais":120}');
    expect(cabecalhos(fn)['Content-Type']).toBe('application/json');
    expect(cabecalhos(fn).Authorization).toBeUndefined();
  });

  it('o painel nao manda a chave do totem: a identificacao vale pelo login (B47)', async () => {
    const fn = fetchRespondendo(() => resposta(200, {}));
    await api.post('/totem/reconhecer', {});
    expect(cabecalhos(fn)['X-Totem-Terminal-Key']).toBeUndefined();
    await api.get('/totem/status');
    expect(cabecalhos(fn, 1)['X-Totem-Terminal-Key']).toBeUndefined();
  });

  it('corpo sem content-type que e JSON e lido como JSON', async () => {
    fetchRespondendo(() => new Response(new TextEncoder().encode('{"ok":true}'), { status: 200 }));
    expect(await api.get('/x')).toEqual({ ok: true });
  });

  it('sem prazo informado a requisicao espera 15 s', async () => {
    vi.useFakeTimers();
    vi.stubGlobal('fetch', vi.fn((_url: string, init: RequestInit) => new Promise((_ok, falha) => {
      init.signal!.addEventListener('abort', () => falha(new DOMException('aborted', 'AbortError')));
    })));
    const pedido = api.get('/x').catch((e) => e);
    await vi.advanceTimersByTimeAsync(14999);
    expect(vi.mocked(fetch).mock.calls[0][1].signal!.aborted).toBe(false);
    await vi.advanceTimersByTimeAsync(1);
    expect(await pedido).toMatchObject({ code: 'TIMEOUT_ERROR' });
    vi.useRealTimers();
  });

  it('204 devolve undefined; texto que nao e JSON vira message', async () => {
    fetchRespondendo(() => new Response(null, { status: 204 }));
    expect(await api.delete('/penas/1')).toBeUndefined();
    fetchRespondendo(() => resposta(200, 'ok', 'text/plain'));
    expect(await api.get('/x')).toEqual({ message: 'ok' });
  });
});

describe('erros', () => {
  it('422 do backend vira ApiError com os erros por campo', async () => {
    fetchRespondendo(() => resposta(422, {
      status: 422, code: 'VALIDATION_ERROR', message: 'Dados invalidos',
      errors: [{ field: 'cpf', message: 'CPF invalido' }, { field: 'nome' }, null, { message: 'sem campo' }],
    }));
    const erro = (await api.post('/usuarios', {}).catch((e) => e)) as ApiError;
    expect(erro).toBeInstanceOf(ApiError);
    expect(erro).toMatchObject({ message: 'Dados invalidos', status: 422, code: 'VALIDATION_ERROR' });
    expect(erro.fieldErrors).toEqual({ cpf: 'CPF invalido' });
  });

  it('401 fora de /auth limpa a sessao e chama o aviso de sessao expirada', async () => {
    salvarSessaoAdmin(ADMIN);
    const aviso = vi.fn();
    setOnUnauthorizedHandler(aviso);
    fetchRespondendo(() => resposta(401, {}));
    await expect(api.get('/usuarios')).rejects.toMatchObject({ status: 401, code: 'UNAUTHORIZED' });
    expect(aviso).toHaveBeenCalledTimes(1);
    expect(carregarSessaoAdmin()).toBeNull();
  });

  it('401 atrasado de um pedido feito com o token anterior nao derruba a sessao nova (B93)', async () => {
    salvarSessaoAdmin(ADMIN);
    const aviso = vi.fn();
    setOnUnauthorizedHandler(aviso);
    let responder!: () => void;
    vi.stubGlobal('fetch', vi.fn(() => new Promise<Response>((ok) => { responder = () => ok(resposta(401, { message: 'expirado' })); })));
    const pendente = api.get('/usuarios').catch((e) => e);
    // o delegado sai e entra de novo enquanto o pedido antigo ainda esta no ar
    salvarSessaoAdmin({ ...ADMIN, token: 'jwt-novo' });
    responder();
    expect(await pendente).toMatchObject({ status: 401 });
    expect(obterTokenJwt()).toBe('jwt-novo');
    expect(carregarSessaoAdmin()).not.toBeNull();
    expect(aviso).not.toHaveBeenCalled();
  });

  it('401 de um pedido sem token, quando alguem entrou no meio, tambem nao derruba quem entrou (B93)', async () => {
    const aviso = vi.fn();
    setOnUnauthorizedHandler(aviso);
    let responder!: () => void;
    vi.stubGlobal('fetch', vi.fn(() => new Promise<Response>((ok) => { responder = () => ok(resposta(401, {})); })));
    const pendente = api.get('/usuarios').catch((e) => e);
    salvarSessaoAdmin(ADMIN);
    responder();
    await pendente;
    expect(obterTokenJwt()).toBe('jwt-admin');
    expect(aviso).not.toHaveBeenCalled();
  });

  it('401 sem aviso registrado ainda limpa a sessao', async () => {
    salvarSessaoAdmin(ADMIN);
    fetchRespondendo(() => resposta(401, {}));
    await expect(api.get('/usuarios')).rejects.toMatchObject({ status: 401, code: 'UNAUTHORIZED' });
    expect(carregarSessaoAdmin()).toBeNull();
  });

  it.each([
    [{ mensagem: 'Pena nao encontrada' }, 'Pena nao encontrada'],
    [{ error: 'Not Found' }, 'Not Found'],
    [{ message: 'a', mensagem: 'b' }, 'a'],
  ])('mensagem do erro vem de message, mensagem ou error: %j', async (corpo, msg) => {
    fetchRespondendo(() => resposta(404, corpo));
    await expect(api.get('/x')).rejects.toMatchObject({ message: msg, status: 404 });
  });

  it('401 no login nao derruba a sessao', async () => {
    salvarSessaoAdmin(ADMIN);
    const aviso = vi.fn();
    setOnUnauthorizedHandler(aviso);
    fetchRespondendo(() => resposta(401, { message: 'Credenciais invalidas', code: 'INVALID_CREDENTIALS' }));
    await expect(api.post('/auth/login', {})).rejects.toMatchObject({ message: 'Credenciais invalidas' });
    expect(aviso).not.toHaveBeenCalled();
    expect(carregarSessaoAdmin()).toEqual(ADMIN);
  });

  it('HTTP sem mensagem usa o texto padrao', async () => {
    fetchRespondendo(() => resposta(500, null));
    await expect(api.get('/x')).rejects.toMatchObject({ message: 'Erro HTTP 500 ao comunicar com o servidor.', code: 'API_ERROR' });
  });

  it('sem rede e tempo esgotado', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => { throw new TypeError('Failed to fetch'); }));
    await expect(api.get('/x')).rejects.toMatchObject({ status: 0, code: 'NETWORK_ERROR' });
    vi.stubGlobal('fetch', vi.fn(async () => { throw undefined; }));
    await expect(api.get('/x')).rejects.toMatchObject({ status: 0, code: 'NETWORK_ERROR' });
    vi.stubGlobal('fetch', vi.fn(async () => { throw new DOMException('aborted', 'AbortError'); }));
    await expect(api.get('/x')).rejects.toMatchObject({ status: 0, code: 'TIMEOUT_ERROR' });
  });
});

describe('URL do backend', () => {
  it('usa a URL salva sem barra no fim', async () => {
    vi.resetModules();
    localStorage.setItem('cpma_api_url', ' http://10.0.0.2:8080/api/v1/ ');
    const modulo = await import('./api');
    expect(modulo.getApiBaseUrlSync()).toBe('http://10.0.0.2:8080/api/v1');
  });

  it('no Electron, a URL vem da configuracao do app', async () => {
    vi.resetModules();
    window.electronAPI = { getApiBaseUrl: async () => 'http://192.168.0.10:8080/api/v1//' };
    const modulo = await import('./api');
    expect(await modulo.initApiBaseUrl()).toBe('http://192.168.0.10:8080/api/v1');
    delete window.electronAPI;
  });

  it('fora do Electron, ou sem getApiBaseUrl, usa a URL padrao', async () => {
    vi.resetModules();
    expect(await (await import('./api')).initApiBaseUrl()).toBe(BASE);
    vi.resetModules();
    window.electronAPI = {} as any;
    expect(await (await import('./api')).initApiBaseUrl()).toBe(BASE);
    delete window.electronAPI;
  });

  it('Electron sem URL ou com erro cai na URL padrao', async () => {
    vi.resetModules();
    window.electronAPI = { getApiBaseUrl: async () => { throw new Error('ipc'); } };
    expect(await (await import('./api')).initApiBaseUrl()).toBe(BASE);
    vi.resetModules();
    window.electronAPI = { getApiBaseUrl: async () => '  ' };
    expect(await (await import('./api')).initApiBaseUrl()).toBe(BASE);
    delete window.electronAPI;
  });
});

describe('comNovasTentativas', () => {
  const falha = (status: number) => new ApiError('x', status);

  it.each([0, 500, 503])('repete quando a falha e passageira (status %s)', async (status) => {
    const pedido = vi.fn().mockRejectedValueOnce(falha(status)).mockRejectedValueOnce(falha(status)).mockResolvedValue('ok');
    expect(await comNovasTentativas(pedido, undefined, [0, 0])).toBe('ok');
    expect(pedido).toHaveBeenCalledTimes(3);
  });

  it('desiste depois da ultima tentativa', async () => {
    const pedido = vi.fn().mockRejectedValue(falha(0));
    await expect(comNovasTentativas(pedido, undefined, [0, 0])).rejects.toThrow('x');
    expect(pedido).toHaveBeenCalledTimes(3);
  });

  it('nao repete recusa do servidor nem pedido cancelado', async () => {
    const recusado = vi.fn().mockRejectedValue(falha(422));
    await expect(comNovasTentativas(recusado, undefined, [0])).rejects.toThrow('x');
    expect(recusado).toHaveBeenCalledTimes(1);

    const cancelado = vi.fn().mockRejectedValue(falha(0));
    await expect(comNovasTentativas(cancelado, () => true, [0])).rejects.toThrow('x');
    expect(cancelado).toHaveBeenCalledTimes(1);
  });

  it('a tela que sai durante a espera nao recebe nova tentativa (B98, L09-11)', async () => {
    let saiu = false;
    const pedido = vi.fn().mockRejectedValue(falha(0));
    setTimeout(() => { saiu = true; }, 5);
    await expect(comNovasTentativas(pedido, () => saiu, [30])).rejects.toThrow('x');
    expect(pedido).toHaveBeenCalledTimes(1);
  });
});
