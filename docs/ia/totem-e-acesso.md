---
assunto: codigo de acesso do apenado, 2FA em duas etapas, sessao, telas do Totem, configuracao do terminal e Electron em quiosque
leia-quando: vai mexer no fluxo do Totem (codigo, biometria, prontuario), na configuracao do terminal, no Electron do Totem ou nos estados do codigo de acesso
fontes:
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/service/TotemService.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/controller/TotemController.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/security/TotemSecurityFilter.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/api/security/PoliticaAcessoApenado.java
  - cpma-backend/src/main/java/br/gov/sp/cpma/domain/entity/StatusCodigoAcesso.java
  - cpma-desktop-totem/src-web/fluxo/fluxoTotem.ts
  - cpma-desktop-totem/src-web/services/totemApi.ts
  - cpma-desktop-totem/src-web/components/TotemKioskView.tsx
  - cpma-desktop-totem/electron/main.cjs
  - cpma-desktop-totem/electron/operador.cjs
---

# Totem e acesso do apenado

O apenado consulta o proprio prontuario no Totem: codigo de 6 digitos (etapa 1), rosto (etapa 2) e prontuario (etapa 3). So a etapa 2 consome o codigo e emite o token de sessao. Termos: [glossario](../glossario.md). Biometria em detalhe: [biometria](biometria.md). Filtros e tokens: [seguranca](seguranca.md).

## Regras

- Codigo (`TotemService.gerarCodigoAcesso`, `POST /totem/codigo-temporario`, exige token de Delegado): 6 digitos de `SecureRandom`, sorteados ate achar um numero que nenhum `ATIVO` usa (`sortearNumeroLivre`). `minutosValidade` ausente ou nao positivo vale 60 (`GerarCodigoAcessoRequest`); o painel pede 1440. Trava o apenado (`findByIdWithLock`), vence os `ATIVO` com validade passada e cancela todo `ATIVO` do apenado (so `ATIVO`: um `USADO` de etapa 2 em curso fica). Os indices da `V7` garantem no banco um `ATIVO` por apenado e por numero.
- Estados (`StatusCodigoAcesso`): `ATIVO` (usavel), `USADO` (consumido pela etapa 2 com rosto conferido), `CANCELADO` (substituido), `EXPIRADO` (passou da validade). Quem vale e `dataExpiracao`; o status vira `EXPIRADO` quando alguem tenta um codigo vencido e quando se gera um codigo novo (`expirarVencidos`).
- Etapa 1 (`validarCodigoEtapa1`, `POST /totem/etapa1/validar-codigo`): nao consome o codigo. Recusa com `INVALID_OR_EXPIRED_CODE` (400). Apenado sem foto: `USER_PHOTO_NOT_REGISTERED` (400). Sucesso nao grava log.
- Etapa 2 (`validarBiometriaEtapa2`, `POST /totem/etapa2/validar-biometria`): sem transacao: le o codigo com o apenado (`findComApenado`), compara a captura com `Usuario.foto` pelo servico facial sem nada aberto no banco, e so entao gasta o codigo com `consumir` (`UPDATE ... WHERE status = 'ATIVO'`), grava `dataUso` e log de sucesso. Se `consumir` devolve 0 (outra etapa 2 usou ou o delegado gerou outro codigo no meio), recusa com `INVALID_OR_EXPIRED_CODE`. Rosto nao confere: `BIOMETRIA_MISMATCH` (403), codigo continua `ATIVO`. Servico facial fora: `BIOMETRIC_SERVICE_UNAVAILABLE` (503) ou `BIOMETRIC_SERVICE_ERROR` (502). O limiar e fixo no servidor (`TotemService.LIMIAR_TOTEM`); o pedido nao o escolhe.
- Dez codigos errados em 5 minutos, somando as duas etapas, bloqueiam o totem com `TOO_MANY_ATTEMPTS` (429) ate a janela terminar. O contador e um so e fica em memoria (`LimiteDeTentativas`).
- Uso unico sob concorrencia depende do `UPDATE` condicional de `consumir`. Nao volte a marcar `USADO` com `save` da entidade lida antes: duas etapas 2 passariam. Nao ponha `@Transactional` na etapa 2: a trava ficaria presa durante a chamada ao servico facial (B12). Testes: `TotemConcurrencyTest`, `CodigoEReconhecimentoTest`.
- Log de acesso (`LogAcessoApenado`): toda recusa das etapas 1 e 2 fica gravada (codigo, foto ausente, rosto, servico facial fora), alem do sucesso da etapa 2 e das recusas de rede ou de chave. Nao ficam: pedido barrado pelo limite de tentativas e pedido mal formado (422). O codigo vai mascarado (`****51`), porque pode ainda valer. So `2FA_ETAPA2_BIOMETRIA` conta como rosto recusado; codigo errado na etapa 2 e `2FA_ETAPA2_CODIGO`, e servico fora do ar, `2FA_ETAPA2_FALHA_TECNICA`.
- Sessao do apenado: `TokenService.gerarTokenSessaoApenado`, tipo `APENADO_SESSION`, 5 minutos (B17). So GET, so nas rotas de `PoliticaAcessoApenado` e so dos proprios dados. A tela de prontuario e outra conta: 45 s. `GET /usuarios/{id}` com essa sessao devolve `UsuarioDoTotemResponse` (nome, codigo, foto e CPF ja mascarado); endereco, telefone e observacao nao saem do servidor.
- Rotas `/totem/etapa*` exigem IP permitido e o header `X-Totem-Terminal-Key`. `/totem/reconhecer` exige IP permitido e token de Delegado, sem a chave (quem chama e o painel). `/totem/status` e `/totem/codigo-temporario` ficam fora desse filtro (o segundo exige token de Delegado).

## Fluxo

Maquina de estados pura em `cpma-desktop-totem/src-web/fluxo/fluxoTotem.ts` (`fluxoTotemReducer`). Efeitos (teclado, camera, API, relogio) ficam em `TotemKioskView.tsx` e so despacham acoes.

1. `ETAPA_1_PIN`: so digitos, ate `TAMANHO_CODIGO` (6); Backspace apaga, Escape limpa. O sexto digito envia sozinho. Recusa limpa o codigo e mostra a mensagem do servidor.
2. `ETAPA_2_BIOMETRIA`: a camera so liga nesta etapa (`useCamera`). Ao sair da etapa, a camera desliga e o aviso `MSG_SEM_CAMERA` some, para nao aparecer a pessoa seguinte; esse aviso so vem de camera que nao abriu, e falha ao listar as cameras deixa apenas a lista vazia (B73). Captura (a do sidecar tem prazo de 15 s, `captureFromLocalSidecar`), `validarBiometriaEtapa2` (prazo 20 s), e com o token carrega o prontuario. Recusa mantem o codigo para nova tentativa. Rosto aceito e prontuario que nao carregou: a sessao fica so na memoria (`sessaoAceita` em `TotemKioskView`) e a nova tentativa so recarrega o prontuario, sem outra biometria; volta ao inicio a apaga. Limite conhecido: se a propria resposta da etapa 2 se perder, o codigo ja foi gasto. Resposta de sucesso sem token ou sem apenado e tratada como recusa (`sessaoDaBiometria`). Cancelar volta ao inicio.
3. `ETAPA_3_PRONTUARIO`: carrega `/usuarios/{id}`, `/penas/usuario/{id}`, e o resumo e os registros de cada pena (ver [penas](penas.md) e [jornada-e-datas](jornada-e-datas.md)). Falha em resumo ou registros nao derruba a tela; falha no usuario, sim. Resumo que falhou fica `null` e registros que falharam marcam `registrosFalharam`: a tela diz que nao carregou, nunca 0h, 0,0% ou "sem registros" (`horasDaPena` devolve `null`; teste `EtapaProntuario.test.tsx`).
4. Tempos: nas etapas 1 e 2, `TEMPO_OCIOSO_SEGUNDOS` 60 sem toque, tecla nem mudanca do fluxo (`useOcioso`, em `cpma-desktop-totem/src-web/hooks/useOcioso.ts`) despacham `OCIOSO`, que volta ao inicio e apaga os digitos e o nome; durante um envio (`carregando`) a contagem para, e recomeça quando a resposta chega (B72). `TEMPO_SESSAO_SEGUNDOS` 45; "mais tempo" soma `TEMPO_EXTRA_SEGUNDOS` 30 ate `TEMPO_MAXIMO_SEGUNDOS` 90; em zero volta ao estado inicial e apaga o prontuario. O relogio so corre na etapa 3. Os outros prazos de rede: 12 s por padrao, 3,5 s no teste de status. Em `totemApi.lerCorpo`, resposta de sucesso com JSON vazio ou quebrado e erro `INVALID_RESPONSE`, e tempo esgotado durante a leitura do corpo e `NETWORK_TIMEOUT`, nunca sucesso nulo (B76).

Configuracao do terminal (`TotemConfig`: `serverIp`, `serverPort`, `terminalId`, `terminalKey`):
- O botao de status do cabecalho, "Configurar IP" e Ctrl+Shift+C abrem a area do operador: primeiro `PinOperador`, depois `ConfigServidorModal` (testa a conexao e grava). O teste chama `/totem/status` e depois `/totem/terminal`, e diz se falhou o banco, o IP ou a chave (`motivoDaFalha`, B61; `ConfigServidorModal.test.tsx`). `App.tsx` consulta `/totem/status` a cada 15 s; so a consulta mais nova muda a tela, e salvar a configuracao descarta as que estavam no caminho (`ultimaConsulta`, B74).
- Gravada no navegador (`cpma_totem_config_v1`) e, no Electron, em `totem-config.json` na pasta do app. Ao iniciar, o arquivo do Electron prevalece e e copiado para o navegador.
- No Electron, `loadTotemConfig` aplica, do mais fraco ao mais forte: padroes (com `CPMA_TERMINAL_ID` e `CPMA_TERMINAL_KEY`); arquivo `cpma-server-ip.txt`; `totem-config.json`; e por ultimo o endereco do ambiente (`enderecoDoAmbiente`: `CPMA_SERVER_IP`, `CPMA_SERVER_PORT` e o host e a porta de `CPMA_API_URL`). Assim o endereco que o `start_totem` passa vence um IP velho salvo na tela, e aberto sem o script vale o salvo; chave e terminal salvos continuam (B52, teste em `cpma-desktop-totem/electron/main.test.ts`). IP de rede do proprio PC vira `127.0.0.1`, onde o servidor escuta.
- Chave vazia ou a antiga vira a chave oficial em `normalizeTerminalKey`. IP vazio, porta 0 e terminal vazio voltam ao padrao. Valores padrao: nao copie para documentos; leia `DEFAULT_TOTEM_CONFIG`.
- Backend: propriedades `cpma.totem.terminal-key`, `cpma.totem.ip-filter-enabled`, `cpma.totem.allowed-ips`. Bloqueios: `UNAUTHORIZED_NETWORK_IP` e `UNAUTHORIZED_TERMINAL_DEVICE` (403), ambos registrados como falha no log.

Electron em quiosque (`cpma-desktop-totem/electron/main.cjs`):
- Janela em tela cheia e kiosk, menu removido, salvo `CPMA_KIOSK=false`. Um totem por PC (`requestSingleInstanceLock`; abrir de novo traz a janela para a frente) e a tela que cai (`render-process-gone`) recarrega depois de 1 s, salvo ao encerrar (B77). `contextIsolation` e `sandbox` ligados, `nodeIntegration` desligado, e as travas de `cpma-desktop-totem/electron/travas.cjs` (sem janela nova, navegacao so para o `dist` ou a origem do Vite, permissao so de camera sem microfone; igual ao painel, mude os dois juntos) e a CSP do build (`cspNoBuild` em `cpma-desktop-totem/vite.config.ts`) (B78); a ponte e `cpma-desktop-totem/electron/preload.cjs` (`electronAPI`: config, kiosk, sair, imprimir).
- PIN do operador (`cpma-desktop-totem/electron/operador.cjs`): 6 numeros, criado na primeira abertura, antes de qualquer uso. Quem confere e o processo principal: `save-totem-config`, `totem-exit-kiosk` e `app-quit` so agem com a area liberada, que dura 5 minutos ou ate a tela fechar. Cinco erros bloqueiam por 1 minuto. O disco guarda so o resumo, em `totem-pin.json`, na pasta de dados do app.
- PIN esquecido: fora do quiosque, apague `totem-pin.json` (no Windows, `%APPDATA%\cpma-desktop-totem`) e reabra o totem. Arquivo estragado conta como PIN definido.
- Com ou sem teclado: `TecladoNumerico` digita o PIN, o IP e a porta na tela, e o teclado fisico tambem funciona. Terminal e chave so com teclado fisico.
- Alt+F4 nao fecha a janela em quiosque. Nao ha atalho de saida; os de desenvolvimento (F11, F12, Ctrl+Shift+Q) so existem com `CPMA_ATALHOS_DEV=true`. Teclas do proprio Windows (tecla Windows, Alt+Tab, Ctrl+Alt+Del) o programa nao bloqueia: com teclado fisico, use o acesso atribuido do Windows.
- Impressao em quiosque vai direto para a impressora padrao, sem janela do sistema. Se falhar, a tela avisa.
- Inicio normal: `start_totem.bat` chama `scripts/start_totem.ps1`, que espera o servidor responder como `cpma-backend` em `/totem/status` (ate 35 s; senao so avisa), define as variaveis `CPMA_*` (servidor `127.0.0.1`, ou `CPMA_SERVER_IP` se definido antes), compila a tela e roda `npm run electron`. Nao pergunta nada no teclado. Portas de dev: 3001 (Vite).
- Servico facial local: ao abrir, `startPythonFacialService` consulta `http://127.0.0.1:8001/health` (`checkFacialServiceRunning` responde uma vez so e descarta o corpo; o prazo de 800 ms que estourava depois do 200 subia um segundo servico, B75); se ninguem responde e acha a pasta `cpma-facial-service`, sobe `python app/main.py` escondido e o encerra ao sair. O cabecalho `X-CPMA-Camera` das rotas `/camera/*` e posto pelo processo principal a partir do arquivo de segredo do servico (B79, [biometria](biometria.md)); totem e servico precisam rodar com o mesmo usuario do PC, que tem a mesma pasta temporaria. Sem a pasta, o Totem usa a webcam do navegador (`getUserMedia`). `useCamera` prefere o servico local quando `/health` responde em 1,2 s.

## Armadilhas

- `DomainException` desfaz a transacao: o que um metodo `@Transactional` grava antes de lanca-la some. As etapas 1 e 2 usam `noRollbackFor = DomainException.class` para o log de recusa ficar; nelas, nao altere outra tabela antes de uma recusa. `TotemServiceTest` usa dubles e nao percebe: gravacao que precisa sobreviver pede teste com banco e sem `@Transactional` (`FalhaNoTotemAuditadaTest`).
- A sessao de 45 s e do estado da tela; o token continua valido no servidor ate vencer. O Totem descarta o token ao resetar.
- O `X-Totem-Terminal-Key` do Totem sai do `terminalKey` da configuracao. O painel nao manda a chave.
- Mudar tempos ou mensagens: edite `fluxoTotem.ts` e rode seus testes; `TotemKioskView.test.tsx` usa relogio falso.
- Subir o backend aplica as migracoes do Flyway no banco de `CPMA_DB_URL` (padrao: banco local, porta 5432). Os testes usam so `CPMA_TEST_DB_URL`.

## Como provar

- Frontend do Totem: em `cpma-desktop-totem` rode `npx tsc --noEmit`, `npx vitest run`, `npx vite build`.
  - Estados e tempos: `cpma-desktop-totem/src-web/fluxo/fluxoTotem.test.ts`.
  - Tela de ponta a ponta (6 digitos, recusas, 45 s e 90 s): `cpma-desktop-totem/src-web/components/TotemKioskView.test.tsx`.
  - PIN, quiosque, impressao e atalhos, com o `main.cjs` real e um Electron falso: `cpma-desktop-totem/electron/main.test.ts`. Telas do operador, por toque e por teclado: `cpma-desktop-totem/src-web/App.test.tsx`.
  - API, erros, prazos, origem da configuracao: `cpma-desktop-totem/src-web/services/totemApi.test.ts`.
  - Camera e servico local: `cpma-desktop-totem/src-web/hooks/useCamera.test.tsx`, `cpma-desktop-totem/src-web/services/facialService.test.ts`.
- Backend, com banco descartavel (`docker run -d --rm --name cpma-test -p 127.0.0.1:55432:5432 -e POSTGRES_PASSWORD=postgres -e POSTGRES_DB=cpma postgres:16-alpine`, depois `cd cpma-backend && CPMA_TEST_DB_URL=jdbc:postgresql://127.0.0.1:55432/cpma mvn -o -q test`):
  - Etapas, estados e logs: `cpma-backend/src/test/java/br/gov/sp/cpma/TotemServiceTest.java`.
  - Uso unico em paralelo (Postgres real): `cpma-backend/src/test/java/br/gov/sp/cpma/TotemConcurrencyTest.java`.
  - Rotas: `cpma-backend/src/test/java/br/gov/sp/cpma/TotemControllerTest.java`.
  - Rede e chave: `cpma-backend/src/test/java/br/gov/sp/cpma/TotemSecurityFilterTest.java`.
  - Sessao so dos proprios dados: `cpma-backend/src/test/java/br/gov/sp/cpma/PoliticaAcessoApenadoTest.java`, `cpma-backend/src/test/java/br/gov/sp/cpma/SessaoApenadoSecurityTest.java`.
- Duracao de 5 minutos do token: `TokenServiceTest.sessaoDoApenadoECurta`. O que o Totem recebe do apenado: `ProntuarioDoTotemTest`. Servico facial iniciado pelo Electron: sem teste.
