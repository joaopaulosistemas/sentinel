import { describe, expect, it } from 'vitest';
import dados from './dados.gerados.json';
import { INTERVENCOES } from './intervencoes';
import type { IRuleQuality } from '../../types';
import { construirPedidos, ordenar, pedidosDeAuditorias, pedidosDoEnxame, textoIdade } from './pedidos';
import type { IDadosEnxame, IPedido } from './pedidos';

const enxame = dados.enxame as IDadosEnxame;
const base = (over: Partial<IPedido>): IPedido => ({ id: 'x', origem: 'enxame', tipo: 't', titulo: 't', detalhe: '', bloqueante: false, impacto: '', idadeH: null, alertas: [], ...over });

describe('pedidosDoEnxame', () => {
  it('cada proposta do stage vira um pedido com os comandos do enxame', () => {
    const p = pedidosDoEnxame(enxame).find((x) => x.id === 'L-040');
    expect(p?.comandos?.aprovar).toBe('python -m enxame aprovar L-040');
    expect(p?.comandos?.rejeitar('falta teste "x"')).toBe(`python -m enxame rejeitar L-040 --motivo "falta teste 'x'"`);
  });
  it('métrica sem número e itens não verificados viram alertas', () => {
    const p = pedidosDoEnxame(enxame).find((x) => x.id === 'L-040');
    expect(p?.alertas).toEqual(expect.arrayContaining(['6 métricas sem número', 'Há itens declarados como não verificados']));
  });
  it('a idade é medida até o momento em que o estado do enxame foi gerado', () => {
    const idade = pedidosDoEnxame(enxame).find((x) => x.id === 'L-040')?.idadeH;
    expect(idade).toBe(Math.round((Date.parse(enxame.geradoEm) - Date.parse(enxame.stage[0].entrouEm)) / 36e5));
  });
  it('sem o clone do enxame não há pedidos dele e o resto da fila continua', () => {
    expect(pedidosDoEnxame(null)).toEqual([]);
    expect(construirPedidos(null, INTERVENCOES).length).toBeGreaterThan(0);
  });
  it('as melhorias propostas também entram na fila', () => {
    expect(pedidosDoEnxame(enxame).filter((p) => p.tipo === 'Aprovar melhoria do enxame').map((p) => p.id)).toEqual(['M-001', 'M-002']);
  });
});

describe('ordenar e construirPedidos', () => {
  it('bloqueante primeiro, depois quem espera mais; sem data por último', () => {
    const r = ordenar([base({ id: 'b', idadeH: 5 }), base({ id: 'c' }), base({ id: 'a', idadeH: 50 }), base({ id: 'z', bloqueante: true })]);
    expect(r.map((p) => p.id)).toEqual(['z', 'a', 'b', 'c']);
  });
  it('o alerta da volta 51 abre a fila como bloqueante e os ids são únicos', () => {
    const todos = construirPedidos(enxame, INTERVENCOES);
    expect(todos[0].id).toBe('alerta-volta-51');
    expect(todos[0].bloqueante).toBe(true);
    expect(new Set(todos.map((p) => p.id)).size).toBe(todos.length);
  });
  it('só as regras em "Revisar" viram pedido de conferência, com os números reais no detalhe', () => {
    const regra = (over: Partial<IRuleQuality>): IRuleQuality => ({ ruleId: 'r', tool: null, total: 10, falsePositive: 5, acceptedRisk: 0, falsePositiveRate: 0.5, needsReview: true, ...over });
    const ps = pedidosDeAuditorias([regra({ ruleId: 'sentinel-ts-var' }), regra({ ruleId: 'ok', needsReview: false, falsePositiveRate: 0.1 })]);
    expect(ps.map((p) => p.id)).toEqual(['fp-sentinel-ts-var']);
    expect(ps[0].detalhe).toContain('5 de 10');
    expect(ps[0].detalhe).toContain('50%');
    expect(ps[0].exemplo).toBeUndefined();
    expect(ps[0].abaDeTrabalho).toBe('amostra');
  });
  it('quando já há vereditos humanos da regra, o detalhe traz o que foi conferido', () => {
    const regra: IRuleQuality = { ruleId: 'r1', tool: null, total: 10, falsePositive: 5, acceptedRisk: 0, falsePositiveRate: 0.5, needsReview: true };
    const v = { ruleId: 'r1', total: 5, truePositive: 3, falsePositive: 1, unsure: 1, falsePositiveRate: 0.25 };
    expect(pedidosDeAuditorias([regra], [v])[0].detalhe).toContain('Já conferido por pessoas: 1 de 4 não procedem (25%).');
    expect(pedidosDeAuditorias([regra], [{ ...v, truePositive: 0, falsePositive: 0, unsure: 5 }])[0].detalhe).not.toContain('Já conferido');
    expect(pedidosDeAuditorias([regra])[0].detalhe).not.toContain('Já conferido');
  });
  it('sem dado da API não há pedido de auditoria inventado', () => {
    expect(pedidosDeAuditorias(undefined)).toEqual([]);
    expect(construirPedidos(enxame, INTERVENCOES).filter((p) => p.id.startsWith('fp-'))).toEqual([]);
  });
});

describe('textoIdade', () => {
  it('escreve a espera em horas ou dias', () => {
    expect([textoIdade(null), textoIdade(0), textoIdade(6), textoIdade(47), textoIdade(72)]).toEqual(['sem data', 'menos de 1 h', '6 h', '47 h', '3 dias']);
  });
});
