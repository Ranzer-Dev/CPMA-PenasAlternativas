import React, { useEffect, useState } from 'react';
import { api } from '../services/api';
import { EventoAdministrativoDTO } from '../types';

export const LIMITE_EVENTOS = 150;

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

const CELULA = 'py-2.5 px-3';

/** Busca os eventos uma vez; erro fica separado da lista vazia. */
function useEventos() {
  const [eventos, setEventos] = useState<EventoAdministrativoDTO[] | null>(null);
  const [erro, setErro] = useState<string | null>(null);
  useEffect(() => {
    let cancelado = false;
    api
      .get<EventoAdministrativoDTO[]>(`/auditoria/eventos?limite=${LIMITE_EVENTOS}`)
      .then((lista) => !cancelado && setEventos(lista || []))
      .catch((e: any) => !cancelado && setErro(e?.message || 'Não foi possível carregar as ações dos administradores.'));
    return () => {
      cancelado = true;
    };
  }, []);
  return { eventos, erro };
}

const LinhaDoEvento: React.FC<{ evento: EventoAdministrativoDTO }> = ({ evento: e }) => (
  <tr className="hover:bg-slate-50">
    <td className={`${CELULA} font-mono text-slate-600 whitespace-nowrap`}>{new Date(e.dataHora).toLocaleString('pt-BR')}</td>
    <td className={`${CELULA} font-semibold text-slate-800`}>{e.adminNome}</td>
    <td className={`${CELULA} text-slate-700 whitespace-nowrap`}>{NOMES_DAS_ACOES[e.acao] ?? e.acao}</td>
    <td className={`${CELULA} text-slate-600 max-w-md`} title={e.detalhes}>{e.detalhes || '-'}</td>
  </tr>
);

const LinhaDeAviso: React.FC<{ texto: string; className: string }> = ({ texto, className }) => (
  <tr>
    <td colSpan={4} className={`${className} text-center`}>{texto}</td>
  </tr>
);

const TabelaDeEventos: React.FC<{ eventos: EventoAdministrativoDTO[] }> = ({ eventos }) => (
  <div className="overflow-x-auto">
    <table className="w-full text-left text-xs border-collapse">
      <thead>
        <tr className="bg-slate-50 text-slate-700 uppercase font-bold border-b border-slate-200">
          <th className={CELULA}>Data e Hora</th>
          <th className={CELULA}>Administrador</th>
          <th className={CELULA}>Ação</th>
          <th className={CELULA}>Detalhes</th>
        </tr>
      </thead>
      <tbody className="divide-y divide-slate-100">
        {eventos.map((e) => <LinhaDoEvento key={e.idEvento} evento={e} />)}
        {eventos.length === 0 && <LinhaDeAviso texto="Nenhuma ação registrada." className="py-8 text-slate-400" />}
        {eventos.length >= LIMITE_EVENTOS && (
          <LinhaDeAviso texto={`Mostrando as ${LIMITE_EVENTOS} mais recentes.`} className="py-3 text-xs text-slate-500" />
        )}
      </tbody>
    </table>
  </div>
);

/** O que cada administrador fez, mais recente primeiro (B19). Os detalhes vêm do servidor, sem acento. */
export const AcoesDosAdministradores: React.FC = () => {
  const { eventos, erro } = useEventos();
  return (
    <div className="bg-white rounded-2xl border border-slate-200 shadow-sm p-5 space-y-4">
      <h3 className="font-bold text-slate-900">Ações dos administradores</h3>
      {erro && <p className="text-xs text-red-700">{erro}</p>}
      {!erro && !eventos && <p className="text-xs text-slate-500">Carregando...</p>}
      {eventos && <TabelaDeEventos eventos={eventos} />}
    </div>
  );
};
