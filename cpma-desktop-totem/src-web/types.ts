export interface TotemConfig {
  serverIp: string;
  serverPort: number;
  terminalId: string;
  terminalKey: string;
}

export interface TotemStatusResponse {
  status: string;
  facialService?: 'ONLINE' | 'OFFLINE';
  database?: string;
  service: string;
}

// Campos de ValidarCodigoEtapa1Response e ValidarAcessoResponse do backend.
export interface ValidarCodigoEtapa1Response {
  sucesso?: boolean;
  usuarioId?: number;
  usuarioNome?: string;
  usuarioCodigo?: string;
  codigo?: string;
  mensagem: string;
}

export interface ValidarAcessoResponse {
  sucesso?: boolean;
  usuarioId?: number;
  usuarioNome?: string;
  usuarioCodigo?: string;
  mensagem?: string;
  tokenSessao?: string;
}

// Campos iguais aos DTOs do backend: ver contracts/prontuario-apenado.json (conferido nos dois lados).
export interface UsuarioResponse {
  idUsuario: number;
  codigo?: string;
  nome: string;
  cpf: string;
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
  criadoEm?: string;
}

export interface PenaResponse {
  idPena: number;
  usuarioId: number;
  usuarioNome?: string;
  instituicaoPrincipalId?: number;
  instituicaoPrincipalNome?: string;
  tipoPena?: string;
  dataInicio?: string;
  dataTermino?: string;
  descricao?: string;
  diasSemanaEHorariosDisponivel?: string;
  atividadesAcordadas?: string;
  horasSemanais?: number;
  tempoPena?: number;
  horasTotais: number;
  codigoAtualUsuario?: string;
  criadoEm?: string;
  instituicoesVinculadasIds?: number[];
}

export interface RegistroTrabalhoResponse {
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

export interface ResumoCumprimentoResponse {
  penaId: number;
  usuarioId: number;
  usuarioNome?: string;
  horasTotais: number;
  horasCumpridas: number;
  horasRestantes: number;
  minutosCumpridos: number;
  minutosRestantes: number;
  percentualConcluido: number;
  status: 'CONCLUIDA' | 'EM_CUMPRIMENTO';
}

export interface PenaDoProntuario {
  pena: PenaResponse;
  /** null quando a consulta do resumo falhou. */
  resumo: ResumoCumprimentoResponse | null;
  registros: RegistroTrabalhoResponse[];
  /** A consulta dos dias trabalhados falhou: lista vazia nao quer dizer "sem registros". */
  registrosFalharam: boolean;
}

export interface ProntuarioApenado {
  usuario: UsuarioResponse;
  /** Todas as penas, da mais recente para a mais antiga. */
  penas: PenaDoProntuario[];
}

export interface RespostaElectron {
  ok: boolean;
  motivo?: string;
}

declare global {
  interface Window {
    electronAPI?: {
      isElectron: boolean;
      platform: string;
      getVersion: () => Promise<string>;
      getConfig: () => Promise<TotemConfig>;
      saveConfig: (config: Partial<TotemConfig>) => Promise<RespostaElectron & { config?: TotemConfig }>;
      exitKiosk: () => void;
      enterKiosk: () => void;
      quitApp: () => void;
      print: () => Promise<RespostaElectron>;
      operador: {
        situacao: () => Promise<{ definido: boolean }>;
        definirPin: (pin: string) => Promise<RespostaElectron>;
        entrar: (pin: string) => Promise<RespostaElectron>;
        sair: () => void;
      };
    };
  }
}
