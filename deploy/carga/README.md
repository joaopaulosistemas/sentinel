# Teste de carga da API (k6)

`k6-api.js` aplica carga leve e constante na API e falha (código de saída diferente de zero) se algum limite for
ultrapassado. Fecha o item "Teste de carga (k6) com limites de latência documentados" do eixo 8 do
[PLACAR](../../docs/evolucao/PLACAR.md).

## O que é chamado

| Endpoint | Porta | Tag | Autenticação |
|---|---|---|---|
| `GET /q/health` | 9000 (gerenciamento, não publicada no host) | `endpoint:health` | nenhuma |
| `GET /api/v1/audits?limit=8` | 8080 (API) | `endpoint:audits` | `X-API-Key` se a API tiver `API_KEY`; Bearer no perfil `oidc` |

Carga: rampa de 0 a 10 usuários virtuais em 30s, 1 min em 10, descida em 15s; cada usuário faz as duas chamadas e
espera 1s.

## Limites (thresholds)

| Métrica | Limite | Significado |
|---|---|---|
| `http_req_failed` | `rate<0.01` | menos de 1% das requisições com erro |
| `http_req_duration` | `p(95)<500` | 95% de todas as requisições abaixo de 500 ms |
| `http_req_duration{endpoint:health}` | `p(95)<200` | 95% das chamadas de saúde abaixo de 200 ms |
| `http_req_duration{endpoint:audits}` | `p(95)<500` | 95% das listagens de auditorias abaixo de 500 ms |

Os números moram no `options.thresholds` do script. `testes/test_carga_k6.py` confere que o script declara esses
limites e que esta tabela traz os mesmos números: mudou um, mude o outro.

## Como rodar

A credencial vem só do ambiente (`SENTINEL_API_KEY` ou `SENTINEL_TOKEN`); nunca a escreva no script.

Com a stack do `docker-compose.yml` no ar, rode o k6 na mesma rede do Docker, porque a porta 9000 não sai para o host:

```bash
docker run --rm -i --network sentinel_default \
  -e BASE_URL=http://audit-api:8080 \
  -e HEALTH_URL=http://audit-api:9000/q/health \
  -e SENTINEL_API_KEY \
  grafana/k6 run - < deploy/carga/k6-api.js
```

(Confira o nome da rede com `docker network ls`.) Com o k6 instalado e a API rodando local (`quarkus dev`, que expõe a
porta 9000 no host):

```bash
SENTINEL_API_KEY=... k6 run deploy/carga/k6-api.js
```

Para conferir só os limites e o README, sem k6: `python -m unittest discover -s deploy/carga/testes` (da raiz).

## Fora do CI, por enquanto

Nenhum workflow roda este teste: rodar no CI exige um workflow novo em `.github/` (subir a stack, rodar o k6, publicar
o resumo), e isso é decisão do mantenedor. Os números acima são a proposta inicial e ainda não foram medidos contra
uma instância real; ajuste-os depois da primeira execução, nos dois lugares.
