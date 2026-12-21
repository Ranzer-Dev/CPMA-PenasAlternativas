import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { CadastroUsuarioView } from './CadastroUsuarioView';

const json = (status: number, corpo: unknown) =>
  new Response(JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });

let parou: ReturnType<typeof vi.fn>;
let stream: any;
let resolver: (s: any) => void;

beforeEach(() => {
  vi.stubGlobal('fetch', vi.fn(async (url: string) =>
    url.endsWith('/usuarios') ? json(200, [{ idUsuario: 2, codigo: '2a', nome: 'Maria', cpf: '11144477735' }]) : json(200, [])));
  parou = vi.fn();
  stream = { getTracks: () => [{ stop: parou }] };
  vi.stubGlobal('navigator', { ...navigator, mediaDevices: { getUserMedia: vi.fn(() => new Promise((ok) => { resolver = ok; })) } });
  vi.spyOn(HTMLMediaElement.prototype, 'play').mockImplementation(async () => undefined);
});
afterEach(() => cleanup());

async function abrir() {
  const tela = render(<CadastroUsuarioView adminId={1} onVoltar={() => {}} onSalvo={() => {}} />);
  await screen.findByText('Maria');
  return tela;
}

describe('a webcam do cadastro desliga ao sair (B39)', () => {
  it('sair da tela com a camera ligada desliga a camera', async () => {
    const { container, unmount } = await abrir();
    fireEvent.click(screen.getByText('Webcam'));
    await act(async () => resolver(stream));
    expect(container.querySelector('video')).not.toBeNull();
    unmount();
    expect(parou).toHaveBeenCalled();
  });

  it('Cancelar com a camera ligada desliga a camera', async () => {
    await abrir();
    fireEvent.click(screen.getByText('Webcam'));
    await act(async () => resolver(stream));
    fireEvent.click(screen.getByText('Cancelar'));
    expect(parou).toHaveBeenCalled();
  });

  it('Cancelar antes da permissao chegar nao deixa a camera ligada', async () => {
    await abrir();
    fireEvent.click(screen.getByText('Webcam'));
    fireEvent.click(screen.getByText('Cancelar'));
    await act(async () => resolver(stream));
    expect(parou).toHaveBeenCalled();
  });

  it('sair antes da permissao chegar nao deixa a camera ligada', async () => {
    const { unmount } = await abrir();
    fireEvent.click(screen.getByText('Webcam'));
    unmount();
    await act(async () => resolver(stream));
    expect(parou).toHaveBeenCalled();
  });
});
