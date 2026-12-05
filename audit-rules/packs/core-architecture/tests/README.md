# Casos de teste do `core-architecture`

O pacote não tem regras Semgrep: a política (`architecture.yml`) é aplicada pelo `ArchitecturePolicyAnalyzer`.
Cada pasta aqui é um **projeto mínimo** auditado sozinho, com o pacote como única política:

- `esperado.txt`: um achado por linha, `regra@arquivo:linha` (componentes ficam na linha 0 e levam `#biblioteca:versão`).
  Achado a mais ou a menos reprova o caso. Linhas com `#` no começo são comentário.
- `// ruleid: <regra>` na linha anterior exige o achado daquela regra na linha seguinte; `// ok: <regra>` proíbe.
- Toda regra tem um caso positivo (`*-proibidas`, `*-sem-*`, `*-em-producao`, `*-ausentes`, `*-fora-da-politica`)
  e um negativo com o código parecido que não deve casar.

Os projetos precisam de `README.md` e `.gitignore` (arquivos obrigatórios do pacote), exceto `arquivos-obrigatorios-ausentes`.
Pastas `test/` e `tests/` não são auditadas, por isso estes casos não geram achado na auto-auditoria do Sentinel.

Na CI, o `ArchitecturePackCasesTest` (`audit-api/src/test/java/com/sentinel/audit/analyzer/`) roda estes casos no
`mvn verify`: um teste por pasta, em todo pacote com `architecture.yml` e `tests/` (sem `rules/`). Ele também exige que
cada regra que aparece nos achados receba a remediação do próprio pacote. Para rodar só ele:
`mvn -pl audit-api test -Dtest=ArchitecturePackCasesTest`.
