import {
  CadastroInstituicaoPayload,
  CadastroPenaPayload,
  CadastroUsuarioPayload,
  DisponibilidadeDTO,
} from '../types';
import { limparCPF, validarCPF } from '../utils/formatters';

/**
 * Regras dos formularios de cadastro do painel, sem React: validacao antes de enviar
 * (o backend valida de novo) e montagem do corpo do pedido.
 */

export interface Recusa {
  erro: string;
  campos: Record<string, string>;
}

/** So sugestoes de um cadastro novo. Campo vazio vai vazio: o pedido nao inventa cidade nem nacionalidade (B87). */
export const CIDADE_PADRAO = 'Votorantim';
export const UF_PADRAO = 'SP';
export const NACIONALIDADE_PADRAO = 'Brasileira';

export const textoOuNada = (s: string): string | undefined => s.trim() || undefined;
export const digitosOuNada = (s: string): string | undefined => s.replace(/\D/g, '') || undefined;
const uf = (s: string): string | undefined => textoOuNada(s)?.toUpperCase();

/** Codigo sugerido para o proximo apenado: PENA-001, PENA-002... */
export function proximoCodigoApenado(quantidadeCadastrada: number): string {
  return `PENA-${String(quantidadeCadastrada + 1).padStart(3, '0')}`;
}

// ---------- Apenado ----------

export interface FormUsuario {
  codigo: string;
  nome: string;
  cpf: string;
  dataNascimento: string;
  telefone: string;
  endereco: string;
  bairro: string;
  cidade: string;
  uf: string;
  cep: string;
  nacionalidade: string;
  observacao: string;
  foto: string;
  /** O delegado clicou em "Remover". So isso manda a remocao: campo vazio por outro motivo mantem a foto (B20). */
  fotoRemovida?: boolean;
  /** Na edicao, a versao que o formulario abriu (B59). */
  versao?: number;
}

export function recusaDoUsuario(f: Pick<FormUsuario, 'nome' | 'cpf'>): Recusa | null {
  const cpf = limparCPF(f.cpf);
  if (!f.nome.trim()) {
    return { erro: 'O campo Nome é obrigatório.', campos: { nome: 'O nome completo é obrigatório.' } };
  }
  if (cpf.length !== 11) {
    return { erro: 'Informe um CPF válido com 11 dígitos.', campos: { cpf: 'O CPF deve conter 11 dígitos.' } };
  }
  if (!validarCPF(cpf)) {
    return { erro: 'O CPF informado possui dígitos verificadores inválidos.', campos: { cpf: 'CPF inválido.' } };
  }
  return null;
}

export function payloadDoUsuario(f: FormUsuario, quantidadeCadastrada: number, adminId?: number): CadastroUsuarioPayload {
  return {
    codigo: f.codigo.trim() || proximoCodigoApenado(quantidadeCadastrada),
    nome: f.nome.trim(),
    cpf: limparCPF(f.cpf),
    dataNascimento: f.dataNascimento || undefined,
    telefone: digitosOuNada(f.telefone),
    endereco: textoOuNada(f.endereco),
    bairro: textoOuNada(f.bairro),
    cidade: textoOuNada(f.cidade),
    uf: uf(f.uf),
    cep: digitosOuNada(f.cep),
    nacionalidade: textoOuNada(f.nacionalidade),
    observacao: textoOuNada(f.observacao),
    foto: f.foto || (f.fotoRemovida ? '' : undefined),
    adminId: adminId || 1,
    versao: f.versao,
  };
}

// ---------- Instituicao ----------

export interface FormInstituicao {
  nome: string;
  endereco: string;
  bairro: string;
  cidade: string;
  uf: string;
  cep: string;
  responsavel: string;
  telefone: string;
  tipoId: number;
}

export function recusaDaInstituicao(f: Pick<FormInstituicao, 'nome' | 'tipoId'>): Recusa | null {
  if (!f.nome.trim()) {
    return { erro: 'O nome da instituição é obrigatório.', campos: { nome: 'O nome da instituição é obrigatório.' } };
  }
  if (!f.tipoId) {
    return { erro: 'Selecione ou crie um tipo de instituição.', campos: {} };
  }
  return null;
}

export function payloadDaInstituicao(f: FormInstituicao, disponibilidades: DisponibilidadeDTO[]): CadastroInstituicaoPayload {
  return {
    nome: f.nome.trim(),
    endereco: textoOuNada(f.endereco),
    bairro: textoOuNada(f.bairro),
    cidade: textoOuNada(f.cidade),
    uf: uf(f.uf),
    cep: digitosOuNada(f.cep),
    responsavel: textoOuNada(f.responsavel),
    telefone: digitosOuNada(f.telefone),
    tipoId: f.tipoId,
    disponibilidades,
  };
}

/** Um horario por dia da semana: incluir de novo o mesmo dia substitui o anterior. */
export function comDisponibilidade(lista: DisponibilidadeDTO[], nova: DisponibilidadeDTO): DisponibilidadeDTO[] {
  const limpa: DisponibilidadeDTO = {
    diaSemana: nova.diaSemana,
    horaInicio1: nova.horaInicio1 || undefined,
    horaFim1: nova.horaFim1 || undefined,
    horaInicio2: nova.horaInicio2 || undefined,
    horaFim2: nova.horaFim2 || undefined,
  };
  return [...semDisponibilidade(lista, nova.diaSemana), limpa];
}

export function semDisponibilidade(lista: DisponibilidadeDTO[], dia: string): DisponibilidadeDTO[] {
  return lista.filter((d) => d.diaSemana !== dia);
}

// ---------- Pena ----------

export interface FormPena {
  usuarioId: number;
  instituicaoId: number;
  tipoPena: string;
  dataInicio: string;
  dataTermino: string;
  descricao: string;
  diasSemanaEHorariosDisponivel: string;
  atividadesAcordadas: string;
  horasSemanais: number;
  horasTotais: number;
}

export function recusaDaPena(f: Pick<FormPena, 'usuarioId' | 'instituicaoId' | 'dataInicio' | 'dataTermino'>): Recusa | null {
  if (!f.usuarioId) return { erro: 'Selecione um apenado.', campos: {} };
  if (!f.instituicaoId) return { erro: 'Selecione uma instituição parceira.', campos: {} };
  if (f.dataTermino.trim() && f.dataTermino < f.dataInicio) return { erro: 'O término não pode ser antes do início.', campos: {} };
  return null;
}

// Na edicao, texto apagado vai como "" (o servidor so mantem o valor antigo quando o campo falta).
// No cadastro novo continua omitido: o reenvio com a mesma chave compara os campos assim.
export function payloadDaPena(f: FormPena, { edicao = false }: { edicao?: boolean } = {}): CadastroPenaPayload {
  const texto = (s: string) => (edicao ? s.trim() : textoOuNada(s));
  return {
    usuarioId: Number(f.usuarioId),
    instituicaoId: Number(f.instituicaoId),
    tipoPena: f.tipoPena.trim(),
    dataInicio: f.dataInicio,
    dataTermino: f.dataTermino && f.dataTermino.trim() ? f.dataTermino : null,
    descricao: texto(f.descricao),
    diasSemanaEHorariosDisponivel: texto(f.diasSemanaEHorariosDisponivel),
    atividadesAcordadas: texto(f.atividadesAcordadas),
    horasSemanais: Number(f.horasSemanais),
    horasTotais: Number(f.horasTotais),
  };
}

/** Semanas e meses para exibir; a data de termino e sempre calculada pelo backend. Mesma formula de meses do backend, horas / (horas por semana x 4). */
export function estimativaLocal(horasTotais: number, horasSemanais: number): { semanas: number; meses: number } {
  return {
    semanas: Math.ceil(horasTotais / horasSemanais),
    meses: umaCasa(horasTotais / (horasSemanais * 4.0)),
  };
}

export const umaCasa = (n: number): number => Math.round(n * 10) / 10;
