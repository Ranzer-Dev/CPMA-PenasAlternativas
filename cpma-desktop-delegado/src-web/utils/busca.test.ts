import { describe, expect, it } from 'vitest';
import { Usuario } from '../types';
import { buscarApenados } from './busca';

const u = (idUsuario: number, nome: string, codigo: string, cpf: string) => ({ idUsuario, nome, codigo, cpf }) as Usuario;
const BRUNO = u(1, 'Bruno Lima', '11a', '10050000000');
const CARLA = u(2, 'Carla Dias', '1a', '11144477735');
const DIEGO = u(3, 'Diego Melo', '1a', '39053344705');
const ZECA = u(4, 'Zeca Souza', 'PENA-005', '52998224725');
const TODOS = [BRUNO, CARLA, DIEGO, ZECA];
const nomes = (termo: string) => buscarApenados(TODOS, termo).map((x) => x.nome);

describe('buscarApenados', () => {
  it('termo vazio nao traz ninguem', () => {
    expect(nomes('   ')).toEqual([]);
  });

  it('codigo exato traz todos com esse codigo e deixa de fora quem so o contem', () => {
    expect(nomes('1A')).toEqual(['Carla Dias', 'Diego Melo']);
  });

  it('termo com letras nao e comparado com o CPF', () => {
    expect(nomes('PENA-005')).toEqual(['Zeca Souza']);
    expect(nomes('a005')).toEqual([]);
  });

  it('CPF com ou sem pontos encontra a pessoa', () => {
    expect(nomes('390.533.447-05')).toEqual(['Diego Melo']);
    expect(nomes('39053344705')).toEqual(['Diego Melo']);
  });

  it('parte do nome ou do codigo', () => {
    expect(nomes('dias')).toEqual(['Carla Dias']);
    expect(nomes('pena')).toEqual(['Zeca Souza']);
  });
});
