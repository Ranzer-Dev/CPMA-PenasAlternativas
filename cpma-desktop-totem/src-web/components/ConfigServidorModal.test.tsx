import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { ConfigServidorModal } from './ConfigServidorModal';
import { TotemApiError, totemApi } from '../services/totemApi';

vi.mock('../services/totemApi', async (original) => {
  const real = await original<typeof import('../services/totemApi')>();
  return {
    ...real,
    getTotemConfig: () => ({ serverIp: '127.0.0.1', serverPort: 8080, terminalKey: 'chave-digitada', terminalId: 'T1' }),
    saveTotemConfig: vi.fn(),
    totemApi: { ...real.totemApi, verificarStatusServidor: vi.fn(), verificarTerminal: vi.fn() },
  };
});

const api = vi.mocked(totemApi);

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

/** Caixa do resultado do teste: verde se conectou, vermelha se falhou. */
const corDoResultado = (texto: string | RegExp) =>
  (screen.getByText(texto).closest('.rounded-xl') as HTMLElement).className.includes('emerald') ? 'verde' : 'vermelha';

function testar() {
  render(<ConfigServidorModal isOpen onClose={() => {}} onSaved={() => {}} />);
  fireEvent.click(screen.getByRole('button', { name: /Testar Conexão/ }));
}

describe('ConfigServidorModal: Testar Conexão (B61)', () => {
  it('servidor no ar, mas chave do terminal recusada: avisa a chave e não diz que conectou', async () => {
    api.verificarStatusServidor.mockResolvedValue({ status: 'UP', service: 'cpma-backend', database: 'PostgreSQL' });
    api.verificarTerminal.mockRejectedValue(new TotemApiError('recusado', 403, 'UNAUTHORIZED_TERMINAL_DEVICE'));

    testar();

    expect(await screen.findByText(/recusou a chave do terminal/)).toBeTruthy();
    expect(screen.queryByText(/Conectado com sucesso/)).toBeNull();
    expect(api.verificarTerminal).toHaveBeenCalledWith(expect.objectContaining({ terminalKey: 'chave-digitada' }));
  });

  it('IP do totem fora da lista do servidor: avisa a rede', async () => {
    api.verificarStatusServidor.mockResolvedValue({ status: 'UP', service: 'cpma-backend' });
    api.verificarTerminal.mockRejectedValue(new TotemApiError('rede', 403, 'UNAUTHORIZED_NETWORK_IP'));

    testar();

    expect(await screen.findByText(/não libera o IP deste totem/)).toBeTruthy();
  });

  it('servidor e chave certos: conectado', async () => {
    api.verificarStatusServidor.mockResolvedValue({ status: 'UP', service: 'cpma-backend', database: 'PostgreSQL' });
    api.verificarTerminal.mockResolvedValue({ terminalAutorizado: true });

    testar();

    expect(await screen.findByText(/Conectado com sucesso/)).toBeTruthy();
    expect(corDoResultado(/Conectado com sucesso/)).toBe('verde');
    // B97: o backend nao informa o motor facial; a linha saia sempre vazia
    expect(screen.queryByText(/Motor Facial/)).toBeNull();
    expect(screen.getByText('PostgreSQL')).toBeTruthy();
  });

  it('banco fora (503 DATABASE_UNAVAILABLE): diz que o banco não responde e não confere a chave', async () => {
    api.verificarStatusServidor.mockRejectedValue(new TotemApiError('O banco de dados nao esta respondendo.', 503, 'DATABASE_UNAVAILABLE'));

    testar();

    expect(await screen.findByText(/banco de dados não está respondendo/)).toBeTruthy();
    expect(api.verificarTerminal).not.toHaveBeenCalled();
  });

  it.each([
    ['com motivo, mostra o motivo', new TotemApiError('Sem resposta do servidor.', 0, 'NETWORK_OFFLINE'), 'Sem resposta do servidor.'],
    ['sem motivo, o texto padrão', {}, 'Falha ao conectar ao servidor no IP informado.'],
    ['rejeição sem objeto, o texto padrão', undefined, 'Falha ao conectar ao servidor no IP informado.'],
  ])('servidor fora do ar: %s', async (_nome, erro, texto) => {
    api.verificarStatusServidor.mockRejectedValue(erro);
    testar();
    expect(await screen.findByText(texto)).toBeTruthy();
    expect(corDoResultado(texto)).toBe('vermelha');
  });
});
