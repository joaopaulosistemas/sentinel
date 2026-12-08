import { describe, expect, it } from 'vitest';
import { INTERVENCOES } from './intervencoes';
import { MIN_REVISADOS, aplicar, gerarRelatorio, linhasMarkdown, regrasParaCorrigir, resumir } from './revisao';
import type { ILinha } from './revisao';
import dados from './dados.gerados.json';

const l = (id: number, agente: string, humano: ILinha['humano'] = '', regra = 'r1'): ILinha => ({
  id, rodada: '2026-10-22 (Java)', repo: 'o/r', regra, severidade: 'HIGH', local: 'A.java:1', url: 'https://x/A.java#L1', agente, humano,
});

describe('resumir', () => {
  it('sem veredito humano a concordância não é calculável', () => {
    const r = resumir([l(1, 'VP'), l(2, 'FP')]);
    expect(r).toMatchObject({ revisadas: 0, pendentes: 2, taxa: null, situacao: 'sem-revisao', faltam: MIN_REVISADOS });
  });
  it('só conta as linhas preenchidas e lista as divergências', () => {
    const r = resumir([l(1, 'VP', 'VP'), l(2, 'FP', 'VP'), l(3, 'VP')]);
    expect(r.revisadas).toBe(2);
    expect(r.taxa).toBe(0.5);
    expect(r.divergentes.map((x) => x.id)).toEqual([2]);
    expect(r.situacao).toBe('abaixo-do-minimo');
  });
  it('concordância boa com amostra pequena ainda não libera o placar', () => {
    expect(resumir([l(1, 'VP', 'VP'), l(2, 'FP', 'FP')]).situacao).toBe('amostra-pequena');
  });
  it('60 conferidos com 80% ou mais atinge o critério', () => {
    const linhas = Array.from({ length: 60 }, (_, i) => l(i + 1, 'VP', i < 12 ? 'FP' : 'VP'));
    const r = resumir(linhas);
    expect(r.taxa).toBe(0.8);
    expect(r.situacao).toBe('ok');
    expect(r.faltam).toBe(0);
  });
});

describe('regrasParaCorrigir', () => {
  it('ordena por divergências e ignora regras sem problema', () => {
    const r = regrasParaCorrigir([l(1, 'VP', 'FP', 'a'), l(2, 'VP', 'FP', 'b'), l(3, 'VP', 'FP', 'b'), l(4, 'VP', 'VP', 'c')]);
    expect(r.map((x) => x.regra)).toEqual(['b', 'a']);
    expect(r[0]).toMatchObject({ divergentes: 2, falsosPositivos: 2 });
  });
});

describe('aplicar e exportar', () => {
  it('as marcações da tela sobrepõem a base sem alterá-la', () => {
    const base = [l(1, 'VP'), l(2, 'FP', 'FP')];
    const novo = aplicar(base, { 1: 'VP' });
    expect(novo.map((x) => x.humano)).toEqual(['VP', 'FP']);
    expect(base[0].humano).toBe('');
  });
  it('a linha exportada mantém o formato da tabela do .md e é lida pelo mesmo critério do script', () => {
    const linha = linhasMarkdown([l(1, 'FP', 'VP')]);
    expect(linha).toBe('| 2026-10-22 (Java) | o/r | `r1` (HIGH) | [A.java:1](https://x/A.java#L1) | FP | VP | |');
    expect(linha.startsWith('| 20')).toBe(true);
  });
});

describe('gerarRelatorio', () => {
  it('mostra concordância, divergências e o que continua aberto', () => {
    const texto = gerarRelatorio({ linhas: [l(1, 'VP', 'FP', 'sentinel-sql-injection')], intervencoes: INTERVENCOES, feitos: ['protecao-main'], data: '2026-12-07' });
    expect(texto).toContain('0/1 = 0%');
    expect(texto).toContain('### Divergências');
    expect(texto).toContain('`sentinel-sql-injection`: 1 conferidos, 1 divergentes');
    expect(texto).toContain('Aprovar a lista de código real');
    expect(texto).not.toContain('Aplicar no GitHub a proteção');
  });
  it('sem veredito diz que a precisão segue sem prova externa', () => {
    const texto = gerarRelatorio({ linhas: [l(1, 'VP')], intervencoes: [], feitos: [], data: '2026-12-07' });
    expect(texto).toContain('não calculável');
    expect(texto).toContain('Nenhuma intervenção aberta');
  });
});

describe('dados gerados dos .md', () => {
  it('trazem as 100 linhas da amostra, todas com veredito do agente e nenhuma da pessoa', () => {
    expect(dados.amostra).toHaveLength(100);
    expect(dados.amostra.every((x) => ['VP', 'FP', '?'].includes(x.agente) && x.humano === '' && x.url.startsWith('https://'))).toBe(true);
  });
  it('o catálogo de intervenções tem ids únicos', () => {
    expect(new Set(INTERVENCOES.map((i) => i.id)).size).toBe(INTERVENCOES.length);
  });
});
