package vn.gastroai.be.api.chat;

import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.gastroai.be.application.rag.StreamingDoneEvent;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatStreamRegistryTest {

    private static final Instant NOW = Instant.parse("2026-12-01T03:00:00Z");
    private static final ChatStreamRegistry.Key KEY = new ChatStreamRegistry.Key(1L, "msg-1");
    private static final StreamingDoneEvent DONE =
            new StreamingDoneEvent(List.of(), List.of(), false, List.of(), 7L, 70L);

    private final ChatStreamRegistry registry = new ChatStreamRegistry();

    /** Ghi lại những gì được gửi thay vì ghi ra HTTP response thật. */
    private static final class RecordingEmitter extends SseEmitter {
        private final List<String> events = new ArrayList<>();
        private boolean completed;

        @Override
        public void send(SseEventBuilder builder) {
            StringBuilder text = new StringBuilder();
            for (ResponseBodyEmitter.DataWithMediaType part : builder.build()) {
                text.append(part.getData());
            }
            events.add(text.toString());
        }

        @Override
        public void complete() {
            completed = true;
        }
    }

    @Test
    void firstAttemptStartsAndSameIdJoins() {
        assertNull(registry.startOrJoin(KEY, NOW));
        assertNotNull(registry.startOrJoin(KEY, NOW));
        // Cùng mã nhưng bệnh nhân khác: không dính nhau.
        assertNull(registry.startOrJoin(new ChatStreamRegistry.Key(2L, "msg-1"), NOW));
    }

    @Test
    void retryAfterTheAnswerWasSavedGetsThatAnswerImmediately() {
        registry.startOrJoin(KEY, NOW);
        registry.complete(KEY, "Cau tra loi da luu", DONE);
        RecordingEmitter retry = new RecordingEmitter();

        registry.join(registry.startOrJoin(KEY, NOW), retry);

        assertEquals(2, retry.events.size());
        assertTrue(retry.events.get(0).contains("Cau tra loi da luu"));
        assertTrue(retry.events.get(1).contains("event:done"));
        assertTrue(retry.completed);
    }

    @Test
    void retryWhileTheFirstAnswerIsStillGeneratingWaitsForIt() {
        registry.startOrJoin(KEY, NOW);
        RecordingEmitter retry = new RecordingEmitter();

        registry.join(registry.startOrJoin(KEY, NOW), retry);
        assertTrue(retry.events.isEmpty());

        registry.complete(KEY, "Xong roi", DONE);

        assertEquals(2, retry.events.size());
        assertTrue(retry.completed);
    }

    @Test
    void failedFirstAttemptIsForgottenSoTheRetryGeneratesAgain() {
        registry.startOrJoin(KEY, NOW);
        RecordingEmitter waiting = new RecordingEmitter();
        registry.join(registry.startOrJoin(KEY, NOW), waiting);

        registry.fail(KEY);

        assertTrue(waiting.events.get(0).contains("event:error"));
        assertTrue(waiting.completed);
        assertNull(registry.startOrJoin(KEY, NOW));
    }

    @Test
    void entriesAreForgottenAfterTheKeepWindow() {
        registry.startOrJoin(KEY, NOW);

        assertNull(registry.startOrJoin(KEY, NOW.plus(ChatStreamRegistry.KEEP_FOR).plus(Duration.ofMinutes(1))));
        assertFalse(registry.size() > 1);
    }
}
