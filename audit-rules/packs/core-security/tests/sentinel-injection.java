import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.security.MessageDigest;
import java.util.concurrent.Executor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.RequestBody;
import java.util.Map;

class InjectionCases {

    void sql(Connection c, Statement st, String nome) throws Exception {
        // ruleid: sentinel-sql-injection, sentinel-sql-concatenado-executado
        st.executeQuery("SELECT * FROM usuario WHERE nome = '" + nome + "'");
        // ruleid: sentinel-sql-injection
        st.executeUpdate(String.format("DELETE FROM usuario WHERE nome = '%s'", nome));
        // ok: sentinel-sql-injection
        PreparedStatement ps = c.prepareStatement("SELECT * FROM usuario WHERE nome = ?");
        ps.setString(1, nome);
        // ok: sentinel-sql-injection
        st.executeQuery("SELECT 1 FROM " + "dual");
    }

    void sqlGenerico(Statement st, JdbcTemplate jdbc, String nome) throws Exception {
        // ruleid: sentinel-sql-injection, sentinel-sql-concatenado-executado
        st.execute("DELETE FROM usuario WHERE nome = '" + nome + "'");
        // ruleid: sentinel-sql-injection, sentinel-sql-concatenado-executado
        jdbc.update("UPDATE usuario SET ativo = 0 WHERE nome = '" + nome + "'");
        // ruleid: sentinel-sql-injection, sentinel-sql-concatenado-executado
        jdbc.query("SELECT * FROM usuario WHERE nome = '" + nome + "'", (rs, i) -> rs.getString(1));
        // ok: sentinel-sql-injection
        jdbc.update("UPDATE usuario SET ativo = 0 WHERE nome = ?", nome);
    }

    interface Servico {
        void update(String id);
        void execute(String tarefa);
    }

    void naoEhSql(Servico servico, MessageDigest md, Executor exec, String id) throws Exception {
        // ok: sentinel-sql-injection
        servico.update(id);
        // ok: sentinel-sql-injection
        servico.execute(id);
        // ok: sentinel-sql-injection
        md.update(id.getBytes("UTF-8"));
        // ok: sentinel-sql-injection
        exec.execute(() -> servico.update(id));
    }

    void comando(Runtime rt, String arquivo) throws Exception {
        // ruleid: sentinel-command-injection
        Runtime.getRuntime().exec("ls " + arquivo);
        // ruleid: sentinel-command-injection
        new ProcessBuilder("sh -c cat " + arquivo);
        // ok: sentinel-command-injection
        Runtime.getRuntime().exec("ls");
    }

    void comandoVariavel(String cmd) throws Exception {
        // ruleid: sentinel-command-injection-variable
        Runtime.getRuntime().exec(cmd);
        // ruleid: sentinel-command-injection-variable
        new ProcessBuilder(cmd);
        // ok: sentinel-command-injection-variable
        Runtime.getRuntime().exec("ls -l");
        // ok: sentinel-command-injection-variable
        Runtime.getRuntime().exec(new String[]{"ls", "-l"});
    }

    void comandoComListaDeArgumentos(List<String> args, String[] vetor, String ref) throws Exception {
        // ok: sentinel-command-injection-variable
        new ProcessBuilder(args);
        // ok: sentinel-command-injection-variable
        new ProcessBuilder(vetor);
        // ok: sentinel-command-injection-variable
        Runtime.getRuntime().exec(vetor);
        // ok: sentinel-command-injection
        new ProcessBuilder("git", "ls-remote", "refs/heads/" + ref);
    }

    void comandoViaShell(String cmd) throws Exception {
        // ruleid: sentinel-command-injection-shell
        new ProcessBuilder("sh", "-c", cmd);
        // ruleid: sentinel-command-injection-shell
        Runtime.getRuntime().exec(new String[]{"/bin/sh", "-c", cmd});
        // ok: sentinel-command-injection-shell
        new ProcessBuilder("sh", "-c", "ls -l");
        // ok: sentinel-command-injection-shell
        new ProcessBuilder("git", "log", "--oneline");
    }

    void executa(String[] cmd) throws Exception {
        new ProcessBuilder(cmd).start();
    }

    void shellEmVetor(String host) throws Exception {
        // ruleid: sentinel-command-injection-shell
        executa(new String[] {"sh", "-c", "ping -c 4 " + host});
        // ruleid: sentinel-command-injection-shell
        executa(new String[] {"cmd.exe", "/C", "ping " + host});
        // ok: sentinel-command-injection-shell
        executa(new String[] {"sh", "-c", "ping -c 4 localhost"});
        // ok: sentinel-command-injection-shell
        executa(new String[] {"git", "log", "--oneline" + host});
    }

    void ldap(javax.naming.directory.DirContext ctx, String user) throws Exception {
        // ruleid: sentinel-ldap-injection
        ctx.search("dc=empresa", "(uid=" + user + ")", null);
        // ok: sentinel-ldap-injection
        ctx.search("dc=empresa", "(uid={0})", new Object[]{user}, null);
    }

    // UnboundID: o filtro é o terceiro argumento de search(base, escopo, filtro)
    void ldapUnboundid(com.unboundid.ldap.sdk.LDAPConnection conexao, String usuario) throws Exception {
        // ruleid: sentinel-ldap-injection
        conexao.search("dc=empresa", com.unboundid.ldap.sdk.SearchScope.SUB, "(uid=" + usuario + ")");
        // ok: sentinel-ldap-injection
        conexao.search("dc=empresa", com.unboundid.ldap.sdk.SearchScope.SUB, "(uid=admin)");
    }

    void ldapUnboundidParametro(com.unboundid.ldap.sdk.LDAPConnection conexao, String filtro) throws Exception {
        // ruleid: sentinel-ldap-injection
        conexao.search("dc=empresa", com.unboundid.ldap.sdk.SearchScope.SUB, filtro);
    }

    void xpath(javax.xml.xpath.XPath xp, String id, org.w3c.dom.Document doc) throws Exception {
        // ruleid: sentinel-xpath-injection
        xp.evaluate("//usuario[@id='" + id + "']", doc);
        // ok: sentinel-xpath-injection
        xp.evaluate("//usuario", doc);
    }
}

// Dado externo que passa por uma coleção continua sendo dado externo (list.add / map.put).
class PropagacaoEmColecoes {
    void cmdiLista(javax.servlet.http.HttpServletRequest request) throws Exception {
        String param = request.getParameter("c");
        java.util.List<String> args = new java.util.ArrayList<String>();
        args.add("sh");
        args.add("-c");
        args.add("echo " + param);
        // ruleid: sentinel-command-injection-requisicao
        new ProcessBuilder(args).start();
    }

    void cmdiListaSoComConstantes(javax.servlet.http.HttpServletRequest request) throws Exception {
        String param = request.getParameter("c");
        java.util.List<String> args = new java.util.ArrayList<String>();
        args.add("echo");
        args.add("fixo");
        // ok: sentinel-command-injection-requisicao
        new ProcessBuilder(args).start();
    }

    void cmdiNumeroConvertido(javax.servlet.http.HttpServletRequest request) throws Exception {
        String n = String.valueOf(Integer.parseInt(request.getParameter("n")));
        // ok: sentinel-command-injection-requisicao
        new ProcessBuilder(n, "-x").start();
    }

    void cmdiTextoSemConverter(javax.servlet.http.HttpServletRequest request) throws Exception {
        String n = request.getParameter("n");
        // ruleid: sentinel-command-injection-requisicao
        new ProcessBuilder(n, "-x").start();
    }

    void cmdiAmbiente(javax.servlet.http.HttpServletRequest request) throws Exception {
        String[] env = {request.getHeader("X-Env")};
        // ruleid: sentinel-command-injection-requisicao
        Runtime.getRuntime().exec(new String[] {"/bin/ls"}, env);
    }

    void sqlViaMapa(javax.servlet.http.HttpServletRequest request, java.sql.Statement st) throws Exception {
        java.util.Map<String, Object> m = new java.util.HashMap<String, Object>();
        m.put("a", request.getParameter("u"));
        String bar = (String) m.get("a");
        // ruleid: sentinel-sql-injection, sentinel-sql-concatenado-executado
        st.executeQuery("select * from u where n = '" + bar + "'");
    }

    void sqlNomeDeCabecalho(javax.servlet.http.HttpServletRequest request, java.sql.Statement st) throws Exception {
        String nome = request.getHeaderNames().nextElement();
        // ruleid: sentinel-sql-injection, sentinel-sql-concatenado-executado
        st.executeQuery("select * from u where n = '" + nome + "'");
    }
}

class InjecaoComShellEmVariavel {

    void shellPorSistemaOperacional(String comando, boolean windows) throws Exception {
        String shell = windows ? "cmd.exe" : "/bin/sh";
        String switchArg = windows ? "/c" : "-c";
        // ruleid: sentinel-command-injection-shell
        new ProcessBuilder(shell, switchArg, comando).start();
        // ruleid: sentinel-command-injection-shell
        new ProcessBuilder("/bin/sh", "-c", comando).start();
        // ok: sentinel-command-injection-shell
        new ProcessBuilder("git", "--version", comando).start();
        String gitFlag = "--no-pager";
        // ok: sentinel-command-injection-shell
        new ProcessBuilder("git", gitFlag, comando).start();
        // ok: sentinel-command-injection-shell
        new ProcessBuilder(shell, switchArg, "ls -la").start();
    }
}

class LdapEXpathSoNoReceptorCerto {
    interface Pesquisa {
        Object search(String usuario, String titulo);
        Object evaluate(Object configuracao);
    }

    void servicoDeDominio(Pesquisa service, String titulo, Object config) {
        // ok: sentinel-ldap-injection
        service.search("joao", titulo);
        // ok: sentinel-xpath-injection
        service.evaluate(config);
    }

    void ldapDeVerdade(javax.naming.directory.DirContext ctx, String usuario) throws Exception {
        // ruleid: sentinel-ldap-injection
        ctx.search("ou=pessoas", "(uid=" + usuario + ")", null);
    }

    void xpathDeVerdade(javax.xml.xpath.XPath xpath, org.w3c.dom.Document doc, String nome) throws Exception {
        // ruleid: sentinel-xpath-injection
        xpath.evaluate("//usuario[nome='" + nome + "']", doc);
    }

    // Spring MVC liga parâmetros de handler sem anotação aos parâmetros da requisição.
    @GetMapping("/rce")
    public String cmdiParametroSemAnotacao(String cmd) throws Exception {
        // ruleid: sentinel-command-injection-requisicao, sentinel-command-injection-variable
        Runtime.getRuntime().exec(cmd);
        return "ok";
    }

    @PostMapping
    public String cmdiParametroSemAnotacaoPost(String cmd) throws Exception {
        // ruleid: sentinel-command-injection-requisicao
        new ProcessBuilder(cmd, "-x").start();
        return "ok";
    }

    @GetMapping("/ok")
    public String cmdiParametroNumerico(int n) throws Exception {
        // ok: sentinel-command-injection-requisicao
        new ProcessBuilder("ls", String.valueOf(n)).start();
        return "ok";
    }

    public String cmdiMetodoSemMapeamento(String cmd) throws Exception {
        // ok: sentinel-command-injection-requisicao
        new ProcessBuilder(cmd, "-x").start();
        return "ok";
    }

    void ldapDtoGetter(org.springframework.ldap.core.LdapTemplate ldapTemplate, @RequestBody DtoLogin req) {
        String filtro = "(&(uid=" + req.getUsername() + "))";
        // ruleid: sentinel-ldap-injection
        ldapTemplate.search("ou=users", filtro, (a) -> a);
    }

    void ldapDtoGetterFixo(org.springframework.ldap.core.LdapTemplate ldapTemplate, @RequestBody DtoLogin req) {
        // ok: sentinel-ldap-injection
        ldapTemplate.search("ou=users", "(uid=admin)", (a) -> a);
    }

    void xpathDtoGetter(javax.xml.xpath.XPath xp, org.w3c.dom.Document doc, @RequestBody DtoLogin req) throws Exception {
        String expr = "//user[username='" + req.getUsername() + "']";
        // ruleid: sentinel-xpath-injection
        xp.compile(expr);
    }

    static class DtoLogin { String getUsername() { return ""; } }

    void xpathMapDoCorpo(javax.xml.xpath.XPath xp, @RequestBody Map<String, String> corpo) throws Exception {
        String usuario = corpo.get("username");
        // ruleid: sentinel-xpath-injection
        xp.compile("//user[username='" + usuario + "']");
    }

    void xpathMapSemCorpo(javax.xml.xpath.XPath xp, java.util.Map<String, String> config) throws Exception {
        String usuario = config.get("username");
        // ok: sentinel-xpath-injection
        xp.compile("//user[username='" + usuario + "']");
    }

    void xpathComEscape(javax.xml.xpath.XPath xp, @RequestBody Map<String, String> corpo) throws Exception {
        String usuario = Seguranca.escapeXPath(corpo.get("username"));
        // ok: sentinel-xpath-injection
        xp.compile("//user[username='" + usuario + "']");
    }

    static class Seguranca { static String escapeXPath(String v) { return v; } }
}

class SqlConcatenadoExecutado {
    private String conta;

    void variavelMontada(java.sql.Statement st) throws Exception {
        String q = "SELECT * FROM user_data WHERE last_name = '" + conta + "'";
        // ruleid: sentinel-sql-concatenado-executado
        st.executeQuery(q);
    }

    void direto(java.sql.Statement st) throws Exception {
        // ruleid: sentinel-sql-concatenado-executado
        st.executeUpdate("DELETE FROM users WHERE id = " + conta);
    }

    void dentroDeTry(java.sql.Connection c) throws Exception {
        String q = "UPDATE users SET name = '" + conta + "' WHERE id = 1";
        try {
            java.sql.Statement st = c.createStatement();
            // ruleid: sentinel-sql-concatenado-executado
            st.execute(q);
        } finally { }
    }

    void seguros(java.sql.Connection c, java.sql.Statement st) throws Exception {
        // ok: sentinel-sql-concatenado-executado
        st.executeQuery("SELECT * FROM users WHERE x = " + MAX_ID);
        // ok: sentinel-sql-concatenado-executado
        st.executeQuery("SELECT * FROM users " + "WHERE x = 1");
        // ok: sentinel-sql-concatenado-executado
        java.sql.PreparedStatement ps = c.prepareStatement("SELECT * FROM users WHERE n = ?");
        // ok: sentinel-sql-concatenado-executado
        st.executeQuery("SELECT 1");
        // ok: sentinel-sql-concatenado-executado
        log.info("select the best from " + conta);
    }

    // Spring JdbcTemplate: mesma falha, outro sumidouro (query, update, queryForObject...)
    void jdbcTemplate(org.springframework.jdbc.core.JdbcTemplate jt, String username) {
        String q = "select * from account where username='" + username + "'";
        // ruleid: sentinel-sql-concatenado-executado, sentinel-sql-injection
        jt.query(q, rowMapper);
        // ruleid: sentinel-sql-concatenado-executado
        jt.update("UPDATE creditAccount SET availablebalance='" + conta + "' WHERE id = 1");
        // ruleid: sentinel-sql-concatenado-executado
        jt.queryForObject("SELECT id FROM cashaccount WHERE number = '" + conta + "'", Integer.class);
    }

    void jdbcTemplateSeguro(org.springframework.jdbc.core.JdbcTemplate jt, String username) {
        // ok: sentinel-sql-concatenado-executado
        jt.query("select * from account where username = ?", new Object[] { username }, rowMapper);
        // ok: sentinel-sql-concatenado-executado
        jt.update("UPDATE cashaccount SET availablebalance = ? WHERE number = ?", amount, conta);
        // ok: sentinel-sql-concatenado-executado
        cipher.update("select the best from " + MAX_ID);
    }
}

// switch sobre caractere constante ("ABC".charAt(1)): o ramo escolhido é conhecido no código. Se ele atribui só texto
// constante, o dado da requisição dos outros ramos nunca chega ao comando.
class CmdiSwitchSobreConstante {
    void ramoEscolhidoConstante(javax.servlet.http.HttpServletRequest request) throws Exception {
        String param = request.getHeader("X-Cmd");
        String bar;
        String guess = "ABC";
        char switchTarget = guess.charAt(1); // 'B'

        // comentário entre a escolha e o switch
        switch (switchTarget) {
            case 'A':
                bar = param;
                break;
            case 'B': // ramo escolhido
                bar = "bob";
                break;
            case 'C':
            case 'D':
                bar = param;
                break;
            default:
                bar = "bob's your uncle";
                break;
        }
        String[] argsEnv = {"Foo=bar"};
        Runtime r = Runtime.getRuntime();
        // ok: sentinel-command-injection-requisicao
        r.exec("echo " + bar, argsEnv, new java.io.File("/tmp"));
    }

    void ramoEscolhidoComDadoDoUsuario(javax.servlet.http.HttpServletRequest request) throws Exception {
        String param = request.getHeader("X-Cmd");
        String bar;
        String guess = "ABC";
        char switchTarget = guess.charAt(2);
        switch (switchTarget) {
            case 'A':
                bar = param;
                break;
            case 'B':
                bar = "bob";
                break;
            case 'C':
            case 'D':
                bar = param;
                break;
            default:
                bar = "bob's your uncle";
                break;
        }
        // ruleid: sentinel-command-injection-requisicao, sentinel-command-injection
        Runtime.getRuntime().exec("echo " + bar);
    }

    void ramoConstanteMasRotuloDivideCorpo(javax.servlet.http.HttpServletRequest request) throws Exception {
        String param = request.getParameter("c");
        String bar;
        String guess = "ABC";
        char switchTarget = guess.charAt(1);
        switch (switchTarget) {
            case 'B':
            case 'C':
                bar = param;
                break;
            default:
                bar = "fixo";
                break;
        }
        // ruleid: sentinel-command-injection-requisicao, sentinel-command-injection
        Runtime.getRuntime().exec("echo " + bar);
    }

    void alvoQueVemDaRequisicao(javax.servlet.http.HttpServletRequest request) throws Exception {
        String param = request.getParameter("c");
        String bar;
        String guess = request.getParameter("g");
        char switchTarget = guess.charAt(1);
        switch (switchTarget) {
            case 'A':
                bar = param;
                break;
            case 'B':
                bar = "bob";
                break;
            default:
                bar = param;
                break;
        }
        // ruleid: sentinel-command-injection-requisicao, sentinel-command-injection
        Runtime.getRuntime().exec("echo " + bar);
    }
}

// Regra genérica de concatenação: o valor lido do mapa pela mesma chave constante em que só se guardou texto constante
// é constante, mesmo que outra chave guarde dado externo.
class CmdiConcatenacaoComValorDeMapaConstante {
    void valorLidoPelaChaveConstante(String param) throws Exception {
        String bar = "safe!";
        java.util.HashMap<String, Object> mapa = new java.util.HashMap<String, Object>();
        mapa.put("keyA", "a_Value");
        mapa.put("keyB", param);
        bar = (String) mapa.get("keyB");
        bar = (String) mapa.get("keyA");
        String[] args = {"sh", "-c", "echo " + bar};
        // ok: sentinel-command-injection
        new ProcessBuilder(args);
    }

    void valorLidoPelaChaveVariavel(String param) throws Exception {
        java.util.HashMap<String, Object> mapa = new java.util.HashMap<String, Object>();
        mapa.put("keyA", "a_Value");
        mapa.put("keyB", param);
        String bar = (String) mapa.get("keyB");
        String[] args = {"sh", "-c", "echo " + bar};
        // ruleid: sentinel-command-injection
        new ProcessBuilder(args);
    }

    void chaveConstanteSobrescrita(String param) throws Exception {
        java.util.HashMap<String, Object> mapa = new java.util.HashMap<String, Object>();
        mapa.put("keyA", "a_Value");
        mapa.put("keyA", param);
        String bar = (String) mapa.get("keyA");
        String[] args = {"sh", "-c", "echo " + bar};
        // ruleid: sentinel-command-injection
        new ProcessBuilder(args);
    }

    void variavelReatribuidaDepoisDaLeitura(String param) throws Exception {
        java.util.HashMap<String, Object> mapa = new java.util.HashMap<String, Object>();
        mapa.put("keyA", "a_Value");
        String bar = (String) mapa.get("keyA");
        bar = param;
        String[] args = {"sh", "-c", "echo " + bar};
        // ruleid: sentinel-command-injection
        new ProcessBuilder(args);
    }
}
