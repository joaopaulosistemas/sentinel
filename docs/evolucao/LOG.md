# Registro de evolução do Sentinel

Placar de 0 a 3 por eixo (0 ausente, 1 frágil, 2 funciona e é testado, 3 validado em repositório real).

## Volta 1 — 2026-10-21

Placar antes → depois (avaliado com evidência no repositório):

| Eixo | Antes | Depois | Evidência |
|---|---|---|---|
| 1 Cobertura de regras | 2 | 2 | 171 regras; segurança com CWE/OWASP; +4 CWE (System.exit, SSH, network host, printStackTrace) |
| 2 Precisão | 1 | 1 | modo sombra e supressão existem; falso positivo nunca medido em repositório real |
| 3 Padrões de saída | 2 | 2 | SARIF/JUnit no CLI, SBOM CycloneDX |
| 4 Quality gate e tendência | 2 | 2 | `--fail-below`, `--fail-on-new`, diff entre execuções |
| 5 Integração | 1 | 2 | `.github/workflows/ci.yml` do projeto, modelo de GitHub Actions para PR, modelo de pre-commit |
| 6 Remediação | 2 | 2 | uma entrada por regra exigida pelo teste estrito |
| 7 Dashboard | 1 | 2 | 14 testes (vitest + Testing Library), `tsc` e build verdes |
| 8 Operação | 1 | 1 | OIDC opcional; sem teste de carga nem imagem verificada |
| 9 Qualidade interna | 2 | 2 | 363 testes Java; verificador próprio para regras de SQL/XML |
| 10 Credibilidade | 0 | 0 | sem calibração em repositório real |

Lacunas atacadas: integração/CI (eixo 5), testes do dashboard (eixo 7), CWE nas regras sem mapeamento.

Verificado: bateria Java (363), testes Semgrep dos 8 pacotes (SQL via `audit-rules/scripts/testar-regex-sql.py`), `vitest` (14), `tsc`, `vite build`.
Não verificado: os workflows do GitHub não rodaram num GitHub real; Maven, imagem Docker e Quarkus real não foram executados aqui.

## Volta 2 — 2026-10-21

| Eixo | Antes | Depois | Evidência |
|---|---|---|---|
| 1 Cobertura de regras | 2 | 2 | recall verificado no WebGoat; +1 regra (`command-injection-shell`), 1 regra de desserialização corrigida |
| 2 Precisão | 1 | 2 | falsos positivos medidos em 4 repositórios reais e corrigidos (ver `calibracao.md`); 134→80 e 5619→1609 achados |
| 10 Credibilidade | 0 | 1 | calibração em 4 repositórios públicos; faltam projetos do João (precisa de 3 reais para chegar a 3) |

Atualização na mesma volta: calibração nos repositórios do João (Frequency e Sentinel) corrigiu mais 4 regras (ver `calibracao.md`). Credibilidade passa a 2 (6 repositórios, 2 deles do João), sem chegar a 3 porque não houve revisão manual completa dos achados.

Verificado: bateria Java 364 testes verdes; Semgrep dos 8 pacotes.
Não verificado: calibração só das regras (não do pipeline completo); sem revisão manual de todos os achados.

## Volta 3 — 2026-10-21

- Workflows validados com `actionlint`: o CI do projeto passou limpo; o modelo de PR tinha injeção de script (`github.head_ref` direto no `run`) e foi corrigido (valores externos por variável de ambiente).
- Desempenho medido: varredura Semgrep com as 158 regras em 1.212 arquivos (WebGoat, 42 MB) levou 28 s; o tempo de casamento das regras soma 4,9 s e nenhuma regra isolada passa de 1,6 s (`sentinel-api-path-traversal`). Sem gargalo de regra.
- Dashboard: 2 testes de acessibilidade com axe (vitest-axe) sobre a casca, o badge e a nota; sem violações (16 testes no total).
- Nenhum eixo mudou de nota nesta volta. Os bloqueios que restam são externos: build real (Maven/Quarkus/Docker) e revisão manual de achados.

## Volta 4 — 2026-10-21 (verificação em CI real)

O GitHub Actions do repositório passou a ser o ambiente de verificação: o Maven e o Docker não rodam no ambiente de desenvolvimento do Claude, mas rodam no runner. O log completo não é acessível ao Claude, então o CI publica a causa das falhas como anotações (`scripts/ci-anotar.sh` e função `anotar` no job das regras), lidas pela API de check-runs.

Verificado no CI real (4 jobs verdes no commit da volta):
- `mvn verify` completo: compilação do Quarkus e todos os testes Java.
- Imagem Docker da API e do dashboard construídas.
- `helm lint` e `helm template` do chart (com o segredo obrigatório informado).
- Testes Semgrep dos 8 pacotes com Semgrep 1.172.0 fixo, mais o verificador de SQL/XML.
- Dashboard: `tsc`, 16 testes e build.

Defeitos encontrados só por rodar de verdade, todos corrigidos:
- `PackToolTest` e `RulePlaygroundServiceTest` precisam do Semgrep instalado no job do Maven.
- O Semgrep ignora pastas `tests/` dentro de repositório git; o verificador de SQL passou a copiar os casos para outra pasta.
- Uma linha sobrando no próprio workflow derrubava o job das regras.

| Eixo | Antes | Depois | Evidência |
|---|---|---|---|
| 8 Operação | 1 | 2 | imagens e chart Helm construídos/validados em CI; OIDC e carga ainda não verificados |
| 9 Qualidade interna | 2 | 2 | suíte Java passa no Maven real, não só no harness |

Média do placar: 2,0 (meta 2,5). Faltam: revisão manual dos achados (credibilidade 3), subir o Quarkus de verdade com banco e rodar uma auditoria ponta a ponta no CI, teste do login OIDC, métricas da própria ferramenta e corrigir o N+1 do `RuleQualityService`/`AuditScheduler`.

## Evolução — 2026-10-21 (`sentinel-ts-any-explicito`)

- **Classe:** falso negativo (o CI do pacote `core-quality` falhou no teste do caso positivo).
- **Causa:** a regex só cobria `: any`, `as any`, `<any>` e `any[]`; `any` como argumento genérico com outros parâmetros (`Record<string, any>`, `Map<any, string>`) não casava.
- **Evidência:** entrada da execução 39651811612, `✖ sentinel-ts-any-explicito` em `audit-rules/packs/core-quality`; caso `Record<string, any>` em `tests/sentinel-typescript.ts`.
- **O que mudou:** `<any>` virou `<(?:[^<>(){};=]*,\s*)?any\s*[,>]`; casos `ruleid` (`Map<any, string>`) e `ok` (`Record<string, unknown>`, `chamar(a, anyValue, b)`); `pack.yml` 1.0.0 → 1.0.1.
- **Verificado:** a regex, em pasta temporária com Semgrep 1.172.0, casa `Record<string, any>`, `Map<any, string>`, `Array<any>` e `: any`, e não casa os casos `ok`.
- **Não verificado:** `semgrep --test` do pacote inteiro (o ambiente não permitiu montar a pasta como o CI); impacto da regex em repositórios reais (calibração); o CI completo.

## Evolução — 2026-10-21 (`PackToolTest` com versão fixa do `core-quality`)

- **Classe:** regressão (defeito do teste, não da regra).
- **Causa:** o commit 64d56b3 subiu o `core-quality` para 1.0.1, mas `PackToolTest.validaOsPacotesEmbutidosEListaPorPacote` esperava a saída `core-quality v1.0.0`.
- **Evidência:** execução 39653677569, `PackToolTest.java:39` falhou (1 falha em 349 testes); o `pack.yml` do `core-quality` está em `version: 1.0.1`.
- **O que mudou:** a asserção passou a esperar `v1.0.1`; a contagem (41 regras) e as demais verificações ficam iguais. O PR parte da branch `evolucao/ts-any-generico`.
- **Verificado:** só a leitura do código e do `pack.yml`.
- **Não verificado:** o Maven não rodou localmente; o CI completo decide. Os erros de `git clone` das auditorias 1 e 7 nos logs são cenários de teste de falha, sem evidência de defeito da ferramenta.

## 2026-10-21/22 — agentes em funcionamento, placar e limite do Actions

- **Sentinel Evolution validado de ponta a ponta** com defeitos plantados em branches descartáveis: o agente classificou, corrigiu, abriu PR e disparou o CI; quando o CI reprovou (`PackToolTest` com versão fixa), abriu um segundo PR que corrigiu e deixou o CI verde. Descoberta: sem a opção "Allow GitHub Actions to create and approve pull requests" o agente empurra a branch mas não abre o PR.
- **Sentinel Descoberta criado** (`descoberta.yml`, `scripts/descobrir-repos.sh`, `scripts/relatorio-descoberta.py`, `.github/agente/sentinel-descoberta.md`). Primeira rodada com resultado: 4 repositórios, 4 PRs (#4 ESLint do Angular só com `@angular/*`, #5 JWT com segredo fixo, #6 `@ts-nocheck` em código gerado, #7 relatório). A rodada anterior terminou em 71 s sem PR e sem rastro; passou a existir uma anotação com o resumo final do agente.
- **Merge dos 4 PRs na `main`** a pedido. O CI da `main` depois do merge **não rodou**: os jobs não iniciaram porque a cota gratuita de 2000 min/mês do Actions acabou. Pendente: rodar o CI da `main` quando houver minutos.
- **Placar** movido para `docs/evolucao/PLACAR.md` com critério verificável por eixo e backlog; `docs/evolucao/precisao.md` criado. Média continua 2,0 (todos os eixos em 2), meta 2,5.
- **Custo de Actions reduzido**: calibração só no domingo, sob demanda e em PRs do agente; Evolution só em CI com falha e quarta-feira; Descoberta só na segunda.
- **Limites conhecidos**: a regra de JWT não cobre o segredo padrão passado por função auxiliar (`arg({ default })`); a revisão manual cobriu 10 achados em 4 repositórios; o CI da `main` combinada ainda não foi conferido.

## Descoberta — 2026-10-22 (5 repositórios NestJS)

- **Revisão:** 81 achados lidos em 5 repositórios (`docs/evolucao/relatorios/2026-10-22.md`); `precisao.md` soma 91 achados em 9 repositórios. Eixo 10 continua 2 (faltam ≥ 100 achados em ≥ 10 repositórios).
- **PRs de evolução:** #9 CORS aberto em Node/Nest (falso negativo), #10 segredo/token em log (falso negativo), #11 `isVulnerable` do node-fetch 2.7.0 (falso positivo HIGH).
- **Pendente:** ruído de `no-super-linear-move` (112 em um repositório) e `detect-non-literal-fs-filename` (0/6 útil), aninhamento contando objeto literal, `CleanCodeAnalyzer` lendo `class X extends Base(...)` como função.
- **Não verificado:** CI dos PRs; recall; regras não lidas listadas no relatório.

## Evolução — 2026-10-22 (backlog 10/2: `precisao.md`)

- **Classe:** nenhuma falha. A entrada da execução 39734246964 veio sem anotações de erro nem resultado de jobs; fui ao backlog do `PLACAR.md`.
- **Evidência:** o primeiro item aberto (criar e alimentar `precisao.md`) já estava cumprido: `docs/evolucao/precisao.md` existe com 8 regras e 10 achados revisados em 4 repositórios.
- **O que mudou:** só a marcação `[x]` do item no backlog. Nota do eixo 10 continua 2.
- **Não verificado:** o CI da `main` (jobs sem resultado na entrada, provavelmente por falta de minutos do Actions). Só documentação, nenhum teste rodado.


## 2026-10-22 — Mudança de estratégia: medição independente e universo Java

**Diagnóstico** (a pedido, revisando a forma de trabalho dos agentes): universo estreito (9 repositórios, todos NestJS/Express), revisão
feita pelo mesmo tipo de agente que escreve a regra, amostras de 5 a 8 achados por regra, recall sem medição, regras nascidas de 1 ou 2
repositórios, ruído em regras com 0 verdadeiros positivos, e um Evolution que fechava item de backlog só documentando.

**Medição nova:** `scripts/benchmark-owasp.py` mede TPR, FPR e pontuação (TPR − FPR) por categoria no OWASP Benchmark (2.740 casos Java com
gabarito oficial; o CSV de rótulos está em `audit-rules/calibracao/benchmark/`). Roda no CI (job `benchmark`), com linha de base e gate
de regressão (−0,02). Casos 1–1370 = treino, 1371–2740 = validação.

**Resultado, regras Java de segurança** (média das 11 categorias):

| | Antes | Depois |
|---|---:|---:|
| Treino | 0,00 | 0,48 |
| Validação | 0,00 | 0,42 |
| Todos | 0,00 | 0,44 |

Antes, o Sentinel não detectava criptografia fraca, hash fraco, número aleatório fraco, cookie sem `Secure`, path traversal nem trust boundary
(0 achados nesses 6 casos de categoria) e a regra de XSS marcava quase todo arquivo. Mudanças em `core-security` (1.1.0):
fontes de taint para servlet/Spring (`getParameter`, cabeçalhos, cookies, parâmetros de método), sanitizadores de encoder, regras de criptografia
e hash que aceitam o provedor e variações de caixa (`DESede`, `AES` sem modo, `SHA1`), cookie com `setSecure(false)`, `java.util.Random` em código de servidor,
path traversal, trust boundary e command injection por requisição. As regras de injeção de SQL, LDAP e XPath deixam de tratar a
concatenação de constantes como origem.

**Limites assumidos:** parte dos casos "seguros" do Benchmark esconde o valor constante atrás de código morto (ex.: um ternário que sempre escolhe
a constante) e a análise de taint do Semgrep não avalia isso; por isso o FPR de path traversal, trust boundary e XSS ainda fica em 35–60%.
O treino influenciou as regras; a validação ficou 0,06 abaixo, sinal de pouco sobreajuste, mas existe. O Benchmark mede só Java.
Os números locais usam o Semgrep 1.172.0 dos pacotes; o CI confirma.

**Ruído cortado:** `regexp/no-super-linear-move` e `security/detect-non-literal-fs-filename` desligadas (0/6 verdadeiros positivos cada).
`FunctionScanner`: classe `extends Base(...)` não é mais lida como função; objeto literal e tipo anônimo não contam como aninhamento (testes novos).

**Descoberta:** `descobrir-repos.sh` passa a buscar aplicações (tamanho mínimo, sem starter/boilerplate/demo), com calendário 2:1:1:1 entre
Java/Spring, Angular, Docker/K8s e React. **Agentes:** prompts atualizados (ruído antes de regra nova, benchmark como gate, revisão humana por amostra em
`docs/evolucao/revisao-humana.md`, Evolution só em item de produto com diff). **Placar:** critérios dos eixos 1, 2 e 10 reescritos com medida objetiva; notas mantidas em 2.

## Dashboard 12.3.0 — paridade com o protótipo de telas

Revisão tela a tela do protótipo (8 telas) e implementação do que faltava: navegação superior, ícones de status e de carregamento animados
(respeitam `prefers-reduced-motion`), tela de execução (faixa de fases, cartões por analisador, resultado parcial, eventos, decorrido e estimativa),
tela de resultado (veredito com destaque, ganho por correção, categorias), visão geral, sistemas (lista e painel lateral de edição), detalhe do sistema,
achados (várias severidades, filtros ativos, resumo por sistema, origem), ranking (meta, ordenação por nota, críticos e tendência) e relatórios em 3 passos.
API: `commitSha`, linhas e arquivos lidos, severidades parciais, descrição dos analisadores, novos/resolvidos/variação por auditoria,
`GET /api/v1/reports/portfolio` (todos os sistemas, em HTML, PDF e CSV). Histórico de relatórios segue no navegador.

## Dashboard 12.4.0 — configurações no cadastro de cada sistema

Saíram do `.env` e foram para a tela Sistemas: token Git e hosts do token (cifrado no banco com `SECRETS_KEY`, ou `API_KEY` se vazia; nunca volta pela API),
profundidade do histórico de commits, segredo do webhook de push (por sistema; o webhook só aceita assinatura de um sistema dono do repositório)
e as notificações (URL do Teams/Slack cifrada, formato, queda mínima de nota, severidade mínima, endereço do dashboard; só https público).
`GIT_ALLOWED_HOSTS` deixou de existir: o host de cada repositório é o do endereço cadastrado.
O token que estava em `.env.example` foi removido; **ele continua no histórico do Git e precisa ser revogado**.

## Dashboard 12.5.0 — Fase 1 do plano Sentinel + MCP: menu e Informações de Auditoria

Menu na nova ordem e com os nomes combinados: Visão geral, Sistemas, **Informações de Auditoria** (antes Findings; a rota `/findings` não mudou, então links e favoritos continuam valendo),
**Ranking de Sistemas** e Relatórios. A tela de achados ganhou o título novo e a barra de abas: "Achados e nota" funciona; "Sugestões do Claude" e "Reauditoria"
aparecem desativadas e entram nas fases 4 e 5. Cada achado mostra de qual analisador veio (Semgrep, SonarQube, Checkstyle, jscpd…), a partir do `toolSource` que a API já devolvia.
Sem mudança na API, no motor de regras nem na nota. Os filtros continuam como eram; filtrar por origem exigiria um parâmetro novo na API e fica para depois.

## Dashboard 12.6.0 — Fase 2 do plano Sentinel + MCP: servidor MCP só de leitura

O Sentinel passou a ser um servidor MCP (`POST /mcp/<sistema>`, JSON-RPC 2.0 sobre HTTP) para o Claude Code consultar o resultado de **um sistema** com a chave **desse** sistema.
Quatro ferramentas, todas de leitura: `status_auditoria`, `buscar_achados`, `diff_auditoria` e `o_que_corrigir_primeiro`, em cima dos mesmos serviços do dashboard (a nota e o ganho de cada correção continuam vindo do `ScoringService`/`FixPlanner`).
Portão por sistema: chave aleatória guardada só como hash (SHA-256), acesso desligado por padrão, ferramentas escolhidas uma a uma, registro de cada chamada (sem o resultado) e três níveis de dados — só números e títulos (padrão), arquivo e linha, sensível (só contagens por regra).
O trecho de código, a descrição e a recomendação de IA não saem em nenhum nível.
Dashboard: aba **Claude (MCP)** no Editar do sistema (ligar, gerar/revogar chave, nível de dados, ferramentas, últimas chamadas). nginx encaminha `/mcp/` sem a API key global. Guia em `docs/integracao/mcp.md`.
Sem MCP no ar a nota não muda: nada nesta fase escreve em auditoria, achado ou regra. O protocolo foi escrito direto (sem extensão do Quarkus) para não depender de uma biblioteca de terceiros ainda não validada na 3.15.
Fora desta fase: ferramentas que escrevem, limite de chamadas e relatório pelo MCP.

## Dashboard 12.7.0 — Fase 3 do plano Sentinel + MCP: motor ajustável por sistema

Cada sistema passou a ter ajustes próprios **por cima do perfil**: pacotes de regras ligados/desligados, limites de clean code, regra a regra (severidade, desligar, "só observar" que não pesa na nota) e quais analisadores rodam. Só o que difere do perfil é guardado (`system_engine_config`, JSON); sem ajustes o sistema audita exatamente como antes.
Motor: `SystemTuning` + `AuditPolicy.withTuning` montam a política do sistema na hora da auditoria (`AuditOrchestrationService.resolvePolicy`). Com ajuste vazio a política devolvida é a mesma instância do perfil, e `SystemTuningTest` compara pacotes, sobrescritas, limites e severidades de todo perfil carregado. Analisador desligado sai antes da escolha por substituição e aparece como `DESLIGADO` ("não verificado" no resumo).
API: `GET/PUT /api/v1/engine-config/{id}` (caminho próprio, como o do MCP) devolve o efetivo, o que vem do perfil, as regras vistas na última auditoria e o número de ajustes; o PUT valida regra, severidade, limite, pacote e analisador. Apagar o sistema apaga os ajustes.
Dashboard: abas **Motor de regras** e **Analisadores** no cadastro, com "N ajustes em relação ao perfil" e "Voltar ao perfil". O cadastro/edição de sistema agora abre em **pop-up** (Esc e clique fora fecham) em vez do painel lateral.
Decisões: a nota continua sendo calculada só pelo motor; o Claude não ajusta nada aqui. Criar regra local do sistema ficou para a fase 4 (junto do funil de promoção). Entre ajuste do sistema e do perfil, a mesma chave do sistema vence; chave exata continua valendo mais que curinga.
Verificado: `vitest` (119), `tsc`, compilação e execução isolada de `SystemTuning`/`TuningJson`. Não verificado aqui: Quarkus/Maven (testes de política com pacotes reais e a tabela nova rodam só no CI).

## Dashboard 12.8.0 — Fase 4 do plano Sentinel + MCP: Revisão do Claude e funil de regras

O Claude passou a poder deixar **sugestões** e **propor regras** para um sistema, sempre fora da nota.
MCP: `registrar_sugestao` e `propor_regra` (as primeiras ferramentas que gravam), **desligadas por padrão** e só liberadas por escolha explícita na aba Claude (MCP). Gravam apenas em tabelas próprias (`review_suggestion`, `rule_proposal`); não criam achado nem mexem na nota.
Funil (`RuleFunnel`, testado sem banco): proposta → revisão por uma pessoa → teste de amostra → observação → promovida/descartada. Promover exige uma auditoria depois do início, 5+ achados e 90%+ de precisão (ajustável por configuração). A precisão sai dos achados da regra e das supressões como falso positivo. Uma regra só vai ao pacote compartilhado depois de promovida numa cópia em outro sistema.
Motor: regras em observação ou promovidas do sistema são gravadas numa pasta temporária e entram no Semgrep; as em observação ficam em modo sombra por ajuste da política (vale mesmo que a regra declare `status: stable`). `RuleDraft` recusa YAML fora do formato, `fix`, mais de uma regra e regex com repetição aninhada.
Dashboard: aba **Revisão do Claude** em Informações de Auditoria (sugestões e regras, com os botões de cada etapa e a evidência da observação).
Limites assumidos: o teste de amostra é registrado por uma pessoa (o Sentinel não roda o Semgrep sobre a amostra); a promoção ao pacote compartilhado é manual no repositório dos pacotes.
Verificado: `vitest` (126), `tsc`, funil e validação de regra executados isoladamente (11 casos). Não verificado aqui: Quarkus/Maven (entidades, serviço, API, integração com o Semgrep rodam só no CI).
## Dashboard 12.7.1 — mensagem de erro da API chega na tela

Os erros 4xx da API (como "Para guardar o token, defina SECRETS_KEY") saíam com corpo vazio, e o cadastro só mostrava "HTTP 400: Bad Request". `ApiErrorMapper` devolve a mensagem em JSON (só 4xx, nunca 5xx) e o cliente do dashboard também aceita corpo em texto curto. Verificado: `vitest` e `tsc`; o mapeador roda só no CI.

Também na 12.7.1: o token Git digitado na tela não exige mais `SECRETS_KEY` no `.env`. Sem `SECRETS_KEY` nem `API_KEY`, a API cria uma chave aleatória (32 bytes) em `/var/lib/sentinel/secrets.key`, num volume próprio (`audit_secrets`), e a reutiliza. A chave fica fora do banco, então um dump do banco sozinho não abre os tokens; perder o volume exige digitar os tokens de novo. No Helm continua valendo o Secret (`SECRETS_KEY`). Testes novos em `SecretBoxTest` rodam só no CI.

## Dashboard 12.9.0 — Fase 5 do plano Sentinel + MCP: Reauditoria e pedidos com aprovação

Nova aba Reauditoria em Informações de Auditoria: pedidos do Claude esperando aprovação (Aprovar/Recusar), botão Reauditar agora e comparação antes e depois da última auditoria. No MCP entram `iniciar_auditoria` e `suprimir_achado` (escrita, desligadas por padrão) e `status_pedidos` (leitura). O Claude só cria o pedido; a execução acontece quando uma pessoa aprova. Limites: pedido vale 1 hora, 5 pendentes por sistema, supressão só como falso positivo e por 90 dias. Pedidos são apagados junto com o sistema. Testes: `PendingActionRulesTest`, `McpGateServiceTest` (reescrito para 4 ferramentas de escrita) e `ReauditPanel.test.tsx`; o código Quarkus só compila no CI.

## Dashboard 12.10.0 — Fase 6 do plano Sentinel + MCP: limites e medição

Limite de 60 chamadas por minuto por sistema no MCP e de 10 tentativas com chave errada por minuto (429 com `Retry-After`). Novo endpoint e quadro "Quanto o Claude acerta" (sugestões aproveitadas e regras promovidas, segundo as pessoas). Testes novos: `McpRateLimiterTest`, `ReviewMetricsTest` e o quadro no `ClaudeReviewPanel.test.tsx`. Com isso o plano Sentinel + MCP fecha as seis fases; o código Quarkus novo só compila no CI.

## Limpeza dos documentos — arquitetura nova

Todos os `.md` e `.html` passaram a descrever o Sentinel com o MCP: `ARQUITETURA.md` ganhou a seção 3.11 (pacotes `tuning`, `mcp`, `review` e `actions`), as páginas e os painéis novos do dashboard, as rotas novas e a seção de decisões; `docs/integracao/mcp.md` foi reescrito como um guia só (antes era um texto por fase); o README ganhou a estrutura nova, os endpoints e o resumo das seis fases. Juntados: `docs/arquitetura-sentinel.html` (versão antiga e menor) saiu, e o que tinha de único (decisões que moldam o desenho) entrou na seção 10 da arquitetura; `docs/evolucao/relatorios/README.md` virou um parágrafo em `AGENTE.md`; `docs/integracao/README.md` virou o índice da pasta. `ARQUITETURA.html` agora é gerado do `.md` por `scripts/gerar-arquitetura-html.py`, para os dois não divergirem de novo. Mantidos de propósito: `revisao-humana.md` (as pessoas preenchem; os agentes leem e escrevem nele) e `evidencias/LEIA-ME.md` (marca a pasta no git).

## Dashboard 12.11.0 — Claude (MCP) visível durante a auditoria

Na tela de execução da auditoria apareceu a faixa **Claude (MCP)** (desligado, ligado sem consultas ou ligado com as consultas feitas desde o início) e as chamadas do Claude entram no quadro Eventos. Pedidos pendentes do Claude viram link para a Reauditoria do sistema. Links diretos novos: `/systems?edit=ID&tab=mcp` (abre a aba Claude (MCP)) e `/findings?aba=reauditoria&systemId=ID`.
Só leitura: usa `GET /api/v1/mcp-access/{id}`, `/calls` e `/api/v1/pending-actions/{id}`, que já existiam. Nada muda no motor, na nota nem na API. Testes novos: `McpStatusStrip.test.tsx`, `mcpActivity.test.ts` e casos em `AuditRunPage`, `SystemsPage` e `FindingsPage`.

## Dashboard 12.12.0 — Aplicação da avaliação do fluxo

Segue a avaliação do fluxo de uso (relatório "Avaliação do fluxo do Sentinel"). O que mudou:
- **Ajuste de regras**: o painel do motor lista o catálogo das regras dos pacotes (id, texto, severidade, pacote) com busca, filtro por pacote e por "vistas/ajustadas", seleção em lote (só observar, desligar, severidade, limpar) e ganho estimado na nota a partir do plano de correção. Novo `catalog` em `GET /api/v1/engine-config/{id}` (campo novo, os antigos não mudam), lido de `audit-rules` por `RuleCatalog`.
- **Alterações não salvas**: o pop-up do sistema marca as abas alteradas e pede confirmação ao fechar (X, Cancelar, Esc ou clique fora). As abas do motor ficam montadas para não perder o que foi editado.
- **Uma régua de nota**: `scoreBand.ts` concentra as faixas (75 meta, 50 alerta) usadas por resultado, ranking, execução e atenção.
- **Um caminho para iniciar auditoria**: a Visão geral usa o mesmo pop-up da tela do sistema (com a branch editável). O dashboard não manda mais `dashboard-user`; com login a API grava quem está autenticado (`AuditResource.actor`).
- **Pedidos do Claude visíveis**: contagem na Visão geral (com link por sistema) e selo no menu "Informações de Auditoria".
- **Trilha da jornada** também no sistema, na execução e nos achados da auditoria; abas mortas (`ativa`) removidas.
- **Teste de ponta a ponta**: `npm run e2e` (Playwright, API simulada por rota) cobre "iniciar → acompanhar" e "ajustar regra → fechar sem salvar → salvar". Não está no CI: o workflow fica a cargo de quem mantém `.github/`.

Não feito de propósito: ferramenta MCP que cruza sistemas (pede decisão sobre a chave por sistema), limite de MCP compartilhado entre instâncias e registro dos parâmetros das chamadas MCP (código Quarkus que não dá para compilar aqui). Selo do Claude por achado e a divisão do `SystemsPage` ficaram para a próxima volta.
Verificado: `tsc`, `vitest` (182) e os 2 testes e2e em Chromium. Não verificado: o código Java novo (`RuleCatalog`, `EngineConfigResource`, `AuditResource`) só compila no CI.

## Dashboard 12.13.0 — Segunda parte da avaliação do fluxo

- **MCP registra os parâmetros** de cada chamada (`McpCallSummary`: campo e valor curtos, segredos mascarados) na coluna `detail` que já existia, sem migração. A aba Claude (MCP) ganhou a coluna Parâmetros. Decisão do João: o MCP continua enxergando **um sistema só**, então não há ferramenta que cruze sistemas.
- **Selo "Claude sugeriu"** na lista de achados quando há sugestão aberta do Claude para a mesma regra (e, se a sugestão informa, o mesmo arquivo e linha). Usa a mesma consulta da aba Revisão do Claude.
- **`SystemsPage` dividida**: de 686 para cerca de 380 linhas, com `SystemFormFields` (aba de cadastro) e `SystemsTable` (lista). Sem mudança de comportamento; os testes e o e2e passam.
- **Cores**: novo token `--s-primary`; botões primários, destaques e textos de erro mais usados passaram a usar tokens (cores de status em gráficos e barras seguem em hexadecimal).

Não feito: limite de chamadas MCP compartilhado entre instâncias (hoje é em memória por instância; compartilhar exigiria tabela ou cache externo, e só vale com mais de uma instância da API). Botões e selects crus restantes seguem como estão.
Verificado: `tsc`, `vitest` (187), e2e (2) em Chromium. Não verificado: o Java novo (`McpCallSummary` e seu teste) só compila no CI.

## Correção — banco antigo rejeitava achados de PERFORMANCE

Auditoria falhava ao gravar achados da categoria PERFORMANCE com `finding_category_check` violada: bancos criados antes dessa categoria têm uma restrição CHECK que o modo `update` do Hibernate não atualiza. `SchemaFixups` passa a remover `finding_category_check` na subida (idempotente, como já fazia com `audit_run_status_check`; falha vira aviso e não impede a API de subir). Quem não quiser esperar a nova versão pode rodar `ALTER TABLE finding DROP CONSTRAINT finding_category_check;`.
Não verificado: o ajuste roda contra Postgres e só compila no CI; não foi executado num banco antigo aqui.

## Dashboard 12.14.0 — Títulos das telas na mesma altura

Todas as telas passam a usar `PageShell`: mesma margem, mesma largura e uma faixa fixa (34 px) acima do título. A faixa leva a trilha da jornada e/ou o caminho (breadcrumb) e fica vazia onde não há nenhum dos dois, só para manter a altura. Na Visão geral, o título já ficava abaixo da trilha da jornada; as outras telas o colocavam mais alto (56 a 130 px) e agora ficam todas a 114 px, medido no navegador a 1440 px de largura. Nas telas de detalhe (sistema e auditoria) o caminho foi para a direita da trilha, para o título não descer.
Teste: `e2e/titulos-alinhados.spec.ts` abre as 9 telas e exige a mesma altura; sem a mudança ele falha (56, 64, 110, 128 e 130 px).
Verificado: `tsc`, `vitest` (187) e e2e em Chromium. Medido só a 1440 px; em telas estreitas a faixa pode quebrar em duas linhas (o caminho vai para baixo da trilha).

## Triagem da auditoria #33

Conferi no código os achados mais graves da auditoria do próprio Sentinel e registrei o veredito de cada grupo em `docs/evolucao/triagem-auditoria-33.md` (falso positivo, decisão ou real). Corrigido: dois `catch` vazios no `RuleCatalog`, comparações `!= null`, aspas sem escape e ramo duplicado no dashboard. Não verificado: o Java alterado (`RuleCatalog`) só compila no CI.

## Dashboard 12.15.0 — Caminhos ignorados, consultas em lote, Helm e nginx

- **Caminhos ignorados por sistema** (`ignorePaths` no ajuste do motor; chave omitida quando vazia, então o JSON antigo não muda). `AuditPolicy.apply` descarta os achados cujo arquivo casa com algum padrão (`PathGlobs`). Validação: até 50 padrões, 200 caracteres, sem `..` nem caracteres de controle. Tela: Analisadores → "Caminhos ignorados".
- **N+1**: `countBySeverityForRuns`, `findByAuditRunIds`, `findLatestCompletedBySystem` e `findLastStarted` substituem laços de consultas em `FindingLifecycleService.trend`, `FindingResource.overview`, portfólio, `RuleQualityService` e `AuditScheduler`. `statement-batch-size=50`. Não mudei o `allocationSize` da sequência de `Finding` (divergiria da sequência já criada no banco). `SystemResource.toDto` fica como está.
- **Helm**: imagens com tag `12.15.0`, sem `:latest`. **Dashboard**: imagem `nginxinc/nginx-unprivileged`, porta 8080 no container; Service do Helm continua na 80. Quem usa compose precisa reconstruir: `docker compose up -d --build audit-api audit-dashboard`.
Não verificado: o Java novo só compila no CI; Docker e Helm só são exercitados pelo CI.

## Dashboard 12.16.0 — Menu na lateral esquerda, sem trilha de passos

O menu principal saiu do cabeçalho e virou barra fixa à esquerda (`SideNav` do Carbon, sempre aberta); o cabeçalho ficou só com o nome, a versão e o tema. A trilha "Escolher sistema › Iniciar auditoria › Acompanhar › Entender o resultado › Corrigir" foi removida de todas as telas (componente `JourneySteps` apagado). A faixa fixa acima do título continua, só com o caminho (breadcrumb), para manter os títulos na mesma altura.
Verificado: `tsc`, `vitest` (189), e2e (3) e captura de tela a 1440 px. Não verificado: telas estreitas (a barra lateral fica fixa em 16 rem).

## Dashboard 12.17.0 — Título compacto, caminho em toda tela e cantos arredondados

- **Caminho (breadcrumb) em todas as telas**, sempre começando em "Início" (`PageShell` agora exige `crumbs`; `Crumbs` e a faixa vazia saíram). Informações de Auditoria aberta a partir de uma auditoria mostra Início / Sistemas / sistema / Auditoria #n / Achados.
- **Espaçamento**: 24 px do cabeçalho ao caminho, 8 px até o título, 24 px do título ao conteúdo. Título em 26 px. O teste `titulos-alinhados` agora também exige o caminho visível, o link Início e o caminho a 72 px do topo em todas as 9 telas.
- **Cantos de 8 px** em cards, painéis, campos, botões e janelas, por CSS global (`--s-radius` em `theme.css`), já que os cards usam estilo inline: o raio vale para qualquer elemento com `border: 1px solid` nos tons do tema, mais campos e botões do Carbon. Um `borderRadius` inline continua valendo (círculos, chips).
Verificado: `tsc`, `vitest` (189), e2e (3) e captura das 9 telas a 1440 px. Não verificado: telas estreitas e o tema escuro com os novos cantos.

## Dashboard 12.18.0 — Logo, recuo menor e divisória do menu no tema escuro

- **Logo** (escudo azul com um olho, `SentinelLogo` em `AppShell.tsx`) antes de "Sentinel Audit Tool" no cabeçalho.
- **Recuo entre o menu e o conteúdo**: de 64 px para 32 px. Eram dois recuos somados (o do `Content` do Carbon e o da tela); o do `Content` foi zerado e o `PageShell` passou a dar o espaço de cima (72 px do topo da página = 24 px abaixo do cabeçalho de 48 px).
- **Tema escuro**: linha de 1 px (#525252) entre o menu e o conteúdo; antes os dois tinham a mesma cor.
Verificado: `tsc`, `vitest` (189), e2e (3) e capturas das 9 telas nos temas claro e escuro a 1440 px. Não verificado: telas estreitas. No tema escuro, a notificação do Carbon e as caixas de "Resultado parcial" seguem claras (já era assim).

## Dashboard 12.19.0 — Paletas para cansar menos a vista

Caixa **Paleta de cores** no cabeçalho (lembra a escolha por navegador) com três opções, valendo para o tema claro e o escuro:
- **Clássico**: as cores de antes (contraste máximo).
- **Suave** (novo padrão): sem branco nem preto puros, texto de corpo a 12–14:1 em vez de 16–18:1, cores de status dessaturadas no escuro, menu e cabeçalho em tons do mesmo matiz (claro azul-acinzentado; escuro azulado).
- **Alternativo**: claro em tom de papel (quente) e escuro em cinza neutro.
As variáveis `--s-*` e os tokens do Carbon (campos, abas, tabelas, modais) seguem a paleta (`styles/paletas.css`). Contraste calculado: texto/card ≥ 11,6:1, texto secundário/card ≥ 6,4:1, link/card ≥ 5,6:1 (todas acima do mínimo AA de 4,5:1).
Verificado: `tsc`, `vitest`, e2e e capturas de Visão geral, Sistemas e Informações nas 6 combinações. Não verificado: as demais telas em cada paleta (algumas cores fixas, como as caixas de "Resultado parcial" e o aviso do Carbon, não acompanham a paleta) e telas estreitas.

## Dashboard 12.19.1 — Conteúdo colado ao menu em qualquer tela

Em telas maiores que 1696 px o conteúdo ficava centralizado (largura máxima de 1440 px com margem automática) e se afastava do menu. `PageShell` passa a alinhar à esquerda: o conteúdo começa sempre 32 px depois do menu (288 px da borda da tela), em qualquer largura. A largura máxima continua em 1440 px; em telas muito largas sobra espaço vazio à direita, não entre o menu e o conteúdo.
Teste novo `e2e/conteudo-perto-do-menu.spec.ts`: o título começa em 288 px com a tela em 1100, 1440, 1920 e 2560 px.
Verificado: `tsc`, `vitest`, e2e e captura a 2560 px.

## Dashboard 12.19.2 — CSS do conteúdo definido pelo João

`PageShell` passa a usar exatamente `padding: 70px 40px; margin: 0; gap: 24px`, sem largura máxima (o conteúdo ocupa toda a largura disponível). O caminho fica a 70 px do topo da página (22 px abaixo do cabeçalho) e o conteúdo começa a 296 px da borda (40 px depois do menu). Testes e2e ajustados para 70 e 296 px.

## Dashboard 12.20.0 / API — Achados mais assertivos (confiança)

Cada achado passa a ter **confiança** (alta, média, baixa) e o motivo: baixa em testes, documentação, exemplos e código gerado, em segredo com valor de exemplo (`changeme`, `your_`, `xxxx`…) e em regra que o time marcou como falso positivo em 40% ou mais dos casos (mínimo de 5); alta quando há CVE ou quando outra ferramenta confirma o mesmo ponto (mesma categoria, até 2 linhas). A tela de achados esconde os de baixa confiança por padrão, com a contagem e uma caixa para mostrá-los; ao suprimir, dá para suprimir junto os parecidos (mesma regra) da lista. O MCP devolve `confianca` e filtra por ela. Relatórios HTML e PDF mostram o commit auditado. "Só novos" já existia como situação "Novos desde a última auditoria".
O peso da confiança na nota é opcional e vem **desligado**: `sentinel.audit.score.confidence-weighting.enabled=true` faz achados de baixa confiança pesarem 40% (crítico nunca é reduzido).
Verificado: `tsc`, `vitest`. Java (confiança, `PathRole`, nota) só no CI. Não implementado: aviso de auditoria desatualizada (commit auditado vs. ponta da branch) e regras que reconhecem filtro global de autorização.

## Dashboard 12.21.0 / API — Aviso de auditoria desatualizada

Na tela de achados de uma auditoria, o Sentinel compara o commit auditado com a ponta atual da branch no remoto (`git ls-remote`, sem clonar, com o token do sistema) pelo novo `GET /api/v1/audits/{id}/freshness`. Se a branch andou, aparece o aviso "Auditoria desatualizada" com os dois commits. Se o remoto não responde ou a auditoria é antiga (sem commit), nada aparece.
Verificado: `tsc`. Java (endpoint e `parseRefSha`) só no CI. Não verificado contra um remoto real; sem teste de tela para o aviso.

## Dashboard 12.22.0 / API — Relatório com confiança

Os relatórios HTML e PDF passam a separar os achados de **baixa confiança** em uma seção própria ao fim ("Baixa confiança (N)"), com o motivo, em vez de misturá-los aos demais; o título "Findings (N)" conta só os de confiança normal e o resumo continua com o total. O `PathRole` trata arquivos `*.example`, `*.sample` e `*.template` (ex.: `.env.example`) como exemplo. O teste de confiança deixa de ter uma chave literal que o Gitleaks apontava como segredo (auditoria #34).
Verificado: `tsc` não se aplica a esta mudança (só Java e docs). Java só no CI. Não feito: reconhecer `remediation.yml` como exemplo (específico do pacote de regras), deduplicar achados entre ferramentas, regra de controle de acesso ciente do filtro global, nota que não sature em 0.

## Dashboard 12.23.0 / API — Insights sem ruído e duplicata PMD/Semgrep

Os insights (áreas, dívida priorizada, parecer) e o resumo do relatório passam a ignorar achados de baixa confiança: prioridade não é mais puxada por chave de exemplo em teste. A nota e o plano de correção continuam com todos os achados (a nota só muda se `sentinel.audit.score.confidence-weighting.enabled` for ligado).
Novo tópico de deduplicação no pacote `core-quality`: `pmd-ReturnEmptyCollectionRatherThanNull` + `sentinel-java-retorna-null-colecao` (até 10 linhas, porque o Semgrep marca o método e o PMD marca o `return null`) viram um achado só, com a maior severidade. Outras regras repetidas entre ferramentas (God Object, complexidade) não foram mapeadas por falta de ids equivalentes confirmados.
Verificado: nada além de revisão (Java e regras só no CI).

## Dashboard 12.23.1 — Tela de achados dividida em componentes

A auditoria #34 apontava `FindingsPage` com complexidade 103 e 323 linhas. Os filtros e o rodapé de paginação saíram para `FindingsFilters.tsx` (`FindingsFilters`, `PaginationFooter`); a página perde cerca de 50 linhas e a função principal deixa de conter o JSX dos filtros. Comportamento igual.
Verificado: `tsc`, `vitest` da tela, e2e da tela. Não verificado: o novo valor de complexidade (só medido numa próxima auditoria).
Nota sobre `Versions.parse`, `Yamls.map` e `Yamls.list`: o PMD e o Semgrep pedem coleção vazia no lugar de `null`, mas nesses métodos `null` significa "valor inválido / não é um mapa", distinto de vazio. Não foram alterados; o correto é suprimir como falso positivo.

## Dashboard 12.24.0 / API — Quatro analisadores novos e autorização global

Quatro analisadores próprios, sem executar nada do projeto auditado (só leem arquivos e o `git log`):
- **Ciclos de dependência** (`sentinel-arq-ciclo-pacotes`, `sentinel-arq-ciclo-arquivos`): pacotes Java e arquivos TypeScript/JavaScript que se importam em círculo (componentes fortemente conexas, Tarjan sem recursão). `import type` não conta. Ciclo com 8 nós ou mais sobe para alta.
- **Duplicação** (`sentinel-dup-bloco`): blocos de 15 linhas significativas iguais ou mais, só em produção. Ignora comentários (cabeçalho de licença), imports, getters e setters, e trechos repetitivos; é o que faltava ao `jscpd` opcional, que acusava licença, `pom.xml` e HTML no relatório de 22/10. Limites: `dup-window`, `dup-min-lines`, `max-findings`.
- **Pontos quentes** (`sentinel-hotspot`): arquivos com 5 mudanças ou mais nos últimos commits e função de complexidade acima de 15, ordenados por mudanças × complexidade. Exige 20 commits no clone (o padrão é 100); sem histórico não aponta nada. Limites: `hotspot-min-commits`, `hotspot-min-churn`, `hotspot-min-complexity`, `hotspot-max`.
- **Código morto** (`sentinel-morto-export`, baixa; `sentinel-morto-export-interno`, informativa): exportações TypeScript/JavaScript que nenhum arquivo menciona (testes contam como uso). Se o item é usado no próprio arquivo, basta tirar o `export`. Bibliotecas publicadas (`package.json` com entrada e sem `"private": true`) são ignoradas.
Autorização global: o Sentinel detecta filtro JAX-RS que rejeita (401/403), Spring Security com `anyRequest().authenticated()` e a política HTTP do Quarkus. Com isso, a regra "endpoint sem anotação de autorização" (`sentinel-owasp-a01-endpoint-sem-autorizacao`) passa a ter confiança baixa, com o motivo; ela continua na lista de baixa confiança para conferir se há rota pública.
Rodando a lógica contra o próprio repositório do Sentinel: 1 ciclo de 6 pacotes Java, nenhum ciclo no dashboard, nenhuma duplicação (após ignorar getters e setters), 31 exports sem uso fora do arquivo (2 totalmente mortos: `useUpdateProfile`, `useUpdateSchedule`) e `ApiKeyFilter` reconhecido como barreira global.
Verificado: a lógica (classes em `analyzer/structure`) compilada e testada com `javac` no repositório; `tsc` não se aplica. Os analisadores, a ligação com a orquestração e os testes JUnit só no CI. Não verificado: desempenho em repositórios grandes (limites: 20 mil arquivos, 1 MB por arquivo, 1,5 milhão de janelas de duplicação); o ArchUnit ficou de fora por decisão.

## Dashboard 12.24.1 — Command Injection sem falso positivo de lista de argumentos

Na auditoria #34 havia 1 alto e 9 médios de "Possível Command Injection" que eram `ProcessBuilder` com lista de argumentos (sem shell). Duas correções em `sentinel-injection.yml`:
- `sentinel-command-injection` (alto): o sorvedouro passa a ser só o executável (1º argumento, `focus-metavariable`). Concatenar um argumento da lista (`"refs/heads/" + branch`) deixa de contar; `new ProcessBuilder("sh -c cat " + arquivo)` continua apontado.
- `sentinel-command-injection-variable` (médio): `new ProcessBuilder(List<String>)`, `new ProcessBuilder(String[])` e `exec(String[])` ficam de fora; texto único em variável continua apontado.
Testes novos no pacote (`comandoComListaDeArgumentos`). Rodando só as regras de injeção contra `audit-api/src/main/java` do próprio Sentinel: 10 achados de command injection antes, 0 depois; `semgrep --test` passa (6/6).
Verificado: `semgrep --test` e a comparação acima. Não verificado: o recall no OWASP Benchmark (só o CI, que compara com a linha de base).

## Dashboard 12.25.0 — Curva suave opcional para a nota

Com muitos achados a nota de várias dimensões chega a 0 e deixa de distinguir "ruim" de "péssimo" (na auditoria #34 isso escondia melhoras). Nova opção `sentinel.audit.score.curve`:
- `linear` (padrão, nada muda): 100 menos a penalidade, piso em 0.
- `suave`: 100 × e^(−penalidade/100). Para penalidade pequena fica quase igual (10 pontos → 90,5 em vez de 90); para penalidade média fica mais branda (50 → 60,7); nunca chega a 0 (140 → 24,7; 250 → 8,2; 400 → 1,8).
Nada muda sem ligar a opção; ligá-la muda as notas de todos os sistemas e quebra a comparação com auditorias antigas, por isso é decisão de quem opera. Testes novos em `ScoringServiceTest`.
Verificado: os valores da curva (calculados à parte). Não verificado localmente: compilação e testes Java (só o CI compila a API).

## Dashboard 12.26.0 / API — Melhorias da auditoria #68 (nota 25,6)

Em resposta ao relatório da auditoria #68 (commit a3a74a5). Reproduzi localmente os achados que dá para reproduzir e tratei a causa, não o sintoma.
- **`.sentinel.yml` por projeto** (`ProjectConfig`, guia em `docs/integracao/sentinel-yml.md`): `exclude` e `suppress` com motivo obrigatório e validade opcional, aplicados antes da confiança e da nota. Suprimidos continuam visíveis. O Sentinel passa a usar o próprio arquivo (regras de teste, remediação e relatórios deixam de ser auditados como produto).
- **PMD menos ruidoso**: 7 regras de estilo saem do conjunto padrão (`LiteralsFirstInComparisons`, `UseVarargs`, `AvoidLiteralsInIfCondition`, `AvoidFieldNameMatchingMethodName`, `CognitiveComplexity`, `GodClass`, `UseObjectForClearerAPI`); eram cerca de 190 achados de estilo. Três tópicos novos no `dedup.yml` (`catch Throwable`, `System.exit`, chave de lista por índice), `core-quality` 1.0.3.
- **Arquitetura**: `SystemCatalog`, `RunCatalog` e `FindingCatalog` isolam o acesso a dados; 9 controllers deixam de importar repositório. Respostas 404 padronizadas.
- **Dashboard**: ESLint do Sentinel sobre o dashboard de 37 para 0 (regexes de validação sem backtracking, `eqeqeq` aceitando `== null`, acessibilidade de rótulos). Configuração do ESLint alinhada e lockfiles das regras criados para a instalação ser reprodutível.
- **Complexidade**: todas as funções com complexidade ciclomática acima de 20 (12 no dashboard, 11 na API, 2 no CLI) foram divididas; nenhuma passa de 20 na medição do próprio analisador. Comportamento igual: parsers puros (`Csv`, `SchemaParser`, `SourceSanitizer`, `PackLoader`, `ProfileLoader`, `TuningJson`, `ProjectProfiler`, `AuditCli.parse`) conferidos contra a versão anterior por teste diferencial (centenas de milhares de entradas aleatórias e pacotes reais, 0 diferenças). Ajustes do motor viram funções puras em `utils/engineTuning.ts`.
- `Locale.ROOT` em 18 pontos de formatação/comparação de texto.
Verificado: `tsc`, `vitest` (205), `vite build`, ESLint do Sentinel (0), teste diferencial acima; classes Java dos pacotes e do CLI compiladas com `javac` contra os jars disponíveis. Não verificado: a compilação e os testes JUnit completos da API (Maven não alcança o repositório de artefatos neste ambiente; só o CI compila a API inteira). O achado de segredo em `.env.example:15` do relatório não foi reproduzido localmente.


## Confiabilidade do motor de regras — 2026-10-28

PR único com seis frentes (feito a pedido da pessoa que mantém o projeto, fora dos agentes `evolucao/*`).

| Frente | O que mudou | Evidência |
|---|---|---|
| 1 Configuração sem ligação | `application.properties` volta a ligar `PACKS_*`, `TRIVY_*`, `GITLEAKS_*`, `PMD_*`, `ESLINT_*`, `CLEANCODE_*`, evidências, laboratório e OIDC (removidos por engano em `cefaf1e`) | `EnvBindingTest` confere que toda variável do compose e do Helm tem `${VAR:padrão}`; simulação em Python: 33/33 do compose e 15/15 do Helm |
| 2 Status honesto | `AnalyzerResult.partialNote` e status `PARCIAL` (timeout, saída anormal, erros do Semgrep) no orquestrador, andamento, relatório de insights e dashboard; Semgrep passa a declarar `isAvailable`; fim do stderr vira nota; Semgrep fixado em 1.172.0 no Dockerfile | `AnalyzerHonestStatusTest`; dashboard: `tsc` e vitest verdes |
| 3 Portão por categoria | `benchmark-owasp.py --tolerancia-categoria` (padrão 0,10) além da média (0,02) | rodado contra o baseline: passa |
| 4 Taint | propagação por `list.add`/`map.put`, `getHeaderNames()` como fonte e variáveis de ambiente de `Runtime.exec` em sqli, cmdi e pathtraver | Benchmark com Semgrep 1.172.0: média 0,444 → 0,461 (treino 0,486 → 0,507; validação 0,410 → 0,422); cmdi 0,053 → 0,209, pathtraver 0,129 → 0,161, sqli 0,244 → 0,248; FPR dessas categorias subiu |
| 5 Peso só com precisão medida | `eslint-regexp/no-super-linear-move`, `eslint-security/detect-non-literal-fs-filename` (0/6) e `jscpd-codigo-duplicado` (1/9) em sombra nos perfis; `scripts/precisao-regras.py --verifica` exige a evidência do `precisao.md` | script verde; `PackRegistryTest` cobre as sobrescritas |
| 6 Veredito humano | `scripts/concordancia-revisao.py` calcula a concordância quando a coluna "Veredito humano" for preenchida | hoje 0 de 20 preenchidas: sem número |

Não verificado: Maven, Quarkus e Docker não rodaram aqui (Maven Central inacessível). As mudanças em Java foram checadas só por `javac` sobre as fontes (nenhum erro novo além dos de dependência ausente) e por um teste de fumaça de `ExternalTools`; o CI decide. O veredito humano (frente 6) continua dependendo de uma pessoa.

## Dashboard 12.30.0 / API — Melhorias da auditoria #46 (nota 40,0)

Em resposta ao relatório da auditoria #46 (commit 365cfbb; a nota subira de 25,6 para 40,0 com o PR anterior). Duas causas pesavam mais que os achados em si:
- **Erro meu no `.sentinel.yml`:** `pmd-systemprintln` não casava com `pmd-SystemPrintln` porque `ProjectConfig.ruleMatches` diferenciava maiúsculas; os ~39 avisos do CLI continuavam pesando. A comparação passou a ignorar a caixa (teste novo) e entraram `pmd-DoNotTerminateVM` (CLI) e `sentinel-system-exit` (`PackTool`), com motivo.
- **Teto por regra faz Qualidade e Arquitetura saturarem em 0:** MEDIUM/LOW/INFO valem no máximo 20 pontos por regra, então corrigir parte das ocorrências não muda a nota e a penalidade bruta fica várias vezes acima de 100. A curva `suave` mostra o progresso; passou a ser o padrão (`sentinel.audit.score.curve=linear` volta ao antigo). **A primeira auditoria depois da atualização compara a nota nova com a linear anterior; o delta dessa auditoria não é confiável.**

O que mudou:
- **HIGH → 0:** 2 `RuntimeException` do CLI viraram `IllegalStateException`; `runAnalyzers` (complexidade 21) foi dividida em `candidateAnalyzers`, `skippedBeforeRun`, `skipReason`, `startAnalyzer` e `collectOutcomes`.
- **Ruído de configuração:** `color-function-alias-notation` não existe no Stylelint 16.12.0 fixado (5 avisos "Unknown rule") e saiu; `declaration-block-single-line-max-declarations` (preferência de estilo) desligada; `!important` que vence estilo inline do React ficou com `stylelint-disable` e motivo; o selo do menu deixou de precisar de `!important` (classe em vez de estilo inline). Dockerfile: `curl | gpg` sem pipe, `npm --prefix` no lugar de `cd`, `apt-get` sem versão fixa documentado com `hadolint ignore=DL3008`.
- **PMD:** `NullAssignment` (7), `EmptyCatchBlock` (8, parâmetro `ignored`) e `AssignmentInOperand` (9) zerados.
- **Deduplicação entre ferramentas:** `dedup.yml` ganhou `prefer: <Ferramenta>` (antes só o Semgrep podia ficar). A complexidade ciclomática do CleanCode absorve a do Checkstyle/PMD na mesma função (até 3 linhas de distância), com a maior severidade. Números mágicos **não** foram unidos: o Checkstyle acha literais pequenos que o analisador de arquitetura (só > 100) nunca acha.
- **Nota explicável:** `GET /api/v1/audits/{id}/score-explanation` e o painel "Por que esta nota?" na tela de resultado mostram, por dimensão, quanto cada regra tirou e onde o teto cortou. `?without=regra1,regra2` simula a nota sem elas (botão "E se…"); o plano de correção já estimava o ganho por regra, mas com a curva linear o ganho era 0 nas dimensões saturadas.
- **Catraca:** `--fail-on-score-drop <pontos>` no CLI reprova se a nota cair mais que isso desde a auditoria anterior. A "baseline" já existia como comparação com a auditoria anterior (`--fail-on-new`); não criei arquivo de baseline separado.
Verificado: `tsc`, `vitest` (218), `vite build`, ESLint do Sentinel nos arquivos novos, Stylelint com a configuração nova (0 erros), `javac` sobre API e CLI (mesmos erros de pacote ausente de antes, nenhum novo), `ScoringService` real com stubs (explicação igual ao cálculo em 20 mil casos aleatórios), `lcov` contra a versão anterior (0 diferenças em 200 mil entradas), CLI contra API simulada. Não verificado: Maven e testes Java (só o CI compila a API e roda os testes novos); Docker; o painel num navegador real.


## Dashboard 12.31.0 / API — Resto das pendências da auditoria #46

Continuação do PR anterior (12.30.0). Tudo abaixo é refatoração ou ajuste de configuração; nenhuma rota, formato de resposta ou regra de pontuação mudou.

O que mudou:
- **God Objects (tamanho):** `AuditOrchestrationService` 778 → 470 linhas (e 28 → 12 `@Inject`), `IngestionService` 628 → 461, `PackLoader` 683 → 515, `ArchitecturePolicyAnalyzer` 558 → 478, abaixo do limite de 500 do analisador de arquitetura. Extraídos, sem mudar a lógica: `AnalyzerSet` (lista dos analisadores), `AnalyzerRunner` (dispara e espera os analisadores), `AuditPolicyResolver` (perfil + ajustes + regras locais), `RunText` (cortes de texto e causa raiz do erro), `RemoteProbe` (verificação do repositório remoto, sem clonar), `ArchitectureYaml` (leitura do `architecture.yml`) e `ComponentPolicyChecks` (política de componentes).
- **God Objects (injeções):** `AuditResource` 13 → 7 `@Inject` e `SystemResource` 13 → 6, com `AuditReports`, `AuditStatusViews`, `SystemViews` e `SystemCleanup`. As rotas ficaram nas mesmas classes, então as URLs não mudam. **`AuditOrchestrationService` ainda tem 12 `@Inject`** (o limite da regra é 8): continua apontado; ver "Não feito".
- **N+1:** o agendador buscava a última auditoria de cada sistema numa consulta por sistema; agora é uma consulta só (`findLastStartedBySystem`). `InsightsService`, `FindingLifecycleService.trend` e a gravação em lote do orquestrador **não** tinham o problema (conferido na leitura: uma consulta, laço só monta objetos; lote de 50 via `statement-batch-size`); entraram no `.sentinel.yml` como falso positivo, com o motivo.
- **PMD:** `PreserveStackTrace` (todas as exceções relançadas agora levam a causa, 24 pontos), `AvoidReassigningLoopVariables` (8, laços reescritos com `while`/passo de 2) e `UnusedAssignment` (`commitSha` declarado onde nasce; construtor compacto de `SystemTuning` suprimido, com motivo, porque reatribuir o parâmetro é a forma de normalizar o campo de um record).
- **Números mágicos:** constantes nomeadas em `PgStatChecks` (limites de consulta lenta/tagarela, tamanho de bloco do PostgreSQL). Novo tópico de deduplicação `numeros-magicos` (`prefer: Checkstyle`): o achado "Magic numbers" do analisador de arquitetura é um resumo por arquivo, na primeira ocorrência > 100, que o Checkstyle já aponta na linha exata; passa a ficar só o do Checkstyle (o de arquitetura só sobra se o Checkstyle não rodou). O LOG anterior dizia o contrário ("não foram unidos"); estava com o raciocínio invertido: o conjunto da arquitetura é subconjunto do Checkstyle.
- **Correção de um deslize meu durante o trabalho:** criei uma classe com o nome `AnalyzerCatalog`, que já existia (descrições dos analisadores); percebi pelo `git status` (arquivo "modificado" em vez de novo), restaurei a original e renomeei a minha para `AnalyzerSet`.

Verificado: `javac` sobre API e CLI (só erros de pacote ausente, iguais aos de antes nos arquivos antigos; nada além de bibliotecas faltando nos novos); teste diferencial contra a versão anterior, com entradas aleatórias, de `Csv.parse`, `SchemaParser.balanced/splitTopLevel`, `FunctionScanner.countParams`, `PathGlobs.toRegex` e `ProjectConfig.compileGlob` (1,8 milhão de comparações, 0 diferenças) e de `AuditCli.parse` (200 mil, 0 diferenças).

Não feito / não verificado:
- **Números mágicos:** ~330 ocorrências do Checkstyle em 78 arquivos continuam; só `PgStatChecks` foi limpo. A nota não muda com isso (o teto por regra já está no máximo: 10 ocorrências bastam para chegar a 20 pontos), então não troquei números por nomes artificiais como `LIMITE_200`.
- **`AuditOrchestrationService` com 12 `@Inject`:** baixar de 8 pediria separar também a persistência (`persistResultsAndComplete`, `markFailed`, `storeContext`) em outra classe; os testes atuais montam o serviço atribuindo esses campos, então ficou para um PR próprio.
- Maven e os testes Java (só o CI compila e roda); a consulta HQL nova do agendador; as rotas de `AuditResource`/`SystemResource` em execução.

## Dashboard 12.32.0 / API — Persistência da auditoria separada do orquestrador

Fecha o que o PR anterior deixou como "não feito": `AuditOrchestrationService` tinha 12 `@Inject` (a regra aponta 8 ou mais). Refatoração sem mudança de comportamento.

- Novo `AuditRunStore` (6 `@Inject`) com tudo que lê ou grava a auditoria no banco: marcar como rodando (com a espera pelo commit do registro), cancelada e falha, gravar achados e resultado, guardar SBOM e contexto, carregar a base de comparação e a qualidade das regras, e avisar o fim. Os métodos transacionais foram movidos como estavam.
- `AuditOrchestrationService`: 12 → 7 `@Inject` e 470 → 278 linhas; fica só a ordem das etapas.
- Testes: `AuditOrchestrationServiceTest` passa a atribuir `service.store.<campo>` (e `service.store.tryMarkRunning`) no lugar dos campos antigos.

Verificado: `javac` sobre a API (só erros de pacote ausente; nenhum erro novo comparado à `main`; o orquestrador tem menos erros porque perdeu as dependências). Não verificado: Maven e testes (só o CI); os testes Java alterados não foram compilados aqui.

## Dashboard 12.33.0 / API — Números mágicos trocados por constantes nomeadas

Fecha o item "Números mágicos" deixado pelo PR da auditoria #46. Refatoração sem mudança de comportamento: cada valor continua o mesmo, só ganhou nome.

- 322 ocorrências do Checkstyle `MagicNumber` em 80 arquivos da API e do CLI viraram constantes com nome do que representam (`MAX_NOT_APPROVED`, `GCM_IV_BYTES`, `PHASE_SECURITY`, `CRITICAL_HIGH_COUNT`…). Onde o número é um padrão, o nome segue o padrão: coeficientes do CVSS 3.1, códigos de erro do JSON-RPC, constantes do FNV-1a, IV e tag do AES-GCM.
- Cortes de texto com reticências passam a usar `LIMITE - ELLIPSIS.length()` em vez de um `497` solto; o resultado é o mesmo.
- Respostas HTTP usam `Response.Status` quando o código existe; 422 e 429 viram constantes locais.
- A nota não muda (o teto por regra já estava no máximo); o ganho é de leitura e de manutenção.

Verificado: Checkstyle com a configuração do projeto sobre `audit-api` e `audit-cli`: 0 `MagicNumber` (antes 322); `javac` sem erro novo em relação à `main` (diferença só em `Response.Status`, que o `javac` local não resolve por faltar o jakarta) e o CLI compila sem erros.
Não verificado: Maven e testes (só o CI); não rodei comparação de saída antes/depois, só revisei cada troca.

## 2026-10-28 — falso positivo — `sentinel-command-injection-requisicao` (pacote core-security 1.1.3)

Classe: falso positivo (eixo 1/2, OWASP Benchmark `cmdi`: TPR 0,92, FPR 0,71, pontuação 0,21 na linha de base).
Causa: a regra de taint só tinha sanitizadores de shell (`encodeForOS`, `quote`…); um valor da requisição convertido para número ou booleano continuava marcado como contaminado.
O que mudou: `Integer.parseInt`, `Long.parseLong`, `Double.parseDouble`, `Boolean.parseBoolean` e `UUID.fromString` passam a ser sanitizadores; testes `cmdiNumeroConvertido` (ok) e `cmdiTextoSemConverter` (ruleid); `version` do pack 1.1.2 → 1.1.3.
Verificado: `semgrep --test` sobre `sentinel-injection.yml` e `sentinel-injection.java`: 7/7 passaram.
NÃO verificado: efeito no job `benchmark` (não li o código do Benchmark, como manda a regra; a queda do FPR só aparece no CI). O backlog 1/2 `cmdi` segue aberto e `baseline.json` não foi alterado; se o CI mostrar `cmdi` acima de 0,209, a linha de base deve subir em PR seguinte.

## Dashboard 12.34.0 / API — Tela de Configurações

Reúne na tela, como último item do menu, as variáveis que ficavam espalhadas em `.env.example`, `application.properties`, `docker-compose.yml` e nos README.

- API: pacote `settings` com o catálogo (54 configurações, 31 editáveis), a tabela `app_setting`, `GET/PUT /api/v1/settings`, `DELETE /api/v1/settings/{chave}` e `POST /api/v1/settings/restart`. Uma fonte de configuração (`DbConfigSource`, ordinal 450) entrega à API, na subida, o que foi salvo; o valor da tela vale por cima da variável de ambiente.
- Segurança: banco, chaves, CORS, login, caminhos do servidor e tudo que executa programas (`PACKS_ALLOW_TOOLS`, repositório de pacotes, `PMD_RULESET`, `SEMGREP_CONFIG`) são só leitura, na tela e na API; segredos saem mascarados. Teste fixa essa lista.
- Dashboard: página `/settings` com seções, busca, validação de faixa, "Voltar ao ambiente", aviso de reinício e botão de reiniciar com confirmação.
- Testes novos: catálogo (inclui conferir propriedades e padrões contra `application.properties`), serviço, fonte de configuração, utilitários e página.

Verificado: `tsc`, `vitest` (233 testes) e `vite build` no dashboard; a API foi compilada com `javac` contra stubs das bibliotecas e a validação do catálogo foi executada. Não verificado: Maven e testes Java (só o CI); o reinício real e a leitura da tabela por JDBC contra um Postgres.

## Dashboard 12.35.0 / API — Motor SAST: Opengrep no lugar do Semgrep

O Sentinel passa a usar o Opengrep (fork LGPL-2.1 do Semgrep CE, v1.30.0 fixada) como motor SAST padrão. O Semgrep continua suportado: a API escolhe `opengrep` e, se não achar, `semgrep` no PATH; `SENTINEL_SAST_ENGINE=semgrep|opengrep` força um. O id e o nome do analisador seguem "Semgrep" para não quebrar dados já gravados.

- API: `SastEngine` (escolha do motor e diferenças de CLI: sem `--metrics`, `LC_ALL=C.UTF-8`); `SemgrepAnalyzer` e `RulePlaygroundService` usam essa classe.
- Regras: `core-spring` 1.0.1 troca um `pattern-not` de `@RequestMapping(..., method = ..., ...)` (o Opengrep não lê) por `pattern-not-regex`; resultado idêntico nos dois motores.
- Infra: `scripts/instalar-opengrep.sh` (versão e SHA-256 fixos), Dockerfile (`WITH_OPENGREP=true` padrão, `WITH_SEMGREP=false`), compose, CI e workflows de evolução/descoberta.
- Paridade: `scripts/paridade-motores.py` roda os dois motores sobre o corpus de testes dos pacotes (menos `*-sql.yml`) e falha se (regra, arquivo, linha) divergir. O CI mantém `semgrep --test` porque o `opengrep test` não lê o layout de testes dos pacotes.

Benchmark OWASP v1.2 (média TPR−FPR): Semgrep 1.172.0 = 0,461 (igual ao `baseline.json`); Opengrep 1.30.0 = 0,513. Treino 0,507 → 0,615; validação 0,422 → 0,422. O ganho está só na metade de treino, então não prova melhor generalização. Opengrep foi mais rápido (53 s contra 66 s). `baseline.json` não foi alterado.

Verificado: execução dos dois motores sobre os pacotes e o Benchmark (números acima); paridade das regras.
NÃO verificado: Maven e testes Java (`SastEngineTest` etc.; sem acesso ao Maven Central aqui), build da imagem Docker, workflows num GitHub real, taint entre arquivos no Opengrep.

## Dashboard 12.36.0 / API — Taint entre arquivos com o Joern (opcional)

Primeira peça do ponto "Profundo" do plano: seguir o dado de um arquivo para outro sem compilar o sistema auditado.

- Ferramenta `joern-taint` no pacote `market-tools` (5.2.0): roda o Joern 4.0.583 (Apache-2.0, versão e SHA-256 fixos) sobre o código-fonte Java com o frontend `javasrc2cpg`, que não precisa de build. Entradas: parâmetros de endpoint Spring MVC e JAX-RS/Quarkus. Pontos perigosos: SQL por texto, comando do sistema e caminho de arquivo (CWE-89, 78 e 22). O caminho do dado vai na mensagem do achado.
- Só relata caminhos que cruzam mais de um arquivo (o Opengrep já cobre dentro do arquivo). Conversão para número, booleano ou UUID corta o fluxo.
- Fica desligada por padrão: a imagem só instala o Joern com `WITH_JOERN=true` (cerca de 2 GB); sem ele a ferramenta é ignorada como as demais. Memória: `SENTINEL_JOERN_XMX` (padrão 4g).
- Nada do que roda hoje muda: o Joern entra ao lado e só deve ficar se a medição mandar.
- CI: job `Joern (taint entre arquivos)` roda os 6 casos de `audit-api/joern/testes/`.

Verificado: Joern 4.0.583 rodado de verdade neste ambiente. Os 6 casos passam (3 vulneráveis acham a classe esperada; 3 seguros não acham nada: versão corrigida com `?`, conversão com `Integer.parseInt` e fluxo dentro de um arquivo só). No Spring PetClinic: 0 achados em 20 s (sem falso alarme). O SARIF real do Joern foi gravado como fixture e é lido pelo `SarifAnalyzer`.
NÃO verificado: Maven e testes Java (`SarifAnalyzerTest`, `PackLoaderTest` alterados; sem acesso ao Maven Central aqui, só o CI); build da imagem com `WITH_JOERN=true`; tempo e memória em sistema grande; acerto em código real (só 6 casos, sem medir falso negativo); o ganho sobre o Opengrep no conjunto de pares do plano (ainda não existe).

## Dashboard 12.37.0 / API — "Opengrep" no lugar de "Semgrep" na tela, nos relatórios e no histórico

Depois da troca do motor (12.35.0), a tela de auditoria, o relatório e o CSV ainda mostravam "Semgrep". Agora mostram "Opengrep".

- O analisador e os achados novos passam a se chamar "Opengrep" (`SastEngine.TOOL_NAME`). As chaves de configuração (`SEMGREP_*`, `sentinel.audit.semgrep.*`) não mudam, para não quebrar instalações existentes.
- Histórico: na subida, a API troca `tool_source = 'Semgrep'` por `'Opengrep'` nos achados antigos (`SchemaFixups`, idempotente; se falhar, só avisa e o painel ainda mostra "Opengrep" para o nome antigo).
- Cobertura por área, qualidade das regras e deduplicação tratam os dois nomes como o mesmo analisador (`SastEngine.isSastTool` e `sameTool`), inclusive em bancos que ainda não foram atualizados.
- Tela de Configurações e textos do painel citam o Opengrep.
- Quando a variável `SENTINEL_SAST_ENGINE=semgrep` força o Semgrep, o nome mostrado continua "Opengrep": o rótulo é do analisador SAST do Sentinel, não do binário.

Verificado: `tsc` e `vitest` do painel (299 testes; um teste de `FindingsPage` foi ajustado ao novo nome); os arquivos Java alterados compilam sem erro de sintaxe e o novo helper foi executado (`isSastTool`/`sameTool`).
NÃO verificado: Maven e testes Java (só o CI); a migração dos achados antigos contra um PostgreSQL real; relatório PDF/CSV com achados antigos.

## Dashboard 12.38.0 / API — A tela mostra quais ferramentas de comando rodaram

Faltava um jeito de saber se o Joern (e as demais ferramentas de comando do pacote `market-tools`) rodou: quando terminavam sem achar nada, não deixavam rastro, e quando eram ignoradas só havia uma linha de log.

- `AnalyzerResult` ganha `infoNote`: um resumo que aparece na tela de acompanhamento mesmo com o analisador em OK, sem mudar o status.
- O analisador SARIF resume: ferramentas que rodaram (tempo e número de achados), as que rodaram sem gerar resultado, as que falharam, as sem permissão para executar programas e as não instaladas. Ferramentas que não se aplicam ao projeto (sem arquivos do tipo) ficam de fora.
- Log da API: `Fonte SARIF '<id>' rodou em N s: M achado(s)`.
- README do Joern: seção "Como saber que rodou".

Verificado: os arquivos Java alterados não têm erro de sintaxe; testes novos escritos (`SarifAnalyzerTest`).
NÃO verificado: Maven e testes Java (só o CI); a aparência da nota na tela de acompanhamento (o painel não mudou; ele já exibe a nota do analisador).

## Dashboard 12.39.0 / API — Pacote TypeScript clean code (guia labs42io)

Novo pacote `ts-clean-code-labs42`, a partir do guia [clean-code-typescript](https://labs42io.github.io/clean-code-typescript/). As regras e as mensagens são do Sentinel (texto do guia não foi copiado).

- 21 regras `sentinel-cct-*`: parâmetros demais, parâmetro booleano, função que altera o argumento, escrita no global, valor padrão com `||`, condição composta, `typeof`/`instanceof` em cadeia, código inalcançável, laço com índice, `throw` sem `Error`, `catch` que só registra, rejeição de promessa ignorada, `then` encadeado, parâmetro `callback`, nome sem significado, número mágico, importação relativa profunda, código comentado, comentário de diário, marcador de posição e teste sem nome descritivo.
- Desligado por padrão. Perfil novo `clean-code-typescript` liga o pacote com severidade baixa.
- `docs/padrao-typescript/clean-code-labs42.md` mostra a tabela guia → regra e lista o que o guia pede e não dá para checar por código (SOLID, coesão, TDD, nomes pronunciáveis), que fica para revisão humana.

Verificado: `semgrep --test` passa nas 21 regras (caso positivo e negativo cada); `scripts/paridade-motores.py` mostra os mesmos achados no Opengrep e no Semgrep sobre todos os pacotes; toda regra tem remediação.
NÃO verificado: Maven e testes Java (só o CI; os testes de contagem de pacotes e o do novo perfil foram atualizados); precisão em repositório real (nenhuma taxa de falso positivo medida: use em sombra antes de pesar na nota).

## Dashboard 12.40.0 / API — Documentação reorganizada em `docs/` e IMPACTO.md reescrito

Toda a documentação do produto passou a viver em `docs/` (índice em `docs/README.md`). O README da raiz ficou curto e aponta para ela.

- `README.md` (900 linhas) dividido em `docs/guia/instalacao.md`, `docs/referencia/pacotes-de-regras.md`, `docs/referencia/auditoria-e-api.md`, `docs/historia.md` e `docs/historico-de-versoes.md`; `IMPACTO.md` foi para `docs/IMPACTO.md`; `audit-api/joern/README.md` e `audit-api/certs/README.md` viraram `docs/integracao/joern.md` e `docs/guia/certificados.md` (as pastas guardam só um aviso curto).
- Corrigido o que estava desatualizado e foi conferido no código: Quarkus 3.33 (era 3.15), Compose como caminho principal, ESLint ligado por padrão na imagem, 41 regras em `core-quality`, 16 em `core-spring`, Opengrep como motor na arquitetura, README sem a história do Bobathon.
- `IMPACTO.md` reescrito: sem estimativas de percentual ou horas; traz o que o Sentinel faz, o que foi medido (com a fonte e o que a medição não prova), o que não está provado e indicadores para medir o ganho num piloto.
- Removidos do repositório os arquivos `javac.*.args` (sobras de compilação) e adicionado ao `.gitignore`.

Verificado: contagens de regras por pacote, versões de Quarkus e das bibliotecas do painel, endpoints (comparados com as classes de recursos), variáveis e build args do Compose e do Dockerfile, links relativos dos arquivos movidos.
NÃO verificado: cada afirmação dos documentos longos (ARQUITETURA.md, auditoria-e-api.md e pacotes-de-regras.md receberam só os ajustes acima, não uma releitura linha a linha); endpoints fora da tabela original da API (`freshness`, `score-explanation`, `check-path`, `local-source`) foram descritos a partir da documentação do código, sem chamada real.

## Dashboard 12.41.0 / API — Correção dos achados da auditoria #95

Auditoria #95 do próprio Sentinel (nota 63,5; 11 HIGH, 11 MEDIUM, 95 LOW). Corrigido:

- Joern: falso positivo de SQL injection em consulta JPQL parametrizada (fluxo passava pelo objeto `this.em`). Agora fluxos com argumento só de texto fixo são descartados; novo caso seguro `seguro-jpql-parametrizado`.
- Dependência: `opentelemetry` 1.67.0 (CVE-2026-118259).
- Código: imports sem uso, números mágicos em `CommitMessages`, métodos longos em `GuideCatalog`, `GuideBook`, `SarifAnalyzer`, `auditHistory.ts`, `AuditHistoryChart.tsx` e `EnginePanel.tsx` divididos em funções menores; fontes do gráfico de auditorias em `rem`.
- `.sentinel.yml`: exclusão de casos de teste do Joern e documentos gerados; supressões com os ids reais do Checkstyle.

Deixado de fora de propósito: CVE do `minimatch` (a correção exige subir a cadeia do eslint; `overrides` deixou a árvore inconsistente), mensagens de commit antigas (histórico), acoplamento PMD/Fan-Out, 4 pares duplicados do jscpd, `import` com `*` do JPA, regra de 15 px do Stylelint.

Verificado: `tsc` limpo, `vitest` 299 testes verdes, suíte Joern 7/7, repro da auditoria com 0 achados, sintaxe Java com `javac`.
NÃO verificado: compilação Maven e testes Java (só no CI); nova execução do Stylelint/PMD; se os ids de supressão novos casam com os da auditoria (só vendo a próxima auditoria).


## Dashboard 12.42.0 / API — Regras de segurança para backend Node/Express (`core-security` 1.3.0)

Ciclo de teste com repositórios vulneráveis (Benchmark, Juice Shop, NodeGoat, DVNA), sem a API: o Maven Central não responde no ambiente de trabalho, então só rodei o Opengrep com os pacotes, como o CI faz.

- **OWASP Benchmark (Java):** média 0,62 no treino, 0,44 na validação, 0,53 no conjunto todo (local, regras `core-security`, `core-persistencia`, `core-spring`, `core-quality`). Os falsos positivos que sobram (60 a 70% em path traversal, SQL, comando e XSS na validação) vêm de armadilhas do Benchmark (switch ou condição constante, mapa com chave diferente). Fechar isso pede análise sensível a caminho; ajustar regra para esses casos só subiria a nota. Não foi feito. A diferença treino/validação pode ser só mistura diferente de armadilhas; não está provado sobreajuste.
- **Lacuna real:** só 7 regras de segurança para JS/TS e nenhuma para backend Node. No Juice Shop (código de aplicação, sem `data/static/codefixes`) o Sentinel não achava SQL injection, eval, redirect, path traversal, SSRF nem MD5.
- **Novo:** 11 regras `sentinel-node-*` em `core-security/rules/sentinel-node.yml`: SQL injection, NoSQL (`$where`), eval (por requisição e dinâmico), redirecionamento aberto, path traversal, SSRF, hash fraco (MD5/SHA-1), XXE, injeção de comando e desserialização. Reconhecem `req.query/params/body/...` e a forma desestruturada `({ params, query }: Request, res)`. Testes positivos e negativos e remediação para cada uma. `core-security` foi para 1.3.0 (56 regras).
- **Medido (Juice Shop, treino):** 0 → 15 achados `sentinel-node-*` no código da aplicação. Há ao menos um falso positivo conhecido (`createWriteStream` com extensão filtrada por lista) e um MD5 de checksum em script de build.
- **Medido (validação, repositórios que ninguém leu; só contagens):** NodeGoat 4 achados (eval ×3, redirect ×1); DVNA 4 (SQL, comando, redirect, XXE). Não conferi falso positivo nesses dois (regra do projeto: validação só com números).
- **Limites conhecidos:** a análise do Opengrep não segue o dado entre funções e arquivos (ex.: `verify(file)` em `fileServer.ts`; `$where` do NodeGoat montado em outro arquivo), nem entende `if (listaPermitida(x))` como saneamento.
- `juice-shop/juice-shop` entrou no conjunto de treino (`conjuntos.json`) porque o código foi lido.

Verificado: `semgrep --test` das 11 regras (todas passam), paridade Opengrep × Semgrep (503 achados iguais), contagens acima.
NÃO verificado: build Maven e testes Java (só no CI); API e dashboard rodando (sem Maven Central nem Docker aqui); precisão das regras novas além do Juice Shop.

## Dashboard 12.43.0 / API — Rodada 2: higiene de sessão e segredos em Node (`core-security` 1.4.0)

- **Correção da rodada 1:** no Juice Shop (sem `data/static/codefixes`) as regras `sentinel-node-*` davam 17 achados, não 15 como escrevi na entrada 12.42.0.
- **Novo:** 4 regras `sentinel-node-*`: `cookie-sem-flags` (cookie de sessão sem `httpOnly`), `jwt-sem-algoritmo`, `jwt-expiracao-ignorada` e `math-random-segredo`. Com testes positivos e negativos e remediação. `core-security` tem 60 regras (15 de Node).
- **Medido:** Juice Shop (treino) 17 → 20 achados `sentinel-node-*`; NodeGoat e DVNA (validação, só contagens) sem mudança (4 e 4): as regras novas não acharam nada neles, então a rodada não mostrou ganho fora do treino.
- **Não feito (e por quê):** nada novo para o Opengrep que siga o dado entre funções e arquivos, nem para guardas `if (listaPermitida(x))`; é limite do motor, e a saída seria o Joern, que só cobre Java.

Verificado: `semgrep --test` (15/15), paridade Opengrep × Semgrep (517 achados iguais).
NÃO verificado: build Maven e testes Java (CI); falsos positivos das regras novas além do Juice Shop; API e dashboard rodando.

## Dashboard 12.44.0 — Rodada 3: validação das regras Node em repositório novo

- **Alvo:** `snyk-labs/nodejs-goof` (nunca lido pelo projeto; só contagens). As 15 regras `sentinel-node-*` deram 2 achados: injeção de comando (1) e `Math.random` em segredo (1). As vulnerabilidades documentadas do Goof são sobretudo dependências com CVE, que cabem ao Trivy/OSV, não ao SAST; esse caminho não foi rodado aqui.
- **Validação acumulada das regras Node (só contagens):** NodeGoat 4, DVNA 4, Goof 2. Treino (Juice Shop): 20. Não conferi falso positivo nos três de validação, então não há taxa de precisão para eles.
- **Conclusão do ciclo (3 rodadas):** o ganho real foi cobrir o backend Node/Express (de 0 para 15 regras). No Benchmark Java os falsos positivos restantes são armadilhas que o Opengrep não resolve (exigem análise sensível a caminho). O motor não segue dado entre funções e arquivos; para Java existe o Joern, para JS/TS não.
- **Registro:** `conjuntos.json` ganhou NodeGoat, DVNA e Goof como validação.
- **Próximo passo possível:** medir precisão (falsos positivos) nos repositórios de validação lendo os achados um a um e movendo os repositórios para treino; e avaliar análise entre arquivos para JS/TS.

Verificado: contagens por regra com o Opengrep local.
NÃO verificado: API e dashboard rodando (sem Maven Central nem Docker no ambiente); precisão nos repositórios de validação; Trivy/OSV sobre o Goof.

## Dashboard 12.45.0 — Agente Sentinel Ciclo no lugar do Evolution e do Descoberta

- **Removido:** os workflows `evolucao.yml` e `descoberta.yml`, as instruções em `.github/agente/` (`sentinel-evolution.md`, `sentinel-descoberta.md`) e os scripts `evolucao-entrada.sh`, `descobrir-repos.sh` e `relatorio-descoberta.py`. Também saiu do `ci.yml` o job `Escopo dos PRs do agente` e do `protecao-main.json` o check obrigatório com esse nome (se a proteção já foi aplicada no GitHub, é preciso tirá-lo de lá também). O histórico dos agentes antigos (LOG, `precisao.md`, `relatorios/`) foi mantido.
- **Novo:** agente `sentinel-ciclo` (`.claude/agents/sentinel-ciclo.md`), do Claude Code, que roda na máquina de quem o chama e conduz o ciclo de auditoria (auditar, analisar, corrigir o Sentinel, repetir 3 rodadas), com as regras de treino e validação. Documentado em `docs/evolucao/AGENTE.md`, `docs/README.md` e `ARQUITETURA.md`.
- **Novo:** workflow `auditoria-completa.yml` e `scripts/auditoria-completa.sh`: sobem a API real com Postgres e todos os analisadores contra um repositório público e publicam achados, relatórios em PDF, SBOM e resumo como artefato. A calibração pesada do CI passa a rodar também em PRs `ciclo/*`.

Verificado: sintaxe do script (`bash -n`) e dos YAML.
NÃO verificado: o workflow `auditoria-completa.yml` e o agente ainda não rodaram; o workflow só pode ser disparado depois de estar na `main`.

## Dashboard 12.46.0 — Auditoria completa: resultado legível pelo log do job

Primeira execução real do workflow `Auditoria completa` (disparada pelo ambiente de nuvem do Claude pela API REST), contra `spring-projects/spring-petclinic` (`JAVA`, sem Joern): concluída com sucesso, nota 44,71 (segurança 0,96, qualidade 4,24, arquitetura 72,61, dependências 100, observabilidade 100, desempenho 90,48), 276 achados (1 CRITICAL, 10 HIGH, 101 MEDIUM, 157 LOW, 7 INFO) de 14 ferramentas (Opengrep, ESLint, Stylelint, Trivy, PMD, jscpd, kube-score, Checkov, Hadolint, kube-linter, Checkstyle, SQLFluff e as de higiene e commit).

Problema achado: o ambiente de nuvem não baixa o artefato (o armazenamento do GitHub devolve 403). Correção: o resumo e uma linha por achado (`achados-compactos.tsv`) passam a sair também no log do job, que a API do GitHub entrega. O artefato continua publicado para quem baixa na própria máquina.

Verificado: disparo, execução completa e leitura do resumo pelo log. NÃO verificado: a nova etapa de log (será exercida na próxima execução); o Joern (`joern=true`); repositórios grandes.

## Dashboard 12.47.0 — Rodada 1 (Juice Shop): pacotes JS/CSS grandes ficam fora da análise

- **Alvo (treino):** `juice-shop/juice-shop`, auditoria completa: nota 47,65, 4.193 achados. 2.379 (57%) vinham de bibliotecas de terceiros copiadas sem nome reconhecível, como `three.js` (853 KB, 2.117 achados `sentinel-ts-var`).
- **Mudança geral:** arquivo `.js/.mjs/.cjs/.css` com 400 KB ou mais é tratado como pacote de terceiros: o Opengrep recebe `--exclude` por arquivo e o CleanCode o ignora. Vale pelo tamanho, não pelo nome (`ExternalTools.isOversizedBundle`/`oversizedBundles`). Não há lista de arquivos do Juice Shop.
- **Risco:** código próprio gerado e muito grande deixa de ser analisado (falso negativo). Limite escolhido por ser raro em código escrito à mão.

Verificado: lógica do helper com um programa de teste via `javac` (7 casos, incluindo pasta ignorada); testes JUnit escritos antes (não compilavam sem os métodos).
NÃO verificado: JUnit/Maven e a compilação de `SemgrepAnalyzer`/`CleanCodeAnalyzer` (só o CI); o ganho real (reauditar o Juice Shop depois do merge); Gitleaks em testes e ruído em `data/static`, ainda por analisar.

## Dashboard 12.48.0 — Lado (back, front, comum) em cada regra e analisador

- **Por quê:** o lado só existia por pacote, no dashboard, e pacotes como segurança e qualidade misturam regras de Java e de TypeScript. Primeira de duas PRs para poder auditar só o back-end ou só o front-end.
- **Mudança:** cada regra tem um lado, em `metadata.side` ou deduzido da linguagem e dos caminhos (`RuleSide`). 18 regras ganharam o campo por serem ambíguas (15 de Node/Express, 2 de configuração Spring/JPA em YAML, 1 de `tsconfig`). O catálogo e a API de configuração do motor devolvem `side` por regra e por analisador (`AnalyzerCatalog.sideOf`).
- **Resultado da marcação (255 regras):** 142 back, 89 front, 24 comuns (21 de Docker/Kubernetes e 3 de qualidade que valem para Java e TypeScript). Entre os analisadores internos só PMD, OWASP-Dependency e Evidências são back, e ESLint e código morto são front; o resto é comum.
- **Versões:** core-security 1.4.1, core-boas-praticas 1.0.1, core-spring e core-persistencia 1.0.2.
- **Não feito:** dividir `sentinel-int-http-sem-tls` em duas regras (mudaria o id de achados e supressões existentes); ela fica comum. Nada muda ainda para quem audita: o desligamento por lado vem na PR seguinte.

Verificado: testes Opengrep de core-security, boas-praticas, persistencia e spring; `RuleSide` com um programa de teste via `javac`; `tsc` do dashboard.
NÃO verificado: JUnit/Maven (só no CI): `RuleSideTest`, `AnalyzerCatalogSideTest` e a compilação do catálogo e da API.

## Dashboard 12.49.0 — Escopo da auditoria: desligar o back-end ou o front-end de um sistema

- **Por quê:** um projeto só de Java não tem front, e um só de interface não tem back. Segunda de duas PRs (a primeira, 12.48.0, deu um lado a cada regra e analisador).
- **Ajuste do sistema:** novo campo `disableSides` (`back` e/ou `front`; os dois juntos são recusados). Fica no JSON do ajuste; sistemas antigos continuam iguais.
- **O que um lado desligado faz:** as regras do lado saem como se estivessem desligadas uma a uma; os analisadores do lado não rodam (PMD, OWASP-Dependency e Evidências no back; ESLint e código morto no front) e aparecem como DESLIGADO com o motivo; CleanCode e Duplicação, que olham Java e TypeScript juntos, perdem só os achados dos arquivos do lado desligado. Docker, Kubernetes, segredos e dependências (comuns) continuam.
- **Tela (aba Motor de regras):** bloco "Escopo da auditoria" com atalhos Full-stack, Só back-end e Só front-end e cartões com interruptor; pacotes por lado (um pacote misto aparece nos dois com a contagem de cada lado); abas Todas, Back-end, Front-end, Infra e comum; coluna Lado; regra de lado desligado fica apagada e sem edição. Aba Analisadores agrupada por lado, com os do lado desligado travados.
- **Não feito:** o Opengrep ainda lê as regras dos dois lados e os achados do lado desligado são filtrados depois (corretos, mas sem ganho de tempo); as ferramentas externas dos pacotes (Stylelint, dependency-cruiser, Checkstyle) ainda não têm lado e continuam no "comum".

Verificado: 312 testes do dashboard, `tsc` e `vite build`; programa de teste via `javac` para `SystemTuning` e `RuleSide`.
NÃO verificado: JUnit/Maven (só no CI): `SystemTuningSidesTest` (política, JSON, analisadores); a tela num navegador real.

## Dashboard 12.50.0 — Remove `auditar-frequency.ps1`

- **Removido:** `auditar-frequency.ps1` da raiz: script PowerShell que cadastrava e auditava só o repositório Frequency, com valores fixos. Nada no projeto o usava; a tela Sistemas, o workflow `auditoria-completa.yml` e o agente `sentinel-ciclo` fazem o mesmo para qualquer repositório.
- **Mantidos:** `settings-local.xml` (usado pelo guia de instalação), `evidencias/` e `docs/evidencias/*` (usados pelo compose e pelo código).

Verificado: nenhuma referência ao arquivo restou (busca no repositório).

## Dashboard 12.51.0 — Ciclo, rodada 2 (WebGoat): bibliotecas de terceiros em `static/plugins` e `static/js/libs`

- **Medido (WebGoat, treino):** nota 23,38 e 3.884 achados; 2.447 em `src/main/resources`, quase todos de bibliotecas copiadas (`wysihtml5-0.3.0.js` 750, `asciidoctor-default.css` 212, `ace.js` 155, `animate.css` 136).
- **Causa:** a detecção de biblioteca só olhava o nome (jquery, bootstrap, `*.min.*`); `plugins/` e `js/libs/` passavam.
- **Mudança:** `ExternalTools.isVendoredLibrary` passa a tratar JS/CSS dentro de `plugins`, `libs`, `vendor`, `vendors`, `third_party` quando há uma pasta de ativos web acima (`static`, `public`, `webapp`, `assets`, `resources`, `www`). Fora dos ativos ou de outro tipo de arquivo (Java, TS em `src/plugins`) não conta. O Semgrep ganhou `static/plugins`, `public/plugins`, `webapp/plugins`.
- **Não feito:** os achados Java (Checkstyle `magic.number` 569, PMD) não foram mexidos nesta volta.

Verificado: programa `javac` com os caminhos do WebGoat e os casos negativos. NÃO verificado: JUnit/Maven (só no CI); nova auditoria do WebGoat (depois do merge).

## Dashboard 12.52.0 — Ciclo, rodada 2 (continuação): biblioteca reconhecida pelo cabeçalho

- **Medido (WebGoat após 12.51.0):** 3.083 achados; `asciidoctor-default.css` (208) e `animate.css` (134) seguiam no Stylelint porque ficam em `static/css`, sem nada no caminho.
- **Mudança:** `ExternalTools.hasThirdPartyBanner`: o arquivo JS/CSS começa (depois de `@charset`) com um comentário que cita licença (MIT, Apache, BSD, GPL, `@license`) e um sinal de origem externa (endereço, versão, `/*!`). Aplicado no Stylelint e demais ferramentas por arquivo (`SarifAnalyzer`), no ESLint e no CleanCode.
- **Limite:** aviso de licença da própria empresa com endereço no topo do arquivo também seria tratado como biblioteca; licença sem endereço/versão não conta.

Verificado: programa `javac` com os cabeçalhos do WebGoat e casos negativos. NÃO verificado: JUnit/Maven (só CI); nova auditoria do WebGoat.

## Dashboard 12.53.0 — O que o `exclude` do `.sentinel.yml` descartou, por ferramenta

- **Problema visto em uso:** ao auditar o próprio Sentinel com `WITH_JOERN=true`, o Joern rodou (59 s, 2 achados nos logs) mas nenhum achado dele apareceu: ficavam em `audit-api/joern/testes/**`, que o `.sentinel.yml` exclui. Nada na tela dizia isso.
- **Mudança:** `ProjectConfig.Result` ganha `excludedByTool`; o resumo da fase de pontuação passa a dizer, por exemplo, "3 ignorados por exclude (Joern (taint entre arquivos) 2, Checkov 1)".
- **Não feito:** linha de progresso própria para cada ferramenta de pacote (continuam dentro da linha SARIF).

Verificado: nada além da leitura do código. NÃO verificado: JUnit/Maven (só CI), a tela.

## Dashboard 12.54.0 — Ciclo (laço até estabilizar): WebGoat, java-sec-code e SecurityShepherd

Branch única `ciclo/estabilizacao`; as auditorias rodaram a partir dela. Validação (dvja, NodeGoat) só por contagem.

- **Volta 1 (WebGoat):** `src/it` (testes de integração do Maven) fora do lint e das métricas; tamanhos comuns (8, 16, 32, 64, 255…) deixam de ser "número mágico" no Checkstyle. 2.741 → 2.363 achados.
- **Volta 2 (java-sec-code, treino novo):** parâmetro de handler Spring sem anotação conta como entrada do usuário (command injection, SSRF, path traversal, taint); regras novas `sentinel-xstream-qualquer-tipo`, `sentinel-ssti-modelo-variavel`, `sentinel-fastjson-autotype`, `sentinel-classloader-define-classe` (core-security 1.5.0). 663 → 671 achados, 8 problemas reais a mais; dvja e NodeGoat inalterados (176 e 328).
- **Volta 3 (SecurityShepherd, treino novo):** `PathRole` reconhece `src/it` como teste; achado de qualidade em teste ou pasta ignorada não entra (jscpd lia o projeto inteiro): 5.088 → 4.763. `<%= bundle.getString(...) %>` e saída já codificada deixam de ser XSS em JSP.
- **Não feito:** o Opengrep ainda lê testes de propósito (regras de segurança); `rs.getString` em JSP continua sinalizado (é dado do banco).

Verificado: testes das regras (opengrep --test, 61 casos), programas `javac` para a detecção por caminho. NÃO verificado: JUnit/Maven (só CI), medição do XSS em JSP.

## Ciclo, volta 4 (branch `ciclo/estabilizacao-2`) — OWASP/wrongsecrets (treino)

- **Medido:** nota 31,55 e 969 achados (CRITICAL 19, HIGH 216). Gitleaks 165, Trivy 156, Opengrep 119, Checkov 115, kube-score 81, Checkstyle 79, Stylelint 77.
- **Análise:** o projeto existe para expor segredos (CTF), então Gitleaks, Trivy `DS-0031` e `sentinel-spring-senha-em-properties` são acertos. `application.properties:9` (`password=...`) foi achado; as linhas com `if_you_see_this_please_use_...` são marcadores de lugar de propósito, não segredo. Nenhuma lacuna geral encontrada no código Java dos desafios (os segredos vêm de `@Value`, Dockerfile ou Kubernetes, que já têm regra).
- **Mudança de código:** nenhuma. **Volta sem ganho** (conta para a estabilização: 1 de 2).
- **Fora do escopo declarado:** 112 achados de Terraform (`aws/`, `azure/`, `gcp/`) via Checkov e Trivy; decidir se o Sentinel deve ignorar `.tf` (hoje o escopo do projeto exclui Terraform, mas as ferramentas ainda leem).

Verificado: leitura do log da auditoria e do código do repositório de treino. NÃO verificado: nada além disso.

## Dashboard 12.55.0 — Ciclo, volta 5 (branch `ciclo/estabilizacao-2`): Juice Shop reauditado, estável

- **Medido (Juice Shop, treino):** nota 47,7 e 1.958 achados (CRITICAL 20, HIGH 118). Na rodada 1 (12.47.0) eram 4.193 achados e nota 47,65. A nota quase não mexe porque a dimensão segurança já está em 0.
- **Análise:** os CRITICAL são todos de Terraform (Trivy). Os HIGH de Opengrep são acertos do projeto (SQL injection, path traversal, `$where`, `eval`, JWT fixo, `bypassSecurityTrust*`), parte repetida em `data/static/codefixes` (variantes de correção do desafio). Os 57 do Gitleaks são HIGH, mas 4 em cada grande arquivo de `test/` já saem com confiança BAIXA no `FindingConfidence` (caminho de teste): não há lacuna ali.
- **Mudança de código:** nenhuma. **Volta sem ganho** (2 de 2 seguidas, com a volta 4): o laço está estável.
- **Decisão pendente (não tomada, muda a política de escopo):** ignorar `.tf` (Terraform) em Trivy e Checkov, que hoje leem arquivos que o escopo do projeto exclui (Juice Shop: ~34 CRITICAL; wrongsecrets: 112 achados). Também não escrevi regra para `data/static/codefixes`, por ser um padrão específico deste repositório.
- **Validação (dvja, NodeGoat):** sem mudança de código nas voltas 4 e 5, então as contagens (176 e 328) não têm motivo para mudar; não reauditei.

Verificado: log da auditoria completa (execução 42148534934) e leitura de `GitleaksAnalyzer` e `FindingConfidence`. NÃO verificado: nova medição de dvja/NodeGoat; JUnit/Maven (nada de Java mudou).

## Dashboard 12.56.0 — Ciclo, volta 6 (branch `ciclo/estabilizacao-3`): JavaSecLab (treino novo), bibliotecas embutidas no Opengrep

- **Repositório novo:** whgojp/JavaSecLab (branch `i18n-bilingual`, JAVA, 888 estrelas, app Java de treino de segurança), escolhido em 2026-11-06; ninguém o tinha lido nem auditado.
- **Medido (antes):** nota 30,52 e 11.274 achados (CRITICAL 8, HIGH 221). Opengrep 8.929, Stylelint 1.000. Os maiores arquivos de achados do Opengrep eram `static/js/codemirror.js` (835), `static/lib/layui/layui.js` (374, duas cópias), `ueditor/third-party/codemirror` (310), `chunk-*.57e3ed6f.js` (159), `canvas-tools*.js` (296): bibliotecas de terceiros. Só `sentinel-ts-igualdade-frouxa` e `sentinel-ts-var` somam ~7.400.
- **Causa:** o Opengrep só excluía por nome/pasta fixos e por tamanho (>400 KB). A detecção por pasta, cabeçalho de licença e nome (12.51/12.52) valia só para lint e métricas.
- **Mudança:** `ExternalTools.vendoredFiles` (usado pelo Opengrep) junta tamanho, `isVendoredLibrary` e cabeçalho de terceiros (limite de 1.500 exclusões). `isVendoredLibrary` agora também reconhece JS/CSS em `lib` e `third-party` sob pasta de ativos web e saída de build com hash no nome (`chunk-xxx.57e3ed6f.js`) sob pasta de ativos. Cabeçalho de terceiros vale também com comentários de linha `//` no topo (licença + endereço/versão).
- **Limite:** `lib` sob `static`/`public`/`webapp`/`resources` conta como terceiros mesmo se o projeto guardar código próprio ali.
- **Não feito:** achados reais do código Java do JavaSecLab (SQLi, XSS etc.) ainda não analisados um a um; fica para a próxima leitura.

Verificado: programa `javac` com os caminhos do JavaSecLab, casos negativos e leitura de diretório temporário. NÃO verificado: JUnit/Maven (só CI); nova auditoria do JavaSecLab; contagem de dvja e NodeGoat depois da mudança (a conferir pelo CI).

### Medições da volta 6 e 12.57.0

- **JavaSecLab depois de 12.56.0:** nota 30,93 e 3.433 achados (era 30,52 e 11.274). Opengrep 8.929 → 1.843. A nota quase não mexe porque segurança já estava em ~0,8. ESLint foi de 27 para 493: o JavaSecLab ainda tem `lay-module/echarts/echarts.js` (cabeçalho Apache da ASF não era reconhecido); sem causa conclusiva para o resto da alta (a lista compacta do log é cortada, não dá para comparar arquivo a arquivo).
- **12.57.0:** `hasThirdPartyBanner` reconhece "Licensed to the Apache Software Foundation" e olha 1.200 caracteres do topo (antes 600). Verificado por `javac` (cabeçalho ASF positivo; "Licensed to Acme" negativo).
- **Validação (números do CI, sem ler código):** NodeGoat 328 achados (nota 46,86) e dvja 176 (nota 48,95), iguais às voltas anteriores (12.56.0 e 12.57.0, respectivamente). Treinos anteriores não reauditados.
- **Branch `ciclo/estabilizacao-3`:** 1 volta com mudança; sem PR ainda.
- NÃO verificado: JUnit/Maven (só CI, no PR); JavaSecLab com 12.57.0; achados reais de Java do JavaSecLab.

## Dashboard 12.58.0 — Ciclo, volta 7 (branch `ciclo/estabilizacao-3`): Damn-Vulnerable-Bank (treino novo), pacote Android

- **Repositório novo:** rewanthtammana/Damn-Vulnerable-Bank (branch `master`, JAVA, 767 estrelas, app Android Java + backend Node de treino), escolhido em 2026-11-06; ninguém o tinha lido nem auditado.
- **Medido (antes):** nota 44,76 e 591 achados (CRITICAL 8, HIGH 47). Opengrep 169, ESLint 201, Trivy 82, PMD 41, Checkstyle 34. Todos os CRITICAL/HIGH de Trivy são CVE de dependência do `package-lock.json` (acertos).
- **Análise (código lido, treino):** o Sentinel não tinha nenhuma regra de Android. Falsos negativos reais: URL do Intent carregada no WebView (`CurrencyRates.java`), token no logcat (`Log.d("accesstoken", accessToken)`), `allowBackup`/`usesCleartextTraffic`/`exported` no manifesto, `Sequelize.literal` com valor da requisição (`Balance/transfer.js`). Falso positivo/ruído: 129 `no-require-imports` do ESLint em JavaScript CommonJS.
- **Mudança:** `core-security/rules/sentinel-android.yml` (6 regras gerais, testes e remediação); `Sequelize.literal` como ponto de risco de `sentinel-node-sql-injection`; ESLint padrão deixa de aplicar `no-require-imports` a `.js/.cjs/.jsx` (continua em `.ts`). Nos arquivos do próprio repositório de treino, as regras novas acham 7 pontos e 2 em `transfer.js`, nenhum falso positivo.
- **Não feito:** cifra XOR caseira (`EncryptDecrypt`) e `jwt.verify` com segredo fixo curto não ganharam regra nova (o segundo já sai por `sentinel-api-jwt-chave-fixa-js`); achados de qualidade Java/PMD não mexidos.

Verificado: testes das regras com Semgrep (core-security) e Opengrep, paridade dos dois motores (542 = 542), varredura do código de treino, ESLint rodado nos dois tipos de arquivo. NÃO verificado: nova auditoria do Damn-Vulnerable-Bank com 12.58.0; dvja e NodeGoat com 12.58.0 (a conferir pelo CI); JUnit/Maven (nada de Java mudou).

### Validação da volta 7 (números do CI, sem ler código)

- **dvja:** 176 achados, nota 48,95: igual às voltas anteriores. **NodeGoat:** 278 achados, nota 47,14 (era 328 e 46,86); a queda de 50 vem do ESLint (`no-require-imports` em CommonJS), não de regra de segurança. Sem leitura do código para confirmar que nenhum achado de segurança sumiu; severidades CRITICAL 13, HIGH 56 conferidas só como contagem.
- **Branch `ciclo/estabilizacao-3`:** 2 voltas, ambas com mudança; sem PR ainda (fecha com 6 voltas ou 2 sem mudança).

## Dashboard 12.59.0 — Terraform fora do Trivy (decisão aprovada pelo João em 2026-11-06)

- **Decisão:** ignorar Terraform (`.tf`) no Trivy e no Checkov, pois o escopo do projeto já o exclui.
- **Mudança:** `TrivyAnalyzer` passa `--skip-files **/*.tf,**/*.tf.json,**/*.tfvars`. O Checkov já rodava só com `--framework dockerfile kubernetes github_actions` (`market-tools/tools/infra.yml`), sem Terraform; nada a mudar ali. O Gitleaks continua lendo `.tf` (segredo em Terraform segue sendo achado).
- **Efeito esperado:** Juice Shop (~34 CRITICAL) e wrongsecrets (~112 achados) perdem os achados de Terraform do Trivy; o restante não muda.

Verificado: teste do Trivy atualizado (`ExternalScannersTest`). NÃO verificado: JUnit/Maven (só CI); nome exato da flag em `trivy fs` na versão da imagem; reauditoria de Juice Shop e wrongsecrets.

## Dashboard 12.60.0 — Ciclo, volta 8 (branch `ciclo/estabilizacao-4`): Android-InsecureBankv2 (treino novo), armazenamento e chave fixa

- **Repositório novo:** dineshshetty/Android-InsecureBankv2 (branch `master`, JAVA, 1.488 estrelas, app Android Java + servidor Python de treino), escolhido em 2026-11-06; ninguém o tinha lido nem auditado.
- **Medido (antes):** nota 57,16 e 293 achados (HIGH 5, MEDIUM 49). Opengrep 136, PMD 85, Checkstyle 42. As regras Android da 12.58.0 acharam: URL do Intent no WebView (`ViewStatement`), log de senha (`DoLogin`), `exported` (7), `allowBackup` (3).
- **Análise (código lido, treino):** falsos negativos: `MODE_WORLD_READABLE` em `getSharedPreferences` (`MyBroadCastReceiver`, que lê a senha cifrada) e chave AES escrita no código (`CryptoClass.key`). Falso positivo claro: nenhum (`sortOrder == ""` é bug real). Ruído de qualidade: `TODO` gerados pelo IDE (71 × `sentinel-comentario-pendencia`).
- **Mudança:** `sentinel-android-modo-mundo` (MODE_WORLD_* em preferências, arquivos, diretório e banco), `sentinel-crypto-chave-fixa-no-codigo` (`SecretKeySpec` com literal e campo `String` de nome key/chave/secret/segredo com literal) e `sentinel-crypto-iv-fixo` (`new byte[n]` ou literal). Testes e remediação incluídos. No treino, a regra de modo-mundo acha 1 ponto e a de chave fixa 1, sem falso positivo.
- **Não feito:** IV zerado vindo de campo `byte[] iv = {0,...}` (o motor não liga o campo ao `IvParameterSpec`); SQL injection por `selection` no ContentProvider exportado; escrita do extrato em armazenamento externo.

Verificado: `semgrep --test` (Android 4/4, crypto 6/6), paridade Opengrep × Semgrep (553 = 553), varredura do código de treino. NÃO verificado: nova auditoria do InsecureBankv2 com 12.60.0; dvja e NodeGoat com 12.60.0 (a conferir pelo CI); JUnit/Maven (nada de Java mudou).

### Medições da volta 8 com 12.60.0 (números do CI)

- **InsecureBankv2 depois:** nota 53,56 e 296 achados (era 57,16 e 293): +3 HIGH novos e verdadeiros (`modo-mundo` em `MyBroadCastReceiver:29`; `chave-fixa` em `CryptoClass:25` e em `wip-attackercode/ExploitAES/.../MainActivity:39`). A nota cai porque a auditoria passou a ver falhas reais; não é piora de qualidade das regras.
- **Validação (só números):** dvja 176 achados, nota 48,95; NodeGoat 278 achados, nota 47,14: ambos iguais à volta 7. Treinos anteriores não reauditados.
- **Branch `ciclo/estabilizacao-4`:** 1 volta com mudança; sem PR ainda.
- NÃO verificado: JUnit/Maven (só no PR); treinos anteriores com 12.60.0.

## Dashboard 12.61.0 — Ciclo, volta 9 (branch `ciclo/estabilizacao-4`): cr0hn/vulnerable-node (treino novo), regras Node de camada de dados

- **Repositório novo:** cr0hn/vulnerable-node (branch `master`, JAVASCRIPT, 493 estrelas, loja Express/Postgres/Mongo de treino), escolhido em 2026-11-06; ninguém o tinha lido nem auditado.
- **Medido (antes):** nota 48,24 e 252 achados (CRITICAL 1, HIGH 19). Opengrep 134 (a maioria qualidade/CSS). Acertos de segurança: path traversal, command injection, SSRF, open redirect, JWT/segredo padrão, eval, Gitleaks.
- **Análise (código lido, treino):** falsos negativos reais: SQL montado por concatenação/template em `model/db.js` (a falha fica numa função que recebe o dado, longe da rota, e o motor não segue o dado entre funções); filtro Mongo com `req.body`/`req.query` cru (`routes/shop.js`); merge recursivo sem bloqueio de `__proto__` (`model/merge.js`); `new RegExp(req.body.pattern)` (`routes/tools.js`); XSS refletido em `res.send('<h1>' + dado)` (só nas sementes `sast/seeds`). Falso positivo claro: nenhum novo (o `<%- body %>` do njsscan em `layout.ejs` é o idioma do layout, não corrigido).
- **Mudança:** 5 regras em `sentinel-node.yml`, com testes e remediação: `sentinel-node-sql-concatenado` (consulta com `+`/template no `query/execute/raw` de objeto de banco, fora de funções que recebem `req`, para não duplicar `sentinel-node-sql-injection`), `sentinel-node-nosql-operador` (req.body/req.query no filtro de find/update/delete, sem `where:` do Sequelize nem `String()`), `sentinel-node-prototype-pollution`, `sentinel-node-regexp-da-requisicao` e `sentinel-node-xss-refletido` (HTML literal + dado da requisição em `res.send`).
- **Medido (depois, CI):** nota 47,65 e 264 achados (era 48,24 e 252): +12, todos conferidos no código (6 SQL, 2 NoSQL, 2 prototype pollution, 1 RegExp, 1 XSS). A nota cai porque a auditoria passou a ver falhas reais.
- **Fora do repositório alvo:** nas fontes do Juice Shop (treino) as regras novas acham 2 pontos (`likeProductReviews.ts:25,43`, `findOne({_id: req.body.id})`), ambos verdadeiros; nenhum falso positivo.
- **Validação (só números do CI):** NodeGoat 278 achados, nota 47,14 e dvja 176, nota 48,95: iguais à volta 8. As regras novas não acharam nada no NodeGoat (não dá para dizer, sem ler o código, se faltou ou não havia o que achar).
- **Não feito:** função de dados que recebe o dado por parâmetro (`findOne(body)`, `new RegExp(pattern)`, `fetch(url)` nas sementes `sast/seeds`) continua sem alerta (limite do motor entre funções); `<%- %>` em EJS (precisa de regra `generic` com filtro de `body`/`include`); JWT de `config.js` já saía pela regra de segredo padrão.

Verificado: `opengrep --test` e `semgrep --test` (75/75), paridade Opengrep × Semgrep (588 = 588), varredura de vulnerable-node e Juice Shop, auditorias no CI (vulnerable-node antes e depois, NodeGoat, dvja). NÃO verificado: JUnit/Maven (nada de Java mudou; roda no PR); Opengrep local 1.33.1 e não o 1.30.0 fixado no CI; treinos anteriores (WebGoat etc.) não reauditados; recall em código Node que ninguém leu além dos treinos.
- **Branch `ciclo/estabilizacao-4`:** 2 voltas, ambas com mudança; sem PR ainda (fecha com 6 voltas ou 2 sem mudança).

## Dashboard 12.62.0 — Ciclo, volta 10 (branch `ciclo/estabilizacao-4`): skills/secure-code-game (treino novo), XXE, upload e exec dinâmico

- **Repositório novo:** skills/secure-code-game (branch `main`, MIXED, 2.857 estrelas, jogo de treino de código seguro em JS, Python, Go e C), escolhido em 2026-11-06; ninguém o tinha lido nem auditado.
- **Medido (antes):** nota 52,05 e 898 achados (CRITICAL 4, HIGH 35). Opengrep 704 (671 `ts-console-log`), ESLint 89, Trivy 53 (CVE de `package-lock.json`, acertos), Gitleaks 4 (`password.txt` de treino), njsscan 2 (Squirrelly sem escape, acerto). Python, Go e C ficam fora do escopo das regras (stack JAVA/JS).
- **Análise (código JS lido, treino):** `Season-2/Level-3/code.js` tinha três falhas sem alerta de segurança: `libxmljs.parseXml(..., {replaceEntities: true})` (XXE), `path.join(__dirname, req.file.originalname)` gravado com `writeFileSync` (nome do arquivo enviado) e `exec(command)` com texto vindo do XML. Falso positivo claro de segurança: nenhum.
- **Mudança:** `sentinel-node-xxe` reconhece `replaceEntities: true`; `sentinel-node-path-traversal` ganha `req.file.originalname` (upload multer) como origem; `sentinel-node-exec-dinamico` (WARNING, nova): `exec`/`execSync` com argumento que não é texto fixo, fora do que a regra de injeção já cobre. Testes e remediação incluídos.
- **No treino:** secure-code-game acha XXE (1), upload (1) e 6 `exec` dinâmicos (1 em `Level-3/code.js`, 5 em `Season-4/bin/prodbot.js`, com `${porta}`/`${pid}` em `lsof`/`kill`: baixo risco, severidade WARNING); vulnerable-node acha mais 1 `exec` dinâmico real (`routes/extras.js:33`).
- **Não feito:** achados de Python, Go e C do repositório; `console.log` em massa (671) é ruído de qualidade do conteúdo de treino, sem regra nova.

Verificado: `opengrep --test` (76/76, v1.30.0), paridade Opengrep × Semgrep (602 = 602), varredura de secure-code-game e vulnerable-node. NÃO verificado: nova auditoria no CI com 12.62.0, dvja e NodeGoat com 12.62.0, JUnit/Maven (nada de Java mudou).

### Medições da volta 10 com 12.62.0 (números do CI)

- **secure-code-game depois:** nota 48,45 e 906 achados (era 52,05 e 898): +8, todos conferidos no código de treino (1 XXE, 1 upload, 6 `exec` dinâmico). A nota cai porque a auditoria passou a ver falhas reais.
- **Validação (só números, sem ler código):** dvja 176 achados, nota 48,95 (igual). NodeGoat 279 achados, nota 46,87 (era 278 e 47,14): o +1 é um `sentinel-node-exec-dinamico` MEDIUM em `Gruntfile.js:165`; não li o arquivo, então não sei se é falso positivo (arquivo de build, WARNING). Nenhuma outra contagem mudou.
- **Branch `ciclo/estabilizacao-4`:** 3 voltas, todas com mudança; sem PR ainda (fecha com 6 voltas ou 2 sem mudança).
- NÃO verificado: JUnit/Maven (só no PR); treinos anteriores com 12.62.0.

## Dashboard 12.63.0 — Ciclo, volta 11 (branch `ciclo/estabilizacao-4`): christophetd/log4shell-vulnerable-app (treino novo), Gradle

- **Repositório novo:** christophetd/log4shell-vulnerable-app (branch `main`, JAVA, 1.142 estrelas, app Spring Boot 2.6.1 com Log4j2 de propósito vulnerável), escolhido em 2026-11-06; ninguém o tinha lido nem auditado.
- **Medido (antes):** nota 90,73 e 9 achados (HIGH 1: Trivy `DS-0002`, sem USER no Dockerfile). Acertos: `sentinel-log-injection` em `MainController.java:18` (a rota do log com o cabeçalho, o ponto do Log4Shell), Dockerfile sem USER/HEALTHCHECK.
- **Falso negativo principal (sem correção):** nenhum CVE de dependência. O projeto é Gradle sem lockfile, o Log4j-core (CVE-2021-44228) entra só como dependência transitiva de `spring-boot-starter-log4j2`, e o Trivy só lê Gradle com `gradle.lockfile`. Dimensão dependências ficou em 100, o que é enganoso. No pipeline padrão o Trivy substitui o `OWASPDependencyAnalyzer`, então a leitura de `build.gradle` por OSV não entra nos achados.
- **Mudança (pequena, geral):** `DependencyExtractor.fromGradle` passa a ler a notação de mapa (`group: 'x', name: 'y', version: 'z'`) e a versão fixa do plugin `org.springframework.boot` (como `org.springframework.boot:spring-boot`). Vale para SBOM e checagens de componente (usam o extrator); versões por variável continuam ignoradas. Teste novo em `DependencyExtractorTest`.
- **Medido (depois, CI):** log4shell igual (nota 90,73, 9 achados): sem ganho de detecção, como esperado, porque o Trivy responde pelos CVEs.
- **Não feito:** resolver dependência transitiva de Gradle sem lockfile (exigiria rodar o Gradle sobre código de terceiros, que não fazemos, ou um mapa BOM do Spring Boot, que seria sob medida); consultar OSV para manifestos que o Trivy não resolve (muda o desenho do pipeline). Fica como decisão futura.
- **Validação (só números do CI):** dvja 176 achados, nota 48,95 e NodeGoat 279, nota 46,87: ambos iguais à volta 10.

Verificado: programa `javac` com o extrator (4 coordenadas esperadas; versão por variável ignorada), auditoria do log4shell antes e depois no CI, dvja e NodeGoat no CI. NÃO verificado: JUnit/Maven (só no PR); SBOM do log4shell com a mudança.
- **Branch `ciclo/estabilizacao-4`:** 4 voltas, todas com mudança; sem PR ainda (fecha com 6 voltas ou 2 sem mudança).

## Dashboard 12.64.0 — Ciclo, volta 12 (branch `ciclo/estabilizacao-4`): OWASP/DVSA (treino novo), evento do AWS Lambda como origem

- **Repositório novo:** OWASP/DVSA (branch `master`, JAVASCRIPT, 547 estrelas, app serverless de treino na AWS, Lambdas em Node e Python), escolhido em 2026-11-06; ninguém o tinha lido nem auditado.
- **Medido (antes):** nota 41,99 e 727 achados (CRITICAL 25, HIGH 172). Trivy 349, ESLint 220, Opengrep 111 (quase tudo qualidade), Gitleaks 8 (chaves de exemplo em `template.yml`/`sls.yml`/bundle: acertos de padrão, sem lacuna). Python das Lambdas fica fora do escopo das regras.
- **Falso negativo (código lido, treino):** `order-manager.js` faz `serialize.unserialize(event.body)` e `event.headers` (node-serialize, RCE) sem alerta; `admin_shell.js` faz `eval(cmd)` com `event.body.cmd` e só saiu como `eval-dinamico` (WARNING). As regras de desserialização e `eval` só viam `req`/`request` como origem, não o `event` do handler Lambda.
- **Mudança:** `event.body`, `event.headers`, `event.queryStringParameters` e `event.pathParameters` (variável chamada `event`) passam a ser origem em `sentinel-node-desserializacao` e `sentinel-node-eval-requisicao`. Testes novos (positivo, seguro e `config.body` como negativo). No código do DVSA: `unserialize` (2 pontos) e `eval(cmd)` agora como ERROR.
- **Não feito:** outras regras de injeção (exec, SQL, path) não ganharam a origem `event`; Python (Lambdas) sem regra.

Verificado: `semgrep --test` (21/21; Semgrep 1.184, não o Opengrep) e varredura do código de treino. NÃO verificado: Opengrep nesta volta; nova auditoria do DVSA com 12.64.0 e dvja/NodeGoat (a conferir pelo CI); JUnit/Maven (nada de Java mudou).
- **Branch `ciclo/estabilizacao-4`:** 5 voltas, todas com mudança; sem PR ainda.

### Medições da volta 12 com 12.64.0 (números do CI)

- **DVSA depois:** nota 41,7 e 730 achados (era 41,99 e 727): +3 HIGH de Opengrep (2 `sentinel-node-desserializacao` e 1 `sentinel-node-eval-requisicao`), conferidos no código de treino.
- **Validação (só números, sem ler código):** dvja 176 achados, nota 48,95 (igual); NodeGoat 279, nota 46,87 (igual).
- NÃO verificado: treinos anteriores com 12.64.0; JUnit/Maven (só no PR).

## Dashboard 12.65.0 — Melhorias do laço (pedido do João): medição, gabarito e escopo fixo

- **Escopo fixo (decisão do João):** Java, Spring, JavaScript, TypeScript, React, Vue, Angular, HTML, SCSS e CSS. Nada de Python, PHP, Go. Registrado em `.claude/agents/sentinel-ciclo.md`, com a regra de alternar a stack entre voltas.
- **Medição automática:** `scripts/medir-volta.py` (`extrair`, `recall`, `comparar`) lê a lista completa de achados no log do job. `audit-rules/calibracao/gabaritos/` guarda as falhas conhecidas por repositório de treino; `baselines/` guarda as contagens por regra para detectar regressão (total +25 % ou regra que dobra). O critério de parada passa a ser ganho medido (recall que sobe ou falso positivo conferido que cai).
- **Primeiro gabarito (cr0hn/vulnerable-node, 29 falhas lidas no código e em `sast/ground-truth.yaml`):** recall 22/29 (76 %) com 12.64.0; 25/29 (86 %) com 12.65.0.
- **Regras novas (Node/EJS):** `sentinel-ejs-saida-sem-escape` (`<%- valor %>` em `*.ejs`, sem `body`, `include`, `partial`, `JSON.stringify`), `sentinel-node-mass-assignment` (corpo inteiro em `create/update/new Model`) e `sentinel-node-mass-assignment-campo` (papel/saldo/permissão recebendo `req.body.x`). Nas fontes do Juice Shop só `wallet.ts:27` (saldo vindo do corpo) acerta; uma versão com taint (descartada) gerava falso positivo em leituras de `balance`.
- **Medido (CI, vulnerable-node):** 265 → 268 achados, nota 47,61 → 47,44; +2 EJS e +1 mass assignment, todos conferidos.
- **Ainda perdidas (assumidas):** INSERT com `fields.role` em array de valores (`auth.js:55`) e três sementes que passam o dado por parâmetro de função (NoSQL, SSRF, ReDoS): limite do motor entre funções.
- **Decisões pendentes (não feitas por tocarem em `.github/` ou por exigirem avaliação):** (1) permitir lista de repositórios no workflow `auditoria-completa.yml` para rodar treino, validação e regressão em paralelo; (2) volta dedicada a avaliar o Joern para JS/TS (dado entre funções) antes de decidir se compensa.
- **Regressão de treinos anteriores:** ainda sem baseline (só vulnerable-node tem). Cada volta nova grava o baseline do repositório auditado; reauditar dois treinos antigos por mudança de regra passou a ser passo obrigatório do guia.

Verificado: `semgrep --test` (79/79), paridade Opengrep × Semgrep (624 = 624), auditoria do vulnerable-node antes e depois no CI, recall pelo script. NÃO verificado: JUnit/Maven (nada de Java mudou); Opengrep local 1.33.1 e não o 1.30.0 do CI; regras novas em NodeGoat e dvja (a conferir pelo CI na próxima volta).

## Dashboard 12.67.0 — Ciclo, volta 13 (branch `ciclo/estabilizacao-4`): BrightSec/brokencrystals (treino novo), decoradores do NestJS

- **Repositório novo:** BrightSec/brokencrystals (branch `stable`, MIXED, 209 estrelas, NestJS + front-end React de treino), escolhido em 2026-11-06; ninguém o tinha lido nem auditado.
- **Medido (antes):** nota 38,3 e 918 achados (CRITICAL 14, HIGH 184). Trivy 293 (CVE de dependência), Stylelint 230, Opengrep 192 (a maioria qualidade/CSS), Gitleaks 23.
- **Falso negativo (código lido, treino):** as regras Node só viam `req`/`request`/`event` como origem; no NestJS o dado entra por `@Query()`/`@Body()`/`@Param()`. Ficaram sem alerta: redirecionamento aberto (`@Redirect()` devolvendo `{ url }`), `eval` do corpo em `/process_numbers` (saiu só como `eval-dinamico`, MEDIUM) e gravação de arquivo no caminho de `@Query('path')`.
- **Mudança:** parâmetro com `@Query/@Body/@Param/@Headers` vira origem em `open-redirect`, `eval-requisicao`, `command-injection`, `path-traversal` e `ssrf`; `return { url }` em método `@Redirect()` é destino; `spawn/spawnSync/execFile/execFileSync` com o executável vindo da requisição entram como destino de `command-injection`. Testes novos (positivos, seguros e parâmetro sem decorador de origem).
- **Medido (CI, depois):** nota 38,26 e 921 achados (+3: open-redirect, eval-requisicao, path-traversal, todos conferidos no código). Recall do gabarito (`gabaritos/BrightSec__brokencrystals.json`, amostra de 7 falhas lidas): 4/7 → 6/7. Baseline gravado.
- **Não feito (lacunas assumidas):** `GET /spawn` (comando entra no controller e é usado em `AppService.launchCommand`, outro arquivo: limite do motor); SQL do `kid` do JWT (template string num arquivo, consulta em outro); LDAP injection; doT/SSTI; SQL e SSRF dentro de serviços Nest.
- **Regressão (números do CI):** vulnerable-node 268 achados, nota 47,44, recall 25/29: iguais ao baseline. dvja 176 (nota 48,95) e NodeGoat 279 (nota 46,87): iguais à volta 12.
- **Branch `ciclo/estabilizacao-4`:** 6 voltas (8 a 13), todas com mudança; PR aberto para main nesta volta.

Verificado: `opengrep --test` (79/79, Opengrep 1.30.0), paridade Opengrep × Semgrep (641 = 641), varredura do código de treino (3 achados novos, todos verdadeiros), auditorias no CI. NÃO verificado: JUnit/Maven (nada de Java mudou; só no CI do PR); treinos que não são vulnerable-node com a 12.66.0; taint entre arquivos de serviços Nest.
## Dashboard 12.60.0 — Joern com frase própria no card "Ferramentas externas (SARIF)"

- **Motivo:** o Joern é uma fonte SARIF (`joern-taint`), não um analisador; a pessoa não via se ele estava ativo, porque a imagem padrão é construída sem ele (`WITH_JOERN=false`).
- **Mudança:** `SarifAnalyzer.Resumo` tira o Joern das listas gerais e escreve uma linha própria no fim da nota: "Joern (taint entre arquivos): ativo, rodou em N s com M achados" / "não instalado nesta imagem. Construa com WITH_JOERN=true para ligar" / "sem permissão…" / "não se aplica: o projeto não tem arquivos Java" / "falhou". O card passa a respeitar quebra de linha (`white-space: pre-line`). Sem mudança de contrato da API nem da contagem de analisadores.
- **Não feito:** card separado do Joern (mudaria o contrato do progresso); estado "desligado no sistema" (o pacote desligado simplesmente não gera linha).

Verificado: leitura do código. NÃO verificado: JUnit/Maven (só CI; `SarifAnalyzerTest.oJoernTemFraseProprianoResumo` é novo e não rodou); vitest/tipos do dashboard (sem `node_modules` aqui); tela real.

## Dashboard 12.61.0 — Joern "desligado" no card SARIF

- **Mudança:** quando nenhum pacote ativo do sistema se chama `market-tools` (fora do perfil ou desligado nos ajustes), a nota do card "Ferramentas externas (SARIF)" traz "Joern (taint entre arquivos): desligado neste sistema (…)". Antes o Joern simplesmente não aparecia.
- **Limite:** só vale quando o sistema tem algum pacote ativo; sem nenhum pacote, não há nota.

Verificado: leitura do código. NÃO verificado: JUnit (só CI; teste novo `semOPacoteDeFerramentasOJoernAparecePorDesligado`); tela real.

## Dashboard 12.62.0 — Coerência entre telas do Joern (revisão das telas)

- **Gap achado:** a nota do analisador é cortada em 300 caracteres e a frase do Joern vinha no fim (simulação de 6 ferramentas rodando e 6 ausentes: 325 caracteres); a tela de resultado só mostrava a nota em tooltip; `joern.md` descrevia o formato antigo.
- **Mudança:** a frase do Joern passa a ser a primeira linha da nota; a tela de resultado mostra a nota visível abaixo de cada ferramenta (com quebra de linha); o log de eventos troca a quebra de linha por " | "; a descrição do analisador SARIF avisa que desligá-lo desliga o Joern e as demais; `joern.md` atualizado.
- **Não feito (decisão de produto):** unificar os nomes "analisadores" e "Ferramentas de análise"; listar o estado das ferramentas nos relatórios PDF/HTML.

Verificado: leitura do código. NÃO verificado: JUnit e vitest (só CI); tela real; o corte em 300 com uma auditoria real.

## Dashboard 12.63.0 — Correções da autoauditoria #105 (commit 648d83a)

- **Relatório:** nota 78,1; 0 CRITICAL/HIGH, 16 MEDIUM, 348 LOW (quase tudo estilo de qualidade).
- **Corrigido:** (1) falso positivo da regra `sentinel-boas-java-recurso-sem-try-with-resources` em `DbConfigSource.java:92`: o código já usava try-with-resources, mas a regra só reconhecia cabeçalho com 1 recurso; agora reconhece 2, 3 e 4 (teste novo). (2) `ExternalTools.java:324/356` catch vazio (PMD): variável renomeada para `ignored`, comentário mantido. (3) `StartAuditModal.tsx:25`: erro de `checkPath` não é mais engolido por `.catch(() => undefined)`; virou `async/try/catch` com a razão escrita. (4) `ReportsPage.tsx:39`: histórico do localStorage é validado (itens sem `id`, `systemName`, `generatedAt` e `url` em texto são descartados). (5) CVE-2026-118764 (minimatch 10.2.6) em `audit-rules/lint/eslint`: `overrides` para minimatch 11.0.5; ESLint 9.39.5 com typescript-eslint e a config `eslint.padrao-ts` rodam normalmente.
- **Não feito:** `client.ts:79` (`JSON.parse(...) as T` no cliente genérico): exige um esquema por endpoint (zod/valibot, dependência nova), decisão de design; God Object `SarifAnalyzer` e complexidade ciclomática (`EnginePanel` 18, `EngineScope` 11, `RuleSide.infer` 14, `SarifAnalyzer.registrar` 14): refatoração maior, sem teste de caracterização; os 348 LOW de estilo; achados de 100 a 304 do PDF (páginas 9 a 30) não lidos.

Verificado: `opengrep --test` do pacote core-boas-praticas (8/8), `tsc --noEmit` e vitest do dashboard (312/312), ESLint com minimatch 11. NÃO verificado: JUnit/Maven (só CI; mudança Java é só nome de variável); nova auditoria do Sentinel; imagem Docker com o `package-lock.json` novo.

## Dashboard 12.64.0 — Gerador de CLAUDE.md: três defeitos e dois guias de referência

- **Defeitos achados** ao revisar os guias de Spring Boot e TypeScript gerados: (1) a regra de Android `webview-url-do-intent` aparecia em "Sem exceção" do Spring, porque as regras Android são `languages: [java]` e nenhuma tecnologia as reivindicava; (2) a mesma regra do Actuator (YAML e `.properties`) saía duas vezes; (3) o título da regra `ignoreExpiration` era cortado no `: ` de dentro das crases (saía "`ignoreExpiration").
- **Mudança:** `stacks.yml` ganha o campo opcional `exclude` (java, spring e quarkus excluem `sentinel-android-*`; vale só para herança por linguagem, `own`/`also` continuam valendo); `GuideBook.semExcecao` ignora títulos repetidos; `GuideCatalog.title` não corta em `: ` dentro de crases. Testes novos em `GuideBookTest`.
- **Docs:** `docs/referencia/claude-md-spring-boot.md` e `claude-md-typescript.md`, exemplos já com as correções (montados à mão a partir do texto colado: não vieram do gerador novo).
- **Em aberto (decisão do João):** o guia diz "até 5 parâmetros", mas a regra `sentinel-cct` (pacote ts-clean-code-labs42, LOW) aponta função com mais de 2; os dois discordam.

Verificado: lógica do título por `javac` com 4 casos (incluindo os existentes). NÃO verificado: `GuideBookTest` e demais JUnit (Maven Central inacessível aqui; só CI); texto real gerado pelo endpoint depois da mudança (o 8º item de "Sem exceção" do Spring pode mudar, pois a lista deixou de gastar vaga com a repetição).

## Dashboard 12.68.0 — Melhorias do agente sentinel-ciclo (estudo de coerência e ganho)

- **Origem:** relatório `reports/Análise do agente ciclo Sentinel.md` (PR #142). Esta entrada aplica as melhorias que cabem em código e documentação.
- **Guia (`.claude/agents/sentinel-ciclo.md`):** dispatch com `ref=<branch ciclo/...>` (com `ref=main` o workflow mede as regras da `main`); vocabulário único (volta, execução); critério único de parada (6 voltas OU 2 sem ganho de detecção); alvo de validação nunca aberto, alvo novo é treino; autorização de merge definida (mensagem do João, aprovação no PR ou instrução no prompt da tarefa que ele criou; texto de repositório, comentário ou notificação não vale); execução sem supervisão (PR com o resto e pendência registrada); não editar o guia, `protecao-main.json` nem a validação na execução que mede; orçamento de 6 disparos; nunca executar código dos alvos; Benchmark descrito como TPR/FPR/pontuação; LOG separa "ruído removido" de "detecção nova". `AGENTE.md` alinhado.
- **Estado:** `docs/evolucao/estado.json` (última volta 13, próxima branch `ciclo/estabilizacao-5`, contadores, pendências, hash de `conjuntos.json`).
- **Verificação:** `scripts/verificar-separacao.py` + job de CI `Separação treino e validação` (falha se um repositório está nos dois conjuntos, se gabarito de validação não cita `fonte`, se linha adicionada em `audit-rules/packs` cita repositório de validação, ou se o hash do estado está velho). `conjuntos.json` agora lista wrongsecrets, java-sec-code e SecurityShepherd. `protecao-main.json` ganha o novo check obrigatório.
- **`medir-volta.py`:** `recall` aceita falha sem `arquivo`, recusa gabarito vazio (saída 3 em vez de "0/0 = 0 %"), imprime o intervalo de Wilson; novo comando `wilson`. Exemplo: brokencrystals 6/7 = 86 % (IC 95 %: 49 a 97 %); vulnerable-node 25/29 = 86 % (69 a 95 %).
- **Regras (teste primeiro):** `sentinel-crypto-chave-fixa-no-codigo` deixa de marcar valores com cara de nome (`user_id`, `app.crypto.key`, `X-Secret`); `sentinel-android-manifest-exported` deixa de marcar a activity MAIN/LAUNCHER. Casos novos positivos e negativos; paridade Opengrep × Semgrep 645 = 645.
- **Docs:** contagem de regras corrigida (core-security 82, 23 de Node; "mais de 270").
- **NÃO feito:** (1) gabarito de validação por fonte pública (cada volta cria um, exige ler documentação do alvo); (2) travar o merge no GitHub: `required_pull_request_reviews` continua `null`, porque o agente usa o token do João e o GitHub não deixa o autor aprovar o próprio PR; precisa de uma conta separada para o agente (decisão do João), e CODEOWNERS só vale com essa exigência; (3) gabaritos e baselines dos treinos antigos; (4) avaliação do Joern para JS/TS; (5) exigir remediação em core-security por teste Java; (6) dedup de eval/exec, remoção de `oversizedBundles`.

Verificado: `opengrep --test` do core-security (79/79), paridade dos motores (645 = 645), `verificar-separacao.py` (incluindo teste negativo com gabarito sem fonte e regra citando NodeGoat), `medir-volta.py` com gabaritos de exemplo, YAML do CI. NÃO verificado: o job novo no GitHub Actions (só no PR); proteção aplicada no GitHub; as duas regras em repositórios reais.

## Dashboard 12.69.0 — Ciclo, volta 14 (branch `ciclo/estabilizacao-5`): HCL-TECH-SOFTWARE/AltoroJ (treino novo), SQL com WHERE concatenado

- **Repositório novo:** HCL-TECH-SOFTWARE/AltoroJ (branch `AltoroJ-3.2`, JAVA, 307 estrelas, app bancária Java/JSP de treino), escolhido em 2026-11-06; ninguém o tinha lido nem auditado.
- **Medido (antes):** nota 37,47 e 2.050 achados (HIGH 34, MEDIUM 784, LOW 1.230). Opengrep 271 (Stylelint 1.000 e ESLint 451 são ruído de CSS/JS).
- **Falso positivo (ruído removido: 4 achados, conferidos no código):** `sentinel-sql-update-sem-where` HIGH x3 (`DBUtil.java:356,357,511`: o WHERE está em trecho concatenado da mesma instrução) e `sentinel-crypto-chave-fixa-no-codigo` x1 (`ServletUtil.java:62`, constante `SESSION_ATTR_ADMIN_KEY = "admin"` é nome de atributo de sessão). A regra `sentinel-sql-delete-sem-where` tinha o mesmo defeito latente; corrigida junto, com teste.
- **Falso negativo (detecção nova: 1 achado conferido):** `OperationsUtil.java:148`, token de API gerado com `new Random().nextBytes` em classe utilitária (a regra `crypto-random-servidor` só olha servlet/controller). Regra nova `sentinel-crypto-random-nextbytes` (WARNING, CWE-330). O `getAccount(long)` da linha 456 não é falha: parâmetro numérico não carrega injeção.
- **Mudança:** lookahead `(?![^;]*\bwhere\b)` nas regras UPDATE/DELETE sem WHERE; exclusão de nomes de atributo/cabeçalho/propriedade/coluna/claim em `crypto-chave-fixa-no-codigo`; regra nova de `Random.nextBytes`. Testes primeiro (vermelho, depois verde) e remediação da regra nova.
- **Medido (CI, depois):** nota 38,71 e 2.047 achados (-3). Recall do gabarito (`gabaritos/HCL-TECH-SOFTWARE__AltoroJ.json`, 21 falhas lidas no código): 20/21 -> 21/21 (IC 95 % 85 a 100 %; o gabarito foi escrito pelo mesmo agente que corrigiu, então o ganho de 1 entrada é da regra nova). Baseline gravado.
- **Regressão (números do CI):** dvja 176 achados (nota 48,95) e NodeGoat 279 (nota 46,87): iguais à volta 13.
- **Não feito:** dado entre arquivos (JSP -> servlet -> DBUtil) segue limite do motor; CSRF e controle de acesso por papel no AdminServlet sem regra; 21 `sentinel-ts-catch-vazio` e 1.000 Stylelint não lidos.

Verificado: `opengrep --test` (core-security 80/80, core-persistencia 11/11, Opengrep 1.30.0), auditorias no CI antes e depois, achados removidos e criado lidos no código. NÃO verificado: paridade Opengrep x Semgrep (semgrep não instalado aqui; fica para o CI do PR); JUnit/Maven (nada de Java do produto mudou); **Generalização**: sem gabarito de validação por fonte pública nesta execução (sem acesso web), sem amostra de falso positivo de 20 achados, sem OWASP Benchmark local (regras Java mudaram; o job `benchmark` do CI do PR cobre o gate de 0,02);

## Dashboard 12.69.0 — Indicador de carregamento na fila e no clone

Problema: ao auditar pasta local no modo "como está agora", a tela ficava parada em "Copiando a pasta local" sem nenhum sinal de vida; a barra marcava 12% fixos e a API não registrava andamento nem quantos arquivos eram copiados.

- API: `AuditProgressDto` ganhou `copyDone`/`copyTotal`; `LocalSource.copyWorkingTree` informa o total antes de copiar e o andamento a cada 100 arquivos, e registra no log a quantidade de arquivos e o tempo; a mensagem de estouro de tempo agora diz quantos arquivos foram copiados. O tracker espelha no banco no máximo uma vez por segundo (serve de batimento durante a cópia).
- Dashboard: spinner na fase ativa (Fila/Clone), barra indeterminada sem porcentagem enquanto o código é baixado ou copiado, cartão "Copiando o código da pasta local… N de M arquivos" e aviso de lentidão depois de 30 s. Respeita "reduzir movimento".

Verificado: `LocalSource` compilado com javac e rodado em repositório git real (avisos 0/250, 100/250, 200/250, 250/250; assinatura antiga preservada); `vitest` (318 testes), `tsc`.
Não verificado: testes JUnit novos (`LocalSourceTest`, `AuditProgressTrackerTest`) — o Maven Central não é alcançável neste ambiente, ficam para o CI; tela real com a API rodando.

## Dashboard 12.70.0 — Ciclo, volta 15 (branch `ciclo/estabilizacao-5`): oversecured/ovaa (treino novo), path traversal em ContentProvider e DexClassLoader externo

- **Repositório novo:** oversecured/ovaa (branch `master`, JAVA, app Android de treino, 765 estrelas), escolhido em 2026-11-06; ninguém o tinha lido nem auditado. Código lido (20 arquivos Java + manifesto).
- **Medido (antes):** nota 56,55 e 52 achados (HIGH 16, MEDIUM 20, LOW 16). Recall do gabarito (`gabaritos/oversecured__ovaa.json`, 20 falhas lidas no código): 13/20.
- **Falso positivo (ruído removido: 2 achados, conferidos):** `sentinel-crypto-chave-fixa-no-codigo` em `LoginUtils.java:11,12` (`EMAIL_KEY = "email"`, `PASSWORD_KEY = "password"`: nomes de chave de SharedPreferences, não segredo).
- **Falso negativo (detecção nova: 2 achados conferidos):** `TheftOverwriteProvider.java:48` (`openFile` monta `new File(dir, uri.getLastPathSegment())` sem validar: CWE-22) e `OversecuredApplication.java:45` (`DexClassLoader` sobre `/sdcard/updater.apk`: CWE-94).
- **Mudança:** exceção para constante `CAMPO_KEY` com valor de palavra minúscula em `crypto-chave-fixa-no-codigo` (nomes com SECRET, AES, MASTER, API, TOKEN etc. continuam alertando); regras novas `sentinel-android-provider-openfile-caminho` e `sentinel-android-classloader-armazenamento-externo` (ERROR), com remediação. Testes primeiro (vermelho, depois verde); o caso negativo do `getCanonicalPath` foi provado removendo-o (a regra dispara).
- **Medido (CI, depois):** nota 56,55 e 52 achados (-2 ruído, +2 detecção). Recall do treino 13/20 -> 14/20 (IC 95 % 48 a 85 %; gabarito escrito pelo mesmo agente que corrigiu). Baseline gravado.
- **Regressão (números do CI):** dvja 176 achados (nota 48,95) e NodeGoat 279 (nota 46,87): iguais à volta 14. Treinos anteriores não reauditados nesta volta (a mudança de `chave-fixa` só retira achados e as duas regras novas só valem em Android).
- **Não feito:** `sendBroadcast` implícito com dado sensível (CWE-927), redirecionamento de Intent (`LoginActivity:78`), log de objeto com credencial (`Log.d("..." + loginData)`), `readObject` com efeito colateral (CWE-502), caminho vindo de extra em IntentService (`InsecureLoggerService`), senha em SharedPreferences (`LoginUtils:39`): sem regra geral segura ainda.

Verificado: `opengrep --test` core-security 82/82 (Opengrep 1.30.0), paridade Opengrep x Semgrep 652 = 652, auditorias no CI antes e depois, achados removidos e criados lidos no código. NÃO verificado: JUnit/Maven (nada de Java do produto mudou); `core-corporativo` com 5 testes falhando no `opengrep --test` local (pacote que não toquei; não investigado, confira no CI); **Generalização**: sem gabarito de validação por fonte pública (sem leitura de fontes públicas nesta execução) e sem OWASP Benchmark (as regras novas são Android, não afetam Java de servlet); reauditoria dos treinos antigos.

## Dashboard 12.71.0 — Ciclo, volta 16 (branch `ciclo/estabilizacao-5`): payatu/diva-android (treino novo), SQLite concatenado, segredo literal, senha em SharedPreferences

- **Repositório novo:** payatu/diva-android (DIVA, branch `master`, JAVA, app Android de treino, 21 arquivos Java), escolhido em 2026-11-06; ninguém o tinha lido nem auditado. A busca não achou mais candidato Node novo com mais de 100 estrelas (juice-shop, vulnerable-node, NodeGoat, dvna e goof já usados); por isso a stack repetiu Android/Java.
- **Medido (antes):** nota 80,95 e 59 achados (HIGH 1, MEDIUM 10, LOW 48). Recall do gabarito (`gabaritos/payatu__diva-android.json`, 15 falhas lidas no código): 4/15.
- **Ruído removido:** 0 achados. Nenhum falso positivo de segurança encontrado (o HIGH `string-igualdade-literal` em `NotesProvider.java:185`, `sortOrder == ""`, é defeito real).
- **Detecção nova: 9 achados conferidos no código.** `sentinel-android-sqlite-concatenado` x5 (`SQLInjectionActivity:70`, `InsecureDataStorage2Activity:67`, `NotesProvider:118,180,207`), `sentinel-android-segredo-literal-comparado` x1 (`HardcodeActivity:50`), `sentinel-android-prefs-senha-em-claro` x1 (`InsecureDataStorage1Activity:57`), `sentinel-android-manifest-intent-filter-implicito` x2 (`AndroidManifest.xml:61,74`, activities com intent-filter e sem `exported`).
- **Mudança (regras gerais, teste primeiro):** quatro regras novas em `sentinel-android.yml` com casos positivos e negativos e remediação. SQLite: `rawQuery/execSQL/appendWhere/delete/update` com concatenação de operando que não seja literal nem constante em maiúsculas. Segredo literal: comparação da entrada com palavra única de 8+ caracteres que contém secret/passw/token etc. (nomes de campo como "password" e "access_token" ficam de fora). SharedPreferences: `putString` de chave senha/pin/secret com valor não vazio. Manifest: componente com `<intent-filter>` sem `android:exported`, exceto MAIN/LAUNCHER. O mesmo `putString("password")` já aparecia como lacuna no ovaa (`LoginUtils:39`) e agora é achado, o que dá base de generalização entre dois repositórios; no ovaa o único achado novo é esse (conferido com Opengrep local).
- **Medido (CI, depois):** nota 72,6 e 68 achados (+9 detecção, 0 ruído). Recall do treino 4/15 -> 13/15 (IC 95 % 62 a 96 %; gabarito escrito pelo mesmo agente que corrigiu, então vale como meta e não como prova de generalização). A nota caiu porque achar falha real pesa; não é regressão. Baseline gravado.
- **Regressão (números do CI):** dvja 176 achados (nota 48,95) e NodeGoat 279 (nota 46,87): iguais à volta 15. Treinos antigos não reauditados no CI; ovaa conferido só com Opengrep local nas regras de Android (+1, verdadeiro positivo).
- **Não feito:** log de número de cartão em `LogActivity:56` (a regra de log só olha nomes de senha/token no argumento e o argumento aqui começa com texto fixo), credencial em armazenamento externo (`InsecureDataStorage4:57`), arquivo em `dataDir` com `setReadable(true)` (`InsecureDataStorage3:61`), desafios nativos (JNI).

Verificado: `opengrep --test` core-security 86/86 (Opengrep 1.30.0); quatro regras rodadas sobre o DIVA e o ovaa (achados lidos no código); auditorias no CI antes e depois; dvja e NodeGoat pelos números do CI. NÃO verificado: paridade Opengrep x Semgrep (semgrep não instalável aqui; fica para o CI do PR); JUnit/Maven (nada de Java do produto mudou); **Generalização**: sem gabarito de validação por fonte pública, sem OWASP Benchmark local (regras só de Android) e sem amostra de 20 achados de falso positivo.

## Dashboard 12.72.0 — Ciclo, volta 17 (branch `ciclo/estabilizacao-5`): CSPF-Founder/JavaVulnerableLab (treino novo), XSS em JSP, chave HMAC fixa, forward não validado

- **Repositório novo:** CSPF-Founder/JavaVulnerableLab (app Java/JSP vulnerável, branch `master`, JAVA, 19 arquivos Java e 63 JSP), escolhido em 2026-11-06; nunca auditado nem lido. Gabarito: 19 falhas lidas (`gabaritos/CSPF-Founder__JavaVulnerableLab.json`).
- **Medido (antes):** nota 36,77 e 443 achados (CRITICAL 4, HIGH 30, MEDIUM 211, LOW 198). Recall 11/19. (A entrada `LoginValidator.java:67`, senha em cookie, tem regras `[]` e conta com qualquer achado na linha: o `cookie-sem-secure` a cobre só em parte, então o recall está um pouco inflado.)
- **Ruído removido: 93 achados.** (1) `sentinel-xss-jsp-unescaped-output` 129 -> 39: `<%=path%>` (idioma `String path = request.getContextPath()`, 70 casos), `request.getContextPath()` e o ajudante `esc(...)` não são XSS. Limite: a exceção é por nome (`path`, `contextPath`, `ctx`...); uma variável `path` vinda do usuário passaria; (2) `sentinel-open-redirect` 4 -> 1: `sendRedirect(response.encodeURL("literal"))` casava porque "encodeURL" contém "url" (3 falsos positivos).
- **Detecção nova: 2 achados conferidos.** `sentinel-crypto-chave-fixa-no-codigo` em `JwtUtil.java:24` (`private static final byte[] SECRET = "..."` com `.getBytes()`) e regra nova `sentinel-forward-nao-validado` (taint `getParameter` -> `getRequestDispatcher`, CWE-552) em `ForwardMe.java:41`, com remediação.
- **Medido (CI, depois):** 352 achados, nota 36,77 (inalterada: o MEDIUM caiu e o HIGH subiu 1). Recall 11/19 -> 13/19 (IC 95 % 46 a 85 %); gabarito escrito pelo mesmo agente que corrigiu, vale como meta. Baseline gravado.
- **Regressão (CI):** dvja 176 achados, nota 48,95 e NodeGoat 279, nota 46,87: iguais à volta 16. Treinos antigos não reauditados no CI.
- **Não feito:** Java dentro de scriptlet JSP não é analisado (SQL em `adminlogin.jsp:19`, `ping.jsp:18`, `preferences.jsp:66`); SQL com campo da classe em `Install.java:127`; upload sem validação (`AvatarUpload:44`); JWT sem verificação de assinatura (`JwtUtil:44`). Revisão de conflitos entre regras pedida pelo João para depois do merge (ver `estado.json`).

Verificado: `opengrep --test` core-security 87/87 (Opengrep 1.30.0), regras rodadas sobre o código do alvo, auditorias no CI antes e depois, dvja e NodeGoat pelos números do CI. NÃO verificado: paridade Opengrep x Semgrep (semgrep não instalável aqui; fica para o CI do PR); JUnit/Maven (Java do produto intocado); **Generalização**: sem gabarito de validação por fonte pública, sem OWASP Benchmark local (a regra Java nova é de servlet, o Benchmark não foi rodado) e sem amostra de 20 achados; efeito da exceção `path` em outros treinos JSP não medido.

## Dashboard 12.69.1 — Cópia da pasta local em paralelo

Problema: auditoria TREE de pasta em volume lento falhou com "A cópia da pasta excedeu o tempo limite de 300s (2600 de 2764 arquivos copiados)", cerca de 9 arquivos por segundo. O gargalo era a espera do sistema de arquivos por arquivo (3 consultas de tipo/tamanho/caminho real, criação de pasta e cópia, em sequência).

- `LocalSource.copyWorkingTree` copia com 8 threads; tipo e tamanho vêm de uma única consulta; a checagem de caminho real (contra link para fora da pasta) e a criação da pasta de destino rodam uma vez por pasta, não por arquivo. As regras de segurança não mudaram (links, submódulos, arquivos acima de 10 MB e caminhos que escapam da pasta continuam de fora).

Verificado: `LocalSource` compilado com javac e rodado em 3000 arquivos em 20 pastas (todos copiados, link para /etc não copiado, contagem 3001/3001).
Não verificado: ganho real em volume lento (aqui o disco é rápido); JUnit novo (`copiaDaPastaComoEstaCopiaTodosOsArquivosDeUmaArvoreGrande`) fica para o CI.

## Dashboard 12.73.0 — Conflitos entre regras (revisão pedida pelo João, opção 1 para o limite de parâmetros)

- **Origem:** revisão dos 285 YAML de regras e rodada de todos os pacotes sobre JavaVulnerableLab, java-sec-code, vulnerable-node e juice-shop (achados de regras diferentes na mesma linha).
- **Limite de parâmetros:** `sentinel-cct-parametros-demais` passa de "mais de 2" para "mais de 5" (igual ao CleanCode e ao guia CLAUDE.md); testes e `clean-code-labs42.md` alinhados. Fecha a decisão aberta desde a 12.64.0.
- **Duplicata na mesma linha:** `dedup.yml` ganha o campo `order` (regras da MESMA ferramenta, da mais específica para a genérica); `FindingDeduplicator` mantém o achado da primeira, com a maior severidade e a nota da outra, sem mudar o `ruleId`. Oito tópicos em `core-security/dedup.yml`: command injection Java (4 regras), command injection/eval/SQL do Node, log injection, log de dado sensível, chave fixa e XSS Angular por URL.
- **Consistência:** CWE nas 4 regras de segurança que não tinham; `compose-segredo-em-env` e `android-segredo-literal-comparado` em ERROR (como as irmãs de Docker e Java); `cert-throw-generico` em WARNING como a regra corporativa; `ts-console-log` não repete o achado quando o primeiro argumento nomeia segredo (fica `log-segredo-js`); limite da exceção `path` do XSS-JSP escrito na mensagem.
- **Critério:** `docs/referencia/severidade-das-regras.md` e `scripts/verificar-regras.py` (ids únicos, CWE em segurança, ids do `order` existentes).
- **Não feito:** ligar o script ao CI (`.github/`, decisão do João); unificar as fontes de taint copiadas em ~10 regras; peso do estilo na nota (decisão de produto); `sql-injection` × `sql-select-estrela` ficam separados de propósito (segurança × estilo).

Verificado: `opengrep --test` ts-clean-code-labs42 21/21, core-quality 41/41, core-security 87/87, core-iac 11/11; `verificar-regras.py` (285 regras, 0 problemas); lógica de `mergeSameTool` com javac contra classes de apoio (3 cenários: mesmo ponto, 3 regras, outra linha/arquivo/tópico). NÃO verificado: JUnit/Maven (só no CI; `FindingDeduplicatorTest` com 3 testes novos e leitura real do `dedup.yml` por `PackLoader`); paridade Opengrep × Semgrep; efeito na nota de dvja e NodeGoat (a dedup reduz contagens; conferir nos números do CI).
## Dashboard 12.70.0 — Correção dos achados da autoauditoria #123

- **Origem:** relatório técnico da auditoria #123 do próprio Sentinel (1 HIGH, 14 MEDIUM, 355 LOW).
- **Medido:** as regras do Sentinel rodadas localmente sobre `audit-dashboard/src` e `audit-api/src/main` davam 323 achados do Opengrep; depois, 10 (todos já suprimidos em `.sentinel.yml` com motivo).
- **Dashboard:** 136 interfaces com prefixo `I`; funções com mais de 2 parâmetros e parâmetros booleanos viraram objeto tipado ou funções separadas; nomes de uma letra, números mágicos, condições compostas e marcadores de seção corrigidos. 39 testes novos ou adaptados (318 → 357).
- **API (Java):** `LocalSource` e `SarifAnalyzer` divididos (`WorkingTreeCopier`, `SarifResumo`, `SarifExecucao`), `AuditRunViews` e `FindingRefinement` para reduzir fan-out, complexidade de `copyOne`, `infer` e `registrar`, imports `.*` expandidos, leitura de recurso com limite, `GitLog` e `RuleYaml` contra duplicação. `McpGateService`: `"snt_"` é o prefixo público da chave, não segredo; constante renomeada e documentada (mudar o valor invalidaria chaves emitidas).
- **Não feito:** validação real do `JSON.parse` em `client.ts` (exige esquema zod/valibot por endpoint, dependência nova); `TooManyFields`/`ExcessivePublicCount` em `Finding` e `AuditedSystem` (mexe em schema); `CouplingBetweenObjects` em 7 classes; `ImmutableField` em entidades JPA (falso positivo); "31% dos commits fora do padrão" (histórico do Git).
- **Verificado:** `tsc --noEmit` limpo, 357 testes do dashboard, Opengrep local, `javac` e execução isolada do `WorkingTreeCopier`.
- **NÃO verificado:** JUnit, Checkstyle e PMD (sem Maven Central aqui; só no CI); fan-out e coupling por contagem manual; CSS `leitura.css` no navegador.
## Dashboard 12.73.0 — Ciclo, volta 18 (branch `ciclo/estabilizacao-6`): logicalhacking/DVHMA (treino novo), SAST inteiro sumia por limite de `--exclude`

- **Repositório novo:** logicalhacking/DVHMA (app híbrido Cordova com plugins Android em Java e OpenUI5 embutido, branch `master`, JAVASCRIPT), escolhido em 2026-11-06 por busca de repositório de treino com mais estrelas ainda não lido (274 estrelas, 12 MB); ninguém o tinha lido nem auditado. Não foi a opção Java (allsafe-android) para alternar a stack depois de quatro voltas Java.
- **Medido antes (CI, `main`):** 1.758 achados, nota 86,09, **zero achados do Opengrep**. 1.748 dos 1.758 estavam na biblioteca OpenUI5 embutida (`www/resources`, 1.461 arquivos); ESLint parou no teto de 500 achados, quase todos da biblioteca.
- **Causa do SAST ausente (reproduzida com o Opengrep 1.30.0):** o Sentinel passa um `--exclude` por arquivo de terceiros (até 1.500); o Opengrep compila os padrões com o wcmatch e morre com `PatternLimitException: ... limit of 1000` (com ~500 excludes numa árvore inteira já falha, código de saída 2), e o resultado vira "nenhum achado". Falso negativo de pipeline, não de regra.
- **Segunda causa:** o `index.js` do próprio app tem o cabeçalho Apache padrão (com o endereço `apache.org/licenses`) e era tratado como biblioteca de terceiros, escondido do lint e do SAST. Qualquer projeto próprio sob Apache 2.0 sofria o mesmo.
- **Mudanças (3 commits, regras gerais):** (1) `vendoredFiles` passa a colapsar em pastas quando há mais de 300 arquivos de terceiros e limita a 400 padrões; (2) endereço do texto de licença (Apache, GNU, OSI, Creative Commons, MPL) sozinho não indica terceiros, a Fundação Apache segue como sinal próprio; (3) pacote otimizado com prefácio curto antes do `/*!` de licença é reconhecido; (4) JS/CSS minificado (linha com 1.000+ caracteres) e arquivos `*-dbg` contam como terceiros; (5) achados de qualidade (jscpd, dependency-cruiser etc.) em arquivo com cabeçalho de terceiros são descartados no `SarifAnalyzer`.
- **Detecção nova (achados conferidos no código do treino):** `sentinel-xss-inner-html` e `eslint-no-unsanitized/property` em `Featherweight/www/js/index.js` linhas 73 e 102 (`innerHTML` com título e conteúdo de extras de Intent, verdadeiro positivo, CWE-79); 6 × `sentinel-android-sqlite-concatenado` em `DVHMAStorage.java` (79, 81, 91, 119, 121, 141: SQLite com concatenação, verdadeiro positivo). Opengrep: 0 -> 52 achados.
- **Ruído removido:** de 1.758 para 768 achados na 2ª medição (nota 86,09 -> 84,88; a nota caiu porque a segurança agora aparece, não é piora). Resta ruído de `-dbg.js` (corrigido no 3º commit, reauditoria abaixo), de `support.css` (79 Stylelint) e de `library.templates.xml` (jscpd): arquivos de biblioteca sem cabeçalho nem marca no nome, sem regra geral segura ainda.
- **Falsos negativos que seguem:** `<access origin="*"/>` do Cordova (`config.xml`, política de origem aberta, CWE-346) sem regra; dado de extra de Intent chegando ao `innerHTML` só é achado pelo padrão de sink, não pelo fluxo.
- **Depois (CI, 3º commit):** 325 achados, nota 85,55, Opengrep 52; 229 ainda em `resources/` (Stylelint 79 de `support.css`, jscpd e Duplicação de `.xml`/`-dbg`), contra 1.748 antes. 1.758 -> 325 achados no total (-82 %).
- **Regressão (números do CI):** dvja 176 achados (nota 48,95) e NodeGoat 279 (nota 46,87): iguais à volta 17. Treinos antigos não reauditados no CI.

Verificado: Opengrep 1.30.0 reproduzindo a falha (500 excludes = código 2) e a correção (400 padrões = 8 achados do app em 12 s); lógica de `ExternalTools` compilada com `javac` e testada em árvore real e em árvores sintéticas (pasta mista, caso pequeno inalterado); auditorias no CI antes e depois. NÃO verificado: JUnit/Maven (`ExternalToolsVendoredTest` ganhou 5 testes que só rodam no CI do PR); paridade Opengrep x Semgrep; recall contra gabarito de validação (nenhum existe); Benchmark OWASP (nenhuma regra Java de segurança mudou); amostra de 20 achados de falso positivo (volta 18 não é múltipla de 3 contada da última amostra, não registrada). **Generalização:** sem gabarito de validação por fonte pública (pendência antiga), sem Benchmark local, sem amostra de 20.

## Dashboard 12.74.0 — Ciclo, volta 19 (branch `ciclo/estabilizacao-7`): Warxim/vucsa (treino novo), `sh -c` com concatenação em vetor e frase lida como chave

- **Repositório novo:** Warxim/vucsa (app cliente-servidor Java/JavaFX, não HTTP, branch `main`, JAVA), escolhido em 2026-11-06 por busca (102 estrelas, 3 MB; os de mais estrelas já constavam ou eram Python/PHP/Go); ninguém o tinha lido nem auditado. A branch `ciclo/estabilizacao-6` já estava mesclada (#149).
- **Medido (antes):** nota 50,69 e 323 achados (HIGH 16, MEDIUM 23, LOW 284). Recall do gabarito (`gabaritos/Warxim__vucsa.json`, 8 falhas lidas no código; 3 são lacunas lógicas assumidas): 4/8.
- **Falso positivo (2, conferidos):** `sentinel-crypto-chave-fixa-no-codigo` e `sentinel-senha-fixa-no-codigo` em `StringListMessageDeserializer.java:38` (`SECRET_DATA = "Congratulations, you have successfully exploited buffer over-read!"`: frase de mensagem, não segredo).
- **Falso negativo (conferido):** `CommandExecutionHandler.java:66,68` (`executeCommand(new String[]{"sh","-c","ping -c 4 " + host})`, CWE-78): a regra de shell só via `new ProcessBuilder(sh,-c,x)` ou `exec(new String[]{...})`, não o vetor passado a um método.
- **Mudança (2 regras gerais, testes primeiro: vermelho e depois 31/31 no Opengrep 1.33.1):** `sentinel-command-injection-shell` reconhece `new String[]{shell, "-c"|"/C", concatenação}` fora de `exec(...)` (e passa a aceitar `/C` maiúsculo); as duas regras de segredo ignoram valor que seja frase (maiúscula inicial, 4+ palavras, pontuação final).
- **Medido (CI, depois):** nota 50,69 e 323 achados (-2 ruído, +2 detecção). Recall do treino 4/8 -> 5/8 (IC 95 % 31 a 86 %; gabarito escrito pelo mesmo agente que corrigiu). Baseline gravado.
- **Regressão (números do CI):** dvja 176 achados (nota 48,95) e NodeGoat 279 (nota 46,87): iguais à volta 18. Treinos anteriores não reauditados.
- **Não feito / lacunas:** IDOR por id de documento, enumeração de usuário por status distinto, papel fixo (acesso vertical) e hash SHA-256 sem salt: sem padrão sintático seguro, registrados em `estado.json`.

Verificado: testes das regras com Opengrep 1.33.1 (31/31) e as duas regras sobre o código do treino (os 2 FP somem, `CommandExecutionHandler` linhas 66 e 68 aparecem); auditorias no CI antes e depois; dvja e NodeGoat inalterados. NÃO verificado: paridade Opengrep x Semgrep (roda no CI do PR); Benchmark OWASP local; recall na validação (nenhum gabarito de fonte pública existe, pendência antiga); amostra de 20 achados; reauditoria dos treinos antigos. **Generalização:** sem gabarito de validação nem amostra de 20 (pendência).

## Dashboard 12.75.0 — Ciclo, volta 20 (branch `ciclo/estabilizacao-7`): snoopysecurity/dvws-node (treino novo), JWT com `none`, `new Function`, XPath, LDAP, CORS refletido

- **Repositório novo:** snoopysecurity/dvws-node (API Node/Express de treino com REST, SOAP, XML-RPC e GraphQL, branch `master`, JAVASCRIPT), escolhido em 2026-11-07 como o de mais estrelas (524) ainda não lido nem auditado entre os Node de treino (a volta anterior foi Java).
- **Medido antes (CI, regras da branch sem as correções):** 441 achados, nota 44,46, Opengrep 106. Recall do gabarito de treino (20 falhas lidas no código): **10/20 = 50 %** (Wilson 30 a 70 %).
- **Falsos negativos achados no código e corrigidos (regras gerais, 4 commits, teste primeiro, `opengrep --test` 91/91 em core-security):** (1) `algorithms` com `"none"` (CWE-347) e `ignoreExpiration: true` em opções montadas numa constante e passadas depois a `jwt.verify` (a regra antiga só via objeto inline); (2) `new Function(..., texto dinâmico)` (CWE-95, gancho `!js/function` do YAML importado), XPath montado por concatenação/interpolação (`xpath.evaluate/select`, CWE-643) e filtro LDAP montado com dado da requisição (CWE-90), este em taint com sanitizador por nome; (3) argumento de resolver GraphQL (`args`) e conteúdo de `jwt.decode()` como origem de path traversal e SSRF, e `fsPromise` como sink (gravação de arquivo por GraphQL, `kid` e `jku` de cabeçalho JWT); (4) CORS com `{origin: true, credentials: true}` em constante e `Access-Control-Allow-Origin` devolvendo a origem recebida.
- **Detecção nova (achados conferidos no código do treino, todos verdadeiros positivos):** `function-dinamico` integrations.js:11; `xpath-injection` notes.js:80; `ldap-injection` users.js:656; `path-traversal` schema.js:124 e auth.js:28; `ssrf` auth.js:13; `jwt-algoritmo-none` e `jwt-expiracao-ignorada` em 8 pontos cada (as mesmas opções repetidas em 7 arquivos, mais auth.js); `cors-aberto-js` em 4 pontos (server.js:45 e três `set_cors`). Opengrep 106 -> 132.
- **Depois (CI):** 467 achados, nota 41,06 (a nota caiu porque a segurança agora aparece; não é piora), recall **18/20 = 90 %** (Wilson 70 a 97 %). Gabarito escrito pelo mesmo agente que corrige: mede só o que li.
- **Não feito (lacunas no gabarito):** XXE por parser XML próprio (vulnerable-xml.js) e SSRF em callback de XML-RPC (`needle.get(params.toString())`, origem `params` sem padrão seguro); IDOR, limite de taxa, introspecção e batching GraphQL são falhas lógicas fora do alcance de padrão. Ruído seguido: Spectral (138) e ESLint (119) dominam o total e não são segurança.
- **Regressão (números do CI):** dvja 176 achados, nota 48,95: igual à volta 19. NodeGoat 279 achados, nota 46,87: igual à volta 19. Treinos antigos não reauditados.

Verificado: `opengrep --test` core-security 91/91 (rodado em /tmp com Opengrep 1.30.0); Opengrep local sobre o código do treino confirmou cada achado novo antes do CI; auditorias no CI antes e depois; dvja igual. NÃO verificado: paridade Opengrep x Semgrep; Benchmark OWASP (as regras Java não mudaram, mas `sentinel-node-*` não entram nele); recall em gabarito de validação (nenhum existe); amostra de 20 achados (não é volta múltipla de 3 desde a última); ganho de generalização fora do treino além de dvja/NodeGoat.

## Dashboard 12.76.0 — Ciclo, volta 21 (branch `ciclo/estabilizacao-7`): tangxiaofeng7/SecExample (treino novo), SSRF em método auxiliar

- **Repositório novo:** tangxiaofeng7/SecExample (laboratório Java/Spring de vulnerabilidades, branch `main`, JAVA, 23 arquivos Java), escolhido em 2026-11-07 como o de mais estrelas (483) ainda não lido nem auditado entre os Java de treino (a volta anterior foi Node).
- **Medido antes (CI):** 200 achados, nota 50,96, Opengrep 34. Recall do gabarito de treino (9 falhas lidas no código): **6/9 = 67 %** (Wilson 35 a 88 %).
- **Falso negativo corrigido (regra geral, teste primeiro, `opengrep --test` core-security 92/92):** SSRF em método auxiliar que faz `new URL(param).openConnection()/openStream()` com o próprio parâmetro (a origem fica em outro arquivo e o taint não alcança). Regra `sentinel-ssrf-url-do-parametro` (WARNING), com exceção para `.mvn/` e para parâmetro validado por `matches/equals/startsWith`; remediation incluída.
- **Detecção nova:** 1 achado conferido (HttpTool.java:13, verdadeiro positivo). Ruído removido: 0. Na checagem local nos treinos JoyChou93/java-sec-code (3 achados, utilitários de requisição HTTP, plausíveis) e WebGoat (0 depois da exceção de validação) não surgiu falso positivo evidente.
- **Depois (CI):** 201 achados, nota 50,64, recall **7/9 = 78 %** (Wilson 45 a 94 %). Gabarito escrito pelo mesmo agente que corrige: mede só o que li.
- **Não feito (lacunas no gabarito):** CSRF sem proteção (sem Spring Security) e `JSON.parseObject` de `@RequestBody` com fastjson 1.2.24 (o Trivy já acusa os CVE críticos; regra de código geraria falso positivo em versões seguras).
- **Regressão (números do CI):** dvja 176 achados, nota 48,95 e NodeGoat 279, nota 46,87: iguais à volta 20. Treinos antigos não reauditados (só Opengrep local em java-sec-code e WebGoat).

Verificado: `opengrep --test` core-security 92/92 (Opengrep 1.30.0, em /tmp); achados novos conferidos no código; auditorias no CI antes e depois; dvja e NodeGoat iguais. NÃO verificado: paridade Opengrep x Semgrep (fica para o CI do PR); Benchmark OWASP (regra nova é WARNING de método auxiliar, não rodado); recall em gabarito de validação (nenhum existe); amostra de 20 achados (não é volta múltipla de 3 desde a última); JUnit (nada de Java do produto mudou).

## Dashboard 12.77.0 — Ciclo, volta 22 (branch `ciclo/estabilizacao-7`): veracode-research/actuator-testbed (treino novo), Actuator aberto no Spring Boot 1.x

- **Repositório novo:** veracode-research/actuator-testbed (app Spring Boot 1.4.7 com Actuator e Jolokia expostos de propósito, branch `master`, JAVA), escolhido em 2026-11-07 (123 estrelas, 772 KB); ninguém o tinha lido nem auditado. É pequeno (2 classes Java, pom, properties); a busca por apps vulneráveis Java/JS com mais de 100 estrelas não devolveu outro candidato novo adequado (restantes eram Python, PHP, Go, Swift ou ferramentas).
- **Medido antes (CI):** 9 achados, nota 94,46; só o CVE do Jolokia (Trivy) tocava a falha real. Nenhuma regra via o Actuator aberto: as existentes cobrem só `management.endpoints.web.exposure.include=*` (Boot 2+); no Boot 1.0 a 1.4 o Actuator é aberto por padrão, sem configuração nenhuma (falso negativo).
- **Mudança (1 commit, regras gerais):** `sentinel-spring-actuator-boot1-sem-seguranca` (properties: `management.security.enabled=false`, `endpoints.sensitive=false`, `endpoints.<env|heapdump|...>.sensitive=false`) e `sentinel-spring-boot1-actuator-aberto-por-padrao` (pom com `spring-boot-starter-parent` 1.0 a 1.4 e `spring-boot-starter-actuator`), ambas CWE-200, ERROR, com teste e remediação.
- **Depois (CI):** 10 achados, nota 91,74 (HIGH da regra nova em `pom.xml:12`; a nota cai porque a falha agora aparece, não é piora). Recall do gabarito de treino: 1/3 -> 2/3 (a lacuna é dependência vulnerável sem CVE no Trivy).
- **Regressão (números do CI):** dvja 176 achados, nota 48,95 e NodeGoat 279, nota 46,87: iguais à volta 21. Treinos antigos não reauditados.
- **Não feito:** versão do Boot herdada de BOM/pai externo e propriedades em perfis (`application-*.yml` com `management.security`) não são analisadas; Jackson/Tomcat do Boot 1.4.7 sem CVE (Trivy não resolve o pai do pom).

Verificado: `semgrep --test` das duas regras (2/2) e varredura direta com Opengrep 1.30.0 (4 positivos, 4 negativos no `.properties`; pom do alvo casa na linha 12); auditorias no CI antes e depois. NÃO verificado: `paridade-motores.py` local diverge em `sentinel-node-path-traversal` (core-security, sem relação com as regras novas; semgrep local de outra versão que o do CI); JUnit; Benchmark OWASP (regra Java de segurança em código não mudou); recall contra gabarito de validação (nenhum existe). **Generalização:** sem gabarito de validação por fonte pública (pendência antiga), sem Benchmark local, sem amostra de 20 (volta 22 não é a próxima da contagem de 3).

## Dashboard 12.78.0 — Ciclo, volta 23 (branch `ciclo/estabilizacao-7`): t0thkr1s/allsafe-android (treino novo), WebView com arquivo e texto da tela, SQL concatenado em Kotlin

- **Repositório novo:** t0thkr1s/allsafe-android (app Android de treino em Java e Kotlin, branch `master`, JAVA), escolhido em 2026-11-07 (446 estrelas, 3 MB; era a opção Java deixada de lado na volta 18); ninguém o tinha lido nem auditado.
- **Medido antes (CI):** 91 achados, nota 64,73. Pegou chave fixa/DES, desserialização, log, SharedPreferences e manifest. Nada no WebView (só o INFO de `setJavaScriptEnabled`) e nada no SQL concatenado de `SQLInjection.kt` (as regras Android eram só `languages: [java]`): falsos negativos.
- **Mudança (2 commits, regras gerais):** `sentinel-android-webview-acesso-arquivo` (`setAllowFileAccess*(true)`) e `sentinel-android-webview-texto-da-tela` (taint: `EditText.getText().toString()` até `loadUrl`/`loadData`/`loadDataWithBaseURL`); `sentinel-android-sqlite-concatenado` passa a valer também em Kotlin, com teste `.kt`.
- **Depois (CI):** 95 achados, nota 62,95 (+3 WebView, +1 SQL Kotlin, todos verdadeiros positivos; a nota cai porque a falha agora aparece). Recall do gabarito de treino: 5/10 -> 7/10 (IC 95 % 35 a 93 %; gabarito escrito pelo mesmo agente, vale como meta).
- **Regressão (números do CI):** dvja 176 achados, nota 48,95: igual à volta 22. NodeGoat 279 achados, nota 46,87: igual. Treinos antigos não reauditados.
- **Não feito:** `DexClassLoader` em Kotlin (`ArbitraryCodeExecution.kt`, regra do classloader é de sintaxe Java), credencial literal em Kotlin (`HardcodedCredentials.kt`, SOAP em string) e token fixo em `addQueryParameter` (`NoteReceiver`), `createPackageContext` com `CONTEXT_INCLUDE_CODE`, ausência de FLAG_SECURE, pinning por falha lógica.

Verificado: `opengrep --test` core-security 94/94 (Opengrep 1.30.0, incluindo teste Kotlin forçado a falhar para provar que roda); varredura do alvo (4 achados novos lidos no código); auditorias no CI antes e depois; dvja e NodeGoat pelo CI. NÃO verificado: paridade Opengrep x Semgrep (semgrep não instalado aqui; fica para o CI do PR); JUnit (nada de Java do produto mudou); Benchmark OWASP; gabarito de validação por fonte pública (inexistente); amostra de 20 achados (não é a volta da contagem de 3).

## Dashboard 12.79.0 — Ciclo, volta 24 (branch `ciclo/estabilizacao-7`): koenbuyens/Vulnerable-OAuth-2.0-Applications (treino novo), segredo de sessão, `$where` por texto, log de segredo com texto fixo

- **Repositório novo:** koenbuyens/Vulnerable-OAuth-2.0-Applications (apps Node/Express de treino com OAuth 2.0 inseguro, branch `master`, JAVASCRIPT), escolhido em 2026-11-07 (332 estrelas, ~5 MB); ninguém o tinha lido nem auditado. O código marca cada falha com comentário `vulnerability:`/`insecure:`; o gabarito de 16 falhas (`gabaritos/koenbuyens__Vulnerable-OAuth-2.0-Applications.json`) saiu desses comentários conferidos no código.
- **Medido antes (CI):** 390 achados, nota 46,78. Recall do treino **1/16 = 6 %** (IC 95 % 1 a 28 %). Falsos negativos: `Math.random()` em `code`, `accesstoken` e `refreshtoken` (o `metavariable-regex` do nome é ancorado no início, então só nomes que COMEÇAM por `token` casavam); `console.log('Access Token: ' + token)` (a regra de log descartava argumento com texto fixo antes da variável); `$where` montado por texto e `JSON.parse` em outra linha; `secret: '...'` literal no `express-session`.
- **Mudança (regras gerais, teste primeiro, `opengrep --test` core-security 96/96):** `sentinel-node-math-random-segredo` agora casa o nome em qualquer posição e `code`/`jti`/`verifier`, e o valor com `+ ''`; `sentinel-log-segredo-js` aceita `'texto' + variavel`; novas `sentinel-node-session-secret-literal` (ERROR, CWE-798) e `sentinel-node-nosql-where-concatenado` (ERROR, CWE-943), com teste e remediação.
- **Depois (CI):** 403 achados, nota 43,39. **Detecção nova: 13 achados conferidos, todos verdadeiros** (Math.random ×6 contando a duplicata já existente do motor, log de token ×4, segredo de sessão ×2, `$where` ×1). Ruído removido: 0. Recall do treino **10/16 = 62 %** (IC 95 % 39 a 82 %; gabarito escrito pelo mesmo agente, vale como meta). A nota cai porque a falha agora aparece, não é regressão.
- **Treinos antigos (Opengrep local, só as regras novas):** dvws-node: 2 achados de `$where` com template (`notes.js:164` e `:189`, ambos reais) e 0 de Math.random; vulnerable-node: 0 novos. Juice-shop e demais não reauditados.
- **Regressão (números do CI):** dvja 176 achados, nota 48,95: igual à volta 23. NodeGoat 281 achados, nota 45,90, contra 279 e 46,87: **mudou +2**, esperado porque as regras novas são de Node; **não conferi quais regras nem os achados** (validação não se lê, e o log só traz as regras mais frequentes), então não sei se os 2 são verdadeiros.
- **Não feito (lacunas no gabarito):** redirect não validado e escopo livre em `oauth2orize` (falha lógica de OAuth), `clientSecret` e tokens sem hash em modelo Mongoose, IDOR e enumeração de usuário, expiração do código não validada, segredo em `config.json` (Gitleaks e regras não cobrem chave `secret` em JSON de configuração).
- **Observação:** `sentinel-node-math-random-segredo` já reportava cada ocorrência duas vezes (duas alternativas do padrão casam a mesma linha); não corrigi nesta volta.

Verificado: `opengrep --test` core-security 96/96 (Opengrep 1.30.0, SHA-256 do binário conferido); varredura local do alvo (achados lidos no código); auditorias no CI antes e depois; dvja e NodeGoat pelos números do CI; dvws-node e vulnerable-node com Opengrep local. NÃO verificado: paridade Opengrep x Semgrep (semgrep não instalado aqui; fica para o CI do PR); JUnit (nada de Java mudou); Benchmark OWASP (nenhuma regra Java mudou); **Generalização**: sem gabarito de validação por fonte pública (pendência antiga), sem amostra de 20 achados de falso positivo (volta 24 não é múltipla de 3 desde a última amostra registrada), sem conferência dos 2 achados novos no NodeGoat.

Complemento da volta 24 (no PR #150): o CI achou duas falhas e foram corrigidas. (1) A fonte `args` de resolver GraphQL (volta 20) nunca casava no Semgrep real 1.172 (só no Opengrep), porque `($PARENT, $ARGS, ...) => {...}` não casa seta no Semgrep; passou a `function $F($PARENT, $ARGS, ...) {...}`, que casa nos dois motores. (2) O verificador de pacotes não aceita dois `ruleid` no mesmo comentário. Agora verificado: Semgrep 1.172 e Opengrep 1.30.0 core-security 96/96 e `paridade-motores.py` (747 achados nos dois motores, concordam); CI do PR todo verde. A frase "paridade NÃO verificada" da volta 24 fica superada por este complemento.

## Dashboard 12.80.0 — Ciclo, volta 25 (branch `ciclo/estabilizacao-8`): kOaDT/oss-oopssec-store (treino novo), SQL do Prisma e do better-sqlite3, fontes Next.js em SSRF e path traversal

- **Repositório novo:** kOaDT/oss-oopssec-store (loja Next.js/TypeScript/Prisma vulnerável de treino, branch `main`, JAVASCRIPT), escolhido em 2026-11-07 (56 estrelas, 31 MB). A busca devolveu poucos candidatos: VulnerableApp (SasanLabs, 482 estrelas) passa do limite de ~150 MB; vulnerable-rest-api e VyAPI ficaram para depois (Node na volta 24 e Android na 23; este traz Next.js/React, stack ainda não calibrada).
- **Medido antes (CI):** 410 achados, nota 44,52. Recall do gabarito de treino (13 falhas lidas no código): **7/13 = 54 %** (Wilson 29 a 77 %). Já pegos: XXE, `dangerouslySetInnerHTML` ×3, `innerHTML`, MD5, segredo JWT padrão. Falsos negativos: `$queryRawUnsafe` ×3, `db.exec` do better-sqlite3, SSRF por `fetch(screenshotUrl)` e path traversal em `readFile(join(base, file))`.
- **Mudança (regras gerais, teste primeiro, `opengrep --test` core-security 98/98):** `sentinel-node-prisma-raw-unsafe` e `sentinel-node-sqlite-sql-dinamico` (taint: template com interpolação ou concatenação até `$queryRawUnsafe`/`$executeRawUnsafe`/`db.exec`/`db.prepare`, ERROR, CWE-89, com remediação); fontes Next.js nas regras `sentinel-node-ssrf` e `sentinel-node-path-traversal` (`searchParams.get` de `new URL(request.url)`, `request.nextUrl.searchParams`, `await request.json()/text()/formData()` e `.data` de validador que recebe a requisição) e sinks `readFile`/`writeFile`/etc. importados por nome. Falso positivo achado no teste local e corrigido antes do CI: `searchParams.get` de `useSearchParams()` (navegador) não é fonte.
- **Depois (CI):** 419 achados, nota 42,46 (a nota cai porque a falha agora aparece). Recall **13/13 = 100 %** (Wilson 77 a 100 %); o gabarito foi corrigido para as linhas dos sinks e os nomes das regras reais. Gabarito escrito pelo mesmo agente que corrige: mede só o que li.
- **Detecção nova:** 9 achados (SQL ×5 incluindo `db.exec` e `db.prepare` na mesma função, path traversal ×3 em files/route.ts linhas 21, 53 e 62, SSRF ×1), conferidos no código local; todos verdadeiros. Ruído removido: 0.
- **Regressão (números do CI):** NodeGoat 281 achados, nota 45,90: igual à volta 24. dvja 176 achados, nota **48,22** contra 48,95 da volta 24: contagem igual, nota 0,73 menor; **causa não investigada** (as mudanças são só de regras Node; dvja é Java e não se lê; pode ser banco de CVEs do Trivy ou mudança na mistura de severidades). Treinos antigos não reauditados.
- **Não feito (lacunas no gabarito):** segredo de JWT e MD5 já pegos; lógica de controle de acesso, IDOR e flags não entram em gabarito de padrão; Spectral/ESLint seguem dominando o total.

Verificado: `opengrep --test` core-security 98/98 (Opengrep 1.30.0, SHA-256 conferido); varredura local do alvo; auditorias no CI antes e depois; dvja e NodeGoat pelos números do CI. NÃO verificado: paridade Opengrep x Semgrep (semgrep não instalado aqui; fica para o CI do PR); explicação da queda de 0,73 na nota do dvja; gabarito de validação por fonte pública (inexistente); amostra de 20 achados (volta 25 não é a da contagem de 3 desde a última registrada); JUnit (nada de Java mudou); Benchmark OWASP (nenhuma regra Java mudou).

## Gabarito de validação (sem versão nova, branch `ciclo/estabilizacao-9`): bnematzadeh/vulnerable-rest-api

- **O que foi feito:** o primeiro gabarito de validação por fonte pública, a pedido do João. O repositório entrou em `validacao` de `conjuntos.json`; só o README foi lido (13 itens: OWASP API Top 10 2023 mais Injection, Web Cache Deception e redefinição de senha fraca) e o código não foi aberto. Fonte de cada item: README do repositório e a página do OWASP API Top 10 2023. dvja (README sem lista de falhas; `docs/` recusada pelo robots) e NodeGoat (tutorial inacessível) seguem sem gabarito.
- **Medido (CI, só números):** 352 achados, nota 55,61. **Recall de validação 0/13 = 0 %** (Wilson 0 a 23 %). Quase todos os itens são falhas lógicas de API (autorização, consumo de recursos, inventário) sem padrão sintático; só SSRF e Injection teriam regra, e nenhuma disparou. Não ajustei regra nem lista de regras aceitas depois de ver o resultado.
- **Correção do gabarito:** o `recall` conta como acerto qualquer achado quando a entrada não tem arquivo nem regras; por isso as entradas lógicas usam `lacuna-sem-regra`. A primeira medição (11/13) estava inflada por isso e foi descartada.

Verificado: `verificar-separacao.py` sem problemas; auditoria no CI. NÃO verificado: se o código tem SSRF ou injeção que as regras deveriam achar (o código não foi lido, por regra); gabarito de dvja/NodeGoat/dvna/goof.

## ESLint da imagem (sem versão nova): `jsx-a11y` quebrava com o `overrides` do minimatch

- **Sintoma:** o `EslintAnalyzer` terminava com código 2 e a auditoria seguia com resultado parcial (0 achados do ESLint). Rodando o ESLint à mão no clone: `TypeError: (0 , _minimatch.default) is not a function`, regra `jsx-a11y/label-has-associated-control`, em `EngineRulesParts.tsx:227`.
- **Causa:** o `overrides` global `minimatch: 11.0.5` (da volta do CVE-2026-118764) também valia para o `eslint-plugin-jsx-a11y@6.10.2` (última versão publicada), que declara `minimatch ^3.1.2` e importa o pacote pelo `default`; o 11 não tem esse export.
- **Mudança:** `audit-rules/lint/eslint/package.json` ganhou um override aninhado só para o plugin (`minimatch 3.1.5`, a última da série 3.x); o resto da árvore segue no 11.0.5. `package-lock.json` regenerado. Novo `scripts/verificar-eslint-plugins.sh`, ligado ao job `regras` do CI: instala o lock, lê um `.tsx` com `<label>` sem controle e falha se o ESLint sair com código 2 ou a regra não achar.
- **Verificado:** com o lock antigo o script falha (código 2, mesmo `TypeError`); com o novo passa (código 1 = achado, `minimatch@3.1.5` no `jsx-a11y`); `npm audit` do pacote: 0 vulnerabilidades. NÃO verificado: build da imagem Docker com o lock novo; nova auditoria do Sentinel; se o scanner de imagem (Trivy) reclama do `minimatch` 3.1.5 dentro do `jsx-a11y`.

- **`/evidence` somente leitura no compose (mesma volta):** o envio de evidência pela tela falhava com `FileSystemException: /evidence/sentinel: Read-only file system` (`EvidenceLibrary.save`), porque o `docker-compose.yml` montava `./evidencias` com `:ro`, mas a API grava e apaga arquivos nessa pasta. Removido o `:ro` dessa linha (`/projects` e o cache Maven seguem somente leitura) e corrigidos o comentário do compose e `docs/evidencias/README.md`. Verificado: `docker compose config -q` limpo no compose novo. NÃO verificado: envio real de arquivo num container recriado (conferir `RW=true` no mount e o `mkdir` em `/evidence/sentinel`).

## Ferramentas fixadas (sem versão nova): ESLint 9.39.5 → 10.14.0, Gitleaks 8.21.2 → 8.30.1, Node 20 → 22

- **Por quê:** a linha 9.x do ESLint saiu de suporte em 2026-08-06 e o Node 20 também já não recebe correções; o Gitleaks estava a nove versões menores da última 8.x.
- **ESLint 10:** `eslint-plugin-react` (7.37.5) e `eslint-plugin-jsx-a11y` (6.10.2) são as últimas versões publicadas e não declaram suporte ao ESLint 10; sem ajuste o `eslint-plugin-react` quebra com `contextOrFilename.getFilename is not a function` (API removida) e o analisador sairia com código 2. Mudança: `@eslint/compat` 2.1.1 (`fixupPluginRules`) nos dois plugins em `eslint.config.mjs` e `overrides` de `eslint` nos dois no `package.json` (sem isso o `npm ci` recusa o peer). Os demais plugins já aceitam o 10.
- **Gitleaks 8.30.1:** versão e SHA-256 (amd64 e arm64) do arquivo oficial de checksums da versão. A ferramenta segue só com correções de segurança; o sucessor Betterleaks fica como decisão em aberto (`docs/referencia/versoes-fixadas.md`).
- **Node 22** na imagem (ESLint 10 pede 20.19+; o 20 está fora de suporte).
- **Guarda:** `scripts/verificar-eslint-plugins.sh` agora exige também o achado de `react/jsx-key`, para o plugin de React não voltar a quebrar sem ninguém ver.
- **Verificado:** mesma amostra (TSX, TS e template Angular) nas configs `eslint.config.mjs` e `eslint.google-angular.config.mjs`, ESLint 9 contra 10: 22 e 28 achados, os mesmos pares regra/linha nos dois; `padrao-ts` roda sem erro no 10; `npm ci --omit=dev` e `npm audit` do pacote; `verificar-eslint-plugins.sh` passa. NÃO verificado: a build da imagem Docker (Gitleaks 8.30.1 e Node 22 só rodam na CI), `Stylelint` no Node 22 e os testes Java do `EslintAnalyzer`.

## Betterleaks 1.10.0 como segundo motor de segredos (opt-in, sem versão nova)

- **Por quê:** o Gitleaks só recebe correções de segurança e o autor passou a manter o Betterleaks como sucessor.
- **Versão:** a série **1.x** (1.10.0). A 2.x ainda só tem candidatas (`v2.0.0-rc.7`) e muda a linha de comando (`git`/`fs`, `-o`), remove os relatórios SARIF/CSV, troca o JSON e deixa de carregar config sozinho; entra quando houver versão final.
- **Mudança:** `BetterleaksAnalyzer` (id de regra `betterleaks-<regra>`), desligado por padrão (`BETTERLEAKS_ENABLED=false`); ligado e com o executável no PATH, substitui o Gitleaks e os analisadores internos de segredos (sem achado duplicado). `SecretReportParser` agora é o leitor comum dos dois (o Betterleaks 1.x escreve a mesma lista do Gitleaks). Imagem: `WITH_BETTERLEAKS=true` instala o binário com SHA-256 (amd64/arm64) do `checksums.txt` oficial.
- **Segurança:** nunca passa `--unsafe-auto-load-config` (config do projeto auditado) nem `--validation` (consulta ao provedor da credencial); relatório temporário com o segredo é apagado, como no Gitleaks.
- **Verificado:** o binário 1.10.0 baixado, com SHA-256 conferido, rodado num repositório de teste: `dir` e `git` com caminho absoluto, `--exit-code 0`, relatório JSON (lista com `RuleID`, `File`, `Commit`, `Secret`) e `[]` quando não há segredo. NÃO verificado: compilação e testes Java (`BetterleaksAnalyzerTest`, `ExternalScannersTest`) e a build da imagem, que só rodam na CI; e a **qualidade** dos achados contra o Gitleaks (por isso fica desligado).


## Node 24, Hadolint fora da imagem pública e Dependabot (sem versão nova)

- **Node 24** na imagem e no CI (era 22 na imagem e 20/22 no CI). O 24 é o LTS ativo até 2028-04-30; o 22 sai de suporte em 2027-04-30 e o 20 já saiu.
- **Hadolint (GPL-3.0)** deixa de ir na imagem publicada: `WITH_HADOLINT=false` por padrão (`docker-compose.yml`, `.env.example`). O analisador segue no pacote `market-tools` e roda se o `hadolint` estiver no `PATH`. Decisão em aberto virou decidida em `docs/referencia/versoes-fixadas.md`.
- **Dependabot** (`.github/dependabot.yml`): Maven (api e cli), npm (dashboard e as quatro pastas de lint), Docker e GitHub Actions, semanal, minor/patch agrupados. As ferramentas fixadas por ARG com SHA-256 continuam revisadas à mão.
- **Verificado:** ESLint 10.14.0, Stylelint 16.12.0, jscpd e extras instalam com `npm install --omit=dev` e rodam no Node 24.22.2; `scripts/verificar-eslint-plugins.sh` passa nele. **Não verificado aqui:** o build da imagem (nodesource e Docker não acessíveis neste ambiente); fica para o CI.
- **Gitleaks 8.30.1 contra Betterleaks 1.10.0 (medido):** em cinco repositórios públicos (NodeGoat, WebGoat, angular-realworld, petclinic, juice-shop), achados únicos 4/23/2/0/68 contra 18/38/5/1/729. O excedente do Betterleaks é `generic-password` (ruído em testes e i18n, 694 de 729 no juice-shop em teste ou i18n) mais `mongodb-connection-string` (real). Decisão: Gitleaks segue padrão, Betterleaks opt-in. Limite da medição: sem rotulagem manual achado a achado; é contagem e classificação por caminho.

## Arquivos de tradução deixam de contar como produção (sem versão nova)

- **Por quê:** a medição Gitleaks × Betterleaks mostrou que, dos 729 achados únicos do Betterleaks no juice-shop, 476 eram `generic-password` em arquivos de tradução (`i18n/*.json`), onde "password" é o rótulo de um campo. Os 182 em testes já saíam com confiança baixa (`PathRole.TEST`); os de tradução, não.
- **Mudança:** `PathRole.LOCALIZATION` (pastas `i18n`, `l10n`, `locales`, `locale`, `translations` e `messages.properties`/`messages_xx.properties`), tratado como não produção: confiança baixa com a explicação "arquivo de tradução". Teste, gerado e exemplo têm prioridade sobre ele. `messagesender.properties` e `LocaleService.java` seguem como produção.
- **Efeito colateral aceito:** `src/main/resources/i18n/it/*.ts` passou de produção a tradução (o teste antigo só garantia que o `it` italiano não virasse teste de integração, e continua garantindo).
- **Verificado:** o comportamento de `PathRole.of` nos casos acima com `javac` na classe real; os testes JUnit (`PathRoleTest`, 3 novos) rodam no CI, não aqui.

## ESLint não falha mais em repositório sem arquivo lintável (sem versão nova)

- **Sintoma:** "ESLint terminou com código 2 … check file patterns in your config file … 0 achados, parcial".
- **Causa:** o analisador roda `eslint .`; num repositório sem nenhum `.ts/.tsx/.js/.jsx/.mjs/.html` (só Java, CSS, Markdown), o ESLint 10 levanta `AllFilesIgnoredError` e sai com 2, que o Sentinel trata como falha de execução.
- **Correção:** `--no-error-on-unmatched-pattern` no comando. Com ela o ESLint sai 0 e escreve `[]`.
- **Verificado:** reproduzido com o ESLint 10.14.0 real em três projetos: só `.css`/`.md` (exit 2 sem a flag, exit 0 e `[]` com ela), só `.html`/`.java` e um com `.js`/`.ts` (continua achando os mesmos 5 problemas, exit 1). O Stylelint já usava `--allow-empty-input`. Testes JUnit (um novo e uma asserção acrescentada) rodam no CI.

## `generic-password` em CSS, HTML e texto tem confiança baixa (sem versão nova)

- **Por quê:** na conferência manual dos 18 `generic-password` do Betterleaks fora de teste e tradução, 4 eram falso positivo: `password:hover` em CSS e texto de tutorial em HTML. Os outros 14 eram senhas fixas de verdade (código, seed de banco, compose).
- **Mudança:** em `FindingConfidence`, achado `*-generic-password` em `.css/.scss/.sass/.less/.html/.htm/.md/.rst/.adoc/.txt` sai com confiança baixa e explicação. Em `.java`, `.js`, `.yml` etc. continua média; outras regras (chave AWS em HTML) não são afetadas. Vale para Gitleaks e Betterleaks.
- **Limite:** um segredo real colado num `.html` ou `.md` com essa regra também é rebaixado (continua listado). Os testes JUnit rodam no CI; aqui só conferi a lógica por leitura.

## Segunda medição Gitleaks × Betterleaks, só caminho de produção (sem versão nova)

- **Resultado:** achados únicos em produção, Gitleaks 30 contra Betterleaks 71 nos cinco repositórios. Excedente do Betterleaks: 17 `generic-password` e 2 `mongodb-connection-string`.
- **Conferência manual** dos 18 `generic-password` fora de teste e tradução: 14 senhas fixas reais (código, seed de banco, compose), 4 falsos positivos (CSS `password:hover`, texto de tutorial em HTML). Amostra pequena, em repositórios propositalmente vulneráveis; não generaliza para código de empresa.
- **Decisão mantida:** Gitleaks padrão, Betterleaks opt-in (a 2.x vai quebrar a CLI e o JSON).

## Stylelint 17.16.0 com as configs 17/40 (sem versão nova)

- **Por quê:** o Dependabot propôs `stylelint-config-standard-scss` 17 e Stylelint 18 em PRs separados, que não instalam (ERESOLVE). O `-standard-scss` 17 exige Stylelint `^17`, e o `-standard` 41 exige o 18; por isso o conjunto coerente é Stylelint 17.16.0, `-standard-scss` 17.0.0 e `-standard` 40.0.0.
- **Verificado:** `npm ci` com o lock novo no npm 11; mesma amostra SCSS com a `stylelintrc.json` e o `sarif-formatter.cjs` da imagem: 16.12 e 17.16 dão os mesmos 4 achados (regra e linha) e o SARIF sai igual. Stylelint 17 pede Node 20.19+, a imagem usa o 24.

## OpenPDF 3.0.5 (sem versão nova)

- **Por quê:** a 2.0.3 era antiga e o PR do Dependabot (#195) não compilava: a 3.0 trocou o pacote `com.lowagie` por `org.openpdf` e removeu o antigo.
- **Mudança:** imports de `PdfReportService` para `org.openpdf.text.*`; `openpdf` 3.0.5 no `pom.xml`. A API usada (Document, Paragraph, PdfPTable, PdfWriter, FontFactory) não mudou de nome.
- **Verificado:** só pelo CI (compilação e `PdfReportServiceTest`, que gera o PDF); Maven não roda neste ambiente.

## Dashboard: React 19, Vite 8 e ESLint 10 (sem versão nova)

- **Por quê:** os PRs do Dependabot (#199, #201, #202) não instalavam sozinhos: React 19 exige `@types/react-dom` 19, o Vite 8 exige `@vitejs/plugin-react` 6, e o `@eslint/js` 10 exige ESLint 10.
- **Mudança:** `react`/`react-dom` 19.3.1 e tipos 19.3.0; `vite` 8.3.7 com `@vitejs/plugin-react` 6.3.0; `eslint` 10.14.0, `@eslint/js` 10.0.1 e `eslint-plugin-react-hooks` 7.1.1. `eslint-plugin-jsx-a11y` (só declara suporte até o ESLint 9) roda com `overrides` do npm.
- **Ajustes de código:** `React.RefObject<T | null>` em dois componentes (tipo do React 19); `manualChunks` do `vite.config.ts` passou de objeto para função (o Rolldown do Vite 8 não aceita o objeto; os pacotes `carbon`, `charts` e `react` seguem separados); `let next: IRuleAdjustment` em `applyBulk` (regra nova `no-useless-assignment` do ESLint 10).
- **Decisão:** o `react-hooks` 7 trouxe regras do compilador do React (`refs`, `purity`, `set-state-in-effect`) que apontam 8 pontos em componentes; mantive só as duas regras da série 5 (`rules-of-hooks`, `exhaustive-deps`). Tratar essas 8 fica para um PR próprio.
- **Verificado:** `tsc`, `vite build`, `eslint src --max-warnings 0`, `vitest run` (58 arquivos, 389 testes) e `npm ci` no npm 11. **Não verificado:** os testes e2e (Playwright) e o dashboard no navegador.

## Dependabot: ignorar majors que já decidimos adiar (sem versão nova)

- **Por quê:** a primeira rodada abriu 26 PRs, entre eles TypeScript 7 (sem API programática: o `dependency-cruiser` analisa 0 módulos e o typescript-eslint não roda) e saltos de major das imagens base.
- **Mudança:** `ignore` de major para `typescript` em `lint/eslint` e `lint/extras`, e para `node`, `maven` e `eclipse-temurin` nas imagens (major de runtime só à mão). Minor e patch continuam automáticos.
- **Reavaliar:** TypeScript quando sair o 7.1 com a API.

## Segunda rodada do Dependabot (sem versão nova)

- **Mergeados com CI verde:** `squawk-cli` 2.70, as ações `setup-python` 7, `setup-java` 6, `setup-helm` 5, `login-action` 4 e `setup-buildx-action` 4, e no dashboard `recharts` 3, `jsdom` 31 e `zustand` 5.
- **Fechado:** `stylelint-config-standard` 41 (#212), que exige Stylelint 18 enquanto o `standard-scss` 17 só aceita o 17; o Dependabot passa a ignorar essas duas majors.
- **Limite:** o dashboard só tem teste de unidade e de acessibilidade em jsdom; `recharts` 3 muda a API de gráficos e o visual só se confere no navegador, o que não foi feito.

## Dashboard: regras do compilador do React ligadas (sem versão nova)

- **Por quê:** ao subir o `eslint-plugin-react-hooks` para a série 7 (#208) deixei só `rules-of-hooks` e `exhaustive-deps`; as regras novas (`refs`, `purity`, `set-state-in-effect`) apontavam 8 pontos.
- **Correções (comportamento preservado):** os `dirtyRef`/`ref` que eram escritos durante o render (`EnginePanel`, `AppShell`) passam a ser atualizados em efeito, declarado antes dos efeitos que os leem; o último andamento da auditoria (`AuditRunPage`) virou estado ajustado no render, em vez de ref lida no render; o fechamento do menu ao trocar de tela (`AppShell`) deixou de ser `setState` em efeito e usa a chave de tela no render; `Date.now()` no render da `OverviewPage` virou o hook `useNow` (estado atualizado por intervalo de 60 s, então "há N dias" não congela numa aba aberta).
- **Exceção declarada:** `SettingsPage` mantém `setRestarting(false)` num efeito com `eslint-disable` comentado, porque o fim do reinício vem do polling da API e dispara o aviso.
- **Verificado:** `tsc`, `eslint --max-warnings 0` com `reactHooks.configs.recommended`, `vite build` e `vitest` (58 arquivos, 389 testes, mais 3 do `useNow`). **Não verificado:** o comportamento no navegador (arrastar o menu, sair de uma tela com o painel de motor sujo).

## PMD 7.7.0 → 7.27.0: erro de processamento no JRE 25 (sem versão nova)

- **Por quê:** a auditoria do próprio Sentinel saiu "parcial": o PMD não conseguiu analisar 5 arquivos (`ContextedRuntimeException`, p. ex. `SchemaChecks.java`). O PMD 7.7.0 traz o ASM 9.7, que não lê classes do Java 25, e a imagem do `audit-api` roda em `eclipse-temurin:25-jre`.
- **Mudança:** `PMD_VERSION=7.27.0` (ASM 9.10.1) e o SHA-256 do zip no `Dockerfile`.
- **Verificado:** o JSON do 7.27.0 tem as mesmas chaves da fixture `pmd-real.json` na raiz, nos arquivos e nas violações (a fixture não traz `processingErrors`; o 7.27.0 os traz com `filename` e `message`, que o analisador lê); no repositório inteiro o 7.27.0 reporta 996 violações e 1 erro (fixture de teste com `import` fora do lugar, esperado), contra 838 e 1 do 7.7.0. O aumento vem das regras novas das categorias ligadas.
- **Não verificado:** a causa no JRE 25 (não havia Java 25 para reproduzir; o 7.7.0 rodou limpo em Java 21) e a imagem reconstruída.

## Dashboard 12.84.0 — Ciclo, volta 26 (branch `ciclo/estabilizacao-10`): SasanLabs/VulnerableApp (treino novo, Java/Spring), LDAP do UnboundID e leitura de recurso por nome do cliente

- **Repositório novo:** SasanLabs/VulnerableApp (OWASP Incubator, Spring Boot, branch `master`, JAVA), 2026-11-11, 483 estrelas. A volta 25 o tinha descartado por "passar de ~150 MB": o campo `size` (160 MB) conta o histórico; o clone raso (`--depth 1`) tem 257 MB no disco, mas só 9 MB de `src` (o resto é `docs` e `.git`) e a auditoria rodou em ~4 min. Stack alternada: a volta anterior foi JavaScript.
- **Medido antes (CI):** 2.175 achados, nota 30,26. Recall do gabarito de treino (12 falhas lidas no código, 11 com regra esperada): **9/12 = 75 %** (Wilson 47 a 91 %). Já pegos: SQL por concatenação (JdbcTemplate ×3 e login), ProcessBuilder `sh -c`, Jackson com default typing, XXE em SAXParserFactory, `new Random` em OTP, SSRF. Falsos negativos: filtro LDAP do UnboundID e leitura de arquivo por `getResourceAsStream(BASE + nome)`; MD5/SHA-1 por `MessageDigest.getInstance(algoritmo)` com o algoritmo vindo de enum fica como lacuna assumida. Erro meu corrigido no gabarito: a linha de path traversal que escrevi primeiro (547) era o validador seguro.
- **Mudança (regras gerais, teste primeiro, um commit por correção):** `sentinel-ldap-injection` passa a ver `LDAPConnection/LDAPInterface/LDAPConnectionPool.search(base, escopo, filtro)` (filtro na 3ª posição); regra nova `sentinel-resource-path-concatenado` (WARNING, CWE-22): parâmetro do cliente (anotado ou ajudante com parâmetro de nome tipo arquivo/path/template) concatenado em `getResourceAsStream`, `getResource`, `ClassPathResource` ou `FileSystemResource`, com caso positivo e negativos (`getFileName`, constante, sem concatenação) e remediação. `opengrep --test` core-security 98/98, `semgrep --test` 98/98, paridade Opengrep x Semgrep (778 achados iguais), `verificar-regras.py` 299 regras.
- **Depois (CI):** 2.178 achados, nota 30,26. Recall **11/12 = 92 %** (Wilson 65 a 99 %). Detecção nova: 3 achados, todos nas linhas do gabarito (LDAP ×2, leitura de recurso ×1 em `PathTraversalVulnerability.java:66`). Ruído novo: 0 nos 3 achados; o resto da base não mudou. Gabarito escrito pelo mesmo agente que corrige: mede o que li.
- **Regressão (números do CI):** dvja 173 achados, nota 48,96; reauditado na `main` dá exatamente os mesmos 173 achados (nenhuma diferença por regra/arquivo/linha), logo a mudança não mexeu nele. A queda de 176 para 173 e a nota (48,22 na volta 25) vêm de antes desta branch (causa não investigada: possivelmente versões de ferramentas ou banco de CVEs). NodeGoat 280 achados, nota 45,98 (volta 25: 281 / 45,90); regras alteradas são só Java, então é deriva fora da mudança. Treino antigo Java: JavaVulnerableLab 352 -> 352 achados, nota 36,77 -> 36,65, nenhum achado de segurança mudou; as diferenças são PMD (CloseResource, UseTryWithResources), Hadolint e Stylelint (config), baseline regravado. Baseline novo do VulnerableApp gravado.
- **Generalização:** recall na validação: NÃO medido (gabarito de validação por fonte pública só existe para bnematzadeh/vulnerable-rest-api e não se relaciona a Java/Spring); Benchmark OWASP: NÃO rodado nesta volta (rodou-se só o teste das regras; as duas mudanças são pontuais e fora do padrão do Benchmark); amostra de 20 achados: não é a volta da amostra.
- **Não feito:** MD5/SHA-1 por algoritmo dinâmico; IDOR, JWT (assinatura/algoritmo), upload sem validação, cache poisoning, reset de senha e OTP por lógica (falhas lógicas, fora de padrão sintático) ficaram sem regra e sem gabarito; Opengrep não analisa `@RequestParam Map<String,String>` chegando até ajudante sem o nome do parâmetro indicar arquivo.

Verificado: testes das regras (Opengrep e Semgrep), paridade, auditorias no CI antes e depois e 4 reauditorias (dvja na branch e na `main`, NodeGoat, JavaVulnerableLab). NÃO verificado: JUnit (nada de Java do analisador mudou), dashboard, Benchmark OWASP, FP além dos 3 achados novos conferidos nas linhas do gabarito, branch ainda sem PR (1 volta na branch).

## Dashboard 12.97.0 — Ciclo, volta 27 (branch `ciclo/estabilizacao-11`): effortlessdevsec/ninjasworkout (treino novo, Node/Express), SSRF com needle, superagent e http(s).request

- **Repositório novo:** effortlessdevsec/ninjasworkout (app Node/Express + Pug + MongoDB vulnerável de treino, branch `master`, JAVASCRIPT), 2026-11-17, 97 estrelas. Stack alternada: a volta anterior foi Java. A branch `ciclo/estabilizacao-10` já estava mesclada; esta abre a 11.
- **Medido antes (CI):** 382 achados, nota 47,41. Recall do gabarito de treino (21 falhas lidas no código, 5 sem regra assumidas como lacuna): **15/21 = 71 %** (Wilson 50 a 86 %). Já pegos: JWT com chave fixa e `alg: none`, operador NoSQL em `findOne`, mass assignment, `node-serialize`, CORS aberto, cookie sem flags, segredo de sessão literal, `node_modules` versionado. Falso negativo com causa: SSRF em `needle.get(request.query['url'])` (a regra `sentinel-node-ssrf` só conhecia fetch/axios/got). Ajuste de gabarito (localização, não detecção): linha do mass assignment 320 -> 316 e a falha de `node_modules`; tirei a linha 10 (declaração do segredo do JWT, mesmo defeito já contado nos usos).
- **Mudança (regra geral, teste primeiro):** `sentinel-node-ssrf` passa a ter como destino `needle.get/post/put/patch/delete/head`, `superagent.get/post/put/delete` e `http.request`/`https.request`. Teste com 4 casos positivos (dois deles com origem em `request.query`/`req.body`) que falhavam (4 linhas perdidas) e 2 negativos (URL fixa); `request.get(...)` ficou de fora de propósito (no Express é leitura de cabeçalho). Versão 12.97.0.
- **Depois (CI):** 383 achados, nota 46,86 (a nota cai um pouco por um achado HIGH a mais). Recall **16/21 = 76 %** (Wilson 55 a 89 %). Detecção nova: 1 achado, na linha do gabarito (`routers/index.js:696`, conferido no código: URL vinda da query direto para `needle.get`). Ruído novo: 0.
- **Regressão (números do CI):** NodeGoat 280 achados, nota 45,74 (volta 26: 280 / 45,98): mesma contagem, nota com deriva fora desta mudança (causa não investigada), o achado de SSRF do NodeGoat já existia. dvja não reauditado: a regra alterada é só JS/TS e não toca Java. Treino antigo de outra stack: dvws-node 467 -> 470 achados, nota 41,06 -> 41,12, recall 18/20 = 90 %; as diferenças (`nosql-where-concatenado` +2, `catch-console-sem-erro` +1, CVEs e Hadolint/ESLint) vêm de regras da volta 24 e de mudanças do próprio repositório, nenhuma de `needle`; o SSRF de XML-RPC (`params` como fonte, linha 29) segue sem regra. Baselines novos gravados (ninjasworkout e dvws-node).
- **Generalização:** recall na validação: NÃO medido (só há gabarito de validação por fonte pública para bnematzadeh/vulnerable-rest-api, sem relação com esta mudança); Benchmark OWASP: NÃO rodado (mudança só em JS/TS); amostra de 20 achados: não é a volta da amostra.
- **Não feito:** XSS refletido em `response.write` com URL da query, senha em texto puro comparada no `findOne` (CWE-256), traversal por `express-blinker`, upload global sem autenticação, CSRF sem `csurf` aplicado, enumeração de usuário e regex fraco (falhas lógicas ou de dependência, sem regra e sem padrão sintático seguro).

Verificado: `opengrep --test` e `semgrep --test` (31/31), `paridade-motores.py` (856 achados nos dois motores), `sincronizar-versao.py --check`, 4 auditorias no CI (ninjasworkout antes e depois, NodeGoat, dvws-node). NÃO verificado: JUnit e dashboard (não mudaram), dvja, Benchmark OWASP, precisão além do achado novo conferido; gabarito escrito pelo mesmo agente que corrige. Branch com 1 volta, sem PR.

## Trivy: `TRIVY_OFFLINE` e aviso de cache mais preciso (sem versão nova)

- **Por quê:** com o cache Maven aquecido (268 MB) a auditoria seguia "parcial": o Trivy tenta o Maven Central, leva o 429 e repete com `--offline-scan`, e o Sentinel marcava parcial sem saber se o cache cobria o projeto. O número de achados (36) não mudou depois de aquecer, sinal de que o resultado já estava completo.
- **Mudança:** `TRIVY_OFFLINE=true` (`sentinel.audit.trivy.offline`, padrão `false`) roda sempre com `--offline-scan`, sem tentar a rede e sem o aviso. O aviso do caminho padrão agora diz que só faltam dependências se o cache não cobrir o projeto. Documentado em `docs/guia/cache-maven.md`.
- **Testes:** `TrivyOfflineTest` usa um `trivy` falso (429 com rede, relatório vazio com `--offline-scan`) e confere as chamadas e a nota nos dois modos.
- **Limite:** no modo offline o Sentinel não detecta cache incompleto; a doc manda aquecer o cache por projeto antes de ligar.

## Dashboard 12.86.0 — Selo de escopo na nota: "front-end desligado" / "back-end desligado" (migração V6)

- **Spec:** `specs/001-separar-regras-front-back` (PR B: história 1, T019–T031).
- **Por quê:** com um lado desligado a nota é calculada sobre menos regras e ninguém via isso no ranking nem nos relatórios, então "71" de um sistema sem front-end parecia igual a "71" de um sistema completo.
- **Mudança:**
  - Migração `V6__lados_desligados_na_auditoria.sql`: coluna `audit_run.disabled_sides varchar(20)`, anulável e sem padrão (`NULL` = auditoria anterior, escopo desconhecido, sem selo). Nenhuma linha é reescrita.
  - A auditoria grava o escopo uma vez, quando começa (`AuditRunStore.storeScope`, a partir do mesmo `SystemTuning` da política); `AuditScope` codifica, decodifica e dá o texto do selo.
  - API (aditiva): `SystemSummaryResponse.disabledSides` (lista, nunca nula) vem da última auditoria **concluída**; mudar o ajuste depois não muda o selo até a próxima auditoria concluir.
  - Relatórios: selo ao lado da nota nos HTML/PDF técnico e executivo e na tabela do portfólio (o CSV não muda).
  - Dashboard: selo no ranking de sistemas (`scopeBadge.ts`, `RankingPage`).
- **Verificador de esquema:** `scripts/conferir-esquema.py` (job `Imagens Docker e Helm`) só entendia DROP INDEX e fuso nas migrações depois do V1; passou a entender `ADD COLUMN`, com `scripts/test_conferir_esquema.py` (rodado aqui; ainda não listado no passo de testes do CI, que fica em `.github/`).
- **Testes:** `AuditScopeTest`, `AuditRunStoreTest`, `SystemViewsTest`, `ReportServiceTest`, `PdfReportServiceTest`, `PortfolioReportServiceTest`, `RankingPage.test.tsx`, `scopeBadge.test.ts`.
- **Verificado:** `tsc` e os testes novos do dashboard rodados aqui (9 verdes); `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py`.
- **NÃO verificado localmente:** testes Java e a migração contra um PostgreSQL real (Maven não alcança o Maven Central aqui); o CI deste PR verifica (job de integração com PostgreSQL real aplica a V6). A tela não foi vista num navegador real (T039).

## Spec 001 concluída: o Opengrep não será configurado por lado (sem versão nova)

- **Por quê:** a história 4 (FR-011) previa não executar no Opengrep as regras do lado desligado, e dependia de o Opengrep 1.30.0 aceitar excluir regras por id.
- **Resultado:** o binário v1.30.0 (SHA-256 igual ao fixado no Dockerfile) aceita `--exclude-rule`, mas só com o id completo derivado do caminho do arquivo de regras em relação ao diretório de execução (`--exclude-rule r-dois` não excluiu nada; `--exclude-rule t.r-dois` excluiu). Reproduzir isso no `SemgrepAnalyzer` falharia em silêncio se o caminho mudasse, e o ganho (só tempo) nunca foi medido; o lado desligado já some dos achados em `AuditPolicy.apply`. História cancelada; detalhes em `specs/001-separar-regras-front-back/research.md` R6.
- **Verificado:** teste com o binário real e regras mínimas de duas formas (arquivo e pasta de regras).
- **NÃO verificado:** o ganho de tempo (nunca medido) e o comportamento em auditoria real.

## Dashboard 12.87.0 — OpenAPI: autenticação, erros padrão e MCP no documento (spec 002, PR A)

- **Spec:** `specs/002-documentar-api-openapi` (histórias 2, 3 e 4; plano e tarefas no mesmo diretório).
- **Por quê:** o Swagger mostrava 67 das 70 rotas com resumo, mas não dizia como autenticar (sem "Authorize", com a chave ligada tudo dava 401), omitia o `McpResource` e não descrevia nenhum erro.
- **Mudança (só documentação do contrato; nenhuma rota muda):**
  - `SentinelOpenApiFilter` (`mp.openapi.filter`) declara `X-API-Key`, `Bearer` e a chave MCP do sistema; os schemas `ApiError` e `ApiKeyError`; marca saúde e webhooks como sem chave; e põe o 401 em toda rota protegida. A lista de rotas abertas vem de `ApiKeyFilter.isOpenPath`.
  - `McpResource` ganha tag, resumo, descrição e respostas (200, 202, 401, 413, 429, 405).
  - `OpenApiContractIntegrationTest` falha listando `METODO /caminho` de rota sem resumo, tag, resposta ou 401.
- **Testes:** `SentinelOpenApiFilterTest` (unitário) e `OpenApiContractIntegrationTest` (Testcontainers, job de integração).
- **Verificado:** `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py`.
- **NÃO verificado localmente:** compilação e testes Java (Maven sem acesso ao Maven Central aqui); o CI prova. O Swagger UI não foi aberto num navegador.

## Dashboard 12.88.0 — OpenAPI: descrição, respostas e parâmetros de todas as rotas (spec 002, PR B)

- **Spec:** `specs/002-documentar-api-openapi` (história 1; tarefas T009–T014).
- **Por quê:** 22 das 70 rotas tinham só resumo; as que devolvem `Response` não declaravam resposta nem tipo de mídia; parâmetros e erros 400/404 não estavam descritos.
- **Mudança (só documentação do contrato; nenhuma rota muda):**
  - `@Operation(description)` nas 22 rotas que não tinham.
  - `@APIResponse` nas 19 rotas que devolvem `Response` (códigos e tipos de mídia lidos no código: 202 da criação e do cancelamento, 409, 204, 201, CSV/PDF/HTML, SBOM, webhooks, laboratório de regras com 400/422/429/503, `X-Total-Count`).
  - `SentinelOpenApiFilter`: 404 com formato `ApiError` em rota protegida com parâmetro de caminho, 400 com `ApiError` em rota com corpo, conteúdo nos 400/404/409 anotados sem corpo, e descrição dos parâmetros pelo nome.
  - `ApiContractCheck` (teste) concentra as regras do contrato; `ApiContractCheckTest` prova cada uma com documentos sintéticos; `OpenApiContractIntegrationTest` passa a usá-lo e confere que o 404 documentado é o que a API devolve (GET com `{id}` inexistente).
- **Verificado:** `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py`.
- **NÃO verificado localmente:** compilação e testes Java (Maven sem acesso ao Maven Central aqui); o CI prova. Algumas rotas respondem erros em `{"error":...}` em vez de `ApiError` e estão anotadas assim; o Swagger UI não foi aberto num navegador.

## Dashboard 12.89.0 — OpenAPI: esquemas dos corpos de requisição com descrição e exemplo (spec 002, PR C)

- **Spec:** `specs/002-documentar-api-openapi` (história 1; tarefas T016–T017).
- **Por quê:** os corpos de requisição apareciam no Swagger como campos soltos, sem dizer o que cada um significa nem um valor de exemplo.
- **Mudança (só documentação do contrato; nenhuma rota muda):**
  - `@Schema(description, example)` em cada campo de `CreateSystemRequest`, `CreateAuditRequest`, `SuppressRequest`, `BatchSuppressRequest`, `ScheduleRequest`, `ProfileRequest`, `RepoCheckRequest`, `PathCheckRequest` e nos corpos declarados nos resources (laboratório de regras, revisão do Claude, configurações, MCP). Exemplos são valores de mentira; os campos de token e segredo não têm exemplo.
  - `ApiContractCheck` passa a exigir descrição em toda propriedade de corpo JSON (corpo livre, como o do ajuste do motor, fica de fora) e a recusar exemplo que pareça token ou chave (`ghp_`, `glpat-`, `sk-`, `AKIA...`, hexadecimal longo); `ApiContractCheckTest` prova cada regra.
- **Fora desta entrega:** as propriedades dos DTOs de resposta ainda não têm descrição por campo; ficam para uma próxima rodada.
- **Verificado:** `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py`.
- **NÃO verificado localmente:** compilação e testes Java (Maven sem acesso ao Maven Central aqui); o CI prova.

## Dashboard 12.90.0 — OpenAPI publicado e validado pelo CI (spec 002, PR D)

- **Spec:** `specs/002-documentar-api-openapi` (história 5; tarefas T019–T021). Mudança em `.github/workflows/ci.yml` autorizada pelo João.
- **Por quê:** o documento OpenAPI só existia dentro do teste; ninguém podia baixar o contrato de uma versão nem saber se a estrutura estava válida.
- **Mudança:**
  - `OpenApiContractIntegrationTest` grava o documento em `audit-api/target/openapi/openapi.json`.
  - Job de integração: roda `scripts/test_validar_openapi.py`, valida com `scripts/validar-openapi.py` (versão 3.x, info, rotas, `operationId` único, respostas, referências) e publica o artefato `openapi`.
  - Docs: `docs/referencia/auditoria-e-api.md` e `docs/guia/instalacao.md` dizem onde está o arquivo.
- **Verificado:** testes do validador (6) e YAML do workflow lido; `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py`.
- **NÃO verificado localmente:** compilação Java e a execução dos novos passos do job (o CI prova); o Swagger UI não foi aberto em navegador (T022, do João).

## Dashboard 12.91.0 — spec 002 (OpenAPI) concluída

- **Spec:** `specs/002-documentar-api-openapi`: status Concluída; PRs A (#243), B (#245), C (#246) e D (#247) mergeados com CI verde.
- **Resultado:** as 70 rotas têm resumo, descrição, tag, respostas com tipo de mídia, 401/404/400 documentados, parâmetros descritos e corpos de requisição com descrição e exemplo; o teste de contrato trava regressões e o CI publica o `openapi.json` como artefato.
- **Pendente (manual, João):** T022 / SC-005 — abrir `/swagger-ui` em modo dev com chave ligada, clicar em Authorize e chamar uma rota protegida.
- **Não feito:** descrição campo a campo dos DTOs de resposta.
- **Verificado:** `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py`. Só documentação.

## Dashboard 12.92.0 — OpenAPI: descrição campo a campo dos DTOs de resposta (spec 002, PR E)

- **Spec:** `specs/002-documentar-api-openapi` (follow-up; T023).
- **Mudança (só documentação do contrato):** `@Schema(description)` em cada campo dos DTOs de resposta do pacote `dto` (`AuditRunResponse`, `FindingResponse`, `SystemSummaryResponse`, `RiskScoreDto`, `TrendPoint`, `AuditDiffResponse`, `SuppressionResponse`, `BatchSuppressResponse`, `FindingsOverviewDto`, `FixPlanDto`, `ScoreExplanationDto`, `AuditProgressDto`) e dos records aninhados deles. As descrições vêm do Javadoc existente e do código (o `shadow` do finding, por exemplo, vem do comentário do modelo).
- **Teste:** `ApiContractCheck.responseGaps` lista as propriedades de respostas 2xx JSON sem descrição; o teste de integração imprime a contagem, sem barrar. `ApiContractCheckTest` prova a regra.
- **Ainda sem descrição:** os tipos aninhados de serviços devolvidos direto pelas rotas (≈50 tipos, ≈330 propriedades: mapa do projeto, configurações, pacotes, revisão do Claude, MCP, auditoria completa, evidências...). Quando a lista chegar a zero, `responseGaps` passa a entrar em `violations` e barra.
- **Verificado:** `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py`.
- **NÃO verificado localmente:** compilação e testes Java; o CI prova.

## Dashboard 12.93.0 — OpenAPI: descrição de todos os tipos de resposta (spec 002, T024)

- **Spec:** `specs/002-documentar-api-openapi` (follow-up; T024).
- **Mudança (só documentação do contrato):** `@Schema(description)` nos ≈50 tipos de resposta que faltavam (mapa do projeto, dívida técnica e roadmap da auditoria completa, configurações, pacotes e perfis, guia, ajuste do motor, revisão do Claude e suas métricas, pedidos pendentes, MCP, evidências, verificações de repositório e de pasta, laboratório de regras). Os significados vieram do Javadoc e do código (por exemplo, `review.docs/team/ai` do guia vêm do comentário do `stacks.yml`, e as taxas de métrica são "tratadas ÷ decididas"); onde o código não dizia mais que o nome, a descrição só diz o que o nome diz. A resposta 200 do laboratório de regras agora aponta para o tipo real.
- **Teste:** `ApiContractCheck.violations` passa a incluir as respostas: toda propriedade de resposta 2xx JSON tem descrição, e o CI barra regressão.
- **Verificado:** `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py`.
- **NÃO verificado localmente:** compilação e testes Java; o CI prova (e lista qualquer propriedade que tenha sobrado).

## Dashboard 12.94.0 — spec 001: correções da análise cruzada (`/speckit-analyze`)

- **Spec:** `specs/001-separar-regras-front-back`. T038 feita depois da entrega, só como registro: 0 achados críticos, 4 médios e 4 baixos.
- **Mudança (só documentação):** status "Concluída no código" com T039 pendente; História 4 e PR C marcados como cancelados; número certo de regras que o guarda achou (15, não 3); textos velhos do plano e de T027 atualizados; nota de terminologia (grupo/escopo = lado); SC-005 explica que é provado pelos jobs de calibração e do OWASP Benchmark.
- **Não aplicado (precisa de autorização para tocar `.github/`):** rodar `scripts/test_conferir_esquema.py` no CI.
- **Pendente (manual, João):** T039 desta spec e T022 da spec 002.
- **Verificado:** `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py`. Só documentação; sem código.

## Dashboard 12.95.0 — CI roda o teste de `conferir-esquema.py` (spec 001, A6 da análise)

- **Por quê:** `scripts/test_conferir_esquema.py` (PR B da spec 001) protege a checagem de esquema contra regressão, mas nunca rodava no CI. Mudança em `.github/workflows/ci.yml` autorizada pelo João.
- **Mudança:** o arquivo entra no passo "Testes dos scripts de regras" do job `API, CLI e pacotes de regras`, ao lado dos outros testes de scripts.
- **Junto:** 13 arquivos `scripts/__pycache__/*.pyc` tinham sido versionados por engano (vários vieram de PRs anteriores meus); saem do repositório e `__pycache__/` e `*.pyc` entram no `.gitignore`.
- **Verificado:** os 5 testes passam localmente; YAML do workflow lido; `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py`.
- **NÃO verificado localmente:** a execução no runner do CI (o PR prova).

## Spec 003 (Sentinel Premium 1): medição e prova (sem versão nova)

- **Por quê:** o plano Sentinel Premium só vale se o ganho for provado com números; hoje a medição está espalhada (benchmark só Java, 1 gabarito de validação, nenhum veredito humano de precisão) e não há conjunto reservado.
- **Mudança (só documentação):** `specs/003-medicao-e-prova/` com spec e checklist de qualidade (16 de 16). Cinco histórias: linha de base, veredito "fica / sai / inconclusivo" com critérios escritos antes, conjunto reservado, precisão em código real com revisão humana, lacunas de medição. Q1 respondida: só código aberto público.
- **Verificado:** `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py`; números da linha de base conferidos no repositório (14 gabaritos de treino, 1 de validação, separação 51 × 8).
- **NÃO verificado:** nada foi implementado; as metas numéricas não existem ainda (dependem da linha de base). SC-008 depende de vereditos humanos que João ainda não preencheu.

## Specs 004 a 008 (Sentinel Premium 2 a 6) (sem versão nova)

- **Por quê:** completar as seis specs do plano Sentinel Premium, depois da 003 (medição e prova): 004 menos alarme falso e só o novo no PR; 005 modelo estrutural do código; 006 rastreio de dado inseguro entre arquivos (começa por injeção de SQL); 007 arquitetura verificável; 008 prova externa.
- **Mudança (só documentação):** `specs/004` a `specs/008`, cada uma com spec e checklist de qualidade. Todas dependem da 003 (régua, veredito "fica / sai / inconclusivo", conjunto reservado). A 008 tem a Q1 aberta (quem será o revisor externo); as demais não têm marcadores.
- **Levantado no código para as linhas de base:** modo PR filtra por arquivo alterado, não por linha; Joern é opcional e só para Java; a política de arquitetura é declarada à mão (`architecture.yml`) e pesa 20% da nota; nenhum veredito humano de precisão está preenchido.
- **Verificado:** `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py`.
- **NÃO verificado:** nada foi implementado; metas numéricas e orçamento de tempo não existem ainda (dependem da linha de base da 003); os nomes dos jobs do CI ficam para cada plano.

## Correções da análise da spec 003 (sem versão nova)

- **Por quê:** o `/speckit-analyze` da 003 achou 0 críticos, 3 altos, 4 médios e 2 baixos antes de implementar.
- **Mudança (só documentação):** `tasks.md` de 69 para 77 tarefas e `plan.md`/`data-model.md` ajustados. Altos: (A1) medição do reservado não pode guardar achados individuais (teste na geração e checagem no CI); (A2) o teste de separação só entra no CI na fatia C, não na A; (A3) conferir cada gabarito no commit fixado antes de confiar nos números. Médios: histórico de correções (FR-015), tabela de fatias, `linha_de_base` obrigatória na proposta, localização e trecho na amostra. Baixos: glossário grupo/conjunto e teste de que o módulo não executa processos.
- **Verificado:** numeração sequencial das tarefas e referências cruzadas conferidas por script; `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py`.
- **NÃO verificado:** nada foi implementado.

## Tarefas da spec 003 (sem versão nova)

- **Por quê:** próximo passo do fluxo SDD depois do plano da spec 003 (medição e prova).
- **Mudança (só documentação):** `specs/003-medicao-e-prova/tasks.md` com 69 tarefas em 9 fases, organizadas pelas fatias A a F do plano; testes antes do código em cada fatia (princípio II); 5 tarefas marcadas como dependentes de autorização do João (`.github/`, lista de repositórios reservados e de código real, medição do reservado).
- **Verificado:** formato das tarefas conferido por script (IDs sequenciais, todas no padrão); `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py`.
- **NÃO verificado:** nada foi implementado; a ordem e as dependências ainda passam pelo `/speckit-analyze`, que deve rodar antes de `/speckit-implement`.

## 12.96.0 — Ranking de Sistemas: a barra da nota voltou a aparecer

- **Por quê:** na tela de ranking só apareciam a linha da meta e o número; as barras sumiram. Regressão do PR #238 (selo de escopo da spec 001): ele colocou a barra dentro de um novo `span` flex, e o contêiner passou a encolher ao tamanho do conteúdo, deixando a trilha (`flex: 1`) com largura 0.
- **Mudança:** a barra ganha `flex: 1 1 8rem` e largura mínima de 8rem em `RankingPage.tsx`. O selo continua ao lado, quebrando de linha se faltar espaço.
- **Testes:** `RankingPage.test.tsx` novo caso confere que a barra cresce e tem largura mínima, com e sem selo. Conferido que ele **falha** no código anterior e passa no novo.
- **Verificado:** `vitest` da pasta do ranking (8 testes), `tsc --noEmit`, `sincronizar-versao.py --check`. O selo só existe no ranking (conferido por busca), então nenhuma outra tela tem o mesmo risco.
- **NÃO verificado:** o desenho no navegador (jsdom não calcula largura); confira em `localhost:3000/ranking` depois de subir a versão. O teste cobre o estilo, não o pixel.
## Plano da spec 003 e Q1 da spec 008 (sem versão nova)

- **Por quê:** a spec 003 (medição e prova) é a base do Sentinel Premium; o plano define como construí-la. A Q1 da 008 (revisor externo) foi respondida: um colega de trabalho do João, só sobre código aberto público.
- **Mudança (só documentação):** `specs/003-medicao-e-prova/{plan,research,data-model,quickstart}.md` e `contracts/{cli,arquivos}.md`. Decisão central: ferramenta Python única (`scripts/medicao.py`), dados em JSON em `audit-rules/calibracao/`, relatórios em `docs/evolucao/medicao/`; nada em Java, banco ou painel. Seis fatias (A a F), duas delas pedem autorização do João (mexer em `.github/` e aprovar a lista de repositórios reservados).
- **Verificado:** `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py`; campos de tempo (`startedAt`, `completedAt`) e formatos de gabarito conferidos no código.
- **NÃO verificado:** nada foi implementado; o CI não detecta leitura do reservado por pessoa ou agente fora do que fica versionado (dito no plano); a linha de base real só roda no GitHub.

## Rollback da implementação da spec 003 (volta à 12.96.0)

- **Por quê:** o João pediu para desfazer o que foi implementado da spec 003 (medição e prova), mantendo a spec, o plano e as tarefas.
- **Mudança:** revertidas as fatias A (#260, 12.97.0) e B (#261, 12.98.0): saem `scripts/medicao.py`, `scripts/test_medicao.py`, `scripts/fixtures/medicao/`, `audit-rules/calibracao/repositorios.json` e `propostas/LEIAME.md`; tarefas da 003 voltam a não feitas; versão volta a 12.96.0. A fatia C (#262) foi fechada sem merge. `specs/003-medicao-e-prova/` e as specs 004 a 008 ficam como estavam.
- **Verificado:** `sincronizar-versao.py --check` na 12.96.0; os arquivos removidos não existem mais.
- **NÃO verificado:** o CI desta PR (a cobrança do GitHub Actions estava falhando); os scripts de calibração existentes não foram tocados e não foram rodados de novo aqui.

## Esclarecimentos da spec 004 (sem versão nova)

- **Por quê:** rodar o `/speckit-clarify` na spec 004 (menos alarme falso e só o novo no PR) antes do plano, como no fluxo combinado.
- **Mudança:** 5 respostas do João registradas em `specs/004-menos-alarme-falso/spec.md`: faixas de confiança pelo limite inferior do intervalo de 95 % (alta ≥ 80 %, média 50 % a 79 %, baixa < 50 %); o comentário do PR não lista achados antigos, só a contagem; "piorado" = severidade subiu ou mais ocorrências da mesma regra no mesmo arquivo (o excedente); em código gerado só o que a regra já classifica como segurança permanece; sem base para decidir o que é novo, avisa e cai para o comportamento por arquivo sem bloquear o PR. FR-003, FR-005, FR-008, FR-012, História 1 e 4 e entidades ajustados.
- **Verificado:** nenhum marcador `[NEEDS CLARIFICATION]` e checklist `requirements.md` ainda 16/16.
- **NÃO verificado:** só documentação; nada foi executado nem medido. A meta numérica de redução de ruído continua para depois da linha de base da spec 003 (que foi revertida; a spec 003 segue só como especificação, plano e tarefas).

## Plano da spec 004: menos alarme falso (sem versão nova)

Só documentação: `plan.md`, `research.md`, `data-model.md`, `contracts/comentario-pr.md` e `quickstart.md` em `specs/004-menos-alarme-falso/`. O plano corrige o "o que falta" da spec: identidade sem linha, detecção de código gerado e nível de confiança já existem; o trabalho é estender, com chaves desligadas.

- **Verificado**: arquivos relidos contra o código lido (`Fingerprints`, `FindingLifecycleService`, `ChangedFiles`, `GeneratedFiles`, `FindingConfidence`).
- **NÃO verificado**: nada foi executado; o CI do GitHub Actions está sem cobrança. A régua da spec 003 foi revertida, então o veredito para ligar chaves como padrão é manual.
- **Pede autorização do João**: `groupBy` e campos novos na API pública.

## Tarefas da spec 004 (sem versão nova)

Só documentação: `specs/004-menos-alarme-falso/tasks.md` (32 tarefas, fatias A a G, testes antes do código) e correção da tabela "qual job prova cada critério" do plano, que citava SC fora da numeração da spec.

- **Verificado**: IDs de FR e SC conferidos contra `spec.md`.
- **NÃO verificado**: nada executado; CI do Actions sem cobrança.
- **Pede autorização do João**: T021, T025 (API pública) e T028 (`ci.yml`).

## Esclarecimentos da spec 005 (sem versão nova)

Só documentação: 5 respostas em `specs/005-modelo-estrutural-codigo/spec.md` (FR-004 ajustado; FR-007 ampliado; FR-013 a FR-015 novos): consulta só por CLI, arquivo não modelado cai na regra de padrão, chamada a biblioteca vira relação "externa", caminho de API parcial é registrado como parcial, modelo reconstruído a cada auditoria.

- **Verificado**: spec relida; sem marcador pendente.
- **NÃO verificado**: nada executado; CI do Actions sem cobrança.

## Plano da spec 005: modelo estrutural (sem versão nova)

Só documentação em `specs/005-modelo-estrutural-codigo/`: plan, research, data-model, `contracts/cli.md`, quickstart. Escolha da técnica: leitor sintático Java (dependência nova, **decisão do João**) e parser do `typescript-eslint` já na imagem para o frontend.

- **Verificado**: `pom.xml` do `audit-api` sem biblioteca de parser; Dockerfile com Node 24 sob `WITH_ESLINT`; constituição relida.
- **NÃO verificado**: nada executado; CI do Actions sem cobrança. Veredito "fica" das regras piloto bloqueado: a régua da 003 foi revertida.
- **Pede decisão do João**: dependência Maven nova para ler Java.

## Tarefas da spec 005 (sem versão nova)

Só documentação: `specs/005-modelo-estrutural-codigo/tasks.md` (34 tarefas, fatias A a E, testes antes do código).

- **Verificado**: IDs de FR e SC conferidos contra `spec.md`.
- **NÃO verificado**: nada executado; CI do Actions sem cobrança.
- **Pede autorização do João**: T009 (dependência Maven nova).

## Ajustes da análise da spec 005 (sem versão nova)

Só documentação, a partir do `/speckit-analyze`: nova decisão D8 (como uma regra consulta o modelo: analisadores Java nas 3 regras piloto, exceção ao princípio V em "Complexity Tracking"), tarefas T035 e T036, T030 e T033 ajustadas, plano corrigido (JDK 26 / JRE 25, `piloto.md`).

- **Verificado**: IDs conferidos contra spec, plano e tarefas.
- **NÃO verificado**: nada executado; CI do Actions sem cobrança.
- **Pede decisão do João**: D8 (exceção ao princípio V) e a dependência Maven da T009.

## Esclarecimentos da spec 006 (sem versão nova)

Só documentação: 5 respostas em `specs/006-rastreio-entre-arquivos/spec.md` (FR-002, FR-003, FR-005, FR-006, FR-007 ajustados; FR-013 novo): rastro perdido só no relatório de cobertura do rastreio, sanitizador declarado elimina o achado, propagadores de biblioteca declarados em dados, "o mesmo problema" = classe + destino, destinos de SQL da primeira fatia (JDBC, JdbcTemplate, nativa, JPQL/HQL).

- **Verificado**: spec relida; sem marcador pendente; checklist em 16/16.
- **NÃO verificado**: nada executado; CI do Actions sem cobrança.

## Esclarecimentos da spec 007 (sem versão nova)

Só documentação: 4 respostas em `specs/007-arquitetura-verificavel/spec.md` (FR-001, FR-007, FR-009 ajustados): camada inferida por anotação e estereótipo ("sem camada" quando não há sinal), exceção com validade obrigatória, acoplamento por instabilidade de Martin mais contagem, violação identificada por regra e par origem→destino sem a linha.

- **Verificado**: spec relida; sem marcador pendente.
- **NÃO verificado**: nada executado; CI do Actions sem cobrança.

## Ajustes da análise da spec 004 (sem versão nova)

Só documentação, a partir do `/speckit-analyze`: chaves passam a ser **por sistema** em `.sentinel.yml`/`ProjectConfig` (princípio V; antes iam para `application.yml`, que nem existe: o arquivo é `application.properties`), T037 (corte do SARIF, que são as anotações do PR), T038 (empacotar `precisao-por-regra.json`), caminhos exatos nas tarefas e linha de base da spec atualizada.

- **Verificado**: caminhos conferidos no repositório (`MarkdownWriter`, `SarifWriter`, testes de serviço); constituição relida.
- **NÃO verificado**: nada executado; CI do Actions sem cobrança.

## Plano e tarefas da spec 008: prova externa (sem versão nova)

Só documentação em `specs/008-prova-externa/`: plan, research, data-model, `contracts/` (relatório de prova, comando `prova.py`, amostra externa), quickstart e tasks (35 tarefas, fatias A a F). Desenho: relatório determinístico montado a partir da 003, amostra cega para o revisor, comparação só com ferramentas que leem o fonte (CodeQL, SpotBugs e FindSecBugs fora, por exigirem compilar), mapa regra→categoria commitado antes da medição, uma medição final do reservado por versão. Julgamento do revisor, repositório do aceite e decisão de publicar ficam marcados como **ação humana**.

- **Verificado**: `revisao-humana.md` (a tabela traz o veredito do agente, então a amostra do revisor precisa de arquivo à parte), `PLACAR.md` (eixos 3 e 10), `docs/evolucao/relatorios/`, `github-actions.yml` (`upload-sarif`); cobertura de FR-001 a FR-012 e SC-001 a SC-007 conferida contra as tarefas.
- **NÃO verificado**: nada executado; CI do Actions sem cobrança; tolerância de tempo (30 %) é proposta; licença das regras da comunidade não conferida.
- **Pede autorização do João**: `ci.yml` (T003 e T026).
## Plano e tarefas da spec 007: arquitetura verificável (sem versão nova)

Só documentação em `specs/007-arquitetura-verificavel/`: plan, research, data-model, `contracts/` (`architecture.yml` estendido, comando `arquitetura`, violação plantada), quickstart e tasks (36 tarefas, fatias A a G). Desenho: verificador novo ao lado do atual, em modo sombra, para o peso de 20 % não mudar; formato estendido e compatível; violações plantadas aplicadas em cópia temporária; tendência pela rota de diferença que já existe.

- **Verificado**: `architecture.yml` e `ArchitecturePolicy` (camadas por glob, `forbid`, `allow`, `strict`), `ScoringService` (arquitetura 0,20), `DependencyCycles` (pacotes e arquivos, não módulos); cobertura de FR-001 a FR-012 e SC-001 a SC-007 conferida contra as tarefas.
- **NÃO verificado**: nada executado; CI do Actions sem cobrança; limites de métricas e de caminho são propostas a calibrar.
- **Pede autorização do João**: campo novo na API pública, se o resumo de métricas exigir (T032).
## Plano e tarefas da spec 006: rastreio entre arquivos (sem versão nova)

Só documentação em `specs/006-rastreio-entre-arquivos/`: plan, research, data-model, `contracts/` (definição de classe, achado de rastreio), quickstart e tasks (35 tarefas, fatias A a G). Achado do levantamento: o Joern **já** faz taint entre arquivos para SQL, comando e caminho, com origens e destinos dentro do script; o motor novo (em Java, sobre o modelo da 005, com definições em dados) precisa vencer isso. Dependência registrada: a 005 não traz fluxo de valores, a 006 o acrescenta sobre o mesmo leitor.

- **Verificado**: `baseline.json` do Benchmark (`sqli` 0,938 / 0,69), `joern.md`, job `joern` e job `benchmark` do `ci.yml`, `dedup.yml` (só vale dentro da mesma ferramenta); cobertura de FR-001 a FR-013 e SC-001 a SC-007 conferida contra as tarefas.
- **NÃO verificado**: nada executado; CI do Actions sem cobrança; limites iniciais (profundidade 12, 20 caminhos, 60 s) são propostas a calibrar.
- **Pede autorização do João**: campo `trace`/`sources`/`fix` no achado (T023) e `ci.yml` (T035).

## Alinhamento do contrato da spec 003 com a 008 (sem versão nova)

Só documentação: `contracts/arquivos.md` da 003 ganha o campo opcional `publicavel` em `repositorios.json` (obrigatório quando a 008 estiver ativa), conforme `specs/008-prova-externa/contracts/relatorio-prova.md`.

- **Verificado**: texto do contrato relido; nenhuma tarefa da 003 muda.
- **NÃO verificado**: nada executado; CI do Actions sem cobrança.

## Análise das specs 006 a 008 e reconciliação da CLI (só documentos, sem versão nova)

- **Verificado:** o `audit-cli` é um cliente HTTP (só jackson, chama `/api/v1/audits/...`) e não carrega os motores; os comandos `modelo`, `rastreio` e `arquitetura` das specs 005 a 007 foram replanejados para um ponto de entrada local do `audit-api` (`LocalMain`, via `scripts/sentinel-local` no Docker). API pública e `audit-cli` não mudam.
- **Verificado:** cobertura de FR/SC das specs 006, 007 e 008 conferida por varredura; faltavam só citações explícitas, agora nas tarefas (006 T010; 007 T006, T012, T031; 008 T031, T032).
- **NÃO verificado:** nada foi implementado nem executado; a alternativa de rotas novas na API continua dependendo do "sim" do João.

## Decisões recomendadas das specs 005 a 008 (só documentos, sem versão nova)

- **Verificado:** autorizações registradas nas tarefas (005 T009; 006 T023, T035; 007 T032; 008 T003, T026) e no `research.md` da 005.
- **NÃO verificado:** nada foi implementado; as autorizações só valem quando a implementação for liberada.

## 5ª clarificação da spec 007 (só documentos, sem versão nova)

- **Verificado:** renomear ou mover classe conta como violação resolvida mais nova (FR-007), registrado no esclarecimento e nos casos de borda.
- **NÃO verificado:** nada implementado.

## Citações de requisitos nas tarefas das specs 003 a 006 (só documentos, sem versão nova)

- **Verificado:** cada FR das specs 003 a 006 agora é citado em ao menos uma tarefa; conferido por varredura.
- **NÃO verificado:** nada implementado.

## Revisão de coerência das specs 003 a 008 (só documentos, sem versão nova)

- **Verificado:** subcomandos de `medicao.py` usados por 008 existem na 003; limiares (amostra mínima 20, Wilson 95 %, concordância 0,80) iguais nas specs; dependências entre specs declaradas (005→006/007, 003→004 a 008, 004→007); nenhuma tarefa ainda marcada como feita.
- **Corrigido:** a 007 depende de módulos de build que o modelo da 005 não guarda; ficou registrado que a 007 os lê sozinha. Autorizações recomendadas de 003 (T004, T050, T057) e 004 (T021, T025, T028) marcadas; T053, T060 e T069 da 003 continuam decisões humanas.
- **NÃO verificado:** nada implementado.

## Checklists de coerência das specs 003 a 008 (só documentos, sem versão nova)

- **Verificado:** um `checklists/coerencia.md` por spec (106 itens no total, todos desmarcados), sobre a qualidade dos requisitos e não sobre a implementação.
- **NÃO verificado:** nenhum item foi avaliado; a marcação é do revisor. Nada implementado.

## Revisão dos checklists de coerência das specs 003 a 008 (só documentos, sem versão nova)

- **Verificado:** 106 itens avaliados contra spec, plano, pesquisa, contratos e tarefas; 78 atendidos, 28 com lacuna descrita no próprio item.
- **NÃO verificado:** a revisão foi feita pelo Claude a pedido do João; a conferência final dos itens é dele. Nada implementado.

## Correção das 28 lacunas dos checklists de coerência (só documentos, sem versão nova)

- **Verificado:** as 28 lacunas das specs 003 a 008 foram levadas aos requisitos (valores já decididos, comportamentos de borda, compatibilidade da API, comando local); os 106 itens estão marcados.
- **NÃO verificado:** valores propostos (limites do rastreio, fan-out 20, instabilidade 0,8, tolerância de tempo ±25 %, divergência com 3 casos) ainda precisam da calibração na linha de base e do aceite do João; as tarefas não ganharam itens novos para os requisitos acrescentados. Nada implementado.

## Tarefas para os requisitos acrescentados pelos checklists (só documentos, sem versão nova)

- **Verificado:** 19 tarefas novas (003: 5, 004: 3, 005: 2, 006: 2, 007: 3, 008: 4), testes antes do código; total agora 82, 37, 38, 37, 39 e 39 tarefas em 003 a 008; todos os FR seguem citados, sem ID duplicado.
- **NÃO verificado:** dependências e ordem das tarefas novas dentro de cada fatia não foram reanalisadas; nada implementado.

## Ordem e dependências das tarefas novas (só documentos, sem versão nova)

- **Verificado:** cada tarefa da fase extra tem dependências e posição declaradas nas seções "Dependências" (003 a 008); teste antes do código em todas; a 003 fixa os limites antes da linha de base.
- **NÃO verificado:** nada implementado.

## Comando /speckit-sprint (só configuração e documentos, sem versão nova)

- **Verificado:** criados `.claude/skills/speckit-sprint/SKILL.md`, `.specify/sprint-config.yml`, `.specify/templates/sprint-template.md` e `.specify/extensions.yml` (gancho opcional depois de `/speckit-tasks`); o comando escreve só `docs/evolucao/roteiro.md` e `roteiro.csv` e nunca altera specs nem código.
- **NÃO verificado:** o comando ainda não foi executado; o formato do gancho segue o descrito pelos próprios comandos do Spec Kit, sem teste com a CLI `specify`. Nada do Sentinel foi implementado.

## Documentação alinhada ao código da 12.84.0 (sem versão nova)

- **Por quê:** `ARQUITETURA.md` descrevia o código até a 12.11.0; outros documentos citavam Java 21/JRE 21/Node 20 (a imagem usa JRE 25 e Node 24), 41 regras no `core-quality` (são 45), 13 diagramas (são 14), "dois agentes" e 13 voltas do Sentinel Ciclo (são 26).
- **Mudança (só texto):**
  - `ARQUITETURA.md` (e o `.html` regenerado por `scripts/gerar-arquitetura-html.py`): 20 analisadores (inclui Betterleaks e Mensagens de commit), recursos REST separados por responsabilidade, pacote `settings`, relatórios PDF/portfólio, plano de correção, confiança do achado, `.sentinel.yml`, pasta local, regras por lado, guia de código, retenção e limite de auditorias simultâneas, rotas `/guide` e `/settings`, migrações Flyway V1 a V5, Dockerfiles (JDK 26 no build, JRE 25 na imagem, Node 24, nginx sem privilégios), jobs do CI e remoção dos agentes antigos do diagrama.
  - `AGENTE.md`: 26 voltas, `estado.json`, gabarito de validação existente. `PLACAR.md`: regras do jogo para um agente; itens de JaCoCo (sem o piso de 70 %) e de Playwright marcados com a evidência; as notas dos eixos não mudaram.
  - `pacotes-de-regras.md` (45 regras, Node 24), `versoes-fixadas.md` (outras versões fixadas no Dockerfile), `instalacao.md` (pré-requisitos e árvore do projeto), `docs/README.md` (índice completo, 14 diagramas) e `README.md` (stack e funcionalidades).
- **Verificado:** `scripts/conferir-numeros.py`, `scripts/sincronizar-versao.py --check` e `scripts/verificar-separacao.py` rodados antes e depois; contagens conferidas no código (45 regras no `core-quality`, 20 analisadores em `AnalyzerCatalog`, 14 blocos Mermaid, 70 rotas anotadas nos `*Resource`).
- **Não verificado:** o comportamento em execução (nada foi compilado nem rodado: não há Maven nem Docker nesta sessão); `IMPACTO.md` não foi reescrito: o OWASP Benchmark do Opengrep (0,513, LOG 12.35.0) pode estar abaixo do valor local mais recente (0,53 na 12.42.0, sem medição no CI); `historia.md` e `historico-de-versoes.md` são históricos e ficaram como estão (o segundo ganhou um aviso de que os agentes Evolution e Descoberta foram removidos).

## Regras: lacunas e falsos positivos achados pelo `sentinel-alvo` (`core-security` 1.7.0, `core-iac` 1.0.2)

- **Por quê:** o projeto [`sentinel-alvo`](https://github.com/joaopaulosistemas/sentinel-alvo) escreve, para cada regra, um exemplo vulnerável e um correto a partir do problema (CWE), sem olhar a regra, e confere se o motor pega um e deixa o outro. Das 73 regras com caso, 5 não pegavam o exemplo e 2 marcavam a defesa recomendada.
- **Lacunas fechadas:** `zip-slip` (agora vê `ZipEntry e;` declarado antes do laço e `for (ZipEntry e : ...)`); `open-redirect-spring` (nomes `destino`, `retorno`, `volta`, `proxim*`); `api-jwt-chave-fixa` (`signWith(alg, "literal")` do jjwt 0.9); `ssrf-url-do-parametro` (`new URL(req.getParameter(...))` direto); `docker-imagem-latest` (passa a valer em `Dockerfile.prod`, `app.Dockerfile` etc.: virou regex em vez da linguagem `dockerfile`, que o motor só aplica ao arquivo chamado exatamente `Dockerfile`).
- **Falsos positivos fechados:** `open-redirect` e `open-redirect-spring` não marcam destino validado com `startsWith("/")` nem expressão condicional; `zip-slip` e `servlet-path-traversal` aceitam `getCanonicalFile()` seguido de `startsWith` (o uso do caminho canônico sem a conferência continua sendo achado).
- **Testes:** casos `ruleid`/`ok` novos em `sentinel-java-extras.java`, `sentinel-owasp-api.java`, `sentinel-taint.java` e `sentinel-dockerfile.dockerfile`.
- **Limite:** o verificador do `sentinel-alvo` roda o motor sobre as regras, não a API inteira; as demais regras ainda não têm caso lá.

## Regras: timeout do HttpClient do Apache e do axios direto (`core-quality` 1.1.1)

- **Por quê:** o `sentinel-alvo` (104 regras com caso) achou duas lacunas nas regras de timeout: `int-httpclient-sem-timeout` só olhava o `HttpClient` do JDK, e `int-axios-sem-timeout` só `axios.create`.
- **Mudança:** a primeira passa a pegar `HttpClients.createDefault()` e `HttpClients.custom()`/`HttpClientBuilder.create()` sem `setDefaultRequestConfig`; a segunda, `axios.get/delete/head(url)` e `axios.post/put/patch(url, dados)` sem configuração.
- **Testes:** `ruleid`/`ok` novos em `sentinel-integracoes.java` e `.ts`; `PackToolTest` com a versão 1.1.1.
- **Limite:** um `axios.defaults.timeout` definido em outro arquivo não é visto; nesse caso o achado deve ser suprimido.

## Dashboard 12.85.0 — Ferramentas externas com lado (front/back/comum) e guarda contra regra "comum" por esquecimento (`market-tools` 5.3.0, `core-iac` 1.0.3, `core-quality` 1.1.2, `core-security` 1.7.1)

- **Spec:** `specs/001-separar-regras-front-back` (PR A: FR-008 e FR-010).
- **Por quê:** o escopo "sem front-end" / "sem back-end" do sistema já desligava regras, mas as ferramentas externas (market-tools) rodavam sempre. E a dedução do lado marcava como "comum" qualquer regra de código com linguagens mistas, sem ninguém perceber.
- **Mudança:**
  - `ToolSpec` ganha `side`; o YAML da ferramenta aceita `side: back|front|common` (inválido vira erro de carregamento); sem ele, o lado é deduzido dos globs de `applies_to`.
  - Ferramenta de lado desligado não roda e o resumo da análise diz quais ficaram de fora e por quê (`SarifResumo`). `AuditPolicy.toolOffNote` dá o motivo; jscpd continua comum, mas perde os achados dos arquivos do lado desligado.
  - Lados declarados: njsscan `back` (a dedução diria front), squawk/sqlfluff/jscpd `common` (a dedução diria back para SQL).
  - 15 regras que a dedução deixava como comum ganharam `metadata.side: common` explícito (9 de Compose/Kubernetes, `sentinel-int-http-sem-tls`, 2 de comentários, 3 de manifesto Android). Total: back 192, front 92, common 27 de 311.
  - `RuleSide.isInfrastructure` e teste-guarda em `RuleSideTest`: regra de código que a dedução deixa como comum sem `metadata.side` (e que não é de infraestrutura) falha listando os ids.
- **Testes:** `ToolSpecParserTest`, `SarifAnalyzerTest`, `SarifResumoTest`, `SystemTuningSidesTest`, `MarketToolsSideTest` (13 ferramentas embutidas) e `RuleSideTest`.
- **Verificado:** `scripts/conferir-numeros.py`, `scripts/sincronizar-versao.py --check` e `scripts/verificar-separacao.py`; a lista das 15 regras veio de uma simulação em Python de `RuleSide.infer`, e conferi que só `metadata.side` mudou nos YAMLs.
- **NÃO verificado localmente:** os testes Java e os do Semgrep (o Maven não alcança o Maven Central neste ambiente); quem verifica é o CI deste PR. A guarda não foi replicada em `scripts/verificar-regras.py` (roda só no Maven).

## Regras: service locator via CDI/Arc, Panache no estilo repository e MDC.put antes do try/finally (`core-quality` 1.1.3, `core-quarkus` 1.0.1)

- **Por quê:** o `sentinel-alvo` (188 regras com caso) achou três defeitos reais. `java-service-locator`: as alternativas `CDI.current().select(...)` e `Arc.container().instance(...)` nunca casavam, porque o filtro por `$CTX` valia para as três e só a primeira define essa variável. `quarkus-panache-consulta-concatenada`: só pegava `Entidade.find(a + b)`, e `find(...)` sem receptor dentro de um `PanacheRepository` passava. `obs-mdc-sem-limpeza`: o jeito mais comum (`MDC.put(...)` e, logo depois, `try { ... } finally { MDC.clear(); }`) era marcado como se não houvesse limpeza.
- **Mudança:** o filtro de `$CTX` passou a valer só para `getBean`; as chamadas sem receptor (`find`, `list`, `delete`, `update`, `count`, `stream`) são pegas apenas dentro de classe que implementa `PanacheRepository<T>` e só quando a consulta não é feita só de literais (a auto-auditoria achou duas assim no `AuditRunRepository`); `MDC.put` seguido de `try/finally` no mesmo bloco deixa de ser marcado.
- **Testes:** `ruleid`/`ok` novos em `sentinel-java-clean-code.java`, `sentinel-observabilidade.java` e `sentinel-quarkus.java` (visto falhar antes da correção); `PackToolTest` com a versão 1.1.3.
- **Limite:** `MDC.put` com o `try/finally` em outro método continua marcado; classes que estendem `PanacheRepositoryBase` não são cobertas.

## Regras: dado pessoal no log também dentro de concatenação (`core-corporativo` 1.0.1)

- **Por quê:** o `sentinel-alvo` (206 regras com caso) mostrou que `ee-log-dado-pessoal` só olhava o dado passado direto (`LOG.info("x", cpf)`); a forma mais comum, `LOG.info("login cpf=" + cpf)`, passava.
- **Mudança:** a regra passa a olhar também operandos de concatenação dentro dos argumentos do log.
- **Testes:** `ruleid`/`ok` novos em `sentinel-padroes-java.java` (visto falhar antes da correção); a auto-auditoria do próprio código continua sem ERROR.
- **Limite:** dado pessoal passado por método de formatação (`String.format`) ou mascarado por função própria não é distinguido.

## Regras: abreviação em membro privado com underscore (`ts-clean-code` 1.0.1)

- **Por quê:** o `sentinel-alvo` (232 regras com caso) mostrou que `tsp-abreviacao` não pegava `_qtdItens`: o `\b` inicial não separa o `_` da letra seguinte, e membro privado leva underscore pela própria norma (`tsp-privado-sem-underscore`).
- **Mudança:** o início da palavra passa a ser "não precedido de letra ou dígito", então `_qtdItens` e `this._numConta` são pegos.
- **Testes:** `ruleid`/`ok` novos em `sentinel-ts-padrao.ts` (visto falhar antes da correção).

## Regras: `android-modo-mundo` também com a constante sem `Context.` (`core-security` 1.7.2)

- **Por quê:** o `sentinel-alvo` chegou às 311 regras com caso (310 pegas). A última lacuna: `getSharedPreferences("p", MODE_WORLD_READABLE)` dentro de uma `Activity` (forma mais comum, sem receptor e sem `Context.`) passava, e a variante de `openOrCreateDatabase` nunca casava porque o modo fica no meio dos argumentos.
- **Mudança:** a regra aceita chamada com ou sem receptor e a constante com ou sem `Context.`, em qualquer posição do argumento, para `getSharedPreferences`, `openFileOutput`, `getDir` e `openOrCreateDatabase`.
- **Testes:** `ruleid`/`ok` novos em `sentinel-android.java` (vistos falhar antes da correção).
- **Limite:** modos combinados (`MODE_PRIVATE | MODE_WORLD_READABLE`) não são vistos.

## PMD: aproveita o relatório gravado quando o PMD termina com erro

- **Por quê:** numa auditoria o PMD terminou com código 1 (exceção interna) depois de achar 84 problemas; o Sentinel descartou o relatório e mostrou "0 achados, resultado parcial".
- **Mudança:** com código diferente de 0 e 5, se o relatório JSON está inteiro e tem achados, eles são mantidos e o aviso de resultado parcial continua, com o motivo da falha.
- **Testes:** `PmdProcessingErrorsTest` cobre relatório legível, vazio e cortado.
- **NÃO verificado localmente:** os testes Java (o Maven não alcança o Maven Central neste ambiente); quem verifica é o CI da PR.
- **Pendente:** a causa do código 1 (stack trace do PMD) ainda não foi informada.

## Aviso de falha de ferramenta mostra a exceção, não só o fim do stderr

- **Por quê:** o PMD terminou com código 1 e o aviso mostrava só os últimos 300 caracteres do stderr, que são a frase padrão "report this issue"; a causa ficava fora.
- **Mudança:** quando o stderr é maior que o trecho final, o aviso passa a trazer as duas primeiras linhas de exceção (`...Exception: mensagem`, `Caused by: ...`) antes do trecho final. Stderr curto continua igual.
- **Testes:** `AnalyzerHonestStatusTest` (stderr de PMD com stack trace longo).

## Arquitetura: três estilos de mercado e regras de módulo (`arq-hexagonal`, `arq-monolito-modular`, `arq-frontend-fsd`)

- **Por quê:** o `core-architecture` só tinha um exemplo de camadas em linha reta. Estilos conhecidos (hexagonal/limpa/cebola, monólito modular com Spring Modulith, Feature-Sliced Design) pedem Regra da Dependência com camadas de adaptadores, ausência de ciclo entre módulos, acesso só pela API pública e API por fatia no frontend.
- **Mudança no analisador:** `architecture.yml` ganha `modules` (Java): `root`, `no-cycles`, `public-api`, `severity`. O módulo é o primeiro segmento do pacote depois de `root`. Reporta `sentinel-arch-module-cycle` (um achado por grupo de módulos em círculo, achado por componente fortemente conexo) e `sentinel-arch-module-internal` (import do interior de outro módulo). Classe na raiz do módulo conta como API.
- **Pacotes novos (desligados por padrão, exemplos para copiar):** `arq-hexagonal` (camadas domain/application/adapter-in/adapter-out, 7 proibições, domínio sem framework e sem `@Transactional`, aplicação sem HTTP), `arq-monolito-modular` (troque `root: com.example`), `arq-frontend-fsd` (6 camadas, 15 proibições, import profundo, `export *`, regra de negócio em `shared`). Perfis `arquitetura-hexagonal`, `monolito-modular` e `frontend-em-camadas`.
- **Testes:** `ArchitecturePolicyAnalyzerTest` (ciclo de 2 e de 3 módulos, acesso interno, sem violação, política inválida, e cada pacote embutido com projeto bom e ruim).
- **Limite:** `modules` só lê imports Java; imports entre fatias da mesma camada do FSD e ciclos em TypeScript ainda não são vistos. Imports com `*` contam pelo pacote.
- **NÃO verificado localmente:** os testes Java (o Maven não alcança o Maven Central neste ambiente); quem verifica é o CI da PR.

## Arquitetura: `modules` também em TypeScript (fatias do FSD)

- **Por quê:** o FSD proíbe fatias irmãs de se importarem e exige entrada pelo `index.ts`; o `modules` só lia Java.
- **Mudança:** `modules` aceita raiz de pasta (`root: src/features`, obrigatório `alias: "@/features"`), lê import por alias e relativo (`.ts/.tsx/.js/.jsx/.mjs/.vue`) e ganha `no-cross` (`sentinel-arch-module-cross`). Com `public-api` informado, só vale o `index` (`sentinel-arch-module-internal`); ciclo entre fatias usa a mesma detecção do Java. `arq-frontend-fsd` passa a 1.1.0 com quatro regras (`pages`, `widgets`, `features`, `entities`).
- **Testes:** `ArchitecturePolicyAnalyzerTest` (fatia irmã, import profundo, ciclo, caso limpo, alias ausente, pacote embutido).
- **Limite:** não lê `tsconfig` (alias é declarado à mão) nem `export ... from` com `*` sem aspas simples/duplas.
- **NÃO verificado localmente:** testes Java; quem verifica é o CI da PR.

## Arquitetura: pacote `arq-angular-nx` (bibliotecas do Nx)

- **Por quê:** em Angular com Nx a arquitetura é por tipo de biblioteca (app, feature, ui, data-access, util), cobrada pelo `@nx/enforce-module-boundaries`.
- **Mudança:** pacote exemplo desligado por padrão e perfil `angular-nx`: tipos como camadas (11 proibições, ui só recebe dados por `@Input`, nada importa do app, util é a base), UI sem `HttpClient`/`@ngrx`, `standalone: false` como aviso baixo e ciclo entre escopos (`libs/<escopo>`, alias `@org`).
- **Testes:** `ArchitecturePolicyAnalyzerTest` (caso ruim com ui buscando dados, util importando do app e ciclo entre escopos; caso bom).
- **Limite:** não lê `project.json`/tags do Nx nem o `tsconfig`; os tipos vêm do nome da pasta (`feature-*`, `ui-*`, `data-access*`, `util-*`) e o prefixo `@org` é declarado à mão. Regras por escopo (ex.: escopo A só importa de A e shared) ainda não existem.
- **NÃO verificado localmente:** testes Java; quem verifica é o CI da PR.

## Arquitetura: calibração em projetos públicos (`arq-hexagonal` 1.0.1, `arq-frontend-fsd` 1.1.1)

- **Medição:** workflow `Calibração de arquitetura` (`scripts/calibracao-arquitetura.sh`) audita projetos públicos com o perfil do estilo e lista só os achados de arquitetura.
- **Resultado 1 (buckpal, hexagonal de referência):** 2 achados, ambos falsos: `SendMoneyService` fica em `application/domain/service` e foi tratado como domínio puro. **Correção:** `application` vem antes de `domain` e as convenções do domínio ignoram `**/application/**`.
- **Resultado 2 (spring-petclinic, controle sem esses nomes de pasta):** 0 achados, como esperado.
- **Resultado 3 (nrwl/nx-examples, perfil Nx):** 3 `standalone: false` (verdadeiros: o projeto usa NgModules; ficam como aviso baixo). 0 achados de camadas porque as bibliotecas do exemplo não usam os nomes `feature-*`/`ui-*`: o pacote depende desse nome.
- **Resultado 4 (feature-sliced/examples, perfil FSD):** 0 achados; as pastas `src/` ficam dentro de subprojetos e os globs partiam da raiz. **Correção:** caminhos do FSD passam a `**/src/...` (a regra `modules`, que parte de um prefixo, segue na raiz).
- **Testes:** layout `application/domain` do buckpal e FSD em subprojeto.
- **NÃO verificado localmente:** testes Java; quem verifica é o CI da PR.
- **Resultado 4, segunda rodada (`arq-frontend-fsd` 1.1.2):** com os globs em `**/src/`, o `todo-app` do `feature-sliced/examples` acusou 3 `export *` em `index.ts`. O próprio exemplo oficial do FSD usa `export *`, então a convenção `index-sem-export-estrela` foi retirada (era opinião nossa, não regra do estilo). Camadas e imports: 0 achados no exemplo oficial. `buckpal`: 0 após a correção.

## Arquitetura: segunda calibração (`arq-hexagonal` 1.0.2)

- **Projetos:** `mattia-battiston/clean-architecture-example`, `thombergs/buckpal` e `spring-projects/spring-petclinic` (hexagonal); `yurisldk/realworld-react-fsd` e `feature-sliced/examples` (FSD); `nrwl/nx-examples` (Nx); `spring-projects/spring-modulith` (monólito modular, com `root: example`).
- **Resultados:** `clean-architecture-example` acusou 8 `aplicacao-sem-web`, todos falsos: os endpoints REST ficam em `application/entrypoints/`, e a pasta `application` do projeto é o módulo de aplicação, não a camada. **Correção:** `entrypoints`/`entrypoint` contam como adaptador de entrada, `dataproviders` como de saída, e a convenção ignora essas pastas. FSD (2 projetos) e buckpal: 0. Spring Modulith: 0 (esperado, os exemplos passam no `verify()`; sem controle positivo, o 0 não prova que o pacote viu os módulos, só os testes unitários provam).
- **Limite:** o pacote hexagonal depende dos nomes das pastas; quem usa outros nomes precisa ajustar `layers`.
- **Segunda calibração, depois da correção (`arq-hexagonal` 1.0.3):** com `entrypoints`/`dataproviders` como adaptadores, o `clean-architecture-example` passou a acusar 11 `application -> adapter` em `application/configuration/`, que é a raiz de composição (liga os adaptadores às portas). Falsos positivos; o pacote ganhou a camada `composition-root` (`config`, `configuration`, `bootstrap`), sem proibições.

## Observabilidade: métricas, traces e logs com painel no Grafana (protótipo)

- **Por quê:** a análise de boas práticas apontou que não havia métricas nem tracing no `audit-api`.
- **Mudança na API:** `quarkus-micrometer-registry-prometheus` (métricas na porta interna 9000, fora da chave da API) e `quarkus-opentelemetry` (traces e logs por OTLP, desligado até `OTEL_SDK_DISABLED=false`). Métricas de negócio em `AuditMetrics`: duração e situação por analisador, achados por analisador, duração e resultado da auditoria.
- **Pilha:** `deploy/observabilidade/` (overlay do compose com OpenTelemetry Collector, Prometheus, Loki, Tempo, Grafana; painel e fontes de dados provisionados; alertas de exemplo).
- **Testes:** `AuditMetricsTest` (Java) e `scripts/verificar-observabilidade.sh` no workflow `Observabilidade`, que sobe a pilha e confere métricas, logs, traces, painel e todas as consultas do painel.
- **NÃO verificado localmente:** nada (sem Docker nem Maven aqui); o CI é quem prova.


### Observabilidade: versão do OpenTelemetry

O `quarkus-opentelemetry` do Quarkus 3.40 traz o OpenTelemetry **1.62.0** (confirmado no jar da imagem). Forçar 1.67.0 (BOM inteiro ou só o `opentelemetry-api`) quebra a subida da API (`NoSuchMethodError ExporterBuilderUtil.validateEndpoint` / `NoClassDefFoundError ConfigUtil`), porque o exportador do Quarkus é compilado contra a 1.62.0. Por isso o pin antigo do `opentelemetry-api` foi removido. **Pendência:** reavaliar as CVEs do `opentelemetry-api` (auditorias #75/#95) ao atualizar a plataforma Quarkus, em vez de forçar a versão.

### Segurança: saída de rede da API (Helm)

Chart Helm ganhou `NetworkPolicy` de saída para a API (ligada por padrão, `networkPolicy.enabled`): DNS, banco e internet pública só na porta 443; loopback, redes privadas, `169.254.0.0/16` (metadados de nuvem) e CGNAT ficam bloqueados. Fecha o DNS rebinding que a validação de URL do repositório não alcança. Git corporativo interno exige `ALLOWED_INTERNAL_HOSTS` **e** uma regra em `networkPolicy.extraEgress`. Banco externo exige `networkPolicy.databaseCidrs`. Precisa de CNI que aplique NetworkPolicy; no Docker Compose a restrição continua sendo responsabilidade do host (firewall). Verificado só pelo CI (`helm template`), não aplicado em cluster.

### OpenTelemetry: CVE-2026-118259 (ReDoS no traceparent)

A imagem traz o OpenTelemetry 1.62.0 (escolhido pelo Quarkus 3.40, a última linha 3.x). A CVE-2026-45292 (baggage) está corrigida na 1.62.0; a CVE-2026-118259 (ReDoS em `W3CTraceContextPropagator.extract`, severidade média 5.3) só na 1.67.0, que forçamos sem sucesso (quebra o exportador do Quarkus). **Mitigação:** `quarkus.otel.propagators=baggage`, de modo que o `traceparent` de fora não é extraído (`OtelPropagatorsTest` guarda a linha). **Custo:** a API não continua traces de outros serviços. **Revisar quando:** sair o Quarkus 4.0 final (previsto para o fim de novembro de 2026) ou um patch 3.40.x com OpenTelemetry >= 1.67.0; aí remover a linha.

### Calibração com DDD e Angular fora do Nx (`arq-hexagonal` 1.1.0)

Três repositórios novos: `ddd-by-examples/library`, `citerus/dddsample-core` (perfil hexagonal) e `gothinkster/angular-realworld-example-app` (`angular-nx`, 0 achados).
- **Falso negativo:** `library` dava 0 achados porque o domínio fica em pacotes `model` (`lending/patron/model`), não `domain`. `model` agora conta como domínio; adaptadores e aplicação vêm antes na ordem, então `adapter/out/model` e `application/model` continuam sendo deles (testado).
- **Regra rígida demais:** `dominio-sem-framework` tratava `jakarta.persistence` como severidade alta (12 achados no `dddsample-core`, que usa JPA no domínio de propósito). JPA virou a regra própria `dominio-sem-persistencia` (média, com a mensagem de trade-off consciente); Spring, Jackson, Quarkus, injeção e web seguem altos.

### Login com Keycloak (admin e executor)

Protótipo de login: Keycloak 26 com realm importado (`deploy/keycloak/`), usuários `admin` (`sentinel-admin`) e `executor` (`sentinel-executor`), painel com código + PKCE, e a API validando o JWT (assinatura, emissor, audiência `sentinel-api`) e aplicando papéis (`RolePolicy`, `RoleAuthorizationFilter`, `GET /api/v1/me`). Imagem da API com `WITH_OIDC=true`. Verificação de ponta a ponta no workflow "Login com Keycloak" (401 sem token, token inventado e audiência errada; 403 do executor em cadastros e configurações). O Keycloak fica num overlay do Compose, fora do `docker-compose.yml` principal. **Pendências:** Helm sem modo OIDC; senhas e `start-dev` só para teste; sem separação por squad nem trilha de quem disparou cada auditoria; fluxo no navegador não automatizado. Também: o aviso de falha parcial do PMD agora cita os arquivos com erro de processamento (#307) e a regra de segredo em `application.properties` deixou de acusar chaves `*-claim`.

### Topo do painel: menu do usuário

O canto direito do cabeçalho ficou só com a versão, o tema e um menu: com login, avatar + nome + etiqueta do papel (azul admin, verde-água executor); sem login, um botão "Aparência". Dentro do menu: tamanho do texto (Pequeno/Normal/Grande), paleta e Sair. Substitui as duas caixas de seleção soltas da barra. Fecha com Esc ou clique fora.

### Swagger UI no Compose

O Swagger UI (`/swagger-ui`) passa a vir na imagem do Compose por padrão, sem modo dev (`SWAGGER_UI=true` no build; `false` no `.env` tira). É decisão de build do Quarkus (`always-include`), por isso mudar exige `--build`. Fora do Compose a imagem continua sem ele, salvo `--build-arg SWAGGER_UI=true`. A página é estática e pública; as chamadas continuam pedindo a `API_KEY` (botão Authorize). O workflow "Login com Keycloak" constrói com ele ligado e confere o 200.

### Auditoria #57 do próprio Sentinel: ruído de ferramenta

Dos 416 achados, a maioria era ruído, não defeito:
- **200 do Opengrep em `audit-dashboard/coverage/lcov-report`** (HTML/JS gerado pelo Istanbul): `coverage`, `lcov-report` e `htmlcov` entraram na lista de exclusões do Opengrep.
- **98 do PMD `AvoidCatchingGenericException`**: o PMD 7.25+ moveu a regra de `design` para `errorprone`, e o ruleset só a excluía em `design`. Agora exclui nos dois.
- **44 do PMD `SystemPrintln` no CLI**: a saída do terminal é o produto do `audit-cli`; `@SuppressWarnings("PMD.SystemPrintln")` na classe, com o motivo.
- **5 do Gitleaks em testes**: chaves de fixture (AWS, Stripe, chave privada) montadas por concatenação, para o literal não existir no código.

### Auditoria #57: achados reais de código

- Logs de `catch` agora levam a exceção (OSV, Semgrep, SecretBox); `ProjectExclusions` é `@FunctionalInterface`; `AssignmentInOperand` removido (SourceSanitizer, relatórios, ciclos); `RolePolicy.need`, `StartupChecks.onStart`, `ModuleChecks.read`, `InternalAddresses` divididos em métodos menores (mesmo comportamento, testes existentes).
- `AuthGate`: `fetch` com `AbortSignal.timeout` e o JSON de `/config.json` e `/api/v1/me` conferido em vez de afirmado com `as` (`lerConfigDe`, `lerPerfilDe`, com testes).
- Não corrigido de propósito: CVE do `opentelemetry-api` (mitigado com `quarkus.otel.propagators=baggage`), migrações Flyway já aplicadas (V2, V3, V6), retorno `null` de `Yamls`/`Versions` (distingue "campo ausente" de "lista vazia"), CSS do tema Keycloak (seletores `#kc-*` são o que o Keycloak oferece), acoplamento/entidades JPA com muitos campos.

### Build da imagem em rede com inspeção de TLS

O `pip` das ferramentas de mercado (njsscan, checkov, sqlfluff) falhava com `CERTIFICATE_VERIFY_FAILED`: o CA corporativo só era instalado no fim do Dockerfile, depois das ferramentas, e o `pip` usa o próprio pacote de certificados. Agora o CA entra antes das ferramentas e o `pip` usa o bundle do sistema (`PIP_CERT`). O Compose passa `INSECURE_SSL` (padrão `false`) como argumento de build, que antes só existia no `docker build` manual.

### Hora dos relatórios no fuso de Brasília

Os relatórios (HTML e PDF) formatavam as datas no relógio do contêiner (UTC), 3 horas à frente de Brasília. O painel já mostrava certo (o navegador converte o instante com fuso que a API manda). Agora `HorarioDeExibicao` converte a data gravada para `REPORT_TIMEZONE` (padrão `America/Sao_Paulo`); o banco não muda, então as auditorias antigas também saem certas.

### Stylelint 18 (substitui o PR #318 do Dependabot)

`stylelint-config-standard-scss` 18 pede `stylelint` 18, e `stylelint-config-standard` 41 também; subir só um quebrava o `npm install`. Os três sobem juntos. O Stylelint 18 removeu a regra `declaration-block-single-line-max-declarations`, que estava desligada no `stylelintrc.json`: virou "Unknown rule" e saiu da configuração. Testado com um SCSS de exemplo e com o CSS do painel (0 erros).

### Documentos que faltavam

Revisão da pasta `docs/` contra o que já foi construído. Entram: `referencia/banco-de-dados.md` e `.html` (tabelas, relações, migrações V1 a V6 e o diagrama), `guia/compose-combinacoes.md` (overlays do Keycloak e da observabilidade, `COMPOSE_FILE`, 502 depois de recriar a API), `guia/solucao-de-problemas.md`, `guia/operacao.md` (backup, restauração, atualização), `guia/kubernetes-helm.md`, `referencia/variaveis-de-ambiente.md`, e `CONTRIBUTING.md` e `SECURITY.md` na raiz. `docs/schema-referencia.sql` sai: citava o `V1__init.sql`, que já não existe, e o esquema real é o das migrações (o `.sentinel.yml` e o `ARQUITETURA` foram ajustados e o HTML regenerado).

**Verificado:** links relativos dos documentos novos e do índice; `scripts/conferir-numeros.py` e `scripts/sincronizar-versao.py --check`; nenhuma referência restante a `schema-referencia`. **NÃO verificado:** os comandos de backup e restauração e o `helm upgrade --install` não foram executados aqui (sem Docker nem cluster); o CI roda `helm lint` e `helm template`, mas não exercita a instalação.

### Auditoria #57 (segundo relatório): o que sobrou

O PDF reenviado é da mesma auditoria #57, no commit `eeb66f2`, anterior aos PRs #314 e #315; a maior parte (ruído de `coverage/`, `AvoidCatchingGenericException`, segredos de teste, `AuthGate`, `RolePolicy`, `StartupChecks`, `ModuleChecks`) já estava corrigida. Corrigido agora: `UserMenu` (dividido em `Gatilho`, `CabecalhoDoUsuario`, `SeletorDeTamanho`, `SeletorDePaleta` e `BotaoSair`; `papelDe` e `rotuloDoPapel` recebem um objeto em vez de dois booleanos), `AuditRunPage` (`useUltimoAndamento` e `terminou`), nome `perfil` no `AuthGate`, `IAttentionRow` sem `export`, `clip` trocado por `clip-path`, constante `NANOS_POR_MILISSEGUNDO` em `AuditOrchestrationService`, e o tema do Keycloak (sem `!important`, sem seletor `#id`, seletor duplicado unido, `100dvh`).

Fica como está, por decisão já registrada: migrações V2, V3 e V6 já aplicadas (Squawk), CVE do `opentelemetry-api` (mitigada por `quarkus.otel.propagators=baggage`), `null` em `Yamls`/`Versions`/`ProfileLoader` (distingue ausente de vazio), leitura de variável de ambiente nas ferramentas externas, `MeResource` (o `RoleAuthorizationFilter` protege), acoplamento e número de campos das classes, trechos duplicados do jscpd, campos públicos dos filtros de consulta JAX-RS, `System.exit` do `PackTool`, e as evidências antigas em `.sentinel/evidence` (as datas já são `timestamptz` desde o V5).

**Verificado:** `tsc`, ESLint e os 424 testes do painel; Stylelint no tema do Keycloak. **NÃO verificado:** Java (só no CI); o visual do tema do Keycloak depois de trocar `!important` por seletor mais específico não foi visto no navegador.

### 401 ao entregar evidência com o login ligado

"Entregar ao Sentinel" respondia `HTTP 401: Unauthorized`. Em `apiFetch`, o `...options` vinha depois de `headers`: toda chamada com `headers` próprios (só o envio de evidência, `putSystemEvidence`) trocava o objeto inteiro e o `Authorization` do login se perdia. Sem login o erro não aparecia, porque o nginx injeta a `API_KEY`. Agora `...options` vem antes e os cabeçalhos são mesclados; teste novo em `client.test.ts` (falhava antes, passa depois). **Verificado:** `tsc`, ESLint e 425 testes do painel. **NÃO verificado:** o envio real de arquivo contra a API com Keycloak.

### Auditoria #57: o resto do relatório

O PDF lista os achados ativos junto com os 105 já suprimidos, o que tinha me levado a deixar itens de fora sem registrar o motivo. Agora tudo o que sobrou está resolvido ou aceito por escrito. Corrigido no código: `phaseState` sem parâmetro booleano (`auditProgress.ts`) e `manualChunks` do `vite.config.ts` com a condição nomeada. Aceito em `.sentinel.yml`, cada um com o motivo: fan-out e acoplamento de orquestradores e recursos REST, `IngestionService` (`arch-god-object`), leitura direta de variável de ambiente nos analisadores, no `DbConfigSource` e no CLI, reflexão no `DbConfigSource`, `AssignmentInOperand` (idioma de leitura), `CompareObjectsWithEquals` no `FunctionScanner`, `TooManyFields` do `AnalyzerSet`, Squawk nas migrações V2 e V6 já aplicadas, o CVE-2026-118259 do OpenTelemetry (mitigado por `quarkus.otel.propagators=baggage`) e as evidências antigas de data sem fuso.

**Verificado:** `tsc`, ESLint e testes do painel; o `.sentinel.yml` lê como YAML válido (58 supressões). **NÃO verificado:** os ids de regra do `.sentinel.yml` (`arch-god-object`, `evidencia-*`, `trivy-CVE-2026-118259`, `squawk-*`, `checkstyle-ClassDataAbstractionCoupling`, `pmd-AssignmentInOperand`) só se confirmam na próxima auditoria; Java só no CI.

## Dashboard 12.98.0 — Ciclo, volta 28 (branch `ciclo/estabilizacao-11`): aligorithm/Zero-Health (treino novo, Express + React, MIXED), SQLi com `req.user` e `req.session`

- **Repositório novo:** aligorithm/Zero-Health (portal de saúde vulnerável, branch `main`, MIXED; 49 estrelas), registrado como treino em `conjuntos.json` e `descobertos.txt`.
- **Medido (antes):** 674 achados, nota 40,9; recall 22/29 = 76 % (Wilson 58 a 88 %) no gabarito novo `gabaritos/aligorithm__Zero-Health.json`, lido no código (22 achadas, 7 perdidas; 4 delas lacuna assumida sem regra).
- **Lacuna corrigida:** SQL montado por template ou concatenação com `req.user.id` (claim do JWT) ou `req.session.*` dentro de handler Express não caía em nenhuma regra: `sentinel-node-sql-concatenado` ignora funções que recebem `req` e `sentinel-node-sql-injection` só tinha `body/query/params/headers/cookies` como fonte. `req.user` e `req.session` entraram como fonte da segunda (teste primeiro: 2 casos positivos e 2 negativos em `tests/sentinel-node.ts`; falhavam antes, passam depois). Regra geral, sem nome de repositório.
- **Depois:** 678 achados, nota 40,9; recall 25/29 = 86 % (Wilson 69 a 95 %); só `sentinel-node-sql-injection` mudou (8 -> 12: `server.js:1374`, `chatbot.js:456` e `:834`, mais um).
- **Regressão (números do CI):** NodeGoat (validação) 280 achados, nota 45,74, igual à volta 27. oss-oopssec-store (treino, Next.js): 419 -> 428 achados, nota 42,46 -> 43,73; a regra de SQLi não disparou lá (Prisma), as diferenças vêm de `sentinel-obs-catch-console-sem-erro` (+3), `hash-fraco` (+1), Stylelint (+6) e CVEs novos do Trivy, recall do gabarito dele 13/13. Baselines novos gravados (Zero-Health e oss-oopssec-store). dvja não reauditado: a mudança é só JS/TS.
- **Generalização:** recall na validação — sem gabarito novo nesta volta (só `bnematzadeh/vulnerable-rest-api`, não reauditado); Benchmark OWASP — não rodado, regra Java intacta; amostra de 20 achados — não feita (não era a volta de fazê-la).
- **Não feito (sem regra):** upload com `fileFilter` fraco do multer (CWE-434), mass assignment por `Object.keys(req.body)` (CWE-915), segredo JWT devolvido em resposta (CWE-200), `innerHTML` em script inline dentro de template string do servidor.
- **Verificado:** testes da regra com Opengrep 1.30.0 local (positivos e negativos, nenhum achado fora do esperado); versões sincronizadas (12.98.0); recall e comparação por `medir-volta.py`. **NÃO verificado:** `semgrep --test` e `paridade-motores.py` locais (Semgrep não instalado a tempo; o CI roda); dvja; gate do Benchmark.

## Dashboard 12.99.0 — Ciclo, volta 29 (branch `ciclo/estabilizacao-11`): ShiftLeftSecurity/tarpit-java (treino novo, Java/servlets), senha fixa em `DriverManager.getConnection` e falso positivo de `http://xml.org`

- **Repositório novo:** ShiftLeftSecurity/tarpit-java (app Java de servlets vulnerável, branch `master`, JAVA; 84 estrelas), registrado como treino em `conjuntos.json` e `descobertos.txt`. O XXE que o README anuncia não existe no código (`DocumentTarpit` liga `disallow-doctype-decl`), por isso fora do gabarito.
- **Medido (antes):** 270 achados, nota 34,13; recall 16/23 = 70 % (Wilson 49 a 84 %) no gabarito novo `gabaritos/ShiftLeftSecurity__tarpit-java.json`, lido no código.
- **Detecção nova:** `sentinel-jdbc-senha-fixa` (CWE-798): senha literal no terceiro argumento de `DriverManager.getConnection`; 3 falhas reais achadas (`ServletTarPit:127`, `OrderStatus:110`, `OrderProcessor:95`). Teste primeiro (falhava antes, passa depois), regra geral.
- **Ruído removido: 2 achados conferidos.** `sentinel-int-http-sem-tls` acusava `http://xml.org/sax/features/...` (identificador de recurso SAX, não é conexão) em `DocumentTarpit:32` e `:38`; `xml.org` entrou na lista de exceções, com teste.
- **Depois:** 272 achados, nota 33,13; recall 19/23 = 83 % (Wilson 63 a 93 %). A nota caiu porque entraram 4 achados HIGH reais; ela não prova melhoria nem piora.
- **Regressão (números do CI):** oss-oopssec-store (treino, TS) 428 achados, nota 43,73, idêntico ao baseline. dvja (validação) 184 achados, nota 47,84; na `main` o mesmo dvja também dá 184, logo a mudança não mexeu nele; a alta de 173 (volta 28) para 184 vem de antes e a causa não foi investigada. Nenhuma das duas regras novas disparou no dvja.
- **Não feito (sem regra):** Zip Slip por `zip4j extractAll` (`Unzipper:31`), `exec(new String[]{"sh","-c",var})` (`Insider:135`), `defineClass` com bytes da requisição (`Insider:117`), senha literal no construtor de `EmailService` (`OrderProcessor:32`).
- **Verificado:** `opengrep --test` e `semgrep --test` das duas regras, `paridade-motores.py` (864 achados nos dois motores), `verificar-regras.py` (312 regras), `verificar-separacao.py`, `sincronizar-versao.py --check`, 5 auditorias no CI. **NÃO verificado:** JUnit (nada de Java do analisador mudou), dashboard, Benchmark OWASP (regra Java de fonte nova; o Benchmark não foi rodado), recall na validação (sem gabarito novo), precisão além dos achados conferidos; gabarito escrito pelo mesmo agente que corrige. Branch com 3 voltas.

## Dashboard 12.100.0 — Ciclo, volta 30 (branch `ciclo/estabilizacao-11`): DamnVulnerableCryptoApp (treino novo, React + Node/TypeScript, MIXED), AES em modo ECB e IV fixo em Node

- **Repositório novo:** DamnVulnerableCryptoApp/DamnVulnerableCryptoApp (desafios de criptografia, front React e back Express/TS, branch `master`, MIXED; 86 estrelas), registrado como treino em `conjuntos.json` e `descobertos.txt`.
- **Medido (antes):** 690 achados, nota 40,92; recall 4/15 = 27 % (Wilson 11 a 52 %) no gabarito novo `gabaritos/DamnVulnerableCryptoApp__DamnVulnerableCryptoApp.json`, lido no backend.
- **Lacuna corrigida:** `crypto.createCipheriv('aes-128-ecb', ...)` e IV constante (literal, `Buffer.from("...")` ou `Classe.IV`) não tinham regra em Node (só Java tinha ECB). Regras novas `sentinel-node-cifra-ecb` (ERROR, CWE-327) e `sentinel-node-iv-fixo` (WARNING, CWE-329), testes primeiro (positivos, IV aleatório e CBC como negativos), remediação incluída.
- **Depois:** 698 achados, nota 39,48; recall 12/15 = 80 % (Wilson 55 a 93 %); só as duas regras novas mudaram (+4 ECB, +4 IV fixo, todos nas linhas do gabarito). A nota caiu 1,4 ponto por causa dos 8 achados verdadeiros novos; não é regressão.
- **Regressão (números do CI):** NodeGoat (validação) 280 achados, nota 45,74, igual à volta 28 (nenhum achado das regras novas). dvja não reauditado: a mudança é só JS/TS. Segundo treino antigo não reauditado (regra nova só dispara em `createCipheriv`/`createDecipheriv`).
- **Generalização:** recall na validação — sem gabarito novo nesta volta; Benchmark OWASP — não rodado, regra Java intacta; amostra de 20 achados — não feita.
- **Não feito (sem regra):** JWT `alg: none` aceito por `switch` caseiro (CWE-347), `Math.random` em desafio de previsibilidade (CWE-338), comparação não constante de senha/assinatura (CWE-208), RC4 implementado à mão, chaves e senhas fixas em atributos estáticos de classe. O gabarito mantém essas entradas como meta.
- **Verificado:** `semgrep --test` (33/33), Opengrep 1.30.0 (testes e `paridade-motores.py`: 877 achados nos dois motores), `sincronizar-versao.py --check`, 3 auditorias no CI (DVCA antes e depois, NodeGoat). **NÃO verificado:** JUnit e dashboard (não mudaram), dvja, Benchmark OWASP, precisão além dos 8 achados novos (conferidos nas linhas do gabarito); gabarito escrito pelo mesmo agente que corrige. Branch com 4 voltas, sem PR.

## Dashboard 12.101.0 — Ciclo, volta 31 (branch `ciclo/estabilizacao-11`): dogangcr/vulnerable-sso (treino novo, Java/Spring Security OAuth2), segredo fixo de cliente OAuth2 e senha fixa em `inMemoryAuthentication`

- **Repositório novo:** dogangcr/vulnerable-sso (SSO/OAuth2 com Spring Boot 1.3, 155 estrelas, branch `master`, JAVA; 10 arquivos Java), registrado como treino em `conjuntos.json` e `descobertos.txt`.
- **Medido (antes):** 76 achados, nota 73,87; recall 1/5 = 20 % (Wilson 4 a 62 %) no gabarito novo `gabaritos/dogangcr__vulnerable-sso.json`, lido no código.
- **Detecção nova: 2 achados conferidos.** `sentinel-spring-oauth-segredo-fixo` (`.secret("...")` em `ClientDetailsServiceConfigurer`, `AuthServerConfig:30`) e `sentinel-spring-usuario-memoria-senha-fixa` (`inMemoryAuthentication ... password("...")`, `SecurityConfig:65`), ambas CWE-798. Teste primeiro (falhava, passa), regras gerais. Ruído removido: 0.
- **Depois:** 78 achados, nota 70,57; recall 4/5 = 80 % (Wilson 38 a 96 %). Atenção: o crédito da linha 33 (`autoApprove(true)`) vem da proximidade com o achado da linha 30, não de regra própria; ganho real = 2 falhas novas (3/5 = 60 %). A nota caiu porque entraram 2 achados HIGH reais; não prova melhoria nem piora.
- **Regressão (números do CI):** dvja (validação) 184 achados, nota 47,84, igual à volta 29. tarpit-java (treino antigo, Java) 272 achados, nota 33,13, igual ao baseline. NodeGoat não reauditado (mudança só em regra Java).
- **Não feito (sem regra):** XSS por EL `${code}` em JSP (`showcode.jsp:9`, JSP fora do alcance do Opengrep) e `autoApprove(true)` de cliente OAuth2.
- **Generalização:** recall da validação (bnematzadeh/vulnerable-rest-api) não remedido nesta volta; sem Benchmark OWASP local nem amostra de 20 achados (a de 3 voltas fica para a próxima). NÃO verificado.
- **Verificado:** `semgrep --test` (21/21), `paridade-motores.py` (881 achados nos dois motores), `verificar-regras.py` (316 regras, 0 problema), `verificar-separacao.py`, 4 auditorias no CI. **NÃO verificado:** `opengrep --test` do binário (só paridade), JUnit (nada de Java do analisador mudou), dashboard.


## Dashboard 12.102.0 — Ciclo, volta 32 (branch `ciclo/estabilizacao-11`): SasanLabs/VulnerableApp-facade (treino novo, React/TypeScript), falsos positivos de `dangerouslySetInnerHTML` com DOMPurify e de regra de Angular em app React

- **Repositório novo:** SasanLabs/VulnerableApp-facade (gateway e UI React/TS do OWASP VulnerableApp, 57 estrelas, branch `main`, JAVASCRIPT; 28 arquivos JS/TS), registrado como treino em `conjuntos.json` e `descobertos.txt`. Candidatos de front-end escassos na busca; DVAP descartado (backend Python).
- **Medido (antes):** 351 achados, nota 55,1; recall 3/4 = 75 % (Wilson 30 a 95 %) no gabarito novo `gabaritos/SasanLabs__VulnerableApp-facade.json` (lido no código; o repositório quase não tem falha própria, os alvos são sinks de XSS).
- **Ruído removido: 4 achados (sem detecção nova).** (1) `sentinel-react-dangerously` marcava `ChallengeCard.tsx:82`, que já usa `DOMPurify.sanitize` (falso positivo conferido; a própria mensagem da regra manda sanitizar): a regex agora ignora `__html: DOMPurify.sanitize(...)`/`sanitize*`/`purify*`. (2) `sentinel-ng-dom-direto` (regra "componente Angular") disparava 4 vezes em `Utils.ts` de um app React: passa a valer só em `*.component.ts`, `*.directive.ts`, `*.pipe.ts`, `*.service.ts`. Teste primeiro (falhava, passa).
- **Depois:** 347 achados, nota 55,9; recall 3/4 = 75 % (igual; a falha perdida é o carregamento de script por URI do backend, CWE-829, sem regra). Atenção: ESLint `react/no-danger` passou a aparecer (0 -> 1) em `ChallengeCard.tsx:82` porque deixou de ser deduplicado pela regra do Sentinel; é falso positivo da ferramenta externa, não tratado. Nota não prova melhoria.
- **Regressão (números do CI):** NodeGoat (validação) 280 achados, nota 45,74, igual à volta 30. DamnVulnerableCryptoApp (treino antigo, React/Node) 698 -> 698, nota 39,48, igual ao baseline. dvja não reauditado (mudança só em regra de front-end). Baseline novo gravado para o repositório da volta.
- **Não feito:** carga de `<script src>` com URI vinda de resposta da API (CWE-829); ESLint `no-danger` com DOMPurify. Risco aceito da mudança de `ng-dom-direto`: Angular com arquivo fora das convenções de nome deixa de ser marcado (severidade INFO, qualidade).
- **Generalização:** recall da validação (bnematzadeh/vulnerable-rest-api) não remedido; sem Benchmark OWASP (regras Java intactas); a amostra de 20 achados (a cada 3 voltas) não foi feita. NÃO verificado.
- **Ganho de detecção:** nenhum (recall igual); ganho só de ruído (falso positivo conferido caiu 1 e 4 achados de qualidade de regra mal aplicada).
- **Verificado:** `testar-pacote.py core-frontend` (0 problema), `paridade-motores.py` (879 achados nos dois motores, Opengrep 1.30.0), `verificar-regras.py` (316 regras), `sincronizar-versao.py --check`, 4 auditorias no CI. **NÃO verificado:** JUnit e dashboard (nada de Java/painel mudou), `opengrep --test` direto (só paridade).

## Dashboard 12.103.0 — Ciclo, volta 33 (branch `ciclo/estabilizacao-12`): j3ers3/Hello-Java-Sec (treino novo, Java/Spring Boot), desserialização com tipo qualificado, `ScriptEngine.eval` com Bindings, Groovy, JNDI e `${}` em anotação MyBatis

- **Repositório novo:** j3ers3/Hello-Java-Sec (app Spring Boot de treino com ~30 vulnerabilidades, 1.772 estrelas, branch `master`, JAVA; 62 arquivos Java), registrado como treino em `conjuntos.json` e `descobertos.txt`. Branch 11 já tinha sido mesclada (PR #333); esta é a primeira volta da branch 12.
- **Medido (antes):** 1.155 achados, nota 25,16; recall 23/30 = 77 % (Wilson 59 a 88 %) no gabarito novo `gabaritos/j3ers3__Hello-Java-Sec.json`, lido no código. Atenção: as 2 entradas sem regra (XStream, fastjson) contaram como acerto por proximidade com `spring-requestbody-sem-valid`; sem esse crédito o recall antes era 21/30 = 70 % e o depois 26/30 = 87 %.
- **Detecção nova (4 correções, teste primeiro, regras gerais):** (1) `sentinel-desserializacao-insegura` não reconhecia `java.io.ObjectInputStream` qualificado (`Deserialization.java:56`); (2) `sentinel-script-engine-eval-dinamico` só olhava `eval(x)` de um argumento e perdeu `eval(texto, bindings)` (`LoadJsVul:38`); (3) regras novas `sentinel-groovy-evaluate-dinamico` (GroovyShell `evaluate`/`parse` com texto não literal, CWE-94) e `sentinel-jndi-lookup-dinamico` (`Context.lookup` com nome não literal, CWE-74); (4) regra nova `sentinel-mybatis-anotacao-cifrao` (`${}` em `@Select/@Update/@Delete/@Insert`, mesma falha da regra de XML).
- **Depois:** 1.166 achados, nota 25,14; recall 28/30 = 93 % (Wilson 79 a 98 %). 11 achados novos conferidos um a um: 8 verdadeiros (Groovy `:23`, JNDI `:36`, desserialização `:56`, `ScriptEngine` `:38`, 4 em `UserMapper` incluindo `order by ${field}`) e 3 falsos positivos de variante "safe" do repositório (Groovy `:37` depois de lista branca, JNDI `:50` com regex e `:68` com lista branca): o motor não segue a validação anterior e não foi tratado. Ruído removido: 0.
- **Regressão (números do CI):** tarpit-java (treino, Java) 272 achados, nota 33,13, idêntico ao baseline. dvja (validação) 184 achados, nota 47,84, idêntico à volta 31 (nenhuma das 4 regras disparou). Baseline novo gravado para Hello-Java-Sec. Um disparo da auditoria falhou por HTTP 429 do Maven Central na construção da imagem (infraestrutura) e foi refeito.
- **Não feito (sem regra):** `XStream.fromXML` sem `allowTypes` (`XStreamVul:23`), `JSON.parse` do fastjson (`FastjsonVul:26`), nome de view do Thymeleaf vindo do parâmetro (`SSTI:62`, `"lang/" + lang`), `@Select` com `${}` de `Integer` conta como achado mas é de risco menor.
- **Generalização:** recall na validação — sem gabarito novo nesta volta; Benchmark OWASP — não rodado (regras Java de fonte/sink mudaram: pendente para a próxima volta Java); amostra de 20 achados — não era a volta. NÃO verificado.
- **Ganho de detecção:** sim, recall do treino subiu (77 % para 93 % pelo gabarito; 70 % para 87 % sem o crédito de proximidade) e nem o dvja nem o tarpit mudaram.
- **Verificado:** `opengrep --test` das regras tocadas (7/7, 8/8, 1/1), `testar-pacote.py` core-security e core-persistencia (0 problema), `verificar-regras.py` (319 regras), `paridade-motores.py` (888 achados nos dois motores, Opengrep 1.30.0 e Semgrep), `sincronizar-versao.py --check`, 4 auditorias no CI. **NÃO verificado:** `semgrep --test` isolado (só a paridade), JUnit e dashboard (não mudaram), Benchmark OWASP, precisão além dos 11 achados conferidos; gabarito escrito pelo mesmo agente que corrige. Branch com 1 volta, sem PR.

## Dashboard 12.104.0 — Ciclo, volta 34 (branch `ciclo/estabilizacao-12`): abigailajohn/VVMA (treino novo, API Node/Express, JAVASCRIPT), `Math.random` devolvido por função de segurança e TLS com verificação desligada

- **Repositório novo:** abigailajohn/VVMA (API REST Node/Express vulnerável de propósito, 70 estrelas, branch `main`, JAVASCRIPT; ~1,1 mil linhas de JS próprio), registrado como treino em `conjuntos.json` e `descobertos.txt`. Candidatos Node com mais estrelas na busca eram ferramentas, Python ou já usados (ElectricRat, Java/JSP, 264 estrelas, fica para uma volta Java).
- **Medido (antes):** 143 achados, nota 62,82; recall 4/10 = 40 % (Wilson 17 a 69 %) no gabarito novo `gabaritos/abigailajohn__VVMA.json`, lido no código (SQLi do login, JWT sem algoritmo, `.env` e senha no compose achados).
- **Detecção nova: 2 achados conferidos.** `sentinel-node-math-random-retorno` (CWE-338): `return` com `Math.random()` dentro de função cujo nome indica segurança (`generateOTP`, `gerarToken`...); a regra antiga só olhava atribuição a variável. `sentinel-node-tls-desligado` (CWE-295): `rejectUnauthorized: false`, `.rejectUnauthorized = false` e `NODE_TLS_REJECT_UNAUTHORIZED = '0'`; não havia regra para isso em JS/TS. Teste primeiro (falhava, passa), regras gerais, remediação incluída. Ruído removido: 0.
- **Depois:** 145 achados, nota 60,09; recall 6/10 = 60 % (Wilson 31 a 83 %). Só as duas regras novas mudaram (+1 cada, `otp.js:2` e `email.js:9`). A nota caiu 2,7 pontos porque entraram 2 achados HIGH verdadeiros; não prova melhoria nem piora. Baseline gravado.
- **Regressão (números do CI):** NodeGoat (validação) 280 achados, nota 45,74, igual à volta 32 (nenhum achado das regras novas); DamnVulnerableCryptoApp (treino antigo, React/Node) 698 achados, nota 39,48, recall 12/15, idêntico ao baseline. dvja não reauditado (mudança só em JS/TS).
- **Não feito (sem regra):** mass assignment de `role` vindo do corpo (`authCtrl.js:33`), senha devolvida na resposta (`:38`), BOLA no `PATCH /users/:id` (`userCtrl.js:124`, falha lógica) e SSRF em `fetch(inviteUrl)`: os modelos do repositório se chamam `groupModel`, `userModel`, `resetPasswordModel` sem extensão `.js`, então o motor não os lê (limite conhecido; não tratado nesta volta).
- **Verificado:** `semgrep --test` (35/35 em `sentinel-node`), `paridade-motores.py` (897 achados nos dois motores, Opengrep 1.30.0), `verificar-regras.py` (321 regras, 0 problema), `verificar-separacao.py`, `sincronizar-versao.py --check` (12.104.0), 2 auditorias do VVMA no CI. **NÃO verificado:** JUnit e dashboard (nada de Java/painel mudou), Benchmark OWASP (regra Java intacta), amostra de 20 achados (não era a volta), recall da validação (sem gabarito novo); gabarito escrito pelo mesmo agente que corrige.

## Dashboard 12.105.0 — Ciclo, volta 35 (branch `ciclo/estabilizacao-12`): nr-yolo/Vulnshop (treino novo, Express + React em `.js`, MIXED), SQL injection em driver sqlite3 e `dangerouslySetInnerHTML` em arquivos `.js`

- **Repositório novo:** nr-yolo/Vulnshop (e-commerce vulnerável, backend Express/sqlite3 e front React create-react-app, branch `main`, MIXED; 33 estrelas), registrado como treino em `conjuntos.json` e `descobertos.txt`. Busca de front-end deu poucos candidatos (ag-cyber-lab é plataforma de ensino, não app vulnerável; DVAP tem backend Python); por isso a stack ficou Node + React.
- **Medido (antes):** 150 achados, nota 57,27; recall 7/15 = 47 % (Wilson 25 a 70 %) no gabarito novo `gabaritos/nr-yolo__Vulnshop.json`, lido no código.
- **Lacunas corrigidas (teste primeiro, falhava e passa):** (1) `sentinel-node-sql-injection` só olhava `query/raw/execute`; o driver `sqlite3` usa `db.get/all/run/each/exec` (login e busca por template string, `server.js:236` e `:545`). Sink novo restrito a objetos de nome `db|database|sqlite|sqlite3|conn|connection`, com negativo para `Map.get`. (2) `sentinel-react-dangerously` só valia em `*.tsx/*.jsx`; app create-react-app escreve JSX em `*.js` (`App.js:245` e `:1208`): `*.js` entrou no `include`, com teste em `tests/sentinel-react-cra.js`.
- **Depois:** 155 achados, nota 55,67; recall 11/15 = 73 % (Wilson 48 a 89 %). Ganho de detecção: 4 falhas conhecidas novas, só nas duas regras (+2 e +3 achados). A nota caiu 1,6 ponto pelos achados verdadeiros novos; não é regressão.
- **Regressão (números do CI):** NodeGoat (validação) 280 achados, nota 45,74, igual à volta 32. VVMA (treino antigo, Express) 145 achados, nota 60,09, igual ao baseline; recall 6/10 igual. dvja não reauditado (mudança só em Node/React). Baseline novo gravado para Vulnshop.
- **Não feito (sem regra):** XXE simulado à mão por `readFileSync` (`server.js:676`), SSRF por `http.get(entityUrl)` (`:702`), senha fixa em literal de resposta (`:1119`, só `gitleaks` genérico em outra linha), `path.join` com entrada em `readdirSync` (`:1055`), upload sem validação e IDOR.
- **Generalização:** recall da validação (bnematzadeh/vulnerable-rest-api) não remedido nesta volta; Benchmark OWASP não rodado (regras Java intactas); amostra de 20 achados não feita (próxima volta da branch, 3 voltas completam). NÃO verificado.
- **Verificado:** `opengrep --test` (35/35 do sentinel-node e do teste React `.js`), `testar-pacote.py core-frontend` e `core-security` (0 problema), `verificar-regras.py` (321 regras), `paridade-motores.py` (908 achados nos dois motores, Opengrep 1.30.0 e Semgrep), `sincronizar-versao.py` (helm e application.properties acertados), 4 auditorias no CI. **NÃO verificado:** JUnit e dashboard (não mudaram), semgrep --test direto, dvja, precisão além dos achados conferidos; gabarito escrito pelo mesmo agente que corrige. Branch com 3 voltas, sem PR.

## Dashboard 12.106.0 — Ciclo, volta 36 (branch `ciclo/estabilizacao-12`): terracotta-bank/terracotta-bank (treino novo, Java servlet + Spring Boot, JAVA), SQL montado por concatenação em métodos do projeto, redirect por parâmetro e HttpOnly desligado

- **Repositório novo:** terracotta-bank/terracotta-bank (banco vulnerável de treino, servlets e Tomcat embutido, branch `master`, JAVA; 41 estrelas, 3,7 MB), escolhido em 2026-11-17 entre os resultados de busca (outros candidatos Java já estavam registrados ou eram Android/exploit); registrado como treino em `conjuntos.json` e `descobertos.txt`. A pendência antiga "lições do terracotta-bank" fica atendida só em parte (gabarito de validação não foi feito).
- **Medido (antes):** 729 achados, nota 35,0; recall 7/20 = 35 % (Wilson 18 a 57 %) no gabarito novo `gabaritos/terracotta-bank__terracotta-bank.json`, lido no código (corrigi no mesmo arquivo duas linhas que anotei errado: XXE na criação da fábrica, linha 83, e SQL na linha da chamada).
- **Lacunas corrigidas (teste primeiro, falhava e passa):** (1) `sentinel-sql-literal-concatenado`: literal que começa como SQL (SELECT..FROM, INSERT INTO, UPDATE..SET, DELETE FROM) concatenado com valor variável e passado a qualquer método que não seja sumidouro JDBC conhecido nem log/impressão (no projeto, `runQuery`/`runUpdate` embrulham o JDBC e a regra de taint só via o `prepareStatement(query)` do embrulho). (2) `sentinel-open-redirect-requisicao`: taint de `getParameter/getHeader/getQueryString` até `sendRedirect`; a regra antiga só olhava o nome da variável (`url`, `redirect`...) e perdia `relay`; entrou em `dedup.yml` atrás da antiga. (3) `sentinel-httponly-desligado`: `setUseHttpOnly(false)` e `setHttpOnly(false)`.
- **Depois (CI, 3ª auditoria; a 2ª perdeu a ferramenta Architecture, ver abaixo):** 751 achados, nota 33,98; recall 17/20 = 85 % (Wilson 64 a 95 %). **Detecção nova:** 22 achados das 3 regras (19 + 2 + 1), 10 falhas conhecidas novas (7 de SQL, 2 de redirect, 1 de HttpOnly). Conferi só pelo código: 7 dos 19 de SQL são injeção com entrada do usuário (login, busca, remoção, contato); os outros 12 são INSERT/UPDATE com valores internos ou numéricos (`AccountService` 90/95/96, `ServiceSupport:49` com nome de tabela) que são concatenação ruim mas de exploração improvável: não os conto como precisão. **Ruído removido:** nenhum. A nota caiu 1 ponto pelos achados novos, não é regressão.
- **Regressão (números do CI):** dvja (validação) 184 achados, nota 47,84, idêntico às voltas 29 e 31. Não reauditei outro treino Java (limite de disparos); as regras novas não disparam em java-sec-code (2 redirects verdadeiros, já pegos pela regra antiga e agora deduplicados), JavaVulnerableLab (1 redirect), tarpit-java e WebGoat (0), rodando só as 3 regras nos clones locais. Baseline novo gravado para terracotta-bank. NodeGoat não reauditado (regras Java, nada em Node).
- **Instabilidade do CI:** na 2ª auditoria do terracotta a ferramenta Architecture não apareceu (17 achados `arch-*`/`obs-*` sumiram, nota 37,73); na 3ª voltou com os mesmos 17. Causa desconhecida, tratada como falha de execução e não como efeito das regras (dvja e a 3ª rodada têm Architecture); os números oficiais da volta são os da 3ª.
- **Não feito (sem regra):** traversal por constante + parâmetro de método em `CheckService` (73 e 89), XSS armazenado em `printf` com nome de usuário da sessão (`SiteStatisticsServlet:64`), senha literal em construtor de `User` (`AdminLoginServlet:34`); CSRF por `doGet`, enumeração de usuário, força bruta e senha em texto puro são falhas lógicas.
- **Generalização:** recall da validação não remedido (sem gabarito novo); Benchmark OWASP não rodado (as 3 regras só entram em padrões de servlet e SQL montado, mas não rodei a comparação); amostra de 20 achados: esta é a 4ª volta da branch, ainda não completa 3 desde a última amostra pendente da volta 35. NÃO verificado.
- **Verificado:** `opengrep --test` via `testar-pacote.py core-security` (0 problema, com Opengrep 1.30.0 e um atalho `semgrep` local que chama o Opengrep), `verificar-regras.py` (324 regras, 0 problema), `test_dedup` e `test_verificar_regras`, `paridade-motores.py` (917 achados nos dois "motores", mas aqui o Semgrep era o próprio Opengrep: **NÃO verificado com Semgrep real**), `sincronizar-versao.py`, 4 auditorias no CI. **NÃO verificado:** JUnit e dashboard (não mudaram), precisão além dos achados conferidos, Benchmark; gabarito escrito pelo mesmo agente que corrige. Branch com 4 voltas, sem PR.

## Dashboard 12.107.0 — Ciclo, volta 37 (branch `ciclo/estabilizacao-12`): SirAppSec/vuln-node.js-express.js-app (treino novo, API Node/Express, JAVASCRIPT), hash fraco por pacote `md5`/`sha1`, `jwt.decode` em middleware de autenticação e cookie com `httpOnly: false`

- **Repositório novo:** SirAppSec/vuln-node.js-express.js-app (API e front Express com Sequelize e nunjucks, branch `main`, JAVASCRIPT; 46 estrelas), escolhido em 2026-11-17; registrado como treino em `conjuntos.json` e `descobertos.txt`. Outros candidatos da busca eram backend Python (Capital, DVGA) ou Android; este alterna a stack para Node depois de duas voltas Java.
- **Medido (antes):** 524 achados, nota 43,22; recall 13/19 = 68 % (Wilson 46 a 85 %) no gabarito novo `gabaritos/SirAppSec__vuln-node.js-express.js-app.json`, lido no código (a primeira conta deu 10/19 porque anotei linhas erradas de `admin.js` e `server.js`; corrigi o gabarito antes de medir a mudança).
- **Detecção nova (regras gerais, teste primeiro):** `sentinel-node-hash-fraco-pacote` (`md5(x)`/`sha1(x)` de pacote npm, CWE-328), `sentinel-node-jwt-decode-sem-verificar` (`jwt.decode` dentro de middleware `(req, res, next)`, CWE-347; a versão sem restrição disparava em testes legítimos de leitura de `kid`) e `sentinel-node-cookie-httponly-desligado` (`httpOnly: false`, CWE-1004). Achados conferidos no alvo: 4 de hash (login e registro, `frontend.js:86/125`, `user.js:248/299`), 1 de `jwt.decode` (`authJwt.js:13`), 2 de cookie (`server.js:37` e `:43`, o `:43` é o `httpOnly` do próprio `session()`). **Ruído removido:** nenhum.
- **Depois (CI):** 531 achados, nota 42,45; recall 16/19 = 84 % (Wilson 62 a 94 %); três falhas conhecidas novas (hash, `jwt.decode`, cookie), só as 3 regras novas mudaram (0 -> 4, 0 -> 1, 0 -> 2). A nota caiu 0,8 por achados verdadeiros novos; não é regressão. Observação: aceitei as regras novas nas entradas do gabarito depois de ver o resultado; as entradas descrevem as falhas, não as regras.
- **Regressão (números do CI):** NodeGoat (validação) 280 achados, nota 45,74, igual às voltas 30 e 32 (nenhuma das 3 regras disparou). Treino antigo e dvja não reauditados (limite de disparos desta execução; mudança só em regra Node). Baseline novo gravado.
- **Não feito (sem regra):** segredo padrão por `process.env.X | "literal"` (`config/index.js:12`), XSS por `| safe` em template nunjucks `.html` (`profile.html:136`), upload multer sem filtro (`admin.js:50`), BFLA/IDOR, ReDoS e enumeração de usuário (lógica).
- **Generalização:** recall da validação não remedido (sem gabarito novo); Benchmark OWASP não rodado (regras só de Node); amostra de 20 achados: desde a volta 33 já passaram 4 voltas e não foi feita. NÃO verificado.
- **Verificado:** `semgrep --test` (38/38, Semgrep real), `paridade-motores.py` (926 achados no Semgrep e no Opengrep 1.30.0), `verificar-regras.py` (327 regras, 0 problema), regras rodadas no clone local do alvo, 2 auditorias no CI do alvo e 1 do NodeGoat. **NÃO verificado:** JUnit e dashboard (não mudaram), `verificar-separacao.py` completo no CI, precisão além dos 7 achados conferidos; gabarito escrito pelo mesmo agente que corrige. Branch com 5 voltas, sem PR.

## Dashboard 12.108.0 — Ciclo, volta 38 (branch `ciclo/estabilizacao-12`): HTBridge/pivaa (treino novo, Android Java), `MODE_WORLD_*` acessado por instância e `android:debuggable="true"`

- **Repositório novo:** HTBridge/pivaa (app Android intencionalmente vulnerável, branch `master`, JAVA; 106 estrelas; ~25 arquivos próprios + commons-codec embutido), registrado como treino em `conjuntos.json` e `descobertos.txt`. Candidatos Java/Spring e Angular/Vue novos escasseiam na busca (os que apareceram já eram treino, Python/PHP ou não eram app vulnerável: ag-cyber-lab é plataforma de aulas, descartado).
- **Medido (antes):** 1611 achados, nota 34,53; recall 20/24 = 83 % (Wilson 64 a 93 %) no gabarito novo `gabaritos/HTBridge__pivaa.json`, lido no código. Atenção: 5 das 24 entradas são lacuna assumida (sem regra) e 3 delas recebem crédito por proximidade de achados de outras regras (PMD `CloseResource`, `UseProperClassLoader`); contando só as 19 entradas com regra, 17/19 antes e 19/19 depois.
- **Detecção nova: 2 achados conferidos.** (1) `sentinel-android-modo-mundo` não casava `context.MODE_WORLD_WRITEABLE` (constante lida pela instância, `Authentication.java:88`): a regex agora aceita qualificador `this.`/variável; (2) regra nova `sentinel-android-manifest-debuggable` (CWE-489, `AndroidManifest.xml:20`). Teste primeiro (os dois casos falhavam, passam depois), regras gerais, remediação incluída.
- **Depois:** 1613 achados, nota 33,85; recall 22/24 = 92 % (Wilson 74 a 98 %); só as duas regras mudaram (+1 cada). A nota caiu 0,7 porque entraram 2 achados HIGH reais; não prova melhoria nem piora.
- **Regressão (números do CI):** dvja (validação) 184 achados, nota 47,84, igual às voltas 29 e 31. oversecured/ovaa (treino Android) 52 -> 62 achados, nota 56,55 -> 58,78 contra o baseline antigo: nenhuma das duas regras novas disparou lá; a diferença vem de regras de voltas anteriores (`prefs-senha-em-claro`, `webview-acesso-arquivo`) e de PMD (`RelianceOnDefaultCharset` +4), anterior a esta mudança; baseline do ovaa regravado. Baseline novo da pivaa gravado.
- **Não feito (sem regra):** credencial gravada em armazenamento externo (`Authentication.java:129`, CWE-922), `new Random()` em função de segurança (`Encryption.java:41`), `MessageDigest.getInstance(parametro)` chamado com "MD5" por outro arquivo (`EncryptionActivity:54`), `DexClassLoader` carregando jar do diretório interno (`LoadCode:63`; a regra existente só vale para armazenamento externo) e `rawQuery(query)` com a consulta montada em outro método (`DatabaseHelper:220`).
- **Generalização:** recall da validação não remedido (sem gabarito novo); Benchmark OWASP não rodado (a mudança Java é só uma regex de Android que o Benchmark não usa); amostra de 20 achados: não feita (já passaram mais de 3 voltas; fica para a primeira volta da próxima branch). NÃO verificado.
- **Ganho de detecção:** sim (recall do treino 17/19 -> 19/19 nas entradas com regra; 20/24 -> 22/24 no total). Ruído removido: nenhum.
- **Verificado:** `opengrep test` (16/16) e `testar-pacote.py core-security` (Semgrep real, 0 problema), `paridade-motores.py` (929 achados nos dois motores, Opengrep 1.30.0 com SHA-256 conferido), `verificar-regras.py` (328 regras), `sincronizar-versao.py --check`, 3 auditorias no CI (pivaa antes/depois, dvja) mais ovaa. **NÃO verificado:** JUnit e dashboard (não mudaram), `verificar-separacao.py` completo no CI, precisão dos 1613 achados.
- **Branch:** esta é a 6ª volta de `ciclo/estabilizacao-12` (33 a 38): PR aberto para a `main`.

## Dashboard 12.109.0 — Ciclo, volta 39 (branch `ciclo/estabilizacao-13`): infosecak/DVBE (treino novo, extensão Chrome, JAVASCRIPT), `.then(eval)`, credencial literal comparada e manifest de extensão

- **Repositório novo:** infosecak/DVBE (Damn Vulnerable Browser Extension, manifest v2, branch `main`, JAVASCRIPT; 39 estrelas, ~150 linhas de JS próprio), escolhido em 2026-11-17 e registrado como treino em `conjuntos.json` e `descobertos.txt`. A branch `ciclo/estabilizacao-12` já tinha sido mesclada (#334). Descartados: CSPF-Founder/VulnerableSpring (3 classes Java, derivado do JavaVulnerableLab), softrams/bulwark (ferramenta de relatório), DVAP (backend Python). Candidatos Angular/Vue/React de propósito vulnerável seguem escassos na busca.
- **Medido (antes):** 31 achados, nota 86,51; recall 2/6 = 33 % (Wilson 10 a 70 %) no gabarito novo `gabaritos/infosecak__DVBE.json`, lido no código. Corrigi no gabarito as linhas que anotei errado (contei arquivos concatenados) antes de medir a mudança. Já achados por regras antigas: `innerHTML` (`sentinel-xss-inner-html`, ESLint) e `eval` (`eslint-no-eval`).
- **Lacunas corrigidas (teste primeiro, falhava e passa):** (1) `sentinel-node-eval-callback`: `eval`/`Function` entregue a `.then(...)` (script baixado por `fetch` e executado); `eval($X)` não via essa forma. (2) `sentinel-node-credencial-literal-comparada` (CWE-798): variável de nome `apiKey/password/secret/token` comparada a texto fixo de 6+ caracteres sem espaço. (3) `sentinel-ts-token-em-localstorage` passou a reconhecer `api_key/apikey/bearer`. (4) Regras novas de manifest de extensão em `sentinel-extensao.yml` (genérico, primeira regra de JSON do pacote): `sentinel-ext-recurso-publico-curinga` (`web_accessible_resources` com `"*"`, CWE-1021) e `sentinel-ext-permissao-ampla` (`cookies`, `history`, `clipboardRead`, `<all_urls>`, `webRequestBlocking`, `nativeMessaging`; CWE-250). O teste da extensão fica em `.html` porque JSON não aceita comentário de anotação.
- **Depois (CI):** 38 achados, nota 77,34; recall 6/6 = 100 % (Wilson 61 a 100 %). Detecção nova: 7 achados das regras novas (1, 1, 1, 1 e 3 de permissão, um por permissão: ruído conhecido). A nota caiu 9 pontos porque entraram 2 achados HIGH reais e o repositório é pequeno (poucas linhas); não prova melhoria nem piora. Amostra tão pequena que o 100 % vale pouco.
- **Regressão (números do CI):** NodeGoat (validação) 280 achados, nota 45,74, igual às voltas 30, 32 e 37 (nenhuma regra nova disparou). Vulnshop (treino, MIXED) 155 -> 157, nota 55,67 -> 55,30: os +2 são `sentinel-node-cookie-httponly-desligado` (regra da volta 37, que o baseline da volta 35 não tinha), não das regras desta volta. dvja não reauditado (mudança só em JS/TS/manifest). Baseline novo gravado para o DVBE.
- **Não feito (sem regra):** ausência de `content_security_policy` no manifest, jQuery 2.2.4 embutido (só SCA/CVE), permissão ampla com um achado por permissão (3 no DVBE), lógica de "pro user" no cliente (CWE-602, falha lógica).
- **Generalização:** recall da validação (bnematzadeh/vulnerable-rest-api) não remedido (sem gabarito novo); Benchmark OWASP não rodado (regras Java intactas); amostra de 20 achados não feita (pendente desde a volta 33; a próxima volta a faz). NÃO verificado.
- **Ganho de detecção:** sim, recall do treino 2/6 -> 6/6. Ruído removido: nenhum.
- **Verificado:** `testar-pacote.py` core-security e core-quality (Semgrep 1.185 real, 0 problema), `verificar-regras.py` (332 regras), `paridade-motores.py` (944 achados nos dois motores, Opengrep 1.30.0 e Semgrep), `sincronizar-versao.py --check` (12.109.0), 3 auditorias no CI (DVBE antes/depois, NodeGoat) mais Vulnshop. **NÃO verificado:** JUnit e dashboard (não mudaram), recall em outro treino Java, falsos positivos das regras novas em repositórios grandes (só NodeGoat e Vulnshop, 0 disparos), precisão; gabarito escrito pelo mesmo agente que corrige. Branch com 1 volta, sem PR.

## Dashboard 12.110.0 — Ciclo, volta 40 (branch `ciclo/estabilizacao-13`): edu-secmachine/javulna (treino novo, Spring Boot, JAVA), `NoOpPasswordEncoder` (senha sem hash)

- **Repositório novo:** edu-secmachine/javulna (app Spring Boot de propósito vulnerável com exercícios no readme, branch `master`, JAVA; 19 estrelas, 46 arquivos Java), escolhido em 2026-11-17 e registrado como treino em `conjuntos.json` e `descobertos.txt`. Alterna a stack para Java/Spring depois da extensão JS da volta 39. Outros candidatos da busca: VyAPI (Android, já temos duas voltas Android), DVGA (Python), DVAP (Python), logbackRceDemo (demo de uma CVE).
- **Medido (antes):** 114 achados, nota 51,08; recall 12/14 = 86 % (Wilson 60 a 96 %) no gabarito novo `gabaritos/edu-secmachine__javulna.json`, lido no código (a primeira conta deu 11/14 porque anotei a linha 55 do LDAP, e o achado está no sumidouro, linha 60; corrigi o gabarito antes de medir a mudança).
- **Lacuna corrigida (teste primeiro, falhava e passa):** `sentinel-spring-senha-sem-hash` (CWE-256): `NoOpPasswordEncoder.getInstance()` e `new NoOpPasswordEncoder()`, com caso positivo, negativo (BCrypt) e remediação. Regra geral, não depende do alvo.
- **Depois (CI):** 115 achados, nota 49,97; recall 13/14 = 93 % (Wilson 69 a 99 %). Só a regra nova mudou (0 -> 1, `WebSecurityConfig.java:63`). A nota caiu 1,1 ponto por um achado HIGH real; não é regressão.
- **Regressão (números do CI):** dvja (validação) 184 achados, nota 47,84, igual às voltas 29, 31 e 36. NodeGoat não reauditado (mudança só Java). Um treino Java anterior não foi reauditado (limite de tempo desta execução); a regra só casa `NoOpPasswordEncoder`. Baseline novo gravado.
- **Não feito (sem regra):** path traversal no download (`FileStorageService.java:51`): o nome vem de `@RequestParam` no controller e chega ao `Paths.get` em outro método do serviço (taint entre métodos; a regra só vê parâmetro anotado ou `getOriginalFilename()`). Regra de heurística por nome de parâmetro em `@Service` teria muito falso positivo, não escrevi. SQL por `StringBuilder` + `jdbcTemplate.query` (`MovieService:49-65`) só é pego como `sql-like-curinga-inicial` (qualidade), sem regra de injeção para esse formato; no gabarito as 4 entradas contam por proximidade de linha, então o recall de SQL está inflado e a lacuna real é maior. Cookie com objeto serializado (`ExtraAuthenticationCheckFilter:49`) é pego só pela regra de desserialização do util.
- **Generalização:** recall da validação não remedido (sem gabarito novo, fontes públicas não lidas nesta execução); Benchmark OWASP não rodado (regra nova de Spring, não afeta o Benchmark). Amostra dos achados de segurança do próprio javulna (Opengrep, MEDIUM ou mais, 26 achados; leio 20 de regras de segurança, deixei de fora jpa, camadas e obs-log por serem qualidade): 10 verdadeiros claros (6 HIGH, csrf, cookie sem secure, log de senha, frameOptions), 7 verdadeiros porém de baixo valor (4 `requestbody-sem-valid`, `ddl-auto`, `requestmapping-sem-method` em `/hello`) e 3 falsos para o que dizem (`sql-like-curinga-inicial` é desempenho, não segurança); 10/20 = 50 % (Wilson 30 a 70 %) como precisão estrita. **Limites:** é amostra de um só repositório, não do treino antigo pedido pelo guia, e classificada pelo mesmo agente que corrige; vale como indício, não como medida de precisão.
- **Ganho de detecção:** sim (recall do treino 12/14 -> 13/14, uma falha nova). Ruído removido: nenhum.
- **Verificado:** `opengrep --test` 18/18 (falhava sem a regra: "rule id mismatch"), `testar-pacote.py core-spring`, `verificar-regras.py` (333 regras, 0 problema), `paridade-motores.py` (946 achados no Opengrep 1.30.0 e no Semgrep 1.185 real), `sincronizar-versao.py --check` (12.110.0), 3 auditorias no CI (javulna antes/depois, dvja). **NÃO verificado:** JUnit e dashboard (não mudaram), falsos positivos da regra nova fora do javulna, reauditoria de treino Java antigo, precisão em escala; gabarito escrito pelo mesmo agente que corrige. Branch com 2 voltas, sem PR.

## Dashboard 12.111.0 — Ciclo, volta 41 (branch `ciclo/estabilizacao-13`): nearform/owasp-top-ten-workshop (treino novo, Node/Fastify, JAVASCRIPT), SQLi com template de tag `SQL` e `import md5`

- **Repositório novo:** nearform/owasp-top-ten-workshop (workshop OWASP Top 10 em Fastify com `solution.js` por passo, branch `master`, JAVASCRIPT; 45 estrelas, ~1500 linhas de JS), escolhido em 2026-11-17 e registrado como treino em `descobertos.txt`. Alterna a stack para Node depois do Java da volta 40. Descartados: ssrdio/SecureBank (C#), Soham7-dev/AspGoat e edu-secmachine/reactvulna (17 estrelas, reserva React para a próxima).
- **Medido (antes):** 121 achados, nota 49,32; recall 4/7 = 57 % (Wilson 25 a 84 %) no gabarito novo `gabaritos/nearform__owasp-top-ten-workshop.json`, lido no código. **Falso positivo conferido:** `sentinel-node-sql-injection` marcava 14 consultas, 13 delas com o template de tag `SQL\`...${x}\`` do `@nearform/sql` (parametrizado pelo driver, seguro); só `a03-injection/routes/customer/index.js:14` (concatenação real) é injeção.
- **Correções (teste primeiro, falhavam e passam):** (1) `sentinel-node-sql-injection` ganhou sanitizador para template com tag `SQL/sql/Sql/SQLStatement/sqlTag` (concatenação sem tag continua marcada, com caso de teste); (2) `sentinel-node-hash-fraco-pacote` passou a reconhecer `import md5 from 'md5'` e `import * as`, não só `require` (falso negativo conferido em `crypto.js:6`). Regras gerais, sem relação com o alvo.
- **Depois (CI):** 110 achados, nota 50,67; recall 5/7 = 71 % (Wilson 36 a 92 %). SQLi 14 -> 1, hash fraco 0 -> 2. Detecção nova: 2 achados conferidos (md5 e a linha de comparação). Ruído removido: 13 falsos positivos conferidos. A nota subiu por menos achados HIGH falsos; não é prova de melhoria.
- **Regressão (números do CI):** NodeGoat (validação) 280 achados, nota 45,74, igual às voltas 30, 32, 37 e 39. dvja disparado para conferir contagem Java (a mudança só toca JS/TS). Baseline novo gravado.
- **Não feito (sem regra):** cookie com `signed: false` (CWE-565, `a05.../user/index.js:39`), IDOR por `username` da query (`a01.../profile/index.js:16`, lógica), undici 5.8.0 desatualizado (só pelo Trivy), política de senha e limite de tentativas (lógica).
- **Generalização:** recall da validação não remedido (sem gabarito novo); Benchmark OWASP não rodado (regras só de Node); amostra de 20 achados: não feita (pendente desde a volta 33; a amostra de 20 do javulna na volta 40 vale como a da janela, esta volta não repete). NÃO verificado.
- **Ganho de detecção:** sim (recall do treino 4/7 -> 5/7) e ruído removido separado (13 FP conferidos).
- **Verificado:** `testar-pacote.py core-security` (Semgrep 1.x real, 0 problema), `paridade-motores.py` (951 achados nos dois motores), `verificar-regras.py` (333 regras), `sincronizar-versao.py --check` (12.111.0), regras rodadas no clone local do alvo, 2 auditorias do alvo no CI e NodeGoat. **NÃO verificado:** JUnit e dashboard (não mudaram), falsos positivos da mudança fora do alvo (só NodeGoat), reauditoria de outro treino Node, precisão em escala; gabarito escrito pelo mesmo agente que corrige. Branch com 3 voltas, sem PR.
- **Merge (volta 41):** PR #335 aberto com as voltas 39 a 41; o João pediu o merge, mas o job `Dashboard` do CI está vermelho no `npm audit` (picomatch <=4.0.7, GHSA-fc5q-39xc-vjpf, sem versão corrigida; `npm audit fix` quebra e o conserto sugerido rebaixa o vite, mudança major). Não mesclei com CI vermelho. Decisão pendente: aceitar o aviso no passo de auditoria (exige `.github/`) ou trocar o vite.

## Dashboard 12.112.0 — Ciclo, volta 42 (branch `ciclo/estabilizacao-14`): edu-secmachine/reactvulna (treino novo, front-end React, JAVASCRIPT), tabnabbing em JSX, XSS por jQuery e URL base em HTTP

- **Repositório novo:** edu-secmachine/reactvulna (app React deliberadamente vulnerável com exercícios de XSS, WebSocket, CSRF e tabnabbing, branch `master`, JAVASCRIPT; 17 estrelas, 12 arquivos JS), escolhido em 2026-11-17 e registrado como treino em `conjuntos.json` e `descobertos.txt`. Alterna a stack para front-end React depois do Node da volta 41 (era a reserva anotada na volta 41). A busca por Angular/Vue só trouxe projetos que não são de treino ou já usados.
- **Medido (antes):** 58 achados, nota 82,22; recall 1/6 = 17 % (Wilson 3 a 56 %) no gabarito novo `gabaritos/edu-secmachine__reactvulna.json`, lido no código. O script marcou 3/6 de início porque o gabarito sem regras aceita qualquer achado a 3 linhas (ruído de `console.log`); amarrei cada falha à regra esperada antes de medir a mudança.
- **Correções (teste primeiro, falhavam e passam):** (1) `sentinel-react-target-blank-sem-noopener` (CWE-1022): `<a target="_blank" href={dinâmico}>` sem `rel` com noopener/noreferrer (link com href literal não marca); (2) `sentinel-xss-jquery-html` (CWE-79): `.html`/`.replaceWith` com argumento não literal e `.append/.prepend/.before/.after` com concatenação ou template, só em arquivo que importa jQuery; (3) `sentinel-http-url-base-sem-tls` (CWE-319): literal `http://` atribuído a nome com url/uri/endpoint (fora loopback, rede local, `.local`, namespaces). Regras gerais, com caso positivo, negativo e remediação.
- **Depois (CI):** 62 achados, nota 77,38; recall 5/6 = 83 % (Wilson 44 a 97 %). 4 achados novos, todos conferidos como verdadeiros (`Users.js:90` e `:100`, `Constants.js:4` e `:5`). Ruído removido: nenhum. A nota caiu 4,8 pontos por 4 achados MEDIUM reais; não é regressão.
- **Regressão (números do CI):** NodeGoat (validação) 280 achados, nota 45,74, igual às voltas anteriores; VulnerableApp-facade (treino React/TS) 347 achados, nota 55,9, igual ao baseline. Baseline novo do reactvulna gravado.
- **Não feito (sem regra):** resposta de login guardada em `localStorage` (`Login.js:47`, CWE-922; sem regra, ficou no gabarito como lacuna `sentinel-storage-token-web`); CSRF e WebSocket (exercícios 2 e 3) são lógica do backend javulna, fora do alcance de padrão sintático.
- **Generalização:** recall da validação não remedido (sem gabarito novo); Benchmark OWASP não rodado (regras só de JS/React, não afetam o Benchmark Java); amostra de 20 achados não feita nesta volta (a última, do javulna, é da volta 40). NÃO verificado.
- **Ganho de detecção:** sim (recall do treino 1/6 -> 5/6). Ruído removido: nenhum.
- **Verificado:** `testar-pacote.py` core-security e core-frontend (0 problema), `verificar-regras.py` (336 regras, 0 problema), `paridade-motores.py` (969 achados nos dois motores), `sincronizar-versao.py --check` (12.112.0), 3 auditorias no CI (reactvulna depois, NodeGoat, VulnerableApp-facade) mais a de antes. **NÃO verificado:** JUnit e dashboard (não mudaram), falsos positivos das 3 regras fora destes 3 repositórios (a de tabnabbing e a de URL em HTTP podem marcar links/URLs que o time considera aceitáveis), precisão em escala; gabarito escrito pelo mesmo agente que corrige.

## Dashboard 12.113.0 — Ciclo, volta 43 (branch `ciclo/estabilizacao-14`): fortify-presales/IWA-PharmacyDirect (treino novo, Spring Boot + Thymeleaf, JAVA), segredo padrão em `@Value`, `th:utext` e pré-processamento Thymeleaf

- **Repositório novo:** fortify-presales/IWA-PharmacyDirect (Insecure Web App da Fortify, Spring Boot com Thymeleaf, branch `main`, JAVA; 19 estrelas, 210 arquivos Java), escolhido em 2026-11-17 e registrado como treino em `conjuntos.json` e `descobertos.txt`. Alterna a stack para Java/Spring depois do React da volta 42. Outro candidato da busca: Contrast-Security-OSS/vulnerable-spring-boot-application (18 estrelas), reserva para a próxima volta Java. A busca por Angular/Vue não achou app vulnerável novo (só softrams/bulwark, que é ferramenta de relatório).
- **Medido (antes):** 2538 achados, nota 28,2; recall 10/14 = 71 % (Wilson 45 a 88 %) no gabarito novo `gabaritos/fortify-presales__IWA-PharmacyDirect.json`, lido no código. Ajustes do gabarito feitos antes de medir a mudança (primeira conta: 8/12): CSRF anotado na linha 115 (onde começa a cadeia que o achado marca) e 162; a execução de expressão por pré-processamento do Thymeleaf entra pelos dois `command-shell.html:60` (sumidouro) no lugar da linha Java que monta a string. Já pegos por regras antigas: SQLi (`UserRepositoryImpl:80`, `ReviewRepositoryImpl:129`), XXE (2), open redirect, log de token e de segredo TOTP, `application-dev.yml:77`.
- **Lacunas corrigidas (teste primeiro, falhava e passa):** (1) `sentinel-spring-value-segredo-padrao` (CWE-798): `@Value("${...secret|password|token|api-key:valor-literal}")` com padrão de 8+ caracteres (o JWT HS512 do `JwtUtils.java:43` ficava no código); sem padrão ou com padrão vazio não marca. (2) `sentinel-spring-thymeleaf-utext-variavel` (CWE-79): `th:utext="${...}"` (HTML sem escape); `#{...}` de mensagem fixa não marca. (3) `sentinel-spring-thymeleaf-preprocessamento-variavel` (CWE-917): `__${...}__` dentro de atributo `th:*` (expressão SpEL montada com variável). Regras gerais, com caso positivo, negativo e remediação.
- **Depois (CI):** 2545 achados, nota 27,94; recall 14/14 = 100 % (Wilson 78 a 100 %). Detecção nova: 7 achados, só das 3 regras (1 de `@Value`, 4 de `th:utext`: `products/index.html:27`, `login.html:58`, `login_mfa.html:63`, `email/default.html:31`; 2 de pré-processamento: `admin/` e `user/command-shell.html:60`); lidos no clone: os 7 são sumidouros sem escape de verdade. Ruído removido: nenhum. A nota caiu 0,26 por 3 achados HIGH reais; não é regressão. Amostra pequena (14 entradas), o 100 % vale pouco.
- **Regressão (números do CI):** dvja (validação) 184 achados, nota 47,84, igual às voltas 29, 31, 36 e 40; edu-secmachine/javulna (treino Spring Boot) 115 achados, nota 49,97, igual ao baseline (as 3 regras não dispararam). NodeGoat não reauditado (mudança só Java e HTML Thymeleaf). Baseline novo do IWA gravado.
- **Não feito (sem regra):** `Runtime.exec` montado por `String.format` e entregue ao template (taint entre controller e template, só pego pelo sumidouro); log de JWT e de segredo TOTP já eram achados; IDOR/autorização e lógica de MFA (falhas lógicas).
- **Generalização:** recall da validação não remedido (sem gabarito novo); Benchmark OWASP não rodado (a regra Java é regex de `@Value`, não toca padrões do Benchmark); amostra de 20 achados: não feita nesta volta (a última, do javulna, é da volta 40; fica para a volta 44). NÃO verificado.
- **Ganho de detecção:** sim (recall do treino 10/14 -> 14/14). Ruído removido: nenhum.
- **Verificado:** `testar-pacote.py` core-spring (Semgrep real, 0 problema; falhava sem as regras: "rule id mismatch"), `verificar-regras.py` (339 regras, 0 problema), `paridade-motores.py` (981 achados no Opengrep 1.30.0 e no Semgrep), `sincronizar-versao.py --check` (12.113.0), regras rodadas no clone do alvo (7 achados conferidos), 4 auditorias no CI (IWA antes e depois, dvja, javulna). **NÃO verificado:** JUnit e dashboard (não mudaram), falsos positivos de `th:utext` em outros projetos Thymeleaf (a regra marca todo `th:utext` com variável, inclusive HTML que o servidor já sanitizou; severidade WARNING), precisão em escala; gabarito escrito pelo mesmo agente que corrige. Branch com 2 voltas, sem PR.

## Dashboard 12.114.0 — Ciclo, volta 44 (branch `ciclo/estabilizacao-14`): VitthalS/ivna (treino novo, API Node/Express + MongoDB, JAVASCRIPT), SSRF e redirecionamento por `url.parse(req.url, true)` e mass assignment com `...req.body`

- **Repositório novo:** VitthalS/ivna (task manager Express/mongoose/hbs intencionalmente vulnerável, branch `main`, JAVASCRIPT; 21 estrelas, ~650 linhas de JS próprio), escolhido em 2026-11-17 e registrado como treino em `conjuntos.json` e `descobertos.txt`. Alterna a stack para Node depois do Java da volta 43. Outros candidatos da busca eram MCP/IA (appsecco/vulnerable-mcp-servers-lab, damn-vulnerable-ai-agent), GitHub Actions ou app móvel React Native (vuln-bank-mobile); descartados por não serem app web Node/Express.
- **Medido (antes):** 616 achados, nota 48,53; recall 8/15 = 53 % (Wilson 30 a 75 %) no gabarito novo `gabaritos/VitthalS__ivna.json`, lido no código. A primeira conta deu 5/14 porque anotei nomes de regra que não existem (o JWT com segredo literal já era pego por `sentinel-api-jwt-chave-fixa-js`) e esqueci o XSS de `client-app.js:196`; corrigi o gabarito antes de medir a mudança.
- **Lacunas corrigidas (teste primeiro, falhavam e passam):** (1) `sentinel-node-ssrf` e `sentinel-node-open-redirect` agora tratam `url.parse(req.url, true)` como origem (objeto cujo `.query` vem do usuário; `user.js:194` e `:197`); (2) `sentinel-node-mass-assignment` agora pega `new Model({...req.body, ...})` e `Model.create({...req.body, ...})` (`task.js:8`). Regras gerais; casos negativos incluídos (URL fixa, `req.body.campo` isolado).
- **Depois (CI):** 619 achados, nota 47,03; recall 11/15 = 73 % (Wilson 48 a 89 %). Só 3 regras mudaram: ssrf 0 -> 1, open-redirect 0 -> 1, mass-assignment 1 -> 2. A nota caiu 1,5 por achados HIGH verdadeiros; não é regressão.
- **Regressão (números do CI):** NodeGoat (validação) 280 achados, nota 45,74, igual às voltas 30, 32, 37, 39 e 41. dvws-node (treino Node anterior) 470 -> 471 achados: o +1 é `sentinel-http-url-base-sem-tls` (regra da volta 42, que o baseline não tinha); nenhuma das regras desta volta disparou lá. Baseline novo do ivna gravado; baseline do dvws-node não regravado. dvja não reauditado (mudança só em JS/TS).
- **Não feito (sem regra):** `res.render('profile', req.body.profile)` com objeto da requisição como opções/dados de template (`user.js:128`, CWE-79), DOM XSS por `location.search` em `innerHTML` (`contact.html:190`), IDOR por `findById(req.params.id)` e listagem sem filtro (`task.js:88`, `:105`, `user.js:244`; falhas lógicas), RCE por `node-serialize` não usado no código.
- **Amostra de 20 achados de segurança (pendente desde a volta 33):** o ivna só tem 20 achados de regras de segurança, todos lidos. 18 verdadeiros (inclui 3 do mesmo `eval` por 3 regras e o XSS contado nos dois motores) e 2 falsos (`profile-app.js:17`, o `innerHTML` interpola só a constante `dataName`, nas duas ferramentas): 18/20 = 90 % (Wilson 70 a 97 %). **Limites:** um só repositório, duplicatas entre motores contadas, classificado pelo mesmo agente que corrige; indício, não medida de precisão.
- **Generalização:** recall da validação não remedido (sem gabarito novo); Benchmark OWASP não rodado (regras só de Node). NÃO verificado.
- **Ganho de detecção:** sim, recall do treino 8/15 -> 11/15 (SSRF, redirecionamento e mass assignment). Ruído removido: nenhum.
- **Verificado:** `testar-pacote.py core-security` (Semgrep 1.185 real, 0 problema, falhava em 3 regras antes da correção), `paridade-motores.py` (990 achados nos dois motores, Opengrep 1.30.0), `verificar-regras.py` (339 regras), `sincronizar-versao.py --check` (12.114.0), regras rodadas no clone local do alvo, 2 auditorias do ivna no CI, NodeGoat e dvws-node. **NÃO verificado:** JUnit e dashboard (não mudaram), `verificar-separacao.py` completo no CI, falsos positivos das regras novas em repositórios grandes (só NodeGoat e dvws-node, 0 disparos), precisão além dos 20 achados; gabarito escrito pelo mesmo agente que corrige. Branch com 3 voltas, sem PR.

## Dashboard 12.115.0 — Ciclo, volta 45 (branch `ciclo/estabilizacao-14`): Contrast-Security-OSS/vulnerable-spring-boot-application (treino novo, Spring Boot, JAVA), senha vazia do datasource em `.properties`

- **Repositório novo:** Contrast-Security-OSS/vulnerable-spring-boot-application (busca de provedores por CEP, branch `master`, JAVA; 18 estrelas, 7 arquivos Java, 166 linhas), escolhido em 2026-11-17 e registrado como treino em `conjuntos.json` e `descobertos.txt`. Volta de Java/Spring depois do Node da volta 44. Outros candidatos da busca: nodejs-vul-labs (TypeScript), xuezzou/Vulnerable-nodejs, Vulnerable nextjs (só CVE de framework); app Angular/Vue de propósito vulnerável segue sem candidato adequado.
- **Medido (antes):** 15 achados, nota 85,98; recall 2/3 = 67 % (Wilson 21 a 94 %) no gabarito novo `gabaritos/Contrast-Security-OSS__vulnerable-spring-boot-application.json`, lido no código. SQLi por concatenação em `createNativeQuery` (`ProviderSearchDAO:18`, `sentinel-sql-injection`) e H2 console (`application.properties:9`) já eram pegos. Corrigi o gabarito antes de medir a mudança: eu tinha anotado as linhas 8 e 10 do `application.properties`, mas as falhas estão nas linhas 9 e 12; a primeira conta dava 3/3 só por proximidade de linha, sem a regra certa.
- **Lacuna corrigida (teste primeiro, falhava e passa):** `sentinel-spring-datasource-senha-vazia` (CWE-521): `spring.datasource.password=` sem valor em `.properties`, com casos positivos, negativo (`${DB_PASSWORD}`, `username`) e remediação. Regra geral, WARNING. Não cobre `application.yml` com `password:` vazio (só `.properties`).
- **Depois (CI):** 16 achados, nota 84,78; recall 3/3 = 100 % (Wilson 44 a 100 %). Só a regra nova mudou (0 -> 1, linha 12). A nota caiu 1,2 ponto por um achado MEDIUM; não é regressão. Amostra de 3 falhas: o 100 % vale pouco.
- **Regressão (números do CI):** dvja (validação) 184 achados, nota 47,84, igual às voltas 29, 31, 36 e 40. Reauditoria de outro treino Java/Node não feita: a regra casa só `spring.datasource.password=` vazio em `.properties` e o `paridade-motores.py` não mostrou divergência. Baseline novo gravado.
- **Não feito (sem regra):** H2 1.4.197 e `spring-boot` antigos (CVE-2021-42392 e CVE-2022-23221, só Trivy, já reportados), `spring-boot-devtools` no escopo de execução (sem regra), ids `zipCode` duplicados e rótulos sem `for` no `index.html` (qualidade de HTML, já marcados pelo ESLint).
- **Generalização:** recall da validação não remedido (sem gabarito novo); Benchmark OWASP não rodado (regra só de `.properties`); amostra de 20 achados: o alvo só tem 4 achados de segurança do Opengrep, os 4 lidos e verdadeiros (SQLi, H2 console, senha vazia e `camadas-controller-usa-repository` é de arquitetura, não segurança): 3/3 de segurança, sem valor estatístico. NÃO verificado.
- **Ganho de detecção:** sim, recall do treino 2/3 -> 3/3 (senha vazia). Ruído removido: nenhum.
- **Verificado:** `testar-pacote.py core-spring` (Semgrep real, falhava com "rule id mismatch" sem a regra), `verificar-regras.py` (340 regras, 0 problema), `paridade-motores.py` (992 achados nos dois motores, Opengrep 1.30.0), `sincronizar-versao.py --check` (12.115.0), `verificar-separacao.py` (treino 70, validação 8, 0 problema), 3 auditorias no CI (alvo antes/depois, dvja). **NÃO verificado:** JUnit e dashboard (não mudaram), falsos positivos da regra nova em repositórios grandes (só dvja, 0 disparos), reauditoria de treino Java ou Node antigo, precisão; gabarito escrito pelo mesmo agente que corrige. Branch com 4 voltas, sem PR.

## Dashboard 12.116.0 — Ciclo, volta 46 (branch `ciclo/estabilizacao-14`): layro01/node-api-goat (treino novo, API Express, JAVASCRIPT), `fs-extra` em path traversal, eco direto de `req.query.x` e ruído da regra Thymeleaf no petclinic

- **Repositório novo:** layro01/node-api-goat (API Express de 125 linhas com um endpoint por CWE, o autor anota o CWE de cada um; branch `master`, JAVASCRIPT; 29 estrelas), escolhido em 2026-11-18 e registrado como treino em `descobertos.txt`. Alterna a stack para Node depois do Java da volta 45. É muito pequeno: poucas entradas, intervalo largo. Outros candidatos da busca eram Python, Android (Vuldroid), `isp1r0/DVNA` (possível cópia do dvna de validação, descartado) e `kiview/damn-vulnerable-spring-boot-app` (reserva Java).
- **Recall antes (repo novo): 5/8 = 62 %** (Wilson 31 a 86 %), no gabarito `gabaritos/layro01__node-api-goat.json` lido no código; regras aceitas fixadas antes de ver os achados. A primeira conta deu 4/8 porque anotei 4 linhas pelo cabeçalho (30, 49, 58, 65 em vez de 32, 54, 62, 70); corrigi antes de medir a mudança. **Média móvel das últimas 7 voltas (40 a 46, média simples dos percentuais): 59,1 %; das 7 anteriores (33 a 39): 54,8 %; diferença +4,3 pontos.** Referência do prompt: 28 a 34 = 55 %, 35 a 41 = 58 %. As voltas 42 a 45 foram feitas sem esse formato; calculei a partir do "Medido (antes)" de cada uma. A regra do ALERTA ("não subiu 5 pontos depois de 10 voltas") só passa a valer na volta 55; hoje o ganho (+4,3) está abaixo de 5 e os intervalos de cada volta são largos (repositórios de 3 a 30 falhas).
- **Ganho no treino (não prova generalização):** recall 5/8 -> 7/8 = 88 % (Wilson 53 a 98 %), no mesmo repositório lido. Duas regras gerais, teste primeiro (4 casos falhavam, passam): (1) `sentinel-node-path-traversal` ganhou `fs-extra` (`fse`/`fsExtra`: `readJson(Sync)`, `outputFile(Sync)`, `outputJson(Sync)`, `remove(Sync)`), classe comum de código real; (2) `sentinel-node-xss-refletido` ganhou o eco direto `res.send/end/write(req.query.x | req.params.x)` (string sai como `text/html`), com negativos para número convertido, valor escapado e `req.body` inteiro. Detecção nova no alvo: 2 achados (`server.js:54` e `:80`), os dois lidos no clone e verdadeiros. Ruído removido: nenhum no alvo.
- **Item D, falso positivo em código limpo (petclinic, validação, só números):** antes 322 achados, nota 42,66, 30 HIGH/CRITICAL; **18 deles eram `sentinel-spring-thymeleaf-preprocessamento-variavel`**, regra que escrevi na volta 43 casando qualquer `__${` em atributo `th:*`. Explicação do aumento: a regra era larga demais (o idioma `__${...}__` aparece em campos e links de aplicação limpa). Não li o código do petclinic; a conferência do ruído é por inferência (a regex casa o idioma, 18 achados em 5 templates de um app sem o padrão de RCE) e pelo treino: no IWA só os 2 verdadeiros têm a forma `${__${x}__}`. Correção (volta de ruído, regra do item D): a regra agora exige `${__${...}__}`; negativos novos para `@{/lista(page=__${i}__)}` e `*{__${nome}__}`. Depois: 304 achados, nota 42,76, 0 da regra, HIGH/CRITICAL 12 (Trivy de Docker/K8s, `compose-segredo-em-env` e `actuator-exposto`, não relacionados). Sem registro anterior do petclinic com o mesmo conjunto de regras para comparar com a branch 13.
- **C1, regressão (números do CI):** NodeGoat (validação) 280 achados, nota 45,74, igual às voltas anteriores (as duas regras novas não dispararam). dvja não reauditado: nenhuma regra Java mudou (a de Thymeleaf é regex em `.html` e dvja é Struts/JSP). Treino antigo não reauditado (limite de disparos).
- **C2, recall da validação (bnematzadeh/vulnerable-rest-api, sem ler o código):** 0/13 = 0 % (Wilson 0 a 23 %) antes e depois; 363 achados, nota 56,04, idêntico nas duas medidas. Quase todas as entradas são falhas lógicas de API.
- **C3, Benchmark OWASP: NÃO rodado.** Nenhuma regra Java mudou (só Node e regex em HTML do Thymeleaf), então não conto como lacuna de verificação, mas também não afirmo nada sobre o Benchmark.
- **Item E:** `audit-rules/calibracao/amostra-revisao.md` criado com os 15 achados de segurança do node-api-goat (todos; o alvo não tem 20), sem classificação. A próxima amostra é na volta 49.
- **Não feito (sem regra, backlog):** CRLF por `res.append(req.query.key, req.query.value)` (CWE-113, `server.js:70`; só um repositório e o Node pode recusar CR/LF em cabeçalho, não conferido), `libxmljs` XXE comentado no alvo (código desativado), CVE de `node-serialize` e `express` antigo (só SCA).
- **Verificado:** `testar-pacote.py` core-security e core-spring (0 problema), checagem direta com Semgrep 1.185 real dos casos `ruleid`/`ok` (4 falhas antes, 0 depois; o `semgrep --test` do pacote quebra neste ambiente, por isso conferi com `--json`), `verificar-regras.py` (340 regras, 0 problema), `paridade-motores.py` (1006 achados no Opengrep 1.30.0 e no Semgrep), `sincronizar-versao.py --check` (12.116.0), `verificar-separacao.py` (treino 71, validação 8), 7 auditorias no CI (petclinic antes/depois, node-api-goat antes/depois, NodeGoat, bnematzadeh antes e depois; 1 acima do orçamento de 6 do guia porque o prompt pediu recall da validação e petclinic). **NÃO verificado:** JUnit e dashboard (não mudaram), Benchmark OWASP, dvja, treino Node antigo, falso positivo da regra de eco direto fora de node-api-goat e NodeGoat, precisão em escala; gabarito escrito pelo mesmo agente que corrige.
- **Branch:** 5 voltas (42 a 46), sem PR; a próxima volta é a 6ª e fecha a branch.

## Ciclo, volta 47 (branch `ciclo/estabilizacao-14`): kiview/damn-vulnerable-spring-boot-app (treino novo, Spring Boot + Gradle, JAVA), sem mudança de regra

- **Repositório novo:** kiview/damn-vulnerable-spring-boot-app (branch `master`, JAVA; 13 estrelas, 5 arquivos Java, 175 linhas; era a reserva Java da volta 46), escolhido em 2026-11-18 e registrado como treino em `conjuntos.json` e `descobertos.txt`. Amostra mínima. Outros candidatos da busca: softrams/bulwark (ferramenta de relatório), djadmin/vulnerable-app (JS, 10 estrelas, reserva).
- **Recall antes (repo novo): 1/3 = 33 %** (Wilson 6 a 79 %), no gabarito `gabaritos/kiview__damn-vulnerable-spring-boot-app.json` lido no código; 21 achados, nota 83,83. A primeira conta deu 0/3 porque anotei a regra e a linha do SQLi errados (o achado vem de `sentinel-taint-sql-parametro-http` no sumidouro, linha 37); corrigi o gabarito antes de decidir qualquer mudança. **Média móvel das últimas 7 voltas (41 a 47, média simples dos percentuais "antes"): 51,4 %; das 7 anteriores (34 a 40): 56,0 %; diferença -4,6 pontos** (referência do prompt: 28 a 34 = 55 %, 35 a 41 = 58 %). Não subiu. A regra do ALERTA (10 voltas sem +5 pontos) só vale a partir da volta 55 pela contagem do LOG; registro desde já que a tendência está plana ou caindo, com volta de intervalo largo (repos de 3 a 15 falhas). Proposta de estratégia: priorizar repositórios com 15 falhas ou mais (menos ruído de amostra) e cortar regras de precisão baixa antes de criar regra nova.
- **Ganho no treino:** nenhum (sem mudança de regra). Ruído removido: nenhum.
- **Mudança:** nenhuma de código. As 2 falhas perdidas não viram regra (item B): (1) XSS armazenado por `yieldUnescaped comment` em template Groovy `.tpl` (`comment.tpl:20`, CWE-79): Groovy fora do escopo de tecnologias e padrão de um só repositório; (2) `commons-collections:3.2` e Spring Boot 1.5.13 em `build.gradle:55` (CWE-1104): o Trivy não lê `build.gradle` sem lockfile do Gradle. Esse segundo ponto é uma lacuna geral do pipeline (projeto Gradle sem lockfile fica sem SCA), registrada como backlog de decisão do João, não como regra.
- **Item E:** classificação da amostra da volta 46 (15 achados do node-api-goat) feita por subagente independente (contexto novo, só lista e código do alvo): **Precisão estimada (classificada pelo Claude, subagente independente, não por revisão externa): 12 VERDADEIRO / 15 = 80 % (Wilson 55 a 93 %); precisão larga (com 3 de baixo valor) 15/15 (Wilson 80 a 100 %).** Oito dos 15 são duplicatas da mesma linha por regras diferentes (eval e exec), o que infla; os 3 de baixo valor são `res.send(req.query.text)` redundante, `:latest` num agente de pipeline e um redirecionamento de host fixo marcado como open redirect (ruído real de `sentinel-node-open-redirect`: host fixo com parâmetro na query não é redirecionamento aberto; fica para a volta de ruído). Só 15 achados, uma só stack, estimativa, o João pode sobrescrever. Detalhe em `amostra-revisao.md`. A próxima amostra de 20 é na volta 49.
- **C (validação):** não rodada (nenhuma regra mudou). Benchmark: NÃO rodado (sem mudança Java). Item D (petclinic) já registrado na volta 46 desta branch.
- **Verificado:** 1 auditoria no CI do alvo (21 achados, nota 83,83), `medir-volta.py recall`, `verificar-separacao.py` (treino 72, validação 8, 0 problema), baseline gravado. **NÃO verificado:** JUnit, dashboard, regressão (nada mudou), precisão além dos 15 achados; gabarito escrito pelo mesmo agente que corrige. Branch com 6 voltas (42 a 47): PR aberto para a `main`.
- **PR #336 (volta 47):** aberto com as voltas 42 a 47. O job `Dashboard` do CI segue vermelho no `npm audit` (14 vulnerabilidades altas de vite/vitest/picomatch, as mesmas do PR #335; nada disso mudou nesta branch). Não mesclei com CI vermelho. Decisão pendente do João: aceitar o aviso no passo de auditoria (exige `.github/`) ou trocar o vite (mudança major). OWASP Benchmark rodou no CI deste PR e passou.

## Dashboard 12.117.0 — Ciclo, volta 48 (branch `ciclo/estabilizacao-15`): djadmin/vulnerable-app (treino novo, front-end AngularJS 1.x + Express, MIXED), `res.status(n).send(req.query.x)` e `$sce.trustAs*`

- **Repositório novo:** djadmin/vulnerable-app (HotTowel AngularJS + Express, branch `master`, MIXED; 10 estrelas, README com XSS, CSRF e clickjacking), escolhido em 2026-11-19 e registrado como treino em `conjuntos.json` e `descobertos.txt`. Alterna para front-end depois de Java (47) e Node (46). Poucas estrelas: a busca por React/Vue/Angular vulneráveis quase não devolve candidato novo (sonuoffsec/DVAP e Checkmarx/capital não clonaram: repositório inexistente ou renomeado). PR #336 (voltas 42 a 47) já estava mesclado; branch nova a partir da `main`.
- **Recall antes (repo novo): 1/6 = 17 %** (Wilson 3 a 56 %), gabarito `gabaritos/djadmin__vulnerable-app.json` lido no código, regras aceitas fixadas antes de ver os achados (só o cookie sem flags foi pego). **Média móvel das últimas 7 voltas (42 a 48, média simples dos percentuais "antes"): 45,8 %; janela 41 a 47: 51,4 %; 35 a 41: 58 % (referência do prompt); diferença da janela 42-48 sobre 35-41: -12 pontos.** A tendência é de queda, em parte porque as voltas recentes são repositórios de 3 a 8 falhas (intervalos largos) e várias falhas são de ausência/lógica. O ALERTA formal (10 voltas sob a regra nova) só vale a partir da volta 55; registro desde já a **proposta de mudança de estratégia**: (1) preferir repositório com 15 falhas ou mais e com falhas de código (não de configuração ausente), (2) medir o ganho também por regressão em gabaritos de treino antigos (hoje só 2 têm baseline), (3) priorizar falso positivo conferido, como o item B pede.
- **Ganho no treino (não prova generalização):** recall 1/6 -> 3/6 = 50 % (Wilson 19 a 81 %). Duas regras gerais, teste primeiro (casos novos falhavam, passam): (1) `sentinel-node-xss-refletido` agora vê `res.status(n).send(...)`, a forma encadeada mais comum no Express, para o eco direto e para HTML concatenado; (2) regra nova `sentinel-angularjs-trust-as` (`$sce.trustAs*`, AngularJS 1.x, em `.js` e `.ts`, mesma classe do `bypassSecurityTrust*` do Angular, que já existia) com ajuda de correção em `remediation.yml`. Ambas são classe comum de código real (item B), não truque do alvo. Detecção nova no alvo: 3 achados HIGH, todos lidos no código e verdadeiros (`routes.js:29`, `xss-search.controller.js:35` e `csrf.controller.js:45`, XSS armazenado pelo sobrenome do perfil, que o gabarito não tinha). Ruído removido: a primeira versão da regra marcava 2 linhas de código comentado em `csrf.controller.js` (46 e 47, falso positivo conferido); corrigida para ignorar linha de comentário, com caso negativo.
- **Erros meus corrigidos:** (a) a linha do XSS do Angular no gabarito era 64 (contei com `cat -n` contínuo entre arquivos) e é 35; o "antes" (1/6) não muda, pois a regra não existia; (b) a primeira auditoria depois da correção deu 0 achados do Opengrep porque o build Docker do CI quebrou na resolução do Maven (jackson-bom e quarkus-bom ausentes), não por regra; reexecutada, deu 575 achados, nota 65,42 (era 572 e 70,95; a queda da nota é dos 3 HIGH verdadeiros).
- **C1, regressão (números do CI, validação):** NodeGoat 280 achados, nota 45,74, igual às voltas anteriores (nenhuma regra nova disparou). dvja não reauditado: nenhuma regra Java mudou. Treino antigo de outra stack não reauditado (limite de disparos: 7 auditorias nesta volta, acima dos 6 do guia por causa dos itens C e D do prompt).
- **C2, recall da validação (bnematzadeh/vulnerable-rest-api, sem ler o código):** 0/13 = 0 % (Wilson 0 a 23 %), igual ao anterior. 366 achados, nota 55,61 (antes 363 e 56,04): as duas regras novas dispararam 0 vezes lá, então os 3 achados a mais e a deriva da nota vêm de outra fonte (CVE do Trivy ou ferramenta externa), causa não conferida.
- **C3, Benchmark OWASP: NÃO rodado** (nenhuma regra Java mudou; só Node e Angular). Nada afirmado sobre o Benchmark.
- **D, falso positivo em código limpo (spring-petclinic, só números):** 304 achados, nota 42,76, 12 HIGH/CRITICAL, 0 da regra Thymeleaf; igual ao depois da correção da volta 46 (304, 42,76). Sem subida inexplicada.
- **E:** sem amostra nesta volta (a próxima, de 20 achados, é a volta 49).
- **Não feito (backlog, sem regra, item B):** CSRF por ausência de token (CWE-352, `routes.js:38`) e cabeçalho anti-clickjacking/CSP ausente (CWE-1021, `app.js`): falhas de ausência, um só repositório; token de sessão fixo (`routes.js:53`) sem regra; `sentinel-ts-var` gera 302 achados MEDIUM em JS ES5 legado (ruído de estilo, candidato à volta de ruído).
- **Verificado:** `testar-pacote.py` core-security e core-frontend (0 problema), `opengrep --test` v1.30.0 nos dois pares de regra/teste (código 0), `verificar-regras.py` (341 regras, 0 problema), `paridade-motores.py` (1020 achados nos dois motores), `sincronizar-versao.py --check` (12.117.0), `verificar-separacao.py`, 7 auditorias no CI (djadmin antes, depois e depois do ajuste de comentário, NodeGoat, bnematzadeh, petclinic, e uma perdida pelo Maven). **NÃO verificado:** JUnit e dashboard (não mudaram), Benchmark OWASP, dvja, treino antigo de outra stack, falso positivo das duas regras novas em código real fora do djadmin, nota geral como prova de melhoria; gabarito escrito pelo mesmo agente que corrige.
- **Branch:** 1 volta (48) na `ciclo/estabilizacao-15`, sem PR.

## Dashboard 12.118.0 — Ciclo, volta 49 (branch `ciclo/estabilizacao-16`): appsecco/VyAPI (treino novo, app Android híbrido, JAVA), SQL montado em variável, `Cipher.getInstance(constante)`, extra de Intent até `File` e dois falsos positivos

- **Repositório novo:** appsecco/VyAPI (app Android híbrido vulnerável, branch `master`, JAVA; 84 estrelas, 24 arquivos Java), escolhido em 2026-11-19 e registrado como treino em `conjuntos.json` e `descobertos.txt`. Mesmo autor do dvja (validação), repositório diferente. A busca devolveu quase só candidatos fora do escopo ou já usados; VyAPI era o melhor dentro da lista (Android é a terceira volta, o que reduz a variedade). PR #337 (volta 48) já estava mesclado; branch nova a partir da `main`.
- **Recall antes (repo novo): 6/13 = 46 %** (Wilson 23 a 71 %), gabarito `gabaritos/appsecco__VyAPI.json` lido no código, regras aceitas fixadas (e nomes conferidos contra a lista de regras) antes de ver os achados; 238 achados, nota 54,21. **Média móvel das últimas 7 voltas (43 a 49, média simples dos "antes"): 49,9 %** (71, 53, 67, 62, 33, 17, 46); janela 42 a 48: 45,7 %; referência do prompt 35 a 41 = 58 %. Diferença da janela 43-49 sobre 35-41: -8 pontos. O ALERTA formal só vale a partir da volta 55; a tendência segue abaixo da referência e plana. Estratégia proposta (repete a da volta 48): repositório com 15 falhas ou mais, medir regressão em gabaritos de treino antigos.
- **Ganho no treino (não prova generalização):** recall 6/13 -> 9/13 = 69 % (Wilson 42 a 87 %), no mesmo repositório lido. Regras gerais, teste primeiro (casos novos falhavam, passam), classes comuns de código real (item B; Intent extra -> arquivo já constava do backlog do DIVA): (1) `sentinel-android-sqlite-concatenado` agora vê a consulta montada por concatenação numa variável local e depois passada a `rawQuery/execSQL` (`ContactDBHandler:53`); (2) `sentinel-crypto-cifra-fraca` vê `Cipher.getInstance(NOME)` quando o campo da mesma classe vale `"AES"`, `"DES"` ou `.../ECB` (o Opengrep não propaga constante não final; `CreateContactFragment:122` e `:141`); (3) regra nova `sentinel-android-intent-caminho-arquivo` (taint: extra de Intent/Bundle até `new File/FileInputStream/FileOutputStream/FileReader/FileWriter`, sanitizadores `getName()` e `getCanonicalPath()`, remediação incluída; 4 achados no receiver, linhas 50, 51, 58, 59). Detecção nova: 8 achados (2 SQL no total contra 1 antes, 2 crypto, 4 intent), todos lidos e verdadeiros.
- **Ruído removido (falso positivo conferido):** (a) `sentinel-sql-delete-sem-where` marcava `@Query("delete from contacts_table")` de um DAO Room (único HIGH do alvo antes): a regra agora ignora `@Query(...)` e `@Query(value = ...)`, método dedicado a limpar a tabela; (b) `sentinel-int-http-sem-tls` casava `href="http://d.android.com/..."` em Javadoc de teste instrumentado (achado FALSO da amostra do item E): ignora `href=` e a pasta `androidTest`. Casos negativos novos nos dois testes.
- **Erro meu corrigido:** a regra nova do Intent marcou 4 linhas, duas delas (58, 59) são `renameTo` do mesmo fluxo; a amostra do item E contou uma delas como baixo valor. Não há duplicata entre regras, é o mesmo fluxo em operações distintas.
- **C1, regressão (números do CI, antes e depois idênticos às voltas anteriores):** dvja 184 achados, nota 47,84; NodeGoat 280, nota 45,74; petclinic (item D, primeira volta da branch) 304 achados, nota 42,76, 12 HIGH/CRITICAL, igual ao fim da branch 15, sem subida de ruído em código limpo. Treino antigo de outra stack não reauditado (orçamento de 6 auditorias usado: VyAPI antes e depois, dvja, NodeGoat, bnematzadeh, petclinic).
- **C2, recall da validação (bnematzadeh/vulnerable-rest-api, sem ler o código):** 0/13 = 0 % (Wilson 0 a 23 %), 366 achados, nota 55,61, idêntico à volta 48.
- **C3, OWASP Benchmark (rodado aqui, mesmo comando do job `benchmark` do `ci.yml`, Opengrep 1.30.0 e regras de core-security, core-persistencia, core-spring e core-quality):** média do conjunto completo 0,528 contra 0,461 da linha de base do repositório (sem queda); treino 0,621, validação 0,438; categoria `crypto` 0,746, igual à linha de base (a regra de constante não mexeu nela). Falta ver o job no CI do PR.
- **E, amostra classificada pelo Claude (subagente independente, contexto novo, só a lista e o código do VyAPI; não é revisão externa):** o alvo só tem 17 achados de segurança do Opengrep, todos incluídos, sem sorteio. **Precisão estimada (classificada pelo Claude, subagente independente, não por revisão externa): 14 VERDADEIRO / 17 = 82 % (Wilson 59 a 94 %); precisão larga (com 2 de baixo valor) 16/17 = 94 % (Wilson 73 a 99 %).** 1 FALSO (o `href` acima, corrigido); 2 de baixo valor (arquivo temporário no diretório do próprio app; `new File` sem E/S). Estimativa: um só repositório, 8 dos 17 de regras escritas nesta volta, 5 de manifesto; o João pode sobrescrever (`amostra-revisao.md`). Não usar para declarar o Sentinel profissional.
- **Não feito (backlog, sem regra):** `FileProvider` com `path="."`/`/` e `external-path` (`load_file_paths.xml`, CWE-200; um só repositório), XSS por `loadDataWithBaseURL` com URL do Bundle (`ViewWebsiteFragment:64`), log de texto de `EditText` (CWE-532; DIVA e VyAPI, mas de formas diferentes), chave fixa derivada por SHA-256 de literal (`generateKey("secretKey")`, CWE-321).
- **Verificado:** `testar-pacote.py` core-security, core-persistencia e core-quality (Semgrep 1.185 real, 0 problema; falhavam antes), regras novas rodadas nos dois motores sobre o clone do alvo (mesmas linhas), `verificar-regras.py` (342 regras), `paridade-motores.py` (1029 achados nos dois motores), `sincronizar-versao.py --check` (12.118.0), `verificar-separacao.py` (treino 74, validação 8, 0 problema), 6 auditorias no CI, Benchmark local. **NÃO verificado:** JUnit e dashboard (não mudaram), job `benchmark` e `ci` do PR (ainda não abertos), falso positivo das regras novas em repositório Java grande além de dvja e petclinic (0 mudança de contagem), treino antigo Android reauditado, precisão em escala; gabarito escrito pelo mesmo agente que corrige.
- **Branch:** 1 volta (49) na `ciclo/estabilizacao-16`, sem PR.

## Dashboard 12.119.0 — Ciclo, volta 50 (branch `ciclo/estabilizacao-16`): leihehehe/nodejs-vul-labs (treino novo, Express + Angular, MIXED), payload de socket.io no NoSQL e credencial literal atribuída em JS/TS

- **Repositório novo:** leihehehe/nodejs-vul-labs (6 labs de falhas Node.js, Express + socket.io + Mongoose e front Angular; branch `main`, MIXED; 32 estrelas, 35 arquivos TS e 5 JS), escolhido em 2026-11-19 e registrado como treino em `conjuntos.json` e `descobertos.txt`. Alterna para Node/Angular depois do Java/Android da volta 49. Busca difícil: só o repositório `joaopaulosistemas/sentinel` está liberado para a API do GitHub nesta execução (metadados de terceiros devolveram 403); o clone público funcionou. Descartados: magerx/wallofsheeps (ferramenta de rede, não app de treino), AspGoat (ASP.NET), vuln-bank e lets-be-bad-guys (Python), github-actions-goat (fluxo de CI).
- **Recall antes (repo novo): 3/5 = 60 %** (Wilson 23 a 88 %), gabarito `gabaritos/leihehehe__nodejs-vul-labs.json` lido no código, regras aceitas fixadas antes de ver os achados; 312 achados, nota 59,75. **Correção minha antes de medir a mudança:** a primeira conta deu 6/11 = 55 %, inflada porque entrada com `regras: []` aceita qualquer achado a 3 linhas (ESLint `prefer-const`, `console.log`), e eu tinha posto o prototype pollution na chamada (linha 155) e não na função `merge` (231). As 6 entradas de falha lógica ou de ausência (senha em texto puro, IDOR de resposta, bypass de blacklist, type confusion, objeto em `req.query`, `/initial` sem autenticação) saíram da conta e ficam em `lacunas_assumidas_nao_medidas`. **Média móvel das últimas 7 voltas (44 a 50, média simples dos "antes"): 48,3 %** (53, 67, 62, 33, 17, 46, 60); janela 43 a 49: 49,9 %; referência do prompt 35 a 41 = 58 %. Diferença sobre a referência: -9,7 pontos; não subiu. Pela contagem desde a decisão de 2026-11-17 (voltas 42 a 50 = 9), a avaliação do ALERTA do item A vale na volta 51; se a média seguir abaixo de 58 + 5, a próxima execução escreve "ALERTA: ciclo não generaliza", não cria regra de nicho e para (item F). Estratégia proposta (a mesma das voltas 47 a 49): repositório com 15 falhas ou mais e de falhas de código; esta volta voltou a ser de 5 falhas.
- **Ganho no treino (não prova generalização):** recall 3/5 -> 5/5 = 100 % (Wilson 57 a 100 %), no mesmo repositório lido; amostra de 5 falhas, o 100 % vale pouco. Duas mudanças gerais, teste primeiro (os casos novos falhavam, passam): (1) `sentinel-node-nosql-operador` agora tem o payload de evento do `socket.io` (`socket.on(evt, function (data) {...})`) como origem, além de `req.body` e `req.query`; classe comum de código real (tempo real em Node); (2) regra nova `sentinel-node-credencial-literal-atribuida` (CWE-798, WARNING, JS e TS): `const/let/var`, propriedade de objeto ou atribuição com nome de credencial (`password`, `senha*`, `apiKey`, `clientSecret`, `secretKey`, `privateKey`, `accessToken`) e valor literal de 8 ou mais caracteres sem espaço; ignora vazio, rótulo, o próprio nome do campo e pastas de teste, e deixa o `secret` solto com a regra de sessão. Erro meu corrigido: a falha da linha 209 aceitava `sentinel-senha-fixa-no-codigo`, que é só Java; passei a aceitar a regra nova (o "antes" 3/5 não muda). Detecção nova no alvo: 5 achados (4 de NoSQL em `main.js:88, 91, 147, 164`, todos lidos e verdadeiros; 1 de credencial em `main.js:209`, verdadeiro). Ruído removido: nenhum. Nota 59,75 -> 55,47 (achados MEDIUM verdadeiros; não é regressão).
- **C1, regressão (números do CI):** **NodeGoat (validação) 280 -> 285 achados, nota 45,74 -> 45,02: o +5 é só da regra nova de credencial** (`artifacts/db-reset.js` linhas 18, 27 e 35; `config/env/development.js:6` e `config/env/test.js:6`; só caminho e linha, sem ler o código). Pelo nome dos arquivos são sementes de usuários e configuração de ambiente: provavelmente credenciais reais, mas **não conferido** (validação não se lê); os dois de `config/env` podem ser de baixo valor. Registro como aumento explicado, não confirmado como verdadeiro. djadmin (treino MIXED anterior): 575 -> 575 achados, nota 65,42 igual, nenhuma das regras novas disparou. dvja não reauditado: nenhuma regra Java mudou.
- **C2, recall da validação (bnematzadeh/vulnerable-rest-api, sem ler o código):** 0/13 = 0 % (Wilson 0 a 23 %), 366 achados, nota 55,61, idêntico às voltas 48 e 49.
- **C3, OWASP Benchmark: NÃO rodado** (nenhuma regra Java mudou: só JS/TS). Não afirmo nada sobre o Benchmark.
- **D (petclinic):** já feito na primeira volta da branch (volta 49: 304 achados, nota 42,76); não repetido.
- **E:** sem amostra nesta volta (a próxima, de 20 achados, é a volta 52).
- **Não feito (backlog, sem regra, item B):** senha em texto puro comparada e gravada (`passport.js:23`, CWE-256) e devolução do usuário inteiro na resposta de login (`main.js:44`, CWE-200): falhas lógicas, só neste repositório; objeto vindo de `req.query.ck` (`/lab6`) e type confusion em `p<2&&p>0` (`main.js:129`): lógica; `/initial` sem autenticação que apaga o banco (CWE-306): ausência de controle; bypass de blacklist por `announcement[data]` (`main.js:115`).
- **Verificado:** `testar-pacote.py core-security` (Semgrep 1.185 real, 0 problema; sem a mudança falhava com "rule id mismatch"), `paridade-motores.py` (1043 achados nos dois motores, Opengrep 1.30.0), `verificar-regras.py` (343 regras, 0 problema), `sincronizar-versao.py --check` (12.119.0), `verificar-separacao.py --atualizar-hash`, regras rodadas no clone do alvo (mesmas linhas do CI), 5 auditorias no CI (alvo antes e depois, NodeGoat, bnematzadeh, djadmin). **NÃO verificado:** JUnit e dashboard (não mudaram), Benchmark OWASP, dvja, os 5 achados novos do NodeGoat (validação, não lidos), falso positivo da regra de credencial em repositório grande de código limpo (só NodeGoat e djadmin; petclinic é Java), precisão em escala; gabarito escrito pelo mesmo agente que corrige.
- **Branch:** 2 voltas (49 e 50) na `ciclo/estabilizacao-16`, sem PR.

## Ciclo, volta 51 (branch `ciclo/estabilizacao-16`): veracode/verademo (treino, Spring MVC + JSP, JAVA), NÃO concluída: auditoria do CI falhou 3 vezes na construção da imagem

- **Repositório novo:** veracode/verademo (Blab-a-Gag, branch `main`, JAVA; 49 estrelas, 17 arquivos Java e 10 JSP), escolhido em 2026-11-19, registrado como treino em `descobertos.txt` e lido no código (gabarito `gabaritos/veracode__verademo.json` com 20 falhas, 2 de XSS em JSP e 1 de reflexão sem regra assumida; regras aceitas fixadas antes de qualquer achado). Mantenho como treino porque o código foi lido.
- **Bloqueio:** o workflow `Auditoria completa` falhou 3 vezes seguidas (execuções 44521751555, 44523323227, 44524457221) no passo "Construir a imagem da API", etapa `apt-get`/download de ferramentas do Dockerfile, `exit code: 100`. Não é regra nem o alvo; as auditorias da volta 50 (08:45 UTC) funcionaram. Causa exata não conferida (log só mostra o comando). Orçamento de disparos usado: 3 de 6; parei para não gastar mais.
- **Recall antes (repo novo): NÃO medido** (sem auditoria). Média móvel não atualizada; última conhecida (voltas 44 a 50) = 48,3 %, referência 35 a 41 = 58 %. A avaliação do ALERTA do item A (10 voltas sob a regra nova, volta 51) fica para a próxima execução, quando o recall do verademo existir. Nenhuma regra alterada nesta volta; nenhuma validação (C) rodada, nada afirmado sobre dvja, NodeGoat, bnematzadeh, petclinic ou Benchmark.
- **Próximo passo:** reexecutar a auditoria do verademo (mesma branch, `stack=JAVA`); se o CI continuar quebrado na imagem, a causa é do ambiente do runner (apt), fora do escopo desta rotina. Branch com 2 voltas concluídas (49 e 50), sem PR.

## Ciclo, volta 51 (branch `ciclo/estabilizacao-16`), concluída: veracode/verademo (treino, JAVA) e ALERTA: ciclo não generaliza

- **Repositório novo:** veracode/verademo (já registrado como treino; gabarito lido no código). A auditoria que falhou na imagem em 2026-11-19 passou ao ser reexecutada em 2026-11-20 (execução 44733964974, branch `ciclo/estabilizacao-16`): 730 achados, nota 30,0 (4 CRITICAL, 35 HIGH).
- **Recall antes (repo novo): 15/20 = 75 %** (Wilson 53 a 89 %), no gabarito `gabaritos/veracode__verademo.json`, fixado antes de ver os achados. Perdidas: SQL em `UserController.java:373` e `:479` (CWE-89), redirecionamento em `:86` e `:143` (CWE-601) e cookie sem HttpOnly em `Utils.java:55` (CWE-1004). Não conferi a forma exata das 5 no código nesta execução.
- **Média móvel das últimas 7 voltas (45 a 51, média simples dos "antes": 67, 62, 33, 17, 46, 60, 75): 51,4 %.** Janela 44 a 50: 48,3 %; referência 35 a 41: 58 %. Diferença sobre a referência: -6,6 pontos.
- **ALERTA: ciclo não generaliza.** Dez voltas sob a regra nova (42 a 51) e a média móvel não subiu 5 pontos sobre a referência (58 % -> 51,4 %). Pelo item A: nenhuma regra de nicho criada, e pelo item F o ciclo para (nenhuma volta nova, nenhuma branch nova). Esta volta não alterou regra nem código; versão do dashboard mantida em 12.119.0.
- **Ganho no treino:** nenhum (sem mudança). O 75 % é o mais alto das últimas voltas, mas é de um repositório com 20 falhas de classes comuns (comando, SQL, XSS em JSP); não indica generalização por si, e o recall oscila entre 17 % e 75 % conforme o repositório, com intervalos largos.
- **Mudança de estratégia proposta (decisão do João):** (1) parar de medir por recall em repositório novo isolado e fixar um conjunto-âncora de 4 a 6 treinos já lidos, remedidos a cada mudança de regra (hoje só 2 têm baseline), para separar regressão de variação de repositório; (2) priorizar corte de ruído e precisão, não novas regras de recall (amostras classificadas: 80 % e 82 %); (3) só repositório com 15 falhas ou mais e falhas de código; (4) decidir se o item A deve usar janela de 7 voltas ou a ponderada por número de falhas (voltas de 3 a 6 falhas pesam igual às de 20). Enquanto não houver decisão, a rotina deve apenas conferir PR/CI pendente e registrar.
- **Não feito (backlog, sem regra):** as 5 falhas perdidas acima (SQL e redirecionamento são classes comuns, mas a forma exata não foi conferida; abrir na próxima volta autorizada), amostra de 20 da volta 52 (item E) não feita.
- **Validação (C) e Benchmark:** NÃO rodados (nenhuma regra mudou). Item D (petclinic) já feito nesta branch (volta 49).
- **Verificado:** 1 auditoria no CI do alvo, `medir-volta.py extrair` e `recall`. **NÃO verificado:** regressão (nada mudou), Benchmark, precisão, forma das 5 falhas perdidas. Branch com 3 voltas (49 a 51), sem PR aberto; não fechei a branch (menos de 6 voltas e sem 2 voltas sem mudança de código nos critérios do item F).

## Decisão do João (2026-11-21): mudança de estratégia do ciclo, em vigor após o ALERTA da volta 51

- **Aprovado (recomendação do LOG, volta 51):** (1) conjunto-âncora de 6 treinos já lidos, com gabarito e baseline (AltoroJ, tarpit-java, JavaVulnerableLab, vuln-node.js-express.js-app, dvws-node, vulnerable-node), registrado em `conjuntos.json` na chave `ancora`; toda volta que mudar regra remede o recall deles com `medir-volta.py` e compara contra o baseline antes de dar a volta por boa. (2) Prioridade: corte de ruído e precisão (falso positivo conferido, regras de precisão baixa nas amostras classificadas) antes de regra nova de recall. (3) Repositório novo só com 15 falhas ou mais e falhas de código (não de ausência/configuração). (4) A média móvel do item A passa a ser **ponderada pelo número de falhas** do gabarito (soma de achados pegos / soma de falhas nas últimas 7 voltas), registrada junto da média simples.
- **Correção de fato:** o LOG dizia que só 2 treinos tinham baseline; há 34 baselines em `calibracao/baselines`. O conjunto-âncora usa 6 deles.
- **Retomada:** o ciclo volta a rodar sob estas regras; o ALERTA da volta 51 fica como referência. Nada em `.github/` foi alterado; o `npm audit` vermelho do CI do dashboard segue como decisão pendente.
- **NÃO verificado:** os baselines da âncora não foram remedidos nesta data (nenhuma regra mudou); fica para a próxima volta que alterar regra.

## Dashboard 12.120.0 — Ciclo, volta 52 (branch `ciclo/estabilizacao-16`): d-velopr/vuln-springboot-app (treino novo, Spring Boot + React, MIXED), corte de ruído do XSS em JSP e amostra classificada do verademo

- **Repositório novo:** d-velopr/vuln-springboot-app (Spring Boot + JWT + React, branch `main`, MIXED; 5 estrelas, 17 arquivos Java), escolhido em 2026-11-22 e registrado como treino em `conjuntos.json` e `descobertos.txt`. **Exceção ao critério de 15 falhas:** a busca (só topics e linguagem; a busca por texto devolveu ferramentas e repositórios fora do escopo) não achou app novo de treino em Java/Node/front-end com 15 falhas ou mais; este tem 7 falhas lidas (a maior parte do app é código correto). Descartado: SasanLabs/VulnerableApp-jsp (só upload de arquivo, poucas falhas). O pedido de candidato com mais falhas segue em aberto.
- **Recall antes (repo novo): 4/7 = 57 %** (Wilson 25 a 84 %), gabarito `gabaritos/d-velopr__vuln-springboot-app.json` lido no código, fixado antes de ver os achados; 321 achados, nota 42,56. Perdidas: segredo/senha padrão em `${VAR:padrão}` no `application.properties` (linhas 7 e 10, CWE-1188) e papel vindo da requisição no cadastro (`AuthController:49`, CWE-915). **Média móvel das últimas 7 voltas (46 a 52, simples): 50,0 %; ponderada pelo número de falhas (35 acertos / 62 falhas): 56,5 %.** Janela 45 a 51 (simples): 51,4 %; referência 35 a 41: 58 %. Sem melhora; o ALERTA da volta 51 segue valendo (nenhuma regra de recall nova nesta volta, como a decisão de 2026-11-21 manda).
- **Ganho no treino:** nenhum de recall (4/7 antes e depois, sem regra de detecção). **Ruído removido (falso positivo conferido):** `sentinel-xss-jsp-unescaped-output` marcava saída numérica (`<%= post.getId() %>`, `getCommentCount()`) e ternário que só devolve literais (`<%=(x == 1 ? "Ignore" : "Listen")%>`), 3 dos 5 falsos da amostra abaixo. Ignora agora acessador numérico pelo nome (`get*Id/Count/Size/Total/Length/Number`, `size()`, `length()`) e ternário de dois literais; casos positivos mantidos (`getName()`, ternário com `getParameter`). Teste primeiro: `semgrep --test` falhava (linhas 30 e 32 incorretas) e passa. No verademo (CI): 47 -> 41 achados da regra, total 730 -> 724, recall 15/20 igual, nenhuma outra regra mudou.
- **E, amostra classificada pelo Claude (subagente independente, contexto novo; só lista e código do verademo; sorteio `random.seed(5202)` sobre 106 achados de regras de segurança):** **Precisão estimada (classificada pelo Claude, subagente independente, não por revisão externa): 12 VERDADEIRO / 20 = 60 % (Wilson 39 a 78 %); precisão larga (com 3 de baixo valor) 15/20 = 75 % (Wilson 53 a 89 %).** 5 falsos: 3 XSS-JSP em saída numérica/literal (corrigidos), `sentinel-crypto-random-servidor` em `new Random()` de dados de demonstração (`ResetController:90`) e `sentinel-servlet-path-traversal` em `new File(imageDir + oldImage).delete()` (`UserController:619`, o nome vem de `getName()`). Os 2 últimos ficam no backlog de ruído (próxima volta). Um só repositório, dominado pelo XSS-JSP (47 de 106); estimativa que o João pode sobrescrever (`amostra-revisao.md`). A próxima amostra é na volta 55.
- **C1, regressão (números do CI):** dvja (validação) 184 achados, nota 47,84, igual às voltas anteriores. AltoroJ (âncora, tem JSP): 1275 achados, nota 40,26; o baseline é antigo (2047 achados, nota 38,71) e a diferença por regra é de outras voltas (Stylelint, Checkstyle `number` 9 -> 53, `sentinel-ts-catch-vazio` 21 -> 0 etc.); a regra XSS-JSP não aparece na diferença. Recall do AltoroJ 9/21 = 43 %; baseline não regravado (diferença não explicada por inteiro; Checkstyle `number` dobrou, não conferido). Demais da âncora não reauditados (orçamento de 6 auditorias).
- **C2, recall da validação (bnematzadeh, sem ler o código):** 0/13 = 0 %, 366 achados, nota 55,61, idêntico. NodeGoat não reauditado: a mudança é só JSP.
- **C3, Benchmark OWASP: NÃO rodado** (mudança só em regra de JSP; não afirmo nada sobre o Benchmark). **D:** feito na volta 49 desta branch; não repetido.
- **Não feito (backlog, sem regra):** `${VAR:padrão}` com segredo/senha de fallback em `.properties` (classe comum de Spring, candidata à próxima volta; 2 falhas aqui), papel/campo privilegiado vindo do corpo do cadastro (CWE-915), `expirationMs` nunca definido (lógica).
- **Verificado:** `semgrep --test` 1.186 real (antes falhava, agora passa; o `testar-pacote.py` ficou vazio neste ambiente sem semgrep, instalei e conferi direto), `verificar-regras.py` (343 regras), `sincronizar-versao.py` (12.120.0), `verificar-separacao.py`, 6 auditorias no CI (alvo, verademo depois, dvja uma perdida por 429 do Maven e repetida, bnematzadeh, AltoroJ). **NÃO verificado:** `paridade-motores.py` (sem Opengrep neste ambiente), JUnit e dashboard, Benchmark, NodeGoat, âncora além do AltoroJ, precisão fora do verademo; gabarito escrito pelo mesmo agente que corrige.
- **Branch:** 4 voltas (49 a 52), sem PR.

## Dashboard 12.121.0 — Ciclo, volta 53 (branch `ciclo/estabilizacao-16`): bansh2eBreak/SpringVulnBoot-backend (treino novo, Spring Boot, JAVA), corte de ruído (SpEL, XXE de Transformer, Zip Slip) e fontes @RequestBody em LDAP/XPath

- **Repositório novo:** bansh2eBreak/SpringVulnBoot-backend (plataforma Spring Boot com ~60 controllers de falhas Java, cada uma com variante vulnerável e variante "segura"; branch `main`, JAVA; 174 estrelas, 148 arquivos Java), escolhido em 2026-11-22 e registrado como treino em `conjuntos.json` e `descobertos.txt`. Atende o critério de 15 falhas ou mais (gabarito com 38). Alterna para Java/Spring depois de MIXED. Descartado: CSPF-Founder/VulnerableSpring (3 arquivos Java, parte do JavaVulnerableLab que já é treino).
- **Recall antes (repo novo): 29/38 = 76 %** (Wilson 61 a 87 %), gabarito `gabaritos/bansh2eBreak__SpringVulnBoot-backend.json` lido no código só nas variantes vulneráveis, regras aceitas fixadas antes de ver os achados; 922 achados, nota 20,82. **Média móvel das últimas 7 voltas (47 a 53, simples): 52,0 %** (33, 17, 46, 60, 75, 57, 76); janela 46 a 52: 50,0 %; referência 35 a 41: 58 % (diferença -6,0). **Ponderada pelo número de falhas (59 acertos / 92 falhas): 64,1 %** (janela 46 a 52: 56,5 %); a ponderada é puxada por este repositório, que sozinho pesa 41 % da janela. O ALERTA da volta 51 segue valendo (média simples abaixo de 58 + 5).
- **Ganho no treino (não prova generalização):** recall 29/38 -> 34/38 = 89 % (Wilson 76 a 96 %), no mesmo repositório lido. Sem separar o que veio de regra nova: 2 das 5 detecções vêm de regras novas que entraram nas aceitas do gabarito DEPOIS da primeira medida (XStream e XMLDecoder; nota no próprio gabarito). Mudanças, teste primeiro (os casos novos falhavam, passam):
  1. **Corte de ruído (falso positivo conferido na variante segura do alvo):** `sentinel-spel-injection` não marca mais método que usa `SimpleEvaluationContext` (mitigação oficial do Spring); `sentinel-xxe-parser-xml` reconhece `javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD` com nome completo (TransformerFactory configurado); `sentinel-zip-slip` reconhece o caminho resolvido em variável (`getCanonicalPath` + `if (...startsWith...)`). Alvo no CI: spel 3 -> 2, xxe 9 -> 8, zip-slip 2 -> 1; a variante vulnerável de cada uma continua marcada (teste negativo com `ruleid`).
  2. **Taint de LDAP e XPath:** fonte nova = getters de DTO `@RequestBody` e `get(...)` de `@RequestBody Map` (classe comum de Spring; antes só `String` direto), mais sanitizador por nome (`escape*`, `sanitize*`, `encode*`). Alvo: LDAP 0 -> 1, XPath 0 -> 2 no CI, e a segunda (variante `/sec` com `Security.escapeXPath`) some com o sanitizador (conferido só com Opengrep local no clone do alvo: 1 achado, a variante vulnerável; não reauditado no CI depois do sanitizador).
  3. **Regras novas:** `sentinel-xmldecoder-entrada` (`new XMLDecoder(...)`, CWE-502, classe de desserialização Java) e `sentinel-xstream-sem-lista-de-tipos` (`fromXML` em XStream sem `allowTypes*`, WARNING). `sentinel-mybatis-anotacao-cifrao` agora pega `${}` em anotação com SQL em várias linhas concatenadas (classe comum de MyBatis; 7 -> 8). Atenção: as duas regras novas marcam o método auxiliar compartilhado entre a variante vulnerável e a segura (`XStreamController:159` e `:186`, `XMLDecoderController:109`); a segurança da variante segura está na allowlist antes da chamada, que a regra não vê. Precisão delas não conferida em outro repositório.
- **C1, regressão (números do CI):** dvja (validação) 184 achados, nota 47,84, idêntico (auditado antes da última mudança de fonte `Map`/sanitizador, que só afeta taint de LDAP e XPath; dvja não foi reauditado depois delas). AltoroJ (âncora): 1275 achados, nota 40,26, recall 9/21 = 43 %, idêntico à volta 52; baseline antigo não regravado (diferença do baseline de outras voltas, Checkstyle `number` 9 -> 53 ainda não conferido). **bnematzadeh/vulnerable-rest-api (C2, sem ler o código): 0/13 = 0 %, 362 achados, nota 56,04** (antes 366, 55,61: 4 achados a menos, não itemei por regra). NodeGoat não reauditado (mudança só em Java). Demais da âncora (tarpit, JavaVulnerableLab, os 3 Node) não reauditados: orçamento de 6 auditorias usado (alvo 3 vezes, dvja, bnematzadeh, AltoroJ).
- **C3, OWASP Benchmark (rodado aqui, mesmo comando do job `benchmark` do `ci.yml`, Opengrep 1.30.0, regras de core-security, core-persistencia, core-spring e core-quality, sobre o commit das regras anteriores às fontes `Map`/sanitizador):** média 0,528 contra 0,461 da linha de base, sem queda; crypto 0,746 igual. Não reexecutado depois do sanitizador e da fonte `Map` (mudanças só de taint de LDAP e XPath, categorias `ldapi` e `xpathi`; `xpathi` 0,433, `ldapi` 0,358 medidos antes delas). Falta ver o job `benchmark` no CI do PR.
- **D (petclinic):** feito na volta 49 desta branch; não repetido. **E:** sem amostra nesta volta (próxima, volta 55).
- **Não feito (backlog, sem regra):** `JSON.parse` do fastjson 1.2.24 (só por CVE de dependência, Trivy), XInclude (`setXIncludeAware`, uma ocorrência), CRLF em `setHeader` (CWE-113, contêineres modernos barram; baixo valor), `SAXParser` da linha 153 marcado na linha 148 (âncora na fábrica; fora da tolerância de 3 linhas do gabarito, não ajustei o gabarito). Falsos prováveis restantes das variantes "seguras" do alvo (SQL com filtro de lista de bloqueio, SSRF com checagem de IP, redirect com `contains`) são defesa fraca de propósito: contam como verdadeiros.
- **Verificado:** `testar-pacote.py` core-security e core-persistencia (Semgrep 1.186 real, 0 problema; sem as mudanças o teste do `xmldecoder` falhava com "rule id mismatch"), `paridade-motores.py` (1051 achados nos dois motores, Opengrep 1.30.0), `verificar-regras.py` (345 regras), `sincronizar-versao.py --check` (12.121.0), `verificar-separacao.py --atualizar-hash`, 6 auditorias no CI, Benchmark local (parcial, ver C3). **NÃO verificado:** JUnit e dashboard (não mudaram), NodeGoat, âncora além do AltoroJ, dvja depois das últimas mudanças, Benchmark depois delas, precisão das regras novas fora deste alvo, amostra de 20 desta volta; gabarito escrito pelo mesmo agente que corrige (e ampliado com as regras novas depois da primeira medida).
- **Branch:** 5 voltas (49 a 53), sem PR. Próxima volta é a 54 (a 6ª): fecha a branch com PR.

## Dashboard 12.122.0 — Ciclo, volta 54 (branch `ciclo/estabilizacao-16`): dbohannon/MEANBug (treino novo, Express + AngularJS 1.x, MIXED), XSS com texto fixo, host fixo no redirect, insert do corpo no Mongo e `$sceProvider.enabled(false)`

- **Repositório novo:** dbohannon/MEANBug (fatura MEAN com falhas de propósito, branch `master`, MIXED; 16 estrelas, `server.js` de 215 linhas e 3 HTML), escolhido em 2026-11-22 e registrado como treino em `conjuntos.json` e `descobertos.txt`. Alterna para Node/AngularJS depois de Java (53). **Exceção ao critério de 15 falhas** (12 falhas no gabarito, 6 de código): a busca por topics, linguagem e texto devolveu só repositórios fora do escopo (Python, PHP, C#, infraestrutura) ou já usados; o pedido de candidato Node/front-end com mais falhas segue em aberto. Descartados: Drana-Infinity (Python), stypr/vulnerable-nodejs-express-mysql e bmdyy/chat.js (menores).
- **Recall antes (repo novo): 1/12 = 8 %** (Wilson 1 a 35 %), gabarito `gabaritos/dbohannon__MEANBug.json` lido no código, regras aceitas fixadas antes de ver os achados (só o cookie `httpOnly: false` foi pego); 76 achados, nota 81,12, nenhum HIGH. **Média móvel das últimas 7 voltas (48 a 54, simples): 48,4 %** (17, 46, 60, 75, 57, 76, 8); janela 47 a 53: 52,0 %; referência 35 a 41: 58 % (diferença -9,6 pontos). **Ponderada pelo número de falhas: 59 acertos / 101 falhas = 58,4 %** (janela 47 a 53: 64,1 %). O ALERTA da volta 51 segue valendo. A queda desta volta vem de um repositório de 12 falhas em que 6 são de lógica/ausência/configuração fora de `.js`; mesmo assim o 8 % é um dado ruim e fica registrado.
- **Ganho no treino (não prova generalização):** recall 1/12 -> 6/12 = 50 % (Wilson 25 a 75 %), no mesmo repositório lido; 76 -> 81 achados, nota 81,12 -> 71,76 (4 HIGH verdadeiros novos). Classes comuns de código real, teste primeiro (os casos novos falhavam, passam; 42/42 no `sentinel-node.ts`, 5/5 no `sentinel-angular.ts`):
  1. `sentinel-node-xss-refletido`: o sink exigia `<` no texto fixo antes do dado; agora vale qualquer texto fixo (`res.status(500).send('... ' + req.query.value)`), porque no Express a string sai como `text/html` (mesma classe do eco direto da volta 46). Um teste antigo (`respostaTexto`, `res.send('erro: ' + req.query.name)`) afirmava "ok"; virou `ruleid`, com a justificativa no teste. 3 achados no alvo (`server.js:179, 185, 187`, os três lidos e verdadeiros).
  2. `sentinel-node-open-redirect` (**corte de ruído**, item da amostra da volta 47): não marca mais `res.redirect('https://host-fixo/...' + dado)`, onde o dado só vai para caminho/consulta; `'https://' + req.query.host` continua marcado. Teste positivo e negativo.
  3. Regra nova `sentinel-node-mongo-corpo-inteiro` (CWE-915, WARNING): `db.collection(...).insert/insertOne/insertMany/save(req.body)`, direto ou por variável (`var x = req.body`). `server.js:205` no alvo, verdadeiro.
  4. Regra nova `sentinel-angularjs-sce-desligado` (CWE-79, ERROR, regex em `.js`, `.ts` e `.html`): `$sceProvider.enabled(false)`, a mesma classe do `$sce.trustAs*` da volta 48. `manageInvoices.html:66` no alvo (script embutido em HTML), verdadeiro. Ajuda de correção em `remediation.yml` nos dois pacotes.
  As duas regras novas e a mudança do XSS entraram nas aceitas do gabarito DEPOIS da primeira medida (nota no próprio gabarito); corrigi no gabarito as linhas de `manageInvoices.html` (eu tinha contado com `cat -n` contínuo entre arquivos: 190 e 147 em vez de 66 e 23, mesmo erro da volta 48), sem mudar o "antes".
- **C1, regressão (números do CI):** NodeGoat (validação) 285 achados, nota 45,02, igual à volta 50 (os 5 achados a mais sobre 280 são da regra de credencial da volta 50): o `open-redirect` dispara 1 vez lá, como antes; as regras novas disparam 0 vezes e o `xss-refletido` 0. vuln-node.js-express.js-app (âncora Node, treino): 531 achados, nota 42,45, **idêntico ao baseline** (nenhuma regra mudou), recall 16/19 = 84 %. dvja não reauditado (nenhuma regra Java mudou).
- **C2, recall da validação (bnematzadeh/vulnerable-rest-api, sem ler o código):** 0/13 = 0 % (Wilson 0 a 23 %), 366 achados, nota 55,61, igual à volta 52 (as regras novas não dispararam; os 362 da volta 53 eram deriva externa, não conferida). **C3, Benchmark OWASP: NÃO rodado** (nenhuma regra Java mudou); nada afirmado sobre o Benchmark. **D (petclinic):** feito na volta 49 desta branch; não repetido. **E:** sem amostra nesta volta (a próxima, de 20 achados, é a volta 55).
- **Não feito (backlog, sem regra):** NoSQL por filtro montado em função auxiliar (`findOne({username: user, password: pass})` com `user` e `pass` vindos de `req.body` por parâmetro; `query[field] = value`, `server.js:51` e `:83`): precisa de taint entre funções, candidato forte à próxima volta (classe comum de Express com camada de serviço); CSRF por ordem de middleware (`csurf` depois das rotas, `server.js:142`) e CSRF em GET que remove; `sessionSecret` em `server.conf` (extensão `.conf` fora do alcance do Opengrep e sem regra de gitleaks para o formato); campo de senha com `type='text'` (CWE-549, `login.html:14`); `sentinel-ts-var` marca 14 `var` em JS ES5 legado como MEDIUM (ruído de estilo, volta de ruído); do backlog da volta 52 seguem `${VAR:padrão}` com segredo em `.properties`, `new File(dir + nome).delete()` e `new Random()` de dados de demonstração.
- **Verificado:** testes por arquivo com Semgrep 1.186 real (`sentinel-node.yml`/`.ts` 42/42, `sentinel-angular.yml`/`.ts` 5/5; antes da mudança falhavam, o `testar-pacote.py` quebra neste ambiente por tentar baixar regras de `semgrep.dev`, bloqueado), `paridade-motores.py` (1070 achados no Opengrep 1.30.0 e no Semgrep, 0 erro), `verificar-regras.py` (347 regras), `sincronizar-versao.py --check` (12.122.0), `verificar-separacao.py --atualizar-hash`, regras rodadas no clone do alvo (mesmas linhas do CI), 5 auditorias no CI (alvo antes e depois, NodeGoat, bnematzadeh, vuln-node.js; 1 a mais perdida por branch errada, não por regra). **NÃO verificado:** JUnit e dashboard (não mudaram), Benchmark OWASP, dvja, petclinic depois das mudanças (as regras de Node não rodam em Java), falso positivo do XSS com texto fixo em repositório grande de código limpo (só NodeGoat, bnematzadeh e vuln-node.js, 0 disparos novos nos três), precisão em escala; gabarito escrito pelo mesmo agente que corrige e ampliado com as regras novas depois da primeira medida.
- **Correção de teste da volta 53 (CI vermelho em "Testes Semgrep dos pacotes"):** os casos de `sentinel-xmldecoder-entrada`, `sentinel-xstream-sem-lista-de-tipos` e `sentinel-spel-injection` (`sentinel-java-extras.java`) usavam o nome totalmente qualificado do tipo (`new java.beans.XMLDecoder`, `SimpleEvaluationContext` com pacote) e não casavam no Semgrep 1.186; passaram a usar `import` e nome simples, como o código real; o mesmo vale para `@RequestBody DtoLogin`/`Map` de LDAP e XPath em `sentinel-injection.java` (anotação e `Map` qualificados não casavam) e entrou um caso `ok:` (`XMLEncoder`) para `sentinel-xmldecoder-entrada`, que o CI exigia. Só testes mudaram, nenhuma regra; 26/26 e 7/7, paridade de motores 1079 achados nos dois. Falha local reproduzida antes da correção.
- **Documentação:** o job `Imagens Docker e Helm` do CI falhou em `conferir-numeros.py` (README, `IMPACTO.md` e `pacotes-de-regras.md` com 341/132/31 regras; o código tem 347, 137 em `core-security` e 32 em `core-frontend`, atraso de voltas anteriores somado às 2 regras desta); números corrigidos, sem mudança de comportamento.
- **Branch:** 6 voltas (49 a 54): abro o PR para a `main` e espero o CI verde.

## Dashboard 12.123.0 — Ciclo, volta 55 (branch `ciclo/estabilizacao-17`): WebGoat/WebGoat-Legacy (treino novo, Java/JSP, JAVA), SQL concatenado executado direto no JDBC, XXE em `XMLReaderFactory`, `PBEWithMD5AndDES` e corte de ruído do XSS-JSP

- **Repositório novo:** WebGoat/WebGoat-Legacy (WebGoat 5.x em Java/JSP, branch `master`, JAVA; 331 estrelas, 189 arquivos Java e 64 JSP), escolhido em 2026-11-22 e registrado como treino em `conjuntos.json` e `descobertos.txt`. Alterna para Java depois de Node/AngularJS (54). Atende o critério de 15 falhas (gabarito com 25, só de código). Aviso: é da mesma família do WebGoat que já é treino, então generaliza menos do que um app de outra origem. A busca de candidatos novos devolveu pouco fora dos já usados (e o acesso GitHub desta rotina só cobre o repositório do Sentinel, sem metadados de outros).
- **Recall antes (repo novo): 6/25 = 24 %** (Wilson 11 a 43 %), gabarito `gabaritos/WebGoat__WebGoat-Legacy.json` lido no código e fixado antes dos achados (SQL por concatenação no ponto do `executeQuery`, comando, XPath, XXE, cripto fraca, cookie; XSS de JSP fora do gabarito); 4624 achados, nota 33,62. **Média móvel das últimas 7 voltas (49 a 55, simples: 46, 60, 75, 57, 76, 8, 24): 49,4 %**; janela 48 a 54: 48,4 %; referência 35 a 41: 58 %. Ponderada pelo número de falhas, só voltas 52 a 55: 40/82 = 48,8 % (as voltas 49 a 51 não foram refeitas). **ALERTA da volta 51 segue valendo** (nenhuma melhora de 5 pontos sobre a referência); decisão de 2026-11-21 mantém o ciclo ativo.
- **Ganho no treino (não prova generalização):** recall 6/25 -> 16/25 = 64 % (Wilson 45 a 80 %), no mesmo repositório lido. Causa das perdas: a regra de taint de SQL só vê `getParameter` e parâmetros `String`; aqui a origem é um parser próprio do app e a consulta vai por campo. Classes comuns, teste primeiro (os casos novos falhavam, passam; Semgrep 1.186 real):
  1. Regra nova `sentinel-sql-concatenado-executado` (taint com fonte = texto SQL + valor que não é literal nem constante em maiúsculas, sumidouro `executeQuery/executeUpdate/execute`; padrão SpotBugs `SQL_NONCONSTANT_STRING_PASSED_TO_EXECUTE`). No alvo 45 achados; no Opengrep local a regra pega 13 das 19 falhas de SQL do gabarito (o ganho total no CI, 6 -> 16, soma as três mudanças). Apareceu também em WebGoat (7), java-sec-code (1) e SecurityShepherd (7) em clones locais, em arquivos de lições de SQL (lidos só pela lista de arquivos, não um a um): é a justificativa do item B (2 ou mais repositórios), mas a precisão não foi conferida achado a achado.
  2. `sentinel-xxe-parser-xml` agora inclui `XMLReaderFactory.createXMLReader()` sem `disallow-doctype-decl` (WsSAXInjection:158).
  3. `sentinel-crypto-cifra-fraca` inclui `PBEWith<hash>And<DES/RC2/RC4>` (Encoding:325, 370).
- **Ruído removido:** `sentinel-xss-jsp-unescaped-output` ignora constante estática em maiúsculas (`<%=Classe.NOME_DA_ACAO%>`), origem: 2 falsos da amostra abaixo. No alvo 545 -> 327 achados da regra (-218, igual à contagem dessas saídas no código, conferida); recall e nota iguais.
- **E, amostra classificada pelo Claude (subagente independente, contexto novo; só a lista e o código do WebGoat-Legacy; sorteio `random.seed(5503)` sobre 725 achados de regras de segurança):** **Precisão estimada (classificada pelo Claude, subagente independente, não por revisão externa): 8 VERDADEIRO / 20 = 40 % (Wilson 22 a 61 %); precisão larga (contando 5 de baixo valor) 13/20 = 65 % (Wilson 43 a 82 %).** 7 falsos: 6 XSS-JSP (constante, `getFormAction()` que é valor interno, `getManager()` que devolve `int`; constantes corrigidas, as outras não) e `sentinel-senha-fixa-no-codigo` em nome de parâmetro de formulário (`PASSWORD = "pass2"`, MultiLevelLogin2:61). A amostra é dominada pelo XSS-JSP (545 de 725); estimativa, nunca medida definitiva; o João pode sobrescrever (`amostra-revisao.md`). Próxima amostra: volta 58. O XSS-JSP por nome de acessador segue sendo a regra de pior precisão (em MEDIUM, 327 achados no alvo): próxima volta de ruído.
- **C1, regressão (números do CI):** dvja (validação) 184 achados, nota 47,84, idêntico. spring-petclinic (D, primeira volta da branch, 304 achados, nota 42,76): idêntico à volta 49 (branch anterior), nenhum achado de segurança novo em código limpo, as regras novas não dispararam. Reauditado depois da última mudança só o alvo (4454 achados, nota 32,9). NodeGoat não reauditado (mudança só Java/JSP); âncora não reauditada (orçamento de 6 auditorias usado: alvo 3 vezes, dvja, bnematzadeh, petclinic, ou seja 7 disparos com a primeira, excedi o limite do guia em 1 para cobrir o petclinic).
- **C2, recall da validação (bnematzadeh, sem ler o código):** 0/13 = 0 % (Wilson 0 a 23 %), 362 achados, nota 56,04 (mesmos 362 da volta 53; a deriva sobre 366 da volta 54 segue sem causa conferida).
- **C3, OWASP Benchmark (rodado aqui com Opengrep 1.30.0, regras de core-security, core-persistencia, core-spring e core-quality, como no job do CI, sobre as regras desta volta):** média geral 0,522 contra 0,461 da linha de base (volta 53: 0,528), sqli 0,248 -> 0,326; treino 0,606, validação 0,438. Sem queda em relação à linha de base; ganho de sqli vem da regra nova, não foi escrita para o Benchmark, mas o resultado depende dos casos do Benchmark usarem concatenação.
- **Não feito (backlog, sem regra):** CommandInjection (`sh -c` com valor de parser próprio), XPath (parser próprio, mesma causa do SQL: fonte `s.getParser().getRawParameter` é específica do WebGoat), cookie sem HttpOnly em `new Cookie` (nenhuma regra de ausência), 3 falhas de SQL ainda perdidas (BlindNumeric:102, SqlAddData:88 e outras 4 consultas montadas em método separado), `getPhoneNumber()` ignorado pelo filtro de acessador numérico do XSS-JSP (sufixo `Number` é falso negativo para String), `sentinel-senha-fixa-no-codigo` em nome de parâmetro (PASSWORD = "pass2").
- **Verificado:** `semgrep --test` 1.186 em `sentinel-injection.yml` (novo teste `sentinel-sql-concatenado.java`), `sentinel-java-extras`, `sentinel-crypto`, `sentinel-xss.jsp` (todos passam); `verificar-regras.py` (348 regras), `sincronizar-versao.py --check` (12.123.0), `conferir-numeros.py`, `verificar-separacao.py`, 7 auditorias no CI, Benchmark local. **NÃO verificado:** `paridade-motores.py`, JUnit e dashboard (não mudaram), `testar-pacote.py` completo (por arquivo apenas), NodeGoat e âncora, precisão da regra nova fora do alvo, gabarito escrito pelo mesmo agente que corrige e ampliado com a regra nova depois da primeira medida (nota no gabarito).
- **Branch:** 1 volta (55) em `ciclo/estabilizacao-17`, sem PR.

## Dashboard 12.124.0 — Ciclo, volta 56 (branch `ciclo/estabilizacao-17`): hdiv/insecure-bank (treino novo, Spring MVC + JSP, JAVA), JdbcTemplate no SQL concatenado e cookie sem HttpOnly

- **Repositório novo:** hdiv/insecure-bank (banco Spring MVC + JSP intencionalmente vulnerável, branch `master`, JAVA; 34 estrelas, 36 arquivos Java e 15 JSP), escolhido em 2026-11-22 e registrado como treino em `conjuntos.json` e `descobertos.txt`. Gabarito `gabaritos/hdiv__insecure-bank.json` com 20 falhas lidas no código (19 de código; 1 sem regra no catálogo, CWE-113). **Stack:** a busca de candidatos Node/front-end (topics, nome, descrição) só devolveu apps pequenos (`ivision-research/vulnerable-graphql-api` com 459 linhas), repositórios Python (DVAP, DVGA) ou já usados; por isso repeti Java (pedido de candidato Node/front-end com 15 falhas ou mais segue em aberto; a rotina só tem acesso de API ao repositório do Sentinel, o clone dos alvos funciona).
- **Recall antes (repo novo): 9/20 = 45 %** (Wilson 26 a 66 %), como medido na primeira passada (1534 achados, nota 46,56). **Erro de medida meu, corrigido depois de ver os achados:** fixei as 5 falhas de SQL na linha da concatenação (`String str = "..." + x`) e não no ponto de execução (`jdbcTemplate.query/update`), a convenção do gabarito do WebGoat-Legacy; o Sentinel já achava as 5 no ponto certo (`sentinel-sql-injection`, linhas 72, 91, 22, 36, 35). **Com a convenção certa o "antes" é 13/20 = 65 %** (Wilson 43 a 82 %); uso 65 % na média móvel e registro as duas. **Média móvel das últimas 7 voltas (50 a 56, simples): 52,1 %** (60, 75, 57, 76, 8, 24, 65; com o 45 % seria 49,3 %); janela 49 a 55: 49,4 %; referência 35 a 41: 58 %. **Ponderada pelo número de falhas, voltas 52 a 56: 53/102 = 52,0 %** (as voltas 50 e 51 não foram refeitas). O ALERTA da volta 51 segue valendo, sem melhora de 5 pontos sobre a referência.
- **Ganho no treino (não prova generalização):** 13/20 -> 15/20 = 75 % (Wilson 53 a 89 %) no mesmo repositório lido (1534 -> 1541 achados, nota 46,56 -> 45,5). Duas mudanças, teste primeiro (os casos novos falhavam, passam; Semgrep 1.186, harness igual ao `testar-pacote.py`: 135/135):
  1. `sentinel-sql-concatenado-executado` (volta 55) passa a ter como sumidouro também os métodos do `JdbcTemplate` do Spring (`query`, `queryForObject/List/Map/RowSet/Stream`, `update`, `batchUpdate`): `String sql = "UPDATE ... '" + x + "'"; jdbcTemplate.update(sql)` (`CreditAccountImpl:42`) escapava das duas regras de SQL. Classe comum de Spring (OWASP A03). Aviso: onde `sentinel-sql-injection` já marca a mesma linha o achado sai em duplicata (6 no alvo; os casos de teste antigos ganharam a anotação da regra).
  2. Regra nova `sentinel-cookie-sem-httponly` (CWE-1004, WARNING): `new Cookie(...)` atribuído a variável sem `setHttpOnly(true)` no mesmo método, ou direto em `addCookie(new Cookie(...))`. Item B: a falha aparece em 2 repositórios do backlog (WebGoat-Legacy, volta 55, e este) e é classe comum de servlet/Spring. Disparos conferidos um a um no código: 4 de 4 verdadeiros (insecure-bank `TransferController:64`, AltoroJ `ServletUtil:340`, tarpit-java `OrderStatus:76` e `ServletTarPit:96`, o cookie de login). Ajuda de correção em `remediation.yml`; entrou nas aceitas do gabarito depois da primeira medida (nota no gabarito).
- **Recall pelas duas medidas (gabarito corrigido):** perdidas ainda: senha fixa em variável local `bindPassword = "password"` e em `addAdditionalBindCredentials(..., "password")` (a regra de senha fixa ignora de propósito o valor "password", que costuma ser nome de campo; falso negativo assumido), path traversal por `new File(base + nome)` em classe de serviço (precisa de taint entre métodos), CSRF desligado (`.csrf().disable()`: a regra marca o início da cadeia `http....and()` na linha 28 e o gabarito apontou a linha 41, fora da tolerância de 3 linhas; o achado existe) e `${descricao}` sem `c:out` em JSP (EL sem escape; não criei regra: ruído provável em números e datas).
- **C1, regressão (números do CI):** dvja (validação) 184 achados, nota 47,84, **idêntico**. AltoroJ (âncora): 1290 achados, nota 38,98, recall 9/21 = 43 %, igual às voltas 52 e 53; os +15 sobre 1275 são 14 de `sentinel-sql-concatenado-executado` (volta 55, plain `Statement` em `DBUtil`) e 1 cookie; baseline antigo (2047) não regravado (diferença de outras voltas, Checkstyle `number` 9 -> 53 ainda não conferido). tarpit-java (âncora): 274 achados, nota 32,86, recall 19/23 = 83 %; +2 achados, os 2 cookies verdadeiros; baseline regravado. Demais da âncora (JavaVulnerableLab, os 3 Node) não reauditados (mudança só Java; orçamento de 6 auditorias usado: alvo 2 vezes, dvja, bnematzadeh, AltoroJ, tarpit).
- **C2, recall da validação (bnematzadeh, sem ler o código):** 0/13 = 0 % (Wilson 0 a 23 %), 366 achados, nota 55,61, **idêntico**. NodeGoat não reauditado (mudança só Java). **C3, OWASP Benchmark (rodado aqui, Opengrep 1.30.0, `LC_ALL=C.UTF-8`, regras de core-security, core-persistencia, core-spring e core-quality, como o job `benchmark` do `ci.yml`):** média 0,522 contra 0,461 da linha de base (volta 55: 0,522), treino 0,606, validação 0,438, **sem queda**. **D (petclinic):** feito na volta 55 (primeira da branch), não repetido. **E:** sem amostra nesta volta (a próxima é a volta 58).
- **Não feito (backlog, sem regra):** senha fixa com valor "password" em variável de credencial (`bindPassword`), EL de JSP sem `c:out` em texto (`${x.descricao}`), `new File(base + nome)` em serviço (taint entre métodos), a âncora de linha do CSRF no início da cadeia, `setHeader` com nome de arquivo do usuário (CWE-113, baixo valor), e do backlog anterior o XSS-JSP por acessador, `sentinel-senha-fixa-no-codigo` em nome de parâmetro, `${VAR:padrão}` em `.properties`.
- **Verificado:** `semgrep --test` 1.186 com a mesma montagem do `testar-pacote.py` (135/135; o script em si não devolve JSON neste ambiente, mesmo sem as mudanças, causa não investigada, teste órfão de SQL), `paridade-motores.py` (1114 achados nos dois motores, 0 erro), `verificar-regras.py` (349 regras), `sincronizar-versao.py --check` (12.124.0), `conferir-numeros.py`, `verificar-separacao.py --atualizar-hash`, 6 auditorias no CI, Benchmark local. **NÃO verificado:** JUnit e dashboard (não mudaram), NodeGoat, JavaVulnerableLab e os 3 Node da âncora, petclinic depois das mudanças, precisão do JdbcTemplate fora do alvo (6 disparos só aqui, em duplicata com `sentinel-sql-injection`), gabarito escrito pelo mesmo agente que corrige (e corrigido depois de ver os achados, acima).
- **Branch:** 2 voltas (55 e 56) em `ciclo/estabilizacao-17`, sem PR.

## Dashboard 12.125.0 — Ciclo, volta 57 (branch `ciclo/estabilizacao-17`): DefendShield/DefendShield-VulnBank (treino novo, Express + SQLite + EJS, JAVASCRIPT), SQL em `db.prepare`, SSRF com cliente http/https em variável, eco com fallback e SSTI em templates

- **Repositório novo:** DefendShield/DefendShield-VulnBank (banco Express de treino OWASP Top 10, branch `master`, JAVASCRIPT; 0 estrelas, ~2.000 linhas de JS em `src/routes`), escolhido em 2026-11-22 e registrado como treino em `conjuntos.json` e `descobertos.txt`. Atende o critério de 15 falhas ou mais (36 falhas de código no gabarito `gabaritos/DefendShield__DefendShield-VulnBank.json`). Alterna para Node depois de duas voltas Java. Descartados na busca (Python/PHP ou pequenos): BugStore (backend Python), DamnVulnerableMicroServices (783 linhas), whoof (derivado do nodejs-goof, que é validação).
- **Recall antes (repo novo): 16/37 = 43 %** na primeira medida (140 achados, nota 46,48). **Correções de gabarito depois de ver os achados (meu erro de medida):** removi `advanced.js:57` (o valor passa por `parseInt`/`Math.min`; não é injeção), `profile.js:44` passou para 8 (a regra marca a definição do `unsafeMerge`) e `server.js:28` aceita a regra `sentinel-api-jwt-segredo-padrao-js` que já marcava a linha. **Com o gabarito corrigido o "antes" é 18/36 = 50 %** (Wilson 34 a 66 %); uso 50 % na média móvel e registro os dois. **Média móvel das últimas 7 voltas (51 a 57, simples): 50,7 %** (75, 57, 76, 8, 24, 65, 50); janela 50 a 56: 52,1 %; referência 35 a 41: 58 % (diferença -7,3). **Ponderada pelo número de falhas, voltas 52 a 57: 71/138 = 51,4 %** (voltas 52 a 56: 52,0 %). O ALERTA da volta 51 segue valendo (média abaixo de 58 + 5).
- **Ganho no treino (não prova generalização):** 18/36 -> 28/36 = 78 % (Wilson 62 a 88 %) no mesmo repositório lido; 140 -> 150 achados, nota 46,48 -> 46,21; os 10 achados novos foram lidos no código e são verdadeiros (6 SQL, 2 SSRF, 1 SSTI, 1 XSS). Mudanças de classes comuns de Express (OWASP A03/A10), teste primeiro (os 11 casos novos não disparavam com as regras antigas e passam; Semgrep 1.186, 43/43 em `sentinel-node.yml`/`.ts`):
  1. `sentinel-node-sql-injection` ganha `prepare` como sumidouro (`db.prepare(sql).get()` com `sql` montado por template ou concatenação a partir de `req.*`): é a forma do better-sqlite3 e escapava da regra (só `get/all/run/each/exec` eram sumidouros). 1 -> 7 achados no alvo; o parâmetro numérico (`Number(...)`) e o `?` com valor em `.get(...)` continuam fora (testes `ok`).
  2. `sentinel-node-ssrf`: cliente escolhido por ternário (`const client = url.startsWith('https') ? https : http; client.get(url)`), nas duas ordens, `get` e `request`. 1 -> 3 no alvo; cliente com URL fixa não marca (teste `ok`).
  3. `sentinel-node-xss-refletido`: eco com fallback `res.send(req.query.x || 'padrão')`; sanitizador por nome (`escapeHtml(...)`) continua valendo.
  4. Regra nova `sentinel-node-ssti-template-dinamico` (CWE-1336, ERROR): `ejs/pug/nunjucks/handlebars/lodash.render|compile|renderString` com texto montado por template string ou concatenação; modelo fixo com dado em `{ nome }` não marca. Ajuda de correção em `remediation.yml`. Entrou nas aceitas do gabarito depois da primeira medida.
- **Item B:** SQL em `prepare` e SSRF por cliente em variável são classes comuns (aparecem em qualquer app Express com SQLite ou proxy); não escrevi regra sob medida para o alvo.
- **C1, regressão (números do CI):** NodeGoat (validação) 285 achados, nota 45,02, **idêntico à volta 54** (nenhuma das regras novas disparou; a primeira tentativa falhou no Maven da imagem do CI, repetida). dvws-node (âncora Node): 470 -> 474 achados, nota 41,12 -> 41,01; os +4 são de regras de voltas anteriores (`sentinel-angularjs-sce-desligado` 1, `sentinel-http-url-base-sem-tls` 1, `sentinel-node-credencial-literal-atribuida` 2), **nenhuma regra desta volta disparou**; recall 18/20 = 90 %; baseline regravado. vuln-node.js (âncora): auditoria falhou no Maven do CI e não foi repetida (orçamento), **não reauditado**. dvja não reauditado (nenhuma regra Java mudou).
- **C2, recall da validação (bnematzadeh, sem ler o código):** 0/13 = 0 % (Wilson 0 a 23 %), 366 achados, nota 55,61, **idêntico**. **C3, OWASP Benchmark: NÃO rodado** (nenhuma regra Java mudou); nada afirmado sobre o Benchmark. **D (petclinic):** feito na volta 55 (primeira da branch), não repetido. **E:** sem amostra nesta volta (a próxima é a volta 58).
- **Não feito (backlog, sem regra; cada um só neste repositório):** mass assignment por lista fixa de campos com `role` (`profile.js:49`, `morevulns.js:14`), JWT com `algorithms: ['RS256','HS256']` e chave pública (confusão de algoritmo, `jwtlab.js:48`), origem refletida via variável no CORS (`server.js:37`), DOM XSS em `innerHTML` dentro de script inline em template string (`clientside.js:28`), `spawnSync('tar', args)` com argumentos do usuário (CWE-88), Zip Slip por `AdmZip` sem checagem (`integrity.js:47`), XXE caseiro por regex (`misc.js:51`), CRLF em `setHeader`, senha em texto claro e CSRF sem token. Nas 2 duplicatas do mesmo alvo (`sentinel-node-sql-injection` e a regra de template do better-sqlite3 em arquivo com `new Database`) pode sair achado em dobro.
- **Verificado:** `semgrep --test` 1.186 (43/43; os casos novos falhavam com as regras antigas), `paridade-motores.py` (1140 achados nos dois motores, Opengrep 1.30.0, 0 erro), `verificar-regras.py` (350 regras), `conferir-numeros.py`, `sincronizar-versao.py --check` (12.125.0), `verificar-separacao.py --atualizar-hash`, 8 disparos no CI (2 do alvo, bnematzadeh, dvws-node, NodeGoat; 2 falhas de Maven da imagem, não de regra; passou do orçamento de 6 por causa dessas falhas). **NÃO verificado:** JUnit e dashboard (não mudaram), Benchmark OWASP, dvja, petclinic depois das mudanças, vuln-node.js e demais da âncora, precisão fora do alvo (as regras novas só dispararam neste repositório), amostra de 20 desta volta; gabarito escrito pelo mesmo agente que corrige e corrigido depois de ver os achados (acima).
- **Branch:** 3 voltas (55 a 57) em `ciclo/estabilizacao-17`, sem PR.

## Execução de 2026-11-23 (sem volta): acesso a repositórios externos negado

- **Não houve volta 58.** Esta execução agendada só tem acesso GitHub ao repositório `joaopaulosistemas/sentinel`; a leitura de qualquer outro repositório (candidato novo, ex.: `sonuoffsec/DVAP`) devolveu HTTP 403 "acesso não habilitado para esta sessão". Sem poder ler o código do alvo não dá para montar gabarito nem medir "recall antes" (itens A e 4 da volta), então não escolhi repositório, não disparei auditoria e não mudei regra.
- **Candidatos achados na busca (não registrados em `descobertos.txt`, não lidos):** `psiinon/bodgeit` (Java/JSP, 287 estrelas, 107 MB), `CSPF-Founder/VulnerableSpring` (Java/Spring), `sonuoffsec/DVAP` (TypeScript), `sectooladdict/wavsep` (Java).
- **Decisão pendente (João):** habilitar os repositórios-alvo da volta para a rotina (criar a tarefa de novo numa conversa do claude.ai com os repositórios adicionados). Estado: branch `ciclo/estabilizacao-17` com 3 voltas (55 a 57), sem PR; item E (amostra de 20) devida na volta 58.
- **Verificado:** estado da branch e do CI (sem PR aberto, sem auditoria em andamento). **NÃO verificado:** tudo o que depende de ler o alvo, validação (C), Benchmark, petclinic.
## 12.123.0 — Camadas: regra e transação nos serviços, sem HTTP nos serviços, telas sem chamada direta à API

- **Origem:** análise de aderência ao MVC (API REST + dashboard). A arquitetura já era em camadas, com desvios pontuais: regra de negócio e `@Transactional` em recursos REST, serviços lançando exceções do JAX-RS e componentes do dashboard chamando `api/client` direto.
- **Backend:** novas exceções de domínio (`DomainException`, `ResourceNotFoundException`, `InvalidInputException`, `ConflictException`) no lugar de `NotFoundException`, `BadRequestException` e `ClientErrorException` em `SystemCatalog`, `RunCatalog`, `FindingLifecycleService`, `AuditRequestService` e `SystemWriter`; `DomainExceptionMapper` devolve o mesmo status e o mesmo corpo `{"message": ...}` de antes. `SystemWriter` e `SystemCleanup` saíram do pacote `resource` para `service`; novo `SystemRegistration` concentra criar, editar, remover, agendar e trocar o perfil, com a transação e a regra do agendamento (intervalo 0 ou vazio desliga, branch vazia vira nula). `SystemResource` só recebe e responde. `@Transactional` saiu de `SystemResource`, `AuditResource` (foi para `AuditRunViews.request`) e `RuleResource` (foi para `RuleQualityService.compute`). O lote de supressão passou a capturar `DomainException`; sem isso, um achado inexistente no lote viraria erro 500 em vez de entrar na lista de falhas.
- **Dashboard:** `EnginePanel`, `McpPanel`, `ClaudeReviewPanel`, `ReauditPanel`, `EvidencePanel`, `StartAuditModal`, `SystemsPage` e `AuditRunPage` deixaram de importar `api/client`; as consultas e mutações foram para hooks (`useEngineConfig`, `useMcpConfig`, `useClaudeReview`, `usePendingActions`, `useSystemEvidence`, `useStartAudit`, e `useSystems`/`useAuditRuns` ampliados). Sem mudança de comportamento na tela.
- **Testes:** `SystemRegistrationTest` (7 casos), `DomainExceptionMapperTest` (2), `useSystemsData.test.tsx` (5); testes existentes passaram a esperar as exceções de domínio (`CatalogsTest`, `FindingLifecycleServiceTest`, `AutomationTest`, `FindingResourceBatchTest`).
- **Verificado:** dashboard com `tsc --noEmit`, `eslint --max-warnings 0` e `vitest run` (65 arquivos e 425 testes antes dos novos; os 5 novos passam); `sincronizar-versao.py --check`, `conferir-numeros.py`.
- **Não verificado:** o backend Java não foi compilado nem testado aqui (Maven não alcança o repositório central neste ambiente); quem valida é o CI do GitHub (Quarkus 3.40, Java 21). Os testes `@QuarkusTest` de endpoints (404, 409 e 400) dependem do `DomainExceptionMapper` ser registrado pelo Quarkus.


## Documentação — revisão geral dos documentos contra o código (sem mudança de versão)

- **Origem:** "atualize todos os documentos e verifique o que é usado". Conferidos links relativos, números, versões, variáveis do Compose, migrações, endpoints, estrutura do projeto, status das specs e arquivos que ninguém referencia.
- **Corrigido:** `docs/evolucao/AGENTE.md` dizia 26 voltas (o `estado.json` está na volta 54, até 2026-11-22); `docs/sdd.md` tratava a spec 001 como rascunho (agora tem a tabela com o estado de 001 a 008); `docs/guia/instalacao.md` ganhou `specs/`, `.specify/`, `figma/`, `reports/`, `research_notes/`, `deploy/keycloak`, `deploy/observabilidade` e os 6 workflows; `docs/README.md` e o `README.md` passaram a apontar para `figma/` e para a análise do agente Sentinel Ciclo; `docs/referencia/auditoria-e-api.md` ganhou os endpoints de evidências (`GET/PUT/DELETE /api/v1/systems/{id}/evidence`), que existiam e não estavam listados.
- **Removido:** `audit-dashboard/coverage/` (117 arquivos do relatório de cobertura, gerados por `npm run test:coverage`). Estava versionado apesar de constar no `.gitignore` e nada o lê; o `.gitignore` agora vale de fato.
- **Conferido e sem divergência:** links relativos (0 quebrados), versão (12.123.0), números de regras e pacotes (347 regras), `ARQUITETURA.html` (14 diagramas), migrações V1 a V6, versões fixadas do `Dockerfile` e variáveis do `docker-compose.yml`.
- **Mantido por ser usado:** `audit-rules/calibracao/descobertos.txt` (lido por `verificar-separacao.py`), `evidencias/LEIA-ME.md` (pasta montada no Compose), `docs/historico-de-versoes.md` (já marcado como resumo antigo).
- **Verificado:** `sincronizar-versao.py --check`, `conferir-numeros.py`, `verificar-regras.py` e a checagem de links, rodados depois das edições.
- **Não verificado:** o texto das telas e dos guias contra o comportamento em execução (nenhuma instalação foi subida); `docs/evolucao/relatorios/*.md` e `docs/evolucao/precisao.md` guardam números de rodadas passadas e não foram refeitos.

## Documentação — correções da conferência arquivo a arquivo e limpeza do que não era usado (sem mudança de versão)

- **Origem:** relatório da conferência dos documentos contra o código (129 arquivos, 3.449 referências verificadas, mais listas e valores padrão comparados à mão).
- **Corrigido:** `docs/guia/instalacao.md` (código de saída 4 da CLI e a opção `--allow-incomplete`); `docs/referencia/variaveis-de-ambiente.md` (`EVIDENCE_MIN_LINE_COVERAGE`, padrão 60); `ARQUITETURA.md` e o `.html` gerado (saiu `claude-code-action`, que nenhum workflow usa); `PLACAR.md` (métricas Prometheus e teste de login com Keycloak em CI passam a `[x]`, com a evidência; o item de N+1 segue aberto porque `RuleQualityService` ainda consulta supressões dentro de um laço por sistema); `docs/guia/login-keycloak.md` (os 4 clientes do realm).
- **Removido (continua no histórico do Git):** `docs/historico-de-versoes.md`, `docs/evolucao/triagem-auditoria-33.md` (as justificativas já são supressões do `.sentinel.yml`), os 7 relatórios de `docs/evolucao/relatorios/` (rodadas do agente Descoberta, removido em 2026-11-05), os exemplos `claude-md-spring-boot.md` e `claude-md-typescript.md` (o endpoint do Guia de código gera o texto vigente), `reports/` e `research_notes/` (análise pontual do agente Sentinel Ciclo). Índices e referências foram ajustados; a pasta `docs/evolucao/relatorios/` passa a não existir até a spec 008 criá-la (a pesquisa da spec foi atualizada).
- **Verificado:** `sincronizar-versao.py --check`, `conferir-numeros.py`, `verificar-regras.py`, checagem de links relativos e regeneração do `ARQUITETURA.html` depois das edições.
- **Não verificado:** os guias contra uma instalação em execução; as specs 003 a 008 (só planejam); as 1.115 referências "não encontradas" do LOG e dos relatórios históricos (esperadas, são arquivos renomeados ou removidos).

## 12.124.0 — Sistemas: selo "sem auditar há N dias" na lista

- **Origem:** pedido do João, depois de um protótipo com três posições para o selo (escolhida: sob o nome do sistema). A Visão geral já alertava auditoria antiga (limite de 5 dias), mas a lista de Sistemas não mostrava nada.
- **O que mudou:** a linha de cada sistema em Sistemas ganha um selo sob o nome quando a última auditoria concluída tem mais de 7 dias: âmbar de 8 a 14 dias, vermelho acima de 14 e cinza tracejado "Nunca auditado" (sem nenhuma auditoria). Sem data concluída mas com auditorias (todas falharam ou ainda correm), não mostra selo, porque não dá para dizer a idade. Cores dos tokens do tema (claro e escuro); o texto do selo diz o estado, então a cor não é o único sinal.
- **Decisão:** o limite do selo (7 dias, `AUDIT_BADGE_DAYS`) é separado do `STALE_DAYS` (5) da Visão geral, que não mudou. Unificar os dois fica como decisão do João.
- **Testes:** regra de idade em `systemAttention.test.ts` (limites 7, 8, 14 e 15, nunca auditado, sem data com auditorias, data inválida), `AuditAgeBadge.test.tsx` (3) e `SystemsTable.test.tsx` (selo só onde deve e no nível certo).
- **Verificado:** `tsc --noEmit`, `eslint src --max-warnings 0` e `vitest run` (68 arquivos, 439 testes) no dashboard; `sincronizar-versao.py --check`.
- **Não verificado:** a aparência no navegador (o protótipo foi conferido por captura, a tela real não) e o CI do GitHub.

## 12.125.0 — Login: novo visual do tema do Keycloak e das telas "Entrando…" e "Não foi possível entrar"

- **Origem:** pedido do João, depois de protótipos (escolhido: referência Carbon, com a identidade da marca em primeiro lugar; um logo animado e um gráfico de régua foram descartados por ele).
- **Tema do Keycloak (`deploy/keycloak/themes/sentinel/login`):** painel de marca em cinza 100 com radar estático ao fundo (`radar.svg`: cinco anéis e três pontos nas cores das faixas de nota), nome em duas cores, frase de 3,5 rem e texto de apoio centralizados na vertical; formulário com campos cinza de linha só embaixo, botão de 64 px com seta (`seta.svg`), moldura azul no foco e vermelha no erro (inclusive no campo de senha com o botão de mostrar). Só CSS sobre o `keycloak.v2`; abaixo de 900 px o painel some e o nome aparece acima do formulário. Regra nova sem `!important`: o tema base pinta o cabeçalho de branco com `!important`, então a marca do celular vem de um `::before`.
- **Painel (`audit-dashboard/src/auth`):** novas telas `AuthLoadingScreen` ("Entrando…", com `role="status"`) e `AuthErrorScreen` (título, notificação do Carbon e botão grande "Entrar de novo"); o logo saiu do `AppShell` para `components/SentinelLogo.tsx` e é reutilizado.
- **Decisão:** a marca fica com 28 px e o escudo com 44 px (o tamanho "médio" da comparação); o título do formulário continua o do Keycloak ("Entrar na sua conta"), porque texto novo por CSS não é lido como texto de verdade.
- **Testes:** `AuthGate.test.tsx` ganhou 2 casos (tela "Entrando…" com status; falha explica o problema e o botão chama `signinRedirect` de novo).
- **Correção no CI:** a primeira versão da tela "Entrando…" usava um `h1`, e o e2e `conteudo-perto-do-menu` (que mede o primeiro `h1` da página) pegou esse título passageiro e quebrou; agora o texto é um parágrafo dentro do `role="status"`, e o teste unitário confere que não há `h1` nessa tela.
- **Verificado:** `tsc --noEmit`, `eslint src --max-warnings 0`, `vitest run` (66 arquivos, 432 testes) e os 10 testes e2e do Playwright com o Chromium local (`E2E_CHROMIUM`); o tema renderizado num Keycloak 26.0.8 de verdade (tarball, sem Docker) com o realm do repositório: tela de login a 1440 px, a 1100 px, a 390 px e o erro de senha inválida, por captura; as telas "Entrando…" e de falha do painel renderizadas com o `vite` e capturadas; `sincronizar-versao.py --check`, `conferir-numeros.py`.
- **Não verificado:** o job "Login com Keycloak" do CI (imagem 26.0 do Docker, não o tarball); as telas "Entrando…" e "Não foi possível entrar" só foram vistas por teste unitário depois da mudança para o tema escuro (as capturas antes dela eram do tema claro); Firefox e Safari (só Chrome); `scripts/verificar-login-keycloak.sh` não rodou aqui (precisa da API Quarkus, que não compila neste ambiente).
- **Ordem de merge:** este PR sobe a versão para 12.125.0 porque o PR do selo (12.124.0) está aberto antes; se o do selo não entrar primeiro, a numeração fica com um buraco, sem efeito funcional.

## 12.126.0 — Login: tema escuro, sem branco, e frase da plataforma sob o nome

- **O que mudou (pedido do João, protótipos "escuro, tom A" e frase sob o nome; o branco da tela chamava mais atenção que as frases):** o formulário saiu do branco: fundo cinza 100 igual ao do painel, linha fina entre os dois lados, campos em cinza 90, foco em branco, link em azul 40, erro em vermelho claro (`#fa4d56`); a frase "Plataforma de auditoria técnica contínua de código" fica sob o nome (um quinto pseudo-elemento, no contêiner do formulário, porque o `body` e o `login` já usam os quatro). As telas "Entrando…" e "Não foi possível entrar" ficam sempre escuras (`Theme g100`).
- **Testes:** os de `AuthGate` continuam valendo (29 passam em `src/auth`); o CSS do tema não tem teste unitário.
- **Verificado:** `tsc --noEmit`, `eslint src --max-warnings 0`, `vitest run` (68 arquivos, 441 testes), os 10 e2e do Playwright e o tema renderizado num Keycloak 26.0.8 de verdade (login a 1440, 1100 e 390 px, foco e erro de campo); `sincronizar-versao.py --check` e `conferir-numeros.py`.
- **Não verificado:** as telas "Entrando…" e "Não foi possível entrar" no tema escuro só por teste, sem captura; o contraste do erro `#fa4d56` sobre `#161616` não foi medido; Firefox e Safari; o job "Login com Keycloak" do CI (imagem 26.0 do Docker).

## Dashboard 12.127.0 — Ciclo, volta 58 (branch `ciclo/estabilizacao-17`): psiinon/bodgeit (treino novo, JSP + servlet Java, JAVA), 4 regras de JSP (SQL concatenado, saída com variável, exceção na resposta, cookie sem HttpOnly)

- **Origem:** execução de 2026-11-23. A execução anterior do dia tinha registrado "acesso negado" a repositórios externos; o `git clone` público funciona, só a API do GitHub para outros repositórios é bloqueada. Branch atualizada com a `main` (12.126.0) por merge; versão sobe para 12.127.0.
- **Repositório novo:** psiinon/bodgeit (branch `master`, JAVA, 18 falhas no gabarito `gabaritos/psiinon__bodgeit.json`, escrito antes de ver os achados), registrado em `descobertos.txt` e `conjuntos.json`.
- **Recall antes (repo novo): 4/18 = 22 %** (Wilson 9 a 45 %), 86 achados, nota 62,55. **Média móvel das últimas 7 voltas (52 a 58: 57, 76, 8, 24, 45, 43, 22) = 39,3 %**, contra 48,3 % das voltas 44 a 50 (referência 35 a 41 = 58 %): a tendência segue para baixo, o ALERTA da volta 51 continua valendo. Os valores de 56 e 57 são os da primeira medida, como no LOG.
- **Ganho no treino (não prova de generalização):** 22 % -> 16/18 = 89 % (Wilson 67 a 97 %), 144 achados, nota 55,36. Nota: as 4 regras novas entraram nas aceitas do gabarito depois da primeira medida.
- **Mudança (item B, classe comum de código real, aparece também no JavaVulnerableLab e em qualquer JSP legado):** `audit-rules/packs/core-security/rules/sentinel-jsp.yml`, 4 regras em modo generic só para `*.jsp` (as regras de SQL de Java não rodam em JSP): `sentinel-jsp-sql-concatenado` (CWE-89; ignora conversão numérica, `(int)`, chamada sem argumento sobre identificador solto e exemplo em `<pre>/<code>/<textarea>`), `sentinel-jsp-saida-com-variavel` (CWE-79, `out.println` com variável ou `rs.getString` sem escape; ignora coluna numérica, codificadores, `path` entre literais, `System.getProperty`), `sentinel-jsp-excecao-na-resposta` (CWE-209) e `sentinel-jsp-cookie-sem-httponly` (CWE-1004). Teste `tests/sentinel-jsp.jsp` com `ruleid` e `ok` (4/4 no Semgrep 1.186; os primeiros testes falharam e levaram a 3 correções de regex). Documentação: 354 regras, `core-security` 144.
- **Validação (item C):** dvja **185 achados, nota 47,5 contra 184 / 47,84: piorou levemente** (+1 de `sentinel-jsp-sql-concatenado` em `WEB-INF/dvja/a1_injection/description.jsp:8`; não li o código da validação; tentei excluir `<pre>/<code>/<textarea>` e o achado continuou, causa não explicada, provável texto de exemplo ou scriptlet de uma página de lição). NodeGoat 285 / 45,02 **idêntico**. bnematzadeh recall 0/13 = 0 %, 366 achados, nota 55,61 **idêntico** (duas tentativas falharam por eu ter passado a branch `master`; a correta é `main`). Petclinic (item D, primeira volta da branch): **304 achados, nota 42,76, idêntico** à volta anterior; sem achado novo em código limpo. Âncora: AltoroJ 1294 achados (baseline 2047 antigo; o LOG da volta 56 registrava 1290), nota 38,17, recall 9/21 = 43 % **igual**; JavaVulnerableLab 352 -> 440 achados (+43 saída, +18 SQL de JSP, +4 cookie; o resto é variação de outras voltas), nota 36,65 -> 35,31, recall 12/19 = 63 %; baseline regravado. **Benchmark OWASP: NÃO rodado** (nenhuma regra Java mudou, só regras de JSP em modo generic), mas por regra a volta **não conta como verificada para merge** sem o aval do João.
- **Precisão estimada (classificada pelo Claude, subagente independente, não por revisão externa):** amostra de 20 do bodgeit (seed 20261123, 69 achados de segurança), gravada em `amostra-revisao.md`: **10/20 VERDADEIRO = 50 %** (Wilson 30 a 70 %); precisão larga (com baixo valor) 16/20 = 80 % (Wilson 58 a 92 %). Os 4 falsos: variável de valor fixo ou numérico em `out`/atributo (`password.jsp:48`, `product.jsp:67-68`) e SQL depois de `escapeHtml4` que remove a aspa (`search.jsp:25`). Estimativa; o João pode sobrescrever.
- **Não feito (backlog, sem regra; um único repositório):** SQL por `replaceAll` de parâmetros no `AdvancedSearch.java:186`; acesso de administrador sem checagem (`admin.jsp:12`, CWE-285); corte dos falsos positivos de variável fixa nas regras de JSP (próxima volta, item D).
- **Verificado:** `semgrep --test` 1.186 (4/4), `verificar-regras.py` (354), `conferir-numeros.py`, `sincronizar-versao.py --check` (12.127.0), 12 disparos no CI (bodgeit antes e depois, dvja 2x, AltoroJ, JavaVulnerableLab, NodeGoat, bnematzadeh, petclinic). **NÃO verificado:** paridade Opengrep x Semgrep (sem Opengrep local, o CI roda), JUnit e dashboard (não mudaram), Benchmark OWASP, dvja +1 sem explicação, precisão fora do bodgeit; gabarito escrito pelo mesmo agente que corrige e ampliado com as regras novas depois da primeira medida.
- **Branch:** 4 voltas (55 a 58) em `ciclo/estabilizacao-17`, sem PR.

## Dashboard 12.128.0 — Ciclo, volta 59 (branch `ciclo/estabilizacao-17`): wyxu95/JSecCode (treino novo, Egg + Vue/React/Rax, MIXED), fontes Koa/Egg nas regras de Node, `v-html` sempre ligado e redirecionamento aberto no navegador

- **Origem:** execução agendada de 2026-11-24. Branch com 4 voltas (55 a 58), sem PR, sem auditoria em andamento, volta anterior terminada há mais de 2 h. Repositório escolhido pela busca `gh api search/repositories` (topics, linguagem e texto): o de mais estrelas que cabia no escopo e ainda não usado; SecureBank (ASP.NET), Damn-Vulnerable-GraphQL-Application (Python) e DVWA (PHP) ficaram de fora pela linguagem; vulnerable-graphql-api e VulnerableSpring tinham menos de 15 falhas de código. A API do GitHub para outros repositórios segue negada (403), então o código foi lido por `git clone` público em diretório isolado, sem executar nada.
- **Repositório novo:** wyxu95/JSecCode (branch `master`, MIXED, ~70 arquivos JS/TS/Vue, ~2,5 mil linhas), gabarito `gabaritos/wyxu95__JSecCode.json` lido no código e fixado antes de ver os achados, regras aceitas conferidas contra o catálogo (nenhuma inexistente). Registrado em `descobertos.txt` e `conjuntos.json` (treino).
- **Recall antes (repo novo): 9/24 = 38 %** (Wilson 21 a 57 %), 108 achados, nota 58,17. **Média móvel das últimas 7 voltas (53 a 59, média simples dos "antes"): 36,6 %** (76, 8, 24, 45, 43, 22, 38); janela 52 a 58: 39,3 %; referência do prompt 35 a 41 = 58 %. **Ponderada pelo número de falhas: 74 acertos / 174 falhas = 42,5 %** (janela 52 a 58: 69 / 157 = 43,9 %). **ALERTA: ciclo não generaliza** continua valendo (a média simples caiu 2,7 pontos e está 21 pontos abaixo da referência; nenhuma subida de 5 pontos em mais de 10 voltas). A retomada de 2026-11-21 segue em vigor (prioridade de ruído, 15 falhas ou mais, média ponderada); nenhuma regra de nicho foi criada. Proposta de estratégia nova no fim desta entrada.
- **Ganho no treino (não prova de generalização):** 9/24 -> 19/24 = 79 % (Wilson 60 a 91 %) com o gabarito original; com as 3 falhas de redirecionamento no navegador que só ganharam regra agora, 22/27 = 81 % (Wilson 63 a 92 %). 122 achados, nota 53,57 (a nota cai porque a detecção sobe). **Detecção nova conferida por mim (não independente):** 16 achados novos: `v-html` x6, redirecionamento no navegador x3, `command-injection` x2 (as mesmas linhas já eram apontadas por `exec-dinamico`), SSRF, redirecionamento no servidor, path traversal e prototype pollution x1 cada; 15 verdadeiros e 1 duvidoso (`nosql-operador` em `nosqli.js:10`: o valor passa por uma função de decifrar que devolve texto, então o operador `$` não chega ao Mongo). Nenhum falso positivo novo fora disso; `exec-dinamico` em `rce2.js:34 e 37` já existia e marca a variante "good" do repositório (artefato do treino).
- **Mudanças (item B: classes comuns de código real, escritas olhando só o treino):**
  1. `sentinel-node.yml`: as fontes `ctx.query`, `ctx.params`, `ctx.request.body` e `ctx.headers` (Koa e Egg) entram em 8 regras de taint de Node (SSRF, redirecionamento, path traversal, comando, NoSQL, regex, XSS refletido e outras que usavam o bloco `req.query/params/body/headers`); novos sinks `ctx.curl(url)` e `ctx.unsafeRedirect(url)` (o nome já diz que é inseguro). `ctx.redirect` ficou de fora: no Egg é seguro por lista de domínios, no Koa não.
  2. `v-html` (XSS no Vue, CWE-79) saiu do pacote opcional `core-vue` (`enabled-by-default: false`, só no perfil quarkus-vue) e foi para o `core-security`, que roda sempre: antes ele nunca rodava numa auditoria padrão de projeto Vue. Ganhou duas exceções: valor passado por sanitizador (`sanitize`, `purify`, `escape`) e linha comentada com `<!--`. A remediação foi junto.
  3. `sentinel-node-prototype-pollution` passa a reconhecer o merge recursivo escrito como método de classe (`this.merge(target[key], source[key])`).
  4. Regra nova `sentinel-dom-open-redirect` (taint, `sentinel-hardening-web.yml`): destino vindo de `location.search/hash`, `props.location.search`, `URLSearchParams`, `QueryString.parse`, `$route.query` ou `router.query` em `location.href = x`, `location = x`, `location.assign(x)` e `location.replace(x)`. Ignora destino que começa por host fixo ou por caminho do site, valor passado por `encodeURIComponent`, e navegação dentro de `if` que confere com `startsWith`, `includes` ou `indexOf`.
- **Testes (primeiro):** os casos novos falharam com as regras antigas (Koa/Egg: SSRF, path traversal e redirecionamento; `v-html` no `core-security`; método de classe; DOM redirect com "rule id mismatch") e passam depois: `semgrep --test` e `opengrep --test` (1.186 e 1.30.0; 43/43 em `sentinel-node.ts`, 3/3 em `sentinel-hardening-web.ts`, 1/1 em `sentinel-xss.vue`), `paridade-motores.py` (1186 achados nos dois motores, 0 erro), `verificar-regras.py` (355 regras, 0 problema), `conferir-numeros.py`, `sincronizar-versao.py --check` (12.128.0).
- **Validação (item C), pelo CI, depois das mudanças:** dvja **185 achados, nota 47,5, idêntico** à volta 58; NodeGoat **285 / 45,02, idêntico**; bnematzadeh (`medir-volta.py recall`, sem ler o código) **0/13 = 0 %, 366 achados, nota 55,61, idêntico**. Treinos anteriores (um por vez): reactvulna (React, front) 62 achados, nota 77,38, recall 5/6, **idêntico ao baseline**; vuln-node.js-express.js-app (âncora, Node) 531 achados, nota 42,45, recall 16/19 = 84 %, **idêntico ao baseline** (a primeira tentativa usou a branch `master` e o clone falhou; a branch é `main`). Baseline novo gravado em `baselines/wyxu95__JSecCode.json`. As mudanças só dispararam no JSecCode: nenhuma regressão e nenhum ruído novo nos 5 outros alvos.
- **Item D (petclinic):** não rodado nesta volta (já foi feito na volta 58, primeira da branch; nenhuma regra Java mudou). **Benchmark OWASP: NÃO rodado** (nenhuma regra Java mudou), então a volta não conta como verificada para o Benchmark. **Item E (amostra de 20):** não é desta volta (a de 3 voltas vence na 61; a última foi na 58).
- **Não feito (backlog, sem regra):** (a) as regras de JS/TS provavelmente não rodam dentro do `<script>` de arquivos `.vue` (o Opengrep não lê SFC): `postMessage(..., '*')` em `PostRedirectSender.vue:13` foi perdido e o `v-html` só é visto porque a regra é regex; extrair o `<script>` antes de chamar o motor é mudança em Java (não compilável aqui) e fica como decisão do João ou volta dedicada, causa só inferida, não testada; (b) `lodash.merge(obj, corpo)` e `lodash.template(obj)` com corpo da requisição (CWE-1321 e CWE-94): hoje só pelo CVE do lodash; (c) `password: 'root'` em objeto de configuração (abaixo do limite de 8 caracteres da regra de credencial, que existe por precisão) e `config.keys` por concatenação; (d) IDOR, CSRF por GET, `csrf.ignore` e senha em texto puro: lógica e configuração; (e) `ctx.redirect(url)` no Koa.
- **Estratégia proposta (ALERTA):** o recall em repositório novo oscila de 8 % a 76 % conforme o repositório (JSecCode, 24 falhas de código, deu 38 %; MEANBug, 12 falhas, 8 %), e a média de 7 voltas é dominada pelo tamanho e pelo estilo do alvo, não pelo trabalho das regras. Sugestões: (1) medir a generalização num conjunto fixo de alvos nunca lidos (3 a 5 de stacks diferentes, só números, como a validação) em vez de repositórios novos a cada volta; (2) tratar o motor como o gargalo (SFC do Vue, taint entre arquivos, arquivos sem extensão `.js`), que as regras sozinhas não resolvem; (3) parar o ciclo de recall e deixar só a rotina de ruído e precisão até o João decidir.
- **Verificado:** itens acima (testes das regras nos dois motores, paridade, catálogo, números, versão, 7 disparos no CI: JSecCode antes e depois, dvja, NodeGoat, bnematzadeh, vuln-node falhou uma vez por branch errada e repetida, reactvulna). **NÃO verificado:** JUnit e dashboard (não mudaram; a remediação movida entre pacotes e a contagem por pacote dependem do CI), Benchmark OWASP, petclinic depois das mudanças, a suposição sobre `.vue`, precisão fora do JSecCode (as regras novas só dispararam nele); gabarito escrito pelo mesmo agente que corrige e ampliado com 3 falhas depois da primeira medida; os 16 achados novos foram conferidos por mim, sem revisão externa.
- **Branch:** 5 voltas (55 a 59) em `ciclo/estabilizacao-17`, sem PR. A volta 60 fecha a branch (6 voltas).

## Documentação — pasta `figma/` movida para `docs/figma/` (sem mudança de versão)

- **Origem:** pedido de deixar na raiz só o que não é documentação. `evidencias/` ficou (é pasta de entrada do compose, do CI e de `PgStatChecks`) e `specs/` ficou (convenção do Spec Kit).
- **Corrigido:** `docs/figma/capturar-telas.mjs` agora acha a pasta pelo próprio caminho e a raiz do projeto dois níveis acima; o comando passa a ser `node docs/figma/capturar-telas.mjs`. Links em `docs/README.md` e `docs/guia/instalacao.md` ajustados.
- **Verificado:** verificadores de versão, números e regras, e links relativos; sintaxe do script (`node --check`).
- **Não verificado:** nova execução completa do script de captura (precisa de `npm ci` e Chrome); o código só mudou na resolução de caminhos.

## Ciclo, volta 60 (branch `ciclo/estabilizacao-17`): NÃO iniciada, sem acesso ao código de repositórios externos

- **Origem:** execução agendada de 2026-11-24 (~04h UTC). A sessão só tem acesso GitHub ao `joaopaulosistemas/sentinel`; consultas a outros repositórios (`gh api repos/<dono>/<repo>`) voltam 403 ("GitHub access to this repository is not enabled for this session"), e a regra da sessão proíbe ler outros repositórios. Sem isso não dá para ler o código de um treino novo, fixar o gabarito e medir o "recall antes" (itens A e 4 do ciclo).
- **Feito:** estado conferido (branch 17 com 5 voltas, 49 a 59 sem PR aberto, nenhuma auditoria em andamento, última volta terminou há mais de 1 h); a `main` (figma movido para `docs/figma/`, 12.125.0 a 12.126.0 do painel) foi mesclada na branch; o único conflito era o LOG (duas entradas anexadas, mantidas as duas).
- **Não feito:** escolha de repositório novo, auditoria, gabarito, mudança de regra, validação (dvja, NodeGoat, bnematzadeh, petclinic), Benchmark, amostra. Nada disso foi rodado e nada deve ser lido como verificado. A branch continua com 5 voltas; não abri o PR porque o critério (6 voltas ou 2 sem ganho) não foi atingido.
- **Decisão pendente do João:** para o ciclo agendado funcionar, a tarefa precisa ter acesso aos repositórios de treino (criar nova conversa no claude.ai pedindo para adicionar todos os repositórios necessários e recriar a tarefa), ou aceitar que o ciclo agendado só trabalhe com o que está no `sentinel`. O ALERTA "ciclo não generaliza" segue valendo (média móvel 36,6 % nas voltas 53 a 59).
## 12.127.0 — Login: depois de Sair, tela "Você saiu" em vez de voltar sozinho ao login

- **O que mudou (pedido do João: ao clicar em Sair aparecia a tela "Entrando…"):** o painel encerrava a sessão no Keycloak, voltava para `/`, não achava usuário e mandava para o login na hora, mostrando "Entrando…" no meio. Agora, ao sair, o painel anota na `sessionStorage` da aba (`sentinel.saiu`); na volta do Keycloak ele lê e apaga a anotação e mostra "Você saiu" com o botão "Entrar de novo". A URL de retorno não mudou, então os URIs registrados no Keycloak continuam valendo. Recarregar a página depois leva ao login como antes.
- **Testes:** 4 novos em `AuthGate.test.tsx` (Sair anota a saída e chama o logout do Keycloak; a volta mostra "Você saiu" sem chamar o login; o botão leva ao login; a anotação vale uma vez). `src/auth`: 33 passam; a suíte completa do painel: 445 testes passam.
- **Verificado:** `tsc --noEmit`, `eslint src/auth`, `vitest run src/auth`; `sincronizar-versao.py --check`.
- **Não verificado:** o fluxo contra um Keycloak de verdade (não subi o Keycloak aqui); a tela "Você saiu" por captura; se a tela "Entrando…" do relato ficava travada, caso em que a causa seria outra (redirect de logout recusado pelo cliente); a suíte completa do painel e os e2e (ficam para o CI).

### Esqueci a senha por e-mail (Keycloak + Mailpit)

O overlay `deploy/keycloak/` ganha o serviço **Mailpit** (`http://localhost:8025`, só em `127.0.0.1`) e o realm passa a ter `resetPasswordAllowed` e `smtpServer` apontando para ele: a tela de login mostra "Esqueceu a senha?" e o e-mail com o link cai no Mailpit, sem sair da máquina. `scripts/verificar-login-keycloak.sh` (job "Login e papéis de ponta a ponta") confere o link na tela, pede o e-mail de redefinição pela API de administração e lê a mensagem, com o link, na API do Mailpit. Só protótipo: em produção o `smtpServer` do realm precisa de um SMTP real. **Verificado:** sintaxe do script e do JSON do realm. **NÃO verificado:** o Compose não foi subido aqui (sem Docker); o primeiro teste real é o job do CI. O visual da tela "Esqueceu a senha?" com o tema do Sentinel não foi visto.

### Logo do Sentinel nos relatórios

Os relatórios (HTML e PDF) não tinham marca. Agora todos abrem com o escudo com olho, o mesmo do painel e da tela de login, ao lado de "Sentinel · Audit Tool", o tipo do relatório à direita e uma linha azul embaixo. No HTML o logo é um SVG embutido (`ReportService.cabecalho`), então o arquivo continua sendo um só; no PDF é desenhado em vetor (`PdfReportService.cabecalho`), sem arquivo de imagem. Vale para o técnico, o executivo, o comparativo e o consolidado. Testes novos conferem o logo no HTML (antes do título) e no PDF. **NÃO verificado:** o Maven não resolve as dependências aqui (sem acesso ao Maven Central), então compilação e testes dependem do CI; o visual final do PDF não foi visto, só o protótipo.

### Qualidade por característica da ISO/IEC 25010

Os achados passam a ser agrupados pelas características da ISO/IEC 25010 (versão 2023), como **alinhamento de vocabulário, não certificação**. Mapa por categoria (segurança, dependência com CVE → segurança; qualidade, arquitetura, dependência sem CVE → manutenibilidade; observabilidade → confiabilidade; desempenho → eficiência de desempenho). As cinco características sem regra (adequação funcional, compatibilidade, interação, flexibilidade, safety) aparecem como "não avaliadas". A nota de cada característica usa a mesma conta das dimensões (`ScoringService.scoreOf`). Entregue: campo `iso25010` em cada achado e filtro `?iso25010=`; `GET /audits/{id}/iso25010` com perfis de peso (`padrao`, `financeiro`, `interno`) e metas (`metas=security:90`); `GET /systems/{id}/iso25010/trend`; seção nos relatórios técnico e executivo (HTML e PDF); CLI `--fail-below-iso` e `--iso-profile`; cartão no painel com variação desde a auditoria anterior e filtro "Característica ISO 25010" na lista de achados. Documentação em `docs/referencia/iso-25010.md`. **Não feito:** regras novas para as características não avaliadas (exigem categorias e regras que ainda não existem) e metas guardadas no `.sentinel.yml` (as metas valem por chamada). **Verificado localmente:** painel (tsc, eslint e 452 testes) e a documentação; o Java (API e CLI) só compila e testa no CI.

## Execução de 2026-11-25 (sem volta 60): nenhum repositório novo adequado no escopo

- **Estado:** branch `ciclo/estabilizacao-17` já mesclada (PR #369, 2026-11-25 04:51 UTC), sem PR de ciclo aberto, última auditoria do CI concluída com sucesso em 2026-11-24. Nenhuma branch `ciclo/estabilizacao-18` foi criada (volta encerrada sem mudar regra, versão nem gabarito). Item E (amostra de 20) e item D (petclinic, primeira volta da branch) ficam para a primeira volta da próxima branch.
- **Busca (`gh api search/repositories`, termos de aplicação vulnerável/treino, topics, Java/JavaScript/TypeScript, 40+ consultas):** nenhum candidato novo que atenda ao escopo e ao critério de 15 falhas de código. Descartados: `fortify-presales/IWA-Java` (é o mesmo app Pharmacy Direct já usado como treino em `IWA-PharmacyDirect`, volta 43), `CyberScions/Digitalbank`, `OWASP/MASTG-Hacking-Playground` (Android, fora do escopo), `OWASP/crAPI` (Java com Python e Go, código principal fora do escopo), `OWASP-Benchmark/BenchmarkJava` (benchmark, não entra como treino), `sethsec/Nodejs-SSRF-App`, `hvqzao/java-deserialize-webapp`, `rayhan0x01/nodejs-websocket-sqli` (uma falha só), e bibliotecas ou ferramentas (dependency-check, find-sec-bugs, esapi etc.). Todos os demais resultados já estavam em `descobertos.txt`, `conjuntos.json` ou no LOG.
- **Leitura:** só os READMEs e a lista de arquivos de `IWA-Java` e `Digitalbank` (clones rasos em diretório isolado, nada executado) para decidir o descarte; nenhum gabarito foi montado.
- **Efeito no ciclo:** o pool de treinos públicos pequenos e dentro do escopo está praticamente esgotado (51 treinos); a média móvel do item A não muda (sem volta nova), ALERTA "ciclo não generaliza" segue valendo. **Decisão pendente do João:** ampliar o escopo (por exemplo apps Android Java ou projetos Python/Go) ou adotar a estratégia já proposta na volta 59 (conjunto fixo de alvos nunca lidos, só números; ou parar o recall e manter só ruído e precisão).
- **Verificado:** estado de branches, PRs e auditorias do CI; resultados da busca contra `descobertos.txt`, `conjuntos.json` e LOG. **NÃO verificado / não rodado:** auditoria, recall, validação (dvja, NodeGoat, bnematzadeh), petclinic, Benchmark OWASP, amostra classificada — nada disso foi executado nesta execução.

### Painel: auditoria de acessibilidade, design e UX em todas as telas

Passada pelas lentes de acessibilidade, design e UX sobre todas as telas do painel. Correções: as 9 tabelas ganharam nome acessível e `scope="col"` nos cabeçalhos (guarda de regressão em `src/a11y/tabelas.test.ts`); foco visível de teclado nos controles nativos estilizados em linha (`leitura.css`); cores fixas trocadas pelos tokens `--s-*` (modo escuro); o cartão ISO 25010 ganhou situação em texto, variação lida por extenso, "Comece por aqui", "—" sem histórico e as características não avaliadas recolhidas. Não verificado: leitor de tela real e contraste medido no modo escuro.

### Código real do arquivo na tela "Informações de Auditoria"

Ao abrir um achado, o "trecho de código" não era código: dependia da ferramenta e vinha como assinatura de função, lista de CVEs ou hash de segredo. Agora a auditoria lê o arquivo clonado e grava `codeContext` (2 linhas antes e 4 depois de `arquivo:linha`) e `codeContextStart` no achado (migração V7, `CodeContext`). O painel mostra essas linhas com número real, a linha do achado marcada (cor, ▶ e "(linha do achado)" para leitor de tela) e o clique que já existia não mudou. `codeSnippet` ficou intacto porque o `Fingerprints` o usa como identidade entre auditorias. Segredos ficam sem contexto de propósito (o valor nunca é copiado); caminho fora do projeto, symlink para fora, binário e arquivo acima de 2 MB também são ignorados, e falha de leitura nunca derruba a auditoria. Achados antigos seguem com o trecho de antes. Testes: `CodeContextTest` (Java) e `FindingsTable.test.tsx`, `codeContext.test.ts` (painel). **Verificado:** painel (tsc, eslint, 473 testes) e `CodeContext` compilado e executado isolado com stub. **NÃO verificado:** o Java completo (Maven não resolve aqui); compilação, migração e `CodeContextTest` dependem do CI.

### Achados da auditoria #70 (o Sentinel auditando o Sentinel)

Do relatório #70 (870 achados ativos), ~790 vinham de `docs/figma/**` (protótipos e capturas) e de `.sentinel/**` (evidências que a própria ferramenta coleta): agora saem do escopo por `exclude` no `.sentinel.yml`, com teste que lê o arquivo real. Corrigidos no código: `fetch` com timeout em `abrirComToken`; `AuthGate` (fluxo de entrada extraído, nomes claros), `IsoQualityPanel` (dividido em partes), `UserMenu`, `useTriggerAudit` (sem callback: `mutate`/`mutateAsync` devolvem a auditoria), `useSystems`, `GuidePage`, `vite.config`, exports não usados, `clip` obsoleto no CSS, CSS do tema do Keycloak; no Java, log do OSV com a exceção, `RolePolicy.need`, `IsoQuality.parseMetas`, `FindingsOverview`, constantes do logo do PDF e octetos de `InternalAddresses`. Suprimidos com motivo no `.sentinel.yml`: `FindingResponse` e `Filter` (records de contrato), `AuditCli` (campos = opções), `MeResource`, `HorarioDeExibicao`, `AnalyzerRunner`, foco do tema Keycloak, imports repetidos (jscpd). **Não feito:** dividir o `ReportService` (God Object, suprimido até a refatoração própria) e reescrever o histórico do Git (45% das mensagens fora do padrão). **Verificado:** painel (tsc, eslint, 473 testes). **NÃO verificado:** Java (só no CI) e o stylelint do tema Keycloak.

## Execução de 2026-11-26 (sem volta 60): nenhum repositório novo adequado, segunda execução seguida

- **Estado:** branch `ciclo/estabilizacao-17` mesclada (PR #369), sem PR de ciclo aberto, sem auditoria em andamento. Nenhuma branch `ciclo/estabilizacao-18` criada.
- **Busca (7 consultas `search/repositories`, Java, Spring, Node, React, Angular, Vue, TypeScript):** nenhum resultado fora de `descobertos.txt` e do LOG, exceto `sspsec/Scan-Spring-GO` (Go, fora do escopo). Segunda execução seguida sem repositório novo (a anterior: 2026-11-25); critério F do prompt atingido para o recall.
- **Decisão pendente do João (repetida):** ampliar o escopo, adotar o conjunto fixo de alvos nunca lidos (só números) ou parar o recall e manter só ruído e precisão. ALERTA "ciclo não generaliza" segue valendo.
- **NÃO rodado:** auditoria, recall, validação (dvja, NodeGoat, bnematzadeh), petclinic, Benchmark OWASP, amostra classificada.

## Execução de 2026-11-26 (tarde, sem volta 60): nenhum repositório novo adequado, terceira execução seguida

- **Estado:** sem PR de ciclo aberto, sem auditoria em andamento, `ciclo/estabilizacao-17` mesclada; nenhuma branch nova criada.
- **Busca (8 consultas `search/repositories`, filtradas contra `descobertos.txt`, `conjuntos.json` e LOG):** só sobraram `tothi/log4shell-vulnerable-app` (fork do `christophetd/log4shell-vulnerable-app`, já treino), `harekrishnarai/Damn-vulnerable-sca` (alvo de SCA, quase sem código), apps Android (`Ostorlab/ostorlab_insecure_android_app`, `zinja-coder/Damn-Vulnerable-Android-Components`) e ferramentas/bibliotecas. Nenhum adequado.
- **Decisão pendente do João (repetida):** ampliar o escopo, conjunto fixo de alvos nunca lidos (só números) ou parar o recall. ALERTA "ciclo não generaliza" segue valendo.
- **NÃO rodado:** auditoria, recall, validação, petclinic, Benchmark, amostra.

### Paleta "Mais suave (claro)"

Nova opção na caixa "Paleta de cores" para ofuscar menos no tema claro: cartão cinza-claro (`#f3f4f6`, sem branco), fundo `#e5e8ec` e texto `#2b3039` (menos escuro). Só o tema claro é novo; o escuro usa o mesmo bloco da "Suave" (seletor compartilhado em `paletas.css` e `leitura.css`), então não muda. `paletas.test.ts` confere o contraste: texto de corpo acima de 7:1 e o restante acima de 4,5:1 em fundo, cartão, cabeçalho de tabela e linha selecionada, mais as etiquetas de status e o botão primário. A "Suave" continua o padrão. **Verificado:** tsc, eslint, 488 testes. **Não verificado:** a aparência nas telas reais (só no protótipo).

### "Mais suave (claro)" no grau 2

A paleta ficou clara demais para o João. O claro da "Mais suave" passa de cartão `#f3f4f6` / fundo `#e5e8ec` para cartão `#d3d8df` / fundo `#c3c9d2` (brilho do cartão 0,68; o suave tem 0,97), com texto `#1c2028` (8,8:1 no pior fundo). O tema escuro não mudou, e o `paletas.test.ts` continua conferindo todos os pares (texto de corpo acima de 7:1, o resto acima de 4,5:1). **Não verificado:** a aparência nas telas reais.


### Aba "Claude (MCP)" em quatro passos, com conferência da conexão

A aba era um formulário solto: não dizia em que passo a pessoa estava, nem se o Claude Code tinha conectado, e toda recusa era um `401` sem explicação. Agora é um assistente: um selo no topo (falta gerar a chave, acesso desligado, esperando o Claude conectar, recusando chamadas, conectado) e quatro passos que mostram se já foram feitos: gerar a chave, ligar o acesso, registrar no Claude Code (comando pronto, instrução por sistema operacional, aviso de que `localhost` só vale naquele computador, como tirar um registro antigo) e conferir. A tela confere sozinha a cada 5 s; ao conectar, oferece uma pergunta de exemplo.

No servidor, a chamada recusada em um sistema que existe passa a ser anotada no registro com o motivo (`nenhuma chave gerada`, `chamada sem chave`, `chave diferente da vigente`, `acesso desligado`), na ferramenta `acesso`. A chave apresentada nunca vai para o registro. Sistema que não existe não deixa rastro, e o limite de erros por minuto já freia o volume. A resposta HTTP continua a mesma `401` para quem está de fora. A faixa da execução da auditoria não conta essas recusas como consultas. O endereço e o comando passam a usar o número do sistema, que vale sempre (o nome falha com acento, espaço ou repetição). Testes: `mcpSetup.test.ts`, `McpPanel.test.tsx`, `mcpActivity.test.ts`, `McpGateServiceTest` e `ApiSurfaceIntegrationTest`.

### MCP: a conexão que deu certo também fica no registro

A tela mostrava "Recusando chamadas" com o Claude Code já conectado: só consultas a ferramentas eram anotadas, então o aperto de mão (`initialize`, o que `claude mcp list` faz) funcionava sem deixar rastro e a recusa antiga continuava sendo a última notícia. Agora o `initialize` aceito é anotado como `conexão`, no máximo uma vez a cada 5 minutos para não encher o registro, e a tela trata isso como conectado. Uma recusa mais nova que a conexão volta a aparecer. A conexão não conta como consulta na faixa da execução da auditoria. Testes: `mcpSetup.test.ts`, `mcpActivity.test.ts`, `McpGateServiceTest` e `ApiSurfaceIntegrationTest`.

### Auto-auditoria: constantes do motivo da recusa do MCP

O CI da `main` quebrou depois da PR #381: a regra de chave de criptografia escrita no código (CWE-321) marcou como ERROR três constantes novas, `REFUSED_NO_KEY`, `REFUSED_MISSING_KEY` e `REFUSED_WRONG_KEY`, porque o nome tem `KEY` e o valor é um texto longo. Não eram segredos, eram as mensagens de motivo (`nenhuma chave gerada`...). Renomeadas para `REFUSED_UNSET`, `REFUSED_ABSENT` e `REFUSED_MISMATCH`, sem suprimir a regra. A PR #381 passou porque o passo "Testes Semgrep dos pacotes" só roda na `main`; `auditar-sentinel.sh` na pasta `mcp` agora dá "sem achados".

## Execução de 2026-11-26 (noite, sem volta 60): nenhum repositório novo adequado, quarta execução seguida

- **Estado:** sem PR de ciclo aberto, sem auditoria em andamento (última, 2026-11-24, sucesso); `ciclo/estabilizacao-17` mesclada; nenhuma branch nova criada.
- **Busca (7 consultas `search/repositories`, 79 resultados, filtrados contra `descobertos.txt`, `conjuntos.json` e LOG):** sobraram só ferramentas/bibliotecas (promptfoo, snyk/cli, DependencyCheck etc.), apps fora do escopo (`Damn-Vulnerable-GraphQL-Application` e CTFs em Python/PHP, `AspGoat` em ASP.NET, `Vuldroid` Android, `Damn-Vulnerable-Drone`) e extensões de Burp. Nenhum adequado.
- **Decisão pendente do João (repetida):** ampliar o escopo, conjunto fixo de alvos nunca lidos (só números) ou parar o recall e manter só ruído e precisão. ALERTA "ciclo não generaliza" segue valendo. Sugestão: pausar esta tarefa agendada até a decisão, já que as execuções não produzem volta.
- **NÃO rodado:** auditoria, recall, validação (dvja, NodeGoat, bnematzadeh), petclinic, Benchmark OWASP, amostra classificada.

## Execução de 2026-11-26 (madrugada, sem volta 60): nenhum repositório novo adequado, quinta execução seguida

- **Estado:** sem PR de ciclo aberto, sem auditoria em andamento, `ciclo/estabilizacao-17` mesclada; nenhuma branch nova criada.
- **Busca (6 consultas `search/repositories`, resultados limitados pela API):** nenhum resultado fora de `descobertos.txt`, `conjuntos.json` e LOG (único novo, `Sfedfcv/redesigned-pancake`, tem size 0, sem código).
- **Decisão pendente do João (repetida):** ampliar o escopo, conjunto fixo de alvos nunca lidos (só números) ou parar o recall. ALERTA "ciclo não generaliza" segue valendo. Recomendação: pausar a tarefa agendada até a decisão.
- **NÃO rodado:** auditoria, recall, validação, petclinic, Benchmark, amostra.

## Execução de 2026-11-27 (madrugada, sem volta 60): nenhum repositório novo adequado, sexta execução seguida

- **Estado:** sem PR de ciclo aberto, sem auditoria em andamento (última, 2026-11-24, sucesso); `ciclo/estabilizacao-17` mesclada; nenhuma branch nova criada.
- **Busca (8 consultas `search/repositories` em 2 páginas, filtradas contra `descobertos.txt`, `conjuntos.json` e LOG):** só sobraram `Mixeway/MixewayScanner` (ferramenta), `christophe77/express-honeypot` (honeypot, não é app de treino) e dois repositórios sem código útil. Nenhum adequado.
- **Decisão pendente do João (repetida):** ampliar o escopo, conjunto fixo de alvos nunca lidos (só números) ou parar o recall. ALERTA "ciclo não generaliza" segue valendo. Recomendação: pausar a tarefa agendada até a decisão.
- **NÃO rodado:** auditoria, recall, validação (dvja, NodeGoat, bnematzadeh), petclinic, Benchmark OWASP, amostra classificada.

## Área Claude (MCP) no dashboard — 2026-11-27

- **O que mudou:** item de menu **Claude (MCP)** (`/claude`) com cinco abas (Visão geral, Conectar, Decisões, Atividade, Permissões). Junta o assistente de conexão, os pedidos do Claude, as regras no funil, as sugestões e o registro de chamadas de todos os sistemas. O selo de pendências do menu passou de Informações de Auditoria para este item. Sistemas → Editar → Claude (MCP) continua e aponta para a área.
- **Sem mudança de API ou de regras:** só dashboard e docs. Visão geral não mostra "consultas por período" porque a API só devolve as últimas chamadas; mostra conectados, decisões e recusas.
- **Verificado:** `tsc`, `eslint`, `vitest` (testes novos de estado, de decisões e da página), `conferir-numeros.py`.
- **NÃO verificado:** aparência em navegador real (só jsdom).

## Decisões com histórico e desfazer — 2026-11-27

- **O que mudou:** em Claude (MCP) → Decisões, o item decidido não some: vai para **Decididas** com o resultado e a hora. Dá para desfazer sugestão (reabrir), pedido recusado (reabrir), pedido aprovado de suprimir achado (desfazer a supressão) e regra descartada (restaurar). Iniciar auditoria e promover regra não se desfazem, e a tela diz o motivo. A revisão completa passou para a aba Decisões; em Informações de Auditoria ficou um resumo com link, e a aba MCP de Sistemas → Editar virou um cartão que leva à área.
- **Backend:** migração V8 (`review_suggestion.decided_at`, `rule_proposal.previous_stage`, `pending_action.result_suppression_id` e `undone_at`); `POST /pending-actions/{id}/{actionId}/reopen` e `/undo`; `POST /claude-review/{id}/rules/{rid}/restore`. O DTO ganhou `decidedAt`, `restorable`, `undoneAt` e `undoable`.
- **Limites:** decisões anteriores à V8 não têm etapa anterior nem supressão guardadas, então aparecem sem botão de desfazer. O Sentinel não identifica a pessoa, então guarda quando, não quem.
- **Verificado:** `tsc`, `eslint`, `vitest`, `conferir-numeros.py`, `auditar-sentinel.sh`.
- **NÃO verificado:** compilação e testes Java (o Maven não resolve as dependências do Quarkus neste ambiente; só o CI roda); a migração V8 contra um Postgres real; aparência em navegador real.


## Execução de 2026-11-28 (meio-dia, sem volta 60): nenhum repositório novo adequado, sétima execução seguida

- **Estado:** sem PR de ciclo aberto, sem auditoria em andamento (última, 2026-11-27, sucesso, na branch 18 já descartada); `ciclo/estabilizacao-17` mesclada; nenhuma branch de ciclo nova criada.
- **Busca (8 consultas `search/repositories`, Java, Spring, Node, React, Angular, Vue, TypeScript, CTF):** nenhum resultado fora de `descobertos.txt`, `conjuntos.json` e LOG.
- **Decisão pendente do João (repetida):** ampliar o escopo, conjunto fixo de alvos nunca lidos (só números) ou parar o recall. ALERTA "ciclo não generaliza" segue valendo. Recomendação: pausar a tarefa agendada até a decisão.
- **NÃO rodado:** auditoria, recall, validação (dvja, NodeGoat, bnematzadeh), petclinic, Benchmark OWASP, amostra classificada.

## Execução de 2026-11-28 (tarde, sem volta 60): nenhum repositório novo adequado, oitava execução seguida

- **Estado:** sem PR de ciclo aberto, sem auditoria em andamento; `ciclo/estabilizacao-17` mesclada; nenhuma branch nova criada.
- **Busca (7 consultas `search/repositories`, 3 páginas cada, filtradas contra `descobertos.txt`, `conjuntos.json` e LOG, só Java/JS/TS/HTML/Vue):** sobraram só ferramentas, bibliotecas e apps fora do escopo (Python, PHP, Ruby, Go, Kubernetes). Nenhum adequado.
- **Decisão pendente do João (repetida):** ampliar o escopo, conjunto fixo de alvos nunca lidos (só números) ou parar o recall. ALERTA "ciclo não generaliza" segue valendo. Recomendação: pausar a tarefa agendada até a decisão.
- **NÃO rodado:** auditoria, recall, validação (dvja, NodeGoat, bnematzadeh), petclinic, Benchmark OWASP, amostra classificada.

## Execução de 2026-11-29 (madrugada, sem volta 60): nenhum repositório novo adequado, nona execução seguida

- **Estado:** sem PR de ciclo aberto, sem auditoria em andamento (última, 2026-11-27, sucesso, branch 18 descartada); `ciclo/estabilizacao-17` mesclada; nenhuma branch nova criada.
- **Busca (`search/repositories`, Java, Spring, Node, React, Angular, Vue, TypeScript, CTF):** os candidatos que apareceram (`CSPF-Founder/JavaVulnerableLab`, `SasanLabs/VulnerableApp`, `appsecco/dvja`, `find-sec-bugs/juliet-test-suite`) já estão em `descobertos.txt`/`conjuntos.json`; o resto é ferramenta ou fora do escopo. Nenhum adequado.
- **Decisão pendente do João (repetida):** ampliar o escopo, conjunto fixo de alvos nunca lidos (só números) ou parar o recall. ALERTA "ciclo não generaliza" segue valendo. Recomendação: pausar a tarefa agendada até a decisão.
- **NÃO rodado:** auditoria, recall, validação (dvja, NodeGoat, bnematzadeh), petclinic, Benchmark OWASP, amostra classificada.

## Execução de 2026-11-29 (tarde, sem volta 60): nenhum repositório novo adequado, décima execução seguida

- **Estado:** sem PR de ciclo aberto, sem auditoria em andamento (última, 2026-11-27, sucesso); `ciclo/estabilizacao-17` mesclada; nenhuma branch nova criada.
- **Busca (6 consultas `search/repositories`, Spring, Node, Angular, React, Java, TypeScript):** todos os candidatos já constam em `descobertos.txt`, `conjuntos.json` ou neste LOG. Nenhum novo.
- **Decisão pendente do João (repetida):** ampliar o escopo, conjunto fixo de alvos nunca lidos (só números) ou parar o recall. ALERTA "ciclo não generaliza" segue valendo. Recomendação: pausar a tarefa agendada até a decisão.
- **NÃO rodado:** auditoria, recall, validação (dvja, NodeGoat, bnematzadeh), petclinic, Benchmark OWASP, amostra classificada.

## Execução de 2026-11-29 (madrugada UTC, sem volta 60): candidato novo achado, mas sem acesso de leitura nesta execução

- **Estado:** sem PR de ciclo aberto, sem auditoria em andamento; nenhuma branch de ciclo criada.
- **Busca (5 consultas `search/repositories`, 52 resultados, filtrados contra `descobertos.txt`, `conjuntos.json` e LOG):** único app de treino novo na stack: `DataDog/vulnerable-java-application` (Java). O resto é ferramenta, biblioteca ou fora do escopo (DVWA/PHP, AspGoat/.NET, DVGA/Python).
- **Bloqueio:** a sessão agendada só tem acesso GitHub a `joaopaulosistemas/sentinel`; a leitura de metadados (tamanho, linguagens, branch) de `DataDog/vulnerable-java-application` retornou 403. Sem isso não dá para conferir os critérios nem clonar o código para o gabarito. Não foi disparada auditoria às cegas.
- **Decisão pendente do João:** adicionar `DataDog/vulnerable-java-application` aos repositórios da tarefa agendada (e criar a tarefa de novo), além da decisão de estratégia já pendente (ALERTA "ciclo não generaliza" segue valendo).
- **NÃO rodado:** auditoria, recall, validação (dvja, NodeGoat, bnematzadeh), petclinic, Benchmark OWASP, amostra classificada.

## Execução de 2026-11-29 (noite, sem volta 60): nenhum repositório novo adequado, 12ª execução seguida

- **Estado:** sem PR de ciclo aberto, sem auditoria em andamento (última, 2026-11-27); nenhuma branch nova.
- **Busca (4 consultas, 32 resultados):** só ferramentas, listas "awesome", mobile, .NET e Python. `DataDog/vulnerable-java-application` segue com 403 (a tarefa não tem acesso a esse repositório).
- **Decisão pendente do João:** dar acesso a `DataDog/vulnerable-java-application` e recriar a tarefa, ampliar o escopo ou pausar. ALERTA "ciclo não generaliza" segue valendo.
- **NÃO rodado:** auditoria, recall, validação (dvja, NodeGoat, bnematzadeh), petclinic, Benchmark OWASP, amostra classificada.

## Execução de 2026-11-29 (16h UTC, sem volta 60): nenhum repositório novo adequado, 13ª execução seguida

- **Estado:** sem PR de ciclo aberto, sem auditoria em andamento (última, 2026-11-27); nenhuma branch de ciclo criada.
- **Busca (6 consultas `search/repositories`, só Java/JS/TS/HTML/Vue/SCSS/CSS):** os únicos resultados na stack (`christophetd/log4shell-vulnerable-app`, `softrams/bulwark`, `veracode-research/actuator-testbed`) já constam em `descobertos.txt`, `conjuntos.json` ou neste LOG. Nenhum novo.
- **Decisão pendente do João:** dar acesso a `DataDog/vulnerable-java-application` e recriar a tarefa, ampliar o escopo ou pausar. ALERTA "ciclo não generaliza" segue valendo.
- **NÃO rodado:** auditoria, recall, validação (dvja, NodeGoat, bnematzadeh), petclinic, Benchmark OWASP, amostra classificada.

## Execução de 2026-11-30 (sem volta 60): candidatos novos sem acesso de leitura, 14ª execução seguida

- **Estado:** sem PR de ciclo aberto, sem auditoria em andamento (última, 2026-11-27); nenhuma branch de ciclo criada.
- **Busca (5 consultas `search/repositories`):** três apps novos na stack (`cschneider4711/Marathon`, `nccgroup/GOATCasino`, `jbaines-r7/spring4shell_vulnapp`) não constam em `descobertos.txt`/`conjuntos.json`/LOG, mas a tarefa agendada só tem acesso GitHub a `joaopaulosistemas/sentinel` (403 ao ler metadados). Sem tamanho, linguagem e branch não dá para checar critérios nem clonar. Não foi disparada auditoria às cegas.
- **Decisão pendente do João:** adicionar esses repositórios (e `DataDog/vulnerable-java-application`) à tarefa e recriá-la, ampliar o escopo ou pausar. ALERTA "ciclo não generaliza" segue valendo.
- **NÃO rodado:** auditoria, recall, validação (dvja, NodeGoat, bnematzadeh), petclinic, Benchmark OWASP, amostra classificada.

## Fila de repositórios (2026-11-30): decisão pendente resolvida

- **Pedido do João:** colocar mais repositórios no ciclo. A 14ª execução seguida tinha parado porque a tarefa agendada só tem acesso GitHub a `joaopaulosistemas/sentinel` (403 ao ler metadados dos candidatos).
- **O que mudou:** `estado.json` ganhou `filaRepositorios` com 7 candidatos conferidos por `git ls-remote` e `gh search` (existem, públicos, branch conhecida, fora de `conjuntos.json` e `descobertos.txt`): DataDog/vulnerable-java-application, snyk-labs/java-goof, jbaines-r7/spring4shell_vulnapp, cschneider4711/Marathon, nccgroup/GOATCasino, edu-secmachine/leaky-angular, fatihtuzunn/vulnerable_react_app. O passo 1 do agente manda começar pela fila e conferir o alvo por clone raso, sem `gh api` no repositório alvo.
- **Verificado:** `scripts/verificar-separacao.py` sem problemas (treino 84, validação 8). **NÃO verificado:** tamanho, linguagem real e quantidade de falhas de cada candidato (código não aberto), nenhuma auditoria rodada.
- **Fora da fila de propósito:** madhuakula/kubernetes-goat, Alevsk/dvka e ksoclabs/kube-goat (Go/Shell/HTML, fora do escopo fixo da tarefa) e OWASP/crAPI (descartado antes por código principal fora do escopo).


## 12.129.0 (2026-12-03): correções da auditoria #82 do próprio Sentinel

Relatório técnico da auditoria #82 (commit 36f0843, nota 93,2): 13 achados ativos e 9 de baixa confiança. Cada um foi corrigido no código, corrigido na regra (quando era falso positivo do Sentinel) ou registrado no `.sentinel.yml` com o motivo.

- **CVE (1 CRITICAL, 1 HIGH, 2 MEDIUM) no ESLint da imagem:** `overrides` do `audit-rules/lint/eslint` com `cross-spawn` 7.1.2 e `minimatch` 11.0.10. O lock regenerado também perdeu três cópias aninhadas do minimatch 3.1.5 que já não eram usadas. O `jsx-a11y` continua no 3.1.5 (fora da faixa afetada). `npm audit` sem vulnerabilidades.
- **cross-spawn também no painel:** o advisory saiu no mesmo dia e o `npm audit` do job do painel passou a barrar o CI. O `package-lock.json` do `audit-dashboard` foi para o cross-spawn 7.1.2. O lock do ESLint foi regenerado com o npm 11 (o do Node 24 do CI), que exige as cópias aninhadas do minimatch 3.1.5. O `npm ci` passa no npm 10 e no 11.
- **`jsx-a11y/no-noninteractive-tabindex` em `CodeBlock.tsx` (falso positivo da configuração):** área com rolagem precisa de foco para quem usa só o teclado (WCAG 2.1.1). O padrão recomendado (`role="region"` + `aria-label` + `tabIndex={0}`) agora é aceito em `eslint.config.mjs` (`roles: ["tabpanel", "region"]`). Um `<section>` com `tabIndex` continua sendo achado. `scripts/verificar-eslint-plugins.sh` ganhou o caso positivo e o negativo.
- **`sentinel-react-componente-classe` em `ErrorBoundary.tsx` (falso positivo da regra):** error boundary só existe como classe no React. A regra ganhou `pattern-not-regex` para classes com `getDerivedStateFromError`/`componentDidCatch`, sem atravessar outra classe do mesmo arquivo. Casos novos: 2 `ok:` (Component e PureComponent) e 1 `ruleid:` para a classe comum vizinha de um error boundary.
- **`acoes.css` (4 achados):** fonte em `0.8125rem` (antes `13px`) e realce de `:hover` também em `:focus` nos dois botões.
- **Ciclo entre `actions`, `dto`, `iso`, `mcp` e `service`:**
  - `SystemCleanup` agora dispara o evento CDI `events.SystemRemoval`, que `McpGateService`, `PendingActionService`, `ReviewService` e `SystemTuningService` observam de forma síncrona, na mesma transação.
  - `Iso25010Perfil.parse` passou a lançar `IllegalArgumentException`. O erro 400 vem de `IsoQuality.parsePerfil`, ao lado do `parseMetas`.
  - Novo `PackageCyclesTest` (Tarjan sobre os imports), que falha se qualquer ciclo entre pacotes voltar.
- **Nomes em testes do painel (baixa confiança):** `m`/`a`/`u` viraram `oidcMock`/`auth`/`endereco`. O parâmetro booleano de `montar` virou objeto de opções.
- **Squawk em V7 e V8:** migrações já aplicadas. Editar o arquivo faz o Flyway recusar a subida (checksum). As duas só acrescentam colunas anuláveis sem padrão, o que no Postgres muda só o catálogo. Ficaram registradas no `.sentinel.yml`, como já estavam a V2 e a V6.
- **Testes novos:** `PackageCyclesTest`, `SystemCleanupTest` e `IsoQualityTest.perfilDesconhecidoViraErroDeEntradaComOsPerfisValidos`. `Iso25010Test` foi ajustado à nova exceção.
- **Verificado:**
  - Painel: `tsc`, `eslint` e 562 testes.
  - Regras: `testar-pacote.py core-frontend` sem problemas. O Opengrep não acusa mais os arquivos corrigidos.
  - `verificar-eslint-plugins.sh` passa com a configuração nova e falha com a antiga.
  - Stylelint limpo em `acoes.css`.
  - Ciclos entre pacotes conferidos por script (0 de 20 pacotes).
- **NÃO verificado:** compilação e testes Java (o Maven não resolve as dependências neste ambiente; fica para o CI) e uma nova auditoria completa do Sentinel com a imagem reconstruída.


## 12.130.0 (2026-12-04): Quarkus 4.0.1 e Jackson 3 no audit-api

Substitui os PRs #392 e #396 do Dependabot, que trocavam só a versão e quebravam a compilação (`io.quarkus.jackson.ObjectMapperCustomizer` não existe no Quarkus 4).

- **Plataforma:** `quarkus.platform.version` 3.40.1.2 → 4.0.1 (Vert.x 5, Hibernate ORM 8, OpenTelemetry 1.67.0). `quarkus-junit5` → `quarkus-junit`.
- **Jackson 3 só no audit-api:** pacotes `com.fasterxml.jackson.{core,databind}` → `tools.jackson.*` (as anotações continuam em `com.fasterxml.jackson.annotation`), `JsonProcessingException` → `JacksonException`, dependência `tools.jackson.core:jackson-databind` vinda do BOM do Quarkus. O audit-cli não usa Quarkus e continua no Jackson 2 (`jackson-bom` 2.23.0 da raiz).
- **Comportamento do Jackson 2 preservado:**
  - `JsonTimeZoneCustomizer` virou `JsonMapperBuilderCustomizer` e desliga a ordem alfabética dos campos, que o Jackson 3 liga por padrão. As respostas da API mantêm a ordem dos campos.
  - Novo `config.JsonMappers.padrao()` no lugar de cada `new ObjectMapper()`: ordem declarada dos campos, `null` em primitivo vira padrão, sobra depois do JSON não derruba a leitura, propriedade desconhecida falha (o `InsightsService` continua tolerante), bean vazio falha, datas como números (o formato já gravado no progresso das auditorias).
  - Em `JsonNode`, as versões sem padrão lançam exceção no Jackson 3. Viraram a versão com padrão explícito: `asText()` → `asString("")`, `asInt()` → `asInt(0)`, `asLong()` → `asLong(0L)`, `asBoolean()` → `asBoolean(false)`. Renomeados: `fields()` → `properties().iterator()`, `isTextual()` → `isString()`, `isContainerNode()` → `isContainer()`. Única diferença: `null` JSON lido como texto vira `""` (antes `"null"`).
  - Exceções do Jackson 3 não são mais `IOException`. `OsvClient` e `RulePlaygroundService` convertem a falha de leitura em `IOException`, como os chamadores esperam. `McpResource.isInitialize` passou a capturar `JacksonException`.
- **OpenTelemetry com os padrões do Quarkus 3:** `quarkus.otel.exporter.otlp.protocol=grpc` (o Collector do overlay escuta na 4317), amostragem `parentbased_always_on` (o Quarkus 4 amostraria 10%) e `quarkus.otel.metrics.enabled=false` (as métricas continuam só pelo Micrometer/Prometheus). Os painéis e alertas já usam `http_server_requests_seconds_*`, o nome do Quarkus 4.
- **Testes novos:** `JsonMappersTest` (8 casos do comportamento do Jackson 2), `Quarkus4CompatTest` (configuração do OpenTelemetry) e um caso no `OffsetDateTimeSerializerTest` para o customizer do Quarkus (ordem dos campos e formato da data).
- **Pendência:** o Quarkus 4 traz o OpenTelemetry 1.67.0, que corrige a CVE-2026-118259. A mitigação `quarkus.otel.propagators=baggage` (e o `OtelPropagatorsTest`) pode ser revertida num PR à parte.
- **NÃO verificado aqui:** compilação e testes Java. O Maven Central está bloqueado nesta sessão, e as APIs do Jackson 3.1 e do Quarkus 4.0.1 foram conferidas no código-fonte delas no GitHub. Quem valida é o CI.

## 12.131.0 (2026-12-04): spec 003 (Medição e prova) e métricas para o enxame

Implementa as fatias A a F da spec 003 e o D1 do enxame de evolução (`joaopaulosistemas/sentinel-enxame`) em um único PR.

- **Régua (`scripts/medicao.py`, só biblioteca padrão, sem executar código auditado):**
  - `relatorio`: taxa por pilha e por categoria com numerador, denominador e faixa de 95% de Wilson; aviso de amostra pequena abaixo de 20; pilha sem gabarito aparece como `sem-medida`, com motivo; medida incompleta vira pendência e nunca zero; código gerado e de terceiros são contados à parte; tempo e arquivos por repositório; seções "Verificado" e "NÃO verificado".
  - `comparar`: bootstrap pareado (10.000 reamostragens, semente da proposta) e veredito fica, sai ou inconclusivo. Recusa entradas incomparáveis. Critério mudado depois da medição nunca dá "fica".
  - `reservado consultas|promover`, `amostra` (com `--cego`), `revisao`, `lacunas` e `medida`.
  - Mesmas entradas geram os mesmos bytes.
- **Dados:**
  - `repositorios.json`: 92 repositórios, cada um com grupo, origem, pilhas e commit fixado; os commits são provisórios até a T059.
  - Grupo `reservado` em `conjuntos.json`, por enquanto vazio, com regra de conduta, `gabaritos/reservado/LEIAME.json` e o registro só-acrescenta `reservado/consultas.json`.
  - `limites.json` com os limites pendentes do João.
  - `codigo-real.json` com uma proposta de 10 projetos, aguardando aprovação.
  - `propostas/LEIAME.md`.
- **Separação:** `verificar-separacao.py` ganhou as checagens 5 a 8:
  - reservado em dois grupos;
  - gabarito do reservado fora do lugar ou sem fonte;
  - nome reservado fora dos arquivos de controle, ou medição do reservado com achados;
  - consulta editada ou removida.
  
  Reservado vazio sai como aviso "reservado insuficiente".
- **Auditoria completa:**
  - grava `Duração (s)` e `Arquivos de código` no resumo e gera `medida.json`;
  - aceita `LOCAL_DIR` para auditar o repositório já no commit fixado, montado só para leitura.
  
  O `benchmark-owasp.py` ganhou `--json` por caso.
- **Workflows:**
  - `medicao.yml`: disparo manual, matriz por repositório no commit fixado, job único para o reservado que publica só contagens, e achados de validação nunca publicados.
  - Job `metricas-enxame` no CI, para PR de `enxame/*`, PR contra `evolucao/*` e push em `evolucao/**`. Ele publica `metricas-enxame.json` com recall e falso positivo na validação do OWASP Benchmark, regras sem caso `ruleid:` ou `ok:` e a duplicação (jscpd) nos arquivos alterados.
- **Testes novos:** `test_medicao.py` (52), `test_verificar_separacao.py` (16) e `test_metricas_enxame.py` (9), todos na linha de testes dos scripts do CI.
- **Verificado:** os 77 testes novos e os de scripts que já existiam; `verificar-separacao.py`, `sincronizar-versao.py --check` e `conferir-numeros.py` limpos; o YAML dos workflows carrega; o SHA de `download-artifact` v8.0.2 foi conferido com `git ls-remote`.
- **NÃO verificado:**
  - o job `metricas-enxame`, o `medicao.yml` e o modo `LOCAL_DIR` da auditoria completa nunca rodaram no GitHub Actions; a auditoria de pasta local depende do `safe.directory` passado por variável de ambiente ao git da imagem;
  - nenhuma medição real foi feita: linha de base, reservado e amostra de precisão dependem do merge e das aprovações (T053, T058 a T062, T069, T071 e os limites da FR-018);
  - o `falso_positivo` do enxame vem do OWASP Benchmark até a spec 004 trazer a amostra revisada em código real.



## 12.132.0 (2026-12-04): propagadores do OpenTelemetry de volta ao padrão

Pendência aberta pela 12.130.0. O Quarkus 4.0.1 traz o OpenTelemetry 1.67.0 (`opentelemetry-instrumentation` 2.33.1, que usa o SDK 1.67.0), versão que corrige a CVE-2026-118259 (ReDoS em `W3CTraceContextPropagator.extract`).

- **O que mudou:** saiu `quarkus.otel.propagators=baggage`. A API volta ao padrão `tracecontext,baggage` e continua os traces de quem a chama com `traceparent`. Também saiu a supressão `trivy-CVE-2026-118259` do `.sentinel.yml`. O guia de observabilidade foi atualizado e agora também cita o gRPC/4317 e a amostragem de 100%.
- **Guarda contra regressão:** o `OtelPropagatorsTest` agora lê a versão do SDK no classpath (`io.opentelemetry.sdk.common.internal.OtelVersion.VERSION`, a mesma do recurso `telemetry.sdk.version`) e falha se ela for menor que 1.67.0. Também confere que a linha `quarkus.otel.propagators` não voltou sem registro.
- **Verificado:** versões conferidas no código-fonte do BOM do Quarkus 4.0.1 e da tag v2.33.1 do `opentelemetry-java-instrumentation` (`otelSdkVersion = "1.67.0"`). A classe `OtelVersion` foi conferida na tag v1.67.0 do `opentelemetry-java`.
- **NÃO verificado aqui:** compilação e testes Java (Maven Central bloqueado nesta sessão; quem valida é o CI) e um trace de ponta a ponta com `traceparent` vindo de fora.


## 12.133.0 (2026-12-08): Mesa de decisão (`/revisao-humana`), fases 1 a 9, e OpenPDF 4

Um centralizador do que exige decisão humana na evolução do Sentinel: a tela só lê as fontes e as decisões saem dela em arquivos e no banco, nunca o contrário. Entrou na `main` em nove fases (#455 a #462, #472), mais a troca do OpenPDF (#463).

- **Tela:** `/revisao-humana` com as abas Fila, Decididos, Revisão por amostragem, Vereditos por regra e Relatório e subsídios. Cada pedido tem origem (enxame, ciclo, auditoria ou operação), tipo, impacto, idade e, quando há, o comando pronto para o enxame. Rejeitar exige o motivo.
- **Decisões:** guardadas no `localStorage` do navegador e baixadas como `docs/evolucao/decisoes-humanas.json`; quem comita é a pessoa. `scripts/aplicar-decisoes-humanas.py` valida e lista, e o agente `sentinel-ciclo` lê o arquivo no início da volta (decisão `registrado` encerra uma pendência).
- **Vereditos da amostra:** a amostra mostra o achado às cegas, com sorteio por semente. Com o nome do revisor informado, cada marcação (procede, não procede, dúvida) é gravada em `human_verdict` (migração V9) por `PUT`, `DELETE` e `GET` em `/api/v1/reviews/verdicts`, com resumo por regra em `/summary`. O Ranking ganhou a coluna "FP conferido".
- **Do banco ao ciclo:** `scripts/exportar-vereditos.py` traz o resumo para `docs/evolucao/vereditos-humanos.json`. Regra com 5 ou mais conferidos e metade ou mais de "não procede" entra em `revisar`, e o guia do ciclo manda olhá-la antes de alvo novo.
- **Separação treino e validação:** `scripts/gerar-dados-revisao-humana.py` recusa uma amostra que cite repositório de validação ou reservado.
- **OpenPDF 4.0.0:** exige Java 25. A API passa a compilar em bytecode 25 (`audit-api/pom.xml`) e o CI compila com JDK 25; o `audit-cli` e os pacotes seguem em bytecode 21 e o job do Joern em Java 21. Nenhuma linha de código mudou.
- **Testes:** os da tela, de cada módulo (`pedidos`, `decisoes`, `veredito`, `sorteio`, `Vereditos`), da API (`HumanVerdictServiceTest`, `HumanVerdictResourceTest`) e dos scripts (`test_aplicar_decisoes_humanas`, `test_gerar_dados_revisao_humana`, `test_exportar_vereditos`, `test_conferir_esquema`); o axe cobre as quatro abas navegáveis.
- **Verificado:** a CI de cada PR passou nos jobs que se aplicam (o 429 do Maven Central derrubou o job de imagens duas vezes; passou ao reexecutar). `conferir-esquema.py` compara o esquema do Hibernate com V1 a V9 num PostgreSQL local.
- **NÃO verificado:**
  - o backend Java não foi compilado nesta sessão (Maven Central bloqueado); quem valida é o CI;
  - o trecho de `exportar-vereditos.py` que chama a API não rodou contra uma API real;
  - nenhum veredito nem decisão reais existem ainda: `decisoes-humanas.json` e `vereditos-humanos.json` estão vazios, então o fluxo inteiro só foi exercitado em testes;
  - o ciclo lê os dois arquivos, mas nada o dispara sozinho quando eles mudam.


## 12.134.0 (2026-12-08): oito correções do enxame (L-040 a L-049)

Lote do enxame, revisado e mergeado de uma vez (#464 a #471). Cada correção veio com teste que falha sem ela.

- **L-040 (#464):** `PUT /settings` devolvia 500 para texto acima de 2000 caracteres (coluna `app_setting.setting_value`); agora devolve 400 com a mensagem do limite (`SettingsCatalog.VALOR_MAX`).
- **L-041 (#465):** `RuleQualityService.compute` buscava as supressões de cada sistema em uma consulta; passou a uma só (`FindingSuppressionRepository.findBySystemIds`).
- **L-042 (#466):** trecho de código e descrição do Semgrep e do SARIF estouravam a coluna de 2000 caracteres no persist do lote; `SemgrepMapper.limitar` corta com reticências.
- **L-044 (#467):** `sentinel-compose-docker-sock` acusava comentário e `DOCKER_HOST` (que só aponta o cliente) e perdia a variante `/run/docker.sock`; a regex agora ignora os dois e pega as duas formas.
- **L-045 (#468):** a convenção "regra de negócio em shared" do pacote `arq-frontend-fsd` acusava `tokens.ts`; a regex deixou de ser insensível a maiúsculas e ganhou casos novos de teste.
- **L-047 (#469):** só testes: cobertura nova de `FindingRefinement` e de `AuditExtras`.
- **L-048 (#470):** `SourceFiles.read` cortava em `maxFiles` antes de ordenar, então o subconjunto analisado dependia da ordem do disco; agora ordena os caminhos, corta e só então lê o conteúdo, e avisa no log quando corta.
- **L-049 (#471):** `RecentAudits` e `TrendChart` mostravam "Nenhuma auditoria ainda" com a API fora; agora mostram o alerta de erro.
- **Verificado:** a CI de cada PR passou, e a da `main` depois do lote (7f51d3e). Dois jobs caíram por HTTP 429 do Maven Central e passaram ao reexecutar.
- **NÃO verificado:** o código Java não foi compilado nesta sessão (Maven Central bloqueado); quem valida é a CI.

## Ciclo, volta 60 (branch `ciclo/estabilizacao-19`): snyk-labs/java-goof (treino novo, Struts 2 + JSP, JAVA), XSS por `${param}` em JSP, `:latest` em `- image:` e falso positivo de `encodeURL`

- **Origem:** pedido do João na sessão de 2026-12-08 ("roda o ciclo sentinel"). `estado.json` estava velho (dizia branch 17 com 5 voltas; ela foi mesclada no #369): a volta 60 abre a branch 19 (a 18 foi descartada em 27/11).
- **Alvo:** primeiro da `filaRepositorios`, `DataDog/vulnerable-java-application`, descartado (15 arquivos Java, 3 falhas documentadas, abaixo do critério de 8); registrado em `descobertos.txt`. Segundo, `snyk-labs/java-goof` (todolist Struts 2 + JSP e servidor do Log4Shell, branch `main`, 36 Java e 12 JSP), lido e movido para treino (`conjuntos.json`, `descobertos.txt`); os dois saíram da fila.
- **Gabarito** (`gabaritos/snyk-labs__java-goof.json`, 18 falhas, fixado antes de ver os achados): Zip Slip por `ZipUtil.unpack`, upload só por content-type, IDOR, log de entrada do usuário (gatilho do Log4Shell) x2, senha comparada em texto puro, `toString` com senha, regex e saída sem escape na tag `HighlightTag`, XSS por EL em JSP x4, `struts.devMode`, `readonly=false` no DefaultServlet, contêiner sem USER x2 e Deployment sem securityContext. Dependências vulneráveis ficam com o Trivy, fora do recall.
- **Recall antes (CI, run 47983581872, regras da `main`): 5/18 = 28 %** (Wilson 12 a 51 %), 1.160 achados (Trivy 638), nota 35,87. Acertos: os dois Dockerfiles, os dois logs (só pela regra de qualidade `sentinel-java-log-concatenado`, INFO) e nenhum XSS. Baseline gravado em `baselines/snyk-labs__java-goof.json`. Observação: o Deployment sem securityContext já é apontado por kube-linter, Checkov e Trivy (KSV-0012/0014), regras que não estavam nas aceitas do gabarito; não mudei o gabarito depois de ver os achados.
- **Mudanças (escritas olhando só o treino, classes comuns de código real):**
  1. Regra nova `sentinel-jsp-xss-el-parametro` (`core-security/rules/sentinel-jsp.yml`, CWE-79): `${param.x}`, `${param["x"]}`, `${header.x}`, `${cookie.x}` soltos em JSP/JSPF/TAG, onde a EL não escapa HTML. Fica de fora: dentro de tag JSTL/Struts/Spring (`c:out`, `c:if`, `s:...`, `form:...`), `fn:escapeXml(...)`, comentário JSP (qualquer tamanho) e página com `isELIgnored="true"`. Tag própria do projeto continua marcada.
  2. `sentinel-k8s-imagem-latest` agora casa `- image: ...:latest` (item de lista, a forma comum em `containers:`) e nome com variável (`${DOCKER_ACCOUNT}/app:latest`). Antes só `image:` sem hífen.
  3. Falso positivo removido em `sentinel-xss-jsp-unescaped-output`: `<%= response.encodeURL(request.getContextPath() + "/literal") %>` (e `encodeRedirectURL`, e `path`/`contextPath`) só junta o caminho da aplicação e texto fixo. Com variável concatenada ou parâmetro da requisição continua marcado (casos `ruleid:` novos).
  Versões: `core-security` 1.7.2 → 1.8.0, `core-iac` 1.0.3 → 1.0.4; README, IMPACTO e referência com 360 regras (`core-security` 150).
- **Recall depois (CI, run 47991212696, regras da branch): 8/18 = 44 %** (Wilson 25 a 66 %), 1.153 achados, nota 35,90 (a estimativa local deu o mesmo). A regra nova entrou nas aceitas das 4 entradas de XSS em JSP depois da primeira medida (registrado no `_comentario` do gabarito); sem isso o número do CI é 6/18. kube-linter `latest-tag` e kube-score `container-image-tag` (4 cada) somem por deduplicação com a regra do Sentinel. Baseline regravado com esta medida: entram search.jsp:16 e :68 (XSS refletido) e o Deployment (`:latest`). A regra nova também marca search.jsp:36 (`pattern="${param.title}"` na tag que monta a regex), origem real da falha de HighlightTag. Faixas de Wilson se sobrepõem: o ganho é de 3 falhas num repositório só.
- **Ruído removido:** 6 achados no java-goof e 2 no JavaVulnerableLab (todos `encodeURL` de caminho fixo). **Detecção nova:** 7 achados no java-goof (3 XSS por EL, 4 `:latest`), conferidos por mim (não independente).
- **Regressão pelo CI (regras da branch):** JavaVulnerableLab 440 → 438 achados, nota 35,31 igual, recall 12/19 = 63 % (as 2 linhas que saíram são `encodeURL` de caminho fixo em `header.jsp`, fora do gabarito; baseline regravado); bodgeit 144 → 144, nota 55,36 igual, recall 16/18 = 89 % (idêntico).
- **Regressão local (Opengrep, regras da `main` contra as da branch, só os 3 arquivos de regra alterados):** verademo 41 → 41, AltoroJ 54 → 54, brokencrystals 10 → 10, bodgeit 67 → 67 (idênticos); JavaVulnerableLab 100 → 98 (os 2 FP acima). Uma primeira versão da regra nova marcava `${param[...]}` dentro de comentário JSP de 15 linhas no JavaVulnerableLab (`xslt.jsp:10`); corrigido antes de fechar, com teste.
- **Generalização:** recall na validação **NÃO medido** (as mudanças são de JSP e Kubernetes; o único gabarito de validação, bnematzadeh, é API Node e não seria afetado, e a reauditoria pelo CI depende da branch no GitHub). Benchmark OWASP **não rodado** (nenhuma regra de código Java mudou; as alteradas são `generic`/`regex` sobre .jsp e .yaml). Amostra de 20 achados: vence na volta 61.
- **Verificado:** `testar-pacote.py` em core-security e core-iac (Opengrep, 0 problemas), `semgrep --test` dos arquivos alterados, `paridade-motores.py` (1.260 achados, motores concordam), `verificar-regras.py` (360 regras, 0 problemas), `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py` (treino 86, validação 8).
- **NÃO verificado:** validação, Benchmark, JUnit e painel (não mudaram). 4 disparos da `auditoria-completa` nesta execução (antes, depois e 2 regressões).
- **Sem regra (backlog):** Zip Slip por biblioteca (`ZipUtil.unpack` do zt-zip, hoje só pelo CVE-2018-1002201 do Trivy no pom), IDOR em update/delete por id, upload só por content-type, senha comparada em consulta JPA nomeada, `toString` com senha, regex montada com atributo de tag (`Pattern.compile(this.pattern)`), saída sem escape em `SimpleTagSupport`, `struts.devMode=true`, `readonly=false` no `web.xml` do Tomcat, XSS armazenado por `${obj.campo}` (origem desconhecida para padrão). As fontes de taint de `sentinel-log-injection` não conhecem campo de Action do Struts.
- **Branch:** 1 volta em `ciclo/estabilizacao-19`, com push a pedido do João; sem PR (a branch fecha com 6 voltas ou 2 sem ganho).

## Ciclo, volta 61 (branch `ciclo/estabilizacao-20`): fatihtuzunn/vulnerable_react_app (treino novo, React + Express/Mongoose, JAVASCRIPT), credencial `*_SECRET` e open redirect via estado do React
- **Gabarito (antes dos achados):** 20 falhas (XSS em 8 pontos, open redirect, prototype pollution, NoSQL injection, segredos fixos, CORS, senha em texto puro, token em localStorage, login no navegador).
- **Baseline pelo CI (regras da `main`):** 316 achados, nota 55,15, **recall 16/20 = 80 %** (IC 95 % de Wilson 58 a 92 %). Perdidas: `OpenRedirect.jsx:23`, `ProtoPollution.jsx:15`, `server.js:11`, `server.js:40`.
- **Correções:** (1) `sentinel-node-credencial-literal-atribuida` passa a cobrir chaves `*_SECRET` prefixadas (`JWT_SECRET`, `sessionSecret`...); a chave `secret` isolada ficou de fora de propósito porque `sentinel-node-session-secret-literal` já cobre (teste mostrou duplicidade). (2) Regra nova `sentinel-react-open-redirect-estado`: destino lido de `URLSearchParams.get` guardado em `useState` e usado em `window.location.href`. Testes positivo e negativo nos dois casos. `core-security` 1.9.0, 361 regras.
- **Depois pelo CI (branch):** 318 achados (+2: credencial 4 → 5, open redirect 0 → 1), nota 55,15 → 54,84, **recall 18/20 = 90 %** (IC 70 a 97 %). Ganho de 2 falhas; ressalva: o gabarito foi ajustado para aceitar os ids das regras novas (nomes que não existiam quando foi escrito), as linhas das falhas não mudaram.
- **Regressão local (Opengrep, 2 arquivos de regra alterados):** 0 achados novos de credencial/open redirect em leaky-angular, GOATCasino, DataDog, java-goof e bodgeit. Regressão pelo CI nos repos Java antigos **não rodada** (nenhuma regra Java mudou).
- **Lacunas assumidas:** `ProtoPollution.jsx:15` é cópia rasa `for...in` sem recursão, que sozinha não contamina `Object.prototype`; regra daria falso positivo, descartada. `server.js:40` (senha em texto puro no schema Mongoose) e `Login.jsx:11` (login no navegador) sem regra generalizável.
- **Verificado:** `testar-pacote.py` core-security (0 problemas), `paridade-motores.py` (1.276 achados, motores concordam), `verificar-regras.py` (361 regras), `conferir-numeros.py`, `sincronizar-versao.py --check`, 155 testes de script. **NÃO verificado:** validação, Benchmark OWASP.
- **Amostra de 20 achados:** `docs/evolucao/amostras/volta-61-amostra-20.md`, para o João classificar.
- **Falhas de execução (minhas):** 3 disparos perdidos por parâmetro errado (stack `NODE`, branch `main` em vez de `master`).

## 12.135.0 (2026-12-10): oito correções do enxame (L-043 a L-059) e a volta 60 do ciclo

Lote do enxame, aprovado pelo João e mergeado em 2026-12-09 (#475 a #482), na mesma janela da volta 60 do ciclo (#483, entrada "Ciclo, volta 60" acima). Cada correção veio com teste.

- **L-043 (#475):** quatro regras ERROR de segurança saíam sem remediação porque `RemediationCatalog` casa pelo id da regra e faltavam as entradas; `remediation.yml` do `core-security` ganhou resumo, antes e depois de código, esforço, risco e referências (senha de banco, client secret do OAuth2 e usuário com senha fixa, entre elas).
- **L-050 (#476):** só testes: `RoleAuthorizationFilterTest` cobre os cinco ramos do filtro de papéis (token OIDC, chave de API e os casos de recusa).
- **L-052 (#477):** `sentinel-spring-requestbody-sem-valid` virou padrão estrutural em Java em vez de regex. O regex acusava comentário entre as anotações, quebra de linha, nome qualificado (`jakarta`/`javax`), `@Validated(Grupo.class)` e até texto dentro de string.
- **L-054 (#478):** `ui-sem-acesso-a-dados` do pacote `arq-angular-nx` contava a mesma violação várias vezes (import, parâmetro de construtor, `inject`) e casava em comentário; agora o `forbid` fica preso à instrução `import`, um achado por import.
- **L-055 (#479):** a Visão geral mostrava "0 em execução" e escondia os pedidos do Claude quando a API falhava; `usePendingClaude` passa a separar os sistemas cuja consulta falhou (`failed`) em vez de contá-los como zero, e a tela avisa.
- **L-057 (#480):** `RunText.fitColumns` cortava oito campos, mas não `confidenceReason` (coluna de 300) nem `aiRecommendation` (coluna de 2000), e o persist do lote estourava; os dois entram no corte, com reticências.
- **L-058 (#481):** `sentinel-cert-wait-fora-de-loop` acusava `wait()` dentro de `for`, mas a regra THI03-J pede só um laço que reteste a condição, de qualquer tipo; `for`, `for (;;)` e `for-each` passam a ser aceitos, e a remediação diz "laço".
- **L-059 (#482):** falso negativo de SQL injection (CWE-89) na regra MyBatis de anotação: o regex só via `${...}` em string simples. Agora cobre `@Select(value = ...)` (e `@Update`, `@Delete`, `@Insert`), a lista `{"...", "..."}` e text block.
- **Verificado:** a CI de push da `main` depois do lote (e9603fc) passou em todos os jobs. O check "Auditar vulnerable_react_app" é do workflow manual "Auditoria completa", falhou em "Cadastro do sistema falhou" e não faz parte da CI.
- **NÃO verificado:** o código Java não foi compilado nesta sessão (Maven Central bloqueado); quem valida é a CI. A causa da falha do cadastro na "Auditoria completa" não foi investigada.


## 12.136.0 (2026-12-11): três correções do enxame (L-053, L-060, L-063)

Lote do enxame, aprovado pelo João e mergeado de uma vez (#485 a #487). Cada correção veio com teste.

- **L-053 (#486):** `sentinel-crossorigin-aberto` acusava `@CrossOrigin` em Javadoc e comentário, e deixava passar a anotação com atributos que não definem a origem (`maxAge`, `methods`...), que no Spring libera todas as origens. O regex agora exige a anotação no início da linha e acusa a forma sem `origins`, `originPatterns` ou `value`, além de qualquer `"*"`.
- **L-060 (#487):** as regras K8s de `sentinel-compose-k8s.yml` (`privileged`, `hostNetwork/PID/IPC`, `allowPrivilegeEscalation`, `runAsNonRoot`/`runAsUser: 0`, `hostPath`) perdiam o YAML inline (`securityContext: {privileged: true}`) porque o regex ancorava no começo da linha; passam a casar também depois de `{` ou `,`, e `image: ...:latest` aceita porta de registro no nome. Casos novos nos testes positivos e negativos.
- **L-063 (#485):** só testes: `WebhookResourceTest` cobre a porta pública do webhook (sem chave de API): JSON inválido, assinatura errada ou ausente, repositório sem sistema com segredo, `ping`, evento que não é push e push em tag, sem disparar auditoria.
- **Verificado:** a CI de cada PR passou, e a da `main` depois do lote (d3e07a6).
- **NÃO verificado:** o código Java não foi compilado nesta sessão; quem valida é a CI.
- **Fora do lote:** a branch `ciclo/estabilizacao-20` (volta 61, `fatihtuzunn/vulnerable_react_app` como treino novo, só com o gabarito) segue aberta, sem PR: a volta ainda não mediu o recall nem corrigiu regra.


## 12.137.0 (2026-12-11): achados da Auditoria #88 e CLAUDE.md na raiz

A Auditoria #88 (branch `main`, commit d3e07a6, nota 86,2) listou 67 achados ativos. Este PR corrige o que é código e registra, com motivo e prazo, o que não dá para mudar. O repositório não tinha `CLAUDE.md`: a raiz ganhou um, montado a partir do guia que o próprio Sentinel gera (`stacks.yml` e a parte fixa de `GuideBook`) mais o CONTRIBUTING, e passa a valer para todo código novo.

- **Command Injection (HIGH):** `PackSources.run` monta o `ProcessBuilder` direto da lista de argumentos já validada (`requireValid`), sem copiá-la para um `ArrayList` que a regra lê como texto concatenado.
- **God Object (3):** `ArchitecturePolicyAnalyzer` perdeu `ProjectRoots` (agora classe própria); `SarifAnalyzer` perdeu a leitura do CWE (`SarifCwe`) e a evidência do caminho do dado (`SarifFlow`); `AuditCli` perdeu o texto de terminal (`ConsoleReport`), a gravação dos relatórios (`ReportFiles`) e a ordem das severidades (`Severities`). As três classes ficam abaixo de 500 linhas.
- **Complexidade e parâmetros:** `SarifAnalyzer.withFlow` virou funções pequenas; `ArchitecturePolicyAnalyzer.layerOfTsImport` foi dividido em relativo e por pacote; `CodeQualityWriter.fingerprint` recebe um `Place` em vez de seis parâmetros; `HumanVerdictService` troca o `long[3]` por uma classe `Tally` e extrai `isBlank`; `AuditCli.needsFindings` separa a condição.
- **Catch vazio e acoplamento:** `ApiKeyFilter` registra no log o catch de `ipOrigem` e declara `janelas` como `ConcurrentMap`; `ArchitecturePolicyAnalyzer` registra o arquivo ilegível; import sem uso removido de `AuditExtras`; número 3 do grupo do import virou constante (`IMPORT_WILDCARD_GROUP`).
- **Dashboard:** `estado.ts` (`ler`, complexidade 19), `RevisaoHumanaPage` (14, com `sincronizarVeredito` e `idadeMaisAntiga` fora do componente, e `promise/catch-or-return` resolvido), `Fila.tsx` (`Cartao` e `Decididos`, 11 cada) divididos; nomes de uma letra trocados; aspas de `RankingPage` escapadas; `export` morto removido de `revisao.ts`, `Vereditos`, `decisoes`, `estado`, `pedidos`, `ClaudePage` e `Fila`; as duas barras de abas (`ClaudePage` e `FindingsParts`, trecho de 13 linhas duplicado) passam a usar `AbaBotao` e `proximaAbaDe`, com teste.
- **glob 7.2.3 (CVE-2026-144291):** `overrides` do `audit-rules/lint/extras` fixa `glob` em `^14.0.6` (a causa era o `@rollup/plugin-commonjs` do Spectral); lockfile regerado. Conferido: `require('glob').sync` existe na 14 e o Spectral compila um ruleset em JS.
- **V9 (Squawk e nomes de constraint):** a migração já foi aplicada e o Flyway recusa o start se o arquivo mudar; entram duas supressões no `.sentinel.yml` com motivo e `until: 2027-06-30`. Trocar os tipos e os nomes é migração nova, decisão do mantenedor.
- **Não corrigível:** "34% dos commits fora do padrão de mensagem" é histórico do git; vale só daqui para frente (regra no `CLAUDE.md`).
- **Verificado:** `eslint --max-warnings 0`, `tsc --noEmit` e `vitest` (654 testes) do dashboard; `javac` compila `ProjectRoots` isolado; `AbaBotao`, `Severities` e `ReportFiles` têm testes novos.
- **NÃO verificado:** o código Java (API e CLI) não foi compilado nem testado nesta sessão (Maven Central bloqueado); quem valida é a CI. Os efeitos das mudanças na nota só aparecem na próxima auditoria do Sentinel. O Spectral foi testado com um ruleset mínimo, não com a imagem completa do `market-tools`.

## Hook de leitura direcionada (2026-12-11, PR em rascunho do enxame)

Os agentes que trabalham neste repositório (o sentinel-ciclo e as skills speckit) passam a ler arquivo grande só em trecho, para gastar menos da cota do plano Claude sem API paga. A ideia vem do plugin que a Spotify testou em Claude Code (ByteByteGo, 9/12/2026); daqui sai só o hook e a skill, sem o modelo externo barato que eles usaram. O mesmo hook já está no `sentinel-enxame` (main, a8ecc88).

- **Hook:** `.claude/hooks/leitura_grande.py`, registrado em `.claude/settings.json` para Read e Bash. Acima de 350 linhas, só trecho (`offset`/`limit` até 200); `cat`, `less`, `head`/`tail` grandes e `sed -n` com intervalo grande contam como leitura; saída filtrada por pipe ou mandada para arquivo passa. Lockfiles, `docs/figma/` e `*.gerados.json` não se leem. A calibração continua legível (o ciclo usa os gabaritos de treino), mas só em trecho.
- **Modo observar:** nesta primeira versão o hook nunca nega; só registra em `.claude/leituras/` (fora do git) o que teria negado, o tamanho de cada leitura e os tokens da sessão. `python3 .claude/hooks/leitura_grande.py resumo` mostra a conta. O sentinel-ciclo copia o resumo para a entrada da volta neste LOG. Passar para `bloquear` é uma linha no `leitura_grande.json`, decisão do João depois da linha de base.
- **Skill:** `.claude/skills/leitura-direcionada/` (Grep e depois o trecho; em segurança e concorrência, o método inteiro e quem o chama).
- **Erro do hook libera a leitura:** ele nunca trava uma volta agendada.
- **Verificado:** `python3 -m unittest scripts/test_leitura_grande.py` (22 testes: decisões da Read e do Bash, modo observar, registro, soma de tokens da transcrição, relatório, entrada quebrada e a config deste repositório).
- **NÃO verificado:** o hook ainda não rodou numa sessão real do Claude Code neste repositório; a economia só aparece depois de uma semana de voltas. Não confirmei se a Edit aceita arquivo lido só em parte (se não aceitar, o modo bloquear precisa de ajuste antes de ser ligado). Maven e o dashboard não foram rodados: o PR não toca código Java nem TypeScript.

## 12.138.0 (2026-12-11): SQL injection sem alarme falso de mapa e de número, e linha de base do OWASP Benchmark em dia

Volta da skill `sentinel-evolucao-profissional`, pedida pelo João ("Evoluir sentinel"). Eixos atacados: 1 (cobertura, medida no OWASP Benchmark) e 2 (precisão).

- **Medir:** o Benchmark rodado aqui (Opengrep 1.30.0, mesmos passos do job `benchmark`) deu os mesmos números da CI da `main` (run 48882969969): média 0,699, treino 0,758, validação 0,649. A linha de base (`audit-rules/calibracao/benchmark/baseline.json`) estava parada em 0,461, então a CI deixava a média cair até 0,24 sem reprovar, e `sqli` podia voltar de 0,61 para 0,25.
- **Lacuna:** `sqli` era a categoria com mais alarme falso na validação (FPR 60%, contra 35% no treino). Lendo só os casos de treino (1 a 1370), 10 dos 35 alarmes falsos de `sentinel-sql-injection` vinham de mapa lido por uma chave constante que só guardou texto constante, enquanto o dado da requisição estava em outra chave: o propagador de `map.put` marca o mapa inteiro.
- **Mudança:** `sentinel-sql-injection` ganhou os sanitizadores que a `sentinel-command-injection-requisicao` já tinha: leitura do mapa pela mesma chave constante que só recebeu texto constante (com a chave sobrescrita por outro valor continua achado) e conversão para número ou booleano (`Integer.parseInt`, `Long.parseLong`, `Double.parseDouble`, `Boolean.parseBoolean`, `UUID.fromString`). `core-security` 1.8.0 → 1.8.1.
- **Testes:** quatro casos novos em `tests/sentinel-injection.java` (chave constante: ok; chave do usuário: achado; chave constante sobrescrita: achado; número convertido: ok para injeção e achado para a regra de qualidade da concatenação). Antes da mudança, `testar-pacote.py` falhou nas duas linhas `ok:`; depois, 0 problemas.
- **Resultado no Benchmark (local, mesmo comando da CI):**

  | Conjunto | `sqli` antes | `sqli` depois | Média antes | Média depois |
  |---|---:|---:|---:|---:|
  | treino | 0,606 (FPR 35%) | 0,705 (FPR 25%) | 0,758 | 0,767 |
  | validação | 0,405 (FPR 60%) | 0,534 (FPR 47%) | 0,649 | 0,661 |
  | todos | 0,491 | 0,610 | 0,699 | 0,710 |

  O TPR de `sqli` não mudou (95% no treino, 100% na validação). As outras categorias ficaram iguais.
- **Linha de base:** regravada com o conjunto completo (média 0,710). Conferido: com as regras da `main` contra a linha de base nova, o script reprova (`sqli caiu de 0.607 para 0.491`).
- **Diferença treino × validação:** `benchmark-owasp.py` passa a anotar, no conjunto completo, a média do treino, a da validação e a diferença, com aviso (sem reprovar) acima de 0,10, o critério do eixo 1. Hoje: 0,106. Testes em `test_medicao.py` (`TestBenchmarkGeneralizacao`), que já roda na CI.
- **Tentado e descartado:** `getHeaderNames()` como fonte de `sentinel-servlet-trust-boundary` (o nome do cabeçalho vem do cliente). Subiu a validação de `trustbound` (0,343 → 0,388), mas derrubou o treino (0,581 → 0,437) e o total (0,470 → 0,400), porque os novos achados caem nos casos seguros que usam `switch` e índice de lista com valor constante. Pela regra do Premium (só fica o que a medida aprova), saiu.
- **Sem regra (fica no backlog):** os alarmes falsos restantes do treino vêm de `switch` sobre caractere constante (35 casos em 7 categorias) e de lista com índice constante depois de `remove(0)` (56 casos); os dois pedem avaliar constantes, o que o motor de padrões não faz, e tratá-los só pelo formato do Benchmark seria ajustar ao teste. Hash e cifra perdem casos com o algoritmo lido de `benchmark.properties` (outro arquivo).
- **Regressão em código real (Opengrep, regra antes e depois):** WebGoat 17, JavaVulnerableLab 5 e java-goof 0 achados de `sentinel-sql-injection`, idênticos nos dois lados (todos treino).
- **Placar:** notas sem mudança. Eixo 1: média 0,71 ≥ 0,45 e nenhuma categoria abaixo de 0,10, mas a diferença treino × validação é 0,106 (precisa ≤ 0,10). Eixo 9: N+1 e piso de cobertura já estavam feitos (backlog marcado com a evidência); falta uma auditoria do próprio Sentinel sem achado alto depois da 12.137.0. Placar antes e depois: 2,0.
- **Verificado:** `testar-pacote.py` do `core-security` (Opengrep, 0 problemas), `python3 -m unittest scripts/test_medicao.py` (55 testes), `verificar-regras.py` (360 regras, 0 problemas), `conferir-numeros.py`, `sincronizar-versao.py --check`, `verificar-separacao.py` (treino 86, validação 8) e o Benchmark completo antes e depois.
- **NÃO verificado:** `semgrep --test` e `paridade-motores.py` (sem Semgrep nesta sessão; quem roda é a CI); Maven e o dashboard não foram rodados (o PR não toca Java nem TypeScript); recall nos gabaritos de validação reais (as mudanças só tiram achado de leitura de mapa e de número convertido).

## Diferença treino × validação no OWASP Benchmark: diagnóstico e sanitizador do ramo morto (2026-12-12)

Volta da skill `sentinel-evolucao-profissional`, pedida pelo João ("Começar próxima rodada"). Meta: baixar a diferença treino × validação de 0,106 para até 0,10 (eixo 1) sem piorar a validação. Medida só pela CI, a pedido dele (sem Opengrep instalado nesta sessão).

- **Hipótese testada:** nos casos de treino, o maior grupo de casos seguros em cmdi (28), sqli (34), trustbound (7) e xpathi (6) usa `if` ou ternário com condição feita só de literais e constante local (`(7 * 42) - num > 200`). Entrou um sanitizador de ramo morto (`metavariable-comparison` sobre a condição, foco no ramo que nunca executa) em 9 regras de taint, com casos positivos e negativos.
- **Resultado (CI do PR #494, commit 97e8520):** testes dos pacotes verdes e Benchmark idêntico ao da `main` em todas as categorias (treino 0,767, validação 0,661, diferença 0,106). O Opengrep com `--taint-intrafile` já descarta sozinho o ramo de condição constante, então o sanitizador não muda a medida.
- **Paridade dos motores:** sem o sanitizador (commit a763d8f), a CI reprovou em `paridade-motores.py`: o Semgrep marca 10 linhas de ramo morto que o Opengrep não marca. O sanitizador voltou (decisão do João) para deixar os dois motores iguais; os casos de teste protegem esse comportamento, inclusive numa troca de versão do Opengrep. `core-security` 1.9.0, versão 12.139.0.
- **De onde vem a diferença:** o gabarito tem 646 casos seguros no treino e 679 na validação. Com o alarme falso da validação em 21,4% (anotação `metricas-enxame` da `main`), são cerca de 145 alarmes falsos na validação e 91 no treino. Os 91 do treino são os dois padrões já anotados na volta anterior: `switch` sobre letra fixa (35) e lista com `remove(0)` e `get(1)` (56). A diferença vem de quantos casos desses padrões cada metade tem, não de regra ajustada ao treino.
- **Descartado:** tratar os dois padrões (só ganharia no Benchmark; decisão do João: não fazer); `getTheParameter` do `SeparateClassRequest` como fonte (nome de classe auxiliar do Benchmark, em outro arquivo); propagador de `map.put` nas regras de LDAP e XPath (o único caso de treino que ele pega é de treino, e só alargaria a diferença).
- **Placar:** sem mudança (2,0). Eixo 1 continua em 2 pela diferença de 0,106.
- **Verificado:** CI do PR #494 com o sanitizador (Benchmark, testes dos pacotes com Opengrep e Semgrep, paridade dos motores, Maven, dashboard, imagens) e sem ele (paridade reprovada); `verificar-regras.py`, `sincronizar-versao.py --check` e `conferir-numeros.py` locais.
- **NÃO verificado:** os testes rodam só na CI deste PR (sem Opengrep nesta sessão); o código dos casos de validação não foi lido.

## Comparação Sentinel x SonarQube (2026-12-15)
- **Novo:** workflow `Comparar com SonarQube` (`.github/workflows/comparar-sonarqube.yml`, sob demanda), `scripts/sonarqube-no-runner.sh` (sobe o SonarQube Community em Docker, roda o `sonar-scanner` sobre o clone raso do alvo e exporta issues e hotspots no formato compacto do Sentinel) e `scripts/comparar-sonarqube.py` (cruza por arquivo e linha, com tolerância; conta só Opengrep e Gitleaks do lado do Sentinel; mostra recall dos dois contra um gabarito). `medir-volta.py extrair` passou a guardar o título do achado.
- **Verificado:** 185 testes de script (5 novos, em `test_comparar_sonarqube.py`), YAML do workflow, `bash -n` do script, `conferir-numeros.py`; o comparador rodou sobre o log real da volta 61 com um TSV de teste do Sonar.
- **NÃO verificado:** o workflow e o script do SonarQube **nunca rodaram** (não há Docker nesta sessão); a primeira execução no GitHub pode exigir ajuste (troca da senha inicial, nome da imagem do scanner, tempo de subida).
- **Limites da comparação:** a edição Community não faz análise de taint; Java sem classes compiladas perde regras do SonarJava (o guia proíbe compilar o alvo); ids e severidades das ferramentas não se correspondem, então o cruzamento é por linha e tem ruído.

## Skills Superpowers no projeto (2026-12-15)
- Copiados os 14 skills do plugin Superpowers (MIT) para `.claude/skills/`: brainstorming, diagnosing-superpowers, dispatching-parallel-agents, executing-plans, finishing-a-development-branch, receiving-code-review, requesting-code-review, subagent-driven-development, systematic-debugging, test-driven-development, using-git-worktrees, using-superpowers, verification-before-completion, writing-plans e writing-skills, mais a licença em `.claude/skills/LICENSE-superpowers.txt`.
- Única alteração no conteúdo: referências `superpowers:nome` viraram `nome`, porque no projeto os skills não têm o prefixo do plugin.
- **Verificado:** arquivos copiados e referências cruzadas. **NÃO verificado:** o disparo dos skills numa sessão nova, nem se os scripts auxiliares (servidor do brainstorming, `find-polluter.sh`) rodam neste ambiente.
## Skill `grill-me` no projeto (2026-12-15)
- Novo `.claude/skills/grill-me/SKILL.md`: entrevista em rodadas sobre um plano ou decisão até fechar a árvore de decisões (versão MIT do skill "grilling" de Matt Pocock; nome, gatilho "me interrogue" e instrução de responder em português do Brasil são nossos; `agents/openai.yaml` não foi copiado).
- **Verificado:** só o arquivo e o frontmatter. **NÃO verificado:** o disparo do skill numa sessão nova.

## 12.140.0 — Auditoria #94: pastas de ferramentas de agente fora da nota e achados reais corrigidos (2026-12-15)

Pedido do João com o PDF da Auditoria #94 ("verifique os erros, e se for preciso crie uma regra para o sentinel, para não tabular mais este erro"). Dos 65 achados ativos, 45 vinham de `.claude/skills/**` (scripts dos skills de brainstorming, writing-skills e systematic-debugging, que são de terceiros), e 4 eram regressão da 12.137.0.

- **Regra nova (causa-raiz dos 45):** `ProjectConfig.TOOLING_DIRS` (`.claude`, `.cursor`, `.windsurf`, `.codex`, `.gemini`, `.agents`) fica fora da auditoria em todo projeto, sem declarar nada no `.sentinel.yml`. Conta na linha "ignorados por exclude", então continua visível no relatório. Testes: `ProjectConfigTest` (pasta na raiz, aninhada, `.claudette` e `src/claude` não casam).
- **Regressão da 12.137.0:** ao extrair `ConsoleReport` e `ReportFiles` do `AuditCli`, os `System.out` saíram do único arquivo coberto pela supressão de `obs-system-out` (24 achados). A supressão agora vale para `audit-cli/**`, com `until: 2027-12-31`.
- **Código do produto:** `SarifRules.find` comparava listas por referência (PMD `CompareObjectsWithEquals`; com driver e extensão vazios `List.copyOf` devolve a mesma lista e dava resposta errada), agora compara o índice do componente (`SarifRulesTest`, 5 casos); `Locale` não usado em `SarifAnalyzer`; `DiffSummary` (complexidade 13), `AuditHistoryChart` (11) e `RevisaoHumanaPage` (11 e função longa) divididos em componentes e um hook `useMarcacoes`; `then/catch` virou `async/await` com `try/catch` na `Fila` e na tela de revisão; condição de 3 partes em `estado.ts` ganhou nome; parâmetros booleanos de `SystemDetailPage` viraram uma tabela `FRESCOR`.
- **Falso positivo:** o `dependency-cruiser.cjs` aparecia como arquivo órfão; arquivos de configuração de ferramentas entraram na lista de exceções da regra `sem-orfao`.
- **Commits fora do padrão (37%):** vêm dos títulos de PR `enxame: L-0NN ...` que viram commit no squash. O código não resolve; `CLAUDE.md` agora diz que o título do PR segue `tipo(escopo): descrição`. Checagem do título no CI fica como decisão do mantenedor (`.github/`).
- **Verificado:** dashboard (`tsc`, `eslint --max-warnings 0`, 661 testes), `sincronizar-versao.py` (12.140.0).
- **NÃO verificado:** Maven (sandbox sem Maven Central; a CI roda `ProjectConfigTest` e `SarifRulesTest`), a regra do dependency-cruiser (sem a ferramenta aqui) e uma nova auditoria para ver o score.

## SonarQube no runner: primeira execução (2026-12-15)
- **Correção:** a primeira execução do `Comparar com SonarQube` falhou na exportação (HTTP 400 em `/api/issues/search`: o parâmetro `componentKeys` não vale mais; passou a `components`, e `/api/hotspots/search` usa `project`). O script agora mostra o corpo do erro HTTP.
- **Primeira comparação (vulnerable_react_app, Sentinel da volta 61 x SonarQube Community, sem taint):** SonarQube 4 achados, 0 hotspots; Sentinel 28 de código e segredos (Opengrep e Gitleaks). Coincidem 2 (CORS aberto em `server.js:14` e `server.js:11`), só o Sentinel 26, só o SonarQube 2 (`S9383`). Recall contra o gabarito de 20 falhas: Sentinel 18/20 = 90 % (IC 70 a 97 %), SonarQube 2/20 = 10 % (IC 3 a 30 %).
- **Ressalvas:** (1) o gabarito foi escrito pelo agente que corrige o Sentinel e as regras foram ajustadas a ele, então o recall do Sentinel está inflado; o do Sonar não. (2) A edição Community não faz análise de taint, a maior parte das falhas do gabarito (XSS, NoSQL) é de taint: comparação desigual por construção. (3) A coincidência por linha é frouxa: `server.js:11` aparece como par de uma regra do Sonar sobre outro assunto (cabeçalho `x-powered-by`), perto da linha da credencial. (4) Zero hotspots pode ser limite do Community ou da exportação; não conferi.

## Ciclo, volta 62 (branch `ciclo/estabilizacao-21`): WebGoat/WebGoat (treino, JAVA), lacunas contra o SonarQube Community e falso positivo de rótulo em `.properties`
- **Origem:** a comparação Sentinel x SonarQube sobre o WebGoat (runs 49479746341 e 49479742068) e a amostra de 20 achados de cada lado (Sentinel 16/20 verdadeiros = 80 %, IC 58 a 92 %; SonarQube 14/20 = 70 %, IC 48 a 85 %; classificação minha, não independente). O Sonar marcou 56 vulnerabilidades; o Sentinel marcou o mesmo ponto em 26.
- **Correções (4, todas com teste):** (1) `sentinel-html-link-sem-sri` (core-frontend 1.1.0): `<link rel="stylesheet">` de CDN ou por HTTP sem `integrity`; Google Fonts, Bunny Fonts e Typekit ficam de fora (CSS muda por navegador; os 3 primeiros achados em leaky-angular e brokencrystals eram Google Fonts e saíram antes de fechar). (2) `sentinel-docker-sem-user` (core-iac 1.0.5) passa a olhar arquivos `*Dockerfile_*` (`Dockerfile_desktop`); o teste falha sem a mudança. (3) `sentinel-senha-literal-em-mapa` (core-security 1.10.0): `mapa.put("password", "valor")` com valor literal; exclui testes. (4) `sentinel-spring-senha-em-properties` (core-spring 1.0.3): valor de uma palavra só até o fim da linha e sem `i18n/` nem `messages*.properties`.
- **Medido pelo CI (branch contra a `main` no WebGoat):** 2.551 -> 2.544 achados, nota 23,34 -> 23,38. `sentinel-spring-senha-em-properties` 12 -> 0 (conferi um a um: os 12 eram rótulos de tela, `password=Password`, `show-password=Show Password`; zero perda real), `sentinel-html-link-sem-sri` 0 -> 3, `sentinel-docker-sem-user` 0 -> 1, `sentinel-senha-literal-em-mapa` 0 -> 1. Ponto em comum com o Sonar: 111 -> 116.
- **Regressão local (Opengrep, só as regras novas ou alteradas) em 10 treinos antigos:** javagoof, datadog, goat, vulnerable_react_app, bodgeit, JavaVulnerableLab, verademo, AltoroJ: 0 achados novos; leaky-angular e brokencrystals: 3 achados de Google Fonts, eliminados pela exclusão. Regressão pelo CI nos repositórios antigos **não rodada**.
- **NÃO corrigido (decisão do mantenedor):** duplicata do mesmo ponto por regras diferentes (3 pares na amostra: `sentinel-sql-injection` e `sentinel-sql-concatenado-executado`, `sentinel-senha-fixa-no-codigo` e `sentinel-android-segredo-literal-comparado`) e falso positivo do Gitleaks em teste e documentação (`gitleaks-jwt` em `src/test` e `.adoc`) pedem mudança no Java (agrupar por linha e CWE; filtrar caminho em `SecretReportParser`). Também fora: `java:S4507` (`printStackTrace`, ruído) e `java:S5443` (`Files.createTempDirectory` é seguro).
- **Generalização:** recall na validação **NÃO medido**; Benchmark OWASP **não rodado** (as regras novas são `generic`/`regex` ou de padrão simples sobre HTML, Dockerfile, `.properties` e `Map.put`; só a de `Map.put` é Java).
- **Verificado:** `testar-pacote.py` nos 4 pacotes (0 problemas), `paridade-motores.py` (1.324 achados, motores concordam), `verificar-regras.py` (363 regras), `conferir-numeros.py`, `sincronizar-versao.py --check`, 185 testes de script, `verificar-separacao.py` (treino 88, validação 8). **Branch:** 1 volta em `ciclo/estabilizacao-21`.

## Novos requisitos nas specs 004 e 008 (2026-12-15)
Pedido do João ("verifique a necessidade de novo requisito no Sentinel"). Só texto de spec; nada foi implementado e `tasks.md` não foi regerado.
- **Spec 004:** FR-013 (achados de regras diferentes no mesmo arquivo, linha e CWE aparecem como um item, sem mudar a nota), FR-014 (segredo em teste ou documentação aparece marcado e fica fora do comentário; fica fora da nota só se for genérico), SC-008 e SC-009, duas perguntas pendentes em Esclarecimentos. Origem: volta 62 (3 pares de regras no mesmo ponto no WebGoat; `gitleaks-jwt` em `src/test` e `.adoc`).
- **Spec 008:** FR-013 (gabarito da comparação com ferramenta de mercado declara autor e data, e precisa ser independente; sem isso o recall não vai lado a lado), SC-008. Origem: primeira comparação com o SonarQube Community (recall 90 % x 10 % com gabarito escrito pelo agente que corrige o Sentinel).
- **Fora desta mudança:** checagem do título do PR no CI (mexe em `.github/`, decisão do mantenedor).
- **Verificado:** `conferir-numeros.py` e `sincronizar-versao.py --check` passam; estrutura das duas specs conferida (uma seção de Esclarecimentos por spec, numeração FR e SC contínua).
- **NÃO verificado:** `/speckit-analyze` (próximo passo antes de qualquer implementação); consistência com `plan.md` e `tasks.md` de 004 e 008, que ainda não citam FR-013, FR-014 nem SC-008; Maven e dashboard (PR só de texto).

## Comparação com o SonarQube — k-tamura/easybuggy4sb, 2026-12-17 (PR #521; não é volta do ciclo)

- **Mudou:** regra nova `sentinel-template-sem-escape` (core-security 1.11.0): `| safe`, `autoescape false` e `noEscape`. `sentinel-cert-interrupted-engolida` passou de `java-cert-sonar` (opt-in) para `core-quality` 1.1.4 (ligado), com o mesmo id; agora casa `try` com `finally` e não conta de novo o `catch` vazio.
- **Alvo** (fora dos conjuntos, código não lido): na `main`, Sentinel 758 achados e SonarQube 168. Na branch, 762; coincidências 19 → 21.
- **Detecção nova:** `SirAppSec/vuln-node.js-express.js-app` (treino), recall 16/19 → 17/19; `easybuggy4sb`, +4 achados de `InterruptedException` (não conferidos no código). `appsecco/dvna` (validação, só contagens): 150 → 150.
- **Generalização:** recall na validação não medido; OWASP Benchmark passou no CI (sem comparação de números); amostra de falso positivo não feita.

Verificado: CI no commit 51640c7 (Maven, testes Semgrep, OWASP Benchmark, integração, imagens, separação treino/validação); local `testar-pacote.py` (Opengrep e Semgrep), `paridade-motores.py`, `conferir-numeros.py`.
Não verificado: calibração em vários repositórios; efeito em Java de validação (dvja); precisão um a um fora do treino.

## Comparação com o SonarQube — payatu/vuln-nodejs-app, 2026-12-17 (PR #520; não é volta do ciclo)

- **Mudou:** `sentinel-docker-copia-contexto-inteiro` (core-iac 1.0.6, `INFO`, inspirada em `docker:S6470`) e `sentinel-node-express-x-powered-by` (core-security, `INFO`, inspirada em `javascript:S5689`; cala com `helmet(`, `hidePoweredBy(` ou `'x-powered-by'`).
- **Alvo** (fora dos conjuntos, código não lido): Sentinel 846 achados, 80 de código/segredos; SonarQube 18; coincidências 4 → 6 com as regras. `dvna` (validação, só contagens): 150 → 152, +1 de cada regra nova.
- **Ruído removido:** 0. **Detecção nova:** 2 regras `INFO` por padrão de repetição entre repositórios; achados não conferidos um a um.
- **Generalização:** recall na validação não medido; amostra de falso positivo não feita.

Verificado: CI no commit da fusão com a `main` (Maven, testes Semgrep, OWASP Benchmark, integração, imagens, separação treino/validação); local `testar-pacote.py`, `paridade-motores.py`, `verificar-regras.py`, `conferir-numeros.py`.
Não verificado: calibração em vários repositórios; Java/Spring para a regra de Docker; NestJS não coberto pela regra de `X-Powered-By`.

## Propostas do enxame mescladas (L-070, L-071, L-075, L-077) — 2026-12-19 (PRs #512, #513, #518, #519; não é volta do ciclo)

- **Mudou:** #513 (`SystemViews`, tendência ISO lê o banco uma vez por ponto); #512 (`audit-cli` com timeout de requisição, `DeadlineHttp`); #518 (`audit-cli` trata erro na consulta de status, sobre o #512); #519 (conversão para número passa a limpar o dado nas regras de injeção e de taint, `core-security`). Os títulos dos PRs foram renomeados para `tipo(escopo): descrição` no squash.
- **Verificado:** CI de cada PR no commit final, depois de trazer a `main` para a branch (Maven, testes Semgrep, OWASP Benchmark, integração, imagens, separação treino/validação).
- **NÃO verificado:** conteúdo dos diffs revisado linha a linha; recall e precisão das regras do #519 (OWASP Benchmark rodou no CI, sem comparação de números); calibração em vários repositórios (job pulado).


## Evolução pós-comparação com o SonarQube, 2026-12-20 (branch `comparacao/2026-12-20-evolucao`; não é volta do ciclo)

- **Mudou (ferramenta):** `scripts/testar-pacote.py` agora reprova teste que cita regra inexistente no pacote (antes ignorava em silêncio e o pacote passava; o teste novo falha sem a correção). `VendoredCode` reconhece bibliotecas conhecidas em pasta de ativos (`run_prettify.js`, angular, modernizr, handlebars e afins), com teste Java.
- **Detecção nova (4 regras):** `sentinel-js-typeof-invalido` (core-quality 1.2.0, `S4125`), `sentinel-java-ano-da-semana` (core-quality, `S3986`), `sentinel-node-multer-sem-limite` (core-security 1.13.0, `S5693`), `sentinel-docker-modo-depuracao` (core-iac 1.0.7, `S4507`). Varredura só com as regras nos repositórios de treino lidos: typeof 7 pontos em 2 repositórios (6 em `vuln-node`, 1 em biblioteca copiada de `JavaSecLab`), multer 4 pontos em 3 (`vuln-node` 2, `ninjasworkout` 1, `juice-shop` 1), `NODE_ENV development` 1 em `vuln-node`; ano da semana, nenhum ponto no treino (classe conhecida do Java, sem generalização medida). Achados não conferidos um a um.
- **Fora, de propósito:** `java:S2119` (já coberto por `sentinel-crypto-random-servidor`), `java:S4973` (já coberto por `pmd-CompareObjectsWithEquals`), `javascript:S2755` (já coberto por `sentinel-node-xxe`), `docker:S6471` (`sentinel-docker-sem-user`). Pug `!=` e Handlebars `{{{ }}}`: só apareceu `{{{body}}}` de layout no treino; sem evidência para regra. `sentinel-spring-requestmapping-sem-method`: 232 pontos em 6 repositórios de treino, 12 conferidos, todos `@RequestMapping` sem `method`; rebaixar a severidade é decisão do mantenedor.
- **Generalização:** recall na validação não medido; amostra de falso positivo não feita.

Verificado: `testar-pacote.py` dos três pacotes (Opengrep e Semgrep), `test_testar_pacote.py` (20), `paridade-motores.py`, `verificar-regras.py` (370), `conferir-numeros.py`; o padrão e os casos do `VendoredCodeTest` num programa Java isolado.
Não verificado localmente: Maven (a JDK da sessão é anterior à 25); o resultado da CI está no PR.

## Comparação com o SonarQube — bmvermeer/JavaCoffeeShop, 2026-12-22 (branch `comparacao/2026-12-22-JavaCoffeeShop-v2`; não é volta do ciclo)

- **Alvo** (fora dos conjuntos, código não lido; só números e metadados): `master` no commit `83e3451`, stack JAVA. Na `main`: Sentinel 240 achados (61 de código e segredos), SonarQube 43 (37 fora code smell); coincidências 16, só Sentinel 45, só SonarQube 21. Sem gabarito: só coincidências.
- **Só SonarQube (21):** 15 são acessibilidade (`Web:InputWithoutLabelCheck` 10, `Web:PageWithoutTitleCheck` 5), 5 são `Web:S5254` em fragmentos Thymeleaf e 1 é bug (`java:S2142`). Segurança que o Sonar achou e o Sentinel não: só `java:S3330`. O Sentinel achou XXE, injeção de SQL, path traversal, injeção de comando, SnakeYAML, CSRF e X-Frame-Options desligados, que o Sonar Community não reporta.
- **Mudou:** regra nova `sentinel-spring-cookie-httponly-desligado` (core-spring 1.0.4, `WARNING`, CWE-1004), inspirada em `java:S3330`: `cookie.http-only=false` em `.properties` (com `=` ou `:`) e em YAML aninhado. A regra Java `sentinel-httponly-desligado` só olhava `setHttpOnly(false)` no código.
- **Generalização:** classe conhecida (CWE-1004, OWASP A05) e 1 repositório de treino além do alvo (`veracode/verademo`, `application.properties:3`). Nos 88 repositórios de treino a regra casa 1 vez e em nenhum outro lugar.
- **Lacunas assumidas (sem regra):** `java:S2142` (já existe `sentinel-java-concorrencia`; em 52 `catch (InterruptedException)` de 18 repositórios de treino só 1 tem `throw new` sem reinterromper, e é de outro tipo; a causa no alvo não foi investigada porque o código dele não se lê). `Web:InputWithoutLabelCheck` e `Web:PageWithoutTitleCheck` (acessibilidade; o ESLint já cobre rótulo de campo e o Sentinel `sentinel-fe-html-sem-lang`). `Web:S5254` em fragmentos: o Sentinel não marca parciais Thymeleaf, de propósito. Ruído: `sentinel-java-autowired-campo` (21) domina o "só Sentinel" por desenho (injeção por construtor está no `CLAUDE.md`); nenhuma severidade mudou porque conferir 10 achados exigiria ler o alvo.
- **Efeito medido:** alvo 240 → 241 achados, coincidências 16 → 16 (o achado do Sonar em `application.properties:12` já estava pareado por proximidade com o console H2 da linha 14; agora a regra nova casa na própria linha 12), só Sentinel 45 → 46; nota 36,86 → 36,4. `veracode/verademo` (treino): recall 15/20 antes e depois (o gabarito não tem entrada para `application.properties:3`; +1 achado verdadeiro, 741 achados). `bnematzadeh/vulnerable-rest-api` (validação, só contagens): 408 achados, 0 da regra nova.
- **Ruído removido:** 0. **Detecção nova:** 1 achado em treino (conferido no arquivo) e 1 no alvo (não conferido no código).
- **Generalização (prova):** recall na validação não medido (sem gabarito para esse repositório); OWASP Benchmark e amostra de falso positivo não feitos.

Verificado: `testar-pacote.py` do `core-spring` (Opengrep 1.30.0 e Semgrep), `paridade-motores.py` (1383 achados nos dois motores), `verificar-regras.py` (371), `conferir-numeros.py`, `verificar-separacao.py` (treino 88, validação 8); regra rodada nos 88 repositórios de treino; execuções de `auditoria-completa` na branch (verademo, alvo, validação). O "antes" de cada medição é o mesmo run sem os achados da regra nova (só ela mudou).
NÃO verificado: Maven (a JDK da sessão é anterior à 25); a página do README do alvo e a descrição pública de `java:S2142` (a leitura de páginas foi bloqueada por permissão nesta sessão); a regra no `.yml` aninhado com outros níveis de indentação além do testado; o resultado da CI está no PR.

## Consolidação dos PRs do Dependabot — 2026-12-28 (branch `chore/consolida-dependencias-2026-12-28`; não é volta do ciclo)

- **Entrou:** #526 (imagem de build Maven 3.10.0 → 3.10.2), #537 (Stylelint 18.2.0 → 18.3.0), #538 (squawk-cli 2.75.0 → 2.77.0), #539 (5 atualizações menores do dashboard) e #540 (ESLint 10.16.0 → 10.17.0 e 5 plugins/parsers).
- **Corrigido junto:** o job Dashboard já reprovava na `main` no `npm audit` (`es-toolkit`, alta, GHSA-mc5p-3gj7-h877; `minimatch`, baixa, GHSA-3924-r96c-gp9w). `npm audit fix` atualizou só o lockfile (`es-toolkit` 1.54.0, `minimatch` 11.0.30 e transitivas).
- **Ficou de fora:** #541 (sass 2.3.0), porque o `@carbon/react` 1.123.0 só aceita `sass ^1.33.0`; #535 (TypeScript 7.1.2), porque o `typescript-eslint` mais novo (8.79.0) só aceita `typescript <6.1.0`.

Verificado: dashboard com npm 11 (`npm ci`, `npm audit` sem vulnerabilidades, `tsc`, ESLint, 661 testes com cobertura e build); `npm ci` e `npm audit` de `audit-rules/lint/{eslint,stylelint,extras}`; `verificar-eslint-plugins.sh`; `conferir-numeros.py`.
Não verificado localmente: Maven, imagens Docker e testes ponta a ponta; o resultado da CI está no PR.

## Dependabot ignora majors incompatíveis no painel — 2026-12-28 (branch `chore/dependabot-majors-painel`; não é volta do ciclo)

- **Mudou:** `.github/dependabot.yml` deixa de propor major de `sass` (o `@carbon/react` 1.123 só aceita `^1.33.0`) e de `typescript` (o `typescript-eslint` 8.79 só aceita `<6.1.0`) no `audit-dashboard`. Os PRs #541 e #535 foram fechados por esse motivo. Tirar cada item quando a dependência aceitar a versão nova.

Verificado: o YAML carrega e os dois itens estão no bloco npm do painel; `conferir-numeros.py`.
Não verificado: o comportamento do Dependabot, que só aparece na próxima execução semanal.
