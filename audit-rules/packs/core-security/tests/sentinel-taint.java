class T {
    Object a(@RequestParam String nome) {
        // ruleid: sentinel-taint-sql-parametro-http
        return jdbc.queryForObject("select * from c where nome = '" + nome + "'", Object.class);
    }
    Object b(@RequestParam String nome) {
        // ok: sentinel-taint-sql-parametro-http
        return jdbc.queryForObject("select * from c where nome = ?", Object.class, nome);
    }
}

class CaminhoPorCabecalho {
    void a(javax.servlet.http.HttpServletRequest request) {
        String nome = request.getHeaderNames().nextElement();
        // ruleid: sentinel-servlet-path-traversal
        new java.io.File(new java.io.File("/dados"), nome);
    }

    void b(javax.servlet.http.HttpServletRequest request) {
        String nome = request.getHeaderNames().nextElement();
        // ok: sentinel-servlet-path-traversal
        new java.io.File("/dados", java.nio.file.Paths.get(nome).getFileName().toString());
    }


    // ---- achados do sentinel-alvo: a defesa recomendada (caminho canônico + conferência do prefixo) não é achado ----
    void caminhoCanonicoConferido(jakarta.servlet.http.HttpServletRequest request) throws Exception {
        java.io.File base = new java.io.File("/dados/relatorios").getCanonicalFile();
        java.io.File alvo = new java.io.File(base, request.getParameter("arquivo")).getCanonicalFile();
        if (!alvo.toPath().startsWith(base.toPath())) {
            throw new SecurityException("fora da pasta");
        }
        // ok: sentinel-servlet-path-traversal
        new java.io.FileInputStream(alvo);
    }

    void caminhoCanonicoSemConferir(jakarta.servlet.http.HttpServletRequest request) throws Exception {
        java.io.File base = new java.io.File("/dados/relatorios").getCanonicalFile();
        java.io.File alvo = new java.io.File(base, request.getParameter("arquivo")).getCanonicalFile();
        // ruleid: sentinel-servlet-path-traversal
        new java.io.FileInputStream(alvo);
    }
}

// ---- L-002: sanitizadores genéricos de path traversal (normalize + prefixo, lista permitida, regex, constante via mapa) ----
class CaminhoSanitizadoresGenericos {
    static final java.util.Set<String> PERMITIDOS = java.util.Set.of("a.txt", "b.txt");

    void listaPermitida(javax.servlet.http.HttpServletRequest request) throws Exception {
        String nome = request.getParameter("arquivo");
        if (!PERMITIDOS.contains(nome)) {
            throw new SecurityException("arquivo não permitido");
        }
        // ok: sentinel-servlet-path-traversal
        new java.io.FileInputStream("/dados/" + nome);
    }

    void listaConsultadaSemBarrar(javax.servlet.http.HttpServletRequest request) throws Exception {
        String nome = request.getParameter("arquivo");
        if (!PERMITIDOS.contains(nome)) {
            log.warn("arquivo fora da lista");
        }
        // ruleid: sentinel-servlet-path-traversal
        new java.io.FileInputStream("/dados/" + nome);
    }

    void regexValidada(javax.servlet.http.HttpServletRequest request) throws Exception {
        String nome = request.getParameter("arquivo");
        if (!nome.matches("[A-Za-z0-9_-]{1,40}\\.txt")) {
            return;
        }
        // ok: sentinel-servlet-path-traversal
        new java.io.FileInputStream("/dados/" + nome);
    }

    void normalizadoEConferido(javax.servlet.http.HttpServletRequest request) throws Exception {
        java.nio.file.Path base = java.nio.file.Paths.get("/dados").toAbsolutePath().normalize();
        java.nio.file.Path alvo = base.resolve(request.getParameter("arquivo")).normalize();
        if (!alvo.startsWith(base)) {
            throw new SecurityException("fora da pasta");
        }
        // ok: sentinel-servlet-path-traversal
        new java.io.FileInputStream(alvo.toFile());
    }

    void normalizadoSemConferir(javax.servlet.http.HttpServletRequest request) throws Exception {
        java.nio.file.Path base = java.nio.file.Paths.get("/dados");
        java.nio.file.Path alvo = base.resolve(request.getParameter("arquivo")).normalize();
        // ruleid: sentinel-servlet-path-traversal
        new java.io.FileInputStream(alvo.toFile());
    }

    void textoComecaComNaoBasta(javax.servlet.http.HttpServletRequest request) throws Exception {
        String nome = request.getParameter("arquivo");
        if (!nome.startsWith("relatorio")) {
            return;
        }
        // ruleid: sentinel-servlet-path-traversal
        new java.io.FileInputStream("/dados/" + nome);
    }

    void constanteViaMapa(javax.servlet.http.HttpServletRequest request) throws Exception {
        String param = request.getParameter("arquivo");
        java.util.HashMap<String, Object> mapa = new java.util.HashMap<String, Object>();
        mapa.put("fixo", "padrao.txt");
        mapa.put("cliente", param);
        String nome = (String) mapa.get("fixo");
        // ok: sentinel-servlet-path-traversal
        new java.io.FileInputStream("/dados/" + nome);
    }

    void clienteViaMapa(javax.servlet.http.HttpServletRequest request) throws Exception {
        String param = request.getParameter("arquivo");
        java.util.HashMap<String, Object> mapa = new java.util.HashMap<String, Object>();
        mapa.put("fixo", "padrao.txt");
        mapa.put("cliente", param);
        String nome = (String) mapa.get("cliente");
        // ruleid: sentinel-servlet-path-traversal
        new java.io.FileInputStream("/dados/" + nome);
    }
}

// ---- L-002: fronteira de confiança. Escapar HTML não valida; lista permitida, regex e conversão de tipo validam ----
class SessaoSanitizadores {
    static final java.util.Set<String> PERFIS = java.util.Set.of("leitor", "editor");

    void escapadoNaoEValidado(javax.servlet.http.HttpServletRequest request) {
        String perfil = request.getParameter("perfil");
        String bar = org.springframework.web.util.HtmlUtils.htmlEscape(perfil);
        // ruleid: sentinel-servlet-trust-boundary
        request.getSession().setAttribute("perfil", bar);
    }

    void esapiNaoEValidacao(javax.servlet.http.HttpServletRequest request) {
        String perfil = request.getParameter("perfil");
        String bar = org.owasp.esapi.ESAPI.encoder().encodeForHTML(perfil);
        // ruleid: sentinel-servlet-trust-boundary
        request.getSession().putValue("perfil", bar);
    }

    void stringValueOfNaoValida(javax.servlet.http.HttpServletRequest request) {
        String perfil = String.valueOf(request.getParameter("perfil"));
        // ruleid: sentinel-servlet-trust-boundary
        request.getSession().setAttribute("perfil", perfil);
    }

    void convertidoParaNumero(javax.servlet.http.HttpServletRequest request) {
        int pagina = Integer.parseInt(request.getParameter("pagina"));
        // ok: sentinel-servlet-trust-boundary
        request.getSession().setAttribute("pagina", pagina);
    }

    void perfilDaLista(javax.servlet.http.HttpServletRequest request) {
        String perfil = request.getParameter("perfil");
        if (!PERFIS.contains(perfil)) {
            throw new IllegalArgumentException("perfil inválido");
        }
        // ok: sentinel-servlet-trust-boundary
        request.getSession().setAttribute("perfil", perfil);
    }

    void perfilPorRegex(javax.servlet.http.HttpServletRequest request) {
        String perfil = request.getParameter("perfil");
        if (!perfil.matches("[a-z]{3,20}")) {
            return;
        }
        // ok: sentinel-servlet-trust-boundary
        request.getSession().setAttribute("perfil", perfil);
    }

    // a própria remediação da regra (remediation.yml) não pode ser achado
    void remediacaoDaRegra(javax.servlet.http.HttpServletRequest request, javax.servlet.http.HttpSession session) {
        String usuario = request.getParameter("usuario");
        if (!usuario.matches("[a-z0-9._-]{3,32}")) throw new IllegalArgumentException();
        // ok: sentinel-servlet-trust-boundary
        session.setAttribute("usuario", usuario);
    }

    void semValidar(javax.servlet.http.HttpServletRequest request, javax.servlet.http.HttpSession session) {
        String usuario = request.getParameter("usuario");
        // ruleid: sentinel-servlet-trust-boundary
        session.setAttribute("usuario", usuario);
    }

    void constanteViaMapa(javax.servlet.http.HttpServletRequest request) {
        String param = request.getParameter("perfil");
        java.util.HashMap<String, Object> mapa = new java.util.HashMap<String, Object>();
        mapa.put("padrao", "leitor");
        mapa.put("cliente", param);
        String perfil = (String) mapa.get("padrao");
        // ok: sentinel-servlet-trust-boundary
        request.getSession().setAttribute("perfil", perfil);
    }

    void clienteViaMapa(javax.servlet.http.HttpServletRequest request) {
        String param = request.getParameter("perfil");
        java.util.HashMap<String, Object> mapa = new java.util.HashMap<String, Object>();
        mapa.put("padrao", "leitor");
        mapa.put("cliente", param);
        String perfil = (String) mapa.get("cliente");
        // ruleid: sentinel-servlet-trust-boundary
        request.getSession().setAttribute("perfil", perfil);
    }
}

// Ramo que nunca executa (condição só de literais e constantes locais): o sanitizador de ramo morto
// das regras descarta esse ramo nos dois motores (Opengrep e Semgrep).
class RamoMortoTaint {
    void sessaoRamoMorto(javax.servlet.http.HttpServletRequest request) {
        String param = request.getParameter("perfil");
        int num = 106;
        String bar = (7 * 18) + num > 200 ? "visitante" : param;
        // ok: sentinel-servlet-trust-boundary
        request.getSession().setAttribute("perfil", bar);
    }

    void sessaoRamoVivo(javax.servlet.http.HttpServletRequest request) {
        String param = request.getParameter("perfil");
        int num = 106;
        String bar = (7 * 42) - num > 200 ? "visitante" : param;
        // ruleid: sentinel-servlet-trust-boundary
        request.getSession().setAttribute("perfil", bar);
    }

    void caminhoRamoMorto(javax.servlet.http.HttpServletRequest request) {
        String param = request.getParameter("arquivo");
        String bar;
        int num = 86;
        if ((7 * 42) - num > 200) bar = "fixo.txt";
        else bar = param;
        // ok: sentinel-servlet-path-traversal
        java.io.File f = new java.io.File("/dados/" + bar);
    }

    void caminhoRamoVivo(javax.servlet.http.HttpServletRequest request) {
        String param = request.getParameter("arquivo");
        String bar;
        int num = 196;
        if ((500 / 42) + num > 200) bar = param;
        else bar = "fixo.txt";
        // ruleid: sentinel-servlet-path-traversal
        java.io.File f = new java.io.File("/dados/" + bar);
    }

    Object sqlRamoMorto(@RequestParam String nome) {
        int num = 106;
        String bar = (7 * 18) + num > 200 ? "todos" : nome;
        // ok: sentinel-taint-sql-parametro-http
        return jdbc.queryForObject("select * from c where nome = '" + bar + "'", Object.class);
    }

    Object sqlRamoVivo(@RequestParam String nome) {
        int num = 106;
        String bar = (7 * 42) - num > 200 ? "todos" : nome;
        // ruleid: sentinel-taint-sql-parametro-http
        return jdbc.queryForObject("select * from c where nome = '" + bar + "'", Object.class);
    }
}

// L-077: a conversão para tipo numérico (parse* ou valueOf) descarta aspas e `../` nas regras de taint da requisição
class ConversaoNumericaNoTaint {
    Object sqlValueOf(@RequestParam String nome) {
        Long id = Long.valueOf(nome);
        // ok: sentinel-taint-sql-parametro-http
        return jdbc.queryForObject("select * from c where id = " + id, Object.class);
    }

    Object sqlSemConversao(@RequestParam String nome) {
        // ruleid: sentinel-taint-sql-parametro-http
        return jdbc.queryForObject("select * from c where id = " + nome, Object.class);
    }

    void caminhoParse(javax.servlet.http.HttpServletRequest request) {
        int id = Integer.parseInt(request.getParameter("id"));
        // ok: sentinel-servlet-path-traversal
        new java.io.File("/dados/" + id);
    }

    void caminhoValueOf(javax.servlet.http.HttpServletRequest request) {
        Long id = Long.valueOf(request.getParameter("id"));
        // ok: sentinel-servlet-path-traversal
        new java.io.File("/dados/" + id);
    }

    void caminhoSemConversao(javax.servlet.http.HttpServletRequest request) {
        String id = request.getParameter("id");
        // ruleid: sentinel-servlet-path-traversal
        new java.io.File("/dados/" + id);
    }
}
