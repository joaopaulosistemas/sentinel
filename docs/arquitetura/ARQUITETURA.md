# Arquitetura do Sentinel Audit Tool

Mapa de todos os módulos, pacotes e classes, do desenho macro (quem fala com quem) ao micro (o que cada classe faz).
Os diagramas (14, em Mermaid) aparecem desenhados no GitHub e no VS Code.

> **Escopo.** "Todos os projetos" aqui são os módulos do repositório `sentinel`: `audit-api` (backend), `audit-cli`, `audit-dashboard` (frontend), `audit-rules` (regras e configuração das ferramentas), `deploy` (Docker/Helm) e a automação (`.github`, `scripts`). O app `frequency` é outro repositório e não está neste documento.
> **Origem.** Escrito a partir do código da `main` (classes Java em `audit-api`, `audit-cli` e arquivos TypeScript/TSX em `audit-dashboard/src`; contagens mudam a cada versão). Nomes de classe foram conferidos contra o código. Onde uma descrição vem só do comentário da classe e não da leitura do corpo, o texto diz "segundo o comentário".

## Sumário
1. [Desenho macro](#1-desenho-macro)
2. [Features e onde vivem](#2-features-e-onde-vivem)
3. [Backend `audit-api`](#3-backend-audit-api) (micro: fluxo, camadas, analisadores, pacotes, score, ciclo de vida, dados, Sentinel + MCP)
4. [CLI `audit-cli`](#4-cli-audit-cli)
5. [Frontend `audit-dashboard`](#5-frontend-audit-dashboard)
6. [Regras e ferramentas `audit-rules`](#6-regras-e-ferramentas-audit-rules)
7. [Implantação e segurança](#7-implantação-e-segurança)
8. [Automação: CI, release e agentes](#8-automação-ci-release-e-agentes)
9. [Terceiros](#9-terceiros)
10. [Decisões que moldam o desenho](#10-decisões-que-moldam-o-desenho)
11. [Limites deste documento](#11-limites-deste-documento)

---

## 1. Desenho macro

### 1.1 Contexto: quem usa e com quem o Sentinel conversa

```mermaid
flowchart TB
    subgraph Usuarios["Quem usa"]
        direction LR
        DEV["Time de desenvolvimento\ne segurança"]
        AUT["Autor de regras"]
        CIEXT["CI do projeto auditado\n(GitHub Actions, GitLab CI)"]
    end

    subgraph Sentinel["Sentinel Audit Tool"]
        direction LR
        DASH["audit-dashboard\nReact + Carbon"]
        CLI["audit-cli\nJava"]
        API["audit-api\nQuarkus 4.0 (bytecode Java 21)"]
        DB[("PostgreSQL 16")]
        RULES["audit-rules\npacotes e perfis"]
    end

    subgraph Externos["Fora do Sentinel"]
        direction LR
        GIT["GitHub / GitLab\nrepositório auditado"]
        TOOLS["Ferramentas de terceiros\nno contêiner da API:\nOpengrep, Trivy, Gitleaks,\nESLint, PMD, Stylelint, SQLFluff..."]
        OSV["OSV.dev\nbase de vulnerabilidades"]
        NOTIF["Teams / Slack / webhook"]
        IDP["Keycloak / OIDC\n(opcional)"]
    end

    DEV --> DASH
    CIEXT --> CLI
    AUT --> RULES
    DASH -- "REST /api/v1" --> API
    CLI -- "REST /api/v1" --> API
    API --> DB
    RULES -. "lido do disco" .-> API
    GIT -- "webhook de push" --> API
    API -- "git clone" --> GIT
    API -- "executa processos" --> TOOLS
    API -- "consulta CVE" --> OSV
    API -- "alertas" --> NOTIF
    API -. "valida token" .-> IDP
```

### 1.2 Contêineres e implantação

```mermaid
flowchart TB
    subgraph Host["docker compose / Kubernetes (Helm)"]
        NG["audit-dashboard\nNginx (sem privilégios) servindo a SPA\n:8080 no contêiner, :3000 no host"]
        AP["audit-api\nJRE 25 + Opengrep + Trivy + Gitleaks\n+ Node 24 (ESLint, Stylelint) + venvs Python\n:8080"]
        PG[("postgres:16-alpine\n:5432")]
    end
    NG -- "proxy /api" --> AP
    AP -- "JDBC" --> PG
    AP -- "lê no disco" --> PK["/opt: audit-rules/packs\n+ lint (eslint, stylelint, extras)"]
    AP -- "clone temporário\n/tmp/sentinel-audit" --> TMP["diretório efêmero\napagado ao fim"]
```

### 1.3 O caminho de uma auditoria (visão de pássaro)

```mermaid
flowchart LR
    A["1 Pedido\nPOST /audits"] --> B["2 Clone raso\nIngestionService"]
    B --> C["3 Evidências\nEvidenceStager"]
    C --> D["4 Analisadores\nem paralelo"]
    D --> E["5 Junta e limpa\nDeduplicador + política"]
    E --> F["6 Ciclo de vida\nnovo, corrigido, suprimido"]
    F --> G["7 Score\n6 dimensões"]
    G --> H["8 Grava\nfindings, SBOM, contexto"]
    H --> I["9 Avisa\nTeams / Slack"]
    H --> J["10 Consulta\nDashboard, CLI, relatório HTML"]
```

---

## 2. Features e onde vivem

| Feature | Backend (`audit-api`) | Outros módulos |
|---|---|---|
| Cadastrar sistemas e disparar auditorias | `SystemResource`, `AuditResource`, `AuditRequestService`, `AuditOrchestrationService` | Dashboard: `OverviewPage`; CLI: `AuditCli` |
| Auditoria automática por agenda | `AuditScheduler` (a cada 5 min) | Dashboard: campos de agenda do cadastro do sistema (`SystemFormFields`) |
| Auditoria por webhook de push | `WebhookResource`, `WebhookService` | GitHub / GitLab |
| Análise de segurança e qualidade | `SemgrepAnalyzer`, `PmdAnalyzer`, `EslintAnalyzer`, `CleanCodeAnalyzer` | `audit-rules/packs`, `audit-rules/lint` |
| Dependências vulneráveis (SCA) e SBOM | `OWASPDependencyAnalyzer`, `OsvClient`, `TrivyAnalyzer`, `SbomWriter` | OSV.dev, Trivy |
| Segredos (arquivos e histórico) | `GitleaksAnalyzer`, `SecretsAnalyzer`, `HistorySecretsAnalyzer` | Gitleaks |
| Arquitetura em camadas e componentes | `ArchitectureAnalyzer`, `ArchitecturePolicyAnalyzer` | `architecture.yml` do pacote |
| Evidências do banco e da execução | `EvidenceAnalyzer`, `EvidenceStager` | pasta `evidencias/<sistema>/` |
| Qualquer ferramenta que fale SARIF | `SarifAnalyzer`, `ToolSpec` | `audit-rules/packs/market-tools/tools` |
| Pacotes e perfis de regras | pacote `pack` (`PackLoader`, `PackRegistry`, `PackIntegrity`...) | `audit-rules/packs`, ferramenta `sentinel-pack` |
| Score de risco (6 dimensões) | `ScoringService`, `SourceSizer` | Dashboard: `ScoreGauge` |
| Novo × corrigido × suprimido, tendência | `FindingLifecycleService`, `Fingerprints`, `FindingResource` | Dashboard: `DiffSummary`, `TrendChart`, `SuppressModal` |
| Auditoria completa (áreas, dívida, plano) | pacote `insights` | Dashboard: `InsightsPanel` |
| Relatórios (HTML, PDF, CSV; técnico, executivo e comparativo) | `ReportService`, `PdfReportService`, `PortfolioReportService`, `AuditReports`, `ReportResource`, `AuditExportResource` | Dashboard: `ReportsPage` |
| O que corrigir primeiro e de onde vem a nota | `FixPlanner`, `ScoreExplanationDto`, `AuditAnalysisResource` | Dashboard: `ScoreExplanationPanel` |
| Confiança do achado (alta, média, baixa) | `FindingConfidence`, `PathRole`, `VendoredCode`, `GeneratedFiles` | Dashboard: `FindingsTable` |
| Ajustes do projeto auditado (`.sentinel.yml`: excluir caminhos, suprimir com motivo) | `ProjectConfig`, `ProjectConfigExclusions`, `FindingRefinement` | `docs/integracao/sentinel-yml.md` |
| Origem "pasta local" (auditar sem Git) | `LocalSource`, `WorkingTreeCopier`, `SystemSourceResource` | `SENTINEL_LOCAL_ROOT`; `docs/pasta-local/README.md` |
| Regras separadas por lado (back-end, front-end, comum) | `RuleSide`, `RuleCatalog`, `AnalyzerCatalog` | Dashboard: `EnginePanel`, `EngineScope` |
| Guia de código por tecnologia e CLAUDE.md gerado | `GuideBook`, `GuideCatalog`, `GuideResource` | Dashboard: `GuidePage` (menu Guia de código) |
| Configurações da instalação pela tela | pacote `settings` (`SettingsCatalog`, `SettingsService`, `DbConfigSource`, `SettingsResource`) | Dashboard: `SettingsPage`, `RestartOverlay` |
| Controle de carga e retenção | `AuditSlots` (`AUDIT_MAX_CONCURRENT`), `AuditRetentionJob` (`AUDIT_RETENTION_DAYS`, `AUDIT_RETENTION_KEEP`) | — |
| Taint entre arquivos em Java (opcional) | `SarifAnalyzer` + ferramenta `joern-taint` | `audit-api/joern`; `docs/integracao/joern.md` |
| Orientação de correção por regra | `RemediationCatalog`, `RemediationDto` | `remediation/` de cada pacote; `RemediationBlock` |
| Qualidade das regras (falso positivo) | `RuleQualityService`, `RuleResource` | Dashboard: `RankingPage` |
| Laboratório de regras | `RulePlaygroundService` | `PackLoader` |
| Auditoria de PR (só o que mudou) | `ChangedFiles` | `AuditCli` (`--fail-on-new`) |
| Portão de qualidade em CI | endpoints de `AuditResource` | `AuditCli`, `SarifWriter`, `JUnitWriter`, `MarkdownWriter` |
| Notificações | `NotificationService` | Teams, Slack, webhook |
| Autenticação | `ApiKeyFilter`; OIDC opcional (`-Poidc`) | Keycloak |
| Ajuste do motor por sistema (regras, limites, pacotes, analisadores) | pacote `tuning` (`EngineConfigResource`, `SystemTuningService`), `SystemTuning` e `AuditPolicy.withTuning` em `pack` | Dashboard: `EnginePanel` (Sistemas → Motor) |
| MCP: o Claude consulta a auditoria (leitura) | pacote `mcp` (`McpResource`, `McpProtocol`, `McpGateService`, `McpToolService`, `McpShaper`, `McpRateLimiter`) | Dashboard: `McpPanel`; doc `docs/integracao/mcp.md` |
| Revisão do Claude: sugestões, regras propostas e funil | pacote `review` (`ReviewService`, `RuleFunnel`, `LocalRuleMaterializer`, `ReviewMetrics`) | Dashboard: `ClaudeReviewPanel` (Informações de Auditoria → Revisão do Claude) |
| Reauditoria e pedidos do Claude com aprovação | pacote `actions` (`PendingActionService`, `PendingActionRules`, `PendingActionResource`) | Dashboard: `ReauditPanel`, `StartAuditModal` |
| Evolução do próprio Sentinel (agente Sentinel Ciclo) | — | `.claude/agents`, `.github/workflows/auditoria-completa.yml`, `scripts`, `docs/evolucao` |

---

## 3. Backend `audit-api`

Pacote raiz: `com.sentinel.audit`. Quarkus 4.0 (Jackson 3), bytecode Java 21 (a imagem compila com o JDK 26 e roda no JRE 25; o CI testa também na JVM da imagem), Hibernate/Panache, Flyway (`db/migration`, V1 a V8), PostgreSQL, CDI (`@ApplicationScoped`), REST (JAX-RS).

### 3.1 Camadas (desenho micro)

```mermaid
flowchart TB
    RES["resource (borda REST)\nAuditResource, SystemResource, FindingResource,\nWebhookResource, PackResource, RuleResource,\nHealthResource, ApiKeyFilter, StartupChecks"]
    DTO["dto\nrequests, responses e FindingMapper"]
    SVC["service (negócio)\nAuditRequestService, AuditOrchestrationService, AnalyzerRunner,\nAuditScheduler, AuditSlots, IngestionService, EvidenceStager,\nScoringService, FindingRefinement, FindingLifecycleService,\nSystemRegistration, SystemWriter, SystemCatalog, RunCatalog,\nReportService, PdfReportService, PortfolioReportService,\nNotificationService, WebhookService, RuleQualityService, RulePlaygroundService,\nDomainException (404, 400, 409 sem HTTP)"]
    ANA["analyzer (motores)\nCodeAnalyzer e 20 analisadores\n+ deps, evidence, quality, structure"]
    PCK["pack (regras e perfis)\nPackRegistry, PackLoader, PackIntegrity, ProfileLoader, AuditPolicy,\nFindingDeduplicator, RuleCatalog, GuideBook"]
    INS["insights (auditoria completa)\nInsightsService, InsightsBuilder, ProjectProfiler"]
    REP["repository (Panache)\nAuditedSystem, AuditRun, Finding, FindingSuppression"]
    MOD["model (JPA)\nAuditedSystem, AuditRun, Finding, FindingSuppression,\nRiskScore e enums"]

    RES --> SVC
    RES -.-> DTO
    SVC --> ANA
    SVC --> PCK
    SVC --> INS
    SVC --> REP
    ANA --> PCK
    REP --> MOD
```

Regra de leitura: a seta vai de quem chama para quem é chamado. `resource` nunca fala com `analyzer` diretamente; só `AuditOrchestrationService` orquestra os analisadores.

**Papel de cada camada (equivalente ao MVC de uma API REST):** `resource` é o controller (recebe o pedido, valida o formato, chama um serviço e monta a resposta com DTOs); `service`, `repository` e `model` são o modelo (regra de negócio, transação e persistência); o `audit-dashboard` é a visão. Três regras mantêm isso de pé:

- **Regra e transação ficam no `service`.** O `resource` não decide nada de negócio nem abre transação; `SystemRegistration` é o exemplo (criar, editar, agendar, trocar o perfil e remover sistema). A exceção é o montador de resposta (`AuditRunViews.request`), que abre a transação para o pedido e a leitura da entidade ficarem juntos.
- **O `service` não conhece HTTP.** Ele lança `ResourceNotFoundException` (404), `InvalidInputException` (400) ou `ConflictException` (409), todas filhas de `DomainException`; quem escolhe o status é o `DomainExceptionMapper`, no `resource`. Nenhum serviço importa `jakarta.ws.rs`.
- **No dashboard, a tela não chama a API.** Páginas e componentes usam os hooks de `src/hooks/` (`useEngineConfig`, `useMcpConfig`, `usePendingActions`, `useSystems` e outros); só `src/api/client.ts` e os hooks importam `api`.

### 3.2 Fluxo de uma auditoria (sequência)

```mermaid
sequenceDiagram
    autonumber
    participant U as Dashboard / CLI / Webhook / Agenda
    participant AR as AuditResource
    participant RQ as AuditRequestService
    participant OR as AuditOrchestrationService
    participant IN as IngestionService
    participant ES as EvidenceStager
    participant PR as PackRegistry
    participant AZ as Analisadores (em paralelo)
    participant DD as FindingDeduplicator
    participant LC as FindingLifecycleService
    participant SS as ScoringService
    participant DB as PostgreSQL
    participant NT as NotificationService

    U->>AR: POST /api/v1/audits (sistema, branch)
    AR->>RQ: cria a execução (PENDING)
    RQ->>DB: grava AuditRun
    RQ-->>OR: evento AuditCreated
    AR-->>U: 202 com o id
    OR->>DB: marca RUNNING
    OR->>IN: cloneRepository(url, branch)
    IN-->>OR: pasta temporária
    OR->>ES: leva evidências para .sentinel/evidence
    OR->>PR: policyFor(perfil)
    PR-->>OR: AuditPolicy (pacotes ativos, sobrescritas, limites)
    OR->>AZ: analyze(projeto, run, política)
    AZ-->>OR: findings + AnalyzerRunInfo de cada um
    OR->>DD: junta duplicados entre ferramentas
    OR->>OR: policy.apply, filtro de arquivos alterados (PR)
    OR->>LC: marca novos, retira suprimidos
    OR->>SS: calcula RiskScore (com linhas de código)
    OR->>DB: persiste findings, score, SBOM e contexto
    OR->>NT: avisa se falhou, caiu o score ou há grave novo
    OR->>IN: apaga a pasta temporária
    U->>AR: GET /audits/{id} (consulta até COMPLETED)
```

Pontos do código que valem saber (do comentário de `AuditOrchestrationService`): nenhuma entidade JPA é usada fora de transação; a execução espera o registro da auditoria ficar visível no banco; falha de um analisador não derruba a auditoria (vira `FALHOU` em `AnalyzerRunInfo`); campos de texto são truncados ao tamanho das colunas; só rodam analisadores que suportam a stack do sistema.

**Andamento e cancelamento.** `AuditProgressTracker` guarda a etapa, os analisadores e os eventos das auditorias em execução: a réplica que executa mantém o estado em memória e o espelha na tabela `audit_progress` (`ProgressStore`, uma gravação por mudança e um batimento a cada 15 s); as demais réplicas leem o espelho, então a tela mostra o andamento qualquer que seja a réplica que atende. Cancelar (`POST /audits/{id}/cancel`) muda o status para `CANCELLED` no banco na hora; a réplica que executa percebe o status (consulta no máximo 1×/s) e a orquestração para na próxima verificação (entre as etapas e a cada 0,5 s enquanto espera os analisadores), descarta o que foi analisado e limpa o clone. Auditorias órfãs (a réplica caiu) são detectadas por falta de batimento por 90 s e marcadas `FAILED` por `AuditScheduler.recoverInterruptedRuns()`, no start e a cada 5 min. O agendamento automático continua assumindo uma única instância (`SCHEDULER_ENABLED=false` nas demais, variável avançada). O espelho é auxiliar: se o banco falhar, a auditoria segue só com a memória.

### 3.3 Pacote `resource` (borda REST)

| Classe | O que faz | Rotas |
|---|---|---|
| `SystemResource` | Cadastro, edição e remoção de sistemas, agenda e perfil | `/api/v1/systems`, `/{id}`, `/{id}/schedule`, `/{id}/profile` |
| `SystemSourceResource` | Confere a origem antes de cadastrar: repositório remoto (sem clonar) e pasta local | `/api/v1/systems/check-repo`, `/check-path`, `/local-source` |
| `SystemHistoryResource` | Histórico de um sistema: auditorias, tendência da nota e supressões | `/api/v1/systems/{id}/audits`, `/trend`, `/suppressions`, `/suppressions/{suppressionId}` |
| `SystemEvidenceResource` | Lista, envia e apaga as evidências offline de um sistema | `/api/v1/systems/{id}/evidence`, `/{name}` |
| `AuditResource` | Cria, lista e cancela auditorias; entrega o resultado com andamento e diz se a auditoria está desatualizada em relação à ponta da branch | `/api/v1/audits`, `/{id}`, `/{id}/cancel`, `/{id}/freshness` |
| `AuditFindingsResource` | Achados de uma auditoria, com filtros | `/api/v1/audits/{id}/findings` |
| `AuditAnalysisResource` | Leituras analíticas: diferença para a auditoria anterior, o que corrigir primeiro, explicação da nota e auditoria completa | `/api/v1/audits/{id}/diff`, `/fix-plan`, `/score-explanation`, `/iso25010`, `/insights` |
| `AuditExportResource` | Relatórios (HTML e PDF; técnico, executivo, comparativo), achados em CSV e SBOM | `/api/v1/audits/{id}/report`, `/report.pdf`, `/findings.csv`, `/sbom` |
| `ReportResource` | Relatório de todos os sistemas (ou de um) em HTML, PDF ou CSV | `/api/v1/reports/portfolio` |
| `GuideResource` | Guia de código por tecnologia e o CLAUDE.md gerado | `/api/v1/guide`, `/guide/{stack}/claude-md` |
| `SettingsResource` | Lê e grava as configurações da instalação e reinicia a API | `/api/v1/settings`, `/settings/{key}`, `/settings/restart` |
| `FindingResource` | Lista os achados da última auditoria de cada sistema | `GET /api/v1/findings` |
| `FindingSuppressionResource` | Suprime um achado, ou até 200 de uma vez, com motivo, justificativa e validade | `POST /api/v1/findings/{id}/suppress`, `/suppress-batch` |
| `WebhookResource` | Recebe push do GitHub e do GitLab | `/api/v1/webhooks/github`, `/gitlab` |
| `PackResource` | Lista pacotes e perfis; recarrega do disco | `/api/v1/packs`, `/reload` |
| `RuleResource` | Qualidade das regras e laboratório | `/api/v1/rules/quality`, `/playground` |
| `HumanVerdictResource` | Vereditos humanos sobre achados conferidos por amostragem | `/api/v1/reviews/verdicts`, `/summary` |
| `EngineConfigResource` | Lê e grava o ajuste do motor de um sistema e mostra o resultado já resolvido | `/api/v1/engine-config/{id}` |
| `McpResource` | Servidor MCP (JSON-RPC por POST) com a chave do sistema, fora da API key global | `POST /mcp/{sistema}` |
| `McpAdminResource` | Liga o MCP, escolhe nível de dado e ferramentas, gera ou revoga a chave, lista as chamadas | `/api/v1/mcp-access/{id}`, `/key`, `/calls` |
| `ClaudeReviewResource` | Sugestões, regras propostas, funil e métricas do Claude | `/api/v1/claude-review/{id}`, `/metrics`, `/suggestions/{sid}/status`, `/rules/{rid}/review\|sample\|observe\|promote\|discard\|restore\|copy` |
| `PendingActionResource` | Pedidos do Claude esperando aprovação | `/api/v1/pending-actions/{id}`, `/{actionId}/approve`, `/reject`, `/reopen`, `/undo` |
| `HealthResource` | Verificação de saúde | `/api/v1/health` |
| `ApiKeyFilter` | Exige a chave `X-API-Key` quando `API_KEY` está definida | filtro global |
| `ApiErrorMapper` | Devolve em JSON a mensagem dos erros 4xx (sem ela a tela só mostraria "HTTP 400"); erros 5xx não expõem detalhe | — |
| `StartupChecks` | Avisa na partida sobre configuração insegura ou destrutiva | — |

### 3.4 Pacote `service` (negócio)

| Classe | O que faz |
|---|---|
| `AuditOrchestrationService` | Maestro: clona, roda analisadores em paralelo, deduplica, aplica política, calcula score, grava e notifica |
| `AnalyzerRunner` | Escolhe os analisadores que valem para a auditoria, roda em paralelo e respeita o cancelamento; falha individual vira resultado vazio com o erro anotado |
| `AnalyzerSet`, `AnalyzerCatalog` | Conjunto dos 20 analisadores conhecidos; nome, descrição e lado (back-end, front-end ou comum) de cada um, para a tela de acompanhamento |
| `AuditPolicyResolver` | Monta a política da auditoria: perfil, ajustes do sistema por cima e regras locais; falha ao ler os ajustes vale como "sem ajustes" |
| `AuditSlots` | Limita as auditorias simultâneas (`AUDIT_MAX_CONCURRENT`, padrão 2); as demais esperam em `PENDING` |
| `AuditRetention`, `AuditRetentionJob` | Apaga uma vez por dia as auditorias antigas (`AUDIT_RETENTION_DAYS`, desligado por padrão; as `AUDIT_RETENTION_KEEP` mais recentes ficam) |
| `AuditRequestService` | Cria a execução (`PENDING`) e dispara o evento `AuditCreated` |
| `AuditCreated` | Evento CDI "auditoria criada" |
| `AuditScheduler` | A cada 5 minutos dispara auditorias agendadas e recupera as que ficaram `RUNNING` por causa de um reinício |
| `IngestionService` | Clona o repositório (raso, com token e lista de hosts permitidos) e apaga a pasta ao fim |
| `ChangedFiles` | Lista arquivos alterados contra um branch base (auditoria de PR) |
| `LocalSource`, `WorkingTreeCopier` | Origem "pasta local": só dentro da raiz `SENTINEL_LOCAL_ROOT`, sem seguir link simbólico nem `..`; a origem é só lida |
| `RemoteProbe` | Verifica um repositório remoto sem clonar: responde, branch padrão, tamanho e SHA da ponta da branch |
| `EvidenceLibrary` | Lista, recebe e remove os arquivos de evidência de um sistema pela API |
| `EvidenceStager` | Copia as evidências do sistema para `.sentinel/evidence/` dentro do clone |
| `FindingRefinement` | Entre a análise e a nota: deduplicação, política do perfil, auditoria de PR, `.sentinel.yml`, marca de "novo" e confiança |
| `FindingConfidence` | Dá a cada achado confiança alta, média ou baixa e o motivo (teste, exemplo, código gerado e valor de exemplo pesam para baixo); não muda a severidade |
| `ProjectConfig`, `ProjectConfigExclusions` | Lê o `.sentinel.yml` do projeto auditado: caminhos excluídos e achados suprimidos com motivo, em revisão como qualquer mudança |
| `GeneratedFiles` | Reconhece arquivo gerado pelo cabeçalho, para não cobrar estilo de quem não o escreve à mão |
| `Fingerprints` | Identidade estável de um achado entre auditorias |
| `FindingLifecycleService` | Marca o que é novo, aplica supressões, compara com a auditoria anterior (novo × corrigido) e calcula a tendência de score |
| `ScoringService` | Score por dimensão e geral |
| `SourceSizer` | Conta linhas de código (base do score por densidade) |
| `RemediationCatalog` | Devolve a orientação de correção pelo id da regra (vale a chave mais específica) |
| `ReportService`, `PdfReportService` | Relatório HTML e a versão em PDF gerada no servidor |
| `PortfolioReportService` | Relatórios de todos os sistemas (executivo, técnico, comparativo) em HTML, PDF ou CSV |
| `FixPlanner` | Plano "o que corrigir primeiro": o ganho de cada problema é a nota recalculada pelo `ScoringService` sem aquela regra |
| `ScoreTrend` | Variação da nota entre as duas últimas auditorias completas (as de PR ficam de fora) |
| `SecretBox` | Cifra (AES-256-GCM) o token Git e a URL de notificação guardados no banco |
| `InternalAddresses` | Barra destino de notificação em máquina local e rede interna |
| `ProgressStore` | Espelho do andamento no banco (`audit_progress`), para qualquer réplica da API mostrá-lo |
| `NotificationService` | Avisos para Teams, Slack ou webhook genérico |
| `WebhookService` | Valida a autenticidade, acha o sistema pelo repositório e dispara se o push é na branch configurada |
| `RuleQualityService` | Mede quais regras viram falso positivo com frequência |
| `RulePlaygroundService` | Valida e executa uma regra (formato Semgrep) sobre um trecho de código |

### 3.5 Pacote `analyzer` (motores de análise)

Contrato: `CodeAnalyzer` (`getName`, `supports(stack)`, `isAvailable()`, `analyze(...)`, `replaces()`). `replaces()` faz um analisador desligar outro que cobre o mesmo (com o Gitleaks no PATH, os analisadores internos de segredos não rodam). Cada execução devolve um `AnalyzerResult`.

```mermaid
classDiagram
    class CodeAnalyzer {
        <<interface>>
        +analyze()
        +supports(stack)
        +isAvailable()
        +replaces()
    }
    CodeAnalyzer <|.. SemgrepAnalyzer
    CodeAnalyzer <|.. PmdAnalyzer
    CodeAnalyzer <|.. EslintAnalyzer
    CodeAnalyzer <|.. SarifAnalyzer
    CodeAnalyzer <|.. TrivyAnalyzer
    CodeAnalyzer <|.. GitleaksAnalyzer
    CodeAnalyzer <|.. BetterleaksAnalyzer
    CodeAnalyzer <|.. SecretsAnalyzer
    CodeAnalyzer <|.. HistorySecretsAnalyzer
    CodeAnalyzer <|.. OWASPDependencyAnalyzer
    CodeAnalyzer <|.. ArchitectureAnalyzer
    CodeAnalyzer <|.. ArchitecturePolicyAnalyzer
    CodeAnalyzer <|.. CleanCodeAnalyzer
    CodeAnalyzer <|.. HygieneAnalyzer
    CodeAnalyzer <|.. DependencyCyclesAnalyzer
    CodeAnalyzer <|.. DuplicationAnalyzer
    CodeAnalyzer <|.. HotspotAnalyzer
    CodeAnalyzer <|.. DeadCodeAnalyzer
    CodeAnalyzer <|.. CommitMessageAnalyzer
    CodeAnalyzer <|.. EvidenceAnalyzer
    SemgrepAnalyzer ..> ExternalTools
    PmdAnalyzer ..> ExternalTools
    TrivyAnalyzer ..> ExternalTools
    GitleaksAnalyzer ..> ExternalTools
    EslintAnalyzer ..> ExternalTools
    SarifAnalyzer ..> ExternalTools
    OWASPDependencyAnalyzer ..> DependencyExtractor
    OWASPDependencyAnalyzer ..> OsvClient
    ArchitecturePolicyAnalyzer ..> DependencyExtractor
    CleanCodeAnalyzer ..> FunctionScanner
    FunctionScanner ..> SourceSanitizer
    EvidenceAnalyzer ..> SchemaChecks
    EvidenceAnalyzer ..> PgStatChecks
    EvidenceAnalyzer ..> PlanChecks
    EvidenceAnalyzer ..> CoverageChecks
    EvidenceAnalyzer ..> HeapChecks
    SchemaChecks ..> SchemaParser
```

| Classe | O que analisa |
|---|---|
| `SemgrepAnalyzer` | Roda o Opengrep (ou o Semgrep, via `SastEngine`) com as regras dos pacotes ativos (segurança, qualidade, Spring, persistência, IaC, front); ignora bibliotecas embutidas (`node_modules`, `vendor`, `*.min.js`...) |
| `PmdAnalyzer` | Lint de Java com PMD (boas práticas, propensão a erro, design) |
| `EslintAnalyzer` | Lint de TypeScript/JavaScript com ESLint; só liga as regras do Angular se o projeto depende de `@angular/*` |
| `SarifAnalyzer` | Importa o SARIF 2.1.0 de qualquer ferramenta declarada em `tools/*.yml` dos pacotes (Stylelint, SQLFluff, Hadolint, Checkov, Spectral, Squawk, Checkstyle, jscpd, Dependency-Cruiser, njsscan, kube-linter, kube-score e o Joern, opt-in); `ToolRun` é o esqueleto comum e `SarifResumo` diz na tela quais rodaram |
| `TrivyAnalyzer` | Vulnerabilidades em dependências e más configurações de IaC/Dockerfile/Kubernetes |
| `GitleaksAnalyzer` | Segredos em arquivos atuais e no histórico do Git |
| `BetterleaksAnalyzer` | Mesmo papel, com o Betterleaks (sucessor do Gitleaks, série 1.x); opt-in com `BETTERLEAKS_ENABLED=true` e, ligado, substitui o Gitleaks |
| `SecretsAnalyzer` | Segredos no código (fallback interno quando não há Gitleaks) |
| `HistorySecretsAnalyzer` | Segredos que existiram em commits antigos (fallback interno) |
| `OWASPDependencyAnalyzer` | SCA: lê manifestos, consulta o OSV.dev e classifica pela nota CVSS |
| `ArchitectureAnalyzer` | Violações arquiteturais e de observabilidade em Java (camadas, entidade exposta em controller...) |
| `ArchitecturePolicyAnalyzer` | Aplica o `architecture.yml` do pacote: dependências proibidas entre camadas, convenções por arquivo, arquivos obrigatórios, política de versões de componentes |
| `CleanCodeAnalyzer` | Função longa, parâmetros demais, complexidade ciclomática, aninhamento (Java e TS/JS) |
| `HygieneAnalyzer` | README, testes, CI, lockfile, segredos versionados, artefatos de build commitados, `.dockerignore` |
| `DependencyCyclesAnalyzer` | Ciclos entre pacotes Java e entre arquivos TypeScript/JavaScript (só lê os imports; `import type` não conta) |
| `DuplicationAnalyzer` | Blocos de código repetidos em produção (ignora comentários, imports, getters e setters); limites `dup-window`, `dup-min-lines` |
| `HotspotAnalyzer` | Arquivos que mudam muito e têm função complexa (`git log` × complexidade); precisa de histórico no clone |
| `CommitMessageAnalyzer` | Mensagens de commit fora do padrão Conventional Commits (`git log`, um achado só acima de `commit-max-bad-percent`); limites `commit-min-commits`, `commit-max-bad-percent` |
| `DeadCodeAnalyzer` | Exportações TypeScript/JavaScript que nenhum arquivo usa; ignora bibliotecas publicadas |
| `EvidenceAnalyzer` | Lê evidências geradas fora: dump do esquema, estatísticas e planos do Postgres, cobertura, histograma de memória |
| `SastEngine` | Escolhe o motor das regras YAML: Opengrep (padrão) ou Semgrep (`WITH_SEMGREP=true`); os dois leem o mesmo formato, mas a linha de comando difere |
| `VendoredCode`, `ProjectExclusions` | Deixam de fora da análise o código de terceiros copiado para o projeto e os caminhos que o `.sentinel.yml` exclui |
| `ProcessTree` | Encerra o processo externo junto com tudo o que ele iniciou (cancelamento e tempo esgotado) |
| `ExternalTools` | Utilidades de execução de processos externos e de detecção de ferramenta no PATH |
| `AnalyzerResult` | Resultado imutável de um analisador (achados, nome, duração) |

Subpacotes:

| Subpacote | Classes |
|---|---|
| `analyzer.deps` | `DependencyExtractor` (lê `pom.xml`, `package.json`, lockfiles...), `Dependency`, `OsvClient` (API do OSV.dev), `OsvVulnerability`, `Cvss` (nota base v3.x), `SbomWriter` (CycloneDX 1.5) |
| `analyzer.evidence` | `SchemaParser` (DDL → tabelas, chaves, índices), `SchemaChecks`, `PgStatChecks` (CSV de `pg_stat_*`), `PlanChecks` (EXPLAIN JSON), `CoverageChecks` (JaCoCo, lcov), `HeapChecks`, `Csv`, `Ev` (monta os achados) |
| `analyzer.quality` | `FunctionScanner` (acha funções e mede), `SourceSanitizer` (apaga comentários e strings antes de medir) |
| `analyzer.structure` | `DependencyCycles`, `Duplication`, `Hotspots`, `UnusedExports`, `CommitMessages`, `GlobalAuth`, `SourceFiles`: o cálculo por trás dos analisadores estruturais, separado da integração com a auditoria |

### 3.6 Pacote `pack` (pacotes de regras e perfis)

```mermaid
flowchart LR
    subgraph Fontes
        EMB["audit-rules/packs\nembutidos"]
        GIT["repositório Git central\nPackSources"]
    end
    EMB --> REG
    GIT --> REG
    REG["PackRegistry\ndescobre, valida, mantém"] --> LDR["PackLoader\nlê e valida"]
    LDR --> INT["PackIntegrity\nSHA-256 + Ed25519"]
    LDR --> Y["Yamls\nleitura segura"]
    LDR --> RP["RulePack\n(PackManifest, ToolSpec,\nArchitecturePolicy, DedupTopic)"]
    REG --> PL["ProfileLoader"] --> PF["Profile\n(RuleOverride)"]
    REG --> POL["AuditPolicy\npacotes ativos + sobrescritas + limites"]
    POL --> AZ["Analisadores"]
    REG --> RC["RemediationCatalog"]
```

| Classe | O que faz |
|---|---|
| `PackRegistry` | Descobre, valida e mantém pacotes e perfis; entrega a `AuditPolicy` de cada sistema; recarrega do disco |
| `PackLoader` | Lê e valida um pacote; a mensagem de erro lista todos os problemas, não só o primeiro |
| `PackIntegrity` | `pack.lock` (SHA-256 de cada arquivo) e `pack.sig` (assinatura Ed25519 do lock) |
| `PackSources` | Obtém pacotes de um repositório Git central |
| `PackTool` | Linha de comando `sentinel-pack` para autores (criar, validar, testar) |
| `ProfileLoader` / `Profile` | Perfis (`profiles/*.yml`): pacotes ativos, sobrescritas e limites de clean code por grupo de sistemas |
| `AuditPolicy` | O que vale numa auditoria; aplica sobrescritas (desligar, mudar severidade, modo sombra) aos achados |
| `RulePack` / `PackManifest` | Pacote carregado e sua identidade (`pack.yml`) |
| `RuleOverride` | Ajuste de uma regra feito por um perfil |
| `ToolSpec` | Fonte SARIF declarada por um pacote, sem código Java |
| `ArchitecturePolicy` | Camadas e componentes declarados em YAML |
| `DedupTopic` | Grupo de regras de ferramentas diferentes que apontam o mesmo problema |
| `RemediationEntry` | Orientação de correção por regra |
| `FindingDeduplicator` / `DedupTopic` | Junta o mesmo problema vindo de ferramentas diferentes (fica o do motor SAST (Opengrep ou Semgrep), com a maior severidade), conforme o `dedup.yml` do pacote |
| `RuleSide` | Lado da regra: back-end, front-end ou comum (`metadata.side`; sem isso, deduzido da linguagem e dos caminhos) |
| `RuleCatalog` / `RuleYaml` | Catálogo das regras declaradas (id, texto, severidade, categoria, lado), mesmo antes de disparar |
| `GuideBook` / `GuideCatalog` | Guia de código: tecnologias (`guia/stacks.yml`) e as regras que valem para cada uma |
| `PathRole` / `PathGlobs` | Papel do arquivo pelo caminho (produção, teste, documentação, exemplo, gerado) e curingas no estilo do `.gitignore` |
| `SystemTuning` | Ajustes de um sistema por cima do perfil; vazio é igual ao perfil |
| `Versions` | Comparação de versões para a política de componentes |
| `Yamls` | Leitura de YAML sem instanciar classes (evita o risco clássico do SnakeYAML) |
| `PackException` | Pacote inválido |

### 3.7 Score de risco

`ScoringService` calcula cada dimensão e o geral.

| Dimensão | Peso no geral |
|---|---:|
| Segurança (`SECURITY`) | 30% |
| Qualidade (`QUALITY`) | 20% |
| Arquitetura (`ARCHITECTURE`) | 20% |
| Dependências (`DEPENDENCY`) | 10% |
| Observabilidade (`OBSERVABILITY`) | 10% |
| Desempenho (`PERFORMANCE`) | 10% |

A penalidade de severidades baixas repetidas da mesma regra tem teto de 20 pontos, e projetos grandes recebem um fator de densidade (a raiz de referência/linhas) sobre as penalidades, exceto as críticas. Por isso muitos achados de estilo quase não mexem na nota.

### 3.8 Ciclo de vida do achado

```mermaid
stateDiagram-v2
    [*] --> OPEN: achado gravado na auditoria
    OPEN --> SUPPRESSED: POST /findings/id/suppress\n(FALSE_POSITIVE, ACCEPTED_RISK, WONT_FIX)
    SUPPRESSED --> OPEN: DELETE /systems/id/suppressions/sid
```

- O código só grava dois estados: `OPEN` e `SUPPRESSED` (`FindingLifecycleService`). Os valores `ACKNOWLEDGED` e `FIXED` existem no enum `FindingStatus`, mas nenhum serviço os atribui hoje.
- "Novo" e "corrigido" não são estados gravados: saem da **comparação com a auditoria anterior** pela identidade estável (`Fingerprints`). Achado que está na atual e não estava é novo; achado que estava e sumiu é corrigido. O resultado é o `AuditDiffResponse` (`GET /audits/{id}/diff`).
- Suprimir ou reabrir recalcula o score da auditoria sem os achados suprimidos (`rescore`). `FindingSuppression` guarda a justificativa por sistema.

### 3.9 Pacote `insights` (auditoria completa)

| Classe | O que faz |
|---|---|
| `InsightsService` | Monta a visão de uma execução a partir dos achados e do contexto gravado |
| `InsightsBuilder` | Transforma achados em relatório por área, tabela de dívida técnica (P0 a P3), quick wins e plano em fases |
| `ProjectProfiler` | Lê a árvore do projeto sem executar nada e monta o `ProjectMap` |
| `AreaClassifier` | Mapeia um achado para uma `AuditArea` |
| `AuditArea`, `AreaReport`, `DebtItem`, `RoadmapPhase`, `AuditInsights`, `AuditContextData`, `ProjectMap`, `AnalyzerRunInfo` | Estruturas de dados da visão completa (inclui a situação de cada analisador: `OK`, `FALHOU`, `INDISPONIVEL`, `SUBSTITUIDO`, `NAO_SUPORTADO`, `SEM_EVIDENCIA`) |

### 3.10 Dados (`model`, `repository`, `dto`)

```mermaid
erDiagram
    AUDITED_SYSTEM ||--o{ AUDIT_RUN : "tem execuções"
    AUDIT_RUN ||--o{ FINDING : "produz"
    AUDITED_SYSTEM ||--o{ FINDING_SUPPRESSION : "tem supressões"
    AUDIT_RUN {
        enum status "PENDING, RUNNING, COMPLETED, FAILED, CANCELLED"
        embedded riskScore "uma nota por dimensão e a geral"
    }
    FINDING {
        enum severity "CRITICAL, HIGH, MEDIUM, LOW, INFO"
        enum category "SECURITY, QUALITY, ARCHITECTURE, DEPENDENCY, OBSERVABILITY, PERFORMANCE"
        enum status "OPEN, ACKNOWLEDGED, FIXED, SUPPRESSED"
        string ruleId
        string toolSource
        string fingerprint
    }
    FINDING_SUPPRESSION {
        enum reason "FALSE_POSITIVE, ACCEPTED_RISK, WONT_FIX"
    }
    AUDITED_SYSTEM {
        enum stack "JAVA, JAVASCRIPT, DOTNET, PYTHON, COBOL, MIXED"
    }
```

- `model`: `AuditedSystem`, `AuditRun`, `Finding`, `FindingSuppression` (entidades), `RiskScore` (objeto embutido em `AuditRun`), `Severity`, `Category`, `Stack`, `FindingStatus`, `AuditStatus`, `SuppressionReason` (enums).
- Entidades do plano Sentinel + MCP: `SystemEngineConfig` (ajuste do motor), `McpAccess` e `McpCallLog` (acesso e registro do MCP), `ReviewSuggestion` e `RuleProposal` (revisão do Claude), `PendingAction` (pedidos com aprovação); cada uma tem o seu repositório Panache.
- Outras tabelas: `app_setting` (`AppSetting`, valores da tela de Configurações) e `audit_progress` (`AuditProgressSnapshot`, andamento das auditorias em execução). Também no pacote `model`: `SourceType` (Git ou pasta local), `LocalSnapshot` e `Confidence`.
- Esquema: Flyway em `audit-api/src/main/resources/db/migration` (V1 baseline; V2 e V4 completam bancos antigos; V3 tira um índice redundante; V5 passa as datas para `timestamptz`; V6 guarda em `audit_run.disabled_sides` o escopo da auditoria; V7 guarda `finding.code_context` e `code_context_start`, as linhas do arquivo ao redor do achado; V8 guarda o que o desfazer das decisões do Claude precisa). O desenho das tabelas está em `docs/referencia/banco-de-dados.md`.
- `repository` (Panache): `AuditedSystemRepository`, `AuditRunRepository`, `FindingRepository`, `FindingSuppressionRepository`.
- `dto`: `CreateSystemRequest`, `CreateAuditRequest`, `ProfileRequest`, `ScheduleRequest`, `SuppressRequest` (entradas); `SystemSummaryResponse`, `AuditRunResponse`, `FindingResponse`, `RiskScoreDto`, `RemediationDto`, `AuditDiffResponse`, `TrendPoint`, `SuppressionResponse` (saídas); `FindingMapper` converte entidade em resposta (inclui a orientação de correção).

### 3.11 Sentinel + MCP (`tuning`, `mcp`, `review`, `actions`)

O Claude entra como consultor, nunca como juiz: o motor de regras segue sendo a única fonte da nota.

```mermaid
flowchart LR
    CL["Claude (cliente MCP)"] -- "POST /mcp/{sistema}\nBearer da chave do sistema" --> MR["McpResource\nlimite de chamadas"]
    MR --> GATE["McpGateService\nchave (SHA-256), ferramentas ligadas, nível de dado"]
    GATE --> TOOLS["McpToolService + McpShaper\nleitura moldada pelo nível de dado"]
    TOOLS --> AUD[("auditorias e achados")]
    TOOLS -- "registrar_sugestao\npropor_regra" --> REV["review\nsugestões + funil de regras"]
    TOOLS -- "iniciar_auditoria\nsuprimir_achado" --> PA["actions\nPendingAction (1 h)"]
    PA -- "uma pessoa aprova no dashboard" --> EXEC["AuditRequestService\nFindingLifecycleService"]
    REV -- "observação em modo sombra" --> POL["AuditPolicy\n(perfil + SystemTuning + regras locais)"]
    TUN["tuning\najuste do motor por sistema"] --> POL
    POL --> ENG["motor: analisadores + score"]
```

| Pacote | Classes principais | Papel |
|---|---|---|
| `tuning` | `SystemTuningService`, `SystemEngineConfig`, `TuningJson`, `EngineConfigResource` | Guarda o ajuste de cada sistema (regra ligada, desligada ou em sombra, limites, pacotes, analisadores) e o aplica sobre o perfil. Ajuste vazio devolve o mesmo `AuditPolicy`. |
| `mcp` | `McpResource`, `McpProtocol`, `McpGateService`, `McpToolService`, `McpTool`, `McpShaper`, `DataLevel`, `McpRateLimiter`, `McpAdminResource` | Protocolo, chave por sistema (hash SHA-256), ferramentas (leitura ligada por padrão; escrita desligada), nível de dado (`só números e títulos` por padrão; `antifraude-engine` fixo em sensível), limite de 60 chamadas por minuto e de 10 tentativas com chave errada, registro das chamadas. |
| `review` | `ReviewService`, `RuleFunnel`, `RuleStage`, `LocalRuleMaterializer`, `ReviewMetrics`, `ClaudeReviewResource` | Sugestões (aberta, tratada, dispensada), regras propostas e o funil `PROPOSED → REVIEWED → SAMPLE_PASSED → OBSERVING → PROMOTED/DISCARDED`; regra em observação roda em modo sombra, fora da nota. Métricas de quanto o Claude acerta. |
| `actions` | `PendingActionService`, `PendingActionRules`, `PendingAction`, `PendingActionResource` | Pedidos do Claude (iniciar auditoria, suprimir achado como falso positivo) que só acontecem com aprovação. Valem 1 hora, no máximo 5 pendentes por sistema; branch validada; supressão expira em 90 dias; o texto do pedido é montado pelo Sentinel. |

Ferramentas MCP de leitura: `status_auditoria`, `buscar_achados`, `diff_auditoria`, `o_que_corrigir_primeiro` e `status_pedidos`. De escrita (desligadas por padrão): `registrar_sugestao`, `propor_regra`, `iniciar_auditoria` e `suprimir_achado`. Detalhes em `docs/integracao/mcp.md`.

---

## 4. CLI `audit-cli`

Um único pacote, `com.sentinel.audit.cli`, usado por pipelines de CI.

```mermaid
flowchart LR
    CI["Pipeline do projeto"] --> C["AuditCli"]
    C -- "REST + X-API-Key" --> API["audit-api"]
    C --> S["SarifWriter\nGitHub Code Scanning"]
    C --> J["JUnitWriter\nrelatório de teste"]
    C --> M["MarkdownWriter\ncomentário de PR"]
    C -- "código de saída" --> CI
```

| Classe | O que faz |
|---|---|
| `AuditCli` | Dispara a auditoria, acompanha a cada 10 s e aplica os portões: `--fail-below <score>`, `--fail-on <severidade>`, `--fail-on-new <severidade>`. Saída 0 = aprovado, 1 = reprovado pelo portão, 2 = erro, 3 = tempo esgotado |
| `SarifWriter` | Converte os achados para SARIF 2.1.0 (GitHub Code Scanning, Azure DevOps, GitLab, VS Code) |
| `JUnitWriter` | Cada achado vira um teste que falhou (JUnit XML) |
| `MarkdownWriter` | Resumo em Markdown para comentar em PR (o CLI só grava; quem posta é o pipeline) |

---

## 5. Frontend `audit-dashboard`

React 19, TypeScript, IBM Carbon Design System, Vite, TanStack Query (dados do servidor), Zustand (filtros e seleção), React Router.

```mermaid
flowchart TB
    subgraph rotas["App.tsx (rotas)"]
        O["/\nOverviewPage"]
        SY["/systems\nSystemsPage (cadastro em janela)"]
        SD["/systems/:id\nSystemDetailPage"]
        AR["/audits/:id\nAuditRunPage"]
        RK["/ranking\nRankingPage"]
        F["/findings\nFindingsPage (Achados, Revisão do Claude, Reauditoria)"]
        RP["/reports\nReportsPage"]
        GD["/guide\nGuidePage"]
        CL2["/claude\nClaudePage (Visão geral, Conectar, Decisões, Atividade, Permissões)"]
        CF["/settings\nSettingsPage"]
    end
    SHELL["AppShell (cabeçalho, menu, versão)"] --> rotas
    rotas --> COMP["components"]
    rotas --> HK["hooks (TanStack Query)"]
    COMP --> HK
    HK --> CL["api/client.ts\nfetch + chave"]
    CL -- "/api/v1" --> API["audit-api"]
    rotas --> ST["store/useAuditStore\n(sistema, auditoria, filtros)"]
```

| Camada | Arquivos | Papel |
|---|---|---|
| Páginas | `OverviewPage`, `SystemsPage`, `SystemDetailPage`, `AuditRunPage` (com a faixa Claude (MCP) e as chamadas do Claude no quadro de eventos enquanto a auditoria roda), `RankingPage`, `FindingsPage`, `ClaudePage`, `ReportsPage`, `GuidePage`, `SettingsPage` | Visão geral; cadastro e edição de sistemas numa janela com abas (cadastro, motor, analisadores, Claude/MCP); detalhe com nota, tendência e visão completa; andamento de uma auditoria; ranking de sistemas e qualidade das regras; Informações de Auditoria com três abas (achados e nota, resumo da Revisão do Claude, Reauditoria); relatórios; guia de código por tecnologia (para pessoas e para a IA); a área Claude (MCP) em `/claude`, com cinco abas (Visão geral, Conectar, Decisões com histórico e desfazer, Atividade e Permissões; a aba e o sistema ficam na URL); configurações da instalação com reinício da API |
| Componentes | `FindingsTable`, `ScoreGauge`, `RiskBadge`, `TrendChart`, `DiffSummary`, `InsightsPanel`, `RemediationBlock`, `SuppressModal`, `SuppressionsList`, `ScoreExplanationPanel`, `EvidencePanel`, `Layout/AppShell`, `EnginePanel`, `McpPanel`, `McpStatusStrip`, `ClaudeReviewPanel`, `ReauditPanel`, `StartAuditModal` | Tabela de achados, medidor de nota, selo de severidade, gráfico de tendência, novo × corrigido, auditoria completa, como corrigir, supressão com justificativa, de onde vem a nota, evidências offline, ajuste do motor por sistema, acesso MCP, revisão do Claude, pedidos e reauditoria |
| Hooks | `useSystems` (`useSystem`, `useRuleQuality`), `useAuditRuns` (`useAudit`), `useFindings`, `useLifecycle` (tendência, diferença, supressões, visão completa, pacotes, perfil, agenda), `useSettings`, `useGuide`, `usePendingClaude`, `useMcpActivity` | Cada um encapsula uma consulta ou mutação ao servidor |
| Estado | `store/useAuditStore` | Sistema e auditoria selecionados e filtros de achados |
| Acesso à API | `api/client.ts` | `apiFetch` e o objeto `api` com cada endpoint |
| Login | `auth/` (`AuthGate`, `AuthContext`, `UserMenu`, `session`) | Com `OIDC_AUTHORITY` definido, o painel exige login (código + PKCE) e guarda o token só em memória; sem ele, nada muda |
| Erro de tela | `components/ErrorBoundary` | Envolve as rotas: um erro ao desenhar uma tela vira um aviso com "Tentar de novo" (ou "Recarregar a página", se um pacote novo não baixou) e o menu continua; trocar de rota limpa o aviso |
| Apoio | `types/index.ts`, `utils/ranking.ts`, `vite-env.d.ts` | Tipos do contrato, cálculo do ranking |
| Testes | um `.test.tsx` ao lado de páginas e painéis, mais `test/a11y.test` (axe) | Vitest + Testing Library (`npx vitest run`, com piso de cobertura no CI) e Playwright em `audit-dashboard/e2e` |

Em produção a SPA é servida pelo Nginx (`nginx.conf.template`), que repassa `/api` para a API.

---

## 6. Regras e ferramentas `audit-rules`

```mermaid
flowchart TB
    subgraph packs["audit-rules/packs"]
        P1["core-security"]
        P2["core-quality"]
        P3["core-frontend"]
        P4["core-spring"]
        P5["core-persistencia"]
        P6["core-iac"]
        P7["core-corporativo\n(desligado por padrão)"]
        P8["core-architecture\n(desligado por padrão)"]
        P9["market-tools\n(ferramentas via SARIF)"]
        PF["profiles/\narquitetura-em-camadas,\ncorporativo-java-ee-angular,\nlegado, padrao-typescript-angular"]
    end
    subgraph pacote["Dentro de um pacote"]
        PY["pack.yml (identidade e versão)"]
        RU["rules/*.yml (Semgrep)"]
        TE["tests/ (casos ruleid e ok)"]
        RE["remediation/ (como corrigir)"]
        DD["dedup.yml (duplicatas entre ferramentas)"]
        TL["tools/*.yml (fontes SARIF)"]
        AR["architecture.yml (camadas)"]
    end
    subgraph lint["audit-rules/lint"]
        ES["eslint/"]
        SL["stylelint/"]
        CK["checkstyle/"]
        EX["extras/ (sqlfluff, spectral, dependency-cruiser)"]
        JS["jscpd/"]
    end
    packs --> pacote
    P9 --> lint
```

- Cada pacote tem `pack.yml`, regras em `rules/`, casos de teste em `tests/` (`// ruleid:` deve casar, `// ok:` não) e uma entrada de remediação por regra.
- `market-tools` declara as ferramentas externas (`tools/*.yml`: `api`, `arquitetura`, `css`, `duplicacao`, `infra`, `java`, `javascript`, `sql`), cada uma só roda se estiver instalada e se o projeto tiver arquivos do tipo que ela entende.
- Perfis (`profiles/*.yml`) escolhem pacotes, desligam ou mudam a severidade de regras e põem regras em modo sombra (aparecem, mas não reprovam).
- Verificação: `semgrep --test` por pacote e `audit-rules/scripts/testar-regex-sql.py` para regras de SQL/XML (que o `semgrep --test` não avalia). Calibração em repositórios reais: `audit-rules/calibracao`.
- Ferramenta de autor: `audit-rules/bin/sentinel-pack` (executa `PackTool`).

---

## 7. Implantação e segurança

| Item | Detalhe |
|---|---|
| `docker-compose.yml` | `postgres` (16-alpine, só no localhost), `audit-api`, `audit-dashboard` |
| `audit-api/Dockerfile` | Constrói com Maven 3.9 no JDK 26 (bytecode Java 21) e roda em `eclipse-temurin:25-jre` com Git, Opengrep (Semgrep, Betterleaks, Hadolint e Joern opcionais), Trivy, Gitleaks, PMD, Node 24 (ESLint, Stylelint) e ferramentas Python em ambientes virtuais; versões e SHA-256 fixados em `ARG`; telemetria do Semgrep desligada |
| `audit-dashboard/Dockerfile` | Constrói a SPA com Node 26 e serve com `nginx-unprivileged` 1.31 (porta 8080 no contêiner, 3000 no host); `nginx.conf.template` repassa `/api` e `/mcp/` à API e injeta a `API_KEY` |
| `deploy/helm/sentinel` | Chart com `api`, `dashboard`, `ingress`, `postgres` e `secret` |
| Autenticação | Chave estática `X-API-Key` (`ApiKeyFilter`) ou OIDC/Keycloak em build com `-Poidc` (`QUARKUS_PROFILE=oidc`, com `API_KEY` vazia) |
| Clone | token Git, hosts do token e profundidade do histórico são do cadastro de cada sistema (token cifrado com `SECRETS_KEY`, só vai para os hosts listados); clone raso quando o histórico é 0/1 |
| Pacotes | YAML lido sem instanciar classes (`Yamls`), integridade por SHA-256 e assinatura Ed25519 (`PackIntegrity`); `eslint.config.js` do projeto auditado nunca é carregado (seria código executado no servidor) |
| Segredos | O valor de um segredo achado nunca é gravado, só um hash curto. O token Git digitado na tela é cifrado (`SecretBox`) com `SECRETS_KEY`, senão `API_KEY`, senão uma chave aleatória guardada no volume `audit_secrets` |
| MCP | Rota própria `/mcp/{sistema}` com chave por sistema (só o hash fica guardado); resposta 401 idêntica exista o sistema ou não; limite de chamadas e de tentativas erradas (429); ferramentas de escrita desligadas por padrão e sempre com aprovação humana |
| Avisos | `StartupChecks` emite alerta de configuração insegura |

---

## 8. Automação: CI, release e agentes

```mermaid
flowchart TB
    PUSH["push na main / PR / domingo / manual"] --> CI["ci.yml"]
    CI --> J0["Só roda o que mudou; confere separação treino × validação\ne números da documentação"]
    CI --> J1["API, CLI e pacotes de regras (Maven, Java 21)"]
    CI --> J1b["Testes unitários na JVM da imagem (Java 25)"]
    CI --> J1c["Integração HTTP com PostgreSQL real (Testcontainers)"]
    CI --> J2["Testes Semgrep dos pacotes + auto-auditoria do Sentinel"]
    CI --> J3["Dashboard (tsc, lint, Vitest com piso de cobertura, build, Playwright)"]
    CI --> J4["Imagens Docker e Helm + teste ponta a ponta"]
    CI --> J4b["OWASP Benchmark (TPR − FPR por categoria)"]
    CI --> J4c["Joern (taint entre arquivos)"]
    CI --> J5["Calibração em vários repositórios"]
    AG["Agente Sentinel Ciclo\n(Claude Code, na sua máquina)"] -- "dispara" --> AC["auditoria-completa.yml\nAPI real + todos os analisadores"]
    AC --> ART["artefato: achados, relatório PDF, SBOM"]
    ART --> AG
    AG --> PRS["PRs ciclo/*"]
    PRS --> HUM["Você revisa e faz o merge"]
    HUM --> TAG["tag vX.Y.Z"] --> REL["release.yml\nimagens no GHCR, zip do CLI, SBOM"]
    PL["docs/evolucao/PLACAR.md"] -. "meta do agente" .-> AG
```

| Parte | Arquivos |
|---|---|
| CI | `.github/workflows/ci.yml`, `scripts/ci-anotar.sh` (transforma falhas em anotações legíveis), `scripts/e2e.sh` (Postgres + API + auditoria do petclinic), `scripts/auditar-sentinel.sh` (o Sentinel contra o próprio código; achado ERROR barra) |
| Calibração | `scripts/calibracao.sh`, `scripts/comparar-calibracao.py`, `audit-rules/calibracao/esperado.json` |
| Release | `.github/workflows/release.yml`, `scripts/versoes-pacotes.sh` |
| Agente Sentinel Ciclo | `.claude/agents/sentinel-ciclo.md`, `.github/workflows/auditoria-completa.yml`, `scripts/auditoria-completa.sh` |
| Memória e metas | `docs/evolucao/` (`PLACAR.md`, `LOG.md`, `estado.json` com o estado entre execuções, `calibracao.md`, `precisao.md`, `AGENTE.md`) |
| Medição | `scripts/benchmark-owasp.py`, `scripts/medir-volta.py`, `scripts/verificar-separacao.py` (treino × validação), `scripts/conferir-numeros.py` (números da documentação) e `scripts/sincronizar-versao.py` (versão única em `audit-dashboard/package.json`, Helm e OpenAPI) |

O agente só abre PR em `ciclo/*` e roda na máquina de quem o chama; o merge é manual. A calibração pesada do CI roda nesses PRs.

---

## 9. Terceiros

| Terceiro | Onde entra | Obrigatório? |
|---|---|---|
| Quarkus 4.0, Hibernate/Panache, JAX-RS | Backend | sim |
| PostgreSQL 16 | Persistência | sim |
| React 19, IBM Carbon, TanStack Query, Zustand, React Router, Vite, Vitest, Playwright | Dashboard | sim |
| Opengrep (ou Semgrep) | `SemgrepAnalyzer` (regras dos pacotes) | recomendado; sem ele a análise de regras fica de fora |
| Trivy | `TrivyAnalyzer` (SCA e IaC) | opcional; substitui o SCA interno |
| Gitleaks (ou Betterleaks, opt-in) | `GitleaksAnalyzer`, `BetterleaksAnalyzer` (segredos e histórico) | opcional; substitui os analisadores internos de segredo |
| Joern | `SarifAnalyzer` via `joern-taint` (taint entre arquivos em Java) | opcional; `WITH_JOERN=true` no build |
| PMD | `PmdAnalyzer` | opcional |
| ESLint (+ Angular ESLint, html-eslint), Stylelint | `EslintAnalyzer`, `SarifAnalyzer` | opcional (stack web) |
| SQLFluff, Squawk, Hadolint, Checkov, Spectral, Checkstyle, jscpd, Dependency-Cruiser, njsscan, kube-linter, kube-score | `SarifAnalyzer` via `market-tools` | opcionais; cada uma só roda se instalada |
| OSV.dev | `OsvClient` (consulta de vulnerabilidades por dependência) | opcional (`OSV_ENABLED`) |
| GitHub / GitLab | Clone e webhooks | sim, para repositórios remotos |
| Teams / Slack / webhook genérico | `NotificationService` | opcional |
| Keycloak / OIDC | Autenticação corporativa | opcional |
| GitHub Actions, GHCR | CI e release | só para o desenvolvimento do próprio Sentinel |

---

## 10. Decisões que moldam o desenho

- **O motor de regras é a única fonte da nota.** O Claude (via MCP) consulta, sugere e propõe, sempre fora da nota; qualquer coisa que ele crie só pesa depois de passar pelo funil e de uma pessoa promovê-la.
- **O Claude pede, uma pessoa decide.** As ferramentas de escrita só criam um pedido pendente; executar exige aprovação no dashboard.
- **Tolerância a falha.** Analisador, SBOM, contexto e notificação são isolados. O que falha vira aviso e a auditoria continua `COMPLETED`.
- **Dados declarativos.** Regras, remediação, arquitetura e ferramentas vivem em YAML nos pacotes. Código só muda para criar um novo tipo de verificação.
- **Só o comprovado.** Higiene e insights usam evidência de arquivos. O que análise estática não alcança vai para a lista "não foi possível verificar".
- **Execução segura.** Comandos externos só rodam se o perfil os permitir (`allow-tools`). O laboratório limita tamanho, tempo e concorrência.
- **Tudo por sistema.** Motor, ferramentas MCP e nível de dado são configurados em cada sistema; sem ajuste, vale o perfil.
- **Dado mínimo.** Nível padrão do MCP é "só números e títulos"; o `antifraude-engine` é fixo em "sensível"; achado de segredo nunca leva o valor.

---

## 11. Limites deste documento

- Este documento descreve o código até a versão 12.84.0 do dashboard (a versão do produto vem de `audit-dashboard/package.json`). O HTML é gerado deste arquivo por `scripts/gerar-arquitetura-html.py`; edite só o `.md`.
- Os papéis das classes vêm do nome, do comentário e da leitura dos pontos principais (`AuditOrchestrationService`, `ScoringService`, camadas, dashboard). Classes grandes como `PackLoader` (641 linhas), `ArchitecturePolicyAnalyzer` (534) e `InsightsBuilder` (344) estão descritas pelo comentário de classe, não por leitura linha a linha.
- A lista de analisadores executados por padrão é a de `AuditOrchestrationService.runAnalyzers` (20 candidatos, os mesmos de `AnalyzerCatalog.names()`); o que de fato roda depende das ferramentas instaladas, da stack do sistema e do perfil.
- Os pesos e o teto do score vêm de `ScoringService` hoje; mudam com o código. Em caso de dúvida vale o código.
- Este documento não foi gerado automaticamente: se uma classe nascer, mudar de pacote ou sair, ele precisa de atualização manual (o agente Sentinel Ciclo pode propor isso num PR).
