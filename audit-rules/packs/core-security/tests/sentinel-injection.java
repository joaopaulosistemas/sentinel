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

    // Mapa lido pela chave constante em que só entrou texto constante: o valor não vem do usuário,
    // mesmo com o dado da requisição guardado em outra chave (o propagador de map.put marca o mapa inteiro).
    void sqlMapaLidoPelaChaveConstante(javax.servlet.http.HttpServletRequest request, java.sql.Statement st) throws Exception {
        String param = request.getParameter("u");
        java.util.HashMap<String, Object> map = new java.util.HashMap<String, Object>();
        map.put("keyA", "a_Value");
        map.put("keyB", param);
        String bar = (String) map.get("keyA");
        // ok: sentinel-sql-injection
        st.executeQuery(bar);
    }

    void sqlMapaLidoPelaChaveDoUsuario(javax.servlet.http.HttpServletRequest request, java.sql.Statement st) throws Exception {
        String param = request.getParameter("u");
        java.util.HashMap<String, Object> map = new java.util.HashMap<String, Object>();
        map.put("keyA", "a_Value");
        map.put("keyB", param);
        String bar = (String) map.get("keyB");
        // ruleid: sentinel-sql-injection
        st.executeQuery(bar);
    }

    void sqlMapaChaveConstanteSobrescrita(javax.servlet.http.HttpServletRequest request, java.sql.Statement st) throws Exception {
        String param = request.getParameter("u");
        java.util.HashMap<String, Object> map = new java.util.HashMap<String, Object>();
        map.put("keyA", "a_Value");
        map.put("keyA", param);
        String bar = (String) map.get("keyA");
        // ruleid: sentinel-sql-injection
        st.executeQuery(bar);
    }

    // Número convertido não carrega aspas nem comandos SQL.
    void sqlParametroConvertidoEmNumero(javax.servlet.http.HttpServletRequest request, java.sql.Statement st) throws Exception {
        int id = Integer.parseInt(request.getParameter("id"));
        // A regra de qualidade da concatenação continua valendo; só a de injeção deixa de marcar.
        // ruleid: sentinel-sql-concatenado-executado
        st.executeQuery("select * from u where id = " + id);
    }

    void sqlNomeDeCabecalho(javax.servlet.http.HttpServletRequest request, java.sql.Statement st) throws Exception {
        String nome = request.getHeaderNames().nextElement();
        // ruleid: sentinel-sql-injection, sentinel-sql-concatenado-executado
        st.executeQuery("select * from u where n = '" + nome + "'");
    }
}

// exec com ambiente, ProcessBuilder.command(...) e ProcessBuilder.environment(): só em receptor Runtime/ProcessBuilder.
class CmdiExecAmbienteECommand {
    interface Comando {
        void exec(String linha);
        Comando command(String nome);
    }

    void execTextoComAmbiente(javax.servlet.http.HttpServletRequest request) throws Exception {
        String bar = request.getParameter("e");
        String[] argsEnv = {bar};
        Runtime r = Runtime.getRuntime();
        // ruleid: sentinel-command-injection-requisicao
        r.exec("/bin/ls", argsEnv, new java.io.File("/tmp"));
    }

    void execAmbienteConstante(javax.servlet.http.HttpServletRequest request) throws Exception {
        String[] argsEnv = {"Foo=bar"};
        Runtime r = Runtime.getRuntime();
        // ok: sentinel-command-injection-requisicao
        r.exec("/bin/ls", argsEnv);
    }

    void commandComLista(javax.servlet.http.HttpServletRequest request) throws Exception {
        String bar = request.getHeader("X-Cmd");
        java.util.List<String> argList = new java.util.ArrayList<String>();
        argList.add("sh");
        argList.add("-c");
        argList.add("echo " + bar);
        ProcessBuilder pb = new ProcessBuilder();
        // ruleid: sentinel-command-injection-requisicao
        pb.command(argList);
        pb.start();
    }

    void commandComVetor(javax.servlet.http.HttpServletRequest request) throws Exception {
        String bar = request.getParameter("c");
        String[] args = {"sh", "-c", "echo " + bar};
        ProcessBuilder pb = new ProcessBuilder();
        // ruleid: sentinel-command-injection-requisicao
        pb.command(args);
    }

    void ambienteDoProcessBuilder(javax.servlet.http.HttpServletRequest request) throws Exception {
        String bar = request.getParameter("lib");
        ProcessBuilder pb = new ProcessBuilder("/usr/bin/relatorio");
        // ruleid: sentinel-command-injection-requisicao
        pb.environment().put("LD_PRELOAD", bar);
        java.util.Map<String, String> env = pb.environment();
        // ruleid: sentinel-command-injection-requisicao
        env.put("PATH", bar);
        // ok: sentinel-command-injection-requisicao
        env.put("LANG", "C.UTF-8");
        pb.start();
    }

    void receptorQueNaoEProcesso(javax.servlet.http.HttpServletRequest request, Comando cli) throws Exception {
        String bar = request.getParameter("c");
        // ok: sentinel-command-injection-requisicao
        cli.exec(bar);
        // ok: sentinel-command-injection-requisicao
        cli.command(bar);
        java.util.Map<String, String> filtros = new java.util.HashMap<String, String>();
        // ok: sentinel-command-injection-requisicao
        filtros.put("nome", bar);
    }

    void mapaLidoPelaChaveConstante(javax.servlet.http.HttpServletRequest request) throws Exception {
        String param = request.getParameter("c");
        java.util.HashMap<String, Object> map = new java.util.HashMap<String, Object>();
        map.put("keyA", "a_Value");
        map.put("keyB", param);
        String bar = (String) map.get("keyA");
        String[] env = {bar};
        // ok: sentinel-command-injection-requisicao
        Runtime.getRuntime().exec(new String[] {"/bin/ls"}, env);
    }

    void mapaLidoPelaChaveDoUsuario(javax.servlet.http.HttpServletRequest request) throws Exception {
        String param = request.getParameter("c");
        java.util.HashMap<String, Object> map = new java.util.HashMap<String, Object>();
        map.put("keyA", "a_Value");
        map.put("keyB", param);
        String bar = (String) map.get("keyB");
        String[] env = {bar};
        // ruleid: sentinel-command-injection-requisicao
        Runtime.getRuntime().exec(new String[] {"/bin/ls"}, env);
    }

    void mapaChaveConstanteSobrescrita(javax.servlet.http.HttpServletRequest request) throws Exception {
        String param = request.getParameter("c");
        java.util.HashMap<String, Object> map = new java.util.HashMap<String, Object>();
        map.put("keyA", "a_Value");
        map.put("keyA", param);
        String bar = (String) map.get("keyA");
        String[] env = {bar};
        // ruleid: sentinel-command-injection-requisicao
        Runtime.getRuntime().exec(new String[] {"/bin/ls"}, env);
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

// L-017: comportamento com --taint-intrafile (o dado segue de um método para outro do mesmo arquivo).
class TaintIntrafileInjecao {
    // Lista de argumentos: o executável é o 1º elemento e a regra genérica (concatenação) não o enxerga; o texto
    // concatenado dentro da lista é um argumento, não um comando de shell. Quem trata lista é sentinel-command-injection-requisicao.
    void comandoComListaDeArgumentos(String host) throws Exception {
        java.util.List<String> argList = new java.util.ArrayList<String>();
        argList.add("ping");
        argList.add("echo " + host);
        // ok: sentinel-command-injection
        new ProcessBuilder(argList);
    }

    void comandoComVetorDeArgumentos(String host) throws Exception {
        String[] args = {"ping", "echo " + host};
        // ok: sentinel-command-injection
        new ProcessBuilder(args);
    }

    // O texto concatenado como executável (sozinho ou como 1º elemento de uma lista/vetor escrito no local) continua apontado.
    void comandoConcatenadoContinuaApontado(String host) throws Exception {
        // ruleid: sentinel-command-injection
        new ProcessBuilder("ping " + host);
        // ruleid: sentinel-command-injection
        new ProcessBuilder(new String[] {"ping " + host});
        // ruleid: sentinel-command-injection
        Runtime.getRuntime().exec(new String[] {"ping " + host, "-c"});
        // ruleid: sentinel-command-injection
        new ProcessBuilder(java.util.Arrays.asList("ping " + host, "-c"));
        // ok: sentinel-command-injection
        new ProcessBuilder(new String[] {"ping", "echo " + host});
        // ok: sentinel-command-injection
        new ProcessBuilder(java.util.Arrays.asList("ping", "echo " + host));
    }

    // Base64, URL e afins só mudam a representação: o valor continua vindo do usuário.
    void ldapBase64NaoEscapa(javax.naming.directory.DirContext ctx, String usuario) throws Exception {
        String codificado = new String(org.apache.commons.codec.binary.Base64.encodeBase64(usuario.getBytes()));
        // ruleid: sentinel-ldap-injection
        ctx.search("ou=pessoas", "(uid=" + codificado + ")", null);
    }

    void ldapEscapadoNaoEhApontado(javax.naming.directory.DirContext ctx, String usuario) throws Exception {
        String seguro = org.owasp.esapi.ESAPI.encoder().encodeForLDAP(usuario);
        // ok: sentinel-ldap-injection
        ctx.search("ou=pessoas", "(uid=" + seguro + ")", null);
        // ok: sentinel-ldap-injection
        ctx.search("ou=pessoas", "(uid=" + LdapUtils.escapeFilter(usuario) + ")", null);
    }

    void xpathBase64NaoEscapa(javax.xml.xpath.XPath xpath, org.w3c.dom.Document doc, String nome) throws Exception {
        String codificado = new String(org.apache.commons.codec.binary.Base64.encodeBase64(nome.getBytes()));
        // ruleid: sentinel-xpath-injection
        xpath.evaluate("//usuario[nome='" + codificado + "']", doc);
    }

    void xpathEscapadoNaoEhApontado(javax.xml.xpath.XPath xpath, org.w3c.dom.Document doc, String nome) throws Exception {
        String seguro = org.owasp.esapi.ESAPI.encoder().encodeForXPath(nome);
        // ok: sentinel-xpath-injection
        xpath.evaluate("//usuario[nome='" + seguro + "']", doc);
    }

    static class LdapUtils {
        static String escapeFilter(String valor) {
            return valor.replace("*", "\\2a");
        }
    }
}

// Ramo que nunca executa: a condição é feita só de literais e constantes locais. O Opengrep (--taint-intrafile) já
// descarta esse ramo; o Semgrep não, e o sanitizador de ramo morto nas regras deixa os dois motores iguais.
// Condição que depende de dado externo continua achado.
class RamoMortoInjecao {
    void sqlIfVerdadeiroGuardaConstante(javax.servlet.http.HttpServletRequest request, java.sql.Statement st) throws Exception {
        String param = request.getParameter("u");
        String bar;
        int num = 86;
        if ((7 * 42) - num > 200) bar = "constante";
        else bar = param;
        // ok: sentinel-sql-injection
        st.executeQuery(bar);
    }

    void sqlIfVerdadeiroGuardaParametro(javax.servlet.http.HttpServletRequest request, java.sql.Statement st) throws Exception {
        String param = request.getParameter("u");
        String bar;
        int num = 196;
        if ((500 / 42) + num > 200) bar = param;
        else bar = "constante";
        // ruleid: sentinel-sql-injection
        st.executeQuery(bar);
    }

    void sqlIfFalsoComChaves(javax.servlet.http.HttpServletRequest request, java.sql.Statement st) throws Exception {
        String param = request.getParameter("u");
        String bar;
        int num = 86;
        if ((500 / 42) + num > 200) {
            bar = param;
        } else {
            bar = "constante";
        }
        // ok: sentinel-sql-injection
        st.executeQuery(bar);
    }

    void sqlTernarioVerdadeiro(javax.servlet.http.HttpServletRequest request, java.sql.Statement st) throws Exception {
        String param = request.getParameter("u");
        int num = 106;
        String bar = (7 * 18) + num > 200 ? "constante" : param;
        // ok: sentinel-sql-injection
        st.executeQuery(bar);
    }

    void sqlTernarioFalso(javax.servlet.http.HttpServletRequest request, java.sql.Statement st) throws Exception {
        String param = request.getParameter("u");
        int num = 106;
        String bar = (7 * 42) - num > 200 ? "constante" : param;
        // ruleid: sentinel-sql-injection
        st.executeQuery(bar);
    }

    void sqlCondicaoDoUsuario(javax.servlet.http.HttpServletRequest request, java.sql.Statement st) throws Exception {
        String param = request.getParameter("u");
        String bar;
        if (param.length() > 200) bar = "constante";
        else bar = param;
        // ruleid: sentinel-sql-injection
        st.executeQuery(bar);
    }

    void ldapRamoMorto(javax.naming.directory.DirContext ctx, String usuario) throws Exception {
        int num = 106;
        String bar = (7 * 18) + num > 200 ? "admin" : usuario;
        // ok: sentinel-ldap-injection
        ctx.search("dc=empresa", "(uid=" + bar + ")", null);
    }

    void ldapRamoVivo(javax.naming.directory.DirContext ctx, String usuario) throws Exception {
        int num = 106;
        String bar = (7 * 42) - num > 200 ? "admin" : usuario;
        // ruleid: sentinel-ldap-injection
        ctx.search("dc=empresa", "(uid=" + bar + ")", null);
    }

    void xpathRamoMorto(javax.xml.xpath.XPath xp, String id, org.w3c.dom.Document doc) throws Exception {
        String bar;
        int num = 86;
        if ((7 * 42) - num > 200) bar = "1";
        else bar = id;
        // ok: sentinel-xpath-injection
        xp.evaluate("//usuario[@id='" + bar + "']", doc);
    }

    void xpathRamoVivo(javax.xml.xpath.XPath xp, String id, org.w3c.dom.Document doc) throws Exception {
        String bar;
        int num = 196;
        if ((500 / 42) + num > 200) bar = id;
        else bar = "1";
        // ruleid: sentinel-xpath-injection
        xp.evaluate("//usuario[@id='" + bar + "']", doc);
    }

    void comandoRamoMorto(javax.servlet.http.HttpServletRequest request) throws Exception {
        String param = request.getParameter("host");
        int num = 106;
        String bar = (7 * 18) + num > 200 ? "localhost" : param;
        // ok: sentinel-command-injection-requisicao
        Runtime.getRuntime().exec(bar, new String[]{"A=1"});
    }

    void comandoRamoVivo(javax.servlet.http.HttpServletRequest request) throws Exception {
        String param = request.getParameter("host");
        int num = 106;
        String bar = (7 * 42) - num > 200 ? "localhost" : param;
        // ruleid: sentinel-command-injection-requisicao
        Runtime.getRuntime().exec(bar, new String[]{"A=1"});
    }
}

// L-077: a conversão para tipo numérico (parse* ou valueOf) descarta aspas, metacaracteres e comandos em todas as regras de injeção
class ConversaoNumericaLimpaODado {
    void sqlValueOf(Statement st, String idTexto) throws Exception {
        Long id = Long.valueOf(idTexto);
        // só a regra de qualidade da concatenação marca; a de injeção não (dado convertido)
        // ruleid: sentinel-sql-concatenado-executado
        st.executeQuery("SELECT * FROM usuario WHERE id = " + id);
    }

    void sqlParse(Statement st, String idTexto) throws Exception {
        int id = Integer.parseInt(idTexto);
        // só a regra de qualidade da concatenação marca; a de injeção não (dado convertido)
        // ruleid: sentinel-sql-concatenado-executado
        st.executeQuery("SELECT * FROM usuario WHERE id = " + id);
    }

    void sqlSemConversao(Statement st, String idTexto) throws Exception {
        // ruleid: sentinel-sql-injection, sentinel-sql-concatenado-executado
        st.executeQuery("SELECT * FROM usuario WHERE id = " + idTexto);
    }

    void comandoValueOf(javax.servlet.http.HttpServletRequest request) throws Exception {
        Integer n = Integer.valueOf(request.getParameter("n"));
        // só a regra genérica da concatenação marca; a da requisição não (dado convertido)
        // ruleid: sentinel-command-injection
        Runtime.getRuntime().exec("ping -c " + n);
    }

    void comandoSemConversao(javax.servlet.http.HttpServletRequest request) throws Exception {
        String n = request.getParameter("n");
        // ruleid: sentinel-command-injection, sentinel-command-injection-requisicao
        Runtime.getRuntime().exec("ping -c " + n);
    }

    void ldapParse(javax.naming.directory.DirContext ctx, String idTexto) throws Exception {
        int id = Integer.parseInt(idTexto);
        // ok: sentinel-ldap-injection
        ctx.search("dc=empresa", "(uidNumber=" + id + ")", null);
    }

    void ldapValueOf(javax.naming.directory.DirContext ctx, String idTexto) throws Exception {
        Long id = Long.valueOf(idTexto);
        // ok: sentinel-ldap-injection
        ctx.search("dc=empresa", "(uidNumber=" + id + ")", null);
    }

    void ldapSemConversao(javax.naming.directory.DirContext ctx, String idTexto) throws Exception {
        // ruleid: sentinel-ldap-injection
        ctx.search("dc=empresa", "(uidNumber=" + idTexto + ")", null);
    }

    void xpathParse(javax.xml.xpath.XPath xp, String idTexto, org.w3c.dom.Document doc) throws Exception {
        long id = Long.parseLong(idTexto);
        // ok: sentinel-xpath-injection
        xp.evaluate("//usuario[@id=" + id + "]", doc);
    }

    void xpathValueOf(javax.xml.xpath.XPath xp, String idTexto, org.w3c.dom.Document doc) throws Exception {
        Integer id = Integer.valueOf(idTexto);
        // ok: sentinel-xpath-injection
        xp.evaluate("//usuario[@id=" + id + "]", doc);
    }

    void xpathSemConversao(javax.xml.xpath.XPath xp, String idTexto, org.w3c.dom.Document doc) throws Exception {
        // ruleid: sentinel-xpath-injection
        xp.evaluate("//usuario[@id=" + idTexto + "]", doc);
    }
}

// L-078: lista permitida ou regex restritiva que interrompe o fluxo (throw/return) limpa o dado nas regras de injeção.
// Os avisos sintáticos (sql-concatenado-executado, command-injection, command-injection-variable) continuam marcando.
class ListaPermitidaInterrompeOFluxo {
    static final java.util.Set<String> COLUNAS = java.util.Set.of("nome", "email");

    void sqlLista(Statement st, javax.servlet.http.HttpServletRequest request) throws Exception {
        String o = request.getParameter("o");
        if (!java.util.Set.of("a", "b").contains(o)) throw new IllegalArgumentException();
        // só a regra de qualidade da concatenação marca; a de injeção não (dado na lista permitida)
        // ruleid: sentinel-sql-concatenado-executado
        st.executeQuery("SELECT * FROM usuario ORDER BY " + o);
        // ok: sentinel-sql-injection
        st.executeQuery(String.format("SELECT * FROM %s", o));
    }

    void sqlListaComBloco(Statement st, String o) throws Exception {
        if (!COLUNAS.contains(o)) {
            throw new IllegalArgumentException("coluna");
        }
        // ok: sentinel-sql-injection
        st.executeUpdate(String.format("DELETE FROM usuario ORDER BY %s", o));
    }

    String sqlRegexRetorna(Statement st, String o) throws Exception {
        if (!o.matches("[a-z]+")) return null;
        // ok: sentinel-sql-injection
        st.executeQuery(String.format("SELECT * FROM %s", o));
        return o;
    }

    void sqlRegexEscapes(Statement st, String o) throws Exception {
        if (!o.matches("^(?:asc|desc)|\\d{1,3}\\.[A-Z_-]*$")) {
            return;
        }
        // ok: sentinel-sql-injection
        st.executeQuery(String.format("SELECT * FROM %s", o));
    }

    void sqlListaSemInterrupcao(Statement st, String o) throws Exception {
        if (!COLUNAS.contains(o)) {
            System.out.println("coluna desconhecida");
        }
        // ruleid: sentinel-sql-injection
        st.executeQuery(String.format("SELECT * FROM %s", o));
    }

    void sqlRegexSemInterrupcao(Statement st, String o) throws Exception {
        if (!o.matches("[a-z]+")) {
            System.out.println("fora do padrão");
        }
        // ruleid: sentinel-sql-injection
        st.executeQuery(String.format("SELECT * FROM %s", o));
    }

    void sqlRegexAceitaTudo(Statement st, String o) throws Exception {
        if (!o.matches(".*")) throw new IllegalArgumentException();
        // ruleid: sentinel-sql-injection
        st.executeQuery(String.format("SELECT * FROM %s", o));
    }

    void sqlRegexAceitaAspas(Statement st, String o) throws Exception {
        if (!o.matches("[^0-9]+")) throw new IllegalArgumentException();
        // ruleid: sentinel-sql-injection
        st.executeQuery(String.format("SELECT * FROM %s", o));
    }

    void sqlRegexIntervaloAberto(Statement st, String o) throws Exception {
        if (!o.matches("[.-z]+")) return;
        // ruleid: sentinel-sql-injection
        st.executeQuery(String.format("SELECT * FROM %s", o));
    }

    void sqlRegexAlternativaAberta(Statement st, String o) throws Exception {
        if (!o.matches("[a-z]+|.+")) return;
        // ruleid: sentinel-sql-injection
        st.executeQuery(String.format("SELECT * FROM %s", o));
    }

    void cmdiLista(javax.servlet.http.HttpServletRequest request) throws Exception {
        String o = request.getParameter("o");
        if (!java.util.Set.of("ls", "df").contains(o)) throw new IllegalArgumentException();
        // só o aviso sintático de variável marca; a regra da requisição não (dado validado)
        // ruleid: sentinel-command-injection-variable
        Runtime.getRuntime().exec(o);
    }

    void cmdiRegex(javax.servlet.http.HttpServletRequest request) throws Exception {
        String o = request.getParameter("o");
        if (!o.matches("[a-z]+")) return;
        // só o aviso sintático de variável marca; a regra da requisição não (dado validado)
        // ruleid: sentinel-command-injection-variable
        Runtime.getRuntime().exec(o);
    }

    void cmdiSemInterrupcao(javax.servlet.http.HttpServletRequest request) throws Exception {
        String o = request.getParameter("o");
        if (!o.matches("[a-z]+")) {
            System.out.println("fora do padrão");
        }
        // ruleid: sentinel-command-injection-requisicao, sentinel-command-injection-variable
        Runtime.getRuntime().exec(o);
    }

    void cmdiRegexAceitaTudo(javax.servlet.http.HttpServletRequest request) throws Exception {
        String o = request.getParameter("o");
        if (!o.matches(".*")) return;
        // ruleid: sentinel-command-injection-requisicao, sentinel-command-injection-variable
        Runtime.getRuntime().exec(o);
    }

    void ldapLista(javax.naming.directory.DirContext ctx, String o) throws Exception {
        if (!java.util.Set.of("a", "b").contains(o)) throw new IllegalArgumentException();
        // ok: sentinel-ldap-injection
        ctx.search("dc=empresa", "(uid=" + o + ")", null);
    }

    void ldapRegex(javax.naming.directory.DirContext ctx, String o) throws Exception {
        if (!o.matches("[a-z]+")) return;
        // ok: sentinel-ldap-injection
        ctx.search("dc=empresa", "(uid=" + o + ")", null);
    }

    void ldapSemInterrupcao(javax.naming.directory.DirContext ctx, String o) throws Exception {
        if (!java.util.Set.of("a", "b").contains(o)) {
            System.out.println("fora da lista");
        }
        // ruleid: sentinel-ldap-injection
        ctx.search("dc=empresa", "(uid=" + o + ")", null);
    }

    void ldapRegexAceitaTudo(javax.naming.directory.DirContext ctx, String o) throws Exception {
        if (!o.matches(".*")) return;
        // ruleid: sentinel-ldap-injection
        ctx.search("dc=empresa", "(uid=" + o + ")", null);
    }

    void xpathLista(javax.xml.xpath.XPath xp, String o, org.w3c.dom.Document doc) throws Exception {
        if (!java.util.Set.of("a", "b").contains(o)) throw new IllegalArgumentException();
        // ok: sentinel-xpath-injection
        xp.evaluate("//usuario[@id='" + o + "']", doc);
    }

    void xpathRegex(javax.xml.xpath.XPath xp, String o, org.w3c.dom.Document doc) throws Exception {
        if (!o.matches("[a-z]+")) return;
        // ok: sentinel-xpath-injection
        xp.evaluate("//usuario[@id='" + o + "']", doc);
    }

    void xpathSemInterrupcao(javax.xml.xpath.XPath xp, String o, org.w3c.dom.Document doc) throws Exception {
        if (!o.matches("[a-z]+")) {
            System.out.println("fora do padrão");
        }
        // ruleid: sentinel-xpath-injection
        xp.evaluate("//usuario[@id='" + o + "']", doc);
    }

    void xpathRegexAceitaTudo(javax.xml.xpath.XPath xp, String o, org.w3c.dom.Document doc) throws Exception {
        if (!o.matches(".*")) throw new IllegalArgumentException();
        // ruleid: sentinel-xpath-injection
        xp.evaluate("//usuario[@id='" + o + "']", doc);
    }
}
