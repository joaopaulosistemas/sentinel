# Propostas de mudança (spec 003)

Toda mudança que promete melhorar o Sentinel declara aqui, **antes de medir**, o que conta como ganho. `scripts/medicao.py comparar` só dá "fica" quando:

- a medição "antes" e a "depois" guardam o hash (`proposta_sha256`) deste arquivo exatamente como ele está;
- o ganho tem intervalo de 95% acima de zero;
- nenhum critério é violado.

Mudar um critério depois de medir torna o resultado `pos_medida`, e o veredito nunca é "fica".

## Formato

```json
{
 "id": "004-fp-sql-concatenacao",
 "titulo": "Menos alarme falso em SQL montado com constantes",
 "spec": "004",
 "linha_de_base": "20261210-linha-de-base",
 "semente": 20261210,
 "criterios": {
  "metrica": "CWE-89",
  "ganho_minimo": 0.02,
  "alarme_falso_max_aumento": 0.0,
  "tempo_max_aumento_pct": 10,
  "tolerancia_categoria": 0.02
 }
}
```

| Campo | Significado |
|---|---|
| `linha_de_base` | `id` da medição "antes"; precisa existir em `docs/evolucao/medicao/` |
| `semente` | semente do bootstrap pareado (10.000 reamostragens), para o veredito ser reproduzível |
| `metrica` | categoria medida (CWE dos gabaritos ou `owasp-<categoria>` do Benchmark) |
| `ganho_minimo` | aumento mínimo da taxa de acerto (0 a 1) |
| `alarme_falso_max_aumento` | aumento máximo aceito na taxa de alarme falso da mesma categoria |
| `tempo_max_aumento_pct` | aumento máximo do tempo total, em %; `null` só destaca o aumento |
| `tolerancia_categoria` | queda máxima em qualquer outra categoria (padrão 0,02); acima disso o veredito é "sai" |

As propostas reais nascem nas specs 004 a 007.
