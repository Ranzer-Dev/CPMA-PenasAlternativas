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

beforeEach(() => {
  estimar = async () => json(200, { tempoEstimadoMeses: 3.75, dataTerminoEstimada: '2026-06-01' });
  salvar = async () => json(201, { idPena: 1 });
  pedidos = [];
  vi.stubGlobal('fetch', vi.fn(async (url: string, init: RequestInit) => {
    if (url.endsWith('/penas/estimativa')) return estimar();
    if (init.method === 'POST') {
      pedidos.push(JSON.parse(init.body as string));
      return salvar();
    }
    if (url.endsWith('/usuarios')) return json(200, [USUARIO]);
    if (url.endsWith('/instituicoes')) return json(200, [INSTITUICAO]);
    return json(200, []);
  }));
});

afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

async function abrir() {
  const tela = render(<CadastroPenaView onVoltar={() => {}} />);
  await screen.findByRole('option', { name: /Jose/ });
  return tela.container;
}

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
    await enviar(tela);

    const [perdido, reenvio, seguinte] = pedidos.map((p) => p.chaveIdempotencia);
    expect(perdido).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
    expect(reenvio).toBe(perdido);
    expect(seguinte).not.toBe(perdido);
  });

  it('mostra o termino calculado pelo backend', async () => {
    const tela = await abrir();
    await waitFor(() => expect(termino(tela).value).toBe('2026-06-01'));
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
    fireEvent.change(termino(tela), { target: { value: '2026-12-24' } });
    responder(json(200, { tempoEstimadoMeses: 9, dataTerminoEstimada: '2026-06-01' }));
    await screen.findByText(/9 meses/);
    expect(termino(tela).value).toBe('2026-12-24');
  });
});
