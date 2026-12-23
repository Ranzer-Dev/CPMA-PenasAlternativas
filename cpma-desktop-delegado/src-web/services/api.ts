import { Administrador } from '../types';

const STORAGE_ADMIN_KEY = 'cpma_admin_session';
const STORAGE_TOKEN_KEY = 'cpma_jwt_token';
const STORAGE_API_URL_KEY = 'cpma_api_url';
const DEFAULT_LOCAL_API_URL = 'http://127.0.0.1:8080/api/v1';

declare global {
  interface Window {
    electronAPI?: {
      isElectron?: boolean;
      platform?: string;
      getVersion?: () => Promise<string>;
      getApiBaseUrl?: () => Promise<string>;
      setApiBaseUrl?: (url: string) => Promise<string>;
      minimize?: () => void;
      maximize?: () => void;
      close?: () => void;
      toggleFullscreen?: () => void;
      print?: () => void;
    };
  }
}

export interface FieldValidationError {
  field: string;
  message: string;
}

export class ApiError extends Error {
  status: number;
  code: string;
  fieldErrors: Record<string, string>;

  constructor(
    message: string,
    status = 500,
    code = 'API_ERROR',
    fieldErrors: Record<string, string> = {}
  ) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.fieldErrors = fieldErrors;
  }
}

let cachedBaseUrl: string | null = null;
let unauthorizedHandler: (() => void) | null = null;

export function setOnUnauthorizedHandler(handler: (() => void) | null): void {
  unauthorizedHandler = handler;
}

export function getApiBaseUrlSync(): string {
  if (cachedBaseUrl) {
    return cachedBaseUrl;
  }
  const saved = localStorage.getItem(STORAGE_API_URL_KEY);
  if (saved && saved.trim()) {
    cachedBaseUrl = saved.trim().replace(/\/+$/, '');
    return cachedBaseUrl;
  }
  return DEFAULT_LOCAL_API_URL;
}

export async function initApiBaseUrl(): Promise<string> {
  const doElectron = await window.electronAPI?.getApiBaseUrl?.().catch(() => undefined);
  if (doElectron?.trim()) {
    cachedBaseUrl = doElectron.trim().replace(/\/+$/, '');
    return cachedBaseUrl;
  }
  return getApiBaseUrlSync();
}

export function salvarSessaoAdmin(admin: Administrador): void {
  localStorage.setItem(STORAGE_ADMIN_KEY, JSON.stringify(admin));
  if (admin.token) {
    localStorage.setItem(STORAGE_TOKEN_KEY, admin.token);
  }
}

export function carregarSessaoAdmin(): Administrador | null {
  try {
    const raw = localStorage.getItem(STORAGE_ADMIN_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Administrador;
    if (!parsed || !parsed.token || !parsed.adminId) {
      limparSessaoAdmin();
      return null;
    }
    return parsed;
  } catch {
    limparSessaoAdmin();
    return null;
  }
}

export function limparSessaoAdmin(): void {
  localStorage.removeItem(STORAGE_ADMIN_KEY);
  localStorage.removeItem(STORAGE_TOKEN_KEY);
}

export function obterTokenJwt(): string | null {
  const token = localStorage.getItem(STORAGE_TOKEN_KEY);
  if (token) return token;
  const admin = carregarSessaoAdmin();
  return admin?.token || null;
}

export function normalizarFotoBase64(foto?: string | null): string | undefined {
  if (!foto || !foto.trim()) return undefined;
  const trimmed = foto.trim();
  if (trimmed.startsWith('data:image/')) {
    return trimmed;
  }
  return `data:image/jpeg;base64,${trimmed}`;
}

export function extrairBase64Puro(foto?: string | null): string | undefined {
  if (!foto || !foto.trim()) return undefined;
  const trimmed = foto.trim();
  // data URI sem virgula: indexOf da -1 e substring(0) devolve o texto inteiro
  return trimmed.startsWith('data:image/') ? trimmed.substring(trimmed.indexOf(',') + 1) : trimmed;
}

export interface RequestOptions extends Omit<RequestInit, 'body'> {
  body?: unknown;
  skipAuthRedirect?: boolean;
  timeoutMs?: number;
}

export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const cleanPath = path.startsWith('/') ? path : `/${path}`;
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), options.timeoutMs || 15000);
  // A sessao com que o pedido saiu: um 401 que chega depois de outro login nao derruba o novo (B93).
  const tokenDoPedido = obterTokenJwt();
  try {
    const response = await fetch(`${getApiBaseUrlSync()}${cleanPath}`, {
      ...options,
      headers: montarCabecalhos(options),
      body: serializarCorpo(options.body),
      signal: controller.signal,
    });
    if (response.status === 204) {
      return undefined as T;
    }
    const data = await lerCorpo(response);
    if (!response.ok) {
      throw erroDaResposta(response.status, data, cleanPath, options, tokenDoPedido);
    }
    return data as T;
  } catch (err: any) {
    throw err instanceof ApiError ? err : erroDeConexao(err);
  } finally {
    clearTimeout(timer);
  }
}

function montarCabecalhos(options: RequestOptions): Record<string, string> {
  const headers: Record<string, string> = {
    Accept: 'application/json',
    ...(options.headers as Record<string, string> | undefined),
  };
  if (options.body !== undefined && !(options.body instanceof FormData)) {
    headers['Content-Type'] = 'application/json';
  }
  const token = obterTokenJwt();
  if (token && !headers['Authorization']) {
    headers['Authorization'] = `Bearer ${token}`;
  }
  return headers;
}

function serializarCorpo(body: unknown): BodyInit | undefined {
  if (body === undefined) return undefined;
  return body instanceof FormData ? body : JSON.stringify(body);
}

/** JSON quando o servidor diz que e JSON; senao tenta ler o texto como JSON, ou guarda o texto em message. */
async function lerCorpo(response: Response): Promise<any> {
  if ((response.headers.get('content-type') || '').includes('application/json')) {
    return response.json().catch(() => null);
  }
  const text = await response.text().catch(() => '');
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch {
    return { message: text };
  }
}

/** Erro no formato StandardApiError do backend. 401 fora de /auth/ encerra a sessao, se ainda for a do pedido. */
function erroDaResposta(
  status: number, data: any, cleanPath: string, options: RequestOptions, tokenDoPedido: string | null,
): ApiError {
  if (status === 401 && !options.skipAuthRedirect && !cleanPath.startsWith('/auth/') && obterTokenJwt() === tokenDoPedido) {
    encerrarSessao();
  }
  const corpo = data || {};
  return new ApiError(mensagemDoErro(status, corpo), status, codigoDoErro(status, corpo), errosPorCampo(corpo.errors));
}

function encerrarSessao(): void {
  limparSessaoAdmin();
  unauthorizedHandler?.();
}

function mensagemDoErro(status: number, corpo: any): string {
  return corpo.message || corpo.mensagem || corpo.error || `Erro HTTP ${status} ao comunicar com o servidor.`;
}

function codigoDoErro(status: number, corpo: any): string {
  return corpo.code || (status === 401 ? 'UNAUTHORIZED' : 'API_ERROR');
}

function errosPorCampo(errors: unknown): Record<string, string> {
  const campos: Record<string, string> = {};
  if (!Array.isArray(errors)) return campos;
  for (const item of errors as FieldValidationError[]) {
    if (item?.field && item.message) {
      campos[item.field] = item.message;
    }
  }
  return campos;
}

function erroDeConexao(err: any): ApiError {
  if (err?.name === 'AbortError') {
    return new ApiError('Tempo limite esgotado ao conectar ao servidor backend (porta 8080).', 0, 'TIMEOUT_ERROR');
  }
  return new ApiError(
    'Servidor backend (127.0.0.1:8080) indisponível. Verifique se a API Spring Boot está em execução.',
    0,
    'NETWORK_ERROR',
  );
}

/**
 * Repete um pedido idempotente quando a conexao ou o servidor falham (erros 4xx nao adianta repetir).
 * `cancelado` interrompe as tentativas, por exemplo quando a tela ja mudou.
 */
export async function comNovasTentativas<T>(
  pedido: () => Promise<T>,
  cancelado: () => boolean = () => false,
  esperasMs: number[] = [500, 2000],
): Promise<T> {
  for (const espera of esperasMs) {
    try {
      return await pedido();
    } catch (err) {
      const passageiro = err instanceof ApiError && (err.status === 0 || err.status >= 500);
      if (!passageiro || cancelado()) throw err;
      await new Promise((ok) => setTimeout(ok, espera));
      if (cancelado()) throw err;
    }
  }
  return pedido();
}

/** UUID v4 para identificar um envio. crypto.randomUUID nao existe em http fora de localhost. */
export function novaChaveIdempotencia(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  bytes[6] = (bytes[6] & 0x0f) | 0x40;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
  return hex.replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/, '$1-$2-$3-$4-$5');
}

export const api = {
  get: <T>(path: string, options?: RequestOptions) =>
    apiRequest<T>(path, { ...options, method: 'GET' }),
  post: <T>(path: string, body?: unknown, options?: RequestOptions) =>
    apiRequest<T>(path, { ...options, method: 'POST', body }),
  put: <T>(path: string, body?: unknown, options?: RequestOptions) =>
    apiRequest<T>(path, { ...options, method: 'PUT', body }),
  delete: <T>(path: string, options?: RequestOptions) =>
    apiRequest<T>(path, { ...options, method: 'DELETE' }),
};
