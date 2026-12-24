import { describe, expect, it } from 'vitest';
import contrato from '@contracts/prontuario-apenado.json';
import { PenaResponse, RegistroTrabalhoResponse, ResumoCumprimentoResponse, UsuarioResponse } from './types';

// B98 (L11-13): os tipos do totem conferidos contra contracts/prontuario-apenado.json, nos dois sentidos.
// A prova e de compilacao (npx tsc --noEmit): um campo renomeado de um lado so quebra o tsc.
type Rotas = Exclude<keyof typeof contrato, 'descricao'>;
type Exemplo<K extends Rotas> = (typeof contrato)[K]['corpo'] extends Array<infer I> ? I : (typeof contrato)[K]['corpo'];
type SoNoContrato<T, J> = Exclude<keyof J, keyof T>;
type SoNoTipo<T, J> = Exclude<keyof T, keyof J>;
type Nada<X extends never> = X;

export type ConferenciaDosCampos = [
  Nada<SoNoContrato<UsuarioResponse, Exemplo<'usuario'>>>,
  Nada<SoNoTipo<UsuarioResponse, Exemplo<'usuario'>>>,
  Nada<SoNoContrato<PenaResponse, Exemplo<'penas'>>>,
  Nada<SoNoTipo<PenaResponse, Exemplo<'penas'>>>,
  Nada<SoNoContrato<ResumoCumprimentoResponse, Exemplo<'resumo'>>>,
  Nada<SoNoTipo<ResumoCumprimentoResponse, Exemplo<'resumo'>>>,
  Nada<SoNoContrato<RegistroTrabalhoResponse, Exemplo<'registros'>>>,
  Nada<SoNoTipo<RegistroTrabalhoResponse, Exemplo<'registros'>>>,
];

// e os valores do exemplo cabem nos tipos, sem "as"
const usuario: UsuarioResponse = contrato.usuario.corpo;
const penas: PenaResponse[] = contrato.penas.corpo;
// o JSON tipa status como string; o valor e conferido abaixo contra a uniao do tipo
const resumo: Omit<ResumoCumprimentoResponse, 'status'> = contrato.resumo.corpo;
const STATUS_DO_RESUMO: Record<ResumoCumprimentoResponse['status'], true> = { CONCLUIDA: true, EM_CUMPRIMENTO: true };
const registros: RegistroTrabalhoResponse[] = contrato.registros.corpo;

describe('tipos do totem e o contrato do prontuario (B98)', () => {
  it('o exemplo do contrato e lido com os tipos do totem', () => {
    expect(usuario.idUsuario).toBeTypeOf('number');
    expect(penas.length).toBeGreaterThan(0);
    expect(resumo).toBeTruthy();
    expect(Object.keys(STATUS_DO_RESUMO)).toContain(contrato.resumo.corpo.status);
    expect(registros.length).toBeGreaterThan(0);
  });
});
