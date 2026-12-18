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

export function fluxoTotemReducer(estado: EstadoFluxo, acao: AcaoFluxo): EstadoFluxo {
  switch (acao.tipo) {
    case 'DIGITO':
      if (estado.carregando || estado.etapa !== 'ETAPA_1_PIN' || !/^[0-9]$/.test(acao.digito)) return estado;
      return { ...estado, erro: null, pin: (estado.pin + acao.digito).slice(0, TAMANHO_CODIGO) };
    case 'APAGAR':
      if (estado.carregando || estado.etapa !== 'ETAPA_1_PIN') return estado;
      return { ...estado, erro: null, pin: estado.pin.slice(0, -1) };
    case 'LIMPAR':
      if (estado.carregando || estado.etapa !== 'ETAPA_1_PIN') return estado;
      return { ...estado, erro: null, pin: '' };
    case 'ENVIANDO':
      return { ...estado, carregando: true, erro: null };
    case 'CODIGO_ACEITO':
      return { ...estado, carregando: false, etapa: 'ETAPA_2_BIOMETRIA', nomeApenado: acao.nomeApenado };
    case 'CODIGO_RECUSADO':
      return { ...estado, carregando: false, erro: acao.mensagem, pin: '' };
    case 'BIOMETRIA_RECUSADA':
      return { ...estado, carregando: false, erro: acao.mensagem };
    case 'PRONTUARIO_CARREGADO':
      return {
        ...estado,
        carregando: false,
        etapa: 'ETAPA_3_PRONTUARIO',
        prontuario: acao.prontuario,
        segundosRestantes: TEMPO_SESSAO_SEGUNDOS,
      };
    case 'TICK':
      if (estado.etapa !== 'ETAPA_3_PRONTUARIO') return estado;
      return estado.segundosRestantes <= 1
        ? ESTADO_INICIAL
        : { ...estado, segundosRestantes: estado.segundosRestantes - 1 };
    case 'MAIS_TEMPO':
      if (estado.etapa !== 'ETAPA_3_PRONTUARIO') return estado;
      return { ...estado, segundosRestantes: Math.min(estado.segundosRestantes + TEMPO_EXTRA_SEGUNDOS, TEMPO_MAXIMO_SEGUNDOS) };
    case 'REINICIAR':
      return ESTADO_INICIAL;
  }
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
