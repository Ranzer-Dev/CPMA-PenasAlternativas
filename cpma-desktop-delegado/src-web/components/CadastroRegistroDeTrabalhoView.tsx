import React, { useState, useEffect } from 'react';
import {
  Usuario,
  Instituicao,
  Pena,
  CadastroRegistroTrabalhoPayload,
  RegistroLancado,
} from '../types';
import { api } from '../services/api';
import { calcularMinutosTrabalhados, formatarData, formatarMinutos } from '../utils/formatters';
import { diasDaGradeMensal, hoje } from '../utils/datas';
import {
  Clock,
  Plus,
  Calendar,
  Trash2,
  Check,
  AlertCircle,
} from 'lucide-react';

// So avisa: o servidor grava e refaz a conta com o que ja foi lancado, em todas as penas do apenado.
const LIMITE_DIARIO_MINUTOS = 8 * 60;

interface RowTemp {
  id: string;
  data: string;
  inicio: string;
  almoco: string;
  volta: string;
  saida: string;
  minutos: number;
  atividades: string;
}

interface CadastroRegistroDeTrabalhoViewProps {
  idUsuarioPreSelecionado?: number;
  idPenaPreSelecionada?: number;
  onVoltar: () => void;
  onSalvo?: () => void;
}

/** Texto da confirmacao, ou null se nenhuma linha tem horas ou atividade digitadas (B88). */
function perguntaAntesDeDescartar(linhas: RowTemp[], acao: string): string | null {
  const digitadas = linhas.filter((l) => l.minutos > 0 || l.atividades.trim()).length;
  if (digitadas === 0) return null;
  const quantas = digitadas === 1 ? '1 linha preenchida que ainda não foi salva' : `${digitadas} linhas preenchidas que ainda não foram salvas`;
  return `${acao} apaga ${quantas}. Continuar?`;
}

/** As linhas recusadas ficam na grade; o erro diz quantas e o motivo de cada uma (B88). */
function erroDasRecusas(recusas: string[], total: number): string {
  const ficam = recusas.length === 1 ? 'linha não foi salva e continua' : 'linhas não foram salvas e continuam';
  return `${recusas.length} de ${total} ${ficam} na grade. ${recusas.join(' | ')}`;
}

function payloadDaLinha(l: RowTemp, penaId: number, instituicaoId: number): CadastroRegistroTrabalhoPayload {
  return {
    penaId,
    instituicaoId,
    dataTrabalho: l.data,
    atividades: l.atividades || undefined,
    horarioInicio: l.inicio || undefined,
    horarioAlmoco: l.almoco || undefined,
    horarioVolta: l.volta || undefined,
    horarioSaida: l.saida || undefined,
  };
}

export const CadastroRegistroDeTrabalhoView: React.FC<CadastroRegistroDeTrabalhoViewProps> = ({
  idUsuarioPreSelecionado,
  idPenaPreSelecionada,
  onVoltar,
  onSalvo,
}) => {
  const [usuarios, setUsuarios] = useState<Usuario[]>([]);
  const [penas, setPenas] = useState<Pena[]>([]);
  const [penasCarregadas, setPenasCarregadas] = useState<'carregando' | 'ok' | 'falhou'>('carregando');
  const [instituicoes, setInstituicoes] = useState<Instituicao[]>([]);

  // Selection
  const [usuarioId, setUsuarioId] = useState<number>(idUsuarioPreSelecionado || 0);
  const [penaId, setPenaId] = useState<number>(0);
  const [instituicaoId, setInstituicaoId] = useState<number>(0);

  // Table of records being registered
  // A primeira linha nasce em branco: o que for salvo conta como hora cumprida.
  const [linhas, setLinhas] = useState<RowTemp[]>([
    { id: '1', data: hoje(), inicio: '', almoco: '', volta: '', saida: '', minutos: 0, atividades: '' },
  ]);

  const [salvando, setSalvando] = useState(false);
  const [erro, setErro] = useState<string | null>(null);
  const [sucesso, setSucesso] = useState<string | null>(null);
  const [avisos, setAvisos] = useState<string[]>([]);

  const carregarDados = async () => {
    try {
      const [uList, iList] = await Promise.all([
        api.get<Usuario[]>('/usuarios'),
        api.get<Instituicao[]>('/instituicoes'),
      ]);

      setUsuarios(uList || []);
      setInstituicoes(iList || []);
    } catch (e: any) {
      setErro(e?.message || 'Erro ao carregar dados de apenados e instituições.');
    }
  };

  useEffect(() => {
    carregarDados();
  }, []);

  // O servidor recusa jornada em instituicao que nao e da pena.
  const penaEscolhida = penas.find((p) => p.idPena === penaId);
  const instituicoesDaPena = instituicoes.filter(
    (i) =>
      i.idInstituicao === penaEscolhida?.instituicaoPrincipalId ||
      penaEscolhida?.instituicoesVinculadasIds?.includes(i.idInstituicao)
  );

  const escolherPena = (pena?: Pena) => {
    setPenaId(pena?.idPena ?? 0);
    setInstituicaoId(pena?.instituicaoPrincipalId ?? 0);
  };

  useEffect(() => {
    setPenas([]);
    setAvisos([]);
    setPenasCarregadas('carregando');
    escolherPena(undefined);
    if (!usuarioId) return;

    let cancelado = false;
    api
      .get<Pena[]>(`/penas/usuario/${usuarioId}`)
      .then((lista) => {
        if (cancelado) return;
        setPenas(lista || []);
        setPenasCarregadas('ok');
        // Com mais de uma pena, quem escolhe e o delegado, aqui ou na ficha de onde veio.
        escolherPena(lista?.length === 1 ? lista[0] : lista?.find((p) => p.idPena === idPenaPreSelecionada));
      })
      .catch((e: any) => {
        if (cancelado) return;
        // Sem a lista, nao da para dizer que o apenado nao tem pena.
        setPenasCarregadas('falhou');
        setErro(`Não foi possível carregar as penas deste apenado. ${e?.message || ''}`.trim());
      });

    return () => {
      cancelado = true;
    };
  }, [usuarioId]);

  const handleAdicionarDia = () => {
    const novaLinha: RowTemp = {
      id: String(Date.now()),
      data: hoje(),
      inicio: '08:00',
      almoco: '',
      volta: '',
      saida: '12:00',
      minutos: 240,
      atividades: '',
    };
    setLinhas((prev) => [...prev, novaLinha]);
  };

  // Pergunta antes de trocar ou apagar uma grade com algo digitado (B88).
  const podeDescartarGrade = (acao: string) => {
    const pergunta = perguntaAntesDeDescartar(linhas, acao);
    return !pergunta || confirm(pergunta);
  };

  const handleLimparGrade = () => {
    if (podeDescartarGrade('Limpar a grade')) setLinhas([]);
  };

  const handleAdicionarMes = () => {
    const inicioDaPena = penaEscolhida?.dataInicio;
    const novas: RowTemp[] = diasDaGradeMensal(new Date(), inicioDaPena).map((data) => ({
      id: `mes-${data}`,
      data,
      inicio: '08:00',
      almoco: '',
      volta: '',
      saida: '12:00',
      minutos: 240,
      atividades: '',
    }));

    if (novas.length === 0) {
      setErro('Nenhuma segunda ou quarta-feira deste mês já passou dentro do período da pena.');
      return;
    }
    if (!podeDescartarGrade('Gerar a grade do mês')) return;
    setErro(null);
    setLinhas(novas);
    setSucesso(`Grade mensal gerada com ${novas.length} dias, até hoje.`);
  };

  const handleRemoverLinha = (id: string) => {
    setLinhas((prev) => prev.filter((l) => l.id !== id));
  };

  const handleAtualizarLinha = (id: string, campo: keyof RowTemp, valor: any) => {
    setLinhas((prev) =>
      prev.map((l) => {
        if (l.id !== id) return l;
        const atualizada = { ...l, [campo]: valor };
        if (['inicio', 'almoco', 'volta', 'saida'].includes(campo)) {
          atualizada.minutos = calcularMinutosTrabalhados(
            atualizada.inicio,
            atualizada.almoco,
            atualizada.volta,
            atualizada.saida
          );
        }
        return atualizada;
      })
    );
  };

  const totalMinutos = linhas.reduce((acc, l) => acc + l.minutos, 0);
  const passaDoLimite = (data: string) =>
    !!data &&
    linhas.reduce((acc, l) => (l.data === data ? acc + l.minutos : acc), 0) > LIMITE_DIARIO_MINUTOS;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErro(null);
    setSucesso(null);
    setAvisos([]);

    if (!penaId) {
      setErro('Selecione uma pena ativa para lançar os registros de trabalho.');
      return;
    }
    if (!instituicaoId) {
      setErro('Selecione a instituição onde o trabalho foi feito.');
      return;
    }
    if (linhas.length === 0) {
      setErro('Adicione pelo menos um dia de registro na folha.');
      return;
    }

    const linhaInvalida = linhas.find((l) => !l.data || l.minutos <= 0);
    if (linhaInvalida) {
      setErro('Todas as linhas devem conter uma data válida e horas cumpridas maiores que zero.');
      return;
    }

    setSalvando(true);
    let salvos = 0;
    // Um por dia: o ultimo ja soma os anteriores.
    const avisosPorDia = new Map<string, string>();
    // Uma linha recusada nao impede as outras: ela fica na grade com o motivo, as gravadas saem (B88).
    const recusas: string[] = [];
    for (const l of linhas) {
      try {
        const gravado = await api.post<RegistroLancado>('/registros-trabalho', payloadDaLinha(l, penaId, instituicaoId));
        salvos++;
        if (gravado?.aviso) avisosPorDia.set(l.data, gravado.aviso);
        setLinhas((prev) => prev.filter((p) => p.id !== l.id));
      } catch (err: any) {
        recusas.push(`${formatarData(l.data)}: ${err?.message || 'Falha ao salvar registros de trabalho.'}`);
      }
    }

    setAvisos([...avisosPorDia.values()]);
    setSalvando(false);
    if (recusas.length > 0) {
      setErro(erroDasRecusas(recusas, linhas.length));
      if (salvos > 0) setSucesso(`${salvos} registro(s) lançado(s) e retirado(s) da grade.`);
      return;
    }
    setSucesso(`Sucesso! ${linhas.length} registros de trabalho lançados (${formatarMinutos(totalMinutos)}).`);
    // Com aviso a tela fica aberta, para o delegado ler antes de sair.
    if (onSalvo && avisosPorDia.size === 0) onSalvo();
  };

  return (
    <div className="max-w-6xl mx-auto px-4 py-8 space-y-8">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h2 className="text-2xl font-bold text-slate-900 flex items-center space-x-2">
            <Clock className="w-6 h-6 text-purple-600" />
            <span>Lançamento de Registro de Trabalho (Folha de Ponto)</span>
          </h2>
          <p className="text-xs text-slate-500 mt-1">
            Controle de horas cumpridas, intervalos e atividades desenvolvidas pelo apenado
          </p>
        </div>
        <button
          onClick={onVoltar}
          className="px-4 py-2 border border-slate-300 rounded-lg text-xs font-semibold text-slate-700 hover:bg-slate-50 cursor-pointer self-start sm:self-auto"
        >
          Voltar
        </button>
      </div>

      {erro && (
        <div className="p-3 bg-red-50 border border-red-200 text-red-700 text-xs rounded-lg flex items-center space-x-2">
          <AlertCircle className="w-4 h-4 shrink-0 text-red-600" />
          <span>{erro}</span>
        </div>
      )}

      {sucesso && (
        <div className="p-3 bg-emerald-50 border border-emerald-200 text-emerald-700 text-xs rounded-lg flex items-center space-x-2">
          <Check className="w-4 h-4 shrink-0 text-emerald-600" />
          <span>{sucesso}</span>
        </div>
      )}

      {avisos.length > 0 && (
        <div className="p-3 bg-amber-50 border border-amber-200 text-amber-900 text-xs rounded-lg flex items-start space-x-2">
          <AlertCircle className="w-4 h-4 shrink-0 text-amber-600" />
          <ul className="space-y-1">
            {avisos.map((aviso) => (
              <li key={aviso}>{aviso}</li>
            ))}
          </ul>
        </div>
      )}

      {/* Selectors Card */}
      <div className="bg-white rounded-2xl p-6 border border-slate-200 shadow-sm grid grid-cols-1 sm:grid-cols-3 gap-4">
        <div>
          <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
            Apenado *
          </label>
          <select
            value={usuarioId}
            onChange={(e) => setUsuarioId(Number(e.target.value))}
            className="w-full px-3 py-2 border border-slate-300 rounded-lg text-xs bg-white focus:ring-2 focus:ring-purple-500 focus:outline-hidden"
          >
            <option value={0}>Selecione um apenado...</option>
            {usuarios.map((u) => (
              <option key={u.idUsuario} value={u.idUsuario}>
                {u.nome} ({u.codigo})
              </option>
            ))}
          </select>
        </div>

        <div>
          <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
            Pena Vinculada *
          </label>
          <select
            value={penaId}
            onChange={(e) => escolherPena(penas.find((p) => p.idPena === Number(e.target.value)))}
            className="w-full px-3 py-2 border border-slate-300 rounded-lg text-xs bg-white focus:ring-2 focus:ring-purple-500 focus:outline-hidden"
          >
            <option value={0}>
              {penas.length > 0
                ? 'Selecione a pena...'
                : !usuarioId
                  ? 'Selecione o apenado primeiro'
                  : penasCarregadas === 'carregando'
                    ? 'Carregando penas...'
                    : penasCarregadas === 'falhou'
                      ? 'Não foi possível carregar as penas'
                      : 'Nenhuma pena ativa para este apenado'}
            </option>
            {penas.map((p) => (
              <option key={p.idPena} value={p.idPena}>
                {p.tipoPena} ({p.horasTotais}h totais, início {formatarData(p.dataInicio)})
              </option>
            ))}
          </select>
        </div>

        <div>
          <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
            Instituição do Ponto *
          </label>
          <select
            value={instituicaoId}
            onChange={(e) => setInstituicaoId(Number(e.target.value))}
            className="w-full px-3 py-2 border border-slate-300 rounded-lg text-xs bg-white focus:ring-2 focus:ring-purple-500 focus:outline-hidden"
          >
            <option value={0}>Selecione a instituição...</option>
            {instituicoesDaPena.map((i) => (
              <option key={i.idInstituicao} value={i.idInstituicao}>
                {i.nome}
              </option>
            ))}
          </select>
        </div>
      </div>

      {/* Grid of Lines (Table) */}
      <div className="bg-white rounded-2xl p-6 sm:p-8 border border-slate-200 shadow-sm space-y-6">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-4 border-b border-slate-100">
          <div>
            <h3 className="font-bold text-slate-900 text-sm">Lançamentos de Horas</h3>
            <p className="text-xs text-slate-500">
              Adicione dias avulsos ou gere a grade completa do mês
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={handleAdicionarDia}
              className="flex items-center space-x-1 px-3 py-1.5 bg-purple-600 hover:bg-purple-700 text-white rounded-lg text-xs font-bold transition-colors cursor-pointer"
            >
              <Plus className="w-3.5 h-3.5" />
              <span>+ Adicionar Dia</span>
            </button>
            <button
              type="button"
              onClick={handleAdicionarMes}
              className="flex items-center space-x-1 px-3 py-1.5 bg-blue-600 hover:bg-blue-700 text-white rounded-lg text-xs font-bold transition-colors cursor-pointer"
            >
              <Calendar className="w-3.5 h-3.5" />
              <span>Adicionar Mês</span>
            </button>
            <button
              type="button"
              onClick={handleLimparGrade}
              className="px-3 py-1.5 bg-slate-100 hover:bg-slate-200 text-slate-700 rounded-lg text-xs font-bold border border-slate-300 transition-colors cursor-pointer"
            >
              Limpar Grade
            </button>
          </div>
        </div>

        {linhas.length > 0 ? (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs border-collapse">
              <thead>
                <tr className="bg-slate-50 text-slate-700 uppercase font-bold border-b border-slate-200">
                  <th className="py-2.5 px-3">Data</th>
                  <th className="py-2.5 px-3">Entrada</th>
                  <th className="py-2.5 px-3">Almoço</th>
                  <th className="py-2.5 px-3">Retorno</th>
                  <th className="py-2.5 px-3">Saída</th>
                  <th className="py-2.5 px-3">Horas</th>
                  <th className="py-2.5 px-3">Atividades</th>
                  <th className="py-2.5 px-2 text-center">Ação</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {linhas.map((linha) => (
                  <tr key={linha.id} className="hover:bg-slate-50">
                    <td className="py-2 px-3">
                      <input
                        type="date"
                        value={linha.data}
                        onChange={(e) => handleAtualizarLinha(linha.id, 'data', e.target.value)}
                        className="px-2 py-1 border border-slate-300 rounded text-xs bg-white"
                      />
                    </td>
                    <td className="py-2 px-3">
                      <input
                        type="time"
                        value={linha.inicio}
                        onChange={(e) => handleAtualizarLinha(linha.id, 'inicio', e.target.value)}
                        className="px-2 py-1 border border-slate-300 rounded text-xs bg-white w-20"
                      />
                    </td>
                    <td className="py-2 px-3">
                      <input
                        type="time"
                        value={linha.almoco}
                        onChange={(e) => handleAtualizarLinha(linha.id, 'almoco', e.target.value)}
                        className="px-2 py-1 border border-slate-300 rounded text-xs bg-white w-20"
                      />
                    </td>
                    <td className="py-2 px-3">
                      <input
                        type="time"
                        value={linha.volta}
                        onChange={(e) => handleAtualizarLinha(linha.id, 'volta', e.target.value)}
                        className="px-2 py-1 border border-slate-300 rounded text-xs bg-white w-20"
                      />
                    </td>
                    <td className="py-2 px-3">
                      <input
                        type="time"
                        value={linha.saida}
                        onChange={(e) => handleAtualizarLinha(linha.id, 'saida', e.target.value)}
                        className="px-2 py-1 border border-slate-300 rounded text-xs bg-white w-20"
                      />
                    </td>
                    <td className="py-2 px-3 font-bold text-emerald-600 whitespace-nowrap">
                      {formatarMinutos(linha.minutos)}
                      {passaDoLimite(linha.data) && (
                        <span className="block text-[10px] text-amber-700">Mais de 8h no dia</span>
                      )}
                    </td>
                    <td className="py-2 px-3">
                      <input
                        type="text"
                        value={linha.atividades}
                        onChange={(e) =>
                          handleAtualizarLinha(linha.id, 'atividades', e.target.value)
                        }
                        placeholder="Atividades realizadas"
                        className="px-2 py-1 border border-slate-300 rounded text-xs bg-white w-full min-w-[200px]"
                      />
                    </td>
                    <td className="py-2 px-2 text-center">
                      <button
                        type="button"
                        onClick={() => handleRemoverLinha(linha.id)}
                        className="p-1 text-slate-400 hover:text-red-600 rounded cursor-pointer"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <div className="text-center py-10 text-slate-400 text-xs">
            Nenhum dia na grade. Clique em "+ Adicionar Dia" ou "Adicionar Mês" acima.
          </div>
        )}

        {/* Total Summary Footer */}
        <div className="flex flex-col sm:flex-row items-center justify-between gap-4 pt-4 border-t border-slate-100 bg-slate-50 p-4 rounded-xl">
          <div className="flex items-center space-x-3">
            <span className="text-xs font-bold text-slate-600 uppercase">Total a Registrar:</span>
            <span className="text-xl font-black text-purple-700 font-mono">
              {formatarMinutos(totalMinutos)}
            </span>
            <span className="text-xs text-slate-500">({linhas.length} dias)</span>
          </div>

          <button
            type="button"
            onClick={handleSubmit}
            disabled={salvando || linhas.length === 0}
            className="w-full sm:w-auto px-6 py-2.5 bg-emerald-600 hover:bg-emerald-700 text-white rounded-xl text-xs font-bold shadow-xs transition-colors cursor-pointer disabled:opacity-50"
          >
            {salvando ? 'Salvando...' : 'Confirmar e Salvar Registros'}
          </button>
        </div>
      </div>
    </div>
  );
};
