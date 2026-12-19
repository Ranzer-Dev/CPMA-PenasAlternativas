import { afterEach, describe, expect, it, vi } from 'vitest';
import { dataLocalIso, diasDaGradeMensal, hoje } from './datas';

describe('data de hoje em Sao Paulo', () => {
  afterEach(() => vi.useRealTimers());

  it.each([
    ['2026-12-19T20:59:59-03:00', '2026-12-19'],
    ['2026-12-19T21:30:00-03:00', '2026-12-19'], // em UTC ja e dia 20
    ['2026-12-31T23:59:59-03:00', '2026-12-31'],
    ['2027-01-01T00:00:00-03:00', '2027-01-01'],
  ])('as %s hoje e %s', (agora, esperado) => {
    vi.useFakeTimers({ now: new Date(agora) });
    expect(hoje()).toBe(esperado);
  });

  it('completa mes e dia com zero', () => {
    expect(dataLocalIso(new Date(2026, 2, 5))).toBe('2026-03-05');
  });
});

describe('grade mensal', () => {
  const dia16 = new Date('2026-12-16T22:00:00-03:00');

  it('traz segundas e quartas ate hoje, sem dia futuro', () => {
    expect(diasDaGradeMensal(dia16)).toEqual(['2026-12-02', '2026-12-07', '2026-12-09', '2026-12-14', '2026-12-16']);
  });

  it('nao traz dia anterior ao inicio da pena', () => {
    expect(diasDaGradeMensal(dia16, '2026-12-09')).toEqual(['2026-12-09', '2026-12-14', '2026-12-16']);
    expect(diasDaGradeMensal(dia16, '2027-01-01')).toEqual([]);
  });
});
