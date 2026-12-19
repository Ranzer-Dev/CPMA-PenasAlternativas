package br.gov.sp.cpma.domain.entity.converter;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Booleano gravado como inteiro 1 (verdadeiro) ou 0 (falso), como as colunas historicas. */
@Converter
public class BooleanoInteiroConverter implements AttributeConverter<Boolean, Integer> {

    @Override
    public Integer convertToDatabaseColumn(Boolean valor) {
        return valor == null ? null : (valor ? 1 : 0);
    }

    @Override
    public Boolean convertToEntityAttribute(Integer valor) {
        return valor == null ? null : valor != 0;
    }
}
