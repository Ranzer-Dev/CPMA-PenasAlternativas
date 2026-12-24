/** Telas do painel: o App so navega entre estas. */
export type ViewDelegado =
  | 'dashboard'
  | 'detalhe'
  | 'usuarios'
  | 'instituicoes'
  | 'penas'
  | 'pontos'
  | 'facial'
  | 'auditoria';

export interface Administrador {
  adminId: number;
  id_admin?: number;
  nome: string;
  cpf: string;
  nivelPermissao: number;
  nivel_permissao?: number;
  token: string;
}

export interface Usuario {
  idUsuario: number;
  codigo: string;
  nome: string;
  cpf: string;
  dataNascimento?: string;
  endereco?: string;
  bairro?: string;
  cidade?: string;
  cep?: string;
  uf?: string;
  nacionalidade?: string;
  /** So em GET /usuarios/{id}: a lista nao traz a foto (B45). */
  foto?: string;
  /** So na lista (GET /usuarios). */
  temFoto?: boolean;
  /** So na resposta do cadastro e da edicao: a foto foi salva sem o servico facial conferir (B46). */
  avisoFoto?: string;
  observacao?: string;
  telefone?: string;
  criadoEm?: string;
  /** Sobe a cada gravacao; a edicao manda a que abriu (B59). */
  versao?: number;
}

export interface CadastroUsuarioPayload {
  nome: string;
  cpf: string;
  codigo: string;
  dataNascimento?: string;
  endereco?: string;
  bairro?: string;
  cidade?: string;
  cep?: string;
  uf?: string;
  nacionalidade?: string;
  foto?: string;
  observacao?: string;
  telefone?: string;
  adminId: number;
  /** So na edicao: sem ela o servidor recusa, e com uma antiga responde 409 EDICAO_DESATUALIZADA (B59). */
  versao?: number;
}

export interface TipoInstituicao {
  idTipo: number;
  tipo: string;
}

export interface DisponibilidadeDTO {
  diaSemana: string;
  horaInicio1?: string;
  horaFim1?: string;
  horaInicio2?: string;
  horaFim2?: string;
}

export interface Instituicao {
  idInstituicao: number;
  nome: string;
  endereco?: string;
  cidade?: string;
  uf?: string;
  bairro?: string;
  cep?: string;
  responsavel?: string;
  telefone?: string;
  tipoId: number;
  tipoNome: string;
  criadoEm?: string;
  disponibilidades?: DisponibilidadeDTO[];
}

export interface CadastroInstituicaoPayload {
  nome: string;
  endereco?: string;
  cidade?: string;
  uf?: string;
  bairro?: string;
  cep?: string;
  responsavel?: string;
  telefone?: string;
  tipoId: number;
  disponibilidades?: DisponibilidadeDTO[];
}

export interface Pena {
  idPena: number;
  usuarioId: number;
  usuarioNome: string;
  codigoAtualUsuario?: string;
  instituicaoPrincipalId: number;
  instituicaoPrincipalNome: string;
  tipoPena: string;
  dataInicio: string;
  dataTermino?: string;
  descricao?: string;
  diasSemanaEHorariosDisponivel?: string;
  atividadesAcordadas?: string;
  horasSemanais: number;
  tempoPena: number;
  horasTotais: number;
  instituicoesVinculadasIds?: number[];
  criadoEm?: string;
}

export interface CadastroPenaPayload {
  usuarioId: number;
  instituicaoId: number;
  tipoPena: string;
  dataInicio: string;
  dataTermino?: string | null;
  descricao?: string;
  diasSemanaEHorariosDisponivel?: string;
  atividadesAcordadas?: string;
  horasSemanais: number;
  horasTotais: number;
  outrasInstituicoesIds?: number[];
  /** So no cadastro (POST): reenvio com a mesma chave nao cria outra pena. */
  chaveIdempotencia?: string;
}

export interface EstimativaPenaResponse {
  tempoEstimadoMeses: number;
  dataTerminoEstimada: string;
}

export interface RegistroDeTrabalho {
  idRegistro: number;
  penaId: number;
  instituicaoId?: number;
  instituicaoNome?: string;
  dataTrabalho: string;
  minutosCumpridos: number;
  horasCumpridas: number;
  atividades?: string;
  horarioInicio?: string;
  horarioAlmoco?: string;
  horarioVolta?: string;
  horarioSaida?: string;
  criadoEm?: string;
}

/** Resposta do lancamento: `aviso` vem quando o dia do apenado passou de 8h. */
export interface RegistroLancado extends RegistroDeTrabalho {
  aviso?: string | null;
}

export interface CadastroRegistroTrabalhoPayload {
  penaId: number;
  instituicaoId?: number;
  dataTrabalho: string;
  atividades?: string;
  horarioInicio?: string;
  horarioAlmoco?: string;
  horarioVolta?: string;
  horarioSaida?: string;
}

export interface ResumoCumprimentoResponse {
  penaId: number;
  horasTotais: number;
  horasCumpridas: number;
  horasRestantes: number;
  minutosCumpridos: number;
  minutosRestantes: number;
  percentualConcluido: number;
  status: 'CONCLUIDA' | 'EM_CUMPRIMENTO';
}

export interface CodigoAcessoResponse {
  codigo: string;
  usuarioId: number;
  usuarioNome: string;
  dataGeracao: string;
  dataExpiracao: string;
  status: string;
}

/** GET /auditoria/eventos: o que um administrador fez (B19). */
export interface EventoAdministrativoDTO {
  idEvento: number;
  dataHora: string;
  acao: string;
  idAdmin: number;
  adminNome: string;
  idUsuario?: number;
  idPena?: number;
  detalhes: string;
}

export interface LogAuditoriaDTO {
  idLog: number;
  dataHora: string;
  sucesso: boolean;
  metodo: string;
  usuarioNome?: string;
  usuarioCpf?: string;
  usuarioMatricula?: string;
  codigoTentado?: string;
  mensagem?: string;
  nivelRisco: string;
}

export interface EstatisticasAuditoriaDTO {
  totalLogs: number;
  totalSucessos: number;
  totalFalhas: number;
  falhasBiometricas: number;
  falhasCodigo: number;
}

export interface ReconhecimentoFacialResponse {
  sucesso: boolean;
  mensagem: string;
  usuarioId?: number;
  usuarioNome?: string;
  usuarioCodigo?: string;
  confidence?: number;
}

export interface BackendStatusResponse {
  status: string;
  service: string;
  database?: string;
}

