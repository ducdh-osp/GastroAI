package vn.gastroai.be.infrastructure.ai;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import vn.gastroai.be.application.chat.GenerationCancellation;

import java.net.InetSocketAddress;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class CancellableGeminiRequestFactoryTest {
    @Test void cancelsWhileWaitingForHeaders() throws Exception { verifyCancellation(false); }
    @Test void cancelsWhileWaitingForMoreBodyBytes() throws Exception { verifyCancellation(true); }

    private void verifyCancellation(boolean sendHeaders) throws Exception {
        var received = new CountDownLatch(1);
        var releaseServer = new CountDownLatch(1);
        var readStarted = new CountDownLatch(1);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            server.setExecutor(executor);
            server.createContext("/generate", exchange -> {
                try {
                    exchange.getRequestBody().readAllBytes();
                    if (sendHeaders) {
                        exchange.sendResponseHeaders(200, 0);
                        exchange.getResponseBody().write('a');
                        exchange.getResponseBody().flush();
                    }
                    received.countDown();
                    releaseServer.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                } finally { exchange.close(); }
            });
            server.start();
            var rest = RestClient.builder().requestFactory(new CancellableGeminiRequestFactory())
                    .baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).build();
            var cancellation = new GenerationCancellation();
            var stopped = new CompletableFuture<Throwable>();
            Thread.startVirtualThread(() -> {
                try (cancellation) {
                    cancellation.bind();
                    rest.post().uri("/generate").body("question").exchange((request, response) -> {
                        assertEquals('a', response.getBody().read());
                        readStarted.countDown();
                        return response.getBody().readAllBytes();
                    });
                    stopped.complete(null);
                } catch (Throwable exception) { stopped.complete(exception); }
            });
            try {
                assertTrue(received.await(5, TimeUnit.SECONDS));
                if (sendHeaders) assertTrue(readStarted.await(5, TimeUnit.SECONDS));
                cancellation.cancel();
                assertNotNull(stopped.get(2, TimeUnit.SECONDS), "must stop without waiting for server completion");
            } finally {
                cancellation.cancel();
                releaseServer.countDown();
                server.stop(0);
            }
        }
    }
}
