import { describe, expect, it } from 'vitest';
import { calcularMinutosTrabalhados as minutos } from './formatters';
import horasTurnos from '@contracts/horas-turnos.json';
import cpfCasos from '@contracts/cpf-casos.json';
import {
  calcularMinutosTrabalhados,
  formatarCEP,
  formatarCPF,
  formatarData,
  formatarHora,
  formatarMinutos,
  formatarTelefone,
  limparCPF,
  validarCPF,
} from './formatters';

type CasoHoras = { nome: string; inicio: string | null; almoco: string | null; volta: string | null; saida: string | null; minutos: number };

describe('calcularMinutosTrabalhados segue contracts/horas-turnos.json (mesma regra do backend)', () => {
  it.each((horasTurnos.casos as CasoHoras[]).map((c) => [c.nome, c]))('%s', (_nome, c) => {
    const caso = c as CasoHoras;
    expect(
      calcularMinutosTrabalhados(caso.inicio ?? undefined, caso.almoco ?? undefined, caso.volta ?? undefined, caso.saida ?? undefined),
    ).toBe(caso.minutos);
  });
});

describe('validarCPF segue contracts/cpf-casos.json (mesma regra do backend)', () => {
  it.each(cpfCasos.validos)('aceita %s', (cpf) => expect(validarCPF(cpf)).toBe(true));
  it.each(cpfCasos.invalidos)('recusa "%s"', (cpf) => expect(validarCPF(cpf)).toBe(false));
});

describe('mascaras', () => {
  it.each([
    ['', ''], ['529', '529'], ['5299', '529.9'], ['529982', '529.982'], ['5299822', '529.982.2'],
    ['529982247', '529.982.247'], ['5299822472', '529.982.247-2'], ['529.982.247-25999', '529.982.247-25'],
  ])('CPF %s -> %s', (entrada, saida) => expect(formatarCPF(entrada)).toBe(saida));

  it('limparCPF tira tudo que nao e digito', () => {
    expect(limparCPF('529.982.247-25')).toBe('52998224725');
    expect(limparCPF(undefined as unknown as string)).toBe('');
  });

  it.each([
    ['', ''], ['1', '(1'], ['15', '(15'], ['153', '(15) 3'], ['153222', '(15) 3222'],
    ['1532221', '(15) 3222-1'], ['1532221234', '(15) 3222-1234'], ['15991234567', '(15) 99123-4567'],
  ])('telefone %s -> %s', (entrada, saida) => expect(formatarTelefone(entrada)).toBe(saida));

  it('telefone so com letras fica vazio (antes mostrava "(")', () => {
    expect(formatarTelefone('abc')).toBe('');
  });

  it.each([['', ''], ['18110', '18110'], ['181100', '18110-0'], ['18110000999', '18110-000']])(
    'CEP %s -> %s', (entrada, saida) => expect(formatarCEP(entrada)).toBe(saida));

  it.each([[undefined, '-'], ['2024-02-29', '29/02/2024'], ['2024-02-29T10:00:00', '29/02/2024'], ['2026-12-20T00:30:00Z', '19/12/2026'], ['29/02/2024', '29/02/2024']])(
    'data %s -> %s', (entrada, saida) => expect(formatarData(entrada)).toBe(saida));

  it.each([[undefined, '--:--'], ['08:30:00', '08:30'], ['08:30', '08:30']])(
    'hora %s -> %s', (entrada, saida) => expect(formatarHora(entrada)).toBe(saida));
});

describe('bordas das horas (fora do contrato)', () => {
  it('um minuto de turno ainda conta', () => {
    expect(minutos('08:00', '08:01')).toBe(1);
  });

  it('turno logo depois da meia-noite', () => {
    expect(minutos('00:30', '01:00')).toBe(30);
  });
});

describe('formatarMinutos', () => {
  it.each([[undefined, '0h'], [0, '0h'], [5, '0h05'], [240, '4h'], [500, '8h20'], [6000, '100h']])(
    '%s -> %s', (entrada, saida) => expect(formatarMinutos(entrada)).toBe(saida));

  it('12 dias de 8h20 dao exatamente 100h (em decimal a soma dava 99,96)', () => {
    const dia = minutos('08:00', '12:20', '13:00', '17:00');
    expect(formatarMinutos(dia * 12)).toBe('100h');
  });
});

describe('formatarPercentual (B56)', () => {
  it('uma casa, sempre para baixo, sem perder casa por erro do double', async () => {
    const { formatarPercentual } = await import('./formatters');
    expect(formatarPercentual(99.99)).toBe('99.9');
    expect(formatarPercentual(99.9958)).toBe('99.9');
    expect(formatarPercentual(0.3)).toBe('0.3');
    expect(formatarPercentual(57.3)).toBe('57.3');
    expect(formatarPercentual(66.66)).toBe('66.6');
    expect(formatarPercentual(4.1)).toBe('4.1');
    expect(formatarPercentual(0.29)).toBe('0.2');
    expect(formatarPercentual(100)).toBe('100.0');
    expect(formatarPercentual(undefined)).toBe('0.0');
  });
});
