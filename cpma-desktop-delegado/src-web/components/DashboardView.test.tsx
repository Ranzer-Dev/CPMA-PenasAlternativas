import { cleanup, render, screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { DashboardView } from './DashboardView';

const json = (status: number, corpo: unknown) =>
  new Response(JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });
afterEach(() => cleanup());

const abrir = () => render(<DashboardView onNavigate={() => {}} onSelecionarApenado={() => {}} />);
const contagens = () => Array.from(document.querySelectorAll('span.text-3xl')).map((e) => e.textContent);

describe('cartoes do inicio (B91)', () => {
  it('servidor sem nenhum cadastro mostra 0 nos tres, e nao "-"', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => json(200, [])));
    abrir();
    await waitFor(() => expect(contagens()).toEqual(['0', '0', '0']));
  });

  it('quando a carga falha, os cartoes mostram "-" e nao 0', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => json(500, { message: 'banco fora' })));
    abrir();
    await screen.findByText('banco fora');
    expect(contagens()).toEqual(['-', '-', '-']);
  });

  it('com a carga feita, mostram as contagens; o cartao de penas diz que conta todas as cadastradas', async () => {
    const penas = [{ idPena: 1 }, { idPena: 2 }];
    vi.stubGlobal('fetch', vi.fn(async (url: string) => {
      if (url.endsWith('/penas')) return json(200, penas);
      if (url.endsWith('/usuarios')) return json(200, [{ idUsuario: 1, nome: 'Jose', codigo: 'PENA-001', cpf: '52998224725' }]);
      return json(200, []);
    }));
    abrir();
    await waitFor(() => expect(contagens()).toEqual(['1', '2', '0']));
    expect(screen.getByText('Penas cadastradas')).toBeTruthy();
    expect(screen.queryByText('Em Cumprimento')).toBeNull();
  });
});
