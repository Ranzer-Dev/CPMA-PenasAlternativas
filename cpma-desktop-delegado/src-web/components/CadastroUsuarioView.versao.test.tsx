import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { CadastroUsuarioView } from './CadastroUsuarioView';
import { Usuario } from '../types';

const json = (status: number, corpo: unknown) =>
  new Response(JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });
const MARIA: Usuario = { idUsuario: 2, codigo: '2a', nome: 'Maria', cpf: '11144477735', versao: 3 };
afterEach(() => cleanup());

const corposDosPuts = (fetchMock: ReturnType<typeof vi.fn>) =>
  fetchMock.mock.calls.filter(([, init]) => init?.method === 'PUT').map(([, init]) => JSON.parse(init.body));

describe('formulario aberto antes de outra alteracao (B59)', () => {
  it('a edicao manda a versao que abriu e, depois de salvar, a versao nova', async () => {
    let versao = 3;
    const fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
      if (init?.method === 'PUT') return json(200, { ...MARIA, versao: ++versao });
      return url.endsWith('/usuarios') ? json(200, [MARIA]) : json(200, MARIA);
    });
    vi.stubGlobal('fetch', fetchMock);
    render(<CadastroUsuarioView adminId={1} usuarioParaEditar={MARIA} onVoltar={() => {}} onSalvo={() => {}} />);
    await screen.findAllByText('Maria');

    fireEvent.click(screen.getByText('Salvar Alterações'));
    await screen.findByText('Apenado atualizado com sucesso!');
    fireEvent.click(screen.getByText('Salvar Alterações'));

    await waitFor(() => expect(corposDosPuts(fetchMock).map((c) => c.versao)).toEqual([3, 4]));
  });

  it('se outra gravacao veio antes, mostra o motivo do servidor', async () => {
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      if (init?.method === 'PUT') {
        return json(409, { code: 'EDICAO_DESATUALIZADA', message: 'Este apenado foi alterado depois que o formulario foi aberto.' });
      }
      return url.endsWith('/usuarios') ? json(200, [MARIA]) : json(200, MARIA);
    }));
    render(<CadastroUsuarioView adminId={1} usuarioParaEditar={MARIA} onVoltar={() => {}} onSalvo={() => {}} />);
    await screen.findAllByText('Maria');

    fireEvent.click(screen.getByText('Salvar Alterações'));

    expect(await screen.findByText(/alterado depois que o formulario foi aberto/)).toBeTruthy();
  });
});
