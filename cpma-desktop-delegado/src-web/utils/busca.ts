import { Usuario } from '../types';

// Busca de apenado do painel (topo e Painel de Controle).
// - Termo so com numeros e pontuacao de CPF: compara tambem com o CPF.
//   Com letras ("PENA-005") nao compara, para nao achar quem tem 005 no meio do CPF.
// - Codigo igual ao termo vale mais: se alguem tem exatamente esse codigo, so eles voltam.
//   O codigo pode se repetir entre apenados, entao isso ainda pode trazer varios.
// - Senao, quem tem o termo no nome ou no codigo.
export function buscarApenados(usuarios: Usuario[], termoDigitado: string): Usuario[] {
  const termo = termoDigitado.trim().toLowerCase();
  if (!termo) return [];

  const codigoExato = usuarios.filter((u) => (u.codigo || '').trim().toLowerCase() === termo);
  if (codigoExato.length > 0) return codigoExato;

  const pareceCpf = /^[\d.\-\s]+$/.test(termo);
  const termoNum = termo.replace(/\D/g, '');

  return usuarios.filter((u) => {
    if (pareceCpf && termoNum && (u.cpf || '').replace(/\D/g, '').includes(termoNum)) return true;
    if (u.nome && u.nome.toLowerCase().includes(termo)) return true;
    if (u.codigo && u.codigo.toLowerCase().includes(termo)) return true;
    return false;
  });
}
