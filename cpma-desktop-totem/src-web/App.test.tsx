import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { App } from './App';

let definido: boolean;
let eletron: any;

beforeEach(() => {
  localStorage.clear();
  definido = true;
  vi.stubGlobal('fetch', vi.fn(async () => new Response('{"status":"UP"}', { headers: { 'content-type': 'application/json' } })));
  eletron = {
    getConfig: vi.fn(async () => ({ serverIp: '127.0.0.1', serverPort: 8080, terminalId: 'T1', terminalKey: 'k' })),
    saveConfig: vi.fn(async (c) => ({ ok: true, config: c })),
    exitKiosk: vi.fn(),
    operador: {
      situacao: vi.fn(async () => ({ definido })),
      definirPin: vi.fn(async () => ({ ok: true })),
      entrar: vi.fn(async (pin: string) => (pin === '246810' ? { ok: true } : { ok: false, motivo: 'PIN incorreto.' })),
      sair: vi.fn(),
    },
  };
  window.electronAPI = eletron;
});
afterEach(() => {
  cleanup();
  vi.useRealTimers();
  delete window.electronAPI;
});

const janelaPin = () => screen.queryByRole('dialog', { name: /PIN/ });
const tocar = (pin: string) => {
  for (const d of pin) fireEvent.click(janelaPin()!.querySelector('[role="group"]')!.querySelectorAll('button')[d === '0' ? 9 : Number(d) - 1]);
};
const teclar = (pin: string) => {
  for (const key of pin) fireEvent.keyDown(document.body, { key });
};
const abrirPeloBotao = async () => fireEvent.click((await screen.findByText(/Conectado ao PC|Sem Conexão/)).closest('button')!);

describe('area do operador', () => {
  it.each([['toque', tocar], ['teclado fisico', teclar]])('pede o PIN antes da configuracao (%s)', async (_nome, digitar) => {
    render(<App />);
    await abrirPeloBotao();
    expect(screen.queryByText('Configuração do Totem')).toBeNull();
    digitar('111111');
    await screen.findByText('PIN incorreto.');
    expect(screen.queryByText('Configuração do Totem')).toBeNull();

    digitar('246810');
    await screen.findByText('Configuração do Totem');
    expect(janelaPin()).toBeNull();
    // os digitos do PIN nao foram parar no codigo do apenado
    expect(vi.mocked(fetch).mock.calls.some(([url]) => String(url).includes('etapa1'))).toBe(false);

    fireEvent.click(screen.getByText('Cancelar'));
    expect(eletron.operador.sair).toHaveBeenCalled();
  });

  it('na primeira abertura, o totem so segue depois de criar o PIN, digitado duas vezes', async () => {
    definido = false;
    render(<App />);
    await screen.findByText('Crie o PIN do operador');
    expect(screen.queryByText('Cancelar')).toBeNull();
    tocar('246810');
    await screen.findByText('Repita o PIN');
    tocar('246811');
    await screen.findByText('Os dois PINs são diferentes. Digite de novo.');
    expect(eletron.operador.definirPin).not.toHaveBeenCalled();
    tocar('246810');
    await screen.findByText('Repita o PIN');
    tocar('246810');
    await waitFor(() => expect(janelaPin()).toBeNull());
    expect(eletron.operador.definirPin).toHaveBeenCalledWith('246810');
    expect(screen.queryByText('Configuração do Totem')).toBeNull();
  });

  it('sem teclado, da para trocar o IP pela tela; recusa ao salvar aparece e nao muda nada', async () => {
    render(<App />);
    await abrirPeloBotao();
    tocar('246810');
    const ip = await screen.findByLabelText<HTMLInputElement>('IP do servidor');
    const tecla = (nome: string) => fireEvent.click(within(screen.getByRole('group')).getByRole('button', { name: nome }));
    for (let i = 0; i < 9; i++) tecla('Apagar');
    ['1', '0', 'Ponto', '0', 'Ponto', '0', 'Ponto', '5'].forEach(tecla);
    expect(ip.value).toBe('10.0.0.5');
    fireEvent.focus(screen.getByLabelText('Porta do servidor'));
    tecla('Apagar');
    tecla('1');
    expect(screen.getByLabelText<HTMLInputElement>('Porta do servidor').value).toBe('8081');

    eletron.saveConfig.mockResolvedValueOnce({ ok: false, motivo: 'Digite o PIN do operador.' });
    fireEvent.click(screen.getByText('Salvar e Conectar'));
    await screen.findByText('Digite o PIN do operador.');
    expect(localStorage.getItem('cpma_totem_config_v1')).not.toContain('10.0.0.5');

    fireEvent.click(screen.getByText('Salvar e Conectar'));
    await waitFor(() => expect(screen.queryByText('Configuração do Totem')).toBeNull());
    expect(eletron.saveConfig).toHaveBeenLastCalledWith(expect.objectContaining({ serverIp: '10.0.0.5', serverPort: 8081 }));
  });

  it('quem abre o PIN por engano e vai embora nao prende o totem', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    render(<App />);
    await abrirPeloBotao();
    expect(janelaPin()).toBeTruthy();
    act(() => { vi.advanceTimersByTime(30_000); });
    expect(janelaPin()).toBeNull();
  });
});

describe('estado do servidor (B74)', () => {
  it('resposta atrasada do status antigo nao apaga o estado que veio depois de salvar', async () => {
    let falharAntiga: (e: Error) => void = () => {};
    let primeira = true;
    vi.mocked(fetch).mockImplementation(async (url) => {
      if (String(url).includes('/totem/status') && primeira) {
        primeira = false;
        return new Promise<Response>((_ok, falha) => { falharAntiga = falha; });
      }
      return new Response('{"status":"UP"}', { headers: { 'content-type': 'application/json' } });
    });
    render(<App />);
    await abrirPeloBotao();
    teclar('246810');
    await screen.findByText('Configuração do Totem');

    fireEvent.click(screen.getByText('Salvar e Conectar'));
    await screen.findByText('Conectado ao PC do Delegado');

    await act(async () => falharAntiga(new TypeError('Failed to fetch')));

    expect(screen.getByText('Conectado ao PC do Delegado')).toBeTruthy();
  });
});
