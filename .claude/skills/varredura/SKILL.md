---
name: varredura
description: Varre o CPMA (ou um modulo) atras de bugs com agentes leves, verifica cada achado e entrega um relatorio por gravidade. Nao corrige nada.
argument-hint: "[modulo ou caminho; vazio = projeto inteiro]"
disable-model-invocation: true
context: fork
agent: orquestrador
---

Faca uma varredura de bugs em: $ARGUMENTS (vazio = projeto inteiro).

1. **Inventario.** Liste com `git ls-files` e `git ls-files -o --exclude-standard`. Exclua so gerados e binarios (`package-lock.json`, XML do Haar Cascade, ONNX, imagens), com o motivo.
2. **Lotes.** Divida por modulo, ate uns 2.000 linhas cada, e entregue cada lote a um `cacador-de-bugs`. No projeto inteiro, acrescente as visoes cruzadas: contratos entre as pontas; autenticacao e dados pessoais; concorrencia e transacoes; regras de pena e jornada.
3. **Cobertura.** Compare o que os agentes leram com o inventario. Arquivo sem leitura volta para um lote.
4. **Triagem.** Junte duplicados e separe o que ja e conhecido (`docs/ia/decisoes.md` e "Fora do escopo" em `docs/refatoracao-ub-mode.md`).
5. **Verificacao.** Entregue os achados a `verificador`, agrupados por modulo, com um banco Postgres descartavel para cada um que usar o backend.
6. **Veredito e relatorio**, no formato de entrega do orquestrador, com a tabela de cobertura no fim.

Pare no relatorio: quem escolhe o que corrigir e a pessoa.
