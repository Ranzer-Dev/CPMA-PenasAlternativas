import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { CadastroInstituicaoView } from './CadastroInstituicaoView';

const json = (status: number, corpo: unknown) =>
  new Response(JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });

let instituicoes: any[];

beforeEach(() => {
  instituicoes = [{ idInstituicao: 5, nome: 'Creche Sol', tipoId: 1, tipoNome: 'Escola' }];
  vi.stubGlobal('confirm', () => true);
  vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
    if (init?.method === 'POST') {
      const nova = { ...JSON.parse(init.body as string), idInstituicao: 6, tipoNome: 'Escola' };
      instituicoes.push(nova);
      return json(201, nova);
    }
    if (init?.method === 'DELETE') {
      instituicoes = instituicoes.filter((i) => !url.endsWith(`/instituicoes/${i.idInstituicao}`));
      return new Response(null, { status: 204 });
    }
    if (url.endsWith('/instituicoes/tipos')) return json(200, [{ idTipo: 1, tipo: 'Escola' }]);
    if (url.endsWith('/instituicoes')) return json(200, instituicoes);
    return json(200, []);
  }));
});
afterEach(() => cleanup());

describe('mensagens depois de salvar ou excluir (B83)', () => {
  it('cadastrar deixa a confirmacao na tela e o formulario limpo', async () => {
    const { container } = render(<CadastroInstituicaoView onVoltar={() => {}} />);
    await screen.findByText('Creche Sol');
    const nome = container.querySelector<HTMLInputElement>('input[placeholder^="Ex: E.M."]')!;
    fireEvent.change(nome, { target: { value: 'Escola Nova' } });
    fireEvent.submit(container.querySelector('form')!);
    await screen.findByText('Escola Nova');
    expect(screen.getByText('Instituição cadastrada com sucesso!')).toBeTruthy();
    expect(nome.value).toBe('');
  });

  it('excluir a instituicao aberta no formulario deixa a confirmacao na tela', async () => {
    render(<CadastroInstituicaoView onVoltar={() => {}} />);
    await screen.findByText('Creche Sol');
    fireEvent.click(screen.getByTitle('Editar'));
    fireEvent.click(screen.getByTitle('Excluir'));
    await waitFor(() => expect(screen.queryByText('Creche Sol')).toBeNull());
    expect(screen.getByText('Instituição excluída com sucesso.')).toBeTruthy();
  });
});

describe('cidade e UF que ninguem informou (B87)', () => {
  it('cadastro novo sugere Votorantim - SP; editar uma instituicao sem cidade mostra vazio', async () => {
    const { container } = render(<CadastroInstituicaoView onVoltar={() => {}} />);
    await screen.findByText('Creche Sol');
    const cidade = () => container.querySelector<HTMLInputElement>('input[placeholder="Votorantim"]')!.value;
    const uf = () => container.querySelector<HTMLInputElement>('input[placeholder="SP"]')!.value;
    expect([cidade(), uf()]).toEqual(['Votorantim', 'SP']);
    fireEvent.click(screen.getByTitle('Editar'));
    await waitFor(() => expect(container.querySelector<HTMLInputElement>('input[placeholder^="Ex: E.M."]')!.value).toBe('Creche Sol'));
    expect([cidade(), uf()]).toEqual(['', '']);
  });
});

describe('erro ao criar tipo (B85)', () => {
  it('a mensagem aparece dentro da janela do novo tipo, nao atras dela', async () => {
    vi.stubGlobal('fetch', vi.fn(async (url: string, init: RequestInit) => {
      if (init?.method === 'POST') return new Response(JSON.stringify({ code: 'TIPO_INSTITUICAO_DUPLICADO', message: 'Ja existe o tipo de instituicao Escola.' }), { status: 409, headers: { 'content-type': 'application/json' } });
      if (url.endsWith('/instituicoes/tipos')) return new Response(JSON.stringify([{ idTipo: 1, tipo: 'Escola' }]), { headers: { 'content-type': 'application/json' } });
      return new Response('[]', { headers: { 'content-type': 'application/json' } });
    }));
    render(<CadastroInstituicaoView onVoltar={() => {}} />);
    fireEvent.click(await screen.findByText('+ Novo Tipo'));
    expect(screen.queryByRole('alert')).toBeNull();
    const janela = document.querySelector('.fixed.inset-0')!;
    fireEvent.change(janela.querySelector('input')!, { target: { value: 'Escola' } });
    fireEvent.submit(janela.querySelector('form')!);
    const msg = await screen.findByText('Ja existe o tipo de instituicao Escola.');
    expect(janela.contains(msg)).toBe(true);

    // fechar e abrir de novo comeca sem o aviso anterior
    fireEvent.click(screen.getByText('Cancelar'));
    fireEvent.click(screen.getByText('+ Novo Tipo'));
    expect(screen.queryByRole('alert')).toBeNull();
  });
});
