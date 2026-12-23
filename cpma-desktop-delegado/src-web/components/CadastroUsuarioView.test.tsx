import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { CadastroUsuarioView } from './CadastroUsuarioView';

const json = (status: number, corpo: unknown) =>
  new Response(JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });
const apenado = (id: number, nome: string, cpf: string) => ({ idUsuario: id, codigo: `PENA-00${id}`, nome, cpf, versao: 0 });

let servidor: any[];
let posts: any[];
let avisoFoto: string | undefined;
let listaFalha: boolean;
let puts: any[];

beforeEach(() => {
  servidor = [apenado(1, 'Jose', '52998224725'), apenado(2, 'Maria', '11144477735'), apenado(3, 'Ana', '39053344705')];
  posts = [];
  avisoFoto = undefined;
  listaFalha = false;
  puts = [];
  vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
    if (init?.method === 'POST') {
      const corpo = JSON.parse(init.body as string);
      posts.push(corpo);
      const salvo = { ...corpo, idUsuario: servidor.length + 1, versao: 0 };
      servidor.push(salvo);
      return json(201, { ...salvo, avisoFoto });
    }
    if (init?.method === 'PUT') {
      const corpo = JSON.parse(init.body as string);
      puts.push(corpo);
      return json(200, { ...corpo, idUsuario: Number(url.match(/(\d+)$/)?.[1]), versao: 1 });
    }
    if (init?.method === 'DELETE') {
      servidor = servidor.filter((u) => !url.endsWith(`/usuarios/${u.idUsuario}`));
      return new Response(null, { status: 204 });
    }
    if (url.endsWith('/usuarios')) return listaFalha ? json(500, { message: 'Lista indisponivel' }) : json(200, servidor);
    const id = Number(url.match(/\/usuarios\/(\d+)$/)?.[1]);
    return json(200, servidor.find((u) => u.idUsuario === id) ?? {});
  }));
});
afterEach(() => cleanup());

async function abrir(usuarioParaEditar?: any) {
  const tela = render(<CadastroUsuarioView adminId={1} usuarioParaEditar={usuarioParaEditar} onVoltar={() => {}} onSalvo={() => {}} />);
  await screen.findByText('Maria');
  return tela.container;
}
const codigo = (t: HTMLElement) => t.querySelector<HTMLInputElement>('input.font-mono.text-center')!;
const nomeNoFormulario = (t: HTMLElement) => t.querySelector<HTMLInputElement>('input[placeholder^="Ex: Jo"]')!.value;

async function cadastrar(t: HTMLElement, nome: string, cpf: string) {
  fireEvent.change(t.querySelector('input[placeholder^="Ex: Jo"]')!, { target: { value: nome } });
  fireEvent.change(t.querySelector('input[placeholder="000.000.000-00"]')!, { target: { value: cpf } });
  fireEvent.submit(t.querySelector('form')!);
  await screen.findByText('Apenado cadastrado com sucesso!');
}

describe('cadastros seguidos (B81)', () => {
  it('depois de cadastrar, sugere o codigo seguinte, e o segundo cadastro usa esse codigo', async () => {
    const t = await abrir();
    await waitFor(() => expect(codigo(t).value).toBe('PENA-004'));
    await cadastrar(t, 'Pedro', '16899535009');
    expect(codigo(t).value).toBe('PENA-005');
    await cadastrar(t, 'Paulo', '12345678909');
    expect(posts.map((p) => p.codigo)).toEqual(['PENA-004', 'PENA-005']);
    expect(codigo(t).value).toBe('PENA-006');
  });

  it('abrir um apenado para edicao mantem o codigo dele depois que a lista chega', async () => {
    const t = await abrir(servidor[1]);
    await waitFor(() => expect(nomeNoFormulario(t)).toBe('Maria'));
    expect(codigo(t).value).toBe('PENA-002');
  });

  it('editar pela lista e salvar nao troca o codigo do apenado pelo proximo sugerido', async () => {
    const t = await abrir();
    fireEvent.click(screen.getAllByTitle('Editar')[1]);
    await waitFor(() => expect(codigo(t).value).toBe('PENA-002'));
    fireEvent.click(screen.getByText('Salvar Alterações'));
    await screen.findByText('Apenado atualizado com sucesso!');
    expect(codigo(t).value).toBe('PENA-002');
  });
});

describe('mensagens depois de salvar ou excluir (B83)', () => {
  it('a confirmacao do cadastro continua na tela e o formulario volta limpo', async () => {
    const t = await abrir();
    await cadastrar(t, 'Pedro', '16899535009');
    await screen.findAllByText('Pedro');
    expect(screen.getByText('Apenado cadastrado com sucesso!')).toBeTruthy();
    expect(t.querySelector<HTMLInputElement>('input[placeholder^="Ex: Jo"]')!.value).toBe('');
  });

  it('o aviso de foto nao conferida tambem continua depois de um cadastro novo', async () => {
    avisoFoto = 'O servico facial nao respondeu: a foto foi salva sem conferir se ha um rosto.';
    const t = await abrir();
    await cadastrar(t, 'Pedro', '16899535009');
    expect(screen.getByText(/foto foi salva sem conferir/)).toBeTruthy();
  });

  it('excluir o apenado aberto no formulario deixa a confirmacao na tela', async () => {
    vi.stubGlobal('confirm', () => true);
    await abrir();
    fireEvent.click(screen.getAllByTitle('Editar')[0]);
    await screen.findByText('Salvar Alterações');
    fireEvent.click(screen.getAllByTitle('Excluir')[0]);
    await waitFor(() => expect(screen.queryByText('Jose')).toBeNull());
    expect(screen.getByText('Apenado excluído com sucesso.')).toBeTruthy();
  });

  it('excluir outro apenado nao limpa o formulario que esta aberto', async () => {
    vi.stubGlobal('confirm', () => true);
    const t = await abrir();
    fireEvent.click(screen.getAllByTitle('Editar')[1]);
    await waitFor(() => expect(nomeNoFormulario(t)).toBe('Maria'));
    fireEvent.click(screen.getAllByTitle('Excluir')[0]);
    await screen.findByText('Apenado excluído com sucesso.');
    expect(nomeNoFormulario(t)).toBe('Maria');
    expect(screen.getByText('Salvar Alterações')).toBeTruthy();
  });

  it('excluir o apenado aberto limpa o formulario', async () => {
    vi.stubGlobal('confirm', () => true);
    const t = await abrir();
    fireEvent.click(screen.getAllByTitle('Editar')[1]);
    await waitFor(() => expect(nomeNoFormulario(t)).toBe('Maria'));
    fireEvent.click(screen.getAllByTitle('Excluir')[1]);
    await screen.findByText('Apenado excluído com sucesso.');
    expect(nomeNoFormulario(t)).toBe('');
  });

  it('se a lista nao recarregar depois de cadastrar ou excluir, a confirmacao aparece mesmo assim', async () => {
    vi.stubGlobal('confirm', () => true);
    const t = await abrir();
    listaFalha = true;
    await cadastrar(t, 'Pedro', '16899535009');
    expect(nomeNoFormulario(t)).toBe('');

    fireEvent.click(screen.getAllByTitle('Editar')[0]);
    await waitFor(() => expect(nomeNoFormulario(t)).toBe('Jose'));
    fireEvent.click(screen.getAllByTitle('Excluir')[0]);
    expect(await screen.findByText('Apenado excluído com sucesso.')).toBeTruthy();
    expect(nomeNoFormulario(t)).toBe('');
  });
});

describe('filtro da lista (B82)', () => {
  const filtrar = (t: HTMLElement, termo: string) =>
    fireEvent.change(t.querySelector('input[placeholder^="Filtrar"]')!, { target: { value: termo } });

  it('um nome mostra so quem tem esse nome', async () => {
    const t = await abrir();
    filtrar(t, 'maria');
    expect(screen.getByText('Maria')).toBeTruthy();
    expect(screen.queryByText('Jose')).toBeNull();
    expect(screen.queryByText('Ana')).toBeNull();
  });

  it('um pedaco de CPF ainda acha pelo CPF, e o filtro vazio mostra todos', async () => {
    const t = await abrir();
    filtrar(t, '390.533');
    expect(screen.getByText('Ana')).toBeTruthy();
    expect(screen.queryByText('Maria')).toBeNull();
    filtrar(t, '');
    expect(screen.getByText('Jose')).toBeTruthy();
    expect(screen.getByText('Maria')).toBeTruthy();
  });
});

describe('cidade, UF e nacionalidade que ninguem informou (B87)', () => {
  const campo = (t: HTMLElement, ph: string) => t.querySelector<HTMLInputElement>(`input[placeholder="${ph}"]`)!;

  it('cadastro novo sugere Votorantim - SP', async () => {
    const t = await abrir();
    expect(campo(t, 'Votorantim').value).toBe('Votorantim');
    expect(campo(t, 'SP').value).toBe('SP');
  });

  it('editar quem nao tem cidade, UF nem nacionalidade mostra vazio e salva sem inventar', async () => {
    const t = await abrir();
    fireEvent.click(screen.getAllByTitle('Editar')[1]);
    await waitFor(() => expect(nomeNoFormulario(t)).toBe('Maria'));
    expect(campo(t, 'Votorantim').value).toBe('');
    expect(campo(t, 'SP').value).toBe('');
    fireEvent.click(screen.getByText('Salvar Alterações'));
    await screen.findByText('Apenado atualizado com sucesso!');
    expect([puts[0].cidade, puts[0].uf, puts[0].nacionalidade]).toEqual([undefined, undefined, undefined]);
  });

  it('editar quem tem cidade e nacionalidade manda as mesmas', async () => {
    servidor[1] = { ...servidor[1], cidade: 'Sorocaba', uf: 'SP', nacionalidade: 'Boliviana' };
    const t = await abrir();
    fireEvent.click(screen.getAllByTitle('Editar')[1]);
    await waitFor(() => expect(campo(t, 'Votorantim').value).toBe('Sorocaba'));
    fireEvent.click(screen.getByText('Salvar Alterações'));
    await screen.findByText('Apenado atualizado com sucesso!');
    expect([puts[0].cidade, puts[0].uf, puts[0].nacionalidade]).toEqual(['Sorocaba', 'SP', 'Boliviana']);
  });
});
