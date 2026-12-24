import { afterEach, describe, expect, it, vi } from 'vitest';
import { facialService } from './facialService';

const SIDECAR = 'http://127.0.0.1:8001';

describe('facialService (cpma-facial-service na porta 8001)', () => {
  it('health ok e falha', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => new Response('{}', { status: 200 })));
    expect(await facialService.checkLocalSidecarHealth()).toBe(true);
    vi.stubGlobal('fetch', vi.fn(async () => { throw new TypeError('offline'); }));
    expect(await facialService.checkLocalSidecarHealth()).toBe(false);
    // B98 (L11-14): servico de pe mas com erro nao conta como saudavel
    vi.stubGlobal('fetch', vi.fn(async () => new Response('{}', { status: 503 })));
    expect(await facialService.checkLocalSidecarHealth()).toBe(false);
  });

  it('health que nao responde desiste em 1,2 s', async () => {
    vi.useFakeTimers();
    vi.stubGlobal('fetch', vi.fn((_url: string, init: RequestInit) => new Promise((_ok, falha) => {
      init.signal!.addEventListener('abort', () => falha(new DOMException('aborted', 'AbortError')));
    })));
    const saude = facialService.checkLocalSidecarHealth();
    await vi.advanceTimersByTimeAsync(1199);
    expect(vi.mocked(fetch).mock.calls[0][1]!.signal!.aborted).toBe(false);
    await vi.advanceTimersByTimeAsync(1);
    expect(await saude).toBe(false);
    vi.useRealTimers();
  });

  it('URL do video MJPEG evita cache', () => {
    vi.spyOn(Date, 'now').mockReturnValue(1234);
    // B97: o servico usa sempre a webcam 0 e nao le camera_index
    expect(facialService.getLocalMjpegStreamUrl()).toBe(`${SIDECAR}/camera/stream?t=1234`);
  });

  it('captura com GET /camera/capture e devolve o base64 puro (como a captura WebRTC)', async () => {
    const fetchFalso = vi.fn(async () =>
      new Response(JSON.stringify({ success: true, base64: 'data:image/jpeg;base64,QUJD', rawBase64: 'QUJD', faceDetected: true }), { status: 200 }));
    vi.stubGlobal('fetch', fetchFalso);

    expect(await facialService.captureFromLocalSidecar()).toBe('QUJD');
    expect(fetchFalso).toHaveBeenCalledWith(`${SIDECAR}/camera/capture`, expect.objectContaining({ method: 'GET' }));
  });

  it('erro do servico usa o detail', async () => {
    vi.stubGlobal('fetch', vi.fn(async () =>
      new Response(JSON.stringify({ detail: 'Nao foi possivel acessar a webcam local.' }), { status: 500 })));
    await expect(facialService.captureFromLocalSidecar()).rejects.toThrow('Nao foi possivel acessar a webcam local.');
  });

  it('resposta sem imagem e erro', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ success: true }), { status: 200 })));
    await expect(facialService.captureFromLocalSidecar()).rejects.toThrow('Imagem vazia retornada pela câmera.');
  });
});

describe('captura que nao responde (B44)', () => {
  afterEach(() => vi.useRealTimers());

  it('termina com erro em ate 15 s, para o totem nao ficar preso na etapa do rosto', async () => {
    vi.useFakeTimers();
    vi.stubGlobal('fetch', vi.fn((_url: string, init?: RequestInit) => new Promise((_res, rej) => {
      init?.signal?.addEventListener('abort', () => rej(new DOMException('aborted', 'AbortError')));
    })));
    let estado = 'pendente';
    let mensagem = '';
    facialService.captureFromLocalSidecar().then(() => (estado = 'ok'), (e) => { estado = 'erro'; mensagem = e.message; });
    await vi.advanceTimersByTimeAsync(14_000);
    expect(estado).toBe('pendente');
    await vi.advanceTimersByTimeAsync(1_500);
    expect(estado).toBe('erro');
    expect(mensagem).toMatch(/câmera não respondeu/i);
  });
});
