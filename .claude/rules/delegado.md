---
paths:
  - "cpma-desktop-delegado/**"
---

# Regras do painel do delegado (Electron, React 18, TypeScript, Tailwind)

Detalhes: [delegado](../../docs/ia/delegado.md), [api](../../docs/ia/api.md), [jornada-e-datas](../../docs/ia/jornada-e-datas.md), [testes](../../docs/ia/testes.md).

- Codigo web em `cpma-desktop-delegado/src-web/`; Electron em `cpma-desktop-delegado/electron/`. Dev na porta 3000.
- Toda chamada ao backend passa por `cpma-desktop-delegado/src-web/services/api.ts` (`apiRequest`, `erroDaResposta`). Nao use `fetch` direto nas telas.
- `erroDaResposta` le `message`, `mensagem` e `error`. Mudar o formato de erro do backend exige mudar aqui.
- O painel nao envia `X-Totem-Terminal-Key`; `/totem/reconhecer` vale pelo token do Delegado. Nao ponha a chave do totem no codigo do painel.
- Os pedidos saem de `cpma-desktop-delegado/src-web/cadastros/formularios.ts` (`payloadDo*`). Campo em branco: o backend trata nulo e vazio de forma diferente em cada PUT; confira a tabela de edicoes em `docs/ia/api.md` antes de mudar o que e enviado.
- Datas e horarios: use `cpma-desktop-delegado/src-web/utils/datas.ts` (`hoje`, `dataLocalIso`, `diasDaGradeMensal`), que devolve `yyyy-MM-dd` no fuso da maquina (o servidor usa `cpma.fuso-horario`), e envie horario como `HH:mm`.
- A estimativa do termino vem do backend (`POST /penas/estimativa`); a tela nao calcula. O campo e editavel e o valor enviado prevalece.
- Cadastro de pena envia `chaveIdempotencia`; ela so troca depois de um cadastro concluido (`CadastroPenaView.test.tsx`).
- CPF e horas seguem `contracts/cpf-casos.json` e `contracts/horas-turnos.json` (`cpma-desktop-delegado/src-web/utils/formatters.ts`).
- Textos de tela em portugues com acento; codigos de erro do backend nao se traduzem.
- Prova: `npx tsc --noEmit`, `npx vitest run` e `npx vite build` em `cpma-desktop-delegado`.
