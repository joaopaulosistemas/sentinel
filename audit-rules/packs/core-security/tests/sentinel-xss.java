class XssJavaCases {
    void resposta(javax.servlet.http.HttpServletResponse resp, String nome) throws Exception {
        // ruleid: sentinel-xss-response-write
        resp.getWriter().println(nome);
        // ruleid: sentinel-xss-response-write
        resp.getWriter().write(nome);
        // ok: sentinel-xss-response-write
        resp.getWriter().println("<h1>Olá</h1>");
    }
}

// Ramo que nunca executa (condição só de literais e constantes locais): o sanitizador de ramo morto
// das regras descarta esse ramo nos dois motores (Opengrep e Semgrep).
class XssRamoMorto {
    void ramoMorto(javax.servlet.http.HttpServletResponse resp, String nome) throws Exception {
        String bar;
        int num = 86;
        if ((7 * 42) - num > 200) bar = "visitante";
        else bar = nome;
        // ok: sentinel-xss-response-write
        resp.getWriter().println(bar);
    }

    void ramoVivo(javax.servlet.http.HttpServletResponse resp, String nome) throws Exception {
        int num = 106;
        String bar = (7 * 42) - num > 200 ? "visitante" : nome;
        // ruleid: sentinel-xss-response-write
        resp.getWriter().println(bar);
    }
}
