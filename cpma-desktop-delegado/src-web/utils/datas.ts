/**
 * Datas de calendario (yyyy-MM-dd) sempre no fuso da maquina.
 * Nao usar toISOString() para isso: ele devolve UTC e, em Sao Paulo, vira o dia as 21h.
 */
export function dataLocalIso(data: Date): string {
  const doisDigitos = (n: number) => String(n).padStart(2, '0');
  return `${data.getFullYear()}-${doisDigitos(data.getMonth() + 1)}-${doisDigitos(data.getDate())}`;
}

export function hoje(): string {
  return dataLocalIso(new Date());
}

const SEGUNDA = 1;
const QUARTA = 3;

/**
 * Segundas e quartas do mes corrente ja decorridas (ate hoje), a partir do inicio da pena:
 * o backend recusa dia futuro ou anterior a pena.
 */
export function diasDaGradeMensal(agora: Date, inicioDaPena = ''): string[] {
  const dias: string[] = [];
  for (let d = 1; d <= agora.getDate(); d++) {
    const dia = new Date(agora.getFullYear(), agora.getMonth(), d);
    const iso = dataLocalIso(dia);
    if ([SEGUNDA, QUARTA].includes(dia.getDay()) && iso >= inicioDaPena) dias.push(iso);
  }
  return dias;
}
