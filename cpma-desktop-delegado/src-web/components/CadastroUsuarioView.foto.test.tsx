import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { CadastroUsuarioView } from './CadastroUsuarioView';
import { Usuario } from '../types';

const json = (status: number, corpo: unknown) =>
  new Response(JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });

const COM_FOTO: Usuario = { idUsuario: 2, codigo: '2a', nome: 'Maria', cpf: '11144477735', foto: 'data:image/jpeg;base64,QUFB' };
let fetchMock: ReturnType<typeof vi.fn>;

beforeEach(() => {
  fetchMock = vi.fn(async (url: string) => (url.endsWith('/usuarios') ? json(200, [COM_FOTO]) : json(200, COM_FOTO)));
  vi.stubGlobal('fetch', fetchMock);
});
afterEach(() => cleanup());

function corpoDoPut(): Record<string, unknown> {
  const put = fetchMock.mock.calls.find(([, init]) => init?.method === 'PUT');
  expect(put).toBeDefined();
  return JSON.parse(put![1].body);
}

async function editar(usuario: Usuario = COM_FOTO) {
  render(<CadastroUsuarioView adminId={1} usuarioParaEditar={usuario} onVoltar={() => {}} onSalvo={() => {}} />);
  await screen.findAllByText('Maria');
}

describe('remover a foto do apenado (B20)', () => {
  it('Remover e salvar manda a foto vazia, que o servidor entende como remocao', async () => {
    await editar();
    fireEvent.click(screen.getByText('Remover'));
    fireEvent.click(screen.getByText('Salvar Alterações'));
    await waitFor(() => expect(corpoDoPut().foto).toBe(''));
  });

  it('salvar sem clicar em Remover nao manda remocao, mesmo sem foto na tela', async () => {
    await editar({ ...COM_FOTO, foto: undefined });
    fireEvent.click(screen.getByText('Salvar Alterações'));
    await waitFor(() => expect(corpoDoPut()).not.toHaveProperty('foto'));
  });
});

describe('a lista vem sem foto (B45)', () => {
  it('editar pela lista busca o apenado pelo id e mostra a foto', async () => {
    fetchMock.mockImplementation(async (url: string) =>
      url.endsWith('/usuarios') ? json(200, [{ ...COM_FOTO, foto: undefined, temFoto: true }]) : json(200, COM_FOTO));
    render(<CadastroUsuarioView adminId={1} onVoltar={() => {}} onSalvo={() => {}} />);
    await screen.findByText('Maria');
    fireEvent.click(screen.getByTitle('Editar'));
    await waitFor(() => expect(fetchMock.mock.calls.some(([url]) => String(url).endsWith('/usuarios/2'))).toBe(true));
    expect(await screen.findByText('Remover')).toBeTruthy();
  });
});

describe('foto que o servico facial nao conferiu (B46)', () => {
  it('o cadastro salva e a tela avisa', async () => {
    fetchMock.mockImplementation(async (url: string, init?: RequestInit) =>
      url.endsWith('/usuarios') && init?.method !== 'PUT' && init?.method !== 'POST'
        ? json(200, [COM_FOTO])
        : json(200, { ...COM_FOTO, avisoFoto: 'O servico facial nao respondeu: a foto foi salva sem conferir se ha um rosto.' }));
    await editar();
    fireEvent.click(screen.getByText('Remover'));
    fireEvent.click(screen.getByText('Salvar Alterações'));
    expect(await screen.findByText(/foto foi salva sem conferir/)).toBeTruthy();
  });
});
