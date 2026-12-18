// Casos de teste de sentinel-template-xss.yml (configuração do motor de template)
// ruleid: sentinel-template-sem-escape
nunjucks.configure("views", { autoescape: false, express: app });
// ruleid: sentinel-template-sem-escape
const modelo = Handlebars.compile(fonte, { noEscape: true });

// ok: sentinel-template-sem-escape
nunjucks.configure("views", { autoescape: true });
// ok: sentinel-template-sem-escape
const seguro = Handlebars.compile(fonte);
