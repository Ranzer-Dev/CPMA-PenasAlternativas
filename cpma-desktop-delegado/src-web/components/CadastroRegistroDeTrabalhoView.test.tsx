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

beforeEach(() => {
  posts = [];
  penasDe = { 10: [PENA_A], 11: [] };
  vi.stubGlobal('fetch', vi.fn(async (url: string, init: RequestInit) => {
    if (init.method === 'POST') {
      posts.push(JSON.parse(init.body as string));
      return json(201, { idRegistro: posts.length });
    }
    const penas = url.match(/\/penas\/usuario\/(\d+)$/);
    if (penas) return json(200, penasDe[penas[1]]);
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

  it('"Adicionar Dia" e "Adicionar Mês" nao trazem atividade pronta', async () => {
    vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-03-20T12:00:00-03:00') });
    await abrir({ idUsuarioPreSelecionado: 10 });
    const atividades = () => screen.getAllByPlaceholderText<HTMLInputElement>('Atividades realizadas').map((a) => a.value);

    fireEvent.click(screen.getByText('+ Adicionar Dia'));
    expect(atividades()).toEqual(['', '']);
    fireEvent.click(screen.getByText('Adicionar Mês'));
    expect(atividades().length).toBeGreaterThan(2);
    expect(new Set(atividades())).toEqual(new Set(['']));
  });
});
