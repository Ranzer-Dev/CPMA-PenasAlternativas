---
paths:
  - "cpma-backend/**"
---

# Regras do backend (Java 17, Spring Boot 3.3, PostgreSQL)

Detalhes: [api](../../docs/ia/api.md), [seguranca](../../docs/ia/seguranca.md), [banco-e-migracoes](../../docs/ia/banco-e-migracoes.md), [testes](../../docs/ia/testes.md).

- Contexto da API: `/api/v1`, porta 8080. Pacotes: `api` (controller, dto, exception, security), `domain` (entity, repository, service, util), `config`.
- Subir o backend migra o banco de `CPMA_DB_URL`, cujo padrao e o banco local na porta 5432. Os testes usam so `CPMA_TEST_DB_URL`, um Postgres descartavel em outra porta (comando em `docs/ia/testes.md`). Teste de banco leva `@TesteComBanco`.
- Nao ha Spring Security. Rota nova so fica protegida se entrar nos padroes de `SecurityConfig.adminAuthFilterRegistration` ou nas regras de `TotemSecurityFilter`.
- Esquema so por Flyway: coluna nova = `V10__*.sql` novo em `cpma-backend/src/main/resources/db/migration/`. Nunca edite `V1` a `V9`. `ddl-auto` e `none`.
- Recusa de regra de negocio: `DomainException(codigo, mensagem, status)`; nao devolva `ResponseEntity` de erro no controller. O formato final e `StandardApiError`.
- Mudou DTO de resposta ou nome de campo? Rode `DtoJsonContratoTest` e `ProntuarioContratoTest` e atualize o `contracts/` correspondente.
- Data, hora e minutos usam tipos nativos (`LocalDate`, `LocalTime`, `Instant`, `Integer` de minutos). O "hoje" vem do bean `Clock` de `RelogioConfig`, nunca de `LocalDate.now()` solto.
- O termino da pena sai de `PenaService.recalcularPrazo` e a minutagem de `Jornada.minutos`; nao recalcule em outro lugar. Veja [jornada-e-datas](../../docs/ia/jornada-e-datas.md) e [penas](../../docs/ia/penas.md).
- Cadastro de pena usa trava no apenado (`findByIdWithLock`) e `chaveIdempotencia`; mantenha a ordem: trava, procura a chave, grava.
- Uso unico do codigo do totem depende de `CodigoAcessoApenadoRepository.consumir` (`UPDATE ... WHERE status = ATIVO`, que devolve 0 se outro ja usou). A etapa 2 e a identificacao 1:N nao tem `@Transactional`: nada de transacao nem trava aberta enquanto o servico facial responde. `spring.jpa.open-in-view` fica `false` pelo mesmo motivo.
- Segredos e chaves vem de `CPMA_*` no ambiente. Nao copie valores do `application.properties` para codigo, teste novo ou doc.
- Nao abra `db.properties` nem `.env`.
- Prova: `*ControllerTest` e `*ServiceTest` do recurso, em `cpma-backend/src/test/java/br/gov/sp/cpma/`.
