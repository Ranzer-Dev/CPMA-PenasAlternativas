import { describe, expect, it } from 'vitest';
import contrato from '../../../contracts/prontuario-apenado.json';
import { PenaResponse, RegistroTrabalhoResponse, ResumoCumprimentoResponse } from '../types';
import { fimDoDia, horasDaPena, inicioDoDia, nomeDaInstituicao } from './prontuario';

const pena = contrato.penas.corpo[0] as PenaResponse;
const resumo = contrato.resumo.corpo as ResumoCumprimentoResponse;
const [manha, diaCheio] = contrato.registros.corpo as RegistroTrabalhoResponse[];

describe('horasDaPena', () => {
  it('usa o resumo do backend', () => {
    expect(horasDaPena({ resumo }, pena)).toEqual({ total: 200, cumpridas: 52.5, restantes: 147.5, percentual: 26.25, concluida: false });
  });

  it('resumo concluido', () => {
    expect(horasDaPena({ resumo: { ...resumo, status: 'CONCLUIDA' } }, pena).concluida).toBe(true);
  });

  it('sem resumo mostra o total da pena como restante', () => {
    expect(horasDaPena({ resumo: null }, pena)).toEqual({ total: 200, cumpridas: 0, restantes: 200, percentual: 0, concluida: false });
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
