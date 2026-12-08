import { describe, expect, it } from 'vitest';
import { construirArquivoDecisoes, textoArquivoDecisoes } from './decisoes';
import type { IPedido } from './pedidos';

const base = { tipo: 't', titulo: 'x', detalhe: '', bloqueante: false, impacto: '', idadeH: null, alertas: [] };
const enxame: IPedido = { ...base, id: 'L-040', origem: 'enxame', comandos: { aprovar: 'python -m enxame aprovar L-040', rejeitar: (m) => `python -m enxame rejeitar L-040 --motivo "${m}"` } };
const ciclo: IPedido = { ...base, id: 'protecao-main', origem: 'ciclo' };
const exemplo: IPedido = { ...base, id: 'fp-exemplo', origem: 'auditoria', exemplo: true };
const AGORA = new Date('2026-12-07T22:00:00Z');

describe('construirArquivoDecisoes', () => {
  it('traz o comando do enxame para aprovado e rejeitado com o motivo', () => {
    const a = construirArquivoDecisoes([enxame], { 'L-040': { tipo: 'rejeitado', nota: 'sem teste', em: '2026-12-07T10:00:00Z' } }, AGORA);
    expect(a.decisoes[0].comando).toBe('python -m enxame rejeitar L-040 --motivo "sem teste"');
    const b = construirArquivoDecisoes([enxame], { 'L-040': { tipo: 'aprovado', nota: '', em: '2026-12-07T10:00:00Z' } }, AGORA);
    expect(b.decisoes[0].comando).toBe('python -m enxame aprovar L-040');
  });

  it('não põe comando em decisão registrada nem em pedido sem comando', () => {
    const a = construirArquivoDecisoes([enxame, ciclo], { 'L-040': { tipo: 'registrado', nota: 'ok', em: '2026-12-07T10:00:00Z' }, 'protecao-main': { tipo: 'registrado', nota: 'feito', em: '2026-12-07T11:00:00Z' } }, AGORA);
    expect(a.decisoes.every((d) => d.comando === undefined)).toBe(true);
  });

  it('ignora pedidos de exemplo e ids que não existem mais', () => {
    const a = construirArquivoDecisoes([exemplo], { 'fp-exemplo': { tipo: 'aprovado', nota: '', em: '2026-12-07T10:00:00Z' }, fantasma: { tipo: 'aprovado', nota: '', em: '2026-12-07T10:00:00Z' } }, AGORA);
    expect(a.decisoes).toEqual([]);
  });

  it('ordena pela data da decisão e termina com quebra de linha', () => {
    const a = construirArquivoDecisoes([enxame, ciclo], { 'protecao-main': { tipo: 'registrado', nota: 'b', em: '2026-12-07T12:00:00Z' }, 'L-040': { tipo: 'aprovado', nota: '', em: '2026-12-07T09:00:00Z' } }, AGORA);
    expect(a.decisoes.map((d) => d.id)).toEqual(['L-040', 'protecao-main']);
    expect(a.geradoEm).toBe('2026-12-07T22:00:00.000Z');
    expect(textoArquivoDecisoes(a).endsWith('}\n')).toBe(true);
  });
});
