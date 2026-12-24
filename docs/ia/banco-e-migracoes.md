---
assunto: PostgreSQL, Flyway, como criar uma migracao, tipos das colunas e bancos antigos
leia-quando: for mudar tabela, coluna, entidade JPA, criar `V10__*.sql`, subir o backend ou rodar testes que tocam o banco
fontes:
  - cpma-backend/src/main/resources/application.properties
  - cpma-backend/src/main/resources/db/migration/V1__esquema_inicial.sql
  - cpma-backend/src/main/resources/db/migration/V2__datas_e_jornada_com_tipos_nativos.sql
  - cpma-backend/src/main/resources/db/migration/V3__pena_chave_idempotencia.sql
  - cpma-backend/src/main/resources/db/migration/V4__evento_administrativo.sql
  - cpma-backend/src/main/resources/db/migration/V5__anula_resposta_secreta_publica.sql
  - cpma-backend/src/main/resources/db/migration/V6__cpf_do_apenado_so_com_numeros.sql
  - cpma-backend/src/main/resources/db/migration/V7__codigo_de_acesso_unico_ativo.sql
  - cpma-backend/src/main/resources/db/migration/V8__versao_da_sessao_do_administrador.sql
  - cpma-backend/src/main/resources/db/migration/V9__versao_do_apenado.sql
  - cpma-backend/src/test/java/br/gov/sp/cpma/MigracaoDatasTest.java
  - docker-compose.yml
---

# Banco e migracoes

O unico banco e o PostgreSQL, e o esquema pertence ao Flyway: `spring.jpa.hibernate.ddl-auto` esta em `none`, entao mudar uma entidade nao cria nem altera coluna. Subir o backend aplica as migracoes pendentes no banco de `CPMA_DB_URL`; os testes, so no de `CPMA_TEST_DB_URL`.

## Regras

- **Aviso:** o padrao de `CPMA_DB_URL` e o banco local na porta 5432, o mesmo do `docker-compose.yml` (`cpma-postgres`), que pode ser o banco real. Para testes e experimentos use um Postgres descartavel em outra porta:
  `docker run -d --rm --name cpma-test -p 127.0.0.1:55432:5432 -e POSTGRES_PASSWORD=postgres -e POSTGRES_DB=cpma postgres:16-alpine`
  `cd cpma-backend && CPMA_TEST_DB_URL=jdbc:postgresql://127.0.0.1:55432/cpma mvn -o -q test`
- Nunca edite uma migracao ja aplicada (`V1` a `V9`): o Flyway confere o checksum e o backend nao sobe em quem ja migrou. Mudanca nova e arquivo novo.
- Nome: `cpma-backend/src/main/resources/db/migration/V<n>__descricao_em_snake_case.sql`, com a proxima versao inteira (hoje a proxima e `V10`). Comentario no topo diz o que muda e por que.
- Cada migracao roda em uma transacao: se falhar, nada muda. Escreva para que isso continue valendo (sem `CREATE INDEX CONCURRENTLY`).
- Conversao de dado que pode falhar nao pode perder o valor em silencio: siga o padrao de `V2`, que grava o que nao converteu em `migracao_datas_revisao` (tabela, `id_linha`, `campo`, `valor_anterior`, `valor_gravado`, `motivo`).
- Coluna obrigatoria com valor ilegivel interrompe a migracao de proposito (`NOT NULL` no `ALTER`). Nao troque por valor inventado.
- Propriedades do Flyway em `application.properties`: `spring.flyway.baseline-on-migrate` e `spring.flyway.baseline-version` (0).
- Credenciais do banco vem de `CPMA_DB_USER` e `CPMA_DB_PASS`. Nao abra `db.properties` nem `.env`.

## Fluxo para criar uma migracao

1. Escreva `V10__...sql` com o SQL da mudanca.
2. Ajuste a entidade em `cpma-backend/src/main/java/br/gov/sp/cpma/domain/entity/` (`@Column`, tipo Java).
3. Se a coluna muda de tipo, leia o dado antigo como texto, como faz `V2`, para aceitar tambem bancos criados pelos scripts antigos.
4. Teste em Postgres descartavel: estenda `MigracaoDatasTest` (cria o esquema `teste_migracao_datas`, migra ate a versao 1, insere dados antigos e migra) ou crie teste parecido.
5. Rode a suite do backend inteira contra o banco descartavel.

## Tipos adotados

| Dado | Tipo no banco | Tipo Java |
|---|---|---|
| Instante de evento (`criado_em`, `data_geracao`, `data_expiracao`, `data_uso`, `data_hora`) | `TIMESTAMP(6) WITH TIME ZONE` | `Instant` |
| Data de calendario (`data_nascimento`, `data_inicio`, `data_termino`, `data_trabalho`) | `DATE` | `LocalDate` |
| Horario da jornada (`horario_inicio`, `horario_almoco`, `horario_volta`, `horario_saida`) | `TIME(6)` | `LocalTime` |
| Tempo cumprido | `minutos_cumpridos INTEGER NOT NULL`, com `CHECK` nao negativo (substitui `horas_cumpridas`) | `Integer` |
| Chave de idempotencia da pena | `chave_idempotencia UUID UNIQUE`, nula nas penas antigas | `UUID` |
| `evento_administrativo` (`V4`) | quem, quando, acao e detalhes em texto; ids sem chave estrangeira, para a linha sobreviver a exclusao do apenado | `EventoAdministrativo`, so insercao |
| `log_acesso_apenado.sucesso` | `INTEGER` 0 ou 1 | `boolean`, via `BooleanoInteiroConverter` |
| `log_acesso_apenado.metodo` | texto | `MetodoAcesso`, via `MetodoAcessoConverter` (texto desconhecido e lido como `DESCONHECIDO`, que o sistema nunca grava; B63) |

O "hoje" das regras de jornada usa `RelogioConfig` e a propriedade `cpma.fuso-horario`, nao o fuso da maquina. Detalhes em [jornada-e-datas.md](jornada-e-datas.md).

## Bancos antigos

- `V1` usa `CREATE TABLE IF NOT EXISTS`. Em banco que ja existia, o baseline 0 faz o Flyway rodar `V1` (cria so o que falta) e depois as seguintes.
- Isso aproveita os dados de banco criado pelo Hibernate (este backend antes do Flyway), cujas tabelas tem os mesmos nomes.
- Para saber a origem: `select to_regclass('registro_de_trabalho'), to_regclass('registrodetrabalho')`. So a primeira: Hibernate. So a segunda: script do JavaFX.
- Banco criado so pelo script do sistema JavaFX (branch `postgres`) **nao e migrado por inteiro**: la as tabelas `tipodeinstituição`, `registrodetrabalho`, `codigoacessoapenado` e `logacessoapenado` tem outro nome. `V1` cria as novas vazias ao lado; os dados antigos ficam no banco, mas a aplicacao nao os le. Nao suba o backend nesse banco antes de existir uma migracao que os traga.
- Se `V2` aborta por data obrigatoria ilegivel, tudo e desfeito, inclusive `migracao_datas_revisao`: procure a linha com problema na tabela de origem.
- `V2` aceita datas antigas em `TEXT` (`yyyy-MM-dd`, com hora, ou `dd/MM/yyyy`) e instantes sem fuso, lidos como hora de Sao Paulo.
- Horas decimais viram minutos: se os horarios explicam a hora gravada (diferenca menor que 0,006 h), valem os horarios; se nao, vale o total gravado e a linha vai para `migracao_datas_revisao`.
- `V8` cria `administrador.versao_sessao` (0 para todos). Ver B16 em [seguranca](seguranca.md).
- `V9` cria `usuario.versao` (0 para todos), o `@Version` de `Usuario`: soma 1 a cada gravacao do apenado, inclusive quando o cadastro de pena troca o codigo (B59). Ver o `PUT /usuarios/{id}` em [api](api.md).
- `V7` muda so status de `codigo_acesso_apenado`, sem apagar nada: `ATIVO` vencido vira `EXPIRADO`; do mesmo apenado e do mesmo numero fica so o `ATIVO` mais novo (os outros, `CANCELADO`). Depois cria dois indices unicos parciais (`WHERE status = 'ATIVO'`): um por apenado e um por numero. Teste: `MigracaoCodigoAcessoTest`.
- `V6` deixa so numeros em `usuario.cpf`. O que nao tem 11 numeros fica como esta. Se dois cadastros tiverem o mesmo CPF, ela para, o servidor nao sobe, nada muda, e o erro lista os `id_usuario`. Juntar e trabalho humano: confira os dois cadastros, faca `pg_dump` e, em uma transacao, passe para o que fica (`:fica`) tudo do que sai (`:sai`) antes de apaga-lo. Depois suba o servidor de novo e confira as horas, porque uma jornada pode estar lancada nos dois:
  ```sql
  BEGIN;
  UPDATE pena SET fk_usuario_id_usuario = :fica WHERE fk_usuario_id_usuario = :sai;
  UPDATE codigo_acesso_apenado SET fk_usuario_id_usuario = :fica WHERE fk_usuario_id_usuario = :sai;
  UPDATE log_acesso_apenado SET fk_usuario_id_usuario = :fica WHERE fk_usuario_id_usuario = :sai;
  DELETE FROM usuario WHERE id_usuario = :sai;
  COMMIT;
  ```
- Depois de migrar, consulte `migracao_datas_revisao` e acerte o dado a mao. A migracao nao a limpa.
- Faca `pg_dump` antes de migrar um banco real.

## Armadilhas

- `ddl-auto=none`: teste com entidade nova e sem migracao falha so em banco real.
- Os testes `@SpringBootTest` ficam pulados quando nao ha Postgres alcancavel e, quando ha, escrevem e migram nele. Veja [testes.md](testes.md).
- `PenaIdempotenciaTest` apaga o que cria e `TotemConcurrencyTest` tambem.
- O nome da tabela `tipo_de_instituição` leva acento e aspas duplas no SQL.
- `DataInitializer` insere administrador padrao e tipos de instituicao se o banco estiver vazio, a cada subida.

## Como provar

- `MigracaoDatasTest`: converte datas em `DATE`, aceita texto antigo, manda data impossivel para revisao e desfaz tudo quando a data e obrigatoria e ilegivel.
- `MigracaoCpfTest`: CPF com pontos vira so numeros; CPF repetido interrompe a migracao, lista os ids e nao muda nada.
- `PostgresIntegrationTest`: persiste e le as entidades com os tipos nativos e carrega valores legados.
- `PenaIdempotenciaTest`: a restricao unica da `V3` com envios simultaneos.
