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

describe('risco e taxa na auditoria (B86)', () => {
  const comDados = (estatisticas: unknown, logs: unknown[]) =>
    vi.stubGlobal('fetch', vi.fn(async (url: string) =>
      url.includes('estatisticas') ? json(200, estatisticas) : json(200, url.includes('/auditoria/logs') ? logs : [])));

  it('cada nivel que o servidor grava tem sua etiqueta: ALERTA nao fica cinza como NORMAL', async () => {
    comDados({ totalLogs: 3, totalSucessos: 1, totalFalhas: 2, falhasBiometricas: 1, falhasCodigo: 1 }, [
      { idLog: 3, sucesso: false, metodo: 'FACIAL', mensagem: 'Rosto nao confere', nivelRisco: 'CRITICO' },
      { idLog: 2, sucesso: false, metodo: 'PIN', mensagem: 'Codigo invalido', nivelRisco: 'ALERTA' },
      { idLog: 1, sucesso: true, metodo: 'PIN', mensagem: 'ok', nivelRisco: 'NORMAL' },
    ]);
    render(<AuditoriaView onVoltar={() => {}} />);
    await screen.findByText('Codigo invalido');
    const etiqueta = (nivel: string) => screen.getAllByText(nivel).find((e) => e.tagName === 'SPAN')!.className;
    expect(etiqueta('ALERTA')).toContain('bg-amber-100');
    expect(etiqueta('CRITICO')).toContain('bg-red-100');
    expect(etiqueta('NORMAL')).toContain('bg-slate-100');
  });

  it('um acesso so, que falhou, da 0%; sem nenhum acesso a taxa nao vira NaN', async () => {
    comDados({ totalLogs: 1, totalSucessos: 0, totalFalhas: 1, falhasBiometricas: 0, falhasCodigo: 1 }, []);
    const { unmount } = render(<AuditoriaView onVoltar={() => {}} />);
    expect(await screen.findByText('0%')).toBeTruthy();
    unmount();
    comDados({ totalLogs: 0, totalSucessos: 0, totalFalhas: 0, falhasBiometricas: 0, falhasCodigo: 0 }, []);
    render(<AuditoriaView onVoltar={() => {}} />);
    await screen.findByText('Nenhum registro de auditoria encontrado.');
    expect(screen.queryByText('NaN%')).toBeNull();
    expect(screen.getByText('100%')).toBeTruthy();
  });

  it('199 sucessos em 200 mostram 99%, nao 100%', async () => {
    comDados({ totalLogs: 200, totalSucessos: 199, totalFalhas: 1, falhasBiometricas: 0, falhasCodigo: 1 }, []);
    render(<AuditoriaView onVoltar={() => {}} />);
    expect(await screen.findByText('99%')).toBeTruthy();
    expect(screen.queryByText('100%')).toBeNull();
  });
});
