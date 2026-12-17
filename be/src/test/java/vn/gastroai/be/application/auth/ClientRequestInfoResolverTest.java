package vn.gastroai.be.application.auth;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ClientRequestInfoResolverTest {

    private final ClientRequestInfoResolver resolver = new ClientRequestInfoResolver("127.0.0.1, ::1");

    private String resolve(String remote, String forwarded) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remote);
        if (forwarded != null) {
            request.addHeader("X-Forwarded-For", forwarded);
        }
        return resolver.resolve(request).ipAddress();
    }

    @Test
    void requestNotFromTrustedProxyIgnoresHeader() {
        assertEquals("203.0.113.9", resolve("203.0.113.9", "1.2.3.4"));
    }

    @Test
    void takesIpAppendedByProxyNotTheOneClientSent() {
        // Người dùng tự gửi "X-Forwarded-For: 6.6.6.6", Nginx nối IP thật 203.0.113.9 vào cuối.
        assertEquals("203.0.113.9", resolve("127.0.0.1", "6.6.6.6, 203.0.113.9"));
    }

    @Test
    void skipsTrustedProxiesFromTheRight() {
        assertEquals("203.0.113.9", resolve("127.0.0.1", "6.6.6.6, 203.0.113.9, 127.0.0.1"));
    }

    @Test
    void trustedProxyMatchesFullAndShortIpv6Forms() {
        assertEquals("203.0.113.9", resolve("0:0:0:0:0:0:0:1", "203.0.113.9"));
    }

    @Test
    void invalidHopIsNeverLoggedAsClientIp() {
        assertEquals("127.0.0.1", resolve("127.0.0.1", "khong-phai-ip"));
        assertEquals("203.0.113.9", resolve("127.0.0.1", "khong-phai-ip, 203.0.113.9"));
    }

    @Test
    void stripsPortFromForwardedValues() {
        assertEquals("8.8.8.8", resolve("127.0.0.1", "8.8.8.8:51234"));
        assertEquals("2001:db8::1", resolve("127.0.0.1", "[2001:db8::1]:443"));
    }

    @Test
    void normalizeRejectsGarbage() {
        assertNull(ClientRequestInfoResolver.normalizeIp("khong-phai-ip"));
        assertNull(ClientRequestInfoResolver.normalizeIp("1.2.3.4:abc"));
        assertNull(ClientRequestInfoResolver.normalizeIp("[::1"));
        assertEquals("::1", ClientRequestInfoResolver.normalizeIp(" ::1 "));
    }
}
