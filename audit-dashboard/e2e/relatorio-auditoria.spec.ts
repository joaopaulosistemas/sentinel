import { expect, test } from '@playwright/test';
import { mockApi, system } from './helpers';

const RISK = { overall: 61, security: 42, quality: 70, architecture: 75, dependencies: 80, observability: 66, performance: 72 };

const run = {
  id: 214, systemId: 1, systemName: system.name, branch: 'main', status: 'COMPLETED', riskScore: RISK,
  findingsSummary: { CRITICAL: 1, HIGH: 2, MEDIUM: 3, LOW: 0, INFO: 0 },
  startedAt: '2026-11-30T10:00:00', completedAt: '2026-11-30T10:04:00', commitSha: 'abc1234def', totalFindings: 6,
};

const plan = {
  scoreNow: 61, scoreIfCriticalFixed: 68, criticalCount: 1,
  items: [
    { ruleId: 'java.sql.sql-injection', title: 'SQL montado por concatenação', severity: 'CRITICAL', category: 'SECURITY', occurrences: 1, scoreGain: 7, exampleFile: 'src/main/java/ContaRepository.java', exampleLine: 42, howToFix: 'Use parâmetros na consulta.' },
    { ruleId: 'java.quality.metodo-longo', title: 'Método longo demais', severity: 'HIGH', category: 'QUALITY', occurrences: 2, scoreGain: 3, exampleFile: 'src/main/java/ContaService.java', exampleLine: 10, howToFix: 'Divida o método.' },
  ],
};

const finding = (id: number, severity: string, category: string, title: string) => ({
  id, severity, category, title, description: title, filePath: `src/main/java/Arquivo${id}.java`, lineNumber: id,
  codeSnippet: null, ruleId: `regra-${id}`, toolSource: 'semgrep', cveId: null, aiRecommendation: null, status: 'OPEN',
});

/** Resultado da auditoria 214: as chaves mais específicas vêm antes de `/audits/214`, que casaria com todas. */
function handlers() {
  return {
    '/audits/214/fix-plan': () => plan,
    '/audits/214/insights': () => ({ analyzers: [] }),
    '/audits/214/findings': () => [
      finding(1, 'CRITICAL', 'SECURITY', 'SQL montado por concatenação'),
      finding(2, 'HIGH', 'QUALITY', 'Método longo demais'),
    ],
    '/audits/214/diff': () => ({ resolvedFindings: [] }),
    '/audits/214/freshness': () => ({ stale: false }),
    '/systems/1/audits': () => [run],
    '/audits/214': () => run,
  };
}

test('o relatório da auditoria mostra veredito, gravidades e correções, filtra por categoria e leva aos achados', async ({ page }) => {
  await mockApi(page, handlers());
  await page.goto('/audits/214');

  await expect(page.getByRole('heading', { name: 'conta-corrente-api · resultado da auditoria #214' })).toBeVisible();
  await expect(page.getByRole('img', { name: /Nota 61 de 100/ })).toBeVisible();

  const gravidade = page.getByRole('region', { name: 'Achados por gravidade' });
  await expect(gravidade.getByText('1 críticos')).toBeVisible();
  await expect(gravidade.getByText('2 altos')).toBeVisible();
  await expect(gravidade.getByText('3 médios')).toBeVisible();

  // O relatório para baixar aponta para a auditoria aberta.
  await expect(page.getByRole('link', { name: 'Baixar relatório' })).toHaveAttribute('href', '/api/v1/audits/214/report');

  // Etapa 3 lista as correções; clicar numa categoria da etapa 2 filtra a lista.
  const correcoes = page.locator('#criticos');
  await expect(correcoes.getByText('O crítico primeiro, por ganho de nota')).toBeVisible();
  await expect(correcoes.getByText('SQL montado por concatenação')).toBeVisible();
  await expect(correcoes.getByText('Método longo demais')).toBeVisible();

  await page.getByRole('button', { name: /^Qualidade/ }).click();
  await expect(correcoes.getByText('Achados de Qualidade')).toBeVisible();
  await expect(correcoes.getByText('Método longo demais')).toBeVisible();
  await expect(correcoes.getByText('SQL montado por concatenação')).toBeHidden();

  await page.getByRole('button', { name: /^Qualidade/ }).click();
  await expect(correcoes.getByText('SQL montado por concatenação')).toBeVisible();

  // Do relatório para a lista completa dos achados desta auditoria.
  await correcoes.getByRole('link', { name: 'Ver todos os 6 achados' }).click();
  await expect(page).toHaveURL(/\/findings\?auditId=214$/);
  const lista = page.getByRole('region', { name: 'Lista de findings' });
  await expect(lista.getByText('SQL montado por concatenação')).toBeVisible();
  await expect(lista.getByText('Método longo demais')).toBeVisible();
});

test('gera o relatório técnico da última auditoria do sistema e o guarda na lista de gerados', async ({ page }) => {
  await mockApi(page, handlers());
  // A nova aba do relatório não passa pelo page.route: responde no contexto.
  await page.context().route('**/api/v1/audits/214/report.pdf', (route) =>
    route.fulfill({ status: 200, contentType: 'application/pdf', body: '%PDF-1.4 relatório simulado' }),
  );
  await page.goto('/reports');
  await expect(page.getByRole('heading', { name: 'Relatórios', exact: true })).toBeVisible();
  await expect(page.getByText('Nenhum relatório gerado ainda neste navegador.')).toBeVisible();

  // Sem sistema escolhido não há SBOM (só vale para um sistema, no técnico).
  await page.getByRole('button', { name: /^Técnico/ }).click();
  await expect(page.getByRole('button', { name: 'SBOM (CycloneDX)' })).toBeHidden();

  await page.getByLabel('Escolha o sistema ou todos').selectOption({ label: 'conta-corrente-api' });
  await expect(page.getByText('Usa a auditoria mais recente: #214 · nota 61.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'SBOM (CycloneDX)' })).toBeVisible();
  await page.getByRole('button', { name: 'PDF' }).click();
  await expect(page.getByRole('button', { name: 'PDF' })).toHaveAttribute('aria-pressed', 'true');

  // PDF não dispara "load" no Chromium headless: não esperar o carregamento da aba,
  // conferir a requisição que a aba nova faz.
  const [aba, pedido] = await Promise.all([
    page.waitForEvent('popup'),
    page.context().waitForEvent('request', (req) => req.url().includes('/report.pdf')),
    page.getByRole('button', { name: 'Gerar relatório' }).click(),
  ]);
  expect(pedido.frame().page()).toBe(aba);
  expect(new URL(pedido.url()).pathname).toBe('/api/v1/audits/214/report.pdf');

  const gerados = page.getByRole('region', { name: 'Relatórios gerados' });
  await expect(gerados.getByText('Técnico · auditoria #214')).toBeVisible();
  await expect(gerados.getByText('conta-corrente-api')).toBeVisible();
  await expect(gerados.getByRole('link', { name: 'Abrir' })).toHaveAttribute('href', '/api/v1/audits/214/report.pdf');

  // A lista fica neste navegador: continua lá depois de recarregar, e "Limpar lista" a esvazia.
  await page.reload();
  await expect(gerados.getByText('Técnico · auditoria #214')).toBeVisible();
  await gerados.getByRole('button', { name: 'Limpar lista' }).click();
  await expect(page.getByText('Nenhum relatório gerado ainda neste navegador.')).toBeVisible();
});

test('o relatório executivo de todos os sistemas usa o consolidado com o período escolhido', async ({ page }) => {
  await mockApi(page, handlers());
  await page.context().route('**/api/v1/reports/portfolio**', (route) =>
    route.fulfill({ status: 200, contentType: 'text/html', body: '<h1>Consolidado</h1>' }),
  );
  await page.goto('/reports');

  await page.getByLabel('Período').selectOption({ label: 'Últimos 7 dias' });
  await page.getByRole('button', { name: 'HTML' }).click();
  const [aba, pedido] = await Promise.all([
    page.waitForEvent('popup'),
    page.context().waitForEvent('request', (req) => req.url().includes('/api/v1/reports/portfolio')),
    page.getByRole('button', { name: 'Gerar relatório' }).click(),
  ]);
  expect(pedido.frame().page()).toBe(aba);
  const endereco = new URL(pedido.url());
  expect(endereco.pathname).toBe('/api/v1/reports/portfolio');
  expect(endereco.searchParams.toString()).toBe('type=executivo&format=html&days=7');

  const gerados = page.getByRole('region', { name: 'Relatórios gerados' });
  await expect(gerados.getByText('Executivo · 7 dias')).toBeVisible();
  await expect(gerados.getByText('Todos os sistemas')).toBeVisible();
});
