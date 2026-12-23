package br.gov.sp.cpma.api.dto.validation;

/**
 * Grupo de validacao da edicao parcial (PUT /penas): confere so o que cabe na coluna e as listas sem item nulo,
 * porque campo ausente na edicao quer dizer "manter". As mesmas regras valem no cadastro (grupo Default). B60.
 */
public interface SoTamanho {
}
