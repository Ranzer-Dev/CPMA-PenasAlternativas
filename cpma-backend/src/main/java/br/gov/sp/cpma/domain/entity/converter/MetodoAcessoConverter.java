package br.gov.sp.cpma.domain.entity.converter;

import br.gov.sp.cpma.domain.entity.MetodoAcesso;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Grava {@link MetodoAcesso} pelo seu codigo historico ("2FA_ETAPA2_BIOMETRIA" etc.). */
@Converter
public class MetodoAcessoConverter implements AttributeConverter<MetodoAcesso, String> {

    @Override
    public String convertToDatabaseColumn(MetodoAcesso metodo) {
        return metodo == null ? null : metodo.getCodigo();
    }

    @Override
    public MetodoAcesso convertToEntityAttribute(String codigo) {
        return codigo == null ? null : MetodoAcesso.deCodigo(codigo);
    }
}
