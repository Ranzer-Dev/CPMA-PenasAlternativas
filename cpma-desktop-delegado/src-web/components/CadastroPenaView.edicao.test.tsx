import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { CadastroPenaView } from './CadastroPenaView';

const JOSE = { idUsuario: 10, nome: 'Jose', codigo: 'PENA-001', cpf: '52998224725' };
const MARIA = { idUsuario: 11, nome: 'Maria', codigo: 'PENA-002', cpf: '11144477735' };
const ESCOLA = { idInstituicao: 3, nome: 'Escola' };
const CRECHE = { idInstituicao: 4, nome: 'Creche' };
const PENA = {
  idPena: 7, usuarioId: 10, usuarioNome: 'Jose', instituicaoPrincipalId: 3, instituicaoPrincipalNome: 'Escola',
  tipoPena: 'PSC', dataInicio: '2026-01-05', dataTermino: '2026-06-01', horasTotais: 100, horasSemanais: 8,
  descricao: 'Processo 123', atividadesAcordadas: 'Pintura', diasSemanaEHorariosDisponivel: 'Terca 08:00', tempoPena: 3.1,
};
const json = (status: number, corpo: unknown) =>
  new Response(JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });

let puts: any[];
let posts: any[];
let penasNoServidor: any[];

beforeEach(() => {
  puts = [];
  posts = [];
  penasNoServidor = [PENA];
  vi.stubGlobal('fetch', vi.fn(async (url: string, init: RequestInit) => {
    if (url.endsWith('/penas/estimativa')) return json(200, { tempoEstimadoMeses: 9, dataTerminoEstimada: '2027-01-01' });
    if (init.method === 'PUT') { puts.push(JSON.parse(init.body as string)); return json(200, PENA); }
    if (init.method === 'POST') { posts.push(JSON.parse(init.body as string)); return json(201, { idPena: 99 }); }
    if (url.endsWith('/penas')) return json(200, penasNoServidor);
    if (url.endsWith('/usuarios')) return json(200, [JOSE, MARIA]);
    if (url.endsWith('/instituicoes')) return json(200, [ESCOLA, CRECHE]);
    return json(200, []);
  }));
});
afterEach(() => cleanup());

async function abrir(props: { idUsuarioPreSelecionado?: number } = {}) {
  const tela = render(<CadastroPenaView onVoltar={() => {}} {...props} />);
  await screen.findByRole('option', { name: /Maria/ });
  await screen.findByText('Penas Registradas');
  return tela.container;
}
const selects = (t: HTMLElement) => t.querySelectorAll<HTMLSelectElement>('select');
const texto = (t: HTMLElement, ph: RegExp) =>
  Array.from(t.querySelectorAll<HTMLInputElement | HTMLTextAreaElement>('input[type="text"],textarea')).find((e) => ph.test(e.placeholder))!;
const number = (t: HTMLElement) => t.querySelectorAll<HTMLInputElement>('input[type="number"]');
const datas = (t: HTMLElement) => t.querySelectorAll<HTMLInputElement>('input[type="date"]');

async function editar(t: HTMLElement) {
  await screen.findByText('Jose', { selector: 'h4' });
  fireEvent.click(screen.getByTitle('Editar'));
  await screen.findByText('Editar Pena Alternativa');
}
async function salvarEdicao(t: HTMLElement) {
  fireEvent.submit(t.querySelector('form')!);
  await waitFor(() => expect(puts).toHaveLength(1));
}

describe('B36: termino antigo na edicao', () => {
  it('mudar as horas totais nao pode mandar o termino calculado para as horas antigas', async () => {
    const t = await abrir();
    await editar(t);
    expect(datas(t)[1].value).toBe('2026-06-01');
    fireEvent.change(number(t)[0], { target: { value: '300' } });
    await salvarEdicao(t);
    expect(puts[0].horasTotais).toBe(300);
    expect(puts[0].dataTermino).not.toBe('2026-06-01');
  });

  it('o termino novo e a estimativa do servidor para as horas novas', async () => {
    const t = await abrir();
    await editar(t);
    fireEvent.change(number(t)[0], { target: { value: '300' } });
    await waitFor(() => expect(datas(t)[1].value).toBe('2027-01-01'));
  });

  it('abrir a edicao mantem o termino gravado, mesmo diferente da estimativa', async () => {
    const t = await abrir();
    await editar(t);
    await new Promise((r) => setTimeout(r, 50));
    expect(datas(t)[1].value).toBe('2026-06-01');
  });

  it('o termino digitado pelo delegado depois de mudar as horas e o que vale', async () => {
    const t = await abrir();
    await editar(t);
    fireEvent.change(number(t)[0], { target: { value: '300' } });
    fireEvent.change(datas(t)[1], { target: { value: '2027-03-10' } });
    await salvarEdicao(t);
    expect(puts[0].dataTermino).toBe('2027-03-10');
  });
});

describe('B38: apagar texto na edicao', () => {
  it('descricao, atividades e dias apagados vao ao servidor como vazio, nao como ausentes', async () => {
    const t = await abrir();
    await editar(t);
    fireEvent.change(texto(t, /Processo n/), { target: { value: '' } });
    fireEvent.change(texto(t, /Pintura, capina/), { target: { value: '' } });
    fireEvent.change(texto(t, /Segunda e Quarta/), { target: { value: '' } });
    await salvarEdicao(t);
    expect('descricao' in puts[0] && puts[0].descricao !== undefined).toBe(true);
    expect(puts[0].atividadesAcordadas).toBeDefined();
    expect(puts[0].diasSemanaEHorariosDisponivel).toBeDefined();
    expect([puts[0].descricao, puts[0].atividadesAcordadas, puts[0].diasSemanaEHorariosDisponivel]).toEqual(['', '', '']);
  });
});

describe('B37: trocar o apenado na edicao', () => {
  it('nao oferece trocar o apenado de uma pena existente (servidor ignora a troca)', async () => {
    const t = await abrir();
    await editar(t);
    expect(selects(t)[0].disabled).toBe(true);
  });
});

describe('B83: excluir a pena que esta no formulario', () => {
  it('a confirmacao de exclusao continua na tela', async () => {
    vi.stubGlobal('confirm', () => true);
    const anterior = vi.mocked(fetch).getMockImplementation()!;
    vi.mocked(fetch).mockImplementation(async (url, init) => {
      if (init?.method !== 'DELETE') return anterior(url, init);
      penasNoServidor = [];
      return new Response(null, { status: 204 });
    });
    const t = await abrir();
    await editar(t);
    fireEvent.click(screen.getByTitle('Excluir'));
    await waitFor(() => expect(screen.queryByText('Jose', { selector: 'h4' })).toBeNull());
    expect(screen.getByText('Pena excluída com sucesso.')).toBeTruthy();
  });
});
