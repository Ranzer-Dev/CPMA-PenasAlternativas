import { describe, expect, it, vi } from 'vitest';
import { quadroDoVideo } from './useCamera';

function video(readyState: number, largura = 0, altura = 0): HTMLVideoElement {
  const v = document.createElement('video');
  Object.defineProperty(v, 'readyState', { value: readyState });
  Object.defineProperty(v, 'videoWidth', { value: largura });
  Object.defineProperty(v, 'videoHeight', { value: altura });
  return v;
}

describe('quadroDoVideo', () => {
  it('sem video ou com video sem quadro recusa a captura', () => {
    expect(() => quadroDoVideo(null)).toThrow('A câmera ainda não está pronta para captura.');
    expect(() => quadroDoVideo(video(1))).toThrow('A câmera ainda não está pronta para captura.');
  });

  it('sem contexto 2D avisa o erro grafico', () => {
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(null);
    expect(() => quadroDoVideo(video(2))).toThrow('Erro ao inicializar captura gráfica.');
  });

  it('desenha o quadro no tamanho do video (ou 640x480) e devolve o JPEG sem o prefixo', () => {
    const drawImage = vi.fn();
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({ drawImage } as any);
    const toDataURL = vi.spyOn(HTMLCanvasElement.prototype, 'toDataURL').mockReturnValue('data:image/jpeg;base64,QUJD');
    const v = video(4, 1280, 720);
    expect(quadroDoVideo(v)).toBe('QUJD');
    expect(drawImage).toHaveBeenCalledWith(v, 0, 0, 1280, 720);
    expect(toDataURL).toHaveBeenCalledWith('image/jpeg', 0.9);
    const padrao = video(2);
    quadroDoVideo(padrao);
    expect(drawImage).toHaveBeenLastCalledWith(padrao, 0, 0, 640, 480);
  });
});
