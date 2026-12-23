import React, { useState, useEffect } from 'react';
import {
  Usuario,
  Pena,
  RegistroDeTrabalho,
  ResumoCumprimentoResponse,
  CodigoAcessoResponse,
} from '../types';
import { api, normalizarFotoBase64 } from '../services/api';
import { formatarCPF, formatarData, formatarMinutos, formatarPercentual, formatarTelefone } from '../utils/formatters';
import {
  ArrowLeft,
  Printer,
  Edit,
  Clock,
  KeyRound,
  AlertTriangle,
  User,
  AlertCircle,
  Trash2,
} from 'lucide-react';

interface HorasDaPena {
  registros: RegistroDeTrabalho[];
  resumo: ResumoCumprimentoResponse;
}

async function buscarHoras(idPena: number): Promise<HorasDaPena> {
  const [registros, resumo] = await Promise.all([
    api.get<RegistroDeTrabalho[]>(`/registros-trabalho/pena/${idPena}`),
    api.get<ResumoCumprimentoResponse>(`/registros-trabalho/pena/${idPena}/resumo`),
  ]);
  return { registros: registros || [], resumo };
}

interface DetalheApenadoViewProps {
  usuario: Usuario;
  adminId: number;
  onVoltar: () => void;
  onEditarUsuario: (u: Usuario) => void;
  onNovoPonto: (idUsuario: number, idPena?: number) => void;
  onNovaPena: (idUsuario: number) => void;
}

/** "Bairro, Cidade - UF" com o que houver; nada informado nao vira Votorantim - SP (B87). */
function municipioDoApenado(u: Pick<Usuario, 'bairro' | 'cidade' | 'uf'>): string {
  const cidadeUf = [u.cidade, u.uf].filter(Boolean).join(' - ');
  return [u.bairro, cidadeUf].filter(Boolean).join(', ') || 'Município não informado';
}

export const DetalheApenadoView: React.FC<DetalheApenadoViewProps> = ({
  usuario: usuarioDaLista,
  adminId,
  onVoltar,
  onEditarUsuario,
  onNovoPonto,
  onNovaPena,
}) => {
  // A lista nao traz a foto (B45): a ficha busca o apenado completo e, enquanto isso, mostra o da lista.
  const [completo, setCompleto] = useState<Usuario | null>(null);
  const usuario = completo?.idUsuario === usuarioDaLista.idUsuario ? completo : usuarioDaLista;

  useEffect(() => {
    let cancelado = false;
    api
      .get<Usuario>(`/usuarios/${usuarioDaLista.idUsuario}`)
      .then((u) => {
        if (!cancelado && u) setCompleto(u);
      })
      .catch(() => {});
    return () => {
      cancelado = true;
    };
  }, [usuarioDaLista.idUsuario]);

  // null: ainda nao carregou, ou falhou. Nunca vira zero na tela.
  const [penas, setPenas] = useState<Pena[] | null>(null);
  const [penaId, setPenaId] = useState<number | undefined>();
  const [horas, setHoras] = useState<HorasDaPena | null>(null);
  const penaAtiva = penas?.find((p) => p.idPena === penaId) ?? null;
  const registros = horas?.registros ?? [];
  const resumo = horas?.resumo;
  const concluida = resumo?.status === 'CONCLUIDA'; // quem decide e o servidor, que tambem recusa novas jornadas (B55)

  const [codigoTotemGerado, setCodigoTotemGerado] = useState<CodigoAcessoResponse | null>(null);
  const [gerandoCodigo, setGerandoCodigo] = useState(false);
  const [excluindoId, setExcluindoId] = useState<number | null>(null);
  const [erroAcao, setErroAcao] = useState<string | null>(null);

  useEffect(() => {
    let cancelado = false;
    api
      .get<Pena[]>(`/penas/usuario/${usuario.idUsuario}`)
      .then((lista) => {
        if (cancelado) return;
        setPenas(lista || []);
        setPenaId(lista?.[0]?.idPena); // a mais recente; as outras ficam no seletor
      })
      .catch((e: any) => {
        if (!cancelado) setErroAcao(e?.message || 'Erro ao carregar as penas do apenado.');
      });
    return () => {
      cancelado = true;
    };
  }, [usuario.idUsuario]);

  useEffect(() => {
    setHoras(null);
    if (!penaId) return;
    let cancelado = false;
    buscarHoras(penaId)
      .then((dados) => {
        if (!cancelado) setHoras(dados);
      })
      .catch((e: any) => {
        if (!cancelado) setErroAcao(e?.message || 'Erro ao carregar as horas desta pena.');
      });
    return () => {
      cancelado = true;
    };
  }, [penaId]);

  const handleEscolherPena = (id: number) => {
    setErroAcao(null);
    setPenaId(id);
  };

  // O servidor cancela o PIN ativo ao gerar outro: quem ja recebeu um nao entra mais com ele (B90).
  const handleGerarCodigoTotem = async () => {
    const confirmado = confirm(
      `Gerar um PIN novo para ${usuario.nome}? Se ele já recebeu um PIN que ainda vale, aquele deixa de valer e só o novo entra no totem.`
    );
    if (!confirmado) return;
    setGerandoCodigo(true);
    setErroAcao(null);
    try {
      const data = await api.post<CodigoAcessoResponse>('/totem/codigo-temporario', {
        usuarioId: usuario.idUsuario,
        adminId: adminId || 1,
        minutosValidade: 1440,
      });
      setCodigoTotemGerado(data);
    } catch (e: any) {
      setErroAcao(e?.message || 'Erro ao gerar código de acesso temporário para o Totem.');
    } finally {
      setGerandoCodigo(false);
    }
  };

  const handleExcluirRegistro = async (r: RegistroDeTrabalho) => {
    const horario = `${r.horarioInicio || '--:--'} às ${r.horarioSaida || r.horarioAlmoco || '--:--'}`;
    const confirmado = confirm(
      `Excluir o registro de ${formatarData(r.dataTrabalho)}, ${horario} (${formatarMinutos(r.minutosCumpridos)})?\n\n` +
        'Essas horas saem do total da pena. Para corrigir, exclua e lance de novo.'
    );
    if (!confirmado) return;

    setExcluindoId(r.idRegistro);
    setErroAcao(null);
    try {
      await api.delete(`/registros-trabalho/${r.idRegistro}`);
      setHoras(await buscarHoras(r.penaId));
    } catch (e: any) {
      setErroAcao(e?.message || 'Erro ao excluir o registro de trabalho.');
    } finally {
      setExcluindoId(null);
    }
  };

  const handleImprimir = () => {
    if (window.electronAPI?.print) {
      window.electronAPI.print();
    } else {
      window.print();
    }
  };

  const fotoUrl = normalizarFotoBase64(usuario.foto);

  return (
    <div className="max-w-6xl mx-auto px-4 py-8 space-y-6">
      {/* Top Bar Actions */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 print:hidden">
        <button
          onClick={onVoltar}
          className="flex items-center space-x-1.5 text-xs font-semibold text-slate-600 hover:text-slate-900 bg-white border border-slate-300 px-3 py-2 rounded-lg shadow-2xs hover:bg-slate-50 transition-colors w-fit cursor-pointer"
        >
          <ArrowLeft className="w-4 h-4" />
          <span>Voltar à Busca</span>
        </button>

        <div className="flex flex-wrap items-center gap-2">
          <button
            onClick={handleGerarCodigoTotem}
            disabled={gerandoCodigo}
            className="flex items-center space-x-1.5 px-3 py-2 bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-bold rounded-lg shadow-xs transition-colors cursor-pointer disabled:opacity-50"
          >
            <KeyRound className="w-3.5 h-3.5" />
            <span>{gerandoCodigo ? 'Gerando...' : 'Gerar PIN Totem (24h)'}</span>
          </button>

          <button
            onClick={() => onNovoPonto(usuario.idUsuario, penaId)}
            className="flex items-center space-x-1.5 px-3 py-2 bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-bold rounded-lg shadow-xs transition-colors cursor-pointer"
          >
            <Clock className="w-3.5 h-3.5" />
            <span>Lançar Ponto</span>
          </button>

          <button
            onClick={() => onEditarUsuario(usuario)}
            className="flex items-center space-x-1.5 px-3 py-2 bg-slate-100 hover:bg-slate-200 text-slate-700 text-xs font-bold rounded-lg border border-slate-300 transition-colors cursor-pointer"
          >
            <Edit className="w-3.5 h-3.5" />
            <span>Editar Ficha</span>
          </button>

          <button
            onClick={handleImprimir}
            className="flex items-center space-x-1.5 px-3 py-2 bg-slate-800 hover:bg-slate-900 text-white text-xs font-bold rounded-lg shadow-xs transition-colors cursor-pointer"
          >
            <Printer className="w-3.5 h-3.5" />
            <span>Imprimir Ficha</span>
          </button>
        </div>
      </div>

      {erroAcao && (
        <div className="p-3.5 bg-red-50 border border-red-200 text-red-700 text-xs rounded-xl flex items-center space-x-2 print:hidden">
          <AlertCircle className="w-4 h-4 shrink-0 text-red-600" />
          <span>{erroAcao}</span>
        </div>
      )}

      {/* PIN Code Generated Notification Banner */}
      {codigoTotemGerado && (
        <div className="bg-indigo-50 border-2 border-indigo-300 rounded-2xl p-5 flex flex-col sm:flex-row items-center justify-between gap-4 animate-in fade-in print:hidden">
          <div className="flex items-center space-x-4">
            <div className="w-12 h-12 rounded-xl bg-indigo-600 text-white flex items-center justify-center shrink-0">
              <KeyRound className="w-6 h-6" />
            </div>
            <div>
              <span className="text-xs font-bold text-indigo-700 uppercase tracking-wide">
                Senha de 6 dígitos gerada para consulta no Totem (via Cabo-Rede)
              </span>
              <p className="text-xs text-slate-600">
                O apenado deve digitar este código no terminal Totem. Expira em:{' '}
                <strong>
                  {codigoTotemGerado.dataExpiracao
                    ? new Date(codigoTotemGerado.dataExpiracao).toLocaleString('pt-BR')
                    : '24 horas'}
                </strong>
              </p>
            </div>
          </div>
          <div className="flex items-center space-x-3">
            <div className="px-5 py-2.5 bg-white border-2 border-indigo-400 rounded-xl font-mono text-2xl font-black text-indigo-700 tracking-widest shadow-inner">
              {codigoTotemGerado.codigo}
            </div>
            <button
              onClick={() => setCodigoTotemGerado(null)}
              className="text-xs text-slate-500 hover:text-slate-800 font-semibold px-2 py-1 cursor-pointer"
            >
              Fechar
            </button>
          </div>
        </div>
      )}

      {/* Main Profile Header Card */}
      <div className="bg-white rounded-2xl p-6 sm:p-8 border border-slate-200 shadow-sm grid grid-cols-1 md:grid-cols-4 gap-6">
        <div className="flex flex-col items-center justify-center text-center space-y-3 md:border-r md:border-slate-100 md:pr-6">
          <div className="w-36 h-36 rounded-2xl bg-slate-100 border-2 border-slate-200 overflow-hidden shadow-xs flex items-center justify-center">
            {fotoUrl ? (
              <img src={fotoUrl} alt={usuario.nome} className="w-full h-full object-cover" />
            ) : (
              <User className="w-16 h-16 text-slate-400" />
            )}
          </div>
          <div>
            <span className="px-2.5 py-1 bg-blue-100 text-blue-800 rounded-full text-xs font-black uppercase tracking-wider">
              {usuario.codigo || 'PENA-001'}
            </span>
          </div>
        </div>

        {/* Info Grid */}
        <div className="md:col-span-3 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4 text-sm">
          <div>
            <label className="text-xs font-bold text-slate-400 uppercase">Nome Completo</label>
            <p className="font-bold text-slate-900 text-base">{usuario.nome}</p>
          </div>
          <div>
            <label className="text-xs font-bold text-slate-400 uppercase">CPF</label>
            <p className="font-mono font-bold text-slate-800">{formatarCPF(usuario.cpf)}</p>
          </div>
          <div>
            <label className="text-xs font-bold text-slate-400 uppercase">Data de Nascimento</label>
            <p className="text-slate-800 font-medium">{formatarData(usuario.dataNascimento)}</p>
          </div>
          <div>
            <label className="text-xs font-bold text-slate-400 uppercase">Telefone / Contato</label>
            <p className="text-slate-800 font-medium">
              {formatarTelefone(usuario.telefone) || 'Não informado'}
            </p>
          </div>
          <div>
            <label className="text-xs font-bold text-slate-400 uppercase">Endereço Residencial</label>
            <p className="text-slate-800 font-medium">{usuario.endereco || 'Não informado'}</p>
          </div>
          <div>
            <label className="text-xs font-bold text-slate-400 uppercase">Bairro / Município</label>
            <p className="text-slate-800 font-medium">
              {municipioDoApenado(usuario)}
            </p>
          </div>
          <div>
            <label className="text-xs font-bold text-slate-400 uppercase">CEP</label>
            <p className="text-slate-800 font-medium">{usuario.cep || '-'}</p>
          </div>
          <div>
            <label className="text-xs font-bold text-slate-400 uppercase">Nacionalidade</label>
            <p className="text-slate-800 font-medium">{usuario.nacionalidade || 'Não informada'}</p>
          </div>
          <div>
            <label className="text-xs font-bold text-slate-400 uppercase">Data de Cadastro</label>
            <p className="text-slate-800 font-medium">{formatarData(usuario.criadoEm)}</p>
          </div>
          {usuario.observacao && (
            <div className="sm:col-span-2 lg:col-span-3 bg-slate-50 p-3 rounded-xl border border-slate-200 mt-2">
              <label className="text-xs font-bold text-slate-500 uppercase">
                Observações do Cadastro
              </label>
              <p className="text-slate-700 text-xs mt-0.5 leading-relaxed">{usuario.observacao}</p>
            </div>
          )}
        </div>
      </div>

      {penas && penas.length > 1 && (
        <div className="bg-amber-50 border border-amber-200 rounded-2xl p-4 flex flex-col sm:flex-row sm:items-center gap-3 text-xs">
          <label htmlFor="pena-exibida" className="font-bold text-amber-900">
            Este apenado tem {penas.length} penas. Exibindo:
          </label>
          <select
            id="pena-exibida"
            value={penaId}
            disabled={excluindoId !== null}
            onChange={(e) => handleEscolherPena(Number(e.target.value))}
            className="flex-1 px-3 py-2 border border-amber-300 rounded-lg bg-white font-semibold text-slate-800"
          >
            {penas.map((p) => (
              <option key={p.idPena} value={p.idPena}>
                Início {formatarData(p.dataInicio)} • {p.horasTotais}h • {p.tipoPena}
              </option>
            ))}
          </select>
        </div>
      )}

      {/* Penalty Execution & Progress Summary */}
      {penaAtiva ? (
        <div className="bg-white rounded-2xl p-6 sm:p-8 border border-slate-200 shadow-sm space-y-6">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 border-b border-slate-100 pb-4">
            <div>
              <span className="text-xs font-bold text-blue-600 uppercase tracking-wider">
                {concluida ? 'Execução Penal' : 'Execução Penal Vigente'} • {penaAtiva.instituicaoPrincipalNome || 'Instituição Vinculada'}
              </span>
              <h3 className="text-xl font-bold text-slate-900">{penaAtiva.tipoPena}</h3>
              <p className="text-xs text-slate-500 mt-0.5">
                {penaAtiva.descricao || (concluida ? 'Pena cumprida' : 'Processo em andamento')}
              </p>
            </div>
            <div className="flex items-center space-x-2">
              {concluida && (
                <span className="px-3 py-1 bg-emerald-600 text-white rounded-lg text-xs font-bold">Concluída</span>
              )}
              <span className="px-3 py-1 bg-slate-100 text-slate-700 rounded-lg text-xs font-semibold">
                Início: {formatarData(penaAtiva.dataInicio)}
              </span>
              {penaAtiva.dataTermino && (
                <span className="px-3 py-1 bg-slate-100 text-slate-700 rounded-lg text-xs font-semibold">
                  Término Previsto: {formatarData(penaAtiva.dataTermino)}
                </span>
              )}
            </div>
          </div>

          {/* Progress Bar & Hours Cards */}
          <div className="space-y-3">
            <div className="flex justify-between text-xs font-bold text-slate-700">
              <span>
                Progresso da Pena: {resumo ? `${formatarPercentual(resumo.percentualConcluido)}%` : '—'}
              </span>
              <span>
                {resumo ? formatarMinutos(resumo.minutosCumpridos) : '—'} cumpridas de {penaAtiva.horasTotais}h totais
              </span>
            </div>
            <div className="w-full h-4 bg-slate-100 rounded-full overflow-hidden border border-slate-200">
              <div
                className="h-full bg-linear-to-r from-blue-600 to-emerald-500 transition-all duration-500 rounded-full"
                style={{ width: `${Math.min(100, resumo?.percentualConcluido || 0)}%` }}
              ></div>
            </div>
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-4 gap-4 pt-2">
            <div className="bg-slate-50 p-4 rounded-xl border border-slate-200 text-center">
              <label className="text-2xs font-bold text-slate-500 uppercase">Horas Totais</label>
              <p className="text-2xl font-black text-slate-900 mt-1">
                {penaAtiva.horasTotais}h
              </p>
            </div>
            <div className="bg-emerald-50 p-4 rounded-xl border border-emerald-200 text-center">
              <label className="text-2xs font-bold text-emerald-700 uppercase">Cumpridas</label>
              <p className="text-2xl font-black text-emerald-700 mt-1">{resumo ? formatarMinutos(resumo.minutosCumpridos) : '—'}</p>
            </div>
            <div className="bg-amber-50 p-4 rounded-xl border border-amber-200 text-center">
              <label className="text-2xs font-bold text-amber-700 uppercase">Restantes</label>
              <p className="text-2xl font-black text-amber-700 mt-1">{resumo ? formatarMinutos(resumo.minutosRestantes) : '—'}</p>
            </div>
            <div className="bg-blue-50 p-4 rounded-xl border border-blue-200 text-center">
              <label className="text-2xs font-bold text-blue-700 uppercase">Carga Semanal</label>
              <p className="text-2xl font-black text-blue-700 mt-1">
                {penaAtiva.horasSemanais}h/sem
              </p>
            </div>
          </div>

          {penaAtiva.atividadesAcordadas && (
            <div className="bg-slate-50 p-4 rounded-xl border border-slate-200 text-xs">
              <span className="font-bold text-slate-700 uppercase block mb-1">
                Atividades Acordadas:
              </span>
              <p className="text-slate-600">{penaAtiva.atividadesAcordadas}</p>
            </div>
          )}
        </div>
      ) : penas && (
        <div className="bg-white rounded-2xl p-8 border border-slate-200 text-center space-y-4">
          <AlertTriangle className="w-10 h-10 text-amber-500 mx-auto" />
          <div>
            <h4 className="text-base font-bold text-slate-900">
              Nenhuma pena cadastrada para este apenado
            </h4>
            <p className="text-xs text-slate-500 mt-1 max-w-md mx-auto">
              Cadastre a pena alternativa para associar a instituição parceira e iniciar o controle de frequência.
            </p>
          </div>
          <button
            onClick={() => onNovaPena(usuario.idUsuario)}
            className="px-4 py-2 bg-blue-600 hover:bg-blue-700 text-white rounded-lg text-xs font-bold cursor-pointer"
          >
            Cadastrar Nova Pena
          </button>
        </div>
      )}

      {/* Work Records Table */}
      <div className="bg-white rounded-2xl p-6 sm:p-8 border border-slate-200 shadow-sm space-y-4">
        <div className="flex items-center justify-between">
          <div>
            <h4 className="text-lg font-bold text-slate-900">Histórico de Registros de Trabalho</h4>
            <p className="text-xs text-slate-500">Folha de presença e controle de horas realizadas</p>
          </div>
          <span className="text-xs font-semibold px-2.5 py-1 bg-slate-100 text-slate-700 rounded-lg">
            {horas ? `${registros.length} registros` : '—'}
          </span>
        </div>

        {registros.length > 0 ? (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm border-collapse">
              <thead>
                <tr className="bg-slate-50 text-slate-700 text-xs font-bold uppercase border-b border-slate-200">
                  <th className="py-3 px-4">Data</th>
                  <th className="py-3 px-4">Instituição</th>
                  <th className="py-3 px-4">Horários</th>
                  <th className="py-3 px-4">Horas Cumpridas</th>
                  <th className="py-3 px-4">Atividades Realizadas</th>
                  <th className="py-3 px-4 text-center print:hidden">Ação</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {registros.map((r) => (
                  <tr key={r.idRegistro} className="hover:bg-slate-50/80 transition-colors">
                    <td className="py-3 px-4 font-semibold text-slate-900 whitespace-nowrap">
                      {formatarData(r.dataTrabalho)}
                    </td>
                    <td className="py-3 px-4 text-xs text-slate-700 whitespace-nowrap">
                      {r.instituicaoNome || penaAtiva?.instituicaoPrincipalNome || '-'}
                    </td>
                    <td className="py-3 px-4 text-xs font-mono text-slate-600 whitespace-nowrap">
                      {r.horarioInicio || '--:--'} às {r.horarioSaida || '--:--'}
                      {r.horarioAlmoco && ` (Intervalo: ${r.horarioAlmoco}-${r.horarioVolta || 'sem volta'})`}
                    </td>
                    <td className="py-3 px-4 font-bold text-emerald-600 whitespace-nowrap">
                      +{formatarMinutos(r.minutosCumpridos)}
                    </td>
                    <td className="py-3 px-4 text-xs text-slate-600 max-w-md">
                      {r.atividades || 'Não informadas'}
                    </td>
                    <td className="py-3 px-4 text-center print:hidden">
                      <button
                        type="button"
                        title="Excluir registro"
                        aria-label={`Excluir registro de ${formatarData(r.dataTrabalho)}`}
                        disabled={excluindoId !== null}
                        onClick={() => handleExcluirRegistro(r)}
                        className="p-1 text-slate-400 hover:text-red-600 rounded cursor-pointer disabled:opacity-50"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <p className="text-center py-8 text-xs text-slate-400">
            {horas || penas?.length === 0 ? 'Nenhum registro de trabalho lançado ainda.' : 'Registros ainda não carregados.'}
          </p>
        )}
      </div>
    </div>
  );
};
