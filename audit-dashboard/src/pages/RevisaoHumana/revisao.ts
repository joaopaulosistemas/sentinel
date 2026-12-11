/*
 * PROTÓTIPO · Revisão humana. Lógica pura da tela: concordância agente × pessoa, resumo por regra, relatório em Markdown.
 * A regra de conta é a mesma de scripts/concordancia-revisao.py (só entram as linhas que a pessoa preencheu; mínimo 80%).
 */
export type Veredito = 'VP' | 'FP' | '?';

export interface ILinha {
  id: number;
  rodada: string;
  repo: string;
  regra: string;
  severidade: string;
  local: string;
  url: string;
  agente: string;
  humano: '' | Veredito;
}

/** Mínimo de achados conferidos por uma pessoa e concordância mínima (PLACAR.md, eixos 2 e 10; spec 003, SC-008). */
export const MIN_REVISADOS = 60;
export const MIN_CONCORDANCIA = 0.8;

export type Decisoes = Record<number, Veredito>;

export function aplicar(base: ILinha[], decisoes: Decisoes): ILinha[] {
  return base.map((l) => ({ ...l, humano: decisoes[l.id] ?? l.humano }));
}

interface IResumo {
  total: number;
  revisadas: number;
  pendentes: number;
  iguais: number;
  divergentes: ILinha[];
  /** null enquanto ninguém revisou nada */
  taxa: number | null;
  /** quantos ainda faltam para chegar a MIN_REVISADOS */
  faltam: number;
  situacao: 'sem-revisao' | 'amostra-pequena' | 'abaixo-do-minimo' | 'ok';
}

export function resumir(linhas: ILinha[]): IResumo {
  const feitas = linhas.filter((l) => l.humano !== '');
  const divergentes = feitas.filter((l) => l.humano !== l.agente);
  const iguais = feitas.length - divergentes.length;
  const taxa = feitas.length > 0 ? iguais / feitas.length : null;
  const faltam = Math.max(0, MIN_REVISADOS - feitas.length);
  let situacao: IResumo['situacao'] = 'ok';
  if (taxa === null) situacao = 'sem-revisao';
  else if (taxa < MIN_CONCORDANCIA) situacao = 'abaixo-do-minimo';
  else if (faltam > 0) situacao = 'amostra-pequena';
  return { total: linhas.length, revisadas: feitas.length, pendentes: linhas.length - feitas.length, iguais, divergentes, taxa, faltam, situacao };
}

interface IPorRegra {
  regra: string;
  revisadas: number;
  divergentes: number;
  /** Quantas a pessoa marcou como falso positivo (a regra precisa ser revista no precisao.md) */
  falsosPositivos: number;
}

/** Regras com divergência ou falso positivo confirmado, as primeiras a corrigir. */
export function regrasParaCorrigir(linhas: ILinha[]): IPorRegra[] {
  const mapa = new Map<string, IPorRegra>();
  for (const linha of linhas) {
    if (linha.humano === '') continue;
    const regra = mapa.get(linha.regra) ?? { regra: linha.regra, revisadas: 0, divergentes: 0, falsosPositivos: 0 };
    regra.revisadas += 1;
    if (linha.humano !== linha.agente) regra.divergentes += 1;
    if (linha.humano === 'FP') regra.falsosPositivos += 1;
    mapa.set(linha.regra, regra);
  }
  return [...mapa.values()].filter((r) => r.divergentes > 0 || r.falsosPositivos > 0).sort((a, b) => b.divergentes - a.divergentes || b.falsosPositivos - a.falsosPositivos || a.regra.localeCompare(b.regra));
}

/** Linhas da tabela de docs/evolucao/revisao-humana.md já com a coluna da pessoa preenchida (para colar no arquivo). */
export function linhasMarkdown(linhas: ILinha[]): string {
  return linhas
    .map((l) => `| ${l.rodada} | ${l.repo} | \`${l.regra}\` (${l.severidade}) | [${l.local}](${l.url}) | ${l.agente} | ${l.humano} | |`)
    .join('\n');
}

type Esforco = 'minutos' | 'meia hora' | 'decisão' | 'horas';

export interface IIntervencao {
  id: string;
  categoria: Categoria;
  titulo: string;
  porque: string;
  /** Arquivo em que o pedido está escrito */
  origem: string;
  /** O que fica parado enquanto isso não for feito */
  bloqueia: string;
  esforco: Esforco;
}

type Categoria = 'amostragem' | 'autorizacao' | 'decisao' | 'operacao';

const CATEGORIAS: Record<Categoria, { nome: string; ajuda: string }> = {
  amostragem: { nome: 'Revisão por amostragem', ajuda: 'Só uma pessoa confirma se o achado é verdadeiro. Sem isso, a precisão é a palavra do próprio agente.' },
  autorizacao: { nome: 'Autorizações (⚠️)', ajuda: 'O agente prepara tudo e para: mexe em .github/, segredos, lista de repositórios ou no conjunto reservado.' },
  decisao: { nome: 'Decisões de estratégia', ajuda: 'Escolhas de produto e de caminho que o agente não toma sozinho.' },
  operacao: { nome: 'Operação', ajuda: 'Coisas que o ambiente do agente não alcança (apagar branch remota, trocar chave).' },
};

interface IRelatorioEntrada {
  linhas: ILinha[];
  intervencoes: IIntervencao[];
  feitos: string[];
  data: string;
}

/** Relatório de subsídios: o que foi decidido, o que corrigir no precisao.md e o que continua bloqueado. */
export function gerarRelatorio({ linhas, intervencoes, feitos, data }: IRelatorioEntrada): string {
  const resumo = resumir(linhas);
  const abertos = intervencoes.filter((intervencao) => !feitos.includes(intervencao.id));
  const pct = (fracao: number | null) => (fracao === null ? 'n/d' : `${Math.round(fracao * 100)}%`);
  const out: string[] = [];
  out.push(`# Revisão humana · subsídios para a evolução do Sentinel`, '', `Gerado em ${data} pela tela Revisão humana (protótipo). Fonte: docs/evolucao/revisao-humana.md, PLACAR.md, estado.json e specs.`, '');
  out.push('## 1. Revisão por amostragem', '');
  out.push(`- Achados na amostra: ${resumo.total}; conferidos por pessoa: ${resumo.revisadas}; pendentes: ${resumo.pendentes}.`);
  out.push(`- Meta do PLACAR (eixos 2 e 10): ${MIN_REVISADOS} conferidos e concordância ≥ ${Math.round(MIN_CONCORDANCIA * 100)}%. Faltam ${resumo.faltam} conferidos.`);
  out.push(`- Concordância agente × pessoa: ${resumo.taxa === null ? 'não calculável (nenhum veredito humano)' : `${resumo.iguais}/${resumo.revisadas} = ${pct(resumo.taxa)}`}.`);
  const veredito: Record<IResumo['situacao'], string> = {
    'sem-revisao': 'Nenhum veredito humano: a precisão do precisao.md segue sem prova externa.',
    'amostra-pequena': 'Concordância boa, mas a amostra ainda é pequena para mexer no placar.',
    'abaixo-do-minimo': 'Abaixo do mínimo: ler o precisao.md com desconfiança e corrigir as linhas divergentes abaixo.',
    ok: 'Critério de amostra e de concordância atingido: os eixos 2 e 10 podem ser reavaliados na próxima volta.',
  };
  out.push(`- Leitura: ${veredito[resumo.situacao]}`, '');
  if (resumo.divergentes.length > 0) {
    out.push('### Divergências (agente × pessoa)', '', '| Repositório | Regra | Local | Agente | Pessoa |', '| --- | --- | --- | --- | --- |');
    for (const l of resumo.divergentes) out.push(`| ${l.repo} | \`${l.regra}\` | [${l.local}](${l.url}) | ${l.agente} | ${l.humano} |`);
    out.push('');
  }
  const regras = regrasParaCorrigir(linhas);
  if (regras.length > 0) {
    out.push('### Regras a corrigir no precisao.md', '', ...regras.map((x) => `- \`${x.regra}\`: ${x.revisadas} conferidos, ${x.divergentes} divergentes, ${x.falsosPositivos} falsos positivos confirmados.`), '');
  }
  out.push('## 2. Intervenções humanas abertas', '');
  if (abertos.length === 0) out.push('Nenhuma intervenção aberta.', '');
  for (const cat of Object.keys(CATEGORIAS) as Categoria[]) {
    const lista = abertos.filter((i) => i.categoria === cat);
    if (lista.length === 0) continue;
    out.push(`### ${CATEGORIAS[cat].nome}`, '', ...lista.map((i) => `- [ ] **${i.titulo}** (${i.esforco}). ${i.porque} Bloqueia: ${i.bloqueia}. Origem: \`${i.origem}\`.`), '');
  }
  out.push('## 3. Próximo passo sugerido', '');
  out.push(resumo.revisadas < MIN_REVISADOS ? `Conferir mais ${resumo.faltam} achados na aba "Revisão por amostragem" (os com severidade HIGH primeiro) e colar as linhas atualizadas em docs/evolucao/revisao-humana.md; depois rodar scripts/concordancia-revisao.py.` : 'Colar as linhas atualizadas em docs/evolucao/revisao-humana.md, rodar scripts/concordancia-revisao.py e registrar o resultado no PLACAR.md.', '');
  return out.join('\n');
}
