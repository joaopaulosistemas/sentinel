// Casos de teste de sentinel-mybatis-anotacao-cifrao
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Param;
import java.util.List;

interface UsuarioMapperAnotado {
    // ruleid: sentinel-mybatis-anotacao-cifrao
    @Select("select * from users where user like '%${user}%'")
    List<Object> buscaVulneravel(String user);

    // ok: sentinel-mybatis-anotacao-cifrao
    @Select("select * from users where user like CONCAT('%', #{user}, '%')")
    List<Object> buscaSegura(@Param("user") String user);

    // ruleid: sentinel-mybatis-anotacao-cifrao
    @Select("select a.id, a.username " +
            "from admin a " +
            "where a.username like '%${keyword}%'")
    List<Object> buscaEmVariasLinhas(@Param("keyword") String keyword);

    // ok: sentinel-mybatis-anotacao-cifrao
    @Select("select a.id, a.username " +
            "from admin a " +
            "where a.username like CONCAT('%', #{keyword}, '%')")
    List<Object> buscaEmVariasLinhasSegura(@Param("keyword") String keyword);

    // ruleid: sentinel-mybatis-anotacao-cifrao
    @Select({"select * from users",
             "where name = '${nome}'"})
    List<Object> buscaEmArray(@Param("nome") String nome);

    // ok: sentinel-mybatis-anotacao-cifrao
    @Select({"select * from users",
             "where name = #{nome}"})
    List<Object> buscaEmArraySegura(@Param("nome") String nome);

    // ruleid: sentinel-mybatis-anotacao-cifrao
    @Select(value = "select * from users order by ${coluna}")
    List<Object> buscaComValue(@Param("coluna") String coluna);

    // ruleid: sentinel-mybatis-anotacao-cifrao
    @Select("""
            select * from users
            where name = '${nome}'
            """)
    List<Object> buscaEmTextBlock(@Param("nome") String nome);

    // ruleid: sentinel-mybatis-anotacao-cifrao
    @Update(value = {"update users set ativo = 0",
                     "where id = ${id}"})
    int desativaEmArray(@Param("id") String id);
}
