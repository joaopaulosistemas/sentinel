// Casos de teste de sentinel-java-bugs.yml
import java.text.SimpleDateFormat;
import java.time.format.DateTimeFormatter;

class DatasBugs {
    void formatos() {
        // ruleid: sentinel-java-ano-da-semana
        new SimpleDateFormat("YYYY-MM-dd");
        // ruleid: sentinel-java-ano-da-semana
        DateTimeFormatter.ofPattern("dd/MM/YYYY HH:mm");
        // ruleid: sentinel-java-ano-da-semana
        new java.text.SimpleDateFormat("YY/MM");

        // ok: sentinel-java-ano-da-semana
        new SimpleDateFormat("yyyy-MM-dd");
        // ok: sentinel-java-ano-da-semana
        DateTimeFormatter.ofPattern("YYYY-'W'ww");
        // ok: sentinel-java-ano-da-semana
        DateTimeFormatter.ofPattern("uuuu-MM-dd");
    }
}
