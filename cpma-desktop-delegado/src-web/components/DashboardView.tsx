import React, { useState, useEffect, useRef } from 'react';
import { Usuario, Pena, Instituicao, ViewDelegado } from '../types';
import { api, normalizarFotoBase64 } from '../services/api';
import { formatarCPF } from '../utils/formatters';
import { buscarApenados } from '../utils/busca';
import {
  Search,
  Users,
  Building2,
  Scale,
  ChevronRight,
  AlertCircle,
  RefreshCw,
} from 'lucide-react';

// Busca feita no topo do painel. `vez` muda a cada envio, para repetir o mesmo termo.
export interface BuscaDoTopo {
  termo: string;
  vez: number;
}

interface DashboardViewProps {
  onNavigate: (view: ViewDelegado) => void;
  onSelecionarApenado: (u: Usuario) => void;
  buscaDoTopo?: BuscaDoTopo | null;
  onBuscaDoTopoAplicada?: () => void;
}

export const DashboardView: React.FC<DashboardViewProps> = ({
  onNavigate,
  onSelecionarApenado,
  buscaDoTopo,
  onBuscaDoTopoAplicada,
}) => {
  const [termoBusca, setTermoBusca] = useState('');
  const [usuarios, setUsuarios] = useState<Usuario[]>([]);
  const [dadosProntos, setDadosProntos] = useState(false);
  const [resultados, setResultados] = useState<Usuario[]>([]);
  const [semResultado, setSemResultado] = useState<string | null>(null);
  const buscaAplicada = useRef(0);
  const [erroConexao, setErroConexao] = useState<string | null>(null);
  const [carregando, setCarregando] = useState(false);
  // Null enquanto carrega ou se a carga falhou: o cartao mostra "-", nao um 0 que parece contagem (B91).
  const [stats, setStats] = useState<{ totalApenados: number; totalPenas: number; totalInstituicoes: number } | null>(null);

  const carregarDados = async () => {
    setCarregando(true);
    setErroConexao(null);
    try {
      const [usersData, instData, penasData] = await Promise.all([
        api.get<Usuario[]>('/usuarios'),
        api.get<Instituicao[]>('/instituicoes'),
        api.get<Pena[]>('/penas'),
      ]);

      setUsuarios(usersData || []);
      setDadosProntos(true);
      setStats({
        totalApenados: (usersData || []).length,
        totalInstituicoes: (instData || []).length,
        totalPenas: (penasData || []).length,
      });
    } catch (e: any) {
      setStats(null);
      setErroConexao(
        e?.message ||
          'Não foi possível carregar os dados do servidor local (127.0.0.1:8080).'
      );
    } finally {
      setCarregando(false);
    }
  };

  useEffect(() => {
    carregarDados();
  }, []);

  const aplicarBusca = (termoDigitado: string) => {
    const termo = termoDigitado.trim();
    const filtrados = buscarApenados(usuarios, termo);
    setResultados(filtrados);
    setSemResultado(termo && filtrados.length === 0 ? termo : null);
    if (filtrados.length === 1) {
      onSelecionarApenado(filtrados[0]);
    }
  };

  // Busca vinda do topo: espera a lista de apenados e aplica uma vez so.
  // Avisar o App em seguida impede que ela se repita ao voltar da ficha.
  useEffect(() => {
    if (!buscaDoTopo || !dadosProntos || buscaAplicada.current === buscaDoTopo.vez) return;
    buscaAplicada.current = buscaDoTopo.vez;
    onBuscaDoTopoAplicada?.();
    setTermoBusca(buscaDoTopo.termo);
    aplicarBusca(buscaDoTopo.termo);
  }, [buscaDoTopo, dadosProntos]);

  const handleBuscar = (e: React.FormEvent) => {
    e.preventDefault();
    aplicarBusca(termoBusca);
  };

  return (
    <div className="max-w-6xl mx-auto px-4 py-8 space-y-8">
      {/* SaaS Welcome & Quick Actions */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 pb-2 border-b border-slate-200/80">
        <div>
          <h2 className="text-2xl font-black text-slate-900 tracking-tight">Painel de Controle</h2>
          <p className="text-xs text-slate-500 font-medium">
            Central de Penas e Medidas Alternativas • Comarca de Votorantim / SP
          </p>
        </div>
        <div className="flex items-center space-x-2">
          <button
            type="button"
            onClick={carregarDados}
            disabled={carregando}
            className="px-3 py-2 bg-white hover:bg-slate-50 text-slate-600 border border-slate-300 rounded-xl text-xs font-bold shadow-2xs transition-all cursor-pointer flex items-center space-x-1.5"
            title="Atualizar indicadores"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${carregando ? 'animate-spin' : ''}`} />
            <span>Atualizar</span>
          </button>
          <button
            type="button"
            onClick={() => onNavigate('usuarios')}
            className="px-3.5 py-2 bg-blue-600 hover:bg-blue-700 text-white rounded-xl text-xs font-bold shadow-xs transition-all cursor-pointer flex items-center space-x-1.5"
          >
            <span>+ Cadastrar Apenado</span>
          </button>
          <button
            type="button"
            onClick={() => onNavigate('pontos')}
            className="px-3.5 py-2 bg-white hover:bg-slate-50 text-slate-700 border border-slate-300 rounded-xl text-xs font-bold shadow-2xs transition-all cursor-pointer flex items-center space-x-1.5"
          >
            <span>Registrar Ponto</span>
          </button>
        </div>
      </div>

      {erroConexao && (
        <div className="p-4 bg-red-50 border border-red-200 text-red-700 rounded-2xl flex items-center justify-between gap-4 text-xs">
          <div className="flex items-center space-x-2.5">
            <AlertCircle className="w-5 h-5 text-red-600 shrink-0" />
            <span>{erroConexao}</span>
          </div>
          <button
            type="button"
            onClick={carregarDados}
            className="px-3 py-1.5 bg-red-600 hover:bg-red-700 text-white font-bold rounded-lg cursor-pointer shrink-0"
          >
            Tentar Novamente
          </button>
        </div>
      )}

      {/* KPI Stats Grid */}
      <div className="grid grid-cols-1 md:grid-cols-3 gap-5">
        <div
          onClick={() => onNavigate('usuarios')}
          className="bg-white rounded-2xl p-6 border border-slate-200/80 shadow-2xs flex items-center justify-between hover:border-blue-300 transition-colors cursor-pointer"
        >
          <div>
            <span className="text-3xs font-bold uppercase tracking-wider text-slate-400 block">
              Apenados Cadastrados
            </span>
            <span className="text-3xl font-black text-slate-900 mt-1 block">
              {stats?.totalApenados ?? '-'}
            </span>
            <span className="text-xs text-emerald-600 font-semibold flex items-center gap-1.5 mt-1.5">
              <span className="w-2 h-2 rounded-full bg-emerald-500 animate-pulse"></span>
              Ativos no Sistema
            </span>
          </div>
          <div className="w-14 h-14 rounded-2xl bg-blue-50 text-blue-600 flex items-center justify-center">
            <Users className="w-7 h-7" />
          </div>
        </div>

        <div
          onClick={() => onNavigate('penas')}
          className="bg-white rounded-2xl p-6 border border-slate-200/80 shadow-2xs flex items-center justify-between hover:border-indigo-300 transition-colors cursor-pointer"
        >
          <div>
            <span className="text-3xs font-bold uppercase tracking-wider text-slate-400 block">
              Processos / Penas
            </span>
            <span className="text-3xl font-black text-slate-900 mt-1 block">
              {stats?.totalPenas ?? '-'}
            </span>
            <span className="text-xs text-blue-600 font-semibold flex items-center gap-1.5 mt-1.5">
              <span className="w-2 h-2 rounded-full bg-blue-500"></span>
              Penas cadastradas
            </span>
          </div>
          <div className="w-14 h-14 rounded-2xl bg-indigo-50 text-indigo-600 flex items-center justify-center">
            <Scale className="w-7 h-7" />
          </div>
        </div>

        <div
          onClick={() => onNavigate('instituicoes')}
          className="bg-white rounded-2xl p-6 border border-slate-200/80 shadow-2xs flex items-center justify-between hover:border-emerald-300 transition-colors cursor-pointer"
        >
          <div>
            <span className="text-3xs font-bold uppercase tracking-wider text-slate-400 block">
              Instituições Parceiras
            </span>
            <span className="text-3xl font-black text-slate-900 mt-1 block">
              {stats?.totalInstituicoes ?? '-'}
            </span>
            <span className="text-xs text-emerald-600 font-semibold flex items-center gap-1.5 mt-1.5">
              <span className="w-2 h-2 rounded-full bg-emerald-500"></span>
              Conveniadas
            </span>
          </div>
          <div className="w-14 h-14 rounded-2xl bg-emerald-50 text-emerald-600 flex items-center justify-center">
            <Building2 className="w-7 h-7" />
          </div>
        </div>
      </div>

      {/* Busca Exclusiva de Apenados */}
      <div className="bg-white rounded-2xl p-6 sm:p-8 shadow-sm border border-slate-200 max-w-3xl mx-auto space-y-6">
        <div className="text-center space-y-1">
          <h3 className="text-lg font-black text-slate-900">Consulta Rápida de Apenado</h3>
          <p className="text-xs text-slate-500">
            Localize o prontuário pelo nome completo, CPF ou código da pena
          </p>
        </div>

        <form onSubmit={handleBuscar} className="space-y-4">
          <div className="flex flex-col sm:flex-row gap-3">
            <div className="relative flex-1">
              <Search className="w-5 h-5 text-slate-400 absolute left-3.5 top-3.5" />
              <input
                type="text"
                value={termoBusca}
                onChange={(e) => {
                  setTermoBusca(e.target.value);
                  setSemResultado(null);
                  if (!e.target.value) setResultados([]);
                }}
                placeholder="Digite o nome, CPF ou código para localizar..."
                className="w-full pl-11 pr-4 py-3 bg-white border border-slate-300 rounded-xl text-sm focus:outline-hidden focus:ring-2 focus:ring-blue-500 focus:border-blue-500 shadow-2xs font-medium"
              />
            </div>
            <button
              type="submit"
              className="px-6 py-3 bg-blue-600 hover:bg-blue-700 text-white font-semibold rounded-xl text-sm transition-all shadow-xs flex items-center justify-center space-x-2 cursor-pointer shrink-0"
            >
              <Search className="w-4 h-4" />
              <span>Localizar</span>
            </button>
          </div>
        </form>

        {semResultado && (
          <p role="status" className="pt-4 border-t border-slate-100 text-sm text-slate-600 text-center">
            Nenhum apenado encontrado para “{semResultado}”.
          </p>
        )}

        {/* Results dropdown list */}
        {resultados.length > 0 && (
          <div className="pt-4 border-t border-slate-100 space-y-2">
            <p className="text-xs font-semibold text-slate-500 uppercase">
              Resultados Encontrados ({resultados.length}):
            </p>
            <div className="space-y-1 max-h-64 overflow-y-auto">
              {resultados.map((u) => {
                const fotoUrl = normalizarFotoBase64(u.foto);
                return (
                  <div
                    key={u.idUsuario}
                    onClick={() => onSelecionarApenado(u)}
                    className="flex items-center justify-between p-3.5 rounded-xl hover:bg-blue-50 cursor-pointer border border-transparent hover:border-blue-200 transition-colors"
                  >
                    <div className="flex items-center space-x-3.5">
                      <div className="w-10 h-10 rounded-xl bg-blue-100/60 text-blue-700 font-bold flex items-center justify-center overflow-hidden shrink-0 border border-blue-200/50">
                        {fotoUrl ? (
                          <img src={fotoUrl} alt={u.nome} className="w-full h-full object-cover" />
                        ) : (
                          u.nome.charAt(0)
                        )}
                      </div>
                      <div>
                        <p className="text-sm font-bold text-slate-900">{u.nome}</p>
                        <p className="text-xs text-slate-500 font-mono">
                          CPF: {formatarCPF(u.cpf)} • Cód: {u.codigo || 'S/N'}
                        </p>
                      </div>
                    </div>
                    <ChevronRight className="w-4 h-4 text-blue-600" />
                  </div>
                );
              })}
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
