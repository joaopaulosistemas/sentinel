---
name: leitura-direcionada
description: Como ler arquivos grandes sem gastar a cota. Use sempre que precisar entender um arquivo com mais de 350 linhas ou quando o hook negar uma leitura.
---

# Leitura direcionada

Arquivo grande lido inteiro gasta a cota do plano e esconde o trecho que importa. Leia só o que a tarefa pede. O hook `.claude/hooks/leitura_grande.py` nega a leitura inteira de arquivo com mais de 350 linhas (no modo observar, só registra).

1. **Ache antes de ler:** Grep pelo nome da classe, método, regra ou CWE (`-n` mostra a linha). Para estrutura, Grep por `class `, `def `, `function `, `@Path` ou `id:`.
2. **Leia o trecho:** Read com `offset` na linha achada menos 20 e `limit` de até 200.
3. **Precisa de mais?** Faça outra leitura direcionada. Não peça o arquivo inteiro.
4. **Não troque a Read por `cat`, `less` ou `head` grande:** o hook nega do mesmo jeito. Saída filtrada (`| grep`, `| head -n 50`, `| wc -l`) passa.
5. **Estado do ciclo:** o `docs/evolucao/LOG.md` tem milhares de linhas; o estado recente está no fim (últimas 200 linhas) e no `docs/evolucao/estado.json`.
6. **Arquivo gerado** (lockfile, telas do Figma, `*.gerados.json`) não se lê. Calibração (`audit-rules/calibracao/`) segue a regra do seu papel.
7. **Ao revisar segurança ou concorrência, leia o método inteiro e quem o chama.** Economia de leitura nunca justifica julgar um trecho sem o contexto dele.

Se o hook negar algo que você precisa ler inteiro, diga no relatório qual arquivo e por quê. Quem muda o limite ou as exceções (`.claude/hooks/leitura_grande.json`) é o João.
