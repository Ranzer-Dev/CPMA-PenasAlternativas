import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it } from 'vitest';
import contrato from '@contracts/prontuario-apenado.json';
import { ProntuarioApenado } from '../types';
import { EtapaProntuario } from './EtapaProntuario';

afterEach(() => cleanup());

const prontuario = (resumo: unknown, registrosFalharam: boolean): ProntuarioApenado => ({
  usuario: { ...(contrato.usuario.corpo as any), foto: undefined },
  penas: [{ pena: contrato.penas.corpo[0] as any, resumo: resumo as any, registros: [], registrosFalharam }],
});
const abrir = (p: ProntuarioApenado) =>
  render(<EtapaProntuario prontuario={p} segundosRestantes={45} onMaisTempo={() => {}} onImprimir={() => {}} onFinalizar={() => {}} />);

describe('horas que nao carregaram no totem (B15)', () => {
  it('resumo que falhou nao aparece como 0h cumpridas e 0,0%', () => {
    abrir(prontuario(null, false));
    expect(screen.getByText(/Não foi possível carregar as horas/)).toBeTruthy();
    expect(screen.queryByText('0.0%')).toBeNull();
    expect(screen.queryByText('Em Cumprimento')).toBeNull();
    expect(screen.queryByText('0h')).toBeNull();
  });

  it('registros que falharam nao aparecem como "ainda nao ha registros"', () => {
    abrir(prontuario(contrato.resumo.corpo, true));
    expect(screen.getByText(/Não foi possível carregar os dias trabalhados/)).toBeTruthy();
    expect(screen.queryByText(/Ainda não há registros/)).toBeNull();
  });

  it('controle: com tudo carregado e sem dias, diz que ainda nao ha registros', () => {
    abrir(prontuario(contrato.resumo.corpo, false));
    expect(screen.getByText(/Ainda não há registros/)).toBeTruthy();
    expect(screen.getByText('Em Cumprimento')).toBeTruthy();
  });
});

describe('percentual do prontuario (B56)', () => {
  it('faltando minutos nao mostra 100%: arredonda para baixo', () => {
    abrir(prontuario({ ...(contrato.resumo.corpo as any), percentualConcluido: 99.99 }, false));
    expect(screen.getByText('99.9%')).toBeTruthy();
    expect(screen.queryByText('100.0%')).toBeNull();
  });

  it('26,25% aparece como 26,2%, nao 26,3%', () => {
    abrir(prontuario(contrato.resumo.corpo, false));
    expect(screen.getByText('26.2%')).toBeTruthy();
  });
});
