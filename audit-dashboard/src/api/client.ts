import type {
  IIsoQuality,
  IIsoTrendPoint,
  IsoProfile,
  IAuditDiff,
  IAuditFreshness,
  IAuditRunResponse,
  IAuditInsights,
  IPacksResponse,
  Category,
  IFindingResponse,
  IFindingsOverview,
  IFixPlan,
  IGuideResponse,
  IScoreExplanation,
  FindingStatus,
  Severity,
  IPathCheck,
  IRepoCheck,
  IHumanVerdict,
  IHumanVerdictRequest,
  IRuleQuality,
  IRuleVerdictSummary,
  IClaudeReview,
  IEngineConfig,
  IPendingAction,
  IReviewMetrics,
  IEngineTuning,
  IMcpCall,
  IMcpConfig,
  IMcpConfigRequest,
  IMcpNewKey,
  IScheduleRequest,
  ISettingsResponse,
  ISuppression,
  ISuppressRequest,
  IBatchSuppressRequest,
  IBatchSuppressResponse,
  ISystemRequest,
  ISystemSummaryResponse,
  ITrendPoint,
} from '../types';
import { authHeader } from '../auth/session';

// URLs relativas: em dev o proxy do Vite e, em produção, o nginx encaminham /api para a API.
// VITE_API_URL só é necessário se a API estiver em outro host (e então exige CORS).
interface ICheckRepoParams {
  repoUrl: string;
  branch?: string;
  systemId?: number;
  gitToken?: string;
  gitTokenHosts?: string;
}

interface IReviewActionParams {
  systemId: number;
  path: string;
  body?: unknown;
}

interface IDecidePendingActionParams {
  systemId: number;
  actionId: number;
  decision: 'approve' | 'reject' | 'reopen' | 'undo';
}

const BASE_URL = import.meta.env.VITE_API_URL || '';

/** A API devolve mensagens úteis (validação, regra de negócio); mostra em vez de só o código HTTP. */
async function readErrorDetail(res: Response): Promise<string> {
  let raw = '';
  try {
    raw = await res.text();
    return detailFromJson(JSON.parse(raw));
  } catch {
    // Corpo que não é JSON: se for um texto curto, é a própria mensagem do servidor.
    return isShortPlainText(raw) ? raw.trim() : '';
  }
}

function detailFromJson(body: { message?: string; title?: string; detail?: string; violations?: unknown } | null): string {
  const detail = body?.message || body?.title || body?.detail || '';
  if (detail || !Array.isArray(body?.violations)) return detail;
  return body.violations.map((v: { message?: string }) => v.message).filter(Boolean).join('; ');
}

const MAX_PLAIN_ERROR_LENGTH = 300;
const HTTP_NO_CONTENT = 204;
const REQUEST_TIMEOUT_MS = 30_000;

function isShortPlainText(raw: string): boolean {
  return raw !== '' && raw.length <= MAX_PLAIN_ERROR_LENGTH && !raw.trimStart().startsWith('<');
}

async function apiFetch<T>(path: string, options?: RequestInit): Promise<T> {
  const res = await fetch(`${BASE_URL}${path}`, {
    ...options,
    // Depois de ...options: com os headers da chamada antes, eles trocavam o objeto inteiro e o login (Authorization) se perdia.
    headers: { 'Content-Type': 'application/json', ...authHeader(), ...options?.headers },
    // Sem limite, uma API travada deixaria a tela esperando para sempre.
    signal: options?.signal ?? AbortSignal.timeout(REQUEST_TIMEOUT_MS),
  });
  if (!res.ok) {
    const detail = await readErrorDetail(res);
    throw new Error(detail || `HTTP ${res.status}: ${res.statusText}`);
  }
  // 204 e respostas aceitas sem corpo (ex.: 202 do reinício da API) não têm JSON para ler.
  if (res.status === HTTP_NO_CONTENT) return undefined as T;
  const text = await res.text();
  if (text.trim() === '') return undefined as T;
  const parsed: unknown = JSON.parse(text);
  return parsed as T;
}

/** Resposta em texto (o CLAUDE.md vem como Markdown, não JSON). */
async function apiText(path: string): Promise<string> {
  const res = await fetch(`${BASE_URL}${path}`, { headers: authHeader(), signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS) });
  if (!res.ok) {
    const detail = await readErrorDetail(res);
    throw new Error(detail || `HTTP ${res.status}: ${res.statusText}`);
  }
  return res.text();
}

export const api = {
  getGuide: () => apiFetch<IGuideResponse>('/api/v1/guide'),

  getGuideClaudeMd: (stackId: string) => apiText(`/api/v1/guide/${encodeURIComponent(stackId)}/claude-md`),

  getSystems: () => apiFetch<ISystemSummaryResponse[]>('/api/v1/systems'),

  getSystem: (id: number) =>
    apiFetch<ISystemSummaryResponse>(`/api/v1/systems/${id}`),

  updateSchedule: (systemId: number, body: IScheduleRequest) =>
    apiFetch<ISystemSummaryResponse>(`/api/v1/systems/${systemId}/schedule`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),

  getPacks: () => apiFetch<IPacksResponse>('/api/v1/packs'),

  getInsights: (auditId: number) => apiFetch<IAuditInsights>(`/api/v1/audits/${auditId}/insights`),

  updateProfile: (systemId: number, profile: string) =>
    apiFetch<ISystemSummaryResponse>(`/api/v1/systems/${systemId}/profile`, {
      method: 'PUT',
      body: JSON.stringify({ profile }),
    }),

  getRuleQuality: () => apiFetch<IRuleQuality[]>('/api/v1/rules/quality'),

  getHumanVerdictSummary: () => apiFetch<IRuleVerdictSummary[]>('/api/v1/reviews/verdicts/summary'),

  deleteHumanVerdict: (chave: Pick<IHumanVerdictRequest, 'ruleId' | 'filePath' | 'lineNumber' | 'reviewer'>) =>
    apiFetch<void>(`/api/v1/reviews/verdicts?${new URLSearchParams({ ...chave, lineNumber: String(chave.lineNumber) }).toString()}`, { method: 'DELETE' }),

  putHumanVerdict: (body: IHumanVerdictRequest) =>
    apiFetch<IHumanVerdict>('/api/v1/reviews/verdicts', {
      method: 'PUT',
      body: JSON.stringify(body),
    }),

  getAuditRuns: (systemId: number) =>
    apiFetch<IAuditRunResponse[]>(`/api/v1/systems/${systemId}/audits`),

  getRecentAudits: (limit = 8) => apiFetch<IAuditRunResponse[]>(`/api/v1/audits?limit=${limit}`),

  cancelAudit: (id: number) =>
    apiFetch<IAuditRunResponse>(`/api/v1/audits/${id}/cancel`, { method: 'POST' }),

  checkRepo: ({ repoUrl, branch, systemId, gitToken, gitTokenHosts }: ICheckRepoParams) =>
    apiFetch<IRepoCheck>('/api/v1/systems/check-repo', {
      method: 'POST',
      body: JSON.stringify({
        repoUrl,
        branch: branch || undefined,
        systemId,
        gitToken: gitToken || undefined,
        gitTokenHosts: gitTokenHosts || undefined,
      }),
    }),

  /** A pasta local só está disponível quando o servidor define SENTINEL_LOCAL_ROOT. */
  getLocalSourceEnabled: () => apiFetch<{ enabled: boolean }>('/api/v1/systems/local-source'),

  checkPath: (path: string, branch?: string) =>
    apiFetch<IPathCheck>('/api/v1/systems/check-path', {
      method: 'POST',
      body: JSON.stringify({ path, branch: branch || undefined }),
    }),

  getAudit: (id: number) => apiFetch<IAuditRunResponse>(`/api/v1/audits/${id}`),

  getFindings: (
    auditId: number,
    params?: {
      severity?: Severity;
      category?: Category;
      status?: FindingStatus;
      includeSuppressed?: boolean;
      onlyNew?: boolean;
      /** característica da ISO/IEC 25010 (security, maintainability, reliability, performance-efficiency) */
      iso25010?: string;
    },
  ) => {
    const qs = params
      ? new URLSearchParams(
          Object.fromEntries(
            Object.entries(params)
              .filter(([, v]) => v !== undefined && v !== false)
              .map(([k, v]) => [k, String(v)]),
          ) as Record<string, string>,
        ).toString()
      : '';
    const url = `/api/v1/audits/${auditId}/findings${qs ? `?${qs}` : ''}`;
    return apiFetch<IFindingResponse[]>(url);
  },

  getSystemEvidence: (systemId: number) =>
    apiFetch<{ enabled: boolean; files: Array<{ name: string; sizeBytes: number; modifiedAt: string }> }>(`/api/v1/systems/${systemId}/evidence`),
  /** Entrega um arquivo de evidência; vale a partir da próxima auditoria. */
  putSystemEvidence: (systemId: number, file: File) =>
    apiFetch<{ name: string; sizeBytes: number }>(`/api/v1/systems/${systemId}/evidence/${encodeURIComponent(file.name)}`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/octet-stream' },
      body: file,
    }),

  getIsoQuality: (auditId: number, perfil: IsoProfile) =>
    apiFetch<IIsoQuality>(`/api/v1/audits/${auditId}/iso25010?perfil=${perfil}`),
  getIsoTrend: (systemId: number, limit = 10) =>
    apiFetch<IIsoTrendPoint[]>(`/api/v1/systems/${systemId}/iso25010/trend?limit=${limit}`),

  getFixPlan: (auditId: number) => apiFetch<IFixPlan>(`/api/v1/audits/${auditId}/fix-plan`),
  getScoreExplanation: (auditId: number, without: string[]) =>
    apiFetch<IScoreExplanation>(`/api/v1/audits/${auditId}/score-explanation${without.length > 0 ? `?without=${encodeURIComponent(without.join(','))}` : ''}`),

  getFindingsOverview: (params: {
    systemId?: number;
    /** Várias severidades de uma vez (ex.: crítica e alta) */
    severity?: Severity[];
    category?: Category;
    status?: FindingStatus;
    iso25010?: string;
    onlyNew?: boolean;
    includeSuppressed?: boolean;
    limit: number;
    offset: number;
  }) => {
    const qs = new URLSearchParams();
    for (const [k, v] of Object.entries(params)) {
      if (v === undefined || v === false) continue;
      if (Array.isArray(v)) v.forEach((item) => qs.append(k, String(item)));
      else qs.append(k, String(v));
    }
    return apiFetch<IFindingsOverview>(`/api/v1/findings?${qs.toString()}`);
  },

  getDiff: (auditId: number) => apiFetch<IAuditDiff>(`/api/v1/audits/${auditId}/diff`),

  getFreshness: (auditId: number) => apiFetch<IAuditFreshness>(`/api/v1/audits/${auditId}/freshness`),

  getTrend: (systemId: number, limit = 30) =>
    apiFetch<ITrendPoint[]>(`/api/v1/systems/${systemId}/trend?limit=${limit}`),

  getSuppressions: (systemId: number) =>
    apiFetch<ISuppression[]>(`/api/v1/systems/${systemId}/suppressions`),

  suppressFinding: (findingId: number, body: ISuppressRequest) =>
    apiFetch<ISuppression>(`/api/v1/findings/${findingId}/suppress`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),

  suppressFindings: (body: IBatchSuppressRequest) =>
    apiFetch<IBatchSuppressResponse>('/api/v1/findings/suppress-batch', {
      method: 'POST',
      body: JSON.stringify(body),
    }),

  removeSuppression: (systemId: number, suppressionId: number) =>
    apiFetch<void>(`/api/v1/systems/${systemId}/suppressions/${suppressionId}`, { method: 'DELETE' }),

  triggerAudit: (body: {
    systemId: number;
    branch: string;
    /** Só como reserva: com login, a API grava quem está autenticado. */
    triggeredBy?: string;
  }) =>
    apiFetch<IAuditRunResponse>('/api/v1/audits', {
      method: 'POST',
      body: JSON.stringify({ triggeredBy: 'dashboard', ...body }),
    }),

  createSystem: (body: ISystemRequest) =>
    apiFetch<ISystemSummaryResponse>('/api/v1/systems', {
      method: 'POST',
      body: JSON.stringify(body),
    }),

  updateSystem: (id: number, body: ISystemRequest) =>
    apiFetch<ISystemSummaryResponse>(`/api/v1/systems/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),

  deleteSystem: (id: number) => apiFetch<void>(`/api/v1/systems/${id}`, { method: 'DELETE' }),

  // Acesso do Claude (MCP) a um sistema. A chave só aparece na resposta que a cria.
  getMcp: (systemId: number) => apiFetch<IMcpConfig>(`/api/v1/mcp-access/${systemId}`),

  updateMcp: (systemId: number, body: IMcpConfigRequest) =>
    apiFetch<IMcpConfig>(`/api/v1/mcp-access/${systemId}`, { method: 'PUT', body: JSON.stringify(body) }),

  newMcpKey: (systemId: number) => apiFetch<IMcpNewKey>(`/api/v1/mcp-access/${systemId}/key`, { method: 'POST' }),

  revokeMcpKey: (systemId: number) => apiFetch<void>(`/api/v1/mcp-access/${systemId}/key`, { method: 'DELETE' }),

  getEngineConfig: (systemId: number) => apiFetch<IEngineConfig>(`/api/v1/engine-config/${systemId}`),

  updateEngineConfig: (systemId: number, body: IEngineTuning) =>
    apiFetch<IEngineConfig>(`/api/v1/engine-config/${systemId}`, { method: 'PUT', body: JSON.stringify(body) }),

  getSettings: () => apiFetch<ISettingsResponse>('/api/v1/settings'),

  /** Grava só as chaves informadas; valor null devolve a configuração ao ambiente. */
  saveSettings: (values: Record<string, string | null>) =>
    apiFetch<ISettingsResponse>('/api/v1/settings', { method: 'PUT', body: JSON.stringify({ values }) }),

  resetSetting: (key: string) => apiFetch<ISettingsResponse>(`/api/v1/settings/${encodeURIComponent(key)}`, { method: 'DELETE' }),

  restartApi: () => apiFetch<void>('/api/v1/settings/restart', { method: 'POST' }),

  getReviewMetrics: (systemId: number) => apiFetch<IReviewMetrics>(`/api/v1/claude-review/${systemId}/metrics`),

  getClaudeReview: (systemId: number) => apiFetch<IClaudeReview>(`/api/v1/claude-review/${systemId}`),

  reviewAction: ({ systemId, path, body }: IReviewActionParams) =>
    apiFetch<IClaudeReview>(`/api/v1/claude-review/${systemId}/${path}`, {
      method: 'POST',
      body: JSON.stringify(body ?? {}),
    }),

  getPendingActions: (systemId: number) => apiFetch<IPendingAction[]>(`/api/v1/pending-actions/${systemId}`),

  decidePendingAction: ({ systemId, actionId, decision }: IDecidePendingActionParams) =>
    apiFetch<IPendingAction[]>(`/api/v1/pending-actions/${systemId}/${actionId}/${decision}`, { method: 'POST', body: '{}' }),

  getMcpCalls: (systemId: number, limit = 20) =>
    apiFetch<IMcpCall[]>(`/api/v1/mcp-access/${systemId}/calls?limit=${limit}`),
};
