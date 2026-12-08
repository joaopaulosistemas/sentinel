<html>
  <body>
    <!-- ruleid: sentinel-xss-jsp-unescaped-output -->
    <p><%= request.getParameter("nome") %></p>
    <!-- ok: sentinel-xss-jsp-unescaped-output -->
    <p><c:out value="${param.nome}" /></p>
    <!-- ok: sentinel-xss-jsp-unescaped-output -->
    <p><%= bundle.getString("paragraph.info.1") %></p>
    <!-- ok: sentinel-xss-jsp-unescaped-output -->
    <p><%= Encode.forHtml(request.getParameter("nome")) %></p>
    <!-- ok: sentinel-xss-jsp-unescaped-output -->
    <p><%= org.apache.commons.lang3.StringEscapeUtils.escapeHtml4(nome) %></p>
    <!-- ruleid: sentinel-xss-jsp-unescaped-output -->
    <p><%= levelName + request.getParameter("x") %></p>
    <!-- ruleid: sentinel-xss-jsp-unescaped-output -->
    <p><%= rs.getString("nome") %></p>
    <!-- ok: sentinel-xss-jsp-unescaped-output -->
    <a href="<%=path%>/login.jsp">Entrar</a>
    <!-- ok: sentinel-xss-jsp-unescaped-output -->
    <a href="<%= request.getContextPath() %>/login.jsp">Entrar</a>
    <!-- ok: sentinel-xss-jsp-unescaped-output -->
    <p><%= esc(titulo) %></p>
    <!-- ruleid: sentinel-xss-jsp-unescaped-output -->
    <p><%= pathInfo + request.getParameter("x") %></p>
    <!-- ruleid: sentinel-xss-jsp-unescaped-output -->
    <p><%= session.getAttribute("user") %></p>
    <!-- ruleid: sentinel-xss-jsp-unescaped-output -->
    <p><%= esc(titulo) + request.getParameter("x") %></p>
    <!-- ok: sentinel-xss-jsp-unescaped-output -->
    <td><%= post.getCommentCount() %></td>
    <!-- ok: sentinel-xss-jsp-unescaped-output -->
    <td><%=(blabber.getNumberListeners() == 1 ? "Ignore" : "Listen")%></td>
    <!-- ruleid: sentinel-xss-jsp-unescaped-output -->
    <td><%= post.getName() %></td>
    <!-- ruleid: sentinel-xss-jsp-unescaped-output -->
    <td><%= (a ? request.getParameter("x") : "b") %></td>
    <!-- ruleid: sentinel-xss-jsp-unescaped-output -->
    <input value="<%=employee.getFirstName()%>">
    <!-- ok: sentinel-xss-jsp-unescaped-output -->
    <input value="<%=GoatHillsFinancial.VIEWPROFILE_ACTION%>">
      <!-- ok: sentinel-xss-jsp-unescaped-output -->
    <tr class="<%=trClass%>">
        <!-- ok: sentinel-xss-jsp-unescaped-output -->
    <a href="<%= response.encodeURL(request.getContextPath() + "/login") %>">Entrar</a>
    <!-- ok: sentinel-xss-jsp-unescaped-output -->
    <a href=<%= response.encodeURL(request.getContextPath() + "/todo/update?todoId=${currentTodo.id}") %>>Editar</a>
    <!-- ruleid: sentinel-xss-jsp-unescaped-output -->
    <a href="<%= response.encodeURL(request.getParameter("next")) %>">Voltar</a>
    <!-- ruleid: sentinel-xss-jsp-unescaped-output -->
    <a href="<%= response.encodeURL(request.getContextPath() + "/busca?q=" + q) %>">Busca</a>
<!-- ok: sentinel-xss-jsp-unescaped-output -->
    <input type="hidden" name="state" value="<%=base64%>"/>
    <!-- ruleid: sentinel-xss-jsp-unescaped-output -->
    <tr class="<%=classe + request.getParameter("c")%>">
    <!-- ruleid: sentinel-xss-jsp-unescaped-output -->
    <p><%=userName%></p>
</body>
</html>
