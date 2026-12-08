import { render, screen } from '@testing-library/react';
import { axe } from 'vitest-axe';
import { describe, expect, it } from 'vitest';
import type { IRuleQuality, IRuleVerdictSummary } from '../../types';
import { Vereditos, linhasDeVereditos } from './Vereditos';

const v = (ruleId: string, truePositive: number, falsePositive: number, unsure = 0): IRuleVerdictSummary => ({
  ruleId, total: truePositive + falsePositive + unsure, truePositive, falsePositive, unsure, falsePositiveRate: 0,
});
const regra = (ruleId: string, falsePositiveRate: number): IRuleQuality => ({ ruleId, tool: null, total: 10, falsePositive: 0, acceptedRisk: 0, falsePositiveRate, needsReview: false });

describe('linhasDeVereditos', () => {
  it('calcula a taxa conferida sem contar dúvida e junta a taxa do time', () => {
    const [a] = linhasDeVereditos([v('r1', 3, 1, 2)], [regra('r1', 0.5)]);
    expect(a).toMatchObject({ procede: 3, naoProcede: 1, duvida: 2, taxaConferida: 0.25, taxaDoTime: 0.5 });
  });
  it('só dúvida não tem taxa; regra fora do Ranking não tem taxa do time', () => {
    const [a] = linhasDeVereditos([v('r1', 0, 0, 4)], []);
    expect(a.taxaConferida).toBeNull();
    expect(a.taxaDoTime).toBeNull();
  });
  it('maior taxa conferida primeiro, sem taxa por último, desempate pelo nome', () => {
    const r = linhasDeVereditos([v('c', 0, 0, 1), v('b', 1, 1), v('a', 1, 1), v('d', 0, 2)], undefined);
    expect(r.map((l) => l.ruleId)).toEqual(['d', 'a', 'b', 'c']);
  });
});

describe('Vereditos', () => {
  const props = { regras: [regra('r1', 0.4)], carregando: false, erro: false };
  it('mostra a tabela com os números e passa no axe', async () => {
    const { container } = render(<Vereditos {...props} vereditos={[v('r1', 3, 1, 2)]} />);
    expect(screen.getByRole('rowheader', { name: 'r1' })).toBeInTheDocument();
    expect(screen.getByText('25%')).toBeInTheDocument();
    expect(screen.getByText('40%')).toBeInTheDocument();
    expect((await axe(container)).violations).toEqual([]);
  });
  it('explica o que fazer quando ainda não há vereditos', () => {
    render(<Vereditos {...props} vereditos={[]} />);
    expect(screen.getByText(/Nenhum veredito gravado ainda/)).toBeInTheDocument();
  });
  it('avisa no carregamento e no erro', () => {
    const { rerender } = render(<Vereditos {...props} vereditos={undefined} carregando />);
    expect(screen.getByRole('status')).toHaveTextContent('Carregando');
    rerender(<Vereditos {...props} vereditos={undefined} erro />);
    expect(screen.getByRole('alert')).toHaveTextContent('Não consegui ler');
  });
});
