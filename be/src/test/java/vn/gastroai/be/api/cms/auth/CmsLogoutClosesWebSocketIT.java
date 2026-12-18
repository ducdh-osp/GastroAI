package vn.gastroai.be.api.cms.auth;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import vn.gastroai.be.config.AllowedOrigins;
import vn.gastroai.be.api.cms.rbac.CreateCmsAccountRequest;
import vn.gastroai.be.application.admin.CmsRbacService;
import vn.gastroai.be.domain.admin.CmsRole;
import vn.gastroai.be.infrastructure.persistence.mysql.AdminRepository;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * UC0067 - xac nhan dang xuat CMS (session.invalidate()) dong luon WebSocket dang mo cung
 * session do, khong de socket "treo" mai sau khi session phia server da bi huy.
 *
 * Can DB thuc (Postgres+MySQL) dang chay voi du lieu seed (V2) nen tu bo qua neu chua set
 * RUN_DB_IT=true, giong RagQueryServiceIT bo qua khi thieu GEMINI_API_KEY.
 *
 * Chay: RUN_DB_IT=true ./mvnw test -Dtest=CmsLogoutClosesWebSocketIT
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "RUN_DB_IT", matches = "true")
class CmsLogoutClosesWebSocketIT {

    @Autowired private CmsRbacService rbacService;
    @Autowired private AdminRepository admins;

    @Value("${local.server.port}")
    private int port;

    @Value("${app.cors.allowed-origin}")
    private String allowedOrigin;

    @Test
    void logoutClosesWebSocketOpenedWithSameSession() throws Exception {
        String sessionCookie = login();

        CountDownLatch closedLatch = new CountDownLatch(1);
        WebSocketSession socketSession = openWebSocket(sessionCookie, closedLatch);

        try {
            logout(sessionCookie);

            assertTrue(closedLatch.await(5, TimeUnit.SECONDS),
                    "WebSocket phai duoc dong trong 5s sau khi logout");
        } finally {
            if (socketSession.isOpen()) {
                socketSession.close();
            }
        }
    }

    @Test
    void lockingStaffClosesSocketsFromEverySession() throws Exception {
        String email = "qa-ws-lock-" + UUID.randomUUID() + "@example.test";
        String password = "Str0ng!Pass";
        var account = rbacService.createAccount(
                new CreateCmsAccountRequest("QA websocket lock", email, CmsRole.OPERATIONS, password));
        WebSocketSession first = null;
        WebSocketSession second = null;
        try {
            String firstCookie = login(email, password);
            String secondCookie = login(email, password);
            CountDownLatch closed = new CountDownLatch(2);
            first = openWebSocket(firstCookie, closed);
            second = openWebSocket(secondCookie, closed);

            HttpRequest lock = HttpRequest.newBuilder()
                    .uri(URI.create("http://localhost:" + port + "/api/v1/cms/rbac/accounts/" + account.id() + "/lock"))
                    .header("Cookie", login())
                    .PUT(HttpRequest.BodyPublishers.noBody())
                    .build();
            assertEquals(200, HttpClient.newHttpClient().send(lock, HttpResponse.BodyHandlers.discarding()).statusCode());
            assertTrue(closed.await(5, TimeUnit.SECONDS), "Lock must close sockets from both CMS sessions");

            for (String cookie : List.of(firstCookie, secondCookie)) {
                HttpRequest me = HttpRequest.newBuilder()
                        .uri(URI.create("http://localhost:" + port + "/api/v1/cms/auth/me"))
                        .header("Cookie", cookie).GET().build();
                assertEquals(401, HttpClient.newHttpClient().send(me, HttpResponse.BodyHandlers.discarding()).statusCode());
            }
        } finally {
            if (first != null && first.isOpen()) first.close();
            if (second != null && second.isOpen()) second.close();
            admins.deleteById(account.id());
        }
    }

    private String login() throws Exception {
        return login("admin@gastroai.vn", "1");
    }

    private String login(String email, String password) throws Exception {
        HttpClient httpClient = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/cms/auth/login"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                    "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), "Login phai thanh cong: " + response.body());

        List<String> setCookieHeaders = response.headers().allValues("Set-Cookie");
        assertTrue(!setCookieHeaders.isEmpty(), "Login phai tra ve Set-Cookie (JSESSIONID)");

        // Login doi session (chong session fixation) nen co the co nhieu Set-Cookie - lay
        // gia tri cuoi cung, dung voi session dang hieu luc sau khi login.
        String lastSetCookie = setCookieHeaders.get(setCookieHeaders.size() - 1);
        return lastSetCookie.split(";", 2)[0];
    }

    private WebSocketSession openWebSocket(String sessionCookie, CountDownLatch closedLatch) throws Exception {
        StandardWebSocketClient client = new StandardWebSocketClient();

        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.add("Cookie", sessionCookie);
        String origin = AllowedOrigins.parse(allowedOrigin).stream()
                .filter(o -> !o.contains("*"))
                .findFirst()
                .orElseThrow();
        headers.add("Origin", origin);

        return client.execute(new TextWebSocketHandler() {
            @Override
            public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
                closedLatch.countDown();
            }
        }, headers, URI.create("ws://localhost:" + port + "/ws/websocket")).get(5, TimeUnit.SECONDS);
    }

    private void logout(String sessionCookie) throws Exception {
        HttpClient httpClient = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/cms/auth/logout"))
                .header("Cookie", sessionCookie)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();

        HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
        assertEquals(204, response.statusCode());
    }
}
