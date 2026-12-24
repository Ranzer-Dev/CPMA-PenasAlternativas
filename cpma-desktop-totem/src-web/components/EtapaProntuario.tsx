import React, { useState } from 'react';
import { CheckCircle2, Clock, Building2, Calendar, FileText, Printer, LogOut, Award } from 'lucide-react';
import { ProntuarioApenado } from '../types';
import { fimDoDia, formatarDataBr, formatarMinutos, formatarPercentual, horasDaPena, inicioDoDia, mascararCpf, nomeDaInstituicao } from '../utils/prontuario';

export interface EtapaProntuarioProps {
  prontuario: ProntuarioApenado;
  segundosRestantes: number;
  onMaisTempo: () => void;
  onImprimir: () => void;
  onFinalizar: () => void;
}

export const EtapaProntuario: React.FC<EtapaProntuarioProps> = ({ prontuario, segundosRestantes, onMaisTempo, onImprimir, onFinalizar }) => {
  const [escolhida, setEscolhida] = useState(0); // a mais recente
  const atual = prontuario.penas[escolhida];
  const pena = atual?.pena ?? null;
  const registros = atual?.registros ?? [];
  const horas = atual && horasDaPena(atual, atual.pena);

  return (
    <div className="space-y-6">
      {/* Barra de Sessão Temporária LGPD (Oculta na impressão) */}
      <div className="no-print flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-emerald-500/40 bg-emerald-950/30 px-6 py-3.5">
        <div className="flex items-center gap-3">
          <CheckCircle2 className="h-6 w-6 text-emerald-400" />
          <div>
            <span className="text-sm font-bold text-white">
              Identidade Confirmada por Biometria Facial
            </span>
          </div>
        </div>

        <div className="flex items-center gap-3">
          <div className="flex items-center gap-2 rounded-xl bg-slate-900/90 border border-slate-700 px-3.5 py-1.5 text-xs font-semibold text-amber-300">
            <Clock className="h-4 w-4" />
            <span>Encerramento automático em {segundosRestantes}s</span>
            <button
              type="button"
              onClick={() => onMaisTempo()}
              className="ml-1 underline text-blue-300 hover:text-blue-200"
            >
              +30s
            </button>
          </div>

          <button
            type="button"
            onClick={onImprimir}
            className="inline-flex items-center gap-2 rounded-xl border border-blue-500/40 bg-blue-600/20 hover:bg-blue-600/30 px-4 py-2 text-xs font-bold text-blue-200 transition"
          >
            <Printer className="h-4 w-4" />
            Imprimir Comprovante
          </button>

          <button
            type="button"
            onClick={onFinalizar}
            className="inline-flex items-center gap-2 rounded-xl bg-rose-600 hover:bg-rose-500 px-4 py-2 text-xs font-bold text-white shadow transition"
          >
            <LogOut className="h-4 w-4" />
            Finalizar Consulta
          </button>
        </div>
      </div>

      {/* Cabeçalho exclusivo para folha impressa */}
      <div className="hidden print-only border-b-2 border-slate-800 pb-4 mb-4">
        <h1 className="text-xl font-bold">
          GOVERNO DO ESTADO DE SÃO PAULO — CPMA (COMPROVANTE DE CUMPRIMENTO DE PENA)
        </h1>
        <p className="text-xs">
          Emitido no Terminal de Autoatendimento em {new Date().toLocaleString('pt-BR')}
        </p>
      </div>

      {prontuario.penas.length > 1 && (
        <div className="no-print rounded-2xl border border-amber-500/40 bg-amber-950/25 p-4 space-y-3">
          <p className="text-sm font-bold text-amber-200">
            Você tem {prontuario.penas.length} penas. Toque para ver as horas de cada uma:
          </p>
          <div className="flex flex-wrap gap-3">
            {prontuario.penas.map(({ pena: opcao }, i) => (
              <button
                key={opcao.idPena}
                type="button"
                aria-pressed={i === escolhida}
                onClick={() => setEscolhida(i)}
                className={`rounded-xl border px-4 py-3 text-sm font-bold transition ${
                  i === escolhida
                    ? 'border-blue-400 bg-blue-600 text-white'
                    : 'border-slate-700 bg-slate-900 text-slate-200 hover:bg-slate-800'
                }`}
              >
                Início {formatarDataBr(opcao.dataInicio)} • {opcao.horasTotais}h
              </button>
            ))}
          </div>
        </div>
      )}

      {/* Cartão de Identificação + Progresso da Pena */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* Perfil do Apenado */}
        <div className="lg:col-span-4 rounded-3xl border border-slate-800 bg-slate-900/80 p-6 flex flex-col justify-between space-y-4">
          <div className="flex items-center gap-4">
            {prontuario.usuario.foto ? (
              <img
                src={prontuario.usuario.foto}
                alt={prontuario.usuario.nome}
                className="h-20 w-20 rounded-2xl object-cover border-2 border-emerald-500/50"
              />
            ) : (
              <div className="h-20 w-20 rounded-2xl bg-slate-800 flex items-center justify-center text-2xl font-bold text-slate-400">
                {prontuario.usuario.nome.charAt(0)}
              </div>
            )}
            <div>
              <span className="text-[11px] font-bold uppercase tracking-wider text-slate-400">
                Prestador / Apenado
              </span>
              <h3 className="text-xl font-extrabold text-white">
                {prontuario.usuario.nome}
              </h3>
              <p className="text-xs font-mono text-slate-300 mt-0.5">
                CPF: {mascararCpf(prontuario.usuario.cpf)}
              </p>
            </div>
          </div>

          <div className="space-y-2.5 border-t border-slate-800 pt-4 text-sm">
            <div className="flex items-center justify-between">
              <span className="text-slate-400">Código do Apenado:</span>
              <span className="font-mono font-bold text-slate-200">
                {prontuario.usuario.codigo || 'Não informado'}
              </span>
            </div>
            <div className="flex items-center justify-between">
              <span className="text-slate-400">Instituição Parceira:</span>
              <span className="font-semibold text-blue-300 text-right">
                {nomeDaInstituicao(pena, 'A definir')}
              </span>
            </div>
            <div className="flex items-center justify-between">
              <span className="text-slate-400">Início da Pena:</span>
              <span className="font-semibold text-slate-200">
                {formatarDataBr(pena?.dataInicio)}
              </span>
            </div>
          </div>
        </div>

        {/* Resumo de Horas e Barra de Progresso */}
        <div className="lg:col-span-8 rounded-3xl border border-slate-800 bg-slate-900/80 p-6 space-y-5">
          {pena && horas ? (
            <>
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <span className="text-xs font-bold uppercase tracking-wider text-blue-400">
                    Acompanhamento de Pena Alternativa
                  </span>
                  <h3 className="text-xl font-extrabold text-white flex items-center gap-2">
                    <Building2 className="h-5 w-5 text-blue-400" />
                    {nomeDaInstituicao(pena, 'A definir')}
                  </h3>
                </div>

                <span
                  className={`rounded-full px-3.5 py-1 text-xs font-extrabold uppercase tracking-wider ${
                    horas.concluida
                      ? 'bg-emerald-500/20 text-emerald-300 border border-emerald-500/40'
                      : 'bg-blue-500/20 text-blue-300 border border-blue-500/40'
                  }`}
                >
                  {horas.concluida
                    ? 'Pena Concluída'
                    : 'Em Cumprimento'}
                </span>
              </div>

              {/* Cards Numéricos */}
              <div className="grid grid-cols-3 gap-4">
                <div className="rounded-2xl border border-slate-800 bg-slate-950/70 p-4">
                  <span className="text-xs text-slate-400">Total a Cumprir</span>
                  <p className="text-2xl font-extrabold text-white mt-1">
                    {horas.total}
                    h
                  </p>
                </div>

                <div className="rounded-2xl border border-emerald-500/30 bg-emerald-950/25 p-4">
                  <span className="text-xs text-emerald-300">Horas Cumpridas</span>
                  <p className="text-2xl font-extrabold text-emerald-400 mt-1">
                    {formatarMinutos(horas.minutosCumpridos)}
                  </p>
                </div>

                <div className="rounded-2xl border border-amber-500/30 bg-amber-950/25 p-4">
                  <span className="text-xs text-amber-300">Horas Restantes</span>
                  <p className="text-2xl font-extrabold text-amber-400 mt-1">
                    {formatarMinutos(horas.minutosRestantes)}
                  </p>
                </div>
              </div>

              {/* Barra de Progresso */}
              <div className="space-y-2">
                <div className="flex items-center justify-between text-xs font-bold">
                  <span className="text-slate-300 flex items-center gap-1.5">
                    <Award className="h-4 w-4 text-emerald-400" />
                    Progresso Total de Cumprimento
                  </span>
                  <span className="text-emerald-400 text-sm">
                    {formatarPercentual(horas.percentual)}%
                  </span>
                </div>
                <div className="h-4 w-full overflow-hidden rounded-full bg-slate-800 p-0.5">
                  <div
                    className="h-full rounded-full bg-gradient-to-r from-blue-500 to-emerald-400 transition-all duration-500"
                    style={{
                      width: `${Math.min(
                        100,
                        Math.max(0, horas.percentual),
                      )}%`,
                    }}
                  />
                </div>
              </div>

              {pena.atividadesAcordadas && (
                <div className="rounded-2xl border border-slate-800 bg-slate-950/50 p-3.5 text-xs text-slate-300">
                  <span className="font-bold text-slate-200">Atividades Acordadas: </span>
                  {pena.atividadesAcordadas}
                </div>
              )}
            </>
          ) : pena ? (
            <div className="h-full flex flex-col items-center justify-center text-center py-8 text-amber-300">
              <FileText className="h-10 w-10 mb-2 opacity-50" />
              <p className="font-bold">Não foi possível carregar as horas desta pena.</p>
              <p className="text-xs text-slate-400">Tente de novo mais tarde ou procure o atendente.</p>
            </div>
          ) : (
            <div className="h-full flex flex-col items-center justify-center text-center py-8 text-slate-400">
              <FileText className="h-10 w-10 mb-2 opacity-50" />
              <p className="font-bold text-slate-200">Nenhuma pena ativa vinculada</p>
              <p className="text-xs">Procure o agente responsável para mais informações.</p>
            </div>
          )}
        </div>
      </div>

      {/* Histórico de Registros de Comparecimento / Frequência */}
      <div className="rounded-3xl border border-slate-800 bg-slate-900/80 p-6 space-y-4">
        <div className="flex items-center justify-between">
          <h3 className="text-base font-extrabold text-white flex items-center gap-2">
            <Calendar className="h-5 w-5 text-blue-400" />
            Histórico de Dias Trabalhados ({registros.length} registros)
          </h3>
        </div>

        {atual?.registrosFalharam ? (
          <p className="text-sm text-amber-300 py-4 text-center">
            Não foi possível carregar os dias trabalhados. Tente de novo mais tarde ou procure o atendente.
          </p>
        ) : registros.length === 0 ? (
          <p className="text-sm text-slate-400 py-4 text-center">
            Ainda não há registros de trabalho lançados para esta pena.
          </p>
        ) : (
          <div className="max-h-56 overflow-y-auto rounded-2xl border border-slate-800">
            <table className="w-full text-left text-sm">
              <thead className="bg-slate-950 text-xs uppercase text-slate-400 sticky top-0">
                <tr>
                  <th className="px-4 py-3">Data do Comparecimento</th>
                  <th className="px-4 py-3">Entrada</th>
                  <th className="px-4 py-3">Saída</th>
                  <th className="px-4 py-3 text-right">Horas Computadas</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/80 bg-slate-900/40">
                {registros.map((reg) => (
                  <tr key={reg.idRegistro} className="hover:bg-slate-800/40">
                    <td className="px-4 py-2.5 font-semibold text-slate-200">
                      {formatarDataBr(reg.dataTrabalho)}
                    </td>
                    <td className="px-4 py-2.5 font-mono text-slate-300">
                      {inicioDoDia(reg)}
                    </td>
                    <td className="px-4 py-2.5 font-mono text-slate-300">
                      {fimDoDia(reg)}
                    </td>
                    <td className="px-4 py-2.5 text-right font-mono font-bold text-emerald-400">
                      +{formatarMinutos(reg.minutosCumpridos)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
};
