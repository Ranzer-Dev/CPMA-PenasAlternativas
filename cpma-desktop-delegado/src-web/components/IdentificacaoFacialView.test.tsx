import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { IdentificacaoFacialView } from './IdentificacaoFacialView';

const json = (status: number, corpo: unknown) =>
  new Response(JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });
const ZE = { idUsuario: 9, nome: 'Ze Pereira', codigo: 'PENA-009', cpf: '52998224725' };

let reconhecer: () => Promise<Response>;

beforeEach(() => {
  vi.stubGlobal('navigator', { ...navigator, mediaDevices: { getUserMedia: vi.fn(async () => ({ getTracks: () => [{ stop: vi.fn() }] })) } });
  vi.spyOn(HTMLMediaElement.prototype, 'play').mockImplementation(async () => undefined);
  reconhecer = async () => json(200, { sucesso: true, usuarioId: 9, confidence: 0.91 });
  vi.stubGlobal('fetch', vi.fn(async (url: string) => {
    if (url.endsWith('/totem/reconhecer')) return reconhecer();
    if (url.endsWith('/usuarios/9')) return json(200, ZE);
    return json(200, []);
  }));
});
afterEach(() => cleanup());

const abrir = async () => {
  const tela = render(<IdentificacaoFacialView onVoltar={() => {}} onAbrirDetalhe={() => {}} />);
  await waitFor(() => expect(tela.container.querySelector('video')).not.toBeNull());
  await act(async () => undefined);
  return tela.container;
};
const fotoNaTela = (t: HTMLElement) => t.querySelector<HTMLImageElement>('img[alt="Foto Capturada"]')?.src;
const enviarArquivo = (t: HTMLElement, nome: string) =>
  fireEvent.change(t.querySelector('input[type="file"]')!, { target: { files: [new File([nome], `${nome}.jpg`, { type: 'image/jpeg' })] } });

describe('foto trocada durante a identificacao (B89)', () => {
  it('enquanto processa nao da para trocar nem limpar a foto, e o resultado sai ao lado da foto enviada', async () => {
    const t = await abrir();
    enviarArquivo(t, 'fotoA');
    await waitFor(() => expect(fotoNaTela(t)).toBeTruthy());
    const fotoA = fotoNaTela(t);
    let responder!: () => void;
    reconhecer = () => new Promise((ok) => { responder = () => ok(json(200, { sucesso: true, usuarioId: 9, confidence: 0.9 })); });

    fireEvent.click(screen.getByText('Identificar Apenado'));
    await screen.findByText(/Processando/);
    expect(t.querySelector<HTMLInputElement>('input[type="file"]')!.disabled).toBe(true);
    expect(screen.getByText('Limpar').closest('button')!.disabled).toBe(true);
    enviarArquivo(t, 'fotoB');
    fireEvent.click(screen.getByText('Limpar'));
    await new Promise((r) => setTimeout(r, 30));
    expect(fotoNaTela(t)).toBe(fotoA);

    await act(async () => { responder(); });
    await screen.findByText(/Identificado com Sucesso/);
    expect(fotoNaTela(t)).toBe(fotoA);
    expect(t.querySelector<HTMLInputElement>('input[type="file"]')!.disabled).toBe(false);
  });

  it('controle: pela camera nao ha como trocar, porque tirar a foto desliga a camera e o botao some', async () => {
    await abrir();
    const video = document.querySelector('video')!;
    Object.defineProperty(video, 'videoWidth', { value: 640 });
    Object.defineProperty(video, 'videoHeight', { value: 480 });
    Object.defineProperty(video, 'readyState', { value: 4 });
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({ drawImage: vi.fn() } as any);
    vi.spyOn(HTMLCanvasElement.prototype, 'toDataURL').mockReturnValue('data:image/jpeg;base64,X');
    let responder!: () => void;
    reconhecer = () => new Promise((ok) => { responder = () => ok(json(200, { sucesso: false, mensagem: 'Nao reconhecido' })); });
    // sem foto carregada, "Identificar" tira a foto da camera; a camera desliga e o botao some
    fireEvent.click(screen.getByText('Identificar Apenado'));
    await screen.findByText(/Processando/);
    expect(screen.queryByText('Tirar Foto')).toBeNull();
    await act(async () => { responder(); });
    await screen.findByText('Nao reconhecido');
  });
});
