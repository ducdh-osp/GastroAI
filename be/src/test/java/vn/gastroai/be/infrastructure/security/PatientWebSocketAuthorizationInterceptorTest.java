package vn.gastroai.be.infrastructure.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import vn.gastroai.be.domain.auth.Patient;
import vn.gastroai.be.infrastructure.persistence.postgres.PatientRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.RevokedTokenRepository;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static vn.gastroai.be.infrastructure.security.PatientWebSocketHandshakeInterceptor.*;

class PatientWebSocketAuthorizationInterceptorTest {
    private final PatientWebSocketSessionRegistry registry = new PatientWebSocketSessionRegistry();
    private final PatientRepository patients = mock(PatientRepository.class);
    private final RevokedTokenRepository revoked = mock(RevokedTokenRepository.class);
    private final PatientWebSocketAuthorizationInterceptor guard =
            new PatientWebSocketAuthorizationInterceptor(registry, patients, revoked);
    private final Patient patient = new Patient();
    private WebSocketSession socket;

    @BeforeEach void setup() {
        patient.setId(7L);
        patient.setTokenVersion(3);
        when(patients.findById(7L)).thenReturn(Optional.of(patient));
        socket = socket("socket-a", "token-a");
    }

    private WebSocketSession socket(String id, String tokenId) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(id);
        when(session.isOpen()).thenReturn(true);
        when(session.getAttributes()).thenReturn(new HashMap<>(Map.of(
                PATIENT_ID_ATTRIBUTE, 7L, TOKEN_ID_ATTRIBUTE, tokenId,
                TOKEN_VERSION_ATTRIBUTE, 3, TOKEN_EXPIRY_ATTRIBUTE, Instant.now().plusSeconds(3600))));
        registry.register(7L, session);
        return session;
    }

    private Message<byte[]> notification(String sessionId) {
        var headers = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        headers.setSessionId(sessionId);
        headers.setDestination("/topic/notifications/patient/7");
        return MessageBuilder.createMessage(new byte[] {1}, headers.getMessageHeaders());
    }

    @Test void logoutBlocksExistingSocketButKeepsAnotherValidLogin() throws Exception {
        var other = socket("socket-b", "token-b");
        var message = notification("socket-a");
        assertSame(message, guard.preSend(message, null));
        when(revoked.existsById("token-a")).thenReturn(true);
        assertNull(guard.preSend(message, null));
        verify(socket).close(CloseStatus.POLICY_VIOLATION);
        assertNotNull(guard.preSend(notification("socket-b"), null));
        verify(other, never()).close(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"expired", "passwordChanged", "locked", "deleted", "revoked", "databaseUnavailable"})
    void invalidCredentialsCloseIdleSocketsAndBlockDelivery(String reason) throws Exception {
        switch (reason) {
            case "expired" -> socket.getAttributes().put(TOKEN_EXPIRY_ATTRIBUTE, Instant.now().minusSeconds(1));
            case "passwordChanged" -> patient.setTokenVersion(4);
            case "locked" -> patient.setAdminLockedAt(Instant.now());
            case "deleted" -> when(patients.findById(7L)).thenReturn(Optional.empty());
            case "revoked" -> when(revoked.existsById("token-a")).thenReturn(true);
            case "databaseUnavailable" -> when(patients.findById(7L)).thenThrow(new IllegalStateException());
        }
        guard.closeInvalidSessions();
        verify(socket).close(CloseStatus.POLICY_VIOLATION);
        assertNull(guard.preSend(notification("socket-a"), null));
    }

    @Test void queuedNotificationsCannotReachUnregisteredSocket() {
        registry.unregister(7L, socket);
        assertNull(guard.preSend(notification("socket-a"), null));
    }

    @Test void cmsMessagesAreUnaffected() {
        var headers = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        headers.setSessionId("cms");
        headers.setDestination("/topic/notifications/admin");
        var message = MessageBuilder.createMessage(new byte[] {1}, headers.getMessageHeaders());
        assertSame(message, guard.preSend(message, null));
    }
}
