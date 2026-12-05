import { expect, test, type Page } from '@playwright/test';
import { mockApi, system } from './helpers';

const pagamentos = { ...system, id: 2, name: 'pagamentos-api', team: 'Squad Pagamentos', lastAuditScore: 74 };

const finding = (id: number, severity: string, category: string, title: string, extra: Record<string, unknown> = {}) => ({
  id, severity, category, title, description: title, filePath: `src/main/java/Arquivo${id}.java`, lineNumber: id,
  codeSnippet: null, ruleId: `regra-${id}`, toolSource: 'semgrep', cveId: null, aiRecommendation: null, status: 'OPEN', ...extra,
});

const sqli = finding(1, 'CRITICAL', 'SECURITY', 'SQL montado por concatenação');
const metodoLongo = finding(2, 'HIGH', 'QUALITY', 'Método longo demais');
const tokenNoLog = finding(3, 'HIGH', 'SECURITY', 'Token gravado no log');
const suprimido = finding(4, 'HIGH', 'QUALITY', 'Catch vazio aceito pelo time', { status: 'SUPPRESSED' });
const medio = finding(5, 'MEDIUM', 'ARCHITECTURE', 'Controller acessa o repositório direto');

const item = (s: { id: number; name: string }, f: ReturnType<typeof finding>) => ({ systemId: s.id, systemName: s.name, auditId: s.id * 100, finding: f });
const bySystem = (s: { id: number; name: string }, count: number) => ({ systemId: s.id, systemName: s.name, auditId: s.id * 100, count, stack: 'JAVA' });
const overview = (items: Array<ReturnType<typeof item>>) => ({
  total: items.length,
  items,
  bySystem: [...new Set(items.map((i) => i.systemId))].map((id) => bySystem(id === 1 ? system : pagamentos, items.filter((i) => i.systemId === id).length)),
});

/** Os achados de todos os sistemas que a API devolve para cada combinação de filtro (a primeira chave que casar vence). */
function overviewHandlers() {
  return {
    '/systems': () => [system, pagamentos],
    'status=SUPPRESSED': () => overview([item(system, suprimido)]),
    'systemId=2': () => overview([item(pagamentos, tokenNoLog)]),
    'category=SECURITY': () => overview([item(system, sqli), item(pagamentos, tokenNoLog)]),
    '/api/v1/findings?status=OPEN': () => overview([item(system, sqli), item(system, metodoLongo), item(pagamentos, tokenNoLog), item(system, medio)]),
    '/api/v1/findings?': () => overview([item(system, sqli), item(system, metodoLongo), item(pagamentos, tokenNoLog)]),
  };
}

const overviewCalls = (calls: Awaited<ReturnType<typeof mockApi>>) => calls.filter((c) => c.method === 'GET' && c.url.startsWith('/api/v1/findings?'));
const lastQuery = (calls: Awaited<ReturnType<typeof mockApi>>) => new URL(`http://x${overviewCalls(calls).at(-1)?.url ?? ''}`).searchParams;

const chips = (page: Page) => page.getByLabel('Filtros ativos');

test('filtros de achados de todos os sistemas: categoria, sistema, severidade, situação e restaurar padrão', async ({ page }) => {
  const calls = await mockApi(page, overviewHandlers());
  await page.goto('/findings');

  const lista = page.getByRole('region', { name: 'Lista de findings' });
  const ativos = chips(page);
  await expect(lista.getByText('Mostrando 3 de 3 abertos (críticos e altos) em 2 sistemas')).toBeVisible();
  await expect(ativos.getByText('Todos os sistemas')).toBeVisible();
  await expect(ativos.getByText('Crítica e alta')).toBeVisible();
  await expect(ativos.getByText('Abertos')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Restaurar padrão' })).toBeHidden();
  expect(lastQuery(calls).getAll('severity')).toEqual(['CRITICAL', 'HIGH']);
  expect(lastQuery(calls).get('status')).toBe('OPEN');

  // Categoria: a consulta vai com o filtro e a lista só traz segurança.
  await page.getByLabel('Categoria').selectOption('SECURITY');
  await expect(lista.getByText('Mostrando 2 de 2 abertos (críticos e altos) em 2 sistemas')).toBeVisible();
  await expect(lista.getByText('SQL montado por concatenação')).toBeVisible();
  await expect(lista.getByText('Token gravado no log')).toBeVisible();
  await expect(lista.getByText('Método longo demais')).toBeHidden();
  await expect(ativos.getByText('Segurança')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Restaurar padrão' })).toBeVisible();
  expect(lastQuery(calls).get('category')).toBe('SECURITY');

  // Sistema: o chip azul passa a ser o nome do sistema e a consulta leva o id.
  await page.getByLabel('Sistema', { exact: true }).selectOption({ label: 'pagamentos-api' });
  await expect(lista.getByText('Mostrando 1 de 1 abertos (críticos e altos) em 1 sistema')).toBeVisible();
  await expect(lista.getByText('Token gravado no log')).toBeVisible();
  await expect(lista.getByText('SQL montado por concatenação')).toBeHidden();
  await expect(ativos.getByText('pagamentos-api')).toBeVisible();
  expect(lastQuery(calls).get('systemId')).toBe('2');

  // Restaurar padrão volta tudo ao ponto de partida.
  await page.getByRole('button', { name: 'Restaurar padrão' }).click();
  await expect(lista.getByText('Mostrando 3 de 3 abertos (críticos e altos) em 2 sistemas')).toBeVisible();
  await expect(ativos.getByText('Segurança')).toBeHidden();
  await expect(ativos.getByText('Todos os sistemas')).toBeVisible();
  await expect(page.getByLabel('Categoria')).toHaveValue('');
  await expect(page.getByLabel('Sistema', { exact: true })).toHaveValue('');
  await expect(page.getByRole('button', { name: 'Restaurar padrão' })).toBeHidden();

  // Severidade "Todas": a consulta sai sem severidade e o chip some.
  await page.getByLabel('Severidade').selectOption({ label: 'Todas' });
  await expect(lista.getByText('Mostrando 4 de 4 abertos em 2 sistemas')).toBeVisible();
  await expect(lista.getByText('Controller acessa o repositório direto')).toBeVisible();
  await expect(ativos.getByText('Crítica e alta')).toBeHidden();
  expect(lastQuery(calls).getAll('severity')).toEqual([]);

  // Situação "Suprimidos": pede os suprimidos (que só vêm com includeSuppressed).
  await page.getByLabel('Situação').selectOption({ label: 'Suprimidos' });
  await expect(lista.getByText('Catch vazio aceito pelo time')).toBeVisible();
  await expect(ativos.getByText('Suprimidos')).toBeVisible();
  expect(lastQuery(calls).get('status')).toBe('SUPPRESSED');
  expect(lastQuery(calls).get('includeSuppressed')).toBe('true');
});

test('agrupar por sistema separa a lista em uma seção por sistema', async ({ page }) => {
  await mockApi(page, overviewHandlers());
  await page.goto('/findings');

  await page.getByLabel('Agrupar por sistema').check();
  const contas = page.getByRole('region', { name: 'Achados de conta-corrente-api' });
  const pagamentosSecao = page.getByRole('region', { name: 'Achados de pagamentos-api' });
  await expect(contas.getByText('2 achados nesta página')).toBeVisible();
  await expect(contas.getByText('SQL montado por concatenação')).toBeVisible();
  await expect(pagamentosSecao.getByText('1 achado nesta página')).toBeVisible();
  await expect(pagamentosSecao.getByText('Token gravado no log')).toBeVisible();
});

test('filtros de uma auditoria: severidade, baixa confiança e filtro sem resultado', async ({ page }) => {
  const run = {
    id: 214, systemId: 1, systemName: system.name, branch: 'main', status: 'COMPLETED', riskScore: null,
    findingsSummary: { CRITICAL: 1, HIGH: 2, MEDIUM: 1, LOW: 0, INFO: 0 }, startedAt: '2026-11-30T10:00:00', completedAt: '2026-11-30T10:04:00',
  };
  const emTeste = finding(6, 'HIGH', 'SECURITY', 'Senha fixa em teste', { confidence: 'LOW', confidenceReason: 'Em arquivo de teste' });
  const calls = await mockApi(page, {
    '/audits/214/findings?severity=MEDIUM': () => [medio],
    '/audits/214/findings?severity=INFO': () => [],
    '/audits/214/findings': () => [sqli, metodoLongo, emTeste, medio],
    '/audits/214/diff': () => ({ resolvedFindings: [] }),
    '/audits/214/freshness': () => ({ stale: false }),
    '/audits/214': () => run,
  });
  await page.goto('/findings?auditId=214');

  const lista = page.getByRole('region', { name: 'Lista de findings' });
  // Crítica e alta é filtrada na tela; o de baixa confiança começa oculto.
  await expect(lista.getByText('Mostrando 2 de 2 abertos (críticos e altos) em 1 sistema')).toBeVisible();
  await expect(lista.getByText('SQL montado por concatenação')).toBeVisible();
  await expect(lista.getByText('Método longo demais')).toBeVisible();
  await expect(lista.getByText('Controller acessa o repositório direto')).toBeHidden();
  await expect(lista.getByText('Senha fixa em teste')).toBeHidden();
  await expect(page.getByText('(1 ocultos: em testes, exemplos ou de regras com muitos falsos positivos)')).toBeVisible();
  // Na visão de uma auditoria não há "Agrupar por sistema" nem o chip de sistema.
  await expect(page.getByLabel('Agrupar por sistema')).toBeHidden();
  await expect(chips(page).getByText('Todos os sistemas')).toBeHidden();

  await page.getByLabel('Mostrar achados de baixa confiança').check();
  await expect(lista.getByText('Mostrando 3 de 3 abertos (críticos e altos) em 1 sistema')).toBeVisible();
  await expect(lista.getByText('Senha fixa em teste')).toBeVisible();

  // Uma severidade só vai para a API.
  await page.getByLabel('Severidade').selectOption({ label: 'Média' });
  await expect(lista.getByText('Mostrando 1 de 1 abertos (médios) em 1 sistema')).toBeVisible();
  await expect(lista.getByText('Controller acessa o repositório direto')).toBeVisible();
  await expect(lista.getByText('SQL montado por concatenação')).toBeHidden();
  const ultima = calls.filter((c) => c.url.startsWith('/api/v1/audits/214/findings')).at(-1);
  expect(new URL(`http://x${ultima?.url}`).searchParams.get('severity')).toBe('MEDIUM');

  // Filtro sem resultado: aviso de lista vazia, sem rodapé.
  await page.getByLabel('Severidade').selectOption({ label: 'Info' });
  await expect(lista.getByText('Nenhum achado com esses filtros')).toBeVisible();
  await expect(lista.getByText(/^Mostrando/)).toBeHidden();
});
