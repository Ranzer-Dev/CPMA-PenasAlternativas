-- Datas, horarios e minutos com tipos nativos. Roda em uma transacao: se falhar, nada muda.
-- Le as colunas como texto para aceitar tanto o esquema do Hibernate quanto o dos scripts
-- antigos (datas em TEXT). O que nao puder ser convertido fica em migracao_datas_revisao.

CREATE TABLE migracao_datas_revisao (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tabela TEXT NOT NULL,
    id_linha BIGINT NOT NULL,
    campo TEXT NOT NULL,
    valor_anterior TEXT,
    valor_gravado TEXT,
    motivo TEXT NOT NULL
);

-- Funcoes temporarias: somem no fim da sessao. Texto invalido vira NULL.
CREATE FUNCTION pg_temp.para_horario(valor TEXT) RETURNS TIME AS $$
BEGIN
    IF trim(valor) !~ '^\d{1,2}:\d{2}(:\d{2})?$' THEN RETURN NULL; END IF;
    RETURN trim(valor)::TIME;
EXCEPTION WHEN data_exception THEN RETURN NULL;
END $$ LANGUAGE plpgsql;

CREATE FUNCTION pg_temp.para_data(valor TEXT) RETURNS DATE AS $$
BEGIN
    IF trim(valor) ~ '^\d{4}-\d{2}-\d{2}([ T]|$)' THEN RETURN left(trim(valor), 10)::DATE; END IF;
    IF trim(valor) ~ '^\d{2}/\d{2}/\d{4}$' THEN RETURN to_date(trim(valor), 'DD/MM/YYYY'); END IF;
    RETURN NULL;
EXCEPTION WHEN data_exception THEN RETURN NULL;
END $$ LANGUAGE plpgsql;

-- Os instantes antigos foram gravados sem fuso, na hora local do servidor (Sao Paulo).
CREATE FUNCTION pg_temp.para_instante(valor TEXT) RETURNS TIMESTAMPTZ AS $$
BEGIN
    IF trim(valor) !~ '^\d{4}-\d{2}-\d{2}([ T]\d{2}:\d{2}(:\d{2}(\.\d+)?)?)?$' THEN RETURN NULL; END IF;
    RETURN trim(valor)::TIMESTAMP AT TIME ZONE 'America/Sao_Paulo';
EXCEPTION WHEN data_exception THEN RETURN NULL;
END $$ LANGUAGE plpgsql;

CREATE FUNCTION pg_temp.converter(tabela TEXT, chave TEXT, coluna TEXT, tipo TEXT, funcao TEXT) RETURNS VOID AS $$
BEGIN
    -- Em coluna obrigatoria, valor invalido interrompe a migracao na hora do ALTER (NOT NULL).
    EXECUTE format(
        'INSERT INTO migracao_datas_revisao (tabela, id_linha, campo, valor_anterior, motivo)
         SELECT %1$L, %2$I, %3$L, %3$I::TEXT, ''valor invalido, gravado como vazio''
           FROM %1$I WHERE trim(%3$I::TEXT) <> '''' AND pg_temp.%4$I(%3$I::TEXT) IS NULL ORDER BY %2$I',
        tabela, chave, coluna, funcao);
    EXECUTE format('ALTER TABLE %I ALTER COLUMN %I DROP DEFAULT', tabela, coluna);
    EXECUTE format('ALTER TABLE %1$I ALTER COLUMN %2$I TYPE %3$s USING pg_temp.%4$I(%2$I::TEXT)',
        tabela, coluna, tipo, funcao);
END $$ LANGUAGE plpgsql;

-- 1. Eventos: instante com fuso
SELECT pg_temp.converter(tabela, chave, coluna, 'TIMESTAMP(6) WITH TIME ZONE', 'para_instante')
FROM (VALUES
    ('administrador', 'id_admin', 'criado_em'),
    ('tipo_de_instituição', 'id_tipo', 'criado_em'),
    ('instituicao', 'id_instituicao', 'criado_em'),
    ('disponibilidade_instituicao', 'id_disponibilidade', 'criado_em'),
    ('usuario', 'id_usuario', 'criado_em'),
    ('pena', 'id_pena', 'criado_em'),
    ('registro_de_trabalho', 'id_registro', 'criado_em'),
    ('codigo_acesso_apenado', 'id_codigo_acesso', 'data_geracao'),
    ('codigo_acesso_apenado', 'id_codigo_acesso', 'data_expiracao'),
    ('codigo_acesso_apenado', 'id_codigo_acesso', 'data_uso'),
    ('log_acesso_apenado', 'id_log', 'data_hora')
) AS c (tabela, chave, coluna);

-- 2. Datas de calendario
SELECT pg_temp.converter(tabela, chave, coluna, 'DATE', 'para_data')
FROM (VALUES
    ('usuario', 'id_usuario', 'data_nascimento'),
    ('pena', 'id_pena', 'data_inicio'),
    ('pena', 'id_pena', 'data_termino'),
    ('registro_de_trabalho', 'id_registro', 'data_trabalho')
) AS c (tabela, chave, coluna);

-- 3. Horarios da jornada
SELECT pg_temp.converter('registro_de_trabalho', 'id_registro', coluna, 'TIME(6)', 'para_horario')
FROM (VALUES ('horario_inicio'), ('horario_almoco'), ('horario_volta'), ('horario_saida')) AS c (coluna);

-- 4. Horas decimais -> minutos inteiros
-- Quando a hora gravada e so o arredondamento dos horarios (8,33 para 8h20), valem os horarios.
-- Quando diverge, o total do apenado e mantido e o registro vai para revisao.
CREATE FUNCTION pg_temp.minutos_entre(de TIME, ate TIME) RETURNS INTEGER AS $$
    SELECT CASE WHEN ate > de THEN floor(extract(EPOCH FROM ate - de) / 60)::INTEGER ELSE 0 END
$$ LANGUAGE sql;

ALTER TABLE registro_de_trabalho ADD COLUMN minutos_cumpridos INTEGER;

CREATE TEMPORARY TABLE jornada_calculada ON COMMIT DROP AS
SELECT id_registro,
       horas_cumpridas::NUMERIC AS horas,
       round(horas_cumpridas::NUMERIC * 60)::INTEGER AS minutos_gravados,
       CASE WHEN turnos > 0 THEN turnos ELSE pg_temp.minutos_entre(horario_inicio, horario_saida) END AS minutos_dos_horarios
FROM (SELECT *, pg_temp.minutos_entre(horario_inicio, horario_almoco)
                + pg_temp.minutos_entre(horario_volta, horario_saida) AS turnos
      FROM registro_de_trabalho) r;

UPDATE registro_de_trabalho r
SET minutos_cumpridos = CASE
        WHEN abs(round(j.minutos_dos_horarios / 60.0, 2) - j.horas) < 0.006 THEN j.minutos_dos_horarios
        ELSE j.minutos_gravados END
FROM jornada_calculada j
WHERE j.id_registro = r.id_registro;

INSERT INTO migracao_datas_revisao (tabela, id_linha, campo, valor_anterior, valor_gravado, motivo)
SELECT 'registro_de_trabalho', id_registro, 'minutos_cumpridos', horas || ' h', minutos_gravados || ' min',
       CASE WHEN minutos_dos_horarios = 0 THEN 'horas sem horarios que as comprovem; total mantido'
            ELSE 'os horarios somam ' || minutos_dos_horarios || ' min; total mantido' END
FROM jornada_calculada
WHERE abs(round(minutos_dos_horarios / 60.0, 2) - horas) >= 0.006
ORDER BY id_registro;

ALTER TABLE registro_de_trabalho ALTER COLUMN minutos_cumpridos SET NOT NULL;
ALTER TABLE registro_de_trabalho ADD CONSTRAINT registro_minutos_nao_negativos CHECK (minutos_cumpridos >= 0);
ALTER TABLE registro_de_trabalho DROP COLUMN horas_cumpridas;
