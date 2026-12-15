# Regras de código — Sentinel Audit Tool

Este é o CLAUDE.md do próprio Sentinel. As regras são as mesmas que o Sentinel entrega aos sistemas que audita (gerador: `GuideBook.claudeMd`, texto-fonte em `audit-api/src/main/resources/guia/stacks.yml`), mais as do [CONTRIBUTING.md](CONTRIBUTING.md). Quem escreve código aqui, pessoa ou agente, segue o mesmo guia que cobra dos outros. Aqui fica só o que não dá para deduzir do código.

## Mapa do repositório

- `audit-api`: API (Quarkus, Java, Hibernate, Flyway, PostgreSQL). Analisadores em `analyzer/`, regras de pacote em `pack/`.
- `audit-cli`: linha de comando que chama a API e escreve relatórios (SARIF, JUnit, GitLab, JSON, comentário de PR).
- `audit-dashboard`: tela em React 19 + Carbon (TypeScript, Vite, vitest).
- `audit-rules`: pacotes de regras, casos de teste das regras e ferramentas de apoio.
- `docs/evolucao/LOG.md`: registro de cada mudança, com o que foi verificado e o que não foi.

## Verifique antes de dizer que terminou

- API e CLI: `mvn -B -ntp verify` (um teste: `mvn -pl audit-api -Dtest=NomeTest test`).
- Dashboard (em `audit-dashboard/`): `npm ci`, `npm test`, `npx tsc --noEmit`, `npm run build` e `npx eslint --max-warnings 0 src`.
- Só diga que terminou com tudo isso passando; se algo falhar, corrija ou diga o que falhou. Se não deu para rodar algo, escreva "não verificado" e o motivo.

## Convenções

**Java**
- Exceção com causa: relance a original como causa (`throw new NegocioException("falha ao salvar", e)`). Nunca `catch` vazio: registre no log ou trate.
- Dinheiro em `BigDecimal`, com escala e arredondamento explícitos.
- Recursos com try-with-resources (`Connection`, `Stream`, `HttpClient`).
- Imutável por padrão: records, campos `final`, `List.copyOf` nas coleções recebidas. Declare variáveis pela interface (`Map`, `ConcurrentMap`), não pela classe.
- Exceções de negócio específicas; quem chama trata por tipo.
- `SecureRandom` para token, senha e OTP; SHA-256 ou mais para hash; bcrypt ou Argon2 para senha.
- Processo externo: o comando é uma lista (`new ProcessBuilder(List<String>)`), nunca texto concatenado, e o que vem de fora é validado antes.

**Quarkus**
- `@RolesAllowed`, `@Authenticated` ou `@PermitAll` explícito em cada endpoint.
- Injeção por construtor, escopo `@ApplicationScoped`; configuração com `@ConfigMapping`.
- Não bloqueie a thread de I/O; consultas Panache com parâmetros nomeados.
- `@QuarkusTest` para o fluxo de ponta a ponta.

**TypeScript e React**
- `strict` ligado; tipos explícitos nas fronteiras; entrada externa validada com esquema.
- `Promise.all` para trabalho independente; toda promessa tem tratamento (`catch` ou `try/catch` com `await`).
- Sem HTML montado na mão; no JSX, aspas e apóstrofos de texto vão como `&quot;` e `&apos;`.
- Derive em vez de sincronizar; `useEffect` só para o mundo externo, com limpeza; `key` com o id do dado.
- Componentes pequenos, uma responsabilidade, tipos nas props. Exporte só o que outro arquivo usa (o `knip` acusa o resto).
- Nome diz o que é: nada de `a`, `d`, `p`, `x` como variável (exceção: índice de laço curto).

**Banco**
- Migração Flyway já aplicada nunca muda (o checksum quebra bancos existentes). Mudança nova vai em migração nova.
- Nome de constraint no padrão do projeto (`pk_`, `fk_`, `uq_` em minúsculas); `text` em vez de `varchar(n)`, `bigint` em vez de `int` para ids e contadores, `primary key` e `unique` em tabela nova.

## Armadilhas

- Não copie padrões do código legado para código novo.
- `fix bug`, `wip`, `ajustes`: o histórico vira inútil.
- PR que mistura funcionalidade, refatoração e formatação: a revisão fica superficial.
- Regra que só existe num documento ou na cabeça de quem revisa: ponha no linter, no formatador ou no Sentinel.

## Limites

- Função: até 60 linhas, complexidade 12, aninhamento 4. Até 5 parâmetros (passe um record quando passar disso).
- Classe: até 500 linhas, 20 métodos públicos, 7 dependências injetadas. Passou? Extraia uma classe com um papel só.
- Condição com mais de 3 partes vira um método com nome.
- Sem números mágicos: dê nome à constante (`0` e `1` à parte).

## Como trabalhar

- Funcionalidade nova começa por especificação (`specs/NNN-nome/`, ver [docs/sdd.md](docs/sdd.md)). Correção pequena não precisa.
- Faça a solução mais simples que resolve o problema de hoje.
- Todo comportamento novo vem com teste que falha se o código quebrar. Refatoração mantém os testes existentes verdes e cobre o que extraiu.
- Toda chamada remota tem timeout; repita só operação idempotente, com espera exponencial e jitter.
- A versão mora em `audit-dashboard/package.json`; `scripts/sincronizar-versao.py` propaga e `scripts/conferir-numeros.py` confere os números da documentação.
- Exceção a uma regra: registre no `.sentinel.yml` com `reason` e `until` (prazo). Sem motivo e prazo, corrija o código.
- Mudança de contrato de API, tabela nova e qualquer coisa em `.github/` são decisões do mantenedor: sinalize no PR.
- Toda mudança entra no `docs/evolucao/LOG.md`, dizendo o que foi verificado e o que não foi.

## Commits e revisão

- Commit: `tipo(escopo): descrição` no imperativo, até 72 caracteres (feat, fix, docs, refactor, test, chore). O corpo explica o porquê.
- O título do PR vira o commit do squash e segue o mesmo formato (`fix(regras): ...`), inclusive em PR do enxame: nada de prefixo `enxame:` ou `consolida ...`. O Sentinel audita o histórico e reprova acima de 30% fora do padrão.
- Um assunto por mudança; refatoração separada de comportamento.
- Se algo ficou fora do escopo, abra uma issue em vez de deixar "depois eu arrumo".
- Ao revisar, comente o código (não a pessoa) e marque `Nit:`, `Opcional:` ou `FYI:`.
- Achado de auditoria do próprio Sentinel se corrige, não se discute: ou o código muda, ou a exceção entra no `.sentinel.yml` com motivo e prazo.
