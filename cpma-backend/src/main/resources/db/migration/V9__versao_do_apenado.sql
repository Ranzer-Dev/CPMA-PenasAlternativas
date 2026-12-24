-- B59: cada gravacao do apenado soma 1. A edicao informa a versao que o formulario abriu; se outra gravacao
-- veio antes (outra pessoa, ou um cadastro de pena que trocou o codigo), a edicao e recusada com 409.
ALTER TABLE usuario ADD COLUMN versao INTEGER NOT NULL DEFAULT 0;
