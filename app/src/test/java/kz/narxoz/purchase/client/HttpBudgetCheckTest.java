package kz.narxoz.purchase.client;

import com.sun.net.httpserver.HttpServer;
import kz.narxoz.purchase.domain.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.web.client.RestClient;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

class HttpBudgetCheckTest {
    private HttpBudgetCheck client(HttpServer server, Duration timeout) {
        return new HttpBudgetCheck(DownstreamClientConfiguration.downstream(RestClient.builder(),
                new DownstreamProperties(URI.create("http://127.0.0.1:" + server.getAddress().getPort()), timeout)));
    }

    @Test
    void realSocketTimesOutAfter200msAndDoesNotRetry() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var pool = Executors.newCachedThreadPool();
        var count = new AtomicInteger();
        server.setExecutor(pool);
        server.createContext("/budget/check", exchange -> {
            count.incrementAndGet();
            try { Thread.sleep(1000); exchange.sendResponseHeaders(204, -1); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            finally { exchange.close(); }
        });
        server.start();
        try {
            var client = client(server, Duration.ofMillis(200));
            long start = System.nanoTime();
            assertThrows(DownstreamUnavailable.class, () -> client.check(PurchaseId.newId()));
            assertTrue(Duration.ofNanos(System.nanoTime() - start).toMillis() < 950,
                    "Must fail before the server's one-second response");
            assertEquals(1, count.get());
        } finally { server.stop(0); pool.shutdownNow(); }
    }

    @ParameterizedTest
    @ValueSource(ints = {429, 500, 503, 504, 400, 401, 404, 409, 302})
    void mapsStatusAndAttemptsPostExactlyOnce(int status) throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var count = new AtomicInteger();
        var header = new AtomicReference<String>();
        server.createContext("/budget/check", exchange -> {
            assertEquals("POST", exchange.getRequestMethod());
            count.incrementAndGet();
            header.set(exchange.getRequestHeaders().getFirst("X-Correlation-Id"));
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().set("Location", "/must-not-follow");
            exchange.sendResponseHeaders(status, -1); exchange.close();
        });
        server.start();
        MDC.put("correlationId", "purchase-4421");
        try {
            Class<? extends RuntimeException> expected = status == 429 || status >= 500 || status < 400
                    ? DownstreamUnavailable.class : DownstreamRejected.class;
            var error = assertThrows(expected, () -> client(server, Duration.ofSeconds(2)).check(PurchaseId.newId()));
            assertFalse(error.getMessage().contains("http"));
            assertEquals(1, count.get());
            assertEquals("purchase-4421", header.get());
        } finally { MDC.remove("correlationId"); server.stop(0); }
    }

    @Test
    void sendsOnlyPurchaseIdAndAccepts204() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var body = new AtomicReference<String>();
        var id = PurchaseId.newId();
        server.createContext("/budget/check", exchange -> {
            body.set(new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(204, -1); exchange.close();
        });
        server.start();
        try {
            client(server, Duration.ofSeconds(2)).check(id);
            assertEquals("{\"purchaseId\":\"" + id.value() + "\"}", body.get());
        } finally { server.stop(0); }
    }

    @Test
    void connectionRefusedIsUnavailable() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var client = client(server, Duration.ofSeconds(2));
        server.start(); server.stop(0);
        assertThrows(DownstreamUnavailable.class, () -> client.check(PurchaseId.newId()));
    }
}
