-- B13: um codigo ATIVO por apenado e um apenado por numero ATIVO.
-- Antes dos indices, limpa o que ja esta no banco. Nenhum codigo e apagado: so muda de status.

-- 1. Codigo ATIVO que ja passou da validade nao vale mais.
UPDATE codigo_acesso_apenado
   SET status = 'EXPIRADO'
 WHERE status = 'ATIVO'
   AND data_expiracao < now();

-- 2. Mais de um ATIVO do mesmo apenado: fica o mais novo, os outros sao cancelados
--    (o mesmo que gerar um codigo novo ja faz).
UPDATE codigo_acesso_apenado c
   SET status = 'CANCELADO'
 WHERE c.status = 'ATIVO'
   AND EXISTS (SELECT 1
                 FROM codigo_acesso_apenado n
                WHERE n.status = 'ATIVO'
                  AND n.fk_usuario_id_usuario = c.fk_usuario_id_usuario
                  AND (n.data_geracao, n.id_codigo_acesso) > (c.data_geracao, c.id_codigo_acesso));

-- 3. O mesmo numero ATIVO em apenados diferentes: o totem dava erro 500 para os dois.
--    Fica o mais novo; o outro apenado precisa de um codigo novo.
UPDATE codigo_acesso_apenado c
   SET status = 'CANCELADO'
 WHERE c.status = 'ATIVO'
   AND EXISTS (SELECT 1
                 FROM codigo_acesso_apenado n
                WHERE n.status = 'ATIVO'
                  AND n.codigo = c.codigo
                  AND (n.data_geracao, n.id_codigo_acesso) > (c.data_geracao, c.id_codigo_acesso));

CREATE UNIQUE INDEX uq_codigo_acesso_ativo_por_apenado
    ON codigo_acesso_apenado (fk_usuario_id_usuario)
 WHERE status = 'ATIVO';

CREATE UNIQUE INDEX uq_codigo_acesso_ativo_por_numero
    ON codigo_acesso_apenado (codigo)
 WHERE status = 'ATIVO';
