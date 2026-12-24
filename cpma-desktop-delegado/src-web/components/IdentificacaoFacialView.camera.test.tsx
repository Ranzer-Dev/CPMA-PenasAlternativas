import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { IdentificacaoFacialView } from './IdentificacaoFacialView';

const json = (status: number, corpo: unknown) =>
  new Response(JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });

let parou: ReturnType<typeof vi.fn>;
let stream: any;

beforeEach(() => {
  parou = vi.fn();
  stream = { getTracks: () => [{ stop: parou }] };
  vi.stubGlobal('navigator', { ...navigator, mediaDevices: { getUserMedia: vi.fn(async () => stream) } });
  vi.spyOn(HTMLMediaElement.prototype, 'play').mockImplementation(async () => undefined);
  vi.stubGlobal('fetch', vi.fn(async () => json(200, [])));
});
afterEach(() => cleanup());

const abrir = async () => {
  const tela = render(<IdentificacaoFacialView onVoltar={() => {}} onAbrirDetalhe={() => {}} />);
  await waitFor(() => expect(tela.container.querySelector('video')).not.toBeNull());
  await act(async () => undefined);
  return tela;
};
/** O video passa a ter imagem 640x480 (o jsdom nao toca video). */
const comImagem = (video: HTMLVideoElement) => {
  Object.defineProperty(video, 'videoWidth', { value: 640, configurable: true });
  Object.defineProperty(video, 'videoHeight', { value: 480, configurable: true });
  Object.defineProperty(video, 'readyState', { value: 4, configurable: true });
};
const desenho = () => {
  const ctx = { drawImage: vi.fn() };
  vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(ctx as any);
  vi.spyOn(HTMLCanvasElement.prototype, 'toDataURL').mockReturnValue('data:image/jpeg;base64,X');
  return ctx;
};
const tirarFoto = () => {
  comImagem(document.querySelector('video')!);
  desenho();
  fireEvent.click(screen.getByText('Tirar Foto'));
};

describe('captura so com imagem no video, sem esticar (B84)', () => {
  it('"Tirar Foto" antes de o video ter imagem avisa e mantem a camera ligada', async () => {
    const { container } = await abrir();
    const ctx = desenho();
    fireEvent.click(screen.getByText('Tirar Foto'));
    expect(await screen.findByText(/câmera ainda não mostrou imagem/)).toBeTruthy();
    expect(container.querySelector('video')).not.toBeNull();
    expect(ctx.drawImage).not.toHaveBeenCalled();
    expect(parou).not.toHaveBeenCalled();
  });

  it('"Identificar" antes de o video ter imagem nao envia foto preta', async () => {
    await abrir();
    desenho();
    fireEvent.click(screen.getByText('Identificar Apenado'));
    await act(async () => undefined);
    expect(vi.mocked(fetch).mock.calls.some(([url]) => String(url).endsWith('/totem/reconhecer'))).toBe(false);
  });

  it('com imagem, recorta o centro da camera 640x480', async () => {
    const { container } = await abrir();
    const video = container.querySelector('video')!;
    comImagem(video);
    const ctx = desenho();
    fireEvent.click(screen.getByText('Tirar Foto'));
    expect(ctx.drawImage).toHaveBeenCalledWith(video, 80, 0, 480, 480, 0, 0, 400, 400);
  });
});

describe('a webcam da identificacao desliga (B39)', () => {
  it('depois de "Tirar Foto" a camera e desligada', async () => {
    const { container } = await abrir();
    tirarFoto();
    await waitFor(() => expect(container.querySelector('video')).toBeNull());
    expect(parou).toHaveBeenCalled();
  });

  it('sair da tela com a camera ligada desliga a camera', async () => {
    const { unmount } = await abrir();
    unmount();
    expect(parou).toHaveBeenCalled();
  });
});
