-- O CPF do apenado passa a ser gravado so com numeros: com e sem pontos, o mesmo CPF entrava duas vezes.
-- Dois cadastros do mesmo CPF interrompem a migracao e nada muda: juntar penas e horas de uma pessoa e
-- decisao de quem opera. A mensagem traz os ids, e nao o CPF, porque vai para o log.
DO $$
DECLARE
    repetidos TEXT;
BEGIN
    SELECT string_agg(ids, ' | ') INTO repetidos
    FROM (
        SELECT string_agg(id_usuario::text, ', ' ORDER BY id_usuario) AS ids
        FROM usuario
        WHERE length(regexp_replace(cpf, '[^0-9]', '', 'g')) = 11
        GROUP BY regexp_replace(cpf, '[^0-9]', '', 'g')
        HAVING count(*) > 1
        ORDER BY min(id_usuario)
    ) grupos;

    IF repetidos IS NOT NULL THEN
        RAISE EXCEPTION 'Ha apenados com o mesmo CPF. Deixe um cadastro por pessoa e suba o servidor de novo. id_usuario: %', repetidos;
    END IF;
END $$;

-- O que nao tem 11 numeros nao e um CPF: fica como esta, para a pessoa corrigir no cadastro.
UPDATE usuario
SET cpf = regexp_replace(cpf, '[^0-9]', '', 'g')
WHERE length(regexp_replace(cpf, '[^0-9]', '', 'g')) = 11
  AND cpf ~ '[^0-9]';
