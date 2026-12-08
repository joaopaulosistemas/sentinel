import { useState } from 'react';
import { Pill, mono } from '../Claude/ClaudeParts';
import { NOME_ARQUIVO_DECISOES, construirArquivoDecisoes, textoArquivoDecisoes } from './decisoes';
import type { IDecisaoPedido, TipoDecisao } from './estado';
import { ORIGENS, textoIdade } from './pedidos';
import type { IPedido, Origem } from './pedidos';

const caixa = { background: 'var(--s-surface)', border: '1px solid var(--s-border)', padding: '12px 14px', display: 'grid', gap: 8 } as const;

interface IFilaProps {
  pedidos: IPedido[];
  onDecidir: (id: string, tipo: TipoDecisao, nota: string) => void;
  onAbrirAmostra: () => void;
}

function Formulario({ rotulo, confirmar, onConfirmar, onCancelar }: { rotulo: string; confirmar: string; onConfirmar: (nota: string) => void; onCancelar: () => void }) {
  const [nota, setNota] = useState('');
  const [erro, setErro] = useState('');
  return (
    <div style={{ display: 'grid', gap: 6 }}>
      <label style={{ display: 'grid', gap: 4, fontSize: 12, color: 'var(--s-text-3)' }}>
        {rotulo}
        <input
          value={nota}
          onChange={(e) => {
            setNota(e.target.value);
            setErro('');
          }}
          aria-invalid={erro !== ''}
          style={{ height: 32, padding: '0 8px' }}
        />
      </label>
      {erro !== '' && <span role="alert" style={{ fontSize: 12, color: 'var(--s-danger-text)' }}>{erro}</span>}
      <div style={{ display: 'flex', gap: 6 }}>
        <button
          type="button"
          className="sentinel-btn sentinel-btn--primary"
          onClick={() => (nota.trim() === '' ? setErro('Escreva o motivo antes de confirmar.') : onConfirmar(nota.trim()))}
        >
          {confirmar}
        </button>
        <button type="button" className="sentinel-btn" onClick={onCancelar}>Cancelar</button>
      </div>
    </div>
  );
}

function Cartao({ p, onDecidir, onAbrirAmostra }: { p: IPedido; onDecidir: IFilaProps['onDecidir']; onAbrirAmostra: () => void }) {
  const [modo, setModo] = useState<'' | 'rejeitar' | 'registrar'>('');
  return (
    <li style={{ ...caixa, borderLeft: p.bloqueante ? '4px solid var(--s-danger-text)' : '1px solid var(--s-border)' }}>
      <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
        <Pill tone={p.bloqueante ? 'bad' : 'idle'}>{p.bloqueante ? 'Bloqueia o ciclo' : ORIGENS[p.origem]}</Pill>
        <span style={{ fontSize: 12, color: 'var(--s-text-3)' }}>{p.tipo} · espera {textoIdade(p.idadeH)}</span>
        {p.exemplo === true && <Pill tone="warn">Exemplo</Pill>}
      </div>
      <strong style={{ fontWeight: 600 }}>{p.titulo}</strong>
      <span style={{ fontSize: 14, color: 'var(--s-text-2)' }}>{p.detalhe}</span>
      <span style={{ fontSize: 13, color: 'var(--s-text-3)' }}>Destrava: {p.impacto}</span>
      {p.alertas.length > 0 && (
        <ul style={{ margin: 0, paddingLeft: 18, fontSize: 13, color: 'var(--s-warn-text)' }}>
          {p.alertas.map((a) => (
            <li key={a}>{a}</li>
          ))}
        </ul>
      )}
      {modo === '' && (
        <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
          {p.comandos ? (
            <>
              <button type="button" className="sentinel-btn sentinel-btn--primary" onClick={() => onDecidir(p.id, 'aprovado', '')}>Aprovar</button>
              <button type="button" className="sentinel-btn sentinel-btn--danger" onClick={() => setModo('rejeitar')}>Rejeitar…</button>
            </>
          ) : p.abaDeTrabalho ? (
            <button type="button" className="sentinel-btn sentinel-btn--primary" onClick={onAbrirAmostra}>Conferir amostra</button>
          ) : (
            <button type="button" className="sentinel-btn sentinel-btn--primary" onClick={() => setModo('registrar')}>Registrar decisão…</button>
          )}
        </div>
      )}
      {modo === 'rejeitar' && <Formulario rotulo="Motivo da rejeição" confirmar="Confirmar rejeição" onConfirmar={(n) => onDecidir(p.id, 'rejeitado', n)} onCancelar={() => setModo('')} />}
      {modo === 'registrar' && <Formulario rotulo="O que foi decidido" confirmar="Registrar" onConfirmar={(n) => onDecidir(p.id, 'registrado', n)} onCancelar={() => setModo('')} />}
    </li>
  );
}

export function Fila({ pedidos, onDecidir, onAbrirAmostra }: IFilaProps) {
  const [origem, setOrigem] = useState<'todas' | Origem>('todas');
  const [soBloqueantes, setSoBloqueantes] = useState(false);
  const contagem = (o: Origem) => pedidos.filter((p) => p.origem === o).length;
  const visiveis = pedidos.filter((p) => (origem === 'todas' || p.origem === origem) && (!soBloqueantes || p.bloqueante));
  return (
    <div style={{ display: 'grid', gap: 12 }}>
      <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', alignItems: 'center' }}>
        <div role="group" aria-label="Filtrar por origem" style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
          <button type="button" className="sentinel-btn" aria-pressed={origem === 'todas'} onClick={() => setOrigem('todas')}>Todas ({pedidos.length})</button>
          {(Object.keys(ORIGENS) as Origem[]).map((o) => (
            <button key={o} type="button" className="sentinel-btn" aria-pressed={origem === o} onClick={() => setOrigem(o)}>
              {ORIGENS[o]} ({contagem(o)})
            </button>
          ))}
        </div>
        <label style={{ fontSize: 13, display: 'flex', gap: 6, alignItems: 'center' }}>
          <input type="checkbox" checked={soBloqueantes} onChange={(e) => setSoBloqueantes(e.target.checked)} />
          Só bloqueantes
        </label>
      </div>
      {visiveis.length === 0 ? (
        <div style={{ fontSize: 14, color: 'var(--s-text-3)', padding: '16px 0' }}>Nenhum pedido aberto neste filtro.</div>
      ) : (
        <ul style={{ listStyle: 'none', margin: 0, padding: 0, display: 'grid', gap: 8 }}>
          {visiveis.map((p) => (
            <Cartao key={p.id} p={p} onDecidir={onDecidir} onAbrirAmostra={onAbrirAmostra} />
          ))}
        </ul>
      )}
    </div>
  );
}

export function comandoDaDecisao(p: IPedido, d: IDecisaoPedido): string | null {
  if (!p.comandos || d.tipo === 'registrado') return null;
  return d.tipo === 'aprovado' ? p.comandos.aprovar : p.comandos.rejeitar(d.nota);
}

export function Decididos({ pedidos, decididos, onDesfazer, onBaixar }: { pedidos: IPedido[]; decididos: Record<string, IDecisaoPedido>; onDesfazer: (id: string) => void; onBaixar: (nome: string, texto: string) => void }) {
  const [copiado, setCopiado] = useState('');
  const itens = Object.entries(decididos).sort((a, b) => b[1].em.localeCompare(a[1].em));
  const copiar = async (id: string, texto: string) => {
    try {
      await navigator.clipboard.writeText(texto);
      setCopiado(id);
    } catch {
      setCopiado('');
    }
  };
  if (itens.length === 0) return <div style={{ fontSize: 14, color: 'var(--s-text-3)', padding: '16px 0' }}>Nenhuma decisão registrada ainda. Cada decisão aparece aqui com o comando pronto para rodar na fonte.</div>;
  return (
    <div style={{ display: 'grid', gap: 8 }}>
      <p style={{ margin: 0, fontSize: 13, color: 'var(--s-text-3)' }}>A Mesa não escreve nas fontes. Rode o comando no repositório do enxame, ou baixe o arquivo e comite em docs/evolucao/ para o ciclo e o enxame lerem.</p>
      <div>
        <button type="button" className="sentinel-btn" onClick={() => onBaixar(NOME_ARQUIVO_DECISOES, textoArquivoDecisoes(construirArquivoDecisoes(pedidos, decididos, new Date())))}>
          Baixar {NOME_ARQUIVO_DECISOES}
        </button>
      </div>
      <ul style={{ listStyle: 'none', margin: 0, padding: 0, display: 'grid', gap: 8 }}>
        {itens.map(([id, d]) => {
          const p = pedidos.find((x) => x.id === id);
          const cmd = p ? comandoDaDecisao(p, d) : null;
          return (
            <li key={id} style={caixa}>
              <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
                <Pill tone={d.tipo === 'rejeitado' ? 'bad' : 'good'}>{d.tipo === 'aprovado' ? 'Aprovado' : d.tipo === 'rejeitado' ? 'Rejeitado' : 'Registrado'}</Pill>
                <span style={{ fontSize: 12, color: 'var(--s-text-3)' }}>{d.em.slice(0, 16).replace('T', ' ')}</span>
              </div>
              <strong style={{ fontWeight: 600 }}>{p?.titulo ?? id}</strong>
              {d.nota !== '' && <span style={{ fontSize: 14, color: 'var(--s-text-2)' }}>{d.nota}</span>}
              {cmd && <code style={{ fontFamily: mono, fontSize: 12.5, background: 'var(--s-layer)', padding: '6px 8px', overflowWrap: 'anywhere' }}>{cmd}</code>}
              <div style={{ display: 'flex', gap: 6 }}>
                {cmd && <button type="button" className="sentinel-btn" onClick={() => void copiar(id, cmd)}>{copiado === id ? 'Copiado' : 'Copiar comando'}</button>}
                <button type="button" className="sentinel-btn" onClick={() => onDesfazer(id)}>Desfazer</button>
              </div>
            </li>
          );
        })}
      </ul>
    </div>
  );
}
