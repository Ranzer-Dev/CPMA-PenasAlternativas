-- A conta que o sistema criava sozinho tinha esta resposta, publicada no codigo: com ela, qualquer pessoa
-- redefinia a senha. Sem resposta, a redefinicao e recusada ate a pessoa cadastrar outra ao trocar a senha.
UPDATE administrador
SET pergunta_secreta = NULL, resposta_secreta = NULL
WHERE lower(trim(resposta_secreta)) = 'branco';
