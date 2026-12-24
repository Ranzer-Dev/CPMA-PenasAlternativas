import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { CadastroPenaView } from './CadastroPenaView';

const USUARIO = { idUsuario: 10, nome: 'Jose', codigo: '1a', cpf: '52998224725' };
const INSTITUICAO = { idInstituicao: 3, nome: 'Escola' };
const json = (status: number, corpo: unknown) =>
  new Response(JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });
const semConexao = () => Promise.reject(new TypeError('fetch failed'));

let estimar: () => Promise<Response>;
let salvar: () => Promise<Response>;
let pedidos: any[];
let penas: any[];

beforeEach(() => {
  estimar = async () => json(200, { tempoEstimadoMeses: 3.75, dataTerminoEstimada: '2099-06-01' });
  salvar = async () => json(201, { idPena: 1 });
  pedidos = [];
  penas = [];
  vi.stubGlobal('fetch', vi.fn(async (url: string, init: RequestInit) => {
    if (url.endsWith('/penas/estimativa')) return estimar();
    if (init.method === 'POST') {
      pedidos.push(JSON.parse(init.body as string));
      return salvar();
    }
    if (url.endsWith('/usuarios')) return json(200, [USUARIO]);
    if (url.endsWith('/instituicoes')) return json(200, [INSTITUICAO]);
    return json(200, penas);
  }));
});

afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

async function abrirEmBranco() {
  const tela = render(<CadastroPenaView onVoltar={() => {}} />);
  await screen.findByRole('option', { name: /Jose/ });
  return tela.container;
}

function escolher(tela: HTMLElement, usuario = '10', instituicao = '3') {
  const [doUsuario, daInstituicao] = selecoes(tela);
  fireEvent.change(doUsuario, { target: { value: usuario } });
  fireEvent.change(daInstituicao, { target: { value: instituicao } });
}

async function abrir() {
  const tela = await abrirEmBranco();
  escolher(tela);
  return tela;
}

const selecoes = (tela: HTMLElement) => Array.from(tela.querySelectorAll('select'));

const termino = (tela: HTMLElement) => tela.querySelectorAll<HTMLInputElement>('input[type="date"]')[1];

async function enviar(tela: HTMLElement) {
  const antes = pedidos.length;
  fireEvent.submit(tela.querySelector('form')!);
  await waitFor(() => expect(pedidos).toHaveLength(antes + 1));
}

describe('cadastro de pena', () => {
  it('reenvia com a mesma chave depois de perder a resposta e troca a chave no cadastro seguinte', async () => {
    const tela = await abrir();
    salvar = semConexao;
    await enviar(tela);
    await screen.findByText(/indisponível/);

    salvar = async () => json(201, { idPena: 1 });
    await enviar(tela);
    await screen.findByText('Pena cadastrada com sucesso!');
    escolher(tela);
    await enviar(tela);

    const [perdido, reenvio, seguinte] = pedidos.map((p) => p.chaveIdempotencia);
    expect(perdido).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
    expect(reenvio).toBe(perdido);
    expect(seguinte).not.toBe(perdido);
  });

  it('mostra o termino calculado pelo backend', async () => {
    const tela = await abrir();
    await waitFor(() => expect(termino(tela).value).toBe('2099-06-01'));
    expect(screen.queryByText(/calculado pelo servidor ao salvar/)).toBeNull();
  });

  it('sem estimativa nao inventa data: o campo fica vazio e vai como null', async () => {
    estimar = semConexao;
    const tela = await abrir();
    expect(termino(tela).value).toBe('');
    expect(screen.getByText(/calculado pelo servidor ao salvar/)).toBeTruthy();
    await enviar(tela);
    expect(pedidos[0].dataTermino).toBeNull();
  });

  it('a estimativa atrasada nao troca a data que o delegado digitou', async () => {
    let responder!: (r: Response) => void;
    estimar = () => new Promise((ok) => { responder = ok; });
    const tela = await abrir();
    fireEvent.change(termino(tela), { target: { value: '2099-12-24' } });
    responder(json(200, { tempoEstimadoMeses: 9, dataTerminoEstimada: '2099-06-01' }));
    await screen.findByText(/9 meses/);
    expect(termino(tela).value).toBe('2099-12-24');
  });

  it('termino antes do inicio e recusado sem enviar', async () => {
    const tela = await abrir();
    fireEvent.change(termino(tela), { target: { value: '2020-01-01' } });
    fireEvent.submit(tela.querySelector('form')!);
    await screen.findByText('O término não pode ser antes do início.');
    expect(pedidos).toEqual([]);
  });

  it('abre sem apenado nem instituicao, e salvar assim e recusado', async () => {
    const tela = await abrirEmBranco();
    expect(selecoes(tela).map((x) => x.value)).toEqual(['0', '0']);
    fireEvent.submit(tela.querySelector('form')!);
    await screen.findByText(/Selecione/, { selector: 'div span' });
    expect(pedidos).toEqual([]);
  });

  it('"+ Nova Pena" depois de editar nao fica com o apenado, a instituicao nem os dias da pena editada', async () => {
    penas = [{
      idPena: 5, usuarioId: 10, usuarioNome: 'Jose', instituicaoPrincipalId: 3, instituicaoPrincipalNome: 'Escola', tipoPena: 'PSC',
      dataInicio: '2026-01-10', horasSemanais: 8, horasTotais: 100, tempoPena: 3, diasSemanaEHorariosDisponivel: 'Sexta (14:00 às 18:00)',
    }];
    const tela = await abrirEmBranco();
    fireEvent.click(await screen.findByTitle('Editar'));
    expect(selecoes(tela).map((x) => x.value)).toEqual(['10', '3']);
    fireEvent.click(screen.getByText('+ Nova Pena'));
    expect(selecoes(tela).map((x) => x.value)).toEqual(['0', '0']);
    expect(screen.queryByDisplayValue('Sexta (14:00 às 18:00)')).toBeNull();
  });
});

describe('avisos do formulario (B85)', () => {
  it('campo recusado pelo servidor fica em destaque, com o motivo', async () => {
    salvar = async () => json(422, { status: 422, code: 'VALIDATION_ERROR', message: 'Dados invalidos',
      errors: [{ field: 'horasTotais', message: 'deve ser no maximo 5000' }, { field: 'tipoPena', message: 'nao pode ficar em branco' }] });
    const tela = await abrir();
    await enviar(tela);
    expect(await screen.findByText(/Horas Totais: deve ser no maximo 5000/)).toBeTruthy();
    expect(screen.getByText(/Tipo de Pena: nao pode ficar em branco/)).toBeTruthy();
    const [horasTotais] = Array.from(tela.querySelectorAll<HTMLInputElement>('input[type="number"]'));
    expect(horasTotais.className).toMatch(/border-red-500/);
  });

  it('apagar as horas totais limpa o tempo estimado, em vez de mostrar o anterior', async () => {
    const tela = await abrir();
    expect(await screen.findByText(/15 semanas/)).toBeTruthy();
    const [horasTotais] = Array.from(tela.querySelectorAll<HTMLInputElement>('input[type="number"]'));
    fireEvent.change(horasTotais, { target: { value: '' } });
    expect(screen.queryByText(/15 semanas/)).toBeNull();
    expect(screen.getByText('Informe as horas')).toBeTruthy();
  });
});
