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

export interface ValidarCodigoEtapa1Response {
  sucesso?: boolean;
  codigoValido?: boolean;
  usuarioId?: number;
  usuarioNome?: string;
  nomeApenado?: string;
  usuarioCodigo?: string;
  codigo?: string;
  etapaBiometriaObrigatoria?: boolean;
  possuiBiometriaFacial?: boolean;
  etapaSeguinte?: 'BIOMETRIA_FACIAL' | 'BLOQUEADO';
  mensagem: string;
}

export interface ValidarAcessoResponse {
  sucesso?: boolean;
  autorizado?: boolean;
  usuarioId?: number;
  usuarioNome?: string;
  nomeApenado?: string;
  usuarioCodigo?: string;
  similaridadeObtida?: number;
  mensagem?: string;
  motivo?: string;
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
  percentualConcluido: number;
  status: 'CONCLUIDA' | 'EM_CUMPRIMENTO';
}

export interface ProntuarioApenado {
  usuario: UsuarioResponse;
  penas: PenaResponse[];
  penaPrincipal: PenaResponse | null;
  resumo: ResumoCumprimentoResponse | null;
  registros: RegistroTrabalhoResponse[];
}

declare global {
  interface Window {
    electronAPI?: {
      isElectron: boolean;
      platform: string;
      getVersion: () => Promise<string>;
      getConfig: () => Promise<TotemConfig>;
      saveConfig: (config: Partial<TotemConfig>) => Promise<TotemConfig>;
      exitKiosk: () => void;
      enterKiosk: () => void;
      quitApp: () => void;
      print: () => void;
    };
  }
}
