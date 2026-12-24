import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { App } from '../App';

const json = (corpo: unknown, status = 200) =>
  new Response(JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });

let pendente: boolean;
let enviados: { rota: string; corpo: any }[];
let resposta: (rota: string) => Response;

beforeEach(() => {
  localStorage.clear();
  pendente = false;
  enviados = [];
  resposta = () => json({ message: 'ok' });
  vi.stubGlobal('fetch', vi.fn(async (url: string, init: RequestInit) => {
    const rota = String(url).replace(/.*\/api\/v1/, '');
    if (rota === '/auth/primeiro-acesso' && init.method === 'GET') return json({ pendente });
    if (init.method === 'POST') {
      enviados.push({ rota, corpo: JSON.parse(String(init.body)) });
      return resposta(rota);
    }
    return json([]);
  }));
});
afterEach(() => {
  cleanup();
  localStorage.clear();
});

const preencher = (rotulo: string, valor: string) => fireEvent.change(screen.getByLabelText(rotulo), { target: { value: valor } });
const enviar = () => fireEvent.submit(document.querySelector('form')!);

describe('senha do administrador', () => {
  it('sem nenhum administrador, abre o primeiro acesso e entra com a conta criada', async () => {
    pendente = true;
    resposta = () => json({ adminId: 1, nome: 'Delegada', cpf: '52998224725', nivelPermissao: 1, token: 't' }, 201);
    render(<App />);
    await screen.findByText('Primeiro Acesso');
    expect(screen.queryByText('Voltar ao Login')).toBeNull();
    preencher('Seu Nome', 'Delegada');
    preencher('CPF do Administrador', '52998224725');
    preencher('Resposta Secreta', 'gato');
    preencher('Senha', 'minha-senha');
    preencher('Confirmar Senha', 'outra');
    enviar();
    await screen.findByText('As senhas informadas não coincidem.');
    expect(enviados).toEqual([]);

    preencher('Confirmar Senha', 'minha-senha');
    enviar();
    await screen.findByText('Painel de Controle', { selector: 'h2' });
    expect(enviados).toEqual([
      { rota: '/auth/primeiro-acesso', corpo: { nome: 'Delegada', cpf: '52998224725', senha: 'minha-senha', respostaSecreta: 'gato' } },
    ]);
  });

  it('conta com a senha padrao cai na troca, com o CPF preenchido e o aviso do servidor', async () => {
    resposta = (rota) => rota === '/auth/login' ? json({ code: 'SENHA_PADRAO', message: 'Troque a senha para entrar.' }, 403) : json({});
    render(<App />);
    fireEvent.change(await screen.findByPlaceholderText('000.000.000-00'), { target: { value: '52998224725' } });
    fireEvent.change(screen.getByPlaceholderText('Digite sua senha'), { target: { value: 'antiga' } });
    enviar();
    await screen.findByText('Troque a senha para entrar.');
    expect(screen.getByLabelText<HTMLInputElement>('CPF do Administrador').value).toBe('529.982.247-25');
    preencher('Senha Atual', 'antiga');
    preencher('Nova Senha', 'minha-senha');
    preencher('Confirmar Senha', 'minha-senha');
    enviar();
    await screen.findByText('Senha alterada com sucesso!');
    expect(enviados[1]).toEqual({ rota: '/auth/trocar-senha', corpo: { cpf: '52998224725', respostaSecreta: '', senhaAtual: 'antiga', novaSenha: 'minha-senha' } });
  });

  it('esqueceu a senha: envia a resposta e mostra a recusa do servidor', async () => {
    resposta = () => json({ code: 'TOO_MANY_ATTEMPTS', message: 'Muitas tentativas erradas.' }, 429);
    render(<App />);
    fireEvent.click(await screen.findByText('Esqueceu a senha?'));
    preencher('CPF do Administrador', '52998224725');
    preencher('Resposta Secreta', 'gato');
    preencher('Nova Senha', 'minha-senha');
    preencher('Confirmar Senha', 'minha-senha');
    enviar();
    await waitFor(() => expect(screen.getByRole('alert').textContent).toContain('Muitas tentativas erradas.'));
    expect(enviados[0].rota).toBe('/auth/redefinir-senha');
  });
});
