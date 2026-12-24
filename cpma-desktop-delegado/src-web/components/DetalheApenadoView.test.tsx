import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { DetalheApenadoView } from './DetalheApenadoView';

const json = (status: number, corpo: unknown) =>
  new Response(corpo === null ? null : JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });
const APENADO: any = { idUsuario: 10, nome: 'Jose', codigo: '1b', cpf: '52998224725' };
const pena = (idPena: number, dataInicio: string, horasTotais: number) => ({
  idPena, usuarioId: 10, usuarioNome: 'Jose', instituicaoPrincipalId: 3, instituicaoPrincipalNome: 'Escola', tipoPena: 'PSC',
  dataInicio, horasSemanais: 8, horasTotais, tempoPena: 3,
});
const registro = (idRegistro: number, penaId: number, dataTrabalho: string, minutosCumpridos: number) => ({
  idRegistro, penaId, dataTrabalho, minutosCumpridos, horasCumpridas: minutosCumpridos / 60, horarioInicio: '08:00', horarioSaida: '12:00',
});

let penas: any[];
let registros: any[];
let apagar: (id: number) => Response | Promise<Response>;
let apagados: number[];

beforeEach(() => {
  penas = [pena(7, '2026-01-10', 100)];
  registros = [registro(31, 7, '2026-01-12', 240), registro(30, 7, '2026-01-11', 600)];
  apagados = [];
  apagar = (id) => {
    registros = registros.filter((r) => r.idRegistro !== id);
    return json(204, null);
  };
  vi.stubGlobal('fetch', vi.fn(async (url: string, init: RequestInit) => {
    const id = Number(url.match(/\/(\d+)(\/resumo)?$/)?.[1]);
    if (init.method === 'DELETE') {
      apagados.push(id);
      return apagar(id);
    }
    if (url.endsWith('/usuarios/10')) return json(200, { ...APENADO, foto: 'data:image/jpeg;base64,Rk9UTw==', observacao: 'obs completa' });
    if (url.includes('/penas/usuario/')) return json(200, penas);
    const daPena = registros.filter((r) => r.penaId === id);
    // o resumo e o mesmo do totem: GET /penas/{id}/resumo (B97)
    if (!/\/penas\/\d+\/resumo$/.test(url)) return json(200, daPena);
    const minutosCumpridos = daPena.reduce((total, r) => total + r.minutosCumpridos, 0);
    const horasTotais = penas.find((p) => p.idPena === id).horasTotais;
    return json(200, {
      penaId: id, horasTotais, horasCumpridas: 0, horasRestantes: 0, minutosCumpridos,
      minutosRestantes: horasTotais * 60 - minutosCumpridos, percentualConcluido: (minutosCumpridos / horasTotais / 60) * 100,
      status: minutosCumpridos >= horasTotais * 60 ? 'CONCLUIDA' : 'EM_CUMPRIMENTO',
    });
  }));
});
afterEach(() => cleanup());

const onNovoPonto = vi.fn();
const abrir = () => render(
  <DetalheApenadoView usuario={APENADO} adminId={1} onVoltar={() => {}} onEditarUsuario={() => {}} onNovoPonto={onNovoPonto} onNovaPena={() => {}} />,
);

describe('excluir um registro de trabalho', () => {
  it('a confirmacao mostra o dia e as horas; sem confirmar, nada e apagado', async () => {
    const confirmar = vi.fn((_texto: string) => false);
    vi.stubGlobal('confirm', confirmar);
    abrir();
    fireEvent.click(await screen.findByLabelText('Excluir registro de 11/01/2026'));
    expect(confirmar.mock.calls[0][0]).toContain('11/01/2026, 08:00 às 12:00 (10h)');
    expect(apagados).toEqual([]);
  });

  it('apaga o registro escolhido e o total de horas cai', async () => {
    vi.stubGlobal('confirm', () => true);
    abrir();
    await screen.findByText(/^14h cumpridas de 100h/);
    fireEvent.click(screen.getByLabelText('Excluir registro de 11/01/2026'));
    await screen.findByText(/^4h cumpridas de 100h/);
    expect(apagados).toEqual([30]);
    expect(screen.queryByLabelText('Excluir registro de 11/01/2026')).toBeNull();
    expect(screen.getByLabelText('Excluir registro de 12/01/2026')).toBeTruthy();
  });

  it('se o servidor recusar, o motivo aparece e o registro continua na lista', async () => {
    vi.stubGlobal('confirm', () => true);
    apagar = () => json(500, { message: 'Falha no servidor' });
    abrir();
    fireEvent.click(await screen.findByLabelText('Excluir registro de 11/01/2026'));
    await screen.findByText('Falha no servidor');
    expect(screen.getByLabelText('Excluir registro de 11/01/2026')).toBeTruthy();
  });
});

describe('apenado com duas penas', () => {
  const seletor = () => screen.getByLabelText<HTMLSelectElement>(/tem 2 penas/);
  beforeEach(() => {
    penas = [pena(8, '2026-02-01', 50), pena(7, '2026-01-10', 100)];
  });

  it('abre na mais recente e mostra as horas e os registros da que o delegado escolher', async () => {
    abrir();
    await screen.findByText(/^0h cumpridas de 50h/);
    expect(seletor().value).toBe('8');

    fireEvent.change(seletor(), { target: { value: '7' } });
    await screen.findByText(/^14h cumpridas de 100h/);
    expect(screen.getByText('2 registros')).toBeTruthy();

    fireEvent.click(screen.getByText('Lançar Ponto'));
    expect(onNovoPonto).toHaveBeenCalledWith(10, 7);
  });

  it('enquanto carrega ou se falhar, mostra "—" e nao as horas da outra pena nem zero', async () => {
    const original = vi.mocked(fetch).getMockImplementation()!;
    vi.mocked(fetch).mockImplementation(async (url, init) =>
      String(url).endsWith('/penas/7/resumo') ? json(500, { message: 'Resumo indisponivel' }) : original(url, init));
    abrir();
    await screen.findByText(/^0h cumpridas de 50h/);
    fireEvent.change(seletor(), { target: { value: '7' } });
    expect(screen.getByText(/cumpridas de 100h/).textContent).toMatch(/^—/);
    await screen.findByText('Resumo indisponivel');
    expect(screen.getByText(/cumpridas de 100h/).textContent).toMatch(/^—/);
    expect(screen.getByText('Registros ainda não carregados.')).toBeTruthy();
  });

  it('resposta atrasada da pena anterior nao troca os numeros da atual', async () => {
    let responder!: () => void;
    const original = vi.mocked(fetch).getMockImplementation()!;
    vi.mocked(fetch).mockImplementation(async (url, init) => {
      if (String(url).endsWith('/penas/8/resumo')) await new Promise<void>((ok) => { responder = ok; });
      return original(url, init);
    });
    abrir();
    fireEvent.change(await screen.findByLabelText(/tem 2 penas/), { target: { value: '7' } });
    await screen.findByText(/^14h cumpridas de 100h/);
    responder();
    await new Promise((r) => setTimeout(r, 30));
    expect(screen.getByText(/^14h cumpridas de 100h/)).toBeTruthy();
  });
});

it('com uma pena so nao ha seletor', async () => {
  abrir();
  await screen.findByText(/^14h cumpridas de 100h/);
  expect(screen.queryByLabelText(/penas/)).toBeNull();
});

it('a lista nao traz a foto: a ficha busca o apenado pelo id e mostra a foto (B45)', async () => {
  abrir();
  const foto = await screen.findByAltText('Jose');
  expect(foto.getAttribute('src')).toBe('data:image/jpeg;base64,Rk9UTw==');
  expect(await screen.findByText('obs completa')).toBeTruthy();
});

it('registro antigo com almoco sem volta nao mostra "null" na ficha (B54)', async () => {
  registros = [{ ...registro(40, 7, '2026-01-13', 240), horarioAlmoco: '12:00', horarioVolta: null, horarioSaida: '17:00' }];
  abrir();
  expect(await screen.findByText(/Intervalo: 12:00/)).toBeTruthy();
  expect(document.body.textContent).not.toContain('null');
});

describe('pena cumprida (B55)', () => {
  it('a ficha mostra "Concluída"; excluindo um registro, a pena volta a ficar em andamento', async () => {
    vi.stubGlobal('confirm', () => true);
    penas = [pena(7, '2026-01-10', 14)];
    abrir();
    expect(await screen.findByText('Concluída')).toBeTruthy();
    expect(screen.queryByText(/Execução Penal Vigente/)).toBeNull();
    expect(screen.queryByText('Processo em andamento')).toBeNull();

    fireEvent.click(screen.getByLabelText('Excluir registro de 11/01/2026'));
    await screen.findByText(/^4h cumpridas de 14h/);
    expect(screen.queryByText('Concluída')).toBeNull();
    expect(screen.getByText(/Execução Penal Vigente/)).toBeTruthy();
  });

  it('com horas faltando, nao diz que concluiu', async () => {
    abrir();
    await screen.findByText(/^14h cumpridas de 100h/);
    expect(screen.queryByText('Concluída')).toBeNull();
  });
});

describe('gerar outro PIN do totem cancela o anterior (B90)', () => {
  const pinsPedidos = () =>
    (fetch as unknown as ReturnType<typeof vi.fn>).mock.calls.filter(([url]) => String(url).endsWith('/totem/codigo-temporario'));

  it('pergunta antes; sem confirmar, nenhum PIN e gerado', async () => {
    const confirmar = vi.fn((_texto: string) => false);
    vi.stubGlobal('confirm', confirmar);
    abrir();
    await screen.findByText('Gerar PIN Totem (24h)');

    fireEvent.click(screen.getByText('Gerar PIN Totem (24h)'));

    expect(confirmar).toHaveBeenCalledOnce();
    expect(confirmar.mock.calls[0][0]).toContain('deixa de valer');
    expect(pinsPedidos()).toHaveLength(0);
  });

  it('confirmado, gera o PIN', async () => {
    vi.stubGlobal('confirm', () => true);
    abrir();
    await screen.findByText('Gerar PIN Totem (24h)');

    fireEvent.click(screen.getByText('Gerar PIN Totem (24h)'));

    await vi.waitFor(() => expect(pinsPedidos()).toHaveLength(1));
  });
});

describe('dado que ninguem informou (B87)', () => {
  it('sem cidade, UF e nacionalidade a ficha diz "Não informado", e nao Votorantim - SP / Brasileira', async () => {
    abrir();
    await screen.findByText('obs completa');
    expect(screen.queryByText(/Votorantim/)).toBeNull();
    expect(screen.queryByText('Brasileira')).toBeNull();
    expect(screen.getByText('Município não informado')).toBeTruthy();
    expect(screen.getByText('Não informada')).toBeTruthy();
  });

  it('com bairro, cidade e UF mostra os tres', async () => {
    const original = vi.mocked(fetch).getMockImplementation()!;
    vi.mocked(fetch).mockImplementation(async (url, init) => String(url).endsWith('/usuarios/10')
      ? json(200, { ...APENADO, bairro: 'Centro', cidade: 'Sorocaba', uf: 'SP', nacionalidade: 'Boliviana' })
      : original(url, init));
    abrir();
    expect(await screen.findByText('Centro, Sorocaba - SP')).toBeTruthy();
    expect(screen.getByText('Boliviana')).toBeTruthy();
  });
});

describe('percentual da pena (B56)', () => {
  it('faltando 1 minuto mostra 99.9%, nao 100.0%', async () => {
    penas = [pena(7, '2026-01-10', 400)];
    registros = [registro(31, 7, '2026-01-12', 400 * 60 - 1)];
    abrir();
    await screen.findByText(/^399h59 cumpridas de 400h/);
    expect(screen.getByText('Progresso da Pena: 99.9%')).toBeTruthy();
    expect(screen.queryByText('Progresso da Pena: 100.0%')).toBeNull();
  });
});
