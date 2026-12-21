import { afterEach, describe, expect, it, vi } from 'vitest';
import { reduzirFoto } from './reduzirFoto';

afterEach(() => vi.restoreAllMocks());

function canvasFalso() {
  const desenhos: number[][] = [];
  const canvas: any = {
    width: 0,
    height: 0,
    getContext: () => ({ drawImage: (_img: unknown, x: number, y: number, w: number, h: number) => desenhos.push([x, y, w, h]) }),
    toDataURL: (tipo: string, q: number) => `reduzida:${tipo}:${q}:${canvas.width}x${canvas.height}`,
  };
  const original = document.createElement.bind(document);
  vi.spyOn(document, 'createElement').mockImplementation((tag: string) => (tag === 'canvas' ? canvas : original(tag)));
  return desenhos;
}

function imagemDe(largura: number, altura: number, falha = false) {
  vi.stubGlobal('Image', class {
    naturalWidth = largura;
    naturalHeight = altura;
    onload: (() => void) | null = null;
    onerror: (() => void) | null = null;
    set src(_v: string) {
      setTimeout(() => (falha ? this.onerror?.() : this.onload?.()));
    }
  });
}

describe('foto carregada de arquivo e reduzida antes de enviar (B46)', () => {
  it('foto grande vira JPEG com o lado maior de 640', async () => {
    const desenhos = canvasFalso();
    imagemDe(4000, 3000);
    expect(await reduzirFoto('data:image/png;base64,AAA')).toBe('reduzida:image/jpeg:0.85:640x480');
    expect(desenhos).toEqual([[0, 0, 640, 480]]);
  });

  it('foto pequena nao e ampliada', async () => {
    canvasFalso();
    imagemDe(300, 400);
    expect(await reduzirFoto('data:image/png;base64,AAA')).toBe('reduzida:image/jpeg:0.85:300x400');
  });

  it.each([[10000, 1], [1, 10000]])('imagem fina demais (%ix%i), que sumiria ao reduzir, segue como veio', async (l, a) => {
    canvasFalso();
    imagemDe(l, a);
    expect(await reduzirFoto('data:image/png;base64,AAA')).toBe('data:image/png;base64,AAA');
  });

  it('arquivo que nao e imagem segue como veio, para o servidor recusar com o motivo', async () => {
    canvasFalso();
    imagemDe(0, 0, true);
    expect(await reduzirFoto('data:text/plain;base64,AAA')).toBe('data:text/plain;base64,AAA');
  });
});
