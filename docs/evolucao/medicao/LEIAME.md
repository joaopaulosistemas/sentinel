# Medição e prova (spec 003)

Esta pasta guarda as medições do Sentinel geradas por `scripts/medicao.py relatorio`: um `.json` (lido por máquina) e um `.md` (lido por gente) por medição. O nome é `<data>-<rótulo>`. Uma medição gravada nunca é editada; correção vira medição nova, e o motivo fica registrado em `historico`.

## Como medir

1. Os repositórios e seus commits fixados ficam em `audit-rules/calibracao/repositorios.json`, e o grupo de cada um em `conjuntos.json`. `verificar-separacao.py` confere os dois.
2. Rode o workflow **Medição (spec 003)** (`.github/workflows/medicao.yml`, disparo manual) com o conjunto `treino` ou `validacao`. Ele:
   - baixa cada repositório **no commit fixado**;
   - audita com o Sentinel completo, montando o código só para leitura, sem executar nada dele;
   - junta as medidas com o OWASP Benchmark;
   - publica a medição como artefato.
3. Baixe o artefato `medicao-<conjunto>` e copie `medicao-saida/*` para esta pasta no PR da medição.
4. Comparar duas medições exige uma proposta com critérios gravada **antes** da medição:

   ```
   python3 -I scripts/medicao.py comparar --proposta <p.json> --antes <a.json> --depois <d.json>
   ```

   O veredito é `fica`, `sai` ou `inconclusivo`. Critério alterado depois da medição nunca dá `fica`.

## Linha de base

A linha de base (`--rotulo linha-de-base`) só é gravada depois que o João fixar os limites de tempo e memória por repositório em `audit-rules/calibracao/limites.json` (FR-018). Até lá, `medicao.py` recusa gravar.

## Reservado

- Medir o reservado exige marco e motivo. A consulta fica em `audit-rules/calibracao/reservado/consultas.json`, que só cresce.
- A medição do reservado guarda **só contagens**: nunca achados, arquivo ou linha.
- O job do reservado apaga as saídas de cada repositório antes de publicar.
- Sem repositório reservado com gabarito de fonte pública, o estado é **reservado insuficiente** e nenhuma medição do reservado acontece. Esse é o estado atual: a lista inicial depende da aprovação do João (tarefa T053).

## Medida manual quando o GitHub Actions estiver fora do ar

Se o GitHub Actions estiver indisponível e a medida não puder esperar:

1. Rode `scripts/auditoria-completa.sh` localmente, com `LOCAL_DIR` apontando para um clone posicionado no commit fixado:

   ```
   git -C <pasta> checkout -B medida <commit>
   LOCAL_DIR=<pasta> bash scripts/auditoria-completa.sh https://github.com/<dono>/<repo> medida <STACK> <saida>
   ```

2. Gere a medição com `--rotulo manual-<motivo>`.
3. No `.md`, registre em **NÃO verificado** que a medida foi manual: em qual máquina e com qual versão do Docker.
4. Uma medida manual **nunca substitui a linha de base** e nunca entra em comparação com medida do workflow. Quando o Actions voltar, a medida oficial é refeita.
