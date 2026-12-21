import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { AcoesDosAdministradores, LIMITE_EVENTOS } from './AcoesDosAdministradores';

const json = (status: number, corpo: unknown) =>
  new Response(JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });
afterEach(() => cleanup());

describe('acoes dos administradores na auditoria (B19)', () => {
  it('mostra quem fez, a acao em portugues e os detalhes', async () => {
    const fetchMock = vi.fn(async (_url: string) => json(200, [
      { idEvento: 2, dataHora: '2026-12-20T13:00:00Z', acao: 'PENA_EDITADA', idAdmin: 1, adminNome: 'Ana', idPena: 7, detalhes: 'Antes: 100h. Depois: 120h' },
      { idEvento: 1, dataHora: '2026-12-20T12:00:00Z', acao: 'SENHA_TROCADA', idAdmin: 1, adminNome: 'Ana', detalhes: 'Senha trocada' },
    ]));
    vi.stubGlobal('fetch', fetchMock);
    render(<AcoesDosAdministradores />);
    expect(await screen.findByText('Pena editada')).toBeTruthy();
    expect(screen.getByText('Senha trocada', { selector: 'td.whitespace-nowrap' })).toBeTruthy();
    expect(screen.getByText('Antes: 100h. Depois: 120h')).toBeTruthy();
    expect(String(fetchMock.mock.calls[0][0])).toContain('/auditoria/eventos?limite=150');
  });

  it('falha ao carregar aparece como erro, e nao como lista vazia', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => json(500, { message: 'falhou' })));
    render(<AcoesDosAdministradores />);
    expect(await screen.findByText(/falhou|Não foi possível/)).toBeTruthy();
    expect(screen.queryByText('Nenhuma ação registrada.')).toBeNull();
  });

  it('lista vazia avisa que nada foi registrado', async () => {
    vi.stubGlobal('fetch', vi.fn(async (_url: string) => json(200, [])));
    render(<AcoesDosAdministradores />);
    expect(await screen.findByText('Nenhuma ação registrada.')).toBeTruthy();
  });

  it('no limite avisa que so as mais recentes aparecem; acao desconhecida sai com o codigo', async () => {
    const muitos = Array.from({ length: LIMITE_EVENTOS }, (_, i) => ({
      idEvento: i + 1, dataHora: '2026-12-20T12:00:00Z', acao: 'ACAO_NOVA', idAdmin: 1, adminNome: 'Ana', detalhes: '',
    }));
    vi.stubGlobal('fetch', vi.fn(async (_url: string) => json(200, muitos)));
    render(<AcoesDosAdministradores />);
    expect(await screen.findByText(`Mostrando as ${LIMITE_EVENTOS} mais recentes.`)).toBeTruthy();
    expect(screen.getAllByText('ACAO_NOVA')).toHaveLength(LIMITE_EVENTOS);
    expect(screen.queryByText('Nenhuma ação registrada.')).toBeNull();
  });
});
