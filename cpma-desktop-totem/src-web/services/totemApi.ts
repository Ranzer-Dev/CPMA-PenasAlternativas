import {
  TotemConfig,
  TotemStatusResponse,
  ValidarCodigoEtapa1Response,
  ValidarAcessoResponse,
  UsuarioResponse,
  PenaResponse,
  PenaDoProntuario,
  RegistroTrabalhoResponse,
  ResumoCumprimentoResponse,
  ProntuarioApenado,
} from '../types';

const STORAGE_KEY = 'cpma_totem_config_v1';
const OFFICIAL_TERMINAL_KEY = 'CPMA-TOTEM-KIOSK-TERMINAL-01-SP-GOV-AUTH-2026';
const LEGACY_TERMINAL_KEY = 'CPMA-TOTEM-TERMINAL-SECRET-2026-KEY';

const DEFAULT_TOTEM_CONFIG: TotemConfig = {
  serverIp: '127.0.0.1',
  serverPort: 8080,
  terminalId: 'TOTEM-DELEGACIA-01',
  terminalKey: OFFICIAL_TERMINAL_KEY,
};

function normalizeTerminalKey(key?: string): string {
  if (!key || key.trim() === '' || key.trim() === LEGACY_TERMINAL_KEY) {
    return OFFICIAL_TERMINAL_KEY;
  }
  return key.trim();
}

let currentConfig: TotemConfig = loadFromLocalStorage();

/** Config valida a partir de uma base e de valores parciais: IP e terminal sem espacos, porta numerica, chave oficial. */
export function normalizarConfig(base: TotemConfig, parcial: Partial<TotemConfig>): TotemConfig {
  return {
    ...base,
    ...parcial,
    serverIp: String(parcial.serverIp ?? base.serverIp).trim() || DEFAULT_TOTEM_CONFIG.serverIp,
    serverPort: Number(parcial.serverPort ?? base.serverPort) || DEFAULT_TOTEM_CONFIG.serverPort,
    terminalId: String(parcial.terminalId ?? base.terminalId).trim() || DEFAULT_TOTEM_CONFIG.terminalId,
    terminalKey: normalizeTerminalKey(parcial.terminalKey ?? base.terminalKey),
  };
}

function loadFromLocalStorage(): TotemConfig {
  try {
    const salvo = JSON.parse(localStorage.getItem(STORAGE_KEY) || 'null');
    if (salvo) return normalizarConfig(DEFAULT_TOTEM_CONFIG, salvo);
  } catch {
    // config corrompida: usa o padrao
  }
  return { ...DEFAULT_TOTEM_CONFIG };
}

/** No Electron, a config do arquivo do app prevalece sobre a do navegador (e e copiada para ele). */
export async function initTotemConfig(): Promise<TotemConfig> {
  const doElectron = await window.electronAPI?.getConfig?.().catch(() => null);
  if (doElectron?.serverIp) {
    // sem chave no arquivo vale a chave oficial, nao a do navegador
    currentConfig = normalizarConfig(currentConfig, { ...doElectron, terminalKey: doElectron.terminalKey ?? '' });
    localStorage.setItem(STORAGE_KEY, JSON.stringify(currentConfig));
  }
  return currentConfig;
}

export function getTotemConfig(): TotemConfig {
  return { ...currentConfig };
}

/** No Electron quem decide e o processo principal (PIN e dados validos): so o que ele aceitou passa a valer aqui. */
export async function saveTotemConfig(partial: Partial<TotemConfig>): Promise<TotemConfig> {
  const nova = normalizarConfig(currentConfig, partial);
  const resposta = await window.electronAPI?.saveConfig?.(nova);
  if (resposta && !resposta.ok) throw new Error(resposta.motivo || 'Não foi possível salvar a configuração.');
  currentConfig = nova;
  localStorage.setItem(STORAGE_KEY, JSON.stringify(currentConfig));
  return { ...currentConfig };
}

export function getTotemApiBaseUrl(overrideConfig?: Partial<TotemConfig>): string {
  // IP em branco no formulario de teste usa o IP configurado (antes virava http://:porta)
  const ip = (overrideConfig?.serverIp || currentConfig.serverIp).trim();
  const port = overrideConfig?.serverPort ?? currentConfig.serverPort ?? 8080;
  return `http://${ip}:${port}/api/v1`;
}

export function normalizarFotoBase64(foto?: string | null): string | undefined {
  if (!foto) return undefined;
  if (foto.startsWith('data:image/')) return foto;
  return `data:image/jpeg;base64,${foto}`;
}

export class TotemApiError extends Error {
  status: number;
  errorCode?: string;

  constructor(message: string, status: number, errorCode?: string) {
    super(message);
    this.name = 'TotemApiError';
    this.status = status;
    this.errorCode = errorCode;
  }
}

async function totemFetch<T>(
  endpoint: string,
  options: RequestInit = {},
  optionsExtra: { timeoutMs?: number; overrideConfig?: Partial<TotemConfig>; bearerToken?: string } = {},
): Promise<T> {
  const baseUrl = getTotemApiBaseUrl(optionsExtra.overrideConfig);
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), optionsExtra.timeoutMs || 12000);
  try {
    const response = await fetch(`${baseUrl}${endpoint}`, {
      ...options,
      headers: montarCabecalhos(options, optionsExtra),
      signal: controller.signal,
    });
    if (response.status === 204) {
      return undefined as unknown as T;
    }
    const body = await lerCorpo(response);
    if (!response.ok) {
      throw erroDaResposta(response.status, body);
    }
    return body as T;
  } catch (err: any) {
    throw err instanceof TotemApiError ? err : erroDeConexao(err, baseUrl);
  } finally {
    clearTimeout(timer);
  }
}

function montarCabecalhos(
  options: RequestInit,
  extra: { overrideConfig?: Partial<TotemConfig>; bearerToken?: string },
): Record<string, string> {
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    'X-Totem-Terminal-Key': normalizeTerminalKey(extra.overrideConfig?.terminalKey ?? currentConfig.terminalKey),
    ...(options.headers as Record<string, string> | undefined),
  };
  if (extra.bearerToken) {
    headers['Authorization'] = `Bearer ${extra.bearerToken}`;
  }
  return headers;
}

/**
 * Resposta de sucesso com JSON vazio ou quebrado e erro, nao sucesso nulo; tempo esgotado na leitura sobe
 * como AbortError e vira NETWORK_TIMEOUT (B76). Em resposta de erro, corpo ilegivel so perde a mensagem.
 */
async function lerCorpo(response: Response): Promise<unknown> {
  const isJson = (response.headers.get('content-type') || '').includes('application/json');
  if (!isJson) return response.text().catch(() => '');
  try {
    return await response.json();
  } catch (err: any) {
    if (err?.name === 'AbortError') throw err;
    if (!response.ok) return null;
    throw new TotemApiError(
      'O servidor respondeu sem os dados esperados. Tente de novo.',
      response.status,
      'INVALID_RESPONSE',
    );
  }
}

function erroDaResposta(status: number, body: unknown): TotemApiError {
  const corpo: any = body && typeof body === 'object' ? body : {};
  const msg =
    corpo.message || corpo.motivo || corpo.mensagem || corpo.error ||
    `Erro HTTP ${status} ao comunicar com o servidor da Delegacia.`;
  return new TotemApiError(msg, status, corpo.errorCode || corpo.code);
}

function erroDeConexao(err: any, baseUrl: string): TotemApiError {
  if (err?.name === 'AbortError') {
    return new TotemApiError(
      `Tempo limite esgotado ao conectar ao PC do Delegado (${baseUrl}). Verifique o cabo de rede.`,
      0,
      'NETWORK_TIMEOUT',
    );
  }
  return new TotemApiError(
    `Sem conexão com o PC do Delegado (${baseUrl}). Verifique o cabo de rede ou o IP configurado.`,
    0,
    'NETWORK_OFFLINE',
  );
}

export const totemApi = {
  /**
   * Verifica conectividade via cabo de rede com o cpma-backend no PC do Delegado
   */
  verificarStatusServidor: (overrideConfig?: Partial<TotemConfig>) =>
    totemFetch<TotemStatusResponse>(
      '/totem/status',
      { method: 'GET' },
      { timeoutMs: 3500, overrideConfig },
    ),

  /**
   * Confere IP e chave do terminal no servidor: 403 UNAUTHORIZED_TERMINAL_DEVICE (chave) ou
   * UNAUTHORIZED_NETWORK_IP (rede). O /totem/status nao confere nenhum dos dois (B61).
   */
  verificarTerminal: (overrideConfig?: Partial<TotemConfig>) =>
    totemFetch<{ terminalAutorizado: boolean }>(
      '/totem/terminal',
      { method: 'GET' },
      { timeoutMs: 3500, overrideConfig },
    ),

  /**
   * Etapa 1: Valida o PIN de 6 dígitos sem consumi-lo
   */
  validarCodigoEtapa1: (codigo: string) =>
    totemFetch<ValidarCodigoEtapa1Response>('/totem/etapa1/validar-codigo', {
      method: 'POST',
      body: JSON.stringify({
        codigo: codigo.trim(),
        terminalId: currentConfig.terminalId,
      }),
    }),

  /**
   * Etapa 2: Valida a biometria facial contra a foto oficial no backend e consome o PIN,
   * retornando o token JWT de escopo APENADO_SESSION (válido por 30 minutos).
   */
  validarBiometriaEtapa2: (codigo: string, fotoCapturadaBase64: string) =>
    totemFetch<ValidarAcessoResponse>(
      '/totem/etapa2/validar-biometria',
      {
        method: 'POST',
        body: JSON.stringify({
          codigo: codigo.trim(),
          fotoCapturadaBase64,
          terminalId: currentConfig.terminalId,
        }),
      },
      { timeoutMs: 20000 },
    ),

  /**
   * Etapa 3: Carrega os dados completos do prontuário do apenado autenticado com o token APENADO_SESSION
   */
  carregarProntuarioApenado: async (
    usuarioId: number,
    tokenSessao: string,
  ): Promise<ProntuarioApenado> => {
    const [usuario, penas] = await Promise.all([
      totemFetch<UsuarioResponse>(
        `/usuarios/${usuarioId}`,
        { method: 'GET' },
        { bearerToken: tokenSessao },
      ),
      totemFetch<PenaResponse[]>(
        `/penas/usuario/${usuarioId}`,
        { method: 'GET' },
        { bearerToken: tokenSessao },
      ),
    ]);

    // Carrega todas de uma vez: trocar de pena na tela nao depende da rede nem guarda o token.
    const carregarHoras = async (pena: PenaResponse): Promise<PenaDoProntuario> => {
      const [resumo, registros] = await Promise.all([
        totemFetch<ResumoCumprimentoResponse>(
          `/penas/${pena.idPena}/resumo`,
          { method: 'GET' },
          { bearerToken: tokenSessao },
        ).catch(() => null),
        totemFetch<RegistroTrabalhoResponse[]>(
          `/registros-trabalho/pena/${pena.idPena}`,
          { method: 'GET' },
          { bearerToken: tokenSessao },
        ).catch(() => null),
      ]);
      return {
        pena,
        resumo,
        registros: (registros || []).sort((a, b) => (b.dataTrabalho || '').localeCompare(a.dataTrabalho || '')),
        registrosFalharam: registros === null,
      };
    };

    return {
      usuario: {
        ...usuario,
        foto: normalizarFotoBase64(usuario.foto),
      },
      penas: await Promise.all((penas || []).map(carregarHoras)),
    };
  },
};
