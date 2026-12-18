import { PenaResponse, ProntuarioApenado, RegistroTrabalhoResponse } from '../types';

export interface HorasDaPena {
  total: number;
  cumpridas: number;
  restantes: number;
  percentual: number;
  concluida: boolean;
}

/** Numeros do cartao de acompanhamento: vem do resumo do backend; sem resumo, so o total da pena. */
export function horasDaPena(p: Pick<ProntuarioApenado, 'resumo'>, pena: PenaResponse): HorasDaPena {
  return p.resumo ? horasDoResumo(p.resumo, pena) : horasSemResumo(pena);
}

/** Sem o resumo do backend so se sabe o total da pena. */
function horasSemResumo(pena: PenaResponse): HorasDaPena {
  const total = pena.horasTotais ?? 0;
  return { total, cumpridas: 0, restantes: total, percentual: 0, concluida: false };
}

function horasDoResumo(r: NonNullable<ProntuarioApenado['resumo']>, pena: PenaResponse): HorasDaPena {
  const total = r.horasTotais ?? pena.horasTotais ?? 0;
  const cumpridas = r.horasCumpridas ?? 0;
  return {
    total,
    cumpridas,
    restantes: r.horasRestantes ?? Math.max(0, total - cumpridas),
    percentual: r.percentualConcluido ?? 0,
    concluida: r.status === 'CONCLUIDA',
  };
}

export function nomeDaInstituicao(pena: PenaResponse | null | undefined, semNome: string): string {
  if (pena?.instituicaoPrincipalNome) return pena.instituicaoPrincipalNome;
  if (pena?.instituicaoPrincipalId) return `Instituição #${pena.instituicaoPrincipalId}`;
  return semNome;
}

/** Ultimo horario do dia: a saida, ou o almoco quando so houve o turno da manha. */
export function fimDoDia(reg: RegistroTrabalhoResponse): string {
  return (reg.horarioSaida || reg.horarioAlmoco || '').slice(0, 5);
}

export function inicioDoDia(reg: RegistroTrabalhoResponse): string {
  return (reg.horarioInicio || '').slice(0, 5);
}

/** CPF parcialmente oculto no prontuario (privacidade): ***.456.789-** */
export function mascararCpf(cpf?: string): string {
  if (!cpf) return '***.***.***-**';
  const limpo = cpf.replace(/\D/g, '');
  if (limpo.length !== 11) return cpf;
  return `***.${limpo.slice(3, 6)}.${limpo.slice(6, 9)}-**`;
}

export function formatarDataBr(iso?: string): string {
  if (!iso) return '—';
  const partes = iso.split('T')[0].split('-');
  if (partes.length === 3) {
    return `${partes[2]}/${partes[1]}/${partes[0]}`;
  }
  return iso;
}
