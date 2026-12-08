export type Stack = 'JAVA' | 'JAVASCRIPT' | 'DOTNET' | 'PYTHON' | 'COBOL' | 'MIXED';
type AuditStatus = 'PENDING' | 'RUNNING' | 'COMPLETED' | 'FAILED' | 'CANCELLED';
export type Severity = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW' | 'INFO';
export type Category = 'SECURITY' | 'QUALITY' | 'ARCHITECTURE' | 'DEPENDENCY' | 'OBSERVABILITY' | 'PERFORMANCE';
export type FindingStatus = 'OPEN' | 'ACKNOWLEDGED' | 'FIXED' | 'SUPPRESSED';
export type SuppressionReason = 'FALSE_POSITIVE' | 'ACCEPTED_RISK' | 'WONT_FIX';

export interface IRiskScoreDto {
  overall: number;
  security: number;
  quality: number;
  architecture: number;
  dependencies: number;
  observability: number;
  performance?: number | null;
}

export interface ISystemSummaryResponse {
  id: number;
  name: string;
  stack: Stack;
  team: string;
  lastAuditScore: number | null;
  lastAuditDate: string | null;
  openCritical: number;
  openHigh: number;
  auditIntervalHours?: number | null;
  scheduledBranch?: string | null;
  auditOnPush?: boolean | null;
  /** Perfil de regras do sistema; vazio/nulo = "default" */
  profile?: string | null;
  repoUrl?: string | null;
  /** GIT_URL (padrão) ou LOCAL_PATH */
  sourceType?: SourceType | null;
  /** Pasta local, relativa à raiz do servidor (só em LOCAL_PATH) */
  localPath?: string | null;
  localSnapshot?: LocalSnapshot | null;
  description?: string | null;
  /** Nota da última auditoria completa menos a anterior; nulo com menos de duas */
  scoreDelta?: number | null;
  /** Quantas auditorias o sistema já tem, em qualquer situação */
  auditCount?: number | null;
  /** Lados ("back", "front") desligados na última auditoria concluída; vazio quando os dois estavam ligados ou o escopo é desconhecido */
  disabledSides?: string[] | null;
  /** Há token Git salvo (o token em si nunca vem da API) */
  gitTokenSet?: boolean | null;
  /** Hosts que recebem o token, separados por vírgula */
  gitTokenHosts?: string | null;
  /** Há segredo de webhook salvo (o segredo em si nunca vem da API) */
  webhookSecretSet?: boolean | null;
  /** Há URL de notificação salva (a URL em si nunca vem da API) */
  /** Commits do histórico baixados no clone; vazio = 100, 0/1 = clone raso */
  gitHistoryDepth?: number | null;
  notifyUrlSet?: boolean | null;
  notifyFormat?: string | null;
  notifyMinScoreDrop?: number | null;
  notifyMinSeverity?: string | null;
  notifyPublicUrl?: string | null;
}

export interface ISystemRequest {
  name: string;
  description: string;
  /** Vazio/ausente quando a origem é pasta local */
  repoUrl?: string;
  sourceType?: SourceType;
  localPath?: string;
  localSnapshot?: LocalSnapshot;
  stack: Stack;
  team: string;
  profile?: string;
  /** Vazio/ausente mantém o token salvo */
  gitToken?: string;
  gitTokenHosts?: string;
  clearGitToken?: boolean;
  /** Vazio/ausente mantém o segredo salvo */
  webhookSecret?: string;
  clearWebhookSecret?: boolean;
  /** Vazio/ausente mantém a URL salva */
  gitHistoryDepth?: number;
  notifyUrl?: string;
  clearNotifyUrl?: boolean;
  notifyFormat?: string;
  notifyMinScoreDrop?: number;
  notifyMinSeverity?: string;
  notifyPublicUrl?: string;
}

export interface IProfileInfo {
  id: string;
  name: string;
  description: string | null;
  extendsId: string | null;
  packs: string[] | null;
  ruleOverrides: number;
  thresholds: Record<string, number>;
}

interface IPackInfo {
  id: string;
  name: string;
  version: string;
  description: string | null;
  enabledByDefault: boolean;
  semgrepRules: number;
  remediations: number;
}

export interface IPacksResponse {
  packs: IPackInfo[];
  profiles: IProfileInfo[];
  rejected: Record<string, string[]>;
  warnings: string[];
  loadedAt: string;
}

export interface IScheduleRequest {
  auditIntervalHours: number;
  branch: string;
  auditOnPush: boolean;
}

export interface IAuditRunResponse {
  id: number;
  systemId?: number;
  systemName: string;
  branch: string;
  status: AuditStatus;
  riskScore: IRiskScoreDto | null;
  findingsSummary: Record<Severity, number>;
  startedAt: string;
  completedAt: string | null;
  errorMessage?: string | null;
  /** Só vem enquanto a auditoria está em execução */
  progress?: IAuditProgress | null;
  triggeredBy?: string | null;
  profile?: string | null;
  commitSha?: string | null;
  linesOfCode?: number | null;
  /** Achados ativos (sem os suprimidos) */
  totalFindings?: number | null;
  /** Comparação com a auditoria anterior; só vem em auditorias concluídas que têm anterior */
  newFindings?: number | null;
  resolvedFindings?: number | null;
  previousAuditId?: number | null;
  scoreDelta?: number | null;
  /** Algum analisador falhou ou terminou pela metade: a nota pode estar otimista */
  incomplete?: boolean;
  incompleteReasons?: string[];
}

export type AuditPhase = 'FILA' | 'CLONE' | 'ANALISE' | 'PONTUACAO' | 'RELATORIO';

export type AnalyzerProgressStatus =
  | 'ESPERANDO'
  | 'EXECUTANDO'
  | 'OK'
  | 'PARCIAL'
  | 'FALHOU'
  | 'INDISPONIVEL'
  | 'NAO_SUPORTADO'
  | 'SUBSTITUIDO'
  | 'DESLIGADO'
  | 'SEM_EVIDENCIA';

export interface IAnalyzerProgress {
  name: string;
  status: AnalyzerProgressStatus;
  findings: number;
  durationMs: number;
  note: string | null;
  /** O que a ferramenta verifica, em uma frase */
  description?: string | null;
}

export interface IAuditProgress {
  phase: AuditPhase;
  analyzers: IAnalyzerProgress[];
  events: Array<{ at: string; message: string }>;
  repoUrl?: string | null;
  filesRead?: number;
  linesOfCode?: number;
  /** Arquivos já copiados e total, na cópia da pasta local (zero ou ausente: não se sabe) */
  copyDone?: number;
  copyTotal?: number;
  /** Achados parciais por severidade, já com o que as ferramentas concluídas encontraram */
  severities?: Partial<Record<Severity, number>>;
}

export interface IFindingResponse {
  id: number;
  category: Category;
  severity: Severity;
  title: string;
  description: string;
  filePath: string;
  lineNumber: number;
  codeSnippet: string | null;
  /** linhas reais do arquivo ao redor do achado (ausente em segredos e em auditorias antigas) */
  codeContext?: string | null;
  /** número da primeira linha de codeContext no arquivo */
  codeContextStart?: number | null;
  ruleId: string;
  toolSource: string;
  cveId: string | null;
  aiRecommendation: string | null;
  status: FindingStatus;
  fingerprint?: string | null;
  /** true = não existia na auditoria anterior; null/undefined = sem auditoria anterior para comparar */
  isNew?: boolean | null;
  /** true = regra em modo sombra: aparece, mas não pesa no score nem derruba o pipeline */
  shadow?: boolean | null;
  /** Quão provável é o achado ser real: ALTA confirmado/CVE, BAIXA em teste/exemplo/regra com muitos falsos positivos */
  confidence?: Confidence;
  confidenceReason?: string | null;
  remediation?: IRemediation | null;
  /** característica da ISO/IEC 25010 que o achado afeta (security, maintainability, reliability, performance-efficiency) */
  iso25010?: string | null;
}

type Confidence = 'HIGH' | 'MEDIUM' | 'LOW';

export interface IRemediation {
  summary: string | null;
  before: string | null;
  after: string | null;
  references: string[];
}

export interface IAuditFreshness {
  auditedCommit: string | null;
  currentCommit: string | null;
  /** true = a branch andou desde a auditoria; null = não deu para saber */
  stale: boolean | null;
}

export interface IAuditDiff {
  auditId: number;
  baseAuditId: number | null;
  hasBaseline: boolean;
  overall: number | null;
  baseOverall: number | null;
  scoreDelta: number | null;
  newFindings: IFindingResponse[];
  resolvedFindings: IFindingResponse[];
  persistingCount: number;
}

export interface ITrendPoint {
  auditId: number;
  branch: string | null;
  completedAt: string | null;
  overall: number;
  security: number;
  quality: number;
  architecture: number;
  dependencies: number;
  observability: number;
  performance?: number | null;
  findings: Record<Severity, number>;
}

export interface ISuppression {
  id: number;
  fingerprint: string;
  reason: SuppressionReason;
  justification: string;
  createdBy: string | null;
  createdAt: string;
  expiresAt: string | null;
  active: boolean;
  ruleId: string | null;
  filePath: string | null;
  title: string | null;
}

export interface ISuppressRequest {
  reason: SuppressionReason;
  justification: string;
  createdBy?: string;
  expiresAt?: string | null;
}

export interface IRuleQuality {
  ruleId: string;
  tool: string | null;
  total: number;
  falsePositive: number;
  acceptedRisk: number;
  falsePositiveRate: number;
  needsReview: boolean;
}

export type HumanVerdictKind = 'TRUE_POSITIVE' | 'FALSE_POSITIVE' | 'UNSURE';

export interface IHumanVerdictRequest {
  ruleId: string;
  filePath: string;
  lineNumber: number;
  reviewer: string;
  verdict: HumanVerdictKind;
  note?: string;
}

export interface IHumanVerdict extends IHumanVerdictRequest {
  id: number;
  decidedAt: string;
}

export interface IRuleVerdictSummary {
  ruleId: string;
  total: number;
  truePositive: number;
  falsePositive: number;
  unsure: number;
  falsePositiveRate: number;
}

// Auditoria completa (insights)

export type AreaState = 'CRITICO' | 'ATENCAO' | 'SEM_ACHADOS' | 'NAO_VERIFICADO';

export interface IDebtItem {
  id: string;
  problem: string;
  area: string;
  areaLabel: string;
  severity: Severity;
  priority: 'P0' | 'P1' | 'P2' | 'P3';
  priorityLabel: string;
  occurrences: number;
  impact: string;
  effort: 'S' | 'M' | 'L';
  effortEstimated: boolean;
  regressionRisk: string | null;
  recommendation: string;
  example: string | null;
}

interface IAreaReport {
  area: string;
  label: string;
  state: AreaState;
  currentState: string;
  bySeverity: Record<Severity, number>;
  total: number;
  problems: string[];
  risks: string[];
  recommendations: string[];
  notVerified: string[];
}

interface IRoadmapPhase {
  number: number;
  name: string;
  goal: string;
  total: number;
  items: IDebtItem[];
}

export interface IAnalyzerRunInfo {
  name: string;
  status: string;
  findings: number;
  durationMs: number;
  note: string | null;
}

export interface IProjectMapInfo {
  languages: Record<string, number>;
  buildTools: string[];
  frameworks: string[];
  entryPoints: string[];
  ciConfigs: string[];
  dockerfiles: string[];
  iacFiles: string[];
  docs: string[];
  lockfiles: string[];
  sourceFiles: number;
  testFiles: number;
  hasReadme: boolean;
  readmeLines: number;
  hasGitignore: boolean;
  hasLicense: boolean;
  truncated: boolean;
}

export interface IAuditInsights {
  executiveSummary: string;
  verdict: string;
  bySeverity: Record<Severity, number>;
  activeFindings: number;
  areas: IAreaReport[];
  debtTable: IDebtItem[];
  topProblems: IDebtItem[];
  topImprovements: IDebtItem[];
  quickWins: IDebtItem[];
  criticalRisks: IDebtItem[];
  roadmap: IRoadmapPhase[];
  unverified: string[];
  analyzers: IAnalyzerRunInfo[];
  projectMap: IProjectMapInfo | null;
}

// Plano de correção

export interface IFixPlanItem {
  ruleId: string | null;
  title: string;
  severity: Severity;
  category: Category;
  occurrences: number;
  /** quanto a nota geral sobe se todas as ocorrências forem corrigidas */
  scoreGain: number;
  exampleFile: string | null;
  exampleLine: number | null;
  howToFix: string | null;
}

export type IsoProfile = 'padrao' | 'financeiro' | 'interno';

export interface IIsoCharacteristic {
  id: string;
  nome: string;
  /** false = o Sentinel não tem regras para esta característica (sem nota) */
  avaliada: boolean;
  nota: number | null;
  achados: number;
  peso: number;
  meta: number | null;
  atingiu: boolean | null;
}

/** Qualidade por característica da ISO/IEC 25010 (alinhamento de vocabulário, não certificação). */
export interface IIsoQuality {
  perfil: IsoProfile;
  notaPonderada: number;
  caracteristicas: IIsoCharacteristic[];
  /** ids das avaliadas, da que mais merece atenção para a que menos */
  prioridade: string[];
  metasAtingidas: boolean | null;
}

export interface IIsoTrendPoint {
  auditId: number;
  branch: string;
  completedAt: string | null;
  notaPonderada: number;
  notas: Record<string, number>;
}

export interface IFixPlan {
  scoreNow: number;
  scoreIfCriticalFixed: number;
  criticalCount: number;
  items: IFixPlanItem[];
}

// Explicação da nota

export interface IScoreGroup {
  ruleId: string;
  severity: Severity;
  count: number;
  /** penalidade somada de todas as ocorrências */
  raw: number;
  /** penalidade que de fato entra (depois do teto por regra) */
  counted: number;
  /** o teto cortou: corrigir só parte das ocorrências não muda a nota */
  capped: boolean;
}

export interface IScoreDimension {
  category: Category;
  weight: number;
  score: number;
  penalty: number;
  hidden: number;
  groups: IScoreGroup[];
}

export interface IScoreExplanation {
  curve: string;
  sizeFactor: number;
  linesOfCode: number | null;
  overallBefore: number;
  overall: number;
  removedRules: string[];
  dimensions: IScoreDimension[];
}

// Achados de todos os sistemas

export interface IFindingsOverview {
  total: number;
  bySystem: Array<{
    systemId: number;
    systemName: string;
    auditId: number;
    count: number;
    stack?: string | null;
    critical?: number;
    high?: number;
    auditedAt?: string | null;
  }>;
  items: Array<{ systemId: number; systemName: string; auditId: number; finding: IFindingResponse }>;
}

/** Resultado da verificação rápida de um repositório (sem clonar). */
export type SourceType = 'GIT_URL' | 'LOCAL_PATH';
export type LocalSnapshot = 'COMMIT' | 'TREE';

/** Resultado da verificação de uma pasta local */
export interface IPathCheck {
  ok: boolean;
  message: string | null;
  defaultBranch: string | null;
  branchFound: boolean | null;
  fileCount: number | null;
  uncommittedFiles: number | null;
}

export interface IRepoCheck {
  /** Arquivos versionados no repositório, quando deu para contar */
  fileCount?: number | null;
  reachable: boolean;
  defaultBranch: string | null;
  /** Só vem quando se perguntou por uma branch */
  branchFound: boolean | null;
  message: string | null;
}

export interface IBatchSuppressRequest extends ISuppressRequest {
  findingIds: number[];
}

export interface IBatchSuppressResponse {
  requested: number;
  suppressed: number;
  failures: { findingId: number; message: string }[];
}

// Acesso do Claude (MCP) a um sistema

export type McpDataLevel = 'TITLES' | 'FILE_LINE' | 'SENSITIVE';

interface IMcpToolState {
  name: string;
  description: string;
  /** true = a ferramenta muda algo; nenhuma ferramenta da fase atual escreve */
  writes: boolean;
  enabled: boolean;
}

export interface IMcpConfig {
  enabled: boolean;
  hasKey: boolean;
  keyPrefix: string | null;
  keyCreatedAt: string | null;
  dataLevel: McpDataLevel;
  tools: IMcpToolState[];
}

export interface IMcpConfigRequest {
  enabled?: boolean;
  dataLevel?: McpDataLevel;
  tools?: string[];
}

/** A chave completa só vem na resposta que a cria. */
export interface IMcpNewKey {
  key: string;
  keyPrefix: string;
}

export interface IMcpCall {
  tool: string;
  ok: boolean;
  durationMs: number;
  detail: string | null;
  at: string;
}

/** Ajuste de uma regra de um sistema (por cima do perfil). */
export interface IRuleAdjustment {
  id: string;
  severity: 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW' | 'INFO' | null;
  disabled: boolean;
  shadow: boolean | null;
}

export interface IEngineTuning {
  rules: IRuleAdjustment[];
  thresholds: Record<string, number>;
  enablePacks: string[];
  disablePacks: string[];
  disableAnalyzers: string[];
  /** Caminhos (curinga estilo .gitignore) cujos achados ficam fora da auditoria. Ausente em APIs antigas. */
  ignorePaths?: string[];
  /** Lados desligados neste sistema: 'back' e/ou 'front' (nunca os dois). Ausente em APIs antigas. */
  disableSides?: Array<'back' | 'front'>;
}

export interface IEnginePackState {
  id: string;
  name: string;
  description: string | null;
  inProfile: boolean;
  active: boolean;
}

/** De que lado da aplicação uma regra ou analisador trata. "common" vale para os dois (Docker, Kubernetes, segredos). */
export type EngineSide = 'back' | 'front' | 'common';

export interface IEngineAnalyzerState {
  name: string;
  description: string;
  disabled: boolean;
  /** Ausente em APIs antigas. */
  side?: EngineSide;
}

interface IEngineThresholdState {
  key: string;
  profileValue: number | null;
  override: number | null;
}

export interface IEngineConfig {
  profile: string;
  profileDescription: string | null;
  /** Quantos ajustes o sistema tem em relação ao perfil. */
  adjustments: number;
  tuning: IEngineTuning;
  profileRules: IRuleAdjustment[];
  packs: IEnginePackState[];
  analyzers: IEngineAnalyzerState[];
  thresholds: IEngineThresholdState[];
  knownRules: Array<{ id: string; count: number }>;
  /** Regras declaradas nos pacotes (id, texto, pacote). Ausente em APIs antigas. */
  catalog?: Array<{ id: string; pack: string; message: string | null; severity: string | null; category: string | null; side?: EngineSide }>;
}

export type SuggestionStatus = 'OPEN' | 'ADDRESSED' | 'DISMISSED';

type RuleStage = 'PROPOSED' | 'REVIEWED' | 'SAMPLE_PASSED' | 'OBSERVING' | 'PROMOTED' | 'DISCARDED';

export interface IReviewSuggestion {
  id: number;
  title: string;
  detail: string | null;
  ruleRef: string | null;
  file: string | null;
  line: number | null;
  status: SuggestionStatus;
  createdAt: string;
  /** Quando uma pessoa tratou ou dispensou; nulo se está aberta ou foi decidida antes de o Sentinel guardar a hora. */
  decidedAt?: string | null;
}

interface IRuleEvidence {
  hits: number;
  falsePositives: number;
  auditsSinceStart: number;
  precision: number;
}

export interface IRuleProposalView {
  id: number;
  slug: string;
  title: string;
  rationale: string | null;
  semgrepYaml: string;
  stage: RuleStage;
  stageLabel: string;
  copiedFromId: number | null;
  sampleNote: string | null;
  observationStartedAt: string | null;
  decisionNote: string | null;
  evidence: IRuleEvidence;
  minPrecision: number;
  minHits: number;
  sharedEligible: boolean;
  runsInAudits: boolean;
  decidedAt?: string | null;
  /** Verdadeiro quando o descarte pode ser desfeito (a regra volta para a etapa em que estava). */
  restorable?: boolean;
}

export interface IClaudeReview {
  openSuggestions: number;
  suggestions: IReviewSuggestion[];
  proposals: IRuleProposalView[];
}

type PendingStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'EXPIRED';

/** Pedido do Claude que só acontece se uma pessoa aprovar. */
export interface IPendingAction {
  id: number;
  kind: 'START_AUDIT' | 'SUPPRESS_FINDING';
  summary: string;
  status: PendingStatus;
  createdAt: string;
  expiresAt: string;
  decidedAt: string | null;
  resultNote: string | null;
  auditRunId: number | null;
  /** Quando uma pessoa desfez a decisão de um pedido aprovado. */
  undoneAt?: string | null;
  /** Verdadeiro quando o pedido aprovado ainda pode ser desfeito. */
  undoable?: boolean;
}

/** Quanto o Claude acerta, segundo o que as pessoas decidiram. Taxas são null enquanto não há decisão. */
export interface IReviewMetrics {
  suggestionsTotal: number;
  suggestionsOpen: number;
  suggestionsAddressed: number;
  suggestionsDismissed: number;
  suggestionAdoption: number | null;
  rulesTotal: number;
  rulesInProgress: number;
  rulesPromoted: number;
  rulesDiscarded: number;
  rulePromotion: number | null;
}

/** Opção de uma configuração de escolha (ex.: qual configuração do ESLint). */
interface ISettingOption {
  value: string;
  label: string;
  sub: string;
}

/** Uma configuração da instalação, como a tela de Configurações a mostra. */
export interface ISettingView {
  key: string;
  section: string;
  group: string;
  label: string;
  help: string;
  kind: 'bool' | 'number' | 'text' | 'enum';
  def: string;
  options: ISettingOption[];
  unit: string;
  min: number;
  max: number;
  /** false = só se muda no ambiente (banco, chaves, caminhos, execução de programas) */
  editable: boolean;
  secret: boolean;
  /** valor em uso agora (segredos vêm mascarados) */
  value: string;
  /** valor salvo pela tela; null = vale o ambiente */
  savedValue: string | null;
  source: 'tela' | 'ambiente' | 'padrão';
  pendingRestart: boolean;
}

export interface ISettingsResponse {
  settings: ISettingView[];
  restartRequired: boolean;
}

// Guia de código

export type GuideSeverity = 'alta' | 'media' | 'baixa';

export interface IGuideRule {
  id: string;
  pack: string;
  title: string;
  action: string;
  severity: GuideSeverity;
  cwe: string;
  before: string;
  after: string;
}

export interface IGuidePractice {
  title: string;
  doIt: string;
  avoid: string;
}

export interface IGuideStack {
  id: string;
  name: string;
  kind: 'backend' | 'frontend';
  summary: string;
  tools: string[];
  gaps: string[];
  commands: string[];
  commandsVerified: boolean;
  review: { docs: boolean; team: boolean; ai: boolean };
  practices: IGuidePractice[];
  /** Linguagem base (Java, TypeScript): não tem regras próprias, só as herdadas da linguagem. */
  baseLanguage: boolean;
  ownRules: number;
  inheritedRules: number;
  rules: Array<{ id: string; own: boolean }>;
}

export interface IGuideResponse {
  stacks: IGuideStack[];
  rules: IGuideRule[];
  /** Commit, PR e revisão: vale para todas as tecnologias. */
  process: IGuidePractice[];
}
