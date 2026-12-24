package br.gov.sp.cpma.domain.entity;

/** O que um administrador fez, gravado pelo nome em {@code EventoAdministrativo.acao}. */
public enum AcaoAdministrativa {
    REGISTRO_TRABALHO_EXCLUIDO,
    PENA_EXCLUIDA,
    APENADO_EXCLUIDO,
    // B19: o resto do que muda dados do apenado ou o acesso
    APENADO_CADASTRADO,
    APENADO_EDITADO,
    PENA_CADASTRADA,
    PENA_EDITADA,
    CODIGO_TOTEM_GERADO,
    ADMINISTRADOR_CRIADO,
    SENHA_TROCADA,
    SENHA_REDEFINIDA
}
