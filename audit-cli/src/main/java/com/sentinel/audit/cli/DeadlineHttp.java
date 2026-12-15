package com.sentinel.audit.cli;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Envio com prazo até o fim do corpo. {@code HttpRequest.timeout} não basta: até o Java 25 ele só vale
 * até o cabeçalho chegar, e uma API que trave no meio da resposta seguraria o pipeline para sempre.
 */
final class DeadlineHttp {

    private DeadlineHttp() {
    }

    /** Devolve a resposta completa ou lança {@link IOException} se ela não chegar dentro de {@code timeout}. */
    static HttpResponse<String> send(HttpClient client, HttpRequest request, Duration timeout)
            throws IOException, InterruptedException {
        CompletableFuture<HttpResponse<String>> pending =
                client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        try {
            return pending.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new IOException("A API não respondeu em " + timeout.toSeconds() + " s: "
                    + request.method() + " " + request.uri().getPath(), e);
        } catch (ExecutionException e) {
            throw new IOException("Falha na comunicação com a API: " + e.getCause(), e.getCause());
        } finally {
            pending.cancel(true);   // sem efeito se já terminou; libera a conexão se não
        }
    }
}
