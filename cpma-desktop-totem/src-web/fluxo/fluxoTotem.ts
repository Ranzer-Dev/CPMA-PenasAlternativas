import { ProntuarioApenado, ValidarAcessoResponse, ValidarCodigoEtapa1Response } from '../types';

/**
 * Fluxo do quiosque: codigo (etapa 1) -> biometria (etapa 2) -> prontuario (etapa 3) -> inicio.
 * Funcao pura: os efeitos (teclado, camera, API, relogio) ficam no componente e so disparam acoes.
 */

export type EtapaFluxo = 'ETAPA_1_PIN' | 'ETAPA_2_BIOMETRIA' | 'ETAPA_3_PRONTUARIO';

export const TAMANHO_CODIGO = 6;
export const TEMPO_SESSAO_SEGUNDOS = 45;
export const TEMPO_EXTRA_SEGUNDOS = 30;
export const TEMPO_MAXIMO_SEGUNDOS = 90;
/** Etapas 1 e 2 sem toque por esse tempo voltam ao inicio: o nome e os digitos nao ficam para o proximo (B72). */
export const TEMPO_OCIOSO_SEGUNDOS = 60;

export const MSG_CODIGO_RECUSADO = 'Código inválido, expirado ou já utilizado.';
export const MSG_FALHA_CODIGO = 'Falha ao validar código no servidor da Delegacia.';
export const MSG_BIOMETRIA_RECUSADA =
  'Biometria facial não reconhecida. Posicione o rosto de frente para a câmera e tente novamente.';
export const MSG_FALHA_BIOMETRIA =
  'Não foi possível concluir a validação biométrica. Tente novamente ou procure o agente.';

export interface EstadoFluxo {
  etapa: EtapaFluxo;
  pin: string;
  carregando: boolean;
  erro: string | null;
  nomeApenado: string | null;
  prontuario: ProntuarioApenado | null;
  segundosRestantes: number;
}

export type AcaoFluxo =
  | { tipo: 'DIGITO'; digito: string }
  | { tipo: 'APAGAR' }
  | { tipo: 'LIMPAR' }
  | { tipo: 'ENVIANDO' }
  | { tipo: 'CODIGO_ACEITO'; nomeApenado: string | null }
  | { tipo: 'CODIGO_RECUSADO'; mensagem: string }
  | { tipo: 'BIOMETRIA_RECUSADA'; mensagem: string }
  | { tipo: 'PRONTUARIO_CARREGADO'; prontuario: ProntuarioApenado }
  | { tipo: 'TICK' }
  | { tipo: 'MAIS_TEMPO' }
  | { tipo: 'OCIOSO' }
  | { tipo: 'REINICIAR' };

export const ESTADO_INICIAL: EstadoFluxo = {
  etapa: 'ETAPA_1_PIN',
  pin: '',
  carregando: false,
  erro: null,
  nomeApenado: null,
  prontuario: null,
  segundosRestantes: TEMPO_SESSAO_SEGUNDOS,
};

type Tratador<T extends AcaoFluxo['tipo']> = (estado: EstadoFluxo, acao: Extract<AcaoFluxo, { tipo: T }>) => EstadoFluxo;

/** O PIN so muda na etapa 1 e fora de um envio; mexer nele apaga o erro anterior. */
function editarPin(estado: EstadoFluxo, pin: string): EstadoFluxo {
  if (estado.carregando || estado.etapa !== 'ETAPA_1_PIN') return estado;
  return { ...estado, erro: null, pin };
}

/** O relogio da sessao so existe com o prontuario aberto. */
function naSessao(estado: EstadoFluxo, segundosRestantes: number): EstadoFluxo {
  if (estado.etapa !== 'ETAPA_3_PRONTUARIO') return estado;
  return segundosRestantes <= 0 ? ESTADO_INICIAL : { ...estado, segundosRestantes };
}

const TRATADORES: { [T in AcaoFluxo['tipo']]: Tratador<T> } = {
  DIGITO: (e, a) => (/^[0-9]$/.test(a.digito) ? editarPin(e, (e.pin + a.digito).slice(0, TAMANHO_CODIGO)) : e),
  APAGAR: (e) => editarPin(e, e.pin.slice(0, -1)),
  LIMPAR: (e) => editarPin(e, ''),
  ENVIANDO: (e) => ({ ...e, carregando: true, erro: null }),
  CODIGO_ACEITO: (e, a) => ({ ...e, carregando: false, etapa: 'ETAPA_2_BIOMETRIA', nomeApenado: a.nomeApenado }),
  CODIGO_RECUSADO: (e, a) => ({ ...e, carregando: false, erro: a.mensagem, pin: '' }),
  BIOMETRIA_RECUSADA: (e, a) => ({ ...e, carregando: false, erro: a.mensagem }),
  PRONTUARIO_CARREGADO: (e, a) => ({
    ...e,
    carregando: false,
    etapa: 'ETAPA_3_PRONTUARIO',
    prontuario: a.prontuario,
    segundosRestantes: TEMPO_SESSAO_SEGUNDOS,
  }),
  TICK: (e) => naSessao(e, e.segundosRestantes - 1),
  MAIS_TEMPO: (e) => naSessao(e, Math.min(e.segundosRestantes + TEMPO_EXTRA_SEGUNDOS, TEMPO_MAXIMO_SEGUNDOS)),
  // O envio em curso termina antes; o prontuario tem o proprio relogio.
  OCIOSO: (e) => (e.carregando || e.etapa === 'ETAPA_3_PRONTUARIO' ? e : ESTADO_INICIAL),
  REINICIAR: () => ESTADO_INICIAL,
};

export function fluxoTotemReducer(estado: EstadoFluxo, acao: AcaoFluxo): EstadoFluxo {
  const tratar = TRATADORES[acao.tipo] as (e: EstadoFluxo, a: AcaoFluxo) => EstadoFluxo;
  return tratar(estado, acao);
}

/** Resposta da etapa 1 vira a proxima acao. */
export function respostaDoCodigo(resp: ValidarCodigoEtapa1Response): AcaoFluxo {
  return resp.sucesso
    ? { tipo: 'CODIGO_ACEITO', nomeApenado: resp.usuarioNome || null }
    : { tipo: 'CODIGO_RECUSADO', mensagem: resp.mensagem || MSG_CODIGO_RECUSADO };
}

/** Biometria aceita so com sessao: o token e o apenado sao necessarios para abrir o prontuario. */
export function sessaoDaBiometria(
  resp: ValidarAcessoResponse,
): { usuarioId: number; tokenSessao: string } | { recusa: string } {
  if (resp.sucesso && resp.tokenSessao && resp.usuarioId) {
    return { usuarioId: resp.usuarioId, tokenSessao: resp.tokenSessao };
  }
  return { recusa: resp.mensagem || MSG_BIOMETRIA_RECUSADA };
}

export function mensagemDeErro(err: unknown, padrao: string): string {
  return (err instanceof Error && err.message) || padrao;
}
