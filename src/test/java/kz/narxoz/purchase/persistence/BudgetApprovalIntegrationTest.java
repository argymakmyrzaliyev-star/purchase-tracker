package kz.narxoz.purchase.persistence;

import com.sun.net.httpserver.HttpServer;
import kz.narxoz.purchase.config.Application;
import kz.narxoz.purchase.domain.*;
import kz.narxoz.purchase.handler.PurchaseService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
@SpringBootTest(classes = Application.class)
@ActiveProfiles({"dev", "test"})
@AutoConfigureMockMvc(print = org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
class BudgetApprovalIntegrationTest {
    static final HttpServer server;
    static final AtomicInteger responseStatus = new AtomicInteger(204);
    static final AtomicInteger calls = new AtomicInteger();
    static final AtomicInteger delay = new AtomicInteger();
    static final ExecutorService serverPool = Executors.newCachedThreadPool();
    static final AtomicReference<String> outboundId = new AtomicReference<>();
    static final AtomicReference<CountDownLatch> entered = new AtomicReference<>();
    static final AtomicReference<CountDownLatch> release = new AtomicReference<>();
    static {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(serverPool);
            server.createContext("/budget/check", ex -> {
                calls.incrementAndGet();
                outboundId.set(ex.getRequestHeaders().getFirst("X-Correlation-Id"));
                ex.getRequestBody().readAllBytes();
                if (entered.get() != null) entered.get().countDown();
                try {
                    if (delay.get() > 0) Thread.sleep(delay.get());
                    if (release.get() != null) release.get().await(5, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                ex.sendResponseHeaders(responseStatus.get(), -1); ex.close();
            });
            server.start();
        } catch (java.io.IOException e) { throw new ExceptionInInitializerError(e); }
    }
    @DynamicPropertySource
    static void downstream(DynamicPropertyRegistry props) {
        props.add("app.downstream.base-url", () -> "http://127.0.0.1:" + server.getAddress().getPort());
    }
    @Autowired PurchaseService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;

    @BeforeEach void schema() throws Exception {
        calls.set(0); delay.set(0); responseStatus.set(204); entered.set(null); release.set(null);
        jdbc.execute("CREATE SCHEMA IF NOT EXISTS purchase_tracker_lab3_test");
        jdbc.execute("DROP TABLE IF EXISTS purchase_tracker_lab3_test.purchase_request");
        jdbc.execute(Files.readString(Path.of("src/main/resources/db/migration/V1__purchase_request.sql")));
    }
    @AfterAll static void close() { server.stop(0); serverPool.shutdownNow(); }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 404, 409, 429, 500, 503, 504})
    void realDownstreamFailureLeavesCommittedRowUnchanged(int remoteStatus, org.springframework.boot.test.system.CapturedOutput output) throws Exception {
        responseStatus.set(remoteStatus);
        var draft = service.register(PurchaseId.newId(), "PR-FAIL", "Private purchase title");
        boolean unavailable = remoteStatus == 429 || remoteStatus >= 500;
        mvc.perform(post("/api/v1/purchase-requests/{id}/approve", draft.id().value())
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_APPROVER")))
                .header("X-Correlation-Id", "purchase-integration"))
                .andExpect(status().is(unavailable ? 503 : 422))
                .andExpect(jsonPath("$.code").value(unavailable ? "DOWNSTREAM" : "DOWNSTREAM_REJECTED"))
                .andExpect(jsonPath("$.correlationId").value("purchase-integration"))
                .andExpect(header().string("X-Correlation-Id", "purchase-integration"));
        assertEquals("DRAFT", jdbc.queryForObject("SELECT status FROM purchase_request WHERE id = ?", String.class, draft.id().value()));
        assertEquals(draft, service.require(draft.id()));
        assertEquals(1, calls.get());
        assertEquals("purchase-integration", outboundId.get());
        assertTrue(output.getOut().contains("correlationId=purchase-integration"));
        assertTrue(output.getOut().contains(unavailable ? "downstream unavailable" : "downstream rejected the request"));
        assertFalse(output.getAll().contains("Private purchase title"));
    }

    @Test void actualTimeoutKeepsDraft() throws Exception {
        delay.set(3000);
        var draft = service.register(PurchaseId.newId(), "PR-TIMEOUT", "Private purchase title");
        mvc.perform(post("/api/v1/purchase-requests/{id}/approve", draft.id().value())
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_APPROVER")))).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DOWNSTREAM"));
        assertEquals("DRAFT", jdbc.queryForObject("SELECT status FROM purchase_request WHERE id = ?", String.class, draft.id().value()));
        assertEquals(1, calls.get());
    }

    @Test void concurrentApprovalsCheckBudgetOnce() throws Exception {
        var draft = service.register(PurchaseId.newId(), "PR-CONCURRENT", "Private purchase title");
        entered.set(new CountDownLatch(1)); release.set(new CountDownLatch(1));
        var secondStarted = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Future<PurchaseRequest> first = pool.submit(() -> approve(draft.id()));
            assertTrue(entered.get().await(3, TimeUnit.SECONDS));
            Future<PurchaseRequest> second = pool.submit(() -> { secondStarted.countDown(); return approve(draft.id()); });
            assertTrue(secondStarted.await(1, TimeUnit.SECONDS));
            boolean waitingForRowLock = false;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
            while (System.nanoTime() < deadline) {
                if (Boolean.TRUE.equals(jdbc.queryForObject("""
                        SELECT EXISTS(SELECT 1 FROM pg_stat_activity
                        WHERE wait_event_type = 'Lock' AND query LIKE '%FOR UPDATE%')
                        """, Boolean.class))) { waitingForRowLock = true; break; }
                Thread.sleep(10);
            }
            assertTrue(waitingForRowLock, "Second approval must wait at PostgreSQL's row lock");
            release.get().countDown();
            assertEquals(PurchaseStatus.APPROVED, first.get(5, TimeUnit.SECONDS).status());
            assertEquals(PurchaseStatus.APPROVED, second.get(5, TimeUnit.SECONDS).status());
            assertEquals(PurchaseStatus.APPROVED, approve(draft.id()).status());
            assertEquals(1, calls.get());
        } finally { release.get().countDown(); }
        assertEquals("APPROVED", jdbc.queryForObject("SELECT status FROM purchase_request WHERE id = ?", String.class, draft.id().value()));
    }
    private PurchaseRequest approve(PurchaseId id) {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken("approver", null,
                List.of(new SimpleGrantedAuthority("ROLE_APPROVER"))));
        SecurityContextHolder.setContext(context);
        try { return service.approve(id, "approver"); }
        finally { SecurityContextHolder.clearContext(); }
    }
}
