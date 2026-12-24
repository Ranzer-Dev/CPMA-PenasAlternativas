import { describe, expect, it } from 'vitest';
import {
  AcaoFluxo,
  ESTADO_INICIAL,
  EstadoFluxo,
  fluxoTotemReducer,
  mensagemDeErro,
  MSG_BIOMETRIA_RECUSADA,
  MSG_CODIGO_RECUSADO,
  respostaDoCodigo,
  sessaoDaBiometria,
  TEMPO_OCIOSO_SEGUNDOS,
} from './fluxoTotem';
import { ProntuarioApenado } from '../types';

const PRONTUARIO = { usuario: { nome: 'Jose' } } as ProntuarioApenado;

function aplicar(acoes: AcaoFluxo[], inicio: EstadoFluxo = ESTADO_INICIAL): EstadoFluxo {
  return acoes.reduce(fluxoTotemReducer, inicio);
}

const digitos = (s: string): AcaoFluxo[] => [...s].map((digito) => ({ tipo: 'DIGITO', digito }));
const naBiometria = aplicar([...digitos('123456'), { tipo: 'ENVIANDO' }, { tipo: 'CODIGO_ACEITO', nomeApenado: 'Jose' }]);
const noProntuario = aplicar([{ tipo: 'ENVIANDO' }, { tipo: 'PRONTUARIO_CARREGADO', prontuario: PRONTUARIO }], naBiometria);

describe('etapa 1: codigo', () => {
  it('aceita ate 6 digitos e ignora o resto', () => {
    expect(aplicar(digitos('1234567')).pin).toBe('123456');
    expect(aplicar([{ tipo: 'DIGITO', digito: 'a' }]).pin).toBe('');
  });

  it('apagar e limpar', () => {
    expect(aplicar([...digitos('123'), { tipo: 'APAGAR' }]).pin).toBe('12');
    expect(aplicar([...digitos('123'), { tipo: 'LIMPAR' }]).pin).toBe('');
    expect(aplicar([{ tipo: 'APAGAR' }]).pin).toBe('');
  });

  it('digitar apaga a mensagem de erro', () => {
    const comErro = aplicar([{ tipo: 'CODIGO_RECUSADO', mensagem: 'x' }]);
    expect(fluxoTotemReducer(comErro, { tipo: 'DIGITO', digito: '1' }).erro).toBeNull();
    expect(fluxoTotemReducer(comErro, { tipo: 'APAGAR' }).erro).toBeNull();
    expect(fluxoTotemReducer(comErro, { tipo: 'LIMPAR' }).erro).toBeNull();
  });

  it('enquanto envia, o teclado nao muda o codigo', () => {
    const enviando = aplicar([...digitos('123456'), { tipo: 'ENVIANDO' }]);
    for (const acao of [{ tipo: 'DIGITO', digito: '1' }, { tipo: 'APAGAR' }, { tipo: 'LIMPAR' }] as AcaoFluxo[]) {
      expect(fluxoTotemReducer(enviando, acao)).toBe(enviando);
    }
  });

  it('fora da etapa 1 o teclado nao muda o codigo', () => {
    expect(fluxoTotemReducer(naBiometria, { tipo: 'DIGITO', digito: '9' })).toBe(naBiometria);
    expect(fluxoTotemReducer(naBiometria, { tipo: 'APAGAR' })).toBe(naBiometria);
    expect(fluxoTotemReducer(naBiometria, { tipo: 'LIMPAR' })).toBe(naBiometria);
  });

  it('codigo aceito abre a biometria guardando o codigo e o nome', () => {
    expect(naBiometria).toMatchObject({ etapa: 'ETAPA_2_BIOMETRIA', pin: '123456', carregando: false, nomeApenado: 'Jose', erro: null });
  });

  it('codigo recusado limpa o codigo e mostra a mensagem', () => {
    const recusado = aplicar([...digitos('123456'), { tipo: 'ENVIANDO' }, { tipo: 'CODIGO_RECUSADO', mensagem: 'Expirado' }]);
    expect(recusado).toMatchObject({ etapa: 'ETAPA_1_PIN', pin: '', carregando: false, erro: 'Expirado' });
  });
});

describe('etapa 2: biometria', () => {
  it('recusa mantem o codigo para tentar de novo', () => {
    const recusada = aplicar([{ tipo: 'ENVIANDO' }, { tipo: 'BIOMETRIA_RECUSADA', mensagem: 'Nao confere' }], naBiometria);
    expect(recusada).toMatchObject({ etapa: 'ETAPA_2_BIOMETRIA', pin: '123456', carregando: false, erro: 'Nao confere' });
  });

  it('prontuario carregado abre a etapa 3 com 45 s', () => {
    expect(noProntuario).toMatchObject({ etapa: 'ETAPA_3_PRONTUARIO', prontuario: PRONTUARIO, carregando: false, segundosRestantes: 45 });
  });
});

describe('etapa 3: tempo da sessao', () => {
  it('cada tick tira 1 s; no ultimo segundo volta ao inicio', () => {
    expect(fluxoTotemReducer(noProntuario, { tipo: 'TICK' }).segundosRestantes).toBe(44);
    const umSegundo = { ...noProntuario, segundosRestantes: 1 };
    expect(fluxoTotemReducer(umSegundo, { tipo: 'TICK' })).toBe(ESTADO_INICIAL);
  });

  it('tick fora da etapa 3 nao faz nada', () => {
    expect(fluxoTotemReducer(naBiometria, { tipo: 'TICK' })).toBe(naBiometria);
  });

  it('+30 s ate no maximo 90 s, so na etapa 3', () => {
    expect(fluxoTotemReducer(noProntuario, { tipo: 'MAIS_TEMPO' }).segundosRestantes).toBe(75);
    expect(fluxoTotemReducer({ ...noProntuario, segundosRestantes: 70 }, { tipo: 'MAIS_TEMPO' }).segundosRestantes).toBe(90);
    expect(fluxoTotemReducer(naBiometria, { tipo: 'MAIS_TEMPO' })).toBe(naBiometria);
  });

  it('reiniciar apaga tudo, inclusive o prontuario', () => {
    expect(fluxoTotemReducer(noProntuario, { tipo: 'REINICIAR' })).toBe(ESTADO_INICIAL);
  });
});

describe('tela parada nas etapas 1 e 2 (B72)', () => {
  it('apaga os digitos e o nome do apenado', () => {
    expect(TEMPO_OCIOSO_SEGUNDOS).toBe(60);
    expect(aplicar(digitos('123'), ESTADO_INICIAL)).not.toBe(ESTADO_INICIAL);
    expect(aplicar([...digitos('123'), { tipo: 'OCIOSO' }])).toBe(ESTADO_INICIAL);
    expect(fluxoTotemReducer(naBiometria, { tipo: 'OCIOSO' })).toBe(ESTADO_INICIAL);
  });

  it('nao interrompe um envio nem o prontuario, que tem o proprio relogio', () => {
    const enviando = fluxoTotemReducer(naBiometria, { tipo: 'ENVIANDO' });
    expect(fluxoTotemReducer(enviando, { tipo: 'OCIOSO' })).toBe(enviando);
    expect(fluxoTotemReducer(noProntuario, { tipo: 'OCIOSO' })).toBe(noProntuario);
  });
});

describe('respostas do backend', () => {
  it('etapa 1', () => {
    expect(respostaDoCodigo({ sucesso: true, usuarioNome: 'Jose', mensagem: '' })).toEqual({ tipo: 'CODIGO_ACEITO', nomeApenado: 'Jose' });
    expect(respostaDoCodigo({ sucesso: true, mensagem: '' })).toEqual({ tipo: 'CODIGO_ACEITO', nomeApenado: null });
    expect(respostaDoCodigo({ sucesso: false, mensagem: 'Expirado' })).toEqual({ tipo: 'CODIGO_RECUSADO', mensagem: 'Expirado' });
    expect(respostaDoCodigo({ sucesso: false, mensagem: '' })).toEqual({ tipo: 'CODIGO_RECUSADO', mensagem: MSG_CODIGO_RECUSADO });
  });

  it('etapa 2 so abre sessao com sucesso, token e apenado', () => {
    expect(sessaoDaBiometria({ sucesso: true, usuarioId: 10, tokenSessao: 'jwt' })).toEqual({ usuarioId: 10, tokenSessao: 'jwt' });
    expect(sessaoDaBiometria({ sucesso: true, usuarioId: 10 })).toEqual({ recusa: MSG_BIOMETRIA_RECUSADA });
    expect(sessaoDaBiometria({ sucesso: true, tokenSessao: 'jwt' })).toEqual({ recusa: MSG_BIOMETRIA_RECUSADA });
    expect(sessaoDaBiometria({ sucesso: false, usuarioId: 10, tokenSessao: 'jwt', mensagem: 'Nao confere' })).toEqual({ recusa: 'Nao confere' });
  });

  it('mensagem de erro', () => {
    expect(mensagemDeErro(new Error('offline'), 'padrao')).toBe('offline');
    expect(mensagemDeErro(new Error(''), 'padrao')).toBe('padrao');
    expect(mensagemDeErro('x', 'padrao')).toBe('padrao');
  });
});
