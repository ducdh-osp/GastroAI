package vn.gastroai.be.infrastructure.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import vn.gastroai.be.infrastructure.persistence.postgres.PatientRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.RevokedTokenRepository;

import java.io.IOException;
import java.time.Instant;

import static vn.gastroai.be.infrastructure.security.PatientWebSocketHandshakeInterceptor.*;

/** Recheck persisted authorization for existing sockets, not just new handshakes. */
@Component
public class PatientWebSocketAuthorizationInterceptor implements ChannelInterceptor {
    private static final Logger log = LoggerFactory.getLogger(PatientWebSocketAuthorizationInterceptor.class);
    private final PatientWebSocketSessionRegistry registry;
    private final PatientRepository patients;
    private final RevokedTokenRepository revoked;

    public PatientWebSocketAuthorizationInterceptor(PatientWebSocketSessionRegistry registry,
            PatientRepository patients, RevokedTokenRepository revoked) {
        this.registry = registry;
        this.patients = patients;
        this.revoked = revoked;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        String sessionId = SimpMessageHeaderAccessor.getSessionId(message.getHeaders());
        var session = registry.sessions().stream().filter(s -> s.getId().equals(sessionId)).findFirst();
        if (session.isPresent() && !authorized(session.get())) {
            close(session.get());
            return null;
        }
        // Do not deliver queued patient notifications after their socket was unregistered.
        String destination = SimpMessageHeaderAccessor.getDestination(message.getHeaders());
        if (session.isEmpty() && destination != null && destination.startsWith("/topic/notifications/patient/")) {
            return null;
        }
        return message;
    }

    @Scheduled(fixedDelay = 5000)
    public void closeInvalidSessions() {
        for (WebSocketSession session : registry.sessions()) {
            if (session.isOpen() && !authorized(session)) close(session);
        }
    }

    private boolean authorized(WebSocketSession session) {
        var attributes = session.getAttributes();
        if (!(attributes.get(PATIENT_ID_ATTRIBUTE) instanceof Long patientId)
                || !(attributes.get(TOKEN_ID_ATTRIBUTE) instanceof String tokenId)
                || !(attributes.get(TOKEN_VERSION_ATTRIBUTE) instanceof Integer version)
                || !(attributes.get(TOKEN_EXPIRY_ATTRIBUTE) instanceof Instant expiry)
                || !expiry.isAfter(Instant.now())) return false;
        try {
            return !revoked.existsById(tokenId) && patients.findById(patientId)
                    .filter(p -> !p.isAdminLocked() && p.getTokenVersion() == version).isPresent();
        } catch (RuntimeException exception) {
            // Fail closed if authorization cannot be established; don't log token/patient data.
            log.warn("Cannot verify patient WebSocket authorization: {}", exception.getClass().getSimpleName());
            return false;
        }
    }

    private void close(WebSocketSession session) {
        try {
            session.close(CloseStatus.POLICY_VIOLATION);
        } catch (IOException exception) {
            log.warn("Could not close unauthorized patient WebSocket");
        }
    }
}
