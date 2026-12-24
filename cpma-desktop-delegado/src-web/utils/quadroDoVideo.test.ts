import { afterEach, describe, expect, it, vi } from 'vitest';
import { quadroDoVideo } from './quadroDoVideo';

function video(largura: number, altura: number, pronto = 4): HTMLVideoElement {
  const v = document.createElement('video');
  Object.defineProperty(v, 'videoWidth', { value: largura });
  Object.defineProperty(v, 'videoHeight', { value: altura });
  Object.defineProperty(v, 'readyState', { value: pronto });
  return v;
}

function desenho() {
  const ctx = { drawImage: vi.fn() };
  vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(ctx as any);
  vi.spyOn(HTMLCanvasElement.prototype, 'toDataURL').mockReturnValue('data:image/jpeg;base64,FOTO');
  return ctx;
}

afterEach(() => vi.restoreAllMocks());

describe('quadroDoVideo (B84)', () => {
  it('sem imagem no video ainda (sem tamanho ou sem quadro), nao tira foto preta', () => {
    const ctx = desenho();
    expect(quadroDoVideo(video(0, 0))).toBeNull();
    expect(quadroDoVideo(video(640, 480, 1))).toBeNull();
    expect(quadroDoVideo(null)).toBeNull();
    expect(quadroDoVideo(video(640, 0))).toBeNull();
    expect(quadroDoVideo(video(0, 480))).toBeNull();
    expect(ctx.drawImage).not.toHaveBeenCalled();
  });

  it('com o primeiro quadro (HAVE_CURRENT_DATA = 2) ja tira a foto', () => {
    desenho();
    expect(quadroDoVideo(video(640, 480, 2))).toBe('data:image/jpeg;base64,FOTO');
  });

  it('recorta o quadrado do centro em vez de esticar 640x480 para 400x400', () => {
    const ctx = desenho();
    const v = video(640, 480);
    expect(quadroDoVideo(v)).toBe('data:image/jpeg;base64,FOTO');
    expect(ctx.drawImage).toHaveBeenCalledWith(v, 80, 0, 480, 480, 0, 0, 400, 400);
  });

  it('camera em pe (480x640) recorta na altura', () => {
    const ctx = desenho();
    const v = video(480, 640);
    quadroDoVideo(v);
    expect(ctx.drawImage).toHaveBeenCalledWith(v, 0, 80, 480, 480, 0, 0, 400, 400);
  });
});
