---
assunto: painel do Delegado (React + Electron): estrutura, navegacao, camada de API, formularios, datas e como testar uma tela
leia-quando: vai criar ou alterar tela, chamada de API, formulario ou teste em cpma-desktop-delegado
fontes:
  - cpma-desktop-delegado/src-web/App.tsx
  - cpma-desktop-delegado/src-web/services/api.ts
  - cpma-desktop-delegado/src-web/cadastros/formularios.ts
  - cpma-desktop-delegado/src-web/utils/datas.ts
  - cpma-desktop-delegado/src-web/utils/formatters.ts
  - cpma-desktop-delegado/src-web/utils/busca.ts
  - cpma-desktop-delegado/src-web/types.ts
  - cpma-desktop-delegado/src-web/components/CadastroPenaView.test.tsx
  - cpma-desktop-delegado/electron/main.cjs
  - cpma-desktop-delegado/vitest.config.ts
---

# Painel do Delegado

Aplicativo Electron com interface React/Vite/Tailwind que fala com a API em `/api/v1`. O servidor decide e valida; o painel valida antes de enviar so para poupar uma ida ao servidor. Termos: [glossario](../glossario.md). Regras de pena e jornada: [penas](penas.md), [jornada-e-datas](jornada-e-datas.md).

## Regras

- Estrutura: `cpma-desktop-delegado/src-web/App.tsx` (casca); uma tela `*View.tsx` por arquivo em `cpma-desktop-delegado/src-web/components`; `cpma-desktop-delegado/src-web/services/api.ts` (unica porta para HTTP); `cpma-desktop-delegado/src-web/cadastros/formularios.ts` (regras de formulario sem React); `cpma-desktop-delegado/src-web/utils/datas.ts` e `cpma-desktop-delegado/src-web/utils/formatters.ts`; `cpma-desktop-delegado/src-web/types.ts` (espelho dos DTOs do backend). A pasta `cpma-desktop-delegado/electron` so abre a janela.
- Sem roteador. A tela atual e o estado `viewAtual` (`ViewDelegado` em `types.ts`) em `App.tsx`: `dashboard`, `detalhe`, `usuarios`, `instituicoes`, `penas`, `pontos`, `facial`, `auditoria`. Tela nova: acrescente o valor em `ViewDelegado`, o item em `Sidebar.tsx` e o `viewAtual === '...'` em `App.tsx`.
- Estado que cruza telas fica so em `App.tsx`: `adminLogado`, `apenadoSelecionado`, `usuarioParaEditar`, `idUsuarioPreSelecionado`, `idPenaPreSelecionada`. `handleNavigate` (menu) zera os tres ultimos: pelo menu, nenhuma tela abre com alguem escolhido. Nao pre-selecione o primeiro da lista. As telas recebem isso por props (`onNovoPonto`, `onNovaPena`, `onEditarApenado`) e nao se conhecem.
- Busca de apenado (topo, Painel de Controle e filtro da lista de `CadastroUsuarioView`; filtro vazio mostra todos, B82): uma regra so, `buscarApenados` em `cpma-desktop-delegado/src-web/utils/busca.ts`. Codigo igual ao termo vale mais, e traz todos com esse codigo (o codigo pode se repetir entre apenados). Termo com letras nao e comparado com o CPF. A busca do topo nao decide sozinha: `App.tsx` manda o termo em `buscaDoTopo` (`BuscaDoTopo`, com `vez`) e o `DashboardView` aplica uma vez e avisa com `onBuscaDoTopoAplicada`. Um resultado abre a ficha, varios mostram a lista, nenhum mostra o aviso. Nao volte a abrir o primeiro que casar.
- Telas de cadastro (apenado, instituicao, pena): `limparFormulario` apaga as mensagens, entao depois de salvar ou excluir a ordem e recarregar, limpar e so entao `setSucesso` e o aviso da foto (B83). No apenado, `carregarUsuarios` devolve a lista nova e `limparFormulario(lista.length)` sugere o codigo seguinte por ela, nao pelo estado anterior (B81). Testes: `CadastroUsuarioView.test.tsx`, `CadastroInstituicaoView.test.tsx`, `CadastroPenaView.edicao.test.tsx`.
- 422 com `errors[]`: a pena e a instituicao listam os campos recusados com o nome da tela (`CamposRecusados`, rotulos em `ROTULOS_DA_PENA` e `ROTULOS_DA_INSTITUICAO`) e a pena pinta de vermelho tipo e horas. O erro ao criar um tipo aparece dentro da janela do novo tipo. Sem horas ou data, o tempo estimado da pena mostra "Informe as horas" em vez do anterior (B85).
- Tudo passa por `api.get/post/put/delete` (`apiRequest`). Nao use `fetch` direto em tela.
- Contrato com o servidor: erro vem como `StandardApiError` e vira `ApiError` com `status`, `code` e `fieldErrors` (campo -> mensagem). Decida por `code`, nao pelo texto.
- Valores padrao de tela (tipo de pena, cidade, UF, nacionalidade, horas) estao em `formularios.ts` e nas `useState` de cada tela. O servidor nao depende deles.

## Fluxo

Camada de API (`cpma-desktop-delegado/src-web/services/api.ts`):
- Cidade, UF e nacionalidade: `CIDADE_PADRAO`, `UF_PADRAO` e `NACIONALIDADE_PADRAO` (`cpma-desktop-delegado/src-web/cadastros/formularios.ts`) so preenchem um cadastro novo. Na edicao, o que esta vazio aparece vazio, e `payloadDoUsuario`/`payloadDaInstituicao` mandam campo vazio como ausente, sem inventar valor; a ficha mostra "Município não informado" e "Não informada" (B87). O formulario de apenado nao tem campo de nacionalidade: um cadastro novo grava "Brasileira".
- Cartoes do inicio (`DashboardView`): contam tudo o que esta cadastrado (`/usuarios`, `/penas`, `/instituicoes`); o de penas diz "Penas cadastradas", porque a lista traz tambem as concluidas. Enquanto carrega ou se a carga falhar, mostram "-" e nao 0 (B91). Teste: `DashboardView.test.tsx`.
- Identificacao facial (`IdentificacaoFacialView`): enquanto `processando`, "Carregar Arquivo" e "Limpar" ficam bloqueados, para o resultado ser sempre o da foto na tela (B89). Teste: `IdentificacaoFacialView.test.tsx`.
- Foto da webcam (cadastro e identificacao): sai de `quadroDoVideo` (`cpma-desktop-delegado/src-web/utils/quadroDoVideo.ts`), que recorta o quadrado do centro para 400x400 em vez de esticar, e devolve `null` enquanto o video nao tem imagem; a tela avisa e a camera continua ligada (B84). Testes: `quadroDoVideo.test.ts` e os `*.camera.test.tsx`.
- Sessao: `salvarSessaoAdmin` guarda o administrador e o token no `localStorage`; `carregarSessaoAdmin` descarta sessao sem token ou sem `adminId`. `montarCabecalhos` poe `Authorization: Bearer` quando ha token. O painel nao envia `X-Totem-Terminal-Key`: a identificacao (`/totem/reconhecer`) vale pelo login (B47).
- 401 fora de `/auth/` (e sem `skipAuthRedirect`), de um pedido que saiu com o token ainda atual, limpa a sessao. Se outro login aconteceu enquanto o pedido estava no ar, o 401 atrasado so vira erro daquele pedido (`apiRequest` guarda `tokenDoPedido`; B93). Ele limpa a sessao e chama o aviso registrado por `setOnUnauthorizedHandler`; `App.tsx` volta ao login com o aviso de sessao expirada (`LoginView`, prop `aviso`) e esquece o apenado aberto, a busca e as pre-selecoes (`esquecerTelas`, tambem no sair). Teste: `App.test.tsx` (sessao expirada). O login usa `skipAuthRedirect`, entao 401 de senha errada nao derruba nada.
- Tempo limite: 15 s por padrao; `timeoutMs` muda por chamada (o `HeaderSaaS` usa 3 s no `/totem/status`, a cada 10 s). Estouro vira `ApiError` com `TIMEOUT_ERROR`; sem rede, `NETWORK_ERROR`. Ambos com status 0.
- URL base: Electron (`getApiBaseUrl`, vinda de `CPMA_API_URL`) > `localStorage` > `DEFAULT_LOCAL_API_URL`. O `App` mostra "Conectando ao servidor…" ate `initApiBaseUrl` responder, para nenhuma chamada sair antes com o endereco padrao (`enderecoPronto`, B92; `App.apiurl.test.tsx`). Teste novo que monta o `App` espera a primeira tela com `findBy`.
- Novas tentativas: `comNovasTentativas` repete quando o status e 0 ou 5xx, esperando 500 ms e depois 2 s; recusa 4xx e pedido cancelado nao repetem. So passe a ele pedido seguro de repetir. Hoje e usado so na estimativa de pena (`POST /penas/estimativa`, calculo puro).
- Seguro de repetir: todos os GET; `POST /penas/estimativa`; `POST /penas` com a mesma `chaveIdempotencia` (`novaChaveIdempotencia`). Nao repita sozinho: `POST /registros-trabalho`, `POST /totem/codigo-temporario` (cancela o codigo anterior), `POST /usuarios`, `POST /instituicoes`.

Formularios (`cpma-desktop-delegado/src-web/cadastros/formularios.ts`): cada entidade tem `recusaDa*` (valida, devolve `Recusa` com `erro` e `campos`) e `payloadDa*` (limpa e monta o corpo). Texto vazio vira `undefined` (campo omitido), CPF e telefone viram so digitos, `dataTermino` vazio vira `null`. A tela apenas chama as duas funcoes. Para regra nova de formulario, mexa aqui e teste em `cpma-desktop-delegado/src-web/cadastros/formularios.test.ts`, sem renderizar.

Datas e minutos no painel:
- `dataLocalIso` e `hoje` (`cpma-desktop-delegado/src-web/utils/datas.ts`) dao o dia no fuso da maquina. Nao use `toISOString()` para dia.
- `formatarData` aceita `yyyy-MM-dd` e instante com `Z` (vira o dia local). `formatarHora` corta para `HH:mm`.
- `calcularMinutosTrabalhados` e `formatarMinutos` (`cpma-desktop-delegado/src-web/utils/formatters.ts`) sao previa; o contrato esta em `contracts/horas-turnos.json`.

Electron (`cpma-desktop-delegado/electron/main.cjs`, `cpma-desktop-delegado/electron/preload.cjs`): janela 1280x850 com menu (recarregar, zoom, tela cheia, sair). A ponte `electronAPI` expoe versao, URL da API, controles de janela e imprimir. Nao e quiosque. Em dev, `VITE_DEV_SERVER_URL` carrega o Vite (porta 3000); sem ele carrega `dist`. Travas (B78): `sandbox: true` e `cpma-desktop-delegado/electron/travas.cjs` (sem janela nova, navegacao so para o `dist` ou a origem do Vite, permissao so de camera sem microfone), iguais as do totem; o build poe uma CSP no `index.html` (`cspNoBuild` em `cpma-desktop-delegado/vite.config.ts`). Teste: `cpma-desktop-delegado/electron/main.test.ts`. Inicio normal pelo `start_admin.bat`, que verifica o banco, sobe servico facial e backend, e abre este painel.

## Armadilhas

- `listarPorUsuario` vem da pena mais recente para a mais antiga. Qual pena cada tela usa: [penas](penas.md).
- O painel ainda manda `adminId` (1 quando nao ha sessao) em `payloadDoUsuario` e na geracao de codigo, mas o servidor usa o administrador do token (B19). Nao dependa do `adminId` em codigo novo.
- `HeaderSaaS` comeca em "Verificando servidor…" e depois mostra banco ativo, "Banco de dados fora do ar" (503 `DATABASE_UNAVAILABLE`) ou "API Offline" (B61; `HeaderSaaS.test.tsx`).
- `HeaderSaaS` e o `/totem/status` sao a unica chamada que roda sozinha em intervalo; nao adicione outras sem `cancelado`/limpeza no `useEffect`.
- Lista que falhou ao carregar nao e lista vazia: mostre o erro, como a tela de ponto faz com as penas (`penasCarregadas`). "Nenhuma pena" so com a resposta em maos.
- Ficha (`DetalheApenadoView`), "Gerar PIN Totem (24h)": pede confirmacao antes de `POST /totem/codigo-temporario`, porque o servidor cancela o codigo ativo do apenado e o que ele ja recebeu deixa de valer (B90).
- Folha de ponto (`CadastroRegistroDeTrabalhoView`): envia uma linha por vez a `POST /registros-trabalho`. Linha gravada sai da grade; linha recusada fica, com a data e o motivo no erro, e as seguintes ainda sao enviadas. "Adicionar Mês" (substitui a grade) e "Limpar Grade" pedem confirmacao quando ha linha com horas ou atividade digitadas (B88).
- Edicao do apenado (`CadastroUsuarioView`): guarda a `versao` do apenado que abriu e a envia no `PUT` (`payloadDoUsuario`); depois de salvar, troca pela `versao` da resposta. Com 409 `EDICAO_DESATUALIZADA`, so mostra o motivo: abrir de novo traz os dados atuais (B59).
- Ficha (`DetalheApenadoView`): mostra "Concluída" quando o `status` do resumo e `CONCLUIDA`. Nao recalcule na tela: a mesma regra do servidor recusa novas jornadas (B55).
- Auditoria (`AuditoriaView`): termo e "apenas falhas" vao ao servidor (`GET /auditoria/logs?limite&termo&apenasFalhas`), que devolve os mais recentes ate o limite. Nao filtre so no painel: a lista que chegou e parcial. A etiqueta de risco segue os niveis que o servidor grava (`AuditoriaService.nivelRisco`: CRITICO vermelho, ALERTA amarelo, NORMAL cinza) e a taxa de sucesso arredonda para baixo (B86). Teste: `AuditoriaView.test.tsx`. Abaixo, `AcoesDosAdministradores` lista o que cada administrador fez (`GET /auditoria/eventos?limite=150`).
- Os dados sao recarregados por GET depois de cada gravacao (`carregarDados`). Nao ha cache nem store global.
- Subir o backend aplica as migracoes do Flyway no banco de `CPMA_DB_URL` (padrao: banco local, porta 5432). Os testes do painel nao tocam o banco.

## Como provar

Em `cpma-desktop-delegado`: `npx tsc --noEmit`, `npx vitest run`, `npx vite build`.

- Camada de API (sessao, 401, tempo limite, tentativas, URL): `cpma-desktop-delegado/src-web/services/api.test.ts`.
- Formularios: `cpma-desktop-delegado/src-web/cadastros/formularios.test.ts`. Mascaras, CPF, minutos: `cpma-desktop-delegado/src-web/utils/formatters.test.ts`. Datas: `cpma-desktop-delegado/src-web/utils/datas.test.ts`.
- Navegacao pelo menu e busca do topo: `cpma-desktop-delegado/src-web/App.test.tsx`. Regra da busca: `cpma-desktop-delegado/src-web/utils/busca.test.ts`. Folha de ponto: `CadastroRegistroDeTrabalhoView.test.tsx`. Ficha: `DetalheApenadoView.test.tsx`.
- `Sidebar`: sem teste. Electron: so as travas (`cpma-desktop-delegado/electron/main.test.ts`). Cadastro de apenado e de instituicao, cartoes do inicio e identificacao facial tem teste so dos comportamentos corrigidos (`CadastroUsuarioView*.test.tsx`, `CadastroInstituicaoView.test.tsx`, `DashboardView.test.tsx`, `IdentificacaoFacialView*.test.tsx`).

Como testar uma tela (modelo: `cpma-desktop-delegado/src-web/components/CadastroPenaView.test.tsx`):
1. Troque o servidor por `vi.stubGlobal('fetch', ...)` que responde pela URL e pelo metodo; guarde os corpos enviados numa lista (`pedidos`) para conferir.
2. Cada falha e uma funcao reatribuivel (`estimar`, `salvar`), por exemplo `semConexao`, assim o mesmo teste muda o comportamento no meio.
3. Renderize a tela solta (`render(<CadastroPenaView onVoltar={...} />)`), espere um elemento que prove que carregou (`findByRole`) e dispare `fireEvent.submit` no formulario.
4. Afirme o que o usuario ve (mensagens, campos) e o corpo enviado (chave, `dataTermino: null`).
5. Para resposta atrasada, devolva uma `Promise` que o teste resolve depois.
O fuso de Sao Paulo e a limpeza de mocks (`restoreMocks`, `unstubGlobals`) vem de `cpma-desktop-delegado/vitest.config.ts`; nao repita no teste. `localStorage` e do jsdom e persiste entre testes do mesmo arquivo: limpe o que a tela grava.
