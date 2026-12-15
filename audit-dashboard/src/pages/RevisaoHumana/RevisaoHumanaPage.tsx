import { useEffect, useMemo, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { PageShell } from '../../components/PageShell';
import { Pill, Tile, mono } from '../Claude/ClaudeParts';
import type { StateTone } from '../Claude/ClaudeParts';
import dados from './dados.gerados.json';
import { ler, gravar } from './estado';
import { Decididos, Fila } from './Fila';
import { INTERVENCOES } from './intervencoes';
import { api } from '../../api/client';
import { useHumanVerdictSummary, useRuleQuality } from '../../hooks/useSystems';
import { construirPedidos, textoIdade } from './pedidos';
import { sortear } from './sorteio';
import { Vereditos } from './Vereditos';
import { chaveDoVeredito, corpoDoVeredito } from './veredito';
import type { IDadosEnxame, IPedido } from './pedidos';
import { MIN_CONCORDANCIA, MIN_REVISADOS, aplicar, gerarRelatorio, linhasMarkdown, regrasParaCorrigir, resumir } from './revisao';
import type { Decisoes, ILinha, Veredito } from './revisao';
import type { TipoDecisao } from './estado';

const ABAS = [
  { id: 'fila', nome: 'Fila de decisão' },
  { id: 'decididos', nome: 'Decididos' },
  { id: 'amostra', nome: 'Revisão por amostragem' },
  { id: 'vereditos', nome: 'Vereditos por regra' },
  { id: 'relatorio', nome: 'Relatório e subsídios' },
] as const;
type AbaId = (typeof ABAS)[number]['id'];
const abaDaUrl = (v: string | null): AbaId => ABAS.find((a) => a.id === v)?.id ?? 'fila';

const BASE = dados.amostra as ILinha[];
const ENXAME = dados.enxame as IDadosEnxame | null;
const VEREDITOS: { v: Veredito; nome: string }[] = [
  { v: 'VP', nome: 'Verdadeiro' },
  { v: 'FP', nome: 'Falso positivo' },
  { v: '?', nome: 'Dúvida' },
];

/** A maior espera, em horas, entre os pedidos abertos; null se nenhum tem data. */
function idadeMaisAntiga(abertos: IPedido[]): number | null {
  const idades = abertos.map((pedido) => pedido.idadeH).filter((idade): idade is number => idade !== null);
  return idades.length === 0 ? null : Math.max(...idades);
}

/** Leva a marcação ao servidor (grava, ou remove quando volta a pendente) e devolve a mensagem para a tela; vazia quando não há o que enviar. */
async function sincronizarVeredito(linha: ILinha, revisor: string, veredito: Veredito | ''): Promise<string> {
  if (veredito === '') {
    const chave = chaveDoVeredito(linha, revisor);
    if (!chave) return '';
    try {
      await api.deleteHumanVerdict(chave);
      return 'Veredito removido do servidor.';
    } catch {
      return 'Não consegui remover do servidor; o veredito gravado continua lá.';
    }
  }
  const corpo = corpoDoVeredito(linha, revisor, veredito);
  if (!corpo) return '';
  try {
    await api.putHumanVerdict(corpo);
    return 'Veredito gravado no servidor.';
  } catch {
    return 'Não consegui gravar no servidor; a marcação ficou só neste navegador.';
  }
}

function baixar(nome: string, texto: string) {
  const url = URL.createObjectURL(new Blob([texto], { type: nome.endsWith('.json') ? 'application/json;charset=utf-8' : 'text/markdown;charset=utf-8' }));
  const ancora = document.createElement('a');
  ancora.href = url;
  ancora.download = nome;
  ancora.click();
  URL.revokeObjectURL(url);
}

const tomDaSituacao: Record<ReturnType<typeof resumir>['situacao'], { tom: StateTone; texto: string }> = {
  'sem-revisao': { tom: 'idle', texto: 'Sem revisão humana' },
  'amostra-pequena': { tom: 'warn', texto: 'Amostra pequena' },
  'abaixo-do-minimo': { tom: 'bad', texto: 'Abaixo do mínimo' },
  ok: { tom: 'good', texto: 'Critério atingido' },
};

function Abas({ aba, onSelect }: { aba: AbaId; onSelect: (id: AbaId) => void }) {
  return (
    <div role="tablist" aria-label="Seções da Revisão humana" style={{ display: 'flex', borderBottom: '1px solid var(--s-border-subtle)', flexWrap: 'wrap' }}>
      {ABAS.map((a) => (
        <button
          key={a.id}
          type="button"
          role="tab"
          id={`rh-aba-${a.id}`}
          aria-selected={a.id === aba}
          aria-controls="rh-painel"
          onClick={() => onSelect(a.id)}
          style={{ background: 'none', border: 0, borderBottom: a.id === aba ? '3px solid var(--s-link)' : '3px solid transparent', padding: '10px 16px', fontSize: 14, fontWeight: a.id === aba ? 600 : 400, color: 'var(--s-text)', cursor: 'pointer' }}
        >
          {a.nome}
        </button>
      ))}
    </div>
  );
}

const TAMANHO_SORTEIO = 20;

type Filtro = 'todos' | 'pendentes' | 'divergentes';

function Amostra({ linhas, onMarcar, revisor, onRevisor, envio }: { linhas: ILinha[]; onMarcar: (id: number, v: Veredito | '') => void; revisor: string; onRevisor: (nome: string) => void; envio: string }) {
  const [filtro, setFiltro] = useState<Filtro>('pendentes');
  const [repo, setRepo] = useState('');
  const [cegas, setCegas] = useState(true);
  const [semente, setSemente] = useState('1');
  const [sorteados, setSorteados] = useState<number[] | null>(null);
  const repos = useMemo(() => [...new Set(BASE.map((l) => l.repo))].sort(), []);
  const visiveis = linhas.filter(
    (l) => (sorteados === null || sorteados.includes(l.id)) && (repo === '' || l.repo === repo) && (filtro === 'todos' || (filtro === 'pendentes' ? l.humano === '' : l.humano !== '' && l.humano !== l.agente)),
  );
  return (
    <div style={{ display: 'grid', gap: 12 }}>
      <div style={{ display: 'flex', gap: 12, flexWrap: 'wrap', alignItems: 'end' }}>
        <div role="group" aria-label="Filtrar por situação" style={{ display: 'flex', gap: 6 }}>
          {(['pendentes', 'divergentes', 'todos'] as const).map((f) => (
            <button key={f} type="button" className="sentinel-btn" aria-pressed={filtro === f} onClick={() => setFiltro(f)}>
              {f === 'pendentes' ? 'Pendentes' : f === 'divergentes' ? 'Divergentes' : 'Todos'}
            </button>
          ))}
        </div>
        <label style={{ display: 'grid', gap: 4, fontSize: 12, color: 'var(--s-text-3)' }}>
          Repositório
          <select value={repo} onChange={(e) => setRepo(e.target.value)} style={{ height: 32, maxWidth: 320 }}>
            <option value="">Todos</option>
            {repos.map((r) => (
              <option key={r} value={r}>{r}</option>
            ))}
          </select>
        </label>
        <div style={{ display: 'flex', gap: 6, alignItems: 'end' }}>
          <label style={{ display: 'grid', gap: 4, fontSize: 12, color: 'var(--s-text-3)' }}>
            Semente do sorteio
            <input type="number" value={semente} onChange={(e) => setSemente(e.target.value)} style={{ height: 32, padding: '0 8px', width: 110 }} />
          </label>
          <button
            type="button"
            className="sentinel-btn"
            onClick={() => setSorteados(sortear(linhas.filter((l) => l.humano === ''), TAMANHO_SORTEIO, Number(semente) || 0).map((l) => l.id))}
          >
            Sortear {TAMANHO_SORTEIO} pendentes
          </button>
          {sorteados !== null && <button type="button" className="sentinel-btn" onClick={() => setSorteados(null)}>Limpar sorteio</button>}
        </div>
        <label style={{ display: 'grid', gap: 4, fontSize: 12, color: 'var(--s-text-3)' }}>
          Seu nome (para gravar no servidor)
          <input value={revisor} onChange={(e) => onRevisor(e.target.value)} maxLength={255} style={{ height: 32, padding: '0 8px', maxWidth: 220 }} />
        </label>
        <label style={{ display: 'flex', gap: 6, alignItems: 'center', fontSize: 13, height: 32 }}>
          <input type="checkbox" checked={cegas} onChange={(e) => setCegas(e.target.checked)} />
          Veredito do agente às cegas
        </label>
        <span role="status" style={{ fontSize: 13, color: 'var(--s-text-3)' }}>{visiveis.length} de {linhas.length} achados{sorteados !== null ? ` · sorteio com semente ${Number(semente) || 0}` : ''}</span>
      </div>
      <div aria-live="polite" style={{ fontSize: 13, color: 'var(--s-text-3)', minHeight: 18 }}>
        {envio !== '' ? envio : revisor.trim() === '' ? 'Sem o seu nome a marcação fica só neste navegador; com ele, marcar e desmarcar também gravam e apagam no servidor.' : ''}
      </div>
      {visiveis.length === 0 ? (
        <div style={{ fontSize: 14, color: 'var(--s-text-3)', padding: '16px 0' }}>Nenhum achado neste filtro.</div>
      ) : (
        <div style={{ overflowX: 'auto' }}>
          <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: 13 }}>
            <caption style={{ textAlign: 'left', fontSize: 12, color: 'var(--s-text-3)', paddingBottom: 6 }}>Achados para conferir. Marque o seu veredito na última coluna. Com o modo às cegas ligado, o veredito do agente só aparece depois que você marca.</caption>
            <thead>
              <tr style={{ background: 'var(--s-header-row)', textAlign: 'left' }}>
                {['Repositório', 'Regra', 'Local', 'Agente', 'Seu veredito'].map((h) => (
                  <th key={h} scope="col" style={{ padding: '8px 10px', fontWeight: 600 }}>{h}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {visiveis.map((l) => (
                <tr key={l.id} style={{ borderBottom: '1px solid var(--s-border)', background: l.humano !== '' && l.humano !== l.agente ? 'var(--s-bad-bg)' : undefined }}>
                  <td style={{ padding: '8px 10px' }}>{l.repo}</td>
                  <td style={{ padding: '8px 10px' }}>
                    <code style={{ fontFamily: mono }}>{l.regra}</code> <span style={{ color: 'var(--s-text-3)' }}>({l.severidade})</span>
                  </td>
                  <td style={{ padding: '8px 10px' }}>
                    <a href={l.url} target="_blank" rel="noreferrer">{l.local}<span className="sentinel-sr-only"> (abre no GitHub)</span></a>
                  </td>
                  <td style={{ padding: '8px 10px' }}>{cegas && l.humano === '' ? <span style={{ color: 'var(--s-text-3)' }}>oculto</span> : l.agente}</td>
                  <td style={{ padding: '8px 10px' }}>
                    <div role="group" aria-label={`Veredito para ${l.regra} em ${l.local}`} style={{ display: 'flex', gap: 4 }}>
                      {VEREDITOS.map(({ v, nome }) => (
                        <button key={v} type="button" className="sentinel-btn" aria-pressed={l.humano === v} aria-label={nome} title={nome} style={{ whiteSpace: 'nowrap', minWidth: 40, padding: '0 8px' }} onClick={() => onMarcar(l.id, l.humano === v ? '' : v)}>
                          {v}
                        </button>
                      ))}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}

function Relatorio({ texto, linhas }: { texto: string; linhas: ILinha[] }) {
  const [copiado, setCopiado] = useState(false);
  const copiar = async () => {
    try {
      await navigator.clipboard.writeText(texto);
      setCopiado(true);
    } catch {
      setCopiado(false);
    }
  };
  return (
    <div style={{ display: 'grid', gap: 12 }}>
      <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
        <button type="button" className="sentinel-btn sentinel-btn--primary" onClick={() => void copiar()}>Copiar relatório</button>
        <button type="button" className="sentinel-btn" onClick={() => baixar('revisao-humana-subsidios.md', texto)}>Baixar relatório (.md)</button>
        <button type="button" className="sentinel-btn" onClick={() => baixar('revisao-humana-linhas.md', linhasMarkdown(linhas))}>Baixar linhas da tabela (.md)</button>
        <span role="status" style={{ fontSize: 13, color: 'var(--s-text-3)' }}>{copiado ? 'Copiado.' : ''}</span>
      </div>
      <p style={{ margin: 0, fontSize: 13, color: 'var(--s-text-3)' }}>
        Para valer no projeto: cole as linhas da tabela em <code style={{ fontFamily: mono }}>docs/evolucao/revisao-humana.md</code>, rode <code style={{ fontFamily: mono }}>python scripts/concordancia-revisao.py</code> e leve o relatório para o PLACAR.
      </p>
      <pre aria-label="Relatório gerado" style={{ margin: 0, padding: 14, background: 'var(--s-surface)', border: '1px solid var(--s-border)', fontFamily: mono, fontSize: 12.5, whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{texto}</pre>
    </div>
  );
}

/**
 * PROTÓTIPO · Revisão humana: a tela que centraliza o que só uma pessoa pode fazer para o Sentinel evoluir
 * (fila de intervenções, revisão por amostragem com concordância ao vivo e relatório de subsídios).
 * Os dados vêm de scripts/gerar-dados-revisao-humana.py; as marcações ficam só no navegador e saem pela exportação.
 */
type Guardado = ReturnType<typeof ler>;

/** Envia (ou retira) o veredito no servidor e devolve o aviso para a tela; falha de rede só limpa o aviso. */
async function enviarVeredito(linha: ILinha, revisor: string, veredito: Veredito | ''): Promise<string> {
  try {
    return await sincronizarVeredito(linha, revisor, veredito);
  } catch {
    return '';
  }
}

/** O que a pessoa marcou neste navegador (vereditos e decisões de pedidos) e as ações que mudam isso. */
function useMarcacoes() {
  const [guardado, setGuardado] = useState<Guardado>(ler);
  useEffect(() => gravar(guardado), [guardado]);
  const [envio, setEnvio] = useState('');

  const marcar = (id: number, veredito: Veredito | '') => {
    setGuardado((g) => {
      const decisoes: Decisoes = { ...g.decisoes };
      if (veredito === '') delete decisoes[id];
      else decisoes[id] = veredito;
      return { ...g, decisoes };
    });
    setEnvio('');
    const linha = BASE.find((candidata) => candidata.id === id);
    if (linha) void enviarVeredito(linha, guardado.revisor, veredito).then(setEnvio);
  };
  const decidir = (id: string, tipo: TipoDecisao, nota: string) =>
    setGuardado((g) => ({ ...g, pedidos: { ...g.pedidos, [id]: { tipo, nota, em: new Date().toISOString() } } }));
  const desfazer = (id: string) =>
    setGuardado((g) => {
      const pedidos = { ...g.pedidos };
      delete pedidos[id];
      return { ...g, pedidos };
    });
  const zerar = () => setGuardado((g) => ({ decisoes: {}, pedidos: {}, revisor: g.revisor }));
  const trocarRevisor = (revisor: string) => setGuardado((g) => ({ ...g, revisor }));
  return { guardado, envio, marcar, decidir, desfazer, zerar, trocarRevisor };
}

interface IIndicadoresProps {
  abertos: IPedido[];
  total: number;
  resumo: ReturnType<typeof resumir>;
}

function Indicadores({ abertos, total, resumo }: IIndicadoresProps) {
  const bloqueantes = abertos.filter((p) => p.bloqueante).length;
  return (
    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(170px, 1fr))', gap: 10 }}>
      <Tile label="Pedidos abertos" value={`${abertos.length} / ${total}`} tone={abertos.length > 0 ? 'warn' : 'good'} />
      <Tile label="Bloqueantes" value={bloqueantes} tone={bloqueantes > 0 ? 'bad' : 'good'} />
      <Tile label="Espera mais longa" value={textoIdade(idadeMaisAntiga(abertos))} />
      <Tile label={`Conferidos (meta ${MIN_REVISADOS})`} value={`${resumo.revisadas} / ${resumo.total}`} tone={resumo.revisadas >= MIN_REVISADOS ? 'good' : 'warn'} />
    </div>
  );
}

function textoConcordancia(taxa: number | null): string {
  return taxa === null ? 'n/d' : `${Math.round(taxa * 100)}%`;
}

export function RevisaoHumanaPage() {
  const [params, setParams] = useSearchParams();
  const aba = abaDaUrl(params.get('aba'));
  const { data: regras } = useRuleQuality();
  const { data: vereditos, isLoading: carregandoVereditos, isError: erroVereditos } = useHumanVerdictSummary();
  const pedidos = useMemo(() => construirPedidos(ENXAME, INTERVENCOES, regras, Array.isArray(vereditos) ? vereditos : undefined), [regras, vereditos]);
  const { guardado, envio, marcar, decidir, desfazer, zerar, trocarRevisor } = useMarcacoes();

  const linhas = useMemo(() => aplicar(BASE, guardado.decisoes), [guardado.decisoes]);
  const resumo = useMemo(() => resumir(linhas), [linhas]);
  const feitos = useMemo(() => Object.keys(guardado.pedidos), [guardado.pedidos]);
  const abertos = useMemo(() => pedidos.filter((p) => !feitos.includes(p.id)), [pedidos, feitos]);
  const relatorio = useMemo(() => gerarRelatorio({ linhas, intervencoes: INTERVENCOES, feitos, data: new Date().toISOString().slice(0, 10) }), [linhas, feitos]);
  const situacao = tomDaSituacao[resumo.situacao];

  return (
    <PageShell crumbs={[{ label: 'Início', to: '/' }, { label: 'Revisão humana' }]}>
      <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
        <h1 style={{ margin: 0, fontSize: 26, fontWeight: 400 }}>Revisão humana</h1>
        <span style={{ color: 'var(--s-text-3)' }}>
          A Mesa de decisão da evolução do Sentinel: o que o enxame, o ciclo e as auditorias precisam de uma pessoa, em uma fila só. Protótipo: lê as fontes e não escreve nelas; as decisões ficam neste navegador.
        </span>
      </div>
      <Indicadores abertos={abertos} total={pedidos.length} resumo={resumo} />
      <div style={{ display: 'flex', gap: 10, alignItems: 'center', flexWrap: 'wrap' }}>
        <Pill tone={situacao.tom}>{situacao.texto}</Pill>
        <span style={{ fontSize: 13, color: 'var(--s-text-3)' }}>
          Concordância agente × pessoa: {textoConcordancia(resumo.taxa)} (mínimo {Math.round(MIN_CONCORDANCIA * 100)}%) · regras a corrigir: {regrasParaCorrigir(linhas).length}. Eixos 2 e 10 do PLACAR dependem disto.
        </span>
        <button type="button" className="sentinel-btn sentinel-btn--danger" onClick={zerar}>Zerar marcações</button>
      </div>
      <Abas aba={aba} onSelect={(id) => setParams({ aba: id })} />
      <div role="tabpanel" id="rh-painel" aria-labelledby={`rh-aba-${aba}`}>
        {aba === 'fila' && <Fila pedidos={abertos} onDecidir={decidir} onAbrirAmostra={() => setParams({ aba: 'amostra' })} />}
        {aba === 'decididos' && <Decididos pedidos={pedidos} decididos={guardado.pedidos} onDesfazer={desfazer} onBaixar={baixar} />}
        {aba === 'amostra' && <Amostra linhas={linhas} onMarcar={marcar} revisor={guardado.revisor} onRevisor={trocarRevisor} envio={envio} />}
        {aba === 'vereditos' && <Vereditos vereditos={vereditos} regras={regras} carregando={carregandoVereditos} erro={erroVereditos} />}
        {aba === 'relatorio' && <Relatorio texto={relatorio} linhas={linhas} />}
      </div>
    </PageShell>
  );
}
