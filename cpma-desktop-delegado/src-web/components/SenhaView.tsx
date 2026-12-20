import React, { useState } from 'react';
import { Administrador } from '../types';
import { api, salvarSessaoAdmin } from '../services/api';
import { formatarCPF, limparCPF } from '../utils/formatters';
import { ArrowLeft, KeyRound, CheckCircle, AlertCircle } from 'lucide-react';

export type ModoSenha = 'primeiro' | 'trocar' | 'redefinir';

const TEXTOS: Record<ModoSenha, { titulo: string; subtitulo: string; rota: string; botao: string }> = {
  primeiro: {
    titulo: 'Primeiro Acesso',
    subtitulo: 'O sistema ainda não tem administrador. Crie a sua conta.',
    rota: '/auth/primeiro-acesso',
    botao: 'Criar Conta e Entrar',
  },
  trocar: {
    titulo: 'Trocar Senha',
    subtitulo: 'Informe a senha atual e escolha a nova',
    rota: '/auth/trocar-senha',
    botao: 'Trocar Senha',
  },
  redefinir: {
    titulo: 'Redefinição de Senha',
    subtitulo: 'Recupere o acesso com a sua resposta secreta',
    rota: '/auth/redefinir-senha',
    botao: 'Redefinir Senha',
  },
};

interface SenhaViewProps {
  modo: ModoSenha;
  cpfInicial?: string;
  aviso?: string;
  onVoltar: () => void;
  onEntrar: (admin: Administrador) => void;
}

const CAMPO = 'w-full px-3.5 py-2.5 border border-slate-300 rounded-lg text-sm focus:ring-2 focus:ring-blue-500 focus:outline-hidden';
const ROTULO = 'block text-xs font-bold text-slate-700 uppercase mb-1';

export const SenhaView: React.FC<SenhaViewProps> = ({ modo, cpfInicial = '', aviso, onVoltar, onEntrar }) => {
  const textos = TEXTOS[modo];
  const [nome, setNome] = useState('');
  const [cpf, setCpf] = useState(cpfInicial);
  const [senhaAtual, setSenhaAtual] = useState('');
  const [respostaSecreta, setRespostaSecreta] = useState('');
  const [novaSenha, setNovaSenha] = useState('');
  const [confirmaSenha, setConfirmaSenha] = useState('');
  const [sucesso, setSucesso] = useState(false);
  const [erro, setErro] = useState<string | null>(null);
  const [carregando, setCarregando] = useState(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErro(null);

    if (novaSenha.length < 6) {
      setErro('A nova senha deve possuir pelo menos 6 caracteres.');
      return;
    }

    if (novaSenha !== confirmaSenha) {
      setErro('As senhas informadas não coincidem.');
      return;
    }

    setCarregando(true);
    try {
      const comuns = { cpf: limparCPF(cpf), respostaSecreta: respostaSecreta.trim() };
      const corpo = {
        primeiro: { ...comuns, nome: nome.trim(), senha: novaSenha },
        trocar: { ...comuns, senhaAtual, novaSenha },
        redefinir: { ...comuns, novaSenha },
      }[modo];
      const resposta = await api.post<Administrador>(textos.rota, corpo, { skipAuthRedirect: true });
      if (modo === 'primeiro') {
        salvarSessaoAdmin(resposta);
        onEntrar(resposta);
        return;
      }
      setSucesso(true);
    } catch (err: any) {
      const campos = Object.values((err?.fieldErrors as Record<string, string>) || {});
      setErro(campos.join(' ') || err?.message || 'Não foi possível salvar a senha. Verifique os dados informados.');
    } finally {
      setCarregando(false);
    }
  };

  return (
    <div className="min-h-screen bg-slate-100 flex items-center justify-center p-4">
      <div className="w-full max-w-lg bg-white rounded-2xl shadow-xl border border-slate-200 p-8">
        {modo !== 'primeiro' && <button
          onClick={onVoltar}
          className="flex items-center space-x-1.5 text-xs font-semibold text-slate-500 hover:text-slate-800 mb-6 cursor-pointer"
        >
          <ArrowLeft className="w-4 h-4" />
          <span>Voltar ao Login</span>
        </button>}

        <div className="flex items-center space-x-3 mb-6">
          <div className="w-10 h-10 rounded-xl bg-blue-100 text-blue-600 flex items-center justify-center">
            <KeyRound className="w-5 h-5" />
          </div>
          <div>
            <h2 className="text-xl font-bold text-slate-900">{textos.titulo}</h2>
            <p className="text-xs text-slate-500">{textos.subtitulo}</p>
          </div>
        </div>

        {sucesso ? (
          <div className="text-center py-6 space-y-4">
            <div className="w-14 h-14 bg-emerald-100 text-emerald-600 rounded-full flex items-center justify-center mx-auto">
              <CheckCircle className="w-8 h-8" />
            </div>
            <h3 className="text-lg font-bold text-slate-900">Senha alterada com sucesso!</h3>
            <p className="text-sm text-slate-600 max-w-sm mx-auto">
              Sua nova credencial foi atualizada no sistema. Você já pode acessar com a nova senha.
            </p>
            <button
              onClick={onVoltar}
              className="mt-4 px-6 py-2.5 bg-blue-600 text-white rounded-xl text-sm font-semibold hover:bg-blue-700 cursor-pointer shadow-xs"
            >
              Ir para o Login
            </button>
          </div>
        ) : (
          <form onSubmit={handleSubmit} className="space-y-4">
            {aviso && !erro && (
              <p className="p-3 bg-amber-50 border border-amber-200 text-amber-800 text-xs rounded-lg">{aviso}</p>
            )}
            {erro && (
              <div role="alert" className="p-3 bg-red-50 border border-red-200 text-red-700 text-xs rounded-lg flex items-center space-x-2">
                <AlertCircle className="w-4 h-4 shrink-0 text-red-600" />
                <span>{erro}</span>
              </div>
            )}

            {modo === 'primeiro' && (
              <div>
                <label htmlFor="senha-nome" className={ROTULO}>Seu Nome</label>
                <input id="senha-nome" type="text" value={nome} onChange={(e) => setNome(e.target.value)} className={CAMPO} required />
              </div>
            )}

            <div>
              <label htmlFor="senha-cpf" className={ROTULO}>CPF do Administrador</label>
              <input
                id="senha-cpf"
                type="text"
                value={cpf}
                onChange={(e) => setCpf(formatarCPF(e.target.value))}
                placeholder="000.000.000-00"
                maxLength={14}
                className={`${CAMPO} font-mono`}
                required
              />
            </div>

            {modo === 'trocar' && (
              <div>
                <label htmlFor="senha-atual" className={ROTULO}>Senha Atual</label>
                <input id="senha-atual" type="password" value={senhaAtual} onChange={(e) => setSenhaAtual(e.target.value)} className={CAMPO} required />
              </div>
            )}

            <div>
              <label htmlFor="senha-resposta" className={ROTULO}>Resposta Secreta</label>
              <input
                id="senha-resposta"
                type={modo === 'redefinir' ? 'password' : 'text'}
                value={respostaSecreta}
                onChange={(e) => setRespostaSecreta(e.target.value)}
                className={CAMPO}
                required={modo !== 'trocar'}
              />
              {modo !== 'redefinir' && (
                <p className="text-xs text-slate-500 mt-1">
                  Serve para recuperar a senha. Escolha algo que só você saiba.
                  {modo === 'trocar' && ' Em branco, continua a atual.'}
                </p>
              )}
            </div>

            <div>
              <label htmlFor="senha-nova" className={ROTULO}>{modo === 'primeiro' ? 'Senha' : 'Nova Senha'}</label>
              <input id="senha-nova" type="password" value={novaSenha} onChange={(e) => setNovaSenha(e.target.value)} placeholder="Mínimo 6 caracteres" className={CAMPO} required />
            </div>

            <div>
              <label htmlFor="senha-confirma" className={ROTULO}>Confirmar Senha</label>
              <input id="senha-confirma" type="password" value={confirmaSenha} onChange={(e) => setConfirmaSenha(e.target.value)} className={CAMPO} required />
            </div>

            <button
              type="submit"
              disabled={carregando}
              className="w-full py-3 bg-blue-600 hover:bg-blue-700 text-white font-semibold rounded-xl text-sm transition-all shadow-sm cursor-pointer disabled:opacity-50"
            >
              {carregando ? 'Salvando...' : textos.botao}
            </button>
          </form>
        )}
      </div>
    </div>
  );
};
