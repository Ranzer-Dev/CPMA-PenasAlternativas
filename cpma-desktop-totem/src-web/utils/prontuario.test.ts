import { describe, expect, it } from 'vitest';
import contrato from '@contracts/prontuario-apenado.json';
import { PenaResponse, RegistroTrabalhoResponse, ResumoCumprimentoResponse } from '../types';
import { fimDoDia, formatarDataBr, formatarMinutos, horasDaPena, inicioDoDia, mascararCpf, nomeDaInstituicao } from './prontuario';

const pena = contrato.penas.corpo[0] as PenaResponse;
const resumo = contrato.resumo.corpo as ResumoCumprimentoResponse;
const [manha, diaCheio] = contrato.registros.corpo as RegistroTrabalhoResponse[];

describe('horasDaPena', () => {
  it('usa o resumo do backend', () => {
    expect(horasDaPena({ resumo }, pena)).toEqual({ total: 200, minutosCumpridos: 3150, minutosRestantes: 8850, percentual: 26.25, concluida: false });
  });

  it('resumo concluido', () => {
    expect(horasDaPena({ resumo: { ...resumo, status: 'CONCLUIDA' } }, pena).concluida).toBe(true);
  });

  it('resumo com campos nulos completa com a pena e calcula o restante', () => {
    const vazio = { ...resumo, horasTotais: null, minutosCumpridos: null, minutosRestantes: null, percentualConcluido: null } as any;
    expect(horasDaPena({ resumo: vazio }, pena)).toEqual({ total: 200, minutosCumpridos: 0, minutosRestantes: 12000, percentual: 0, concluida: false });
    const semTotal = { ...vazio, minutosCumpridos: 15000 };
    expect(horasDaPena({ resumo: semTotal }, { ...pena, horasTotais: null } as any)).toMatchObject({ total: 0, minutosRestantes: 0 });
  });

  it('zeros do resumo valem mais que a conta local', () => {
    expect(horasDaPena({ resumo: { ...resumo, horasTotais: 0 } }, pena).total).toBe(0);
    const semRestante = { ...resumo, horasTotais: 200, minutosCumpridos: 6000, minutosRestantes: 0 };
    expect(horasDaPena({ resumo: semRestante }, pena).minutosRestantes).toBe(0);
  });

  it('sem resumo as horas ficam indisponiveis, nunca 0h cumpridas (B15)', () => {
    expect(horasDaPena({ resumo: null }, pena)).toBeNull();
  });
});

describe('nomeDaInstituicao', () => {
  it('nome, numero ou o texto de falta', () => {
    expect(nomeDaInstituicao(pena, 'A definir')).toBe('Escola Estadual Votorantim');
    expect(nomeDaInstituicao({ ...pena, instituicaoPrincipalNome: undefined }, 'A definir')).toBe('Instituição #3');
    expect(nomeDaInstituicao({ ...pena, instituicaoPrincipalNome: undefined, instituicaoPrincipalId: undefined }, 'A definir')).toBe('A definir');
    expect(nomeDaInstituicao(null, 'A definir')).toBe('A definir');
  });
});

describe('horarios do registro', () => {
  it('dia cheio vai da entrada a saida', () => {
    expect([inicioDoDia(diaCheio), fimDoDia(diaCheio)]).toEqual(['08:00', '17:00']);
  });

  it('so a manha termina no almoco', () => {
    expect(fimDoDia(manha)).toBe('12:00');
  });

  it('sem horarios fica vazio e segundos sao cortados', () => {
    expect(fimDoDia({ ...manha, horarioAlmoco: undefined })).toBe('');
    expect(inicioDoDia({ ...manha, horarioInicio: '08:00:00' })).toBe('08:00');
  });
});

describe('privacidade e datas', () => {
  it.each([
    [undefined, '***.***.***-**'],
    ['52998224725', '***.982.247-**'],
    ['***.982.247-**', '***.982.247-**'],
    ['529.982.247-25', '***.982.247-**'],
    ['123', '123'],
  ])('CPF %s -> %s', (cpf, esperado) => expect(mascararCpf(cpf)).toBe(esperado));

  it.each([
    [undefined, '—'],
    ['2024-03-09', '09/03/2024'],
    ['2024-03-09T13:00:00', '09/03/2024'],
    ['ontem', 'ontem'],
  ])('data %s -> %s', (iso, esperado) => expect(formatarDataBr(iso)).toBe(esperado));
});

it.each([[undefined, '0h'], [5, '0h05'], [240, '4h'], [500, '8h20']])(
  'duracao %s -> %s', (minutos, esperado) => expect(formatarMinutos(minutos)).toBe(esperado));

describe('formatarPercentual (B56)', () => {
  it('uma casa, sempre para baixo, sem perder casa por erro do double', async () => {
    const { formatarPercentual } = await import('./prontuario');
    expect(formatarPercentual(99.99)).toBe('99.9');
    expect(formatarPercentual(99.9958)).toBe('99.9');
    expect(formatarPercentual(0.3)).toBe('0.3');
    expect(formatarPercentual(57.3)).toBe('57.3');
    expect(formatarPercentual(26.25)).toBe('26.2');
    expect(formatarPercentual(41)).toBe('41.0');
    expect(formatarPercentual(0.29)).toBe('0.2');
    expect(formatarPercentual(100)).toBe('100.0');
    expect(formatarPercentual(null)).toBe('0.0');
  });
});
