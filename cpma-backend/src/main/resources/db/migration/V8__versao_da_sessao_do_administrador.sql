-- B16: o token do administrador leva esta versao, conferida a cada pedido.
-- Trocar ou redefinir a senha aumenta a versao e encerra as sessoes ja abertas.
-- Tokens emitidos antes desta migracao nao tem a versao e valem como 0 ate a proxima troca de senha.
ALTER TABLE administrador ADD COLUMN versao_sessao INTEGER NOT NULL DEFAULT 0;
