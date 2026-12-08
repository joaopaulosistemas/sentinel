import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { axe } from 'vitest-axe';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { RevisaoHumanaPage } from './RevisaoHumanaPage';

const REGRAS = [
  { ruleId: 'sentinel-ts-var', tool: 'opengrep', total: 12, falsePositive: 6, acceptedRisk: 0, falsePositiveRate: 0.5, needsReview: true },
  { ruleId: 'sentinel-ok', tool: 'opengrep', total: 30, falsePositive: 1, acceptedRisk: 0, falsePositiveRate: 0.03, needsReview: false },
];

const abrir = (aba = '', regras: unknown[] = []) => {
  vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify(regras), { status: 200 })));
  return render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={[`/revisao-humana${aba}`]}><RevisaoHumanaPage /></MemoryRouter>
    </QueryClientProvider>,
  );
};
const cartao = (texto: RegExp) => screen.getByText(texto).closest('li') as HTMLElement;

describe('RevisaoHumanaPage', () => {
  beforeEach(() => window.localStorage.clear());
  afterEach(() => vi.unstubAllGlobals());

  it('abre na fila de decisão, com o bloqueante primeiro e as origens como filtro', () => {
    abrir();
    expect(screen.getByRole('heading', { level: 1, name: 'Revisão humana' })).toBeInTheDocument();
    const itens = screen.getAllByRole('listitem').filter((li) => li.querySelector('strong'));
    expect(itens[0]).toHaveTextContent('Responder ao ALERTA registrado na volta 51');
    expect(screen.getByText('Bloqueia o ciclo')).toBeInTheDocument();
    for (const nome of [/^Todas \(/, /^Enxame \(10\)/, /^Ciclo e specs \(/, /^Auditorias \(/, /^Operação \(/]) expect(screen.getByRole('button', { name: nome })).toBeInTheDocument();
  });

  it('filtra por origem e só bloqueantes', () => {
    abrir();
    fireEvent.click(screen.getByRole('button', { name: /^Enxame \(/ }));
    expect(screen.queryByText(/Responder ao ALERTA/)).toBeNull();
    expect(screen.getByText(/L-040 · PUT \/settings/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /^Todas \(/ }));
    fireEvent.click(screen.getByLabelText('Só bloqueantes'));
    expect(screen.getAllByRole('listitem').filter((li) => li.querySelector('strong'))).toHaveLength(1);
  });

  it('aprovar uma proposta do enxame a tira da fila e entrega o comando pronto', () => {
    abrir();
    fireEvent.click(within(cartao(/L-040 · PUT \/settings/)).getByRole('button', { name: 'Aprovar' }));
    expect(screen.queryByText(/L-040 · PUT \/settings/)).toBeNull();
    fireEvent.click(screen.getByRole('tab', { name: 'Decididos' }));
    expect(screen.getByText('python -m enxame aprovar L-040')).toBeInTheDocument();
    expect(window.localStorage.getItem('sentinel.revisao-humana.v2')).toContain('L-040');
  });

  it('baixa decisoes-humanas.json com a decisão e o comando do enxame', async () => {
    let blob: Blob | null = null;
    window.URL.createObjectURL = vi.fn((b: Blob | MediaSource) => {
      blob = b as Blob;
      return 'blob:x';
    });
    window.URL.revokeObjectURL = vi.fn();
    abrir();
    fireEvent.click(within(cartao(/L-040 · /)).getByRole('button', { name: 'Aprovar' }));
    fireEvent.click(screen.getByRole('tab', { name: 'Decididos' }));
    fireEvent.click(screen.getByRole('button', { name: 'Baixar decisoes-humanas.json' }));
    expect(blob).not.toBeNull();
    const dados = JSON.parse(await (blob as unknown as Blob).text()) as { versao: number; decisoes: { id: string; comando?: string }[] };
    expect(dados.versao).toBe(1);
    expect(dados.decisoes).toEqual([expect.objectContaining({ id: 'L-040', comando: 'python -m enxame aprovar L-040' })]);
  });

  it('na amostra o veredito do agente fica oculto até a pessoa marcar, e o modo às cegas pode ser desligado', () => {
    abrir();
    fireEvent.click(screen.getByRole('tab', { name: 'Revisão por amostragem' }));
    const linha = () => screen.getAllByRole('row')[1];
    expect(within(linha()).getByText('oculto')).toBeInTheDocument();
    fireEvent.click(screen.getByLabelText('Veredito do agente às cegas'));
    expect(within(linha()).queryByText('oculto')).toBeNull();
    fireEvent.click(screen.getByLabelText('Veredito do agente às cegas'));
    fireEvent.click(within(linha()).getByRole('button', { name: 'Verdadeiro' }));
    fireEvent.click(screen.getByRole('button', { name: 'Todos' }));
    expect(within(linha()).queryByText('oculto')).toBeNull();
    expect(within(screen.getAllByRole('row')[2]).getByText('oculto')).toBeInTheDocument();
  });

  it('uma regra em Revisar vira pedido real da origem Auditorias', async () => {
    abrir('', REGRAS);
    expect(await screen.findByText('Conferir a amostra da regra sentinel-ts-var')).toBeInTheDocument();
    expect(screen.queryByText('Conferir a amostra da regra sentinel-ok')).toBeNull();
    expect(screen.queryByText('Exemplo')).toBeNull();
    expect(screen.getByRole('button', { name: /^Auditorias \(2\)/ })).toBeInTheDocument();
  });

  it('com o nome preenchido, marcar um veredito grava no servidor; sem nome fica só no navegador', async () => {
    const chamadas: { url: string; metodo: string; corpo: string }[] = [];
    abrir('', []);
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      chamadas.push({ url: String(url), metodo: init?.method ?? 'GET', corpo: String(init?.body ?? '') });
      return new Response(JSON.stringify({ id: 1 }), { status: 200 });
    }));
    fireEvent.click(screen.getByRole('tab', { name: 'Revisão por amostragem' }));
    const linha = () => screen.getAllByRole('row')[1];
    fireEvent.click(within(linha()).getByRole('button', { name: 'Verdadeiro' }));
    expect(chamadas.filter((c) => c.metodo === 'PUT')).toEqual([]);
    fireEvent.change(screen.getByLabelText('Seu nome (para gravar no servidor)'), { target: { value: 'maria' } });
    fireEvent.click(within(linha()).getByRole('button', { name: 'Falso positivo' }));
    expect(await screen.findByText('Veredito gravado no servidor.')).toBeInTheDocument();
    const put = chamadas.filter((c) => c.metodo === 'PUT');
    expect(put).toHaveLength(1);
    expect(put[0].url).toContain('/api/v1/reviews/verdicts');
    expect(JSON.parse(put[0].corpo)).toMatchObject({ reviewer: 'maria', verdict: 'FALSE_POSITIVE' });
  });

  it('desmarcar com o nome preenchido apaga o veredito no servidor', async () => {
    const chamadas: { url: string; metodo: string }[] = [];
    abrir('', []);
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      chamadas.push({ url: String(url), metodo: init?.method ?? 'GET' });
      return init?.method === 'DELETE' ? new Response(null, { status: 204 }) : new Response(JSON.stringify({ id: 1 }), { status: 200 });
    }));
    fireEvent.click(screen.getByRole('tab', { name: 'Revisão por amostragem' }));
    fireEvent.change(screen.getByLabelText('Seu nome (para gravar no servidor)'), { target: { value: 'maria' } });
    const botao = () => within(screen.getAllByRole('row')[1]).getByRole('button', { name: 'Falso positivo' });
    fireEvent.click(botao());
    expect(await screen.findByText('Veredito gravado no servidor.')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Todos' }));
    fireEvent.click(botao());
    expect(await screen.findByText('Veredito removido do servidor.')).toBeInTheDocument();
    const del = chamadas.filter((c) => c.metodo === 'DELETE');
    expect(del).toHaveLength(1);
    expect(del[0].url).toContain('/api/v1/reviews/verdicts?');
    expect(del[0].url).toContain('reviewer=maria');
    expect(del[0].url).toContain('lineNumber=');
  });

  it('se o servidor recusar, a pessoa é avisada e a marcação continua no navegador', async () => {
    abrir('', []);
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ error: 'x' }), { status: 500 })));
    fireEvent.click(screen.getByRole('tab', { name: 'Revisão por amostragem' }));
    fireEvent.change(screen.getByLabelText('Seu nome (para gravar no servidor)'), { target: { value: 'maria' } });
    const linha = screen.getAllByRole('row')[1];
    fireEvent.click(within(linha).getByRole('button', { name: 'Verdadeiro' }));
    expect(await screen.findByText(/Não consegui gravar no servidor/)).toBeInTheDocument();
    expect(window.localStorage.getItem('sentinel.revisao-humana.v2')).toContain('"VP"');
  });

  it('sorteia 20 pendentes de forma reprodutível pela semente e limpa o sorteio', () => {
    abrir();
    fireEvent.click(screen.getByRole('tab', { name: 'Revisão por amostragem' }));
    const locais = () => screen.getAllByRole('row').slice(1).map((r) => r.textContent);
    fireEvent.change(screen.getByLabelText('Semente do sorteio'), { target: { value: '5202' } });
    fireEvent.click(screen.getByRole('button', { name: 'Sortear 20 pendentes' }));
    expect(locais()).toHaveLength(20);
    expect(screen.getByText(/sorteio com semente 5202/)).toBeInTheDocument();
    const primeira = locais();
    fireEvent.click(screen.getByRole('button', { name: 'Sortear 20 pendentes' }));
    expect(locais()).toEqual(primeira);
    fireEvent.change(screen.getByLabelText('Semente do sorteio'), { target: { value: '7' } });
    fireEvent.click(screen.getByRole('button', { name: 'Sortear 20 pendentes' }));
    expect(locais()).not.toEqual(primeira);
    fireEvent.click(screen.getByRole('button', { name: 'Limpar sorteio' }));
    expect(locais().length).toBeGreaterThan(20);
  });

  it('o pedido de uma regra traz o que as pessoas já conferiram, vindo do resumo do servidor', async () => {
    vi.stubGlobal('fetch', vi.fn(async (url: string) =>
      new Response(JSON.stringify(String(url).includes('/reviews/verdicts/summary')
        ? [{ ruleId: 'sentinel-ts-var', total: 5, truePositive: 3, falsePositive: 1, unsure: 1, falsePositiveRate: 0.25 }]
        : REGRAS), { status: 200 })));
    render(
      <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
        <MemoryRouter initialEntries={['/revisao-humana']}><RevisaoHumanaPage /></MemoryRouter>
      </QueryClientProvider>,
    );
    expect(await screen.findByText(/Já conferido por pessoas: 1 de 4 não procedem \(25%\)\./)).toBeInTheDocument();
  });

  it('a aba Vereditos por regra mostra o resumo do servidor', async () => {
    vi.stubGlobal('fetch', vi.fn(async (url: string) =>
      new Response(JSON.stringify(String(url).includes('/reviews/verdicts/summary')
        ? [{ ruleId: 'sentinel-ts-var', total: 5, truePositive: 3, falsePositive: 1, unsure: 1, falsePositiveRate: 0.25 }]
        : REGRAS), { status: 200 })));
    render(
      <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
        <MemoryRouter initialEntries={['/revisao-humana?aba=vereditos']}><RevisaoHumanaPage /></MemoryRouter>
      </QueryClientProvider>,
    );
    expect(await screen.findByRole('rowheader', { name: 'sentinel-ts-var' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Vereditos por regra' })).toHaveAttribute('aria-selected', 'true');
  });

  it('rejeitar exige o motivo e o coloca no comando', () => {
    abrir();
    const c = cartao(/L-044 · /);
    fireEvent.click(within(c).getByRole('button', { name: 'Rejeitar…' }));
    fireEvent.click(within(c).getByRole('button', { name: 'Confirmar rejeição' }));
    expect(within(c).getByRole('alert')).toHaveTextContent('Escreva o motivo antes de confirmar.');
    fireEvent.change(within(c).getByLabelText('Motivo da rejeição'), { target: { value: 'sem teste' } });
    fireEvent.click(within(c).getByRole('button', { name: 'Confirmar rejeição' }));
    fireEvent.click(screen.getByRole('tab', { name: 'Decididos' }));
    expect(screen.getByText('python -m enxame rejeitar L-044 --motivo "sem teste"')).toBeInTheDocument();
  });

  it('decisão do ciclo pede o registro por escrito e pode ser desfeita', () => {
    abrir();
    const c = cartao(/Responder ao ALERTA/);
    fireEvent.click(within(c).getByRole('button', { name: 'Registrar decisão…' }));
    fireEvent.change(within(c).getByLabelText('O que foi decidido'), { target: { value: 'seguir com validação maior' } });
    fireEvent.click(within(c).getByRole('button', { name: 'Registrar' }));
    expect(screen.queryByText(/Responder ao ALERTA/)).toBeNull();
    fireEvent.click(screen.getByRole('tab', { name: 'Decididos' }));
    fireEvent.click(screen.getByRole('button', { name: 'Desfazer' }));
    fireEvent.click(screen.getByRole('tab', { name: 'Fila de decisão' }));
    expect(screen.getByText(/Responder ao ALERTA/)).toBeInTheDocument();
  });

  it('pedido de conferência leva à amostragem, e o veredito atualiza o placar na hora', () => {
    abrir();
    fireEvent.click(within(cartao(/Conferir 60 achados/)).getByRole('button', { name: 'Conferir amostra' }));
    const grupo = screen.getAllByRole('group', { name: /^Veredito para/ })[0];
    fireEvent.click(within(grupo).getByRole('button', { name: 'Falso positivo' }));
    expect(screen.getByText('1 / 100')).toBeInTheDocument();
    expect(screen.getByText(/Concordância agente × pessoa: (0|100)%/)).toBeInTheDocument();
  });

  it('marcar de novo o mesmo veredito desfaz a marcação', () => {
    abrir('?aba=amostra');
    fireEvent.click(screen.getByRole('button', { name: 'Todos' }));
    const primeiro = () => within(screen.getAllByRole('group', { name: /^Veredito para/ })[0]).getByRole('button', { name: 'Verdadeiro' });
    fireEvent.click(primeiro());
    expect(screen.getByText('1 / 100')).toBeInTheDocument();
    fireEvent.click(primeiro());
    expect(screen.getByText('0 / 100')).toBeInTheDocument();
  });

  it('o relatório reflete as marcações e oferece copiar e baixar', () => {
    abrir('?aba=amostra');
    fireEvent.click(within(screen.getAllByRole('group', { name: /^Veredito para/ })[0]).getByRole('button', { name: 'Dúvida' }));
    fireEvent.click(screen.getByRole('tab', { name: 'Relatório e subsídios' }));
    expect(screen.getByRole('button', { name: 'Copiar relatório' })).toBeInTheDocument();
    expect(screen.getByLabelText('Relatório gerado').textContent).toContain('conferidos por pessoa: 1');
  });

  it('funciona mesmo sem armazenamento no navegador', () => {
    const original = Storage.prototype.setItem;
    Storage.prototype.setItem = () => { throw new Error('bloqueado'); };
    try {
      abrir();
      fireEvent.click(within(cartao(/L-040 · PUT \/settings/)).getByRole('button', { name: 'Aprovar' }));
      expect(screen.queryByText(/L-040 · PUT \/settings/)).toBeNull();
    } finally {
      Storage.prototype.setItem = original;
    }
  });

  it('não tem violações de acessibilidade em nenhuma das abas', async () => {
    for (const aba of ['', '?aba=decididos', '?aba=amostra', '?aba=vereditos', '?aba=relatorio']) {
      const { container, unmount } = abrir(aba);
      expect((await axe(container)).violations).toEqual([]);
      unmount();
    }
  });
});
