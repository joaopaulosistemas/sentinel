// Teste de carga da API do Sentinel com limites de latência (eixo 8 do PLACAR).
// Como rodar: deploy/carga/README.md. Os números abaixo e os do README são conferidos por
// deploy/carga/testes/test_carga_k6.py: mudou aqui, mude lá.
//
// Variáveis de ambiente (k6 run -e NOME=valor ou export):
//   BASE_URL          API (padrão http://localhost:8080)
//   HEALTH_URL        saúde do Quarkus na porta de gerenciamento (padrão http://localhost:9000/q/health)
//   SENTINEL_API_KEY  chave da API, enviada em X-API-Key; vazia quando a API roda sem API_KEY
//   SENTINEL_TOKEN    alternativa: token OIDC enviado como Bearer (perfil oidc)
import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const HEALTH_URL = __ENV.HEALTH_URL || 'http://localhost:9000/q/health';
const LIMITE_LISTA = 8;
const PAUSA_SEGUNDOS = 1;

export const options = {
  scenarios: {
    api: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '30s', target: 10 },
        { duration: '1m', target: 10 },
        { duration: '15s', target: 0 },
      ],
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<500'],
    'http_req_duration{endpoint:health}': ['p(95)<200'],
    'http_req_duration{endpoint:audits}': ['p(95)<500'],
  },
};

function cabecalhos() {
  const headers = { Accept: 'application/json' };
  if (__ENV.SENTINEL_API_KEY) {
    headers['X-API-Key'] = __ENV.SENTINEL_API_KEY;
  } else if (__ENV.SENTINEL_TOKEN) {
    headers.Authorization = `Bearer ${__ENV.SENTINEL_TOKEN}`;
  }
  return headers;
}

export default function () {
  const saude = http.get(HEALTH_URL, { tags: { endpoint: 'health' }, timeout: '10s' });
  check(saude, { 'health 200': (r) => r.status === 200 });

  const auditorias = http.get(`${BASE_URL}/api/v1/audits?limit=${LIMITE_LISTA}`, {
    headers: cabecalhos(),
    tags: { endpoint: 'audits' },
    timeout: '10s',
  });
  check(auditorias, { 'audits 200': (r) => r.status === 200 });

  sleep(PAUSA_SEGUNDOS);
}
