import React, { useEffect, useState } from 'react';
import { api } from '../services/api';
import { EventoAdministrativoDTO } from '../types';

const LIMITE_EVENTOS = 150;

const NOMES_DAS_ACOES: Record<string, string> = {
  APENADO_CADASTRADO: 'Apenado cadastrado',
  APENADO_EDITADO: 'Apenado editado',
  APENADO_EXCLUIDO: 'Apenado excluído',
  PENA_CADASTRADA: 'Pena cadastrada',
  PENA_EDITADA: 'Pena editada',
  PENA_EXCLUIDA: 'Pena excluída',
  REGISTRO_TRABALHO_EXCLUIDO: 'Registro de trabalho excluído',
  CODIGO_TOTEM_GERADO: 'Código do totem gerado',
  ADMINISTRADOR_CRIADO: 'Administrador criado',
  SENHA_TROCADA: 'Senha trocada',
  SENHA_REDEFINIDA: 'Senha redefinida',
};

/** O que cada administrador fez, mais recente primeiro (B19). Os detalhes vêm do servidor, sem acento. */
export const AcoesDosAdministradores: React.FC = () => {
  const [eventos, setEventos] = useState<EventoAdministrativoDTO[] | null>(null);
  const [erro, setErro] = useState<string | null>(null);

  useEffect(() => {
    let cancelado = false;
    api
      .get<EventoAdministrativoDTO[]>(`/auditoria/eventos?limite=${LIMITE_EVENTOS}`)
      .then((lista) => {
        if (!cancelado) setEventos(lista || []);
      })
      .catch((e: any) => {
        if (!cancelado) setErro(e?.message || 'Não foi possível carregar as ações dos administradores.');
      });
    return () => {
      cancelado = true;
    };
  }, []);

  return (
    <div className="bg-white rounded-2xl border border-slate-200 shadow-sm p-5 space-y-4">
      <h3 className="font-bold text-slate-900">Ações dos administradores</h3>
      {erro && <p className="text-xs text-red-700">{erro}</p>}
      {!erro && eventos === null && <p className="text-xs text-slate-500">Carregando...</p>}
      {eventos && (
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs border-collapse">
            <thead>
              <tr className="bg-slate-50 text-slate-700 uppercase font-bold border-b border-slate-200">
                <th className="py-2.5 px-3">Data e Hora</th>
                <th className="py-2.5 px-3">Administrador</th>
                <th className="py-2.5 px-3">Ação</th>
                <th className="py-2.5 px-3">Detalhes</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {eventos.map((e) => (
                <tr key={e.idEvento} className="hover:bg-slate-50">
                  <td className="py-2.5 px-3 font-mono text-slate-600 whitespace-nowrap">
                    {e.dataHora ? new Date(e.dataHora).toLocaleString('pt-BR') : '-'}
                  </td>
                  <td className="py-2.5 px-3 font-semibold text-slate-800">{e.adminNome}</td>
                  <td className="py-2.5 px-3 text-slate-700 whitespace-nowrap">{NOMES_DAS_ACOES[e.acao] || e.acao}</td>
                  <td className="py-2.5 px-3 text-slate-600 max-w-md" title={e.detalhes}>
                    {e.detalhes || '-'}
                  </td>
                </tr>
              ))}
              {eventos.length === 0 && (
                <tr>
                  <td colSpan={4} className="py-8 text-center text-slate-400">
                    Nenhuma ação registrada.
                  </td>
                </tr>
              )}
              {eventos.length >= LIMITE_EVENTOS && (
                <tr>
                  <td colSpan={4} className="py-3 text-center text-xs text-slate-500">
                    Mostrando as {LIMITE_EVENTOS} mais recentes.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
};
