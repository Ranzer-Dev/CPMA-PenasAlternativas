import { dataLocalIso } from './datas';

/**
 * Utility functions for formatting, validation, and calculations
 * Matching Java classes ValidadorCPF, FormatacaoUtils, CodigoPenaUtil, and HashUtil.
 */

/**
 * Mascara progressiva: cada 0 do padrao recebe um digito e os outros caracteres aparecem
 * so antes de um digito (a mascara acompanha a digitacao, sem separador sobrando no fim).
 */
export function aplicarMascara(texto: string, padrao: string): string {
  const digits = (texto || '').replace(/\D/g, '');
  let saida = '';
  let i = 0;
  for (const c of padrao) {
    if (i >= digits.length) break;
    saida += c === '0' ? digits[i++] : c;
  }
  return saida;
}

// CPF 000.000.000-00
export function formatarCPF(cpf: string): string {
  return aplicarMascara(cpf, '000.000.000-00');
}

// Clean CPF leaving only numbers
export function limparCPF(cpf: string): string {
  return (cpf || '').replace(/\D/g, '');
}

// Validates CPF using official check digits algorithm (matching ValidadorCPF.java)
export function validarCPF(cpf: string): boolean {
  const digits = limparCPF(cpf);
  if (digits.length !== 11 || /^(\d)\1{10}$/.test(digits)) return false; // ex.: 111.111.111-11
  return digitoVerificador(digits, 9) === Number(digits[9]) && digitoVerificador(digits, 10) === Number(digits[10]);
}

/** Digito verificador calculado sobre os `quantos` primeiros digitos (pesos quantos+1 ... 2). */
function digitoVerificador(digits: string, quantos: number): number {
  let soma = 0;
  for (let i = 0; i < quantos; i++) {
    soma += Number(digits[i]) * (quantos + 1 - i);
  }
  const resto = 11 - (soma % 11);
  return resto >= 10 ? 0 : resto;
}

// Telefone (00) 0000-0000 ou celular (00) 00000-0000
export function formatarTelefone(telefone: string): string {
  const celular = (telefone || '').replace(/\D/g, '').length > 10;
  return aplicarMascara(telefone, celular ? '(00) 00000-0000' : '(00) 0000-0000');
}

// CEP 00000-000
export function formatarCEP(cep: string): string {
  return aplicarMascara(cep, '00000-000');
}

// Format Date YYYY-MM-DD -> DD/MM/YYYY (um instante em UTC, com Z, vira o dia local)
export function formatarData(dataStr?: string): string {
  if (!dataStr) return '-';
  const dia = /T.*Z$/.test(dataStr) ? dataLocalIso(new Date(dataStr)) : dataStr.split('T')[0];
  const parts = dia.split('-');
  if (parts.length === 3) {
    return `${parts[2]}/${parts[1]}/${parts[0]}`;
  }
  return dataStr;
}

// Format Time HH:mm
export function formatarHora(hora?: string): string {
  if (!hora) return '--:--';
  return hora.slice(0, 5);
}

/**
 * Minutos de um dia de trabalho, so para a previa na tela: quem grava o valor e o backend.
 * Mesma regra do backend (Jornada) e do contrato contracts/horas-turnos.json. Cada turno
 * (entrada->almoco, volta->saida) so conta com inicio e fim em ordem; sem turno completo,
 * vale entrada->saida.
 */
export function calcularMinutosTrabalhados(
  inicio?: string,
  almoco?: string,
  volta?: string,
  saida?: string
): number {
  const turnos = minutosEntre(inicio, almoco) + minutosEntre(volta, saida);
  return turnos > 0 ? turnos : minutosEntre(inicio, saida);
}

/** Duracao exata para a tela: 500 -> 8h20, 240 -> 4h. */
export function formatarMinutos(minutos?: number): string {
  const total = minutos || 0;
  const resto = total % 60;
  return `${Math.floor(total / 60)}h${resto ? String(resto).padStart(2, '0') : ''}`;
}

function minutosEntre(inicio?: string, fim?: string): number {
  if (!inicio || !fim) return 0;
  return Math.max(0, paraMinutos(fim) - paraMinutos(inicio));
}

function paraMinutos(hora: string): number {
  const [h, m] = hora.split(':').map(Number);
  return (h || 0) * 60 + (m || 0);
}

/**
 * Percentual com uma casa, sempre para baixo: 99,99 -> "99.9", para nao mostrar 100% faltando minutos (B56).
 * A folga de 1e-9 evita que o erro do double tire uma casa de um valor exato.
 */
export function formatarPercentual(percentual?: number | null): string {
  return (Math.floor((percentual || 0) * 10 + 1e-9) / 10).toFixed(1);
}
