import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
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
    if (url.includes('/penas/usuario/')) return json(200, penas);
    const daPena = registros.filter((r) => r.penaId === id);
    if (!url.endsWith('/resumo')) return json(200, daPena);
    const minutosCumpridos = daPena.reduce((total, r) => total + r.minutosCumpridos, 0);
    const horasTotais = penas.find((p) => p.idPena === id).horasTotais;
    return json(200, {
      penaId: id, horasTotais, horasCumpridas: 0, horasRestantes: 0, minutosCumpridos,
      minutosRestantes: horasTotais * 60 - minutosCumpridos, percentualConcluido: (minutosCumpridos / horasTotais / 60) * 100,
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
    await screen.findByText(/14h cumpridas de 100h/);
    fireEvent.click(screen.getByLabelText('Excluir registro de 11/01/2026'));
    await screen.findByText(/4h cumpridas de 100h/, { exact: true });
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
