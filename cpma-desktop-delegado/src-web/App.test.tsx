import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { App } from './App';

const json = (corpo: unknown) =>
  new Response(JSON.stringify(corpo), { status: 200, headers: { 'content-type': 'application/json' } });
const USUARIOS = [
  { idUsuario: 1, nome: 'Alice Ferreira', codigo: 'PENA-001', cpf: '52998224725' },
  { idUsuario: 5, nome: 'Zeca Souza', codigo: 'PENA-005', cpf: '39053344705' },
];
let usuarios: typeof USUARIOS = USUARIOS;
let sessaoVencida = false;

beforeEach(() => {
  usuarios = USUARIOS;
  sessaoVencida = false;
  localStorage.setItem('cpma_admin_session', JSON.stringify({ adminId: 1, nome: 'Delegacia', cpf: '1', nivelPermissao: 1, token: 't' }));
  localStorage.setItem('cpma_jwt_token', 't');
  vi.stubGlobal('fetch', vi.fn(async (url: string) => {
    if (url.endsWith('/auth/login')) return json({ adminId: 2, nome: 'Outra', cpf: '2', nivelPermissao: 1, token: 'u' });
    if (sessaoVencida) return new Response(JSON.stringify({ message: 'Token expirado' }), { status: 401, headers: { 'content-type': 'application/json' } });
    if (url.endsWith('/usuarios')) return json(usuarios);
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

function buscarNoTopo(termo: string) {
  const busca = document.querySelector<HTMLInputElement>('header input[type="text"]')!;
  fireEvent.change(busca, { target: { value: termo } });
  fireEvent.submit(busca.closest('form')!);
}

async function abrirFicha(nome: string) {
  render(<App />);
  await screen.findByText('Painel de Controle', { selector: 'h2' });
  buscarNoTopo(nome);
  await screen.findByText(nome, { selector: 'p.font-bold' });
}

const fichaAberta = () => screen.queryByText('Lançar Ponto') !== null;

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

describe('busca do topo do painel', () => {
  async function buscarDoInicio(termo: string) {
    render(<App />);
    await screen.findByText('Painel de Controle', { selector: 'h2' });
    buscarNoTopo(termo);
  }

  it('codigo com letras nao e comparado com o CPF de outra pessoa', async () => {
    usuarios = [{ idUsuario: 9, nome: 'Bruno Lima', codigo: '9a', cpf: '10050000000' }, ...USUARIOS];
    await buscarDoInicio('PENA-005');
    await screen.findByText('Zeca Souza', { selector: 'p.font-bold' });
    expect(screen.queryByText('Bruno Lima')).toBeNull();
  });

  it('codigo exato vale mais que codigo que so o contem', async () => {
    usuarios = [{ idUsuario: 9, nome: 'Bruno Lima', codigo: '11a', cpf: '10050000000' },
      { idUsuario: 4, nome: 'Carla Dias', codigo: '1a', cpf: '11144477735' }];
    await buscarDoInicio('1a');
    await screen.findByText('Carla Dias', { selector: 'p.font-bold' });
    expect(fichaAberta()).toBe(true);
  });

  it('com mais de um apenado mostra a lista e nao abre ficha nenhuma', async () => {
    usuarios = [{ idUsuario: 9, nome: 'Bruno Lima', codigo: '1a', cpf: '10050000000' },
      { idUsuario: 4, nome: 'Carla Dias', codigo: '1a', cpf: '11144477735' }, ...USUARIOS];
    await buscarDoInicio('1a');
    await screen.findByText(/Resultados Encontrados \(2\)/);
    expect(screen.getByText('Bruno Lima')).toBeTruthy();
    expect(screen.getByText('Carla Dias')).toBeTruthy();
    expect(fichaAberta()).toBe(false);

    fireEvent.click(screen.getByText('Carla Dias'));
    await screen.findByText('Carla Dias', { selector: 'p.font-bold' });
    expect(fichaAberta()).toBe(true);
  });

  it('da ficha de alguem, a busca com varios resultados troca a ficha pela lista', async () => {
    usuarios = [{ idUsuario: 9, nome: 'Bruno Lima', codigo: '1a', cpf: '10050000000' },
      { idUsuario: 4, nome: 'Carla Dias', codigo: '1a', cpf: '11144477735' }, ...USUARIOS];
    await abrirFicha('Zeca Souza');
    buscarNoTopo('1a');
    await screen.findByText(/Resultados Encontrados \(2\)/);
    expect(fichaAberta()).toBe(false);
  });

  it('sem resultado avisa que nao encontrou', async () => {
    await buscarDoInicio('Fulano Inexistente');
    await screen.findByText(/Nenhum apenado encontrado/);
    expect(fichaAberta()).toBe(false);
  });

  it('CPF so com numeros, com ou sem pontos, encontra a pessoa', async () => {
    await buscarDoInicio('390.533.447-05');
    await screen.findByText('Zeca Souza', { selector: 'p.font-bold' });
  });

  it('voltar da ficha aberta pela busca nao reabre a mesma ficha', async () => {
    await abrirFicha('Zeca Souza');
    fireEvent.click(screen.getByText('Voltar à Busca'));
    await screen.findByText('Painel de Controle', { selector: 'h2' });
    await new Promise((r) => setTimeout(r, 50));
    expect(fichaAberta()).toBe(false);
  });
});

describe('sessao expirada (B34)', () => {
  it('o 401 volta ao login com o aviso, e quem entra depois comeca do zero', async () => {
    await abrirFicha('Zeca Souza');
    sessaoVencida = true;
    buscarNoTopo('Alice');
    await screen.findByText(/sessão expirou/i);
    expect(document.querySelector('aside')).toBeNull();

    sessaoVencida = false;
    const form = document.querySelector('form')!;
    fireEvent.change(form.querySelector('input:not([type="password"])')!, { target: { value: '52998224725' } });
    fireEvent.change(form.querySelector('input[type="password"]')!, { target: { value: 'segredo' } });
    fireEvent.submit(form);
    await screen.findByText('Painel de Controle', { selector: 'h2' });
    expect(document.querySelector<HTMLInputElement>('header input[type="text"]')!.value).toBe('');
    expect(screen.queryByText(/sessão expirou/i)).toBeNull();
  });

  it('sair pelo menu nao mostra o aviso de sessao expirada', async () => {
    await abrirFicha('Zeca Souza');
    fireEvent.click(within(document.querySelector('aside')!).getByTitle('Encerrar Sessão'));
    await waitFor(() => expect(document.querySelector('aside')).toBeNull());
    expect(screen.queryByText(/sessão expirou/i)).toBeNull();
  });
});
