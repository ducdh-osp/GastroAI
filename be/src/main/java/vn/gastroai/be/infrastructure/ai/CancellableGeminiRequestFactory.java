package vn.gastroai.be.infrastructure.ai;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.AbstractBufferingClientHttpRequest;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import vn.gastroai.be.application.chat.GenerationCancellation;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.ExecutionException;

/** Cancels HTTP both before response headers and while blocked waiting for the next token. */
public final class CancellableGeminiRequestFactory implements ClientHttpRequestFactory {
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
    private final ClientHttpRequestFactory defaultFactory = new JdkClientHttpRequestFactory();

    @Override public ClientHttpRequest createRequest(URI uri, HttpMethod method) throws IOException {
        // Indexing and other non-chat calls retain their normal HTTP request lifecycle.
        if (GenerationCancellation.current() == null) return defaultFactory.createRequest(uri, method);
        return new AbstractBufferingClientHttpRequest() {
            @Override public HttpMethod getMethod() { return method; }
            @Override public URI getURI() { return uri; }
            @Override protected ClientHttpResponse executeInternal(HttpHeaders headers, byte[] body) throws IOException {
                GenerationCancellation.checkpoint();
                var builder = HttpRequest.newBuilder(uri).timeout(Duration.ofMinutes(4))
                        .method(method.name(), HttpRequest.BodyPublishers.ofByteArray(body));
                headers.forEach((name, values) -> {
                    if (!name.equalsIgnoreCase("Content-Length") && !name.equalsIgnoreCase("Host")) {
                        values.forEach(value -> builder.header(name, value));
                    }
                });
                var future = client.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
                GenerationCancellation scope = GenerationCancellation.current();
                AutoCloseable pending = scope == null ? () -> {} : scope.onCancel(() -> future.cancel(true));
                try {
                    HttpResponse<InputStream> response = future.get();
                    InputStream stream = response.body();
                    // Closing a body may wait on I/O; never hold up the new chat request.
                    AutoCloseable reading = scope == null ? () -> {} : scope.onCancel(() ->
                            Thread.startVirtualThread(() -> closeQuietly(stream)));
                    if (scope != null && scope.isCancelled()) {
                        closeQuietly(stream);
                        scope.check();
                    }
                    HttpHeaders responseHeaders = new HttpHeaders();
                    response.headers().map().forEach(responseHeaders::put);
                    return new ClientHttpResponse() {
                        public HttpStatusCode getStatusCode() { return HttpStatusCode.valueOf(response.statusCode()); }
                        public String getStatusText() { return Integer.toString(response.statusCode()); }
                        public HttpHeaders getHeaders() { return responseHeaders; }
                        public InputStream getBody() { return stream; }
                        public void close() { closeQuietly(reading); closeQuietly(stream); }
                    };
                } catch (InterruptedException exception) {
                    future.cancel(true);
                    Thread.currentThread().interrupt();
                    GenerationCancellation.checkpoint();
                    throw new IOException("Interrupted Gemini request", exception);
                } catch (ExecutionException exception) {
                    GenerationCancellation.checkpoint();
                    throw new IOException("Gemini request failed", exception.getCause());
                } finally {
                    closeQuietly(pending);
                }
            }
        };
    }

    private static void closeQuietly(AutoCloseable closeable) {
        try { closeable.close(); } catch (Exception ignored) { }
    }
}
