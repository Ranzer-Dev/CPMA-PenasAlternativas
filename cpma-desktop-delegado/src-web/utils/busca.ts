import { Usuario } from '../types';

// Busca de apenado do painel (topo e Painel de Controle).
// - Termo so com numeros e pontuacao de CPF: compara tambem com o CPF.
//   Com letras ("PENA-005") nao compara, para nao achar quem tem 005 no meio do CPF.
// - Codigo igual ao termo vale mais: se alguem tem exatamente esse codigo, so eles voltam.
//   O codigo pode se repetir entre apenados, entao isso ainda pode trazer varios.
// - Senao, quem tem o termo no nome ou no codigo.
const minusculo = (texto?: string) => (texto || '').trim().toLowerCase();
const soDigitos = (texto?: string) => (texto || '').replace(/\D/g, '');

export function buscarApenados(usuarios: Usuario[], termoDigitado: string): Usuario[] {
  const termo = minusculo(termoDigitado);
  if (!termo) return [];

  const codigoExato = usuarios.filter((u) => minusculo(u.codigo) === termo);
  if (codigoExato.length > 0) return codigoExato;

  const termoCpf = /^[\d.\-\s]+$/.test(termo) ? soDigitos(termo) : '';
  const bateCpf = (u: Usuario) => termoCpf !== '' && soDigitos(u.cpf).includes(termoCpf);
  return usuarios.filter((u) => bateCpf(u) || minusculo(u.nome).includes(termo) || minusculo(u.codigo).includes(termo));
}
