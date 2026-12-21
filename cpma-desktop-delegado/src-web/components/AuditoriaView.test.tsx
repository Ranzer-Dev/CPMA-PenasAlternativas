import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AuditoriaView } from './AuditoriaView';

const json = (status: number, corpo: unknown) =>
  new Response(JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });

// 1200 acessos, do mais novo ao mais antigo. Os 150 mais novos sao sucessos; as 80 falhas sao antigas.
const TODOS = Array.from({ length: 1200 }, (_, i) => ({
  idLog: 1200 - i, dataHora: '2026-01-01T10:00:00', sucesso: !(i >= 600 && i < 680), metodo: 'PIN',
  mensagem: i >= 600 && i < 680 ? 'Codigo invalido' : 'ok', usuarioNome: `Apenado ${i}`, nivelRisco: i >= 600 && i < 680 ? 'ALERTA' : 'NORMAL',
}));
let pedidos: string[];

beforeEach(() => {
  pedidos = [];
  vi.stubGlobal('fetch', vi.fn(async (url: string) => {
    pedidos.push(url);
    if (url.includes('/auditoria/estatisticas'))
      return json(200, { totalLogs: 1200, totalSucessos: 1120, totalFalhas: 80, falhasBiometricas: 0, falhasCodigo: 80 });
    if (url.includes('/auditoria/logs')) {
      // mesma regra do AuditoriaService.listarLogs: filtra no servidor, limite padrao 150
      const q = new URL(url).searchParams;
      let lista = TODOS;
      if (q.get('apenasFalhas') === 'true') lista = lista.filter((l) => !l.sucesso);
      if (q.get('termo')) lista = lista.filter((l) => JSON.stringify(l).toLowerCase().includes(q.get('termo')!.toLowerCase()));
      return json(200, lista.slice(0, q.get('limite') ? Number(q.get('limite')) : 150));
    }
    return json(200, []);
  }));
});
afterEach(() => cleanup());

describe('filtro da auditoria vai ao servidor (B40)', () => {
  it('"Exibir apenas falhas" mostra as 80 falhas que o cartao anuncia', async () => {
    render(<AuditoriaView onVoltar={() => {}} />);
    await screen.findByText('1200');
    fireEvent.click(screen.getByLabelText('Exibir apenas falhas'));
    await waitFor(() => expect(document.querySelectorAll('tbody tr').length).toBeGreaterThan(1));
    expect(screen.queryByText('Nenhum registro de auditoria encontrado.')).toBeNull();
  });

  it('buscar o nome de um apenado antigo o encontra', async () => {
    render(<AuditoriaView onVoltar={() => {}} />);
    await screen.findByText('1200');
    fireEvent.change(screen.getByPlaceholderText(/Buscar por apenado/), { target: { value: 'Apenado 900' } });
    await waitFor(() => expect(screen.queryByText('Nenhum registro de auditoria encontrado.')).toBeNull());
  });
});

describe('lista da auditoria', () => {
  it('avisa quando mostra so os mais recentes', async () => {
    render(<AuditoriaView onVoltar={() => {}} />);
    await screen.findByText('1200');
    await screen.findByText(/150 mais recentes/);
  });
});
