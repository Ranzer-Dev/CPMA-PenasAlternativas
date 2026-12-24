import { act, cleanup, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { HeaderSaaS } from './HeaderSaaS';
import { api, ApiError } from '../services/api';

vi.mock('../services/api', async (original) => {
  const real = await original<typeof import('../services/api')>();
  return { ...real, api: { ...real.api, get: vi.fn() } };
});

const get = vi.mocked(api.get);

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

function montar() {
  render(
    <HeaderSaaS currentView="dashboard" onNavigate={() => {}} termoBusca="" onTermoBuscaChange={() => {}} onBuscarSubmit={() => {}} />,
  );
}

describe('HeaderSaaS: estado do servidor (B61)', () => {
  it('antes da primeira resposta mostra "Verificando", não "Ativo"', () => {
    get.mockReturnValue(new Promise(() => {}));
    montar();
    expect(screen.getByText(/Verificando servidor/)).toBeTruthy();
    expect(screen.queryByText(/Ativo/)).toBeNull();
    expect(screen.queryByText(/fora do ar/)).toBeNull();
  });

  it('servidor com banco respondendo: banco ativo', async () => {
    get.mockResolvedValue({ status: 'UP', service: 'cpma-backend', database: 'PostgreSQL' });
    montar();
    expect(await screen.findByText('PostgreSQL Ativo')).toBeTruthy();
    expect(screen.queryByText(/fora do ar/)).toBeNull();
  });

  it('503 DATABASE_UNAVAILABLE: banco fora, não "API Offline"', async () => {
    get.mockRejectedValue(new ApiError('O banco de dados nao esta respondendo.', 503, 'DATABASE_UNAVAILABLE'));
    montar();
    expect(await screen.findByText(/Banco de dados fora do ar/)).toBeTruthy();
    expect(screen.queryByText(/API Offline/)).toBeNull();
  });

  it('sem resposta: API offline', async () => {
    get.mockRejectedValue(new ApiError('sem rede', 0, 'NETWORK_ERROR'));
    montar();
    await act(async () => {});
    expect(await screen.findByText(/API Offline/)).toBeTruthy();
  });
});
