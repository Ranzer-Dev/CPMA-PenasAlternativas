import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { CadastroRegistroDeTrabalhoView } from './CadastroRegistroDeTrabalhoView';

const json = (status: number, corpo: unknown) =>
  new Response(JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });
const USUARIOS = [
  { idUsuario: 10, nome: 'Jose', codigo: 'PENA-001', cpf: '52998224725' },
  { idUsuario: 11, nome: 'Maria', codigo: 'PENA-002', cpf: '11144477735' },
];
const INSTITUICOES = [{ idInstituicao: 3, nome: 'Escola' }, { idInstituicao: 4, nome: 'Creche' }];
const PENA_A = { idPena: 7, usuarioId: 10, tipoPena: 'PSC', horasTotais: 100, instituicaoPrincipalId: 3, dataInicio: '2020-01-01' };
const PENA_B = { ...PENA_A, idPena: 8, horasTotais: 50, instituicaoPrincipalId: 4, dataInicio: '2021-01-01' };

let posts: any[];
let penasDe: Record<string, unknown[]>;
let respostas: Array<[number, unknown]>;
let penasFalham = false;

beforeEach(() => {
  posts = [];
  respostas = [];
  penasFalham = false;
  penasDe = { 10: [PENA_A], 11: [] };
  vi.stubGlobal('fetch', vi.fn(async (url: string, init: RequestInit) => {
    if (init.method === 'POST') {
      posts.push(JSON.parse(init.body as string));
      return json(...(respostas.shift() ?? [201, { idRegistro: posts.length }]));
    }
    const penas = url.match(/\/penas\/usuario\/(\d+)$/);
    if (penas) return penasFalham ? json(500, { message: 'Erro interno' }) : json(200, penasDe[penas[1]]);
    if (url.endsWith('/usuarios')) return json(200, USUARIOS);
    return json(200, INSTITUICOES);
  }));
});
afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

async function abrir(props: Partial<React.ComponentProps<typeof CadastroRegistroDeTrabalhoView>> = {}) {
  const { container } = render(<CadastroRegistroDeTrabalhoView onVoltar={() => {}} {...props} />);
  await screen.findByRole('option', { name: /Maria/ });
  const [apenado, pena, instituicao] = Array.from(container.querySelectorAll('select'));
  const horarios = () => Array.from(container.querySelectorAll<HTMLInputElement>('input[type="time"]'));
  return { apenado, pena, instituicao, horarios };
}
const salvar = () => fireEvent.click(screen.getByText('Confirmar e Salvar Registros'));

describe('so grava o que o delegado digitou', () => {
  it('abrir a tela e salvar sem digitar e recusado', async () => {
    const tela = await abrir({ idUsuarioPreSelecionado: 10 });
    await waitFor(() => expect(tela.pena.value).toBe('7'));
    expect(tela.horarios().map((h) => h.value)).toEqual(['', '', '', '']);

    salvar();

    await screen.findByText(/horas cumpridas maiores que zero/);
    expect(posts).toEqual([]);
  });

  it('grava os horarios digitados, sem inventar a atividade', async () => {
    const tela = await abrir({ idUsuarioPreSelecionado: 10 });
    await waitFor(() => expect(tela.pena.value).toBe('7'));
    fireEvent.change(tela.horarios()[0], { target: { value: '07:00' } });
    fireEvent.change(tela.horarios()[3], { target: { value: '11:00' } });

    salvar();

    await waitFor(() => expect(posts).toHaveLength(1));
    expect(posts[0]).toMatchObject({ penaId: 7, instituicaoId: 3, horarioInicio: '07:00', horarioSaida: '11:00' });
    expect(posts[0]).not.toHaveProperty('atividades');
  });

  it('dia com dois turnos e atividade vai com os quatro horarios e o texto', async () => {
    const tela = await abrir({ idUsuarioPreSelecionado: 10 });
    await waitFor(() => expect(tela.pena.value).toBe('7'));
    ['07:00', '11:00', '12:00', '15:00'].forEach((h, i) => fireEvent.change(tela.horarios()[i], { target: { value: h } }));
    fireEvent.change(screen.getByPlaceholderText('Atividades realizadas'), { target: { value: 'Jardinagem' } });

    salvar();

    await waitFor(() => expect(posts).toHaveLength(1));
    expect(posts[0]).toEqual({
      penaId: 7, instituicaoId: 3, dataTrabalho: posts[0].dataTrabalho, atividades: 'Jardinagem',
      horarioInicio: '07:00', horarioAlmoco: '11:00', horarioVolta: '12:00', horarioSaida: '15:00',
    });
  });

  it('"Adicionar Dia" e "Adicionar Mês" nao trazem atividade pronta', async () => {
    vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-03-20T12:00:00-03:00') });
    await abrir({ idUsuarioPreSelecionado: 10 });
    const atividades = () => screen.getAllByPlaceholderText<HTMLInputElement>('Atividades realizadas').map((a) => a.value);

    fireEvent.click(screen.getByText('+ Adicionar Dia'));
    expect(atividades()).toEqual(['', '']);
    vi.stubGlobal('confirm', () => true);
    fireEvent.click(screen.getByText('Adicionar Mês'));
    expect(atividades().length).toBeGreaterThan(2);
    expect(new Set(atividades())).toEqual(new Set(['']));
  });
});

describe('ninguem e escolhido pelo delegado', () => {
  it('abre sem apenado, sem pena e sem instituicao, e recusa salvar', async () => {
    const tela = await abrir();
    expect([tela.apenado.value, tela.pena.value, tela.instituicao.value]).toEqual(['0', '0', '0']);
    salvar();
    await screen.findByText(/Selecione uma pena/);
    expect(posts).toEqual([]);
  });

  it('com uma pena so, ela e a instituicao dela vem escolhidas; com duas, o delegado escolhe', async () => {
    const tela = await abrir();
    fireEvent.change(tela.apenado, { target: { value: '10' } });
    await waitFor(() => expect([tela.pena.value, tela.instituicao.value]).toEqual(['7', '3']));
    cleanup();

    penasDe[10] = [PENA_B, PENA_A];
    const outra = await abrir({ idUsuarioPreSelecionado: 10 });
    await screen.findByRole('option', { name: /01\/01\/2021/ });
    expect([outra.pena.value, outra.instituicao.value]).toEqual(['0', '0']);
    fireEvent.change(outra.pena, { target: { value: '7' } });
    expect(outra.instituicao.value).toBe('3');
    fireEvent.change(outra.pena, { target: { value: '8' } });
    expect(outra.instituicao.value).toBe('4');
  });

  it('a lista so traz as instituicoes da pena escolhida', async () => {
    penasDe[10] = [PENA_A, { ...PENA_B, instituicoesVinculadasIds: [3] }];
    const tela = await abrir({ idUsuarioPreSelecionado: 10 });
    await screen.findByRole('option', { name: /01\/01\/2021/ });
    const opcoes = () => Array.from(tela.instituicao.options).slice(1).map((o) => o.text);
    expect(opcoes()).toEqual([]);
    fireEvent.change(tela.pena, { target: { value: '7' } });
    expect(opcoes()).toEqual(['Escola']);
    fireEvent.change(tela.pena, { target: { value: '8' } });
    expect(opcoes()).toEqual(['Escola', 'Creche']);
  });

  it('a pena aberta na ficha vem escolhida', async () => {
    penasDe[10] = [PENA_B, PENA_A];
    const tela = await abrir({ idUsuarioPreSelecionado: 10, idPenaPreSelecionada: 7 });
    await waitFor(() => expect([tela.pena.value, tela.instituicao.value]).toEqual(['7', '3']));
  });

  it('trocar para quem nao tem pena nao deixa a pena do anterior', async () => {
    const tela = await abrir({ idUsuarioPreSelecionado: 10 });
    await waitFor(() => expect(tela.pena.value).toBe('7'));
    fireEvent.change(tela.apenado, { target: { value: '11' } });
    await waitFor(() => expect([tela.pena.value, tela.instituicao.value]).toEqual(['0', '0']));
  });

  it('resposta atrasada do apenado anterior nao vale para o atual', async () => {
    let responderJose!: () => void;
    const original = vi.mocked(fetch).getMockImplementation()!;
    vi.mocked(fetch).mockImplementation(async (url, init) => {
      if (String(url).endsWith('/penas/usuario/10')) await new Promise<void>((ok) => { responderJose = ok; });
      return original(url, init);
    });
    const tela = await abrir({ idUsuarioPreSelecionado: 10 });
    fireEvent.change(tela.apenado, { target: { value: '11' } });
    responderJose();
    await new Promise((r) => setTimeout(r, 30));
    expect([tela.apenado.value, tela.pena.value]).toEqual(['11', '0']);
  });
});

describe('mais de 8h no dia avisa e nao impede', () => {
  const digitar = (tela: Awaited<ReturnType<typeof abrir>>, linha: number, entrada: string, saida: string) => {
    fireEvent.change(tela.horarios()[linha * 4], { target: { value: entrada } });
    fireEvent.change(tela.horarios()[linha * 4 + 3], { target: { value: saida } });
  };

  it('antes de salvar, soma as linhas do mesmo dia; 8h exatas nao avisam', async () => {
    const tela = await abrir({ idUsuarioPreSelecionado: 10 });
    digitar(tela, 0, '08:00', '16:00');
    expect(screen.queryByText(/Mais de 8h/)).toBeNull();

    fireEvent.click(screen.getByText('+ Adicionar Dia'));
    digitar(tela, 1, '16:00', '16:01');
    expect(screen.getAllByText(/Mais de 8h/)).toHaveLength(2);
  });

  it('com aviso do servidor, a tela fica aberta e mostra um aviso por dia', async () => {
    const onSalvo = vi.fn();
    const tela = await abrir({ idUsuarioPreSelecionado: 10, onSalvo });
    await waitFor(() => expect(tela.pena.value).toBe('7'));
    digitar(tela, 0, '06:00', '15:00');
    fireEvent.click(screen.getByText('+ Adicionar Dia'));
    digitar(tela, 1, '15:00', '16:00');
    respostas = [[201, { aviso: 'ficou com 9h' }], [201, { aviso: 'ficou com 10h' }]];

    salvar();

    await screen.findByText('ficou com 10h');
    expect(screen.queryByText('ficou com 9h')).toBeNull();
    screen.getByText(/Sucesso/);
    expect(posts).toHaveLength(2);
    expect(onSalvo).not.toHaveBeenCalled();

    fireEvent.change(tela.apenado, { target: { value: '11' } });
    await waitFor(() => expect(screen.queryByText('ficou com 10h')).toBeNull());
  });

  it('sem aviso, a tela fecha como antes', async () => {
    const onSalvo = vi.fn();
    const tela = await abrir({ idUsuarioPreSelecionado: 10, onSalvo });
    await waitFor(() => expect(tela.pena.value).toBe('7'));
    digitar(tela, 0, '08:00', '12:00');
    salvar();
    await waitFor(() => expect(onSalvo).toHaveBeenCalledOnce());
  });

  it('se uma linha seguinte for recusada, o aviso da que entrou aparece junto do erro', async () => {
    const tela = await abrir({ idUsuarioPreSelecionado: 10 });
    await waitFor(() => expect(tela.pena.value).toBe('7'));
    digitar(tela, 0, '06:00', '15:00');
    fireEvent.click(screen.getByText('+ Adicionar Dia'));
    respostas = [[201, { aviso: 'ficou com 9h' }], [409, { code: 'JORNADA_SOBREPOSTA', message: 'coincide' }]];

    salvar();

    await screen.findByText(/coincide/);
    screen.getByText('ficou com 9h');
  });
});

describe('a grade nao some sem o delegado querer (B88)', () => {
  it('"Adicionar Mês" e "Limpar Grade" perguntam antes de apagar o que foi digitado', async () => {
    vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-03-20T12:00:00-03:00') });
    const tela = await abrir({ idUsuarioPreSelecionado: 10 });
    await waitFor(() => expect(tela.pena.value).toBe('7'));
    fireEvent.change(tela.horarios()[0], { target: { value: '07:00' } });
    fireEvent.change(tela.horarios()[3], { target: { value: '11:00' } });
    const confirmar = vi.fn((_texto: string) => false);
    vi.stubGlobal('confirm', confirmar);

    fireEvent.click(screen.getByText('Adicionar Mês'));
    fireEvent.click(screen.getByText('Limpar Grade'));

    expect(confirmar).toHaveBeenCalledTimes(2);
    expect(confirmar.mock.calls[0][0]).toBe('Gerar a grade do mês apaga 1 linha preenchida que ainda não foi salva. Continuar?');
    expect(tela.horarios().map((h) => h.value)).toEqual(['07:00', '', '', '11:00']);

    fireEvent.click(screen.getByText('+ Adicionar Dia'));
    fireEvent.click(screen.getByText('Limpar Grade'));
    expect(confirmar.mock.calls[2][0]).toBe('Limpar a grade apaga 2 linhas preenchidas que ainda não foram salvas. Continuar?');

    confirmar.mockReturnValue(true);
    fireEvent.click(screen.getByText('Limpar Grade'));
    expect(tela.horarios()).toEqual([]);
  });

  it('uma linha de 1 minuto ja conta como digitada', async () => {
    const tela = await abrir({ idUsuarioPreSelecionado: 10 });
    await waitFor(() => expect(tela.pena.value).toBe('7'));
    fireEvent.change(tela.horarios()[0], { target: { value: '07:00' } });
    fireEvent.change(tela.horarios()[3], { target: { value: '07:01' } });
    const confirmar = vi.fn(() => false);
    vi.stubGlobal('confirm', confirmar);

    fireEvent.click(screen.getByText('Limpar Grade'));

    expect(confirmar).toHaveBeenCalledOnce();
  });

  it('se todas forem recusadas, nao ha mensagem de sucesso', async () => {
    respostas = [[409, { message: 'motivo unico' }]];
    const tela = await abrir({ idUsuarioPreSelecionado: 10 });
    await waitFor(() => expect(tela.pena.value).toBe('7'));
    fireEvent.change(tela.horarios()[0], { target: { value: '07:00' } });
    fireEvent.change(tela.horarios()[3], { target: { value: '11:00' } });

    salvar();

    expect(await screen.findByText(/1 de 1 linha não foi salva e continua na grade/)).toBeTruthy();
    expect(screen.queryByText(/lançado\(s\)/)).toBeNull();
  });

  it('com a grade sem nada digitado, nao pergunta', async () => {
    vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-03-20T12:00:00-03:00') });
    const tela = await abrir({ idUsuarioPreSelecionado: 10 });
    await waitFor(() => expect(tela.pena.value).toBe('7'));
    const confirmar = vi.fn(() => false);
    vi.stubGlobal('confirm', confirmar);

    fireEvent.click(screen.getByText('Adicionar Mês'));

    expect(confirmar).not.toHaveBeenCalled();
    expect(tela.horarios().length).toBeGreaterThan(4);
  });

  it('duas recusadas: as duas ficam, e o erro traz o motivo de cada uma', async () => {
    respostas = [[409, { message: 'motivo A' }], [201, {}], [422, { message: 'motivo B' }]];
    const tela = await abrir({ idUsuarioPreSelecionado: 10 });
    await waitFor(() => expect(tela.pena.value).toBe('7'));
    fireEvent.change(tela.horarios()[0], { target: { value: '07:00' } });
    fireEvent.change(tela.horarios()[3], { target: { value: '11:00' } });
    fireEvent.click(screen.getByText('+ Adicionar Dia'));
    fireEvent.click(screen.getByText('+ Adicionar Dia'));

    salvar();

    expect(await screen.findByText(/2 de 3 linhas não foram salvas e continuam na grade/)).toBeTruthy();
    screen.getByText(/motivo A.*\|.*motivo B/);
    screen.getByText('1 registro(s) lançado(s) e retirado(s) da grade.');
    await waitFor(() => expect(tela.horarios()).toHaveLength(8));
  });

  it('uma linha recusada nao impede as outras: so ela fica na grade, com o motivo', async () => {
    respostas = [[409, { code: 'JORNADA_SOBREPOSTA', message: 'Ja ha registro nesse horario' }], [201, {}], [201, {}]];
    const onSalvo = vi.fn();
    const outra = await abrir({ idUsuarioPreSelecionado: 10, onSalvo });
    await waitFor(() => expect(outra.pena.value).toBe('7'));
    fireEvent.change(outra.horarios()[0], { target: { value: '07:00' } });
    fireEvent.change(outra.horarios()[3], { target: { value: '11:00' } });
    fireEvent.click(screen.getByText('+ Adicionar Dia'));
    fireEvent.click(screen.getByText('+ Adicionar Dia'));

    salvar();

    await waitFor(() => expect(posts).toHaveLength(3));
    expect(await screen.findByText(/Ja ha registro nesse horario/)).toBeTruthy();
    screen.getByText(/1 de 3 linha não foi salva e continua na grade/);
    await waitFor(() => expect(outra.horarios().map((h) => h.value)).toEqual(['07:00', '', '', '11:00']));
    expect(onSalvo).not.toHaveBeenCalled();
  });
});

describe('falha ao buscar as penas (B41)', () => {
  it('aparece como erro, nao como "nenhuma pena ativa"', async () => {
    penasFalham = true;
    await abrir({ idUsuarioPreSelecionado: 10 });
    await screen.findByText(/Não foi possível carregar as penas deste apenado/);
    expect(screen.getByRole('option', { name: 'Não foi possível carregar as penas' })).toBeTruthy();
    expect(screen.queryByText(/Nenhuma pena ativa/)).toBeNull();
  });

  it('enquanto carrega, tambem nao diz que nao ha pena', async () => {
    let soltar: (r: Response) => void = () => {};
    const fetchAnterior = (globalThis.fetch as any).getMockImplementation();
    vi.stubGlobal('fetch', vi.fn((url: string, init: RequestInit) =>
      /\/penas\/usuario\//.test(url) ? new Promise<Response>((r) => { soltar = r; }) : fetchAnterior(url, init)));
    await abrir({ idUsuarioPreSelecionado: 10 });
    expect(screen.queryByText(/Nenhuma pena ativa/)).toBeNull();
    soltar(json(200, []));
    await screen.findByText(/Nenhuma pena ativa/);
  });
});
