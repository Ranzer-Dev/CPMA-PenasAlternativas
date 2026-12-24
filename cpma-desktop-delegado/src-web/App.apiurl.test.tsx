import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { App } from './App';

const json = (status: number, corpo: unknown) =>
  new Response(JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });
afterEach(() => { cleanup(); localStorage.clear(); });

describe('B92: endereco da API vindo do Electron', () => {
  it('as primeiras chamadas depois de restaurar a sessao ja usam CPMA_API_URL', async () => {
    localStorage.setItem('cpma_admin_session', JSON.stringify({ adminId: 1, nome: 'D', cpf: '1', nivelPermissao: 1, token: 't' }));
    (window as any).electronAPI = {
      getApiBaseUrl: () => new Promise((ok) => setTimeout(() => ok('http://192.168.0.10:8080/api/v1'), 20)), // IPC assincrono
    };
    const urls: string[] = [];
    vi.stubGlobal('fetch', vi.fn(async (url: string) => { urls.push(url); return json(200, []); }));
    render(<App />);
    await screen.findByText('Painel de Controle', { selector: 'h2' });
    await new Promise((r) => setTimeout(r, 100));
    const dashboard = urls.filter((u) => /\/(usuarios|instituicoes|penas)$/.test(u));
    expect(dashboard.length).toBeGreaterThan(0);
    expect(dashboard.filter((u) => u.startsWith('http://127.0.0.1'))).toEqual([]);
  });
});
