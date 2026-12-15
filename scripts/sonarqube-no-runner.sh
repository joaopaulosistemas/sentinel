#!/usr/bin/env bash
# Roda o SonarQube Community (Docker) sobre um repositório público e grava as issues no mesmo formato compacto
# do Sentinel (uma linha por achado), para comparar os dois com scripts/comparar-sonarqube.py.
# Uso: scripts/sonarqube-no-runner.sh <url-do-repositorio> [branch] [pasta-de-saida]
# O código do alvo só é lido pelo scanner: nada dele é compilado nem executado aqui.
# Limite conhecido: o SonarJava pede as classes compiladas; sem elas (pasta vazia) a análise de Java perde regras
# que dependem de tipos. A edição Community também não faz análise de taint (injeção, XSS).
set -u
REPO_URL="${1:?informe a URL do repositório}"
BRANCH="${2:-main}"
OUT="${3:-saida-sonarqube}"
NET="sentinel-sonar"
SONAR="http://127.0.0.1:19000"
SENHA="Sonar-$(date +%s)-Aa1!"
CHAVE="alvo"
mkdir -p "$OUT" "$OUT/alvo" "$OUT/classes-vazias"

falhar() {
  echo "::error title=SonarQube falhou::$1"
  docker logs sentinel-sonar > "$OUT/log-sonarqube.txt" 2>&1 || true
  docker rm -f sentinel-sonar >/dev/null 2>&1
  exit 1
}

git clone --depth 1 --branch "$BRANCH" "$REPO_URL" "$OUT/alvo" >/dev/null 2>&1 || falhar "git clone falhou ($REPO_URL, branch $BRANCH)"
rm -rf "$OUT/alvo/.git"

docker network create "$NET" >/dev/null 2>&1
docker run -d --name sentinel-sonar --network "$NET" -p 127.0.0.1:19000:9000 \
  -e SONAR_ES_BOOTSTRAP_CHECKS_DISABLE=true sonarqube:community >/dev/null || falhar "SonarQube não subiu"

ok=0
for _ in $(seq 1 90); do
  [ "$(curl -s "$SONAR/api/system/status" | python3 -c 'import json,sys; print(json.load(sys.stdin).get("status",""))' 2>/dev/null)" = "UP" ] && { ok=1; break; }
  sleep 5
done
[ "$ok" = 1 ] || falhar "SonarQube não ficou UP em 7 minutos"

curl -fsS -u admin:admin -X POST "$SONAR/api/users/change_password" \
  --data-urlencode "login=admin" --data-urlencode "previousPassword=admin" --data-urlencode "password=$SENHA" >/dev/null || falhar "troca da senha inicial falhou"
TOKEN="$(curl -fsS -u "admin:$SENHA" -X POST "$SONAR/api/user_tokens/generate" --data-urlencode "name=comparacao" \
  | python3 -c 'import json,sys; print(json.load(sys.stdin)["token"])')" || falhar "token não gerado"
curl -fsS -u "admin:$SENHA" -X POST "$SONAR/api/projects/create" --data-urlencode "project=$CHAVE" --data-urlencode "name=$CHAVE" >/dev/null || falhar "projeto não criado"

docker run --rm --network "$NET" -v "$PWD/$OUT/alvo:/usr/src" -v "$PWD/$OUT/classes-vazias:/classes" \
  -e SONAR_HOST_URL=http://sentinel-sonar:9000 -e SONAR_TOKEN="$TOKEN" sonarsource/sonar-scanner-cli:latest \
  -Dsonar.projectKey="$CHAVE" -Dsonar.sources=. -Dsonar.java.binaries=/classes -Dsonar.scm.disabled=true \
  -Dsonar.exclusions="**/node_modules/**,**/dist/**,**/build/**" > "$OUT/log-scanner.txt" 2>&1 || { tail -30 "$OUT/log-scanner.txt"; falhar "sonar-scanner falhou"; }

# espera o processamento do servidor terminar
for _ in $(seq 1 60); do
  pendentes="$(curl -fsS -u "admin:$SENHA" "$SONAR/api/ce/activity?component=$CHAVE&status=PENDING,IN_PROGRESS" | python3 -c 'import json,sys; print(len(json.load(sys.stdin)["tasks"]))')"
  [ "$pendentes" = 0 ] && break
  sleep 5
done

python3 - "$SONAR" "$SENHA" "$CHAVE" "$OUT" <<'PY' || falhar "exportação das issues falhou"
import base64, json, sys, urllib.error, urllib.parse, urllib.request
host, senha, chave, saida = sys.argv[1:5]
auth = "Basic " + base64.b64encode(f"admin:{senha}".encode()).decode()
GRAVIDADE = {"BLOCKER": "CRITICAL", "CRITICAL": "HIGH", "MAJOR": "MEDIUM", "MINOR": "LOW", "INFO": "INFO"}
RISCO = {"HIGH": "HIGH", "MEDIUM": "MEDIUM", "LOW": "LOW"}


def pegar(caminho, **params):
    url = f"{host}{caminho}?{urllib.parse.urlencode(params)}"
    try:
        return json.load(urllib.request.urlopen(urllib.request.Request(url, headers={"Authorization": auth}), timeout=60))
    except urllib.error.HTTPError as erro:
        sys.exit(f"{caminho}: HTTP {erro.code}: {erro.read().decode('utf-8', 'replace')[:300]}")


linhas, issues = [], []
pagina = 1
while pagina <= 20:  # a API do Sonar para em 10.000 resultados
    r = pegar("/api/issues/search", components=chave, ps=500, p=pagina)
    issues += r["issues"]
    if pagina * 500 >= r["paging"]["total"]:
        break
    pagina += 1
hotspots, pagina = [], 1
while pagina <= 20:
    r = pegar("/api/hotspots/search", project=chave, ps=500, p=pagina)
    hotspots += r["hotspots"]
    if pagina * 500 >= r["paging"]["total"]:
        break
    pagina += 1


def limpa(t):
    return " ".join(str(t).split())[:200]


for i in issues:
    arq = i["component"].split(":", 1)[-1]
    linhas.append(f"{GRAVIDADE.get(i.get('severity'), 'INFO')}\tSonarQube\t{i['rule']}\t{arq}:{i.get('line', 'None')}\t[{i['type']}] {limpa(i['message'])}")
for h in hotspots:
    arq = h["component"].split(":", 1)[-1]
    linhas.append(f"{RISCO.get(h.get('vulnerabilityProbability'), 'MEDIUM')}\tSonarQube\t{h['ruleKey']}\t{arq}:{h.get('line', 'None')}\t[SECURITY_HOTSPOT] {limpa(h['message'])}")
open(f"{saida}/sonarqube-compactos.tsv", "w", encoding="utf-8").write("\n".join(linhas) + ("\n" if linhas else ""))
print(f"SonarQube: {len(issues)} issues e {len(hotspots)} hotspots exportados")
PY

docker rm -f sentinel-sonar >/dev/null 2>&1
echo "pronto: $OUT/sonarqube-compactos.tsv"
