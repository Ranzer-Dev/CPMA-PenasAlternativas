-- Identifica um envio do formulario de pena: reenviar o mesmo cadastro nao cria outra pena.
-- Vazia nas penas antigas e nos pedidos sem chave.
ALTER TABLE pena ADD COLUMN chave_idempotencia UUID;
ALTER TABLE pena ADD CONSTRAINT pena_chave_idempotencia_unica UNIQUE (chave_idempotencia);
