import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { App } from './App';

const json = (corpo: unknown) =>
  new Response(JSON.stringify(corpo), { status: 200, headers: { 'content-type': 'application/json' } });
const USUARIOS = [
  { idUsuario: 1, nome: 'Alice Ferreira', codigo: 'PENA-001', cpf: '52998224725' },
  { idUsuario: 5, nome: 'Zeca Souza', codigo: 'PENA-005', cpf: '39053344705' },
];

beforeEach(() => {
  localStorage.setItem('cpma_admin_session', JSON.stringify({ adminId: 1, nome: 'Delegacia', cpf: '1', nivelPermissao: 1, token: 't' }));
  localStorage.setItem('cpma_jwt_token', 't');
  vi.stubGlobal('fetch', vi.fn(async (url: string) => {
    if (url.endsWith('/usuarios')) return json(USUARIOS);
    if (url.endsWith('/instituicoes')) return json([{ idInstituicao: 3, nome: 'Escola' }]);
    if (url.endsWith('/totem/status')) return json({ status: 'UP' });
    return json([]);
  }));
});
afterEach(() => {
  cleanup();
  localStorage.clear();
});

const menu = (nome: string) => fireEvent.click(within(document.querySelector('aside')!).getByText(nome));
const apenadoEscolhido = () => document.querySelector<HTMLSelectElement>('main select')!.value;

async function abrirFicha(nome: string) {
  render(<App />);
  await screen.findByText('Painel de Controle', { selector: 'h2' });
  const busca = document.querySelector<HTMLInputElement>('header input[type="text"]')!;
  fireEvent.change(busca, { target: { value: nome } });
  fireEvent.submit(busca.closest('form')!);
  await screen.findByText(nome, { selector: 'p.font-bold' });
}

async function voltar() {
  fireEvent.click(screen.getByText('Voltar'));
  await screen.findByText('Painel de Controle', { selector: 'h2' });
}

describe('o menu nao abre a tela com o apenado da navegacao anterior', () => {
  it.each(['Frequência / Ponto', 'Penas Alternativas'])('depois de lancar ponto pela ficha, "%s" abre sem ninguem', async (tela) => {
    await abrirFicha('Zeca Souza');
    fireEvent.click(screen.getByText('Lançar Ponto'));
    await waitFor(() => expect(apenadoEscolhido()).toBe('5'));
    await voltar();

    menu(tela);
    await screen.findByRole('option', { name: /Alice/ });
    expect(apenadoEscolhido()).toBe('0');
  });

  it('depois de editar uma ficha, "Apenados" abre o cadastro em branco', async () => {
    await abrirFicha('Alice Ferreira');
    fireEvent.click(screen.getByText('Editar Ficha'));
    await screen.findByText('Editar Cadastro do Apenado');
    await voltar();

    menu('Apenados');
    await screen.findByText('Dados Pessoais e Cadastrais');
    expect(screen.queryByText('Editar Cadastro do Apenado')).toBeNull();
  });
});
