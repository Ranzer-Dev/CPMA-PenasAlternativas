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
const tirarFoto = () => {
  vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({ drawImage: vi.fn() } as any);
  vi.spyOn(HTMLCanvasElement.prototype, 'toDataURL').mockReturnValue('data:image/jpeg;base64,X');
  fireEvent.click(screen.getByText('Tirar Foto'));
};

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
