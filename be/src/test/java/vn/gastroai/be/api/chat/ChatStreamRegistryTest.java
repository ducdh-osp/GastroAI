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
    @Test
    void newestSequenceWinsEvenWhenRequestsArriveOutOfOrder() {
        Instant now = Instant.now();
        var a = new ChatStreamRegistry.Key(1L, "A");
        var b = new ChatStreamRegistry.Key(1L, "B");
        var c = new ChatStreamRegistry.Key(1L, "C");
        assertNull(registry.startOrJoin(a, now, "conversation", 1L));
        registry.markRunning(a);
        assertNull(registry.startOrJoin(c, now, "conversation", 3L));
        assertTrue(registry.get(a).cancellation.isCancelled());
        assertNotNull(registry.startOrJoin(b, now, "conversation", 2L));
        assertTrue(registry.get(b).cancellation.isCancelled());
        assertFalse(registry.get(c).cancellation.isCancelled());
        RecordingEmitter retry = new RecordingEmitter();
        registry.join(registry.startOrJoin(a, now, "conversation", 1L), retry);
        assertTrue(retry.events.get(0).contains("event:cancelled"));
    }

    @Test
    void cancelBeforeUploadArrivesIsRememberedAndIsPatientScoped() {
        var key = new ChatStreamRegistry.Key(1L, "upload");
        registry.cancel(key);
        assertTrue(registry.startOrJoin(key, Instant.now()).cancellation.isCancelled());
        assertNull(registry.startOrJoin(new ChatStreamRegistry.Key(2L, "upload"), Instant.now()));
    }

    @Test
    void retryAfterFailureCanReuseSameSequenceButNotSupersedeANewerQuestion() {
        Instant now = Instant.now();
        assertNull(registry.startOrJoin(KEY, now, "conversation", 1L));
        registry.fail(KEY);
        assertNull(registry.startOrJoin(KEY, now, "conversation", 1L));
        assertFalse(registry.get(KEY).cancellation.isCancelled());
    }

    @Test
    void activeWorkSurvivesRegistryExpiryAndCompletedWorkCannotBeCancelled() {
        registry.startOrJoin(KEY, NOW);
        registry.markRunning(KEY);
        assertNotNull(registry.startOrJoin(KEY, NOW.plus(ChatStreamRegistry.KEEP_FOR).plusSeconds(1)));
        registry.complete(KEY, "answer", DONE);
        registry.cancel(KEY);
        RecordingEmitter retry = new RecordingEmitter();
        // Use current time in this test's completed entry to avoid intentional TTL expiry.
        var recent = new ChatStreamRegistry.Key(1L, "recent");
        registry.startOrJoin(recent, Instant.now());
        registry.complete(recent, "answer", DONE);
        registry.cancel(recent);
        registry.join(registry.get(recent), retry);
        assertTrue(retry.events.get(1).contains("event:done"));
    }

    @Test
    void completionAndCancellationHaveOneTerminalOutcome() {
        var completed = new ChatStreamRegistry.Key(1L, "completing");
        registry.startOrJoin(completed, Instant.now());
        assertEquals("sent", registry.finishStatus(completed, false));
        registry.cancel(completed);
        assertFalse(registry.get(completed).cancellation.isCancelled());
        var cancelled = new ChatStreamRegistry.Key(1L, "cancelling");
        registry.startOrJoin(cancelled, Instant.now());
        registry.cancel(cancelled);
        assertEquals("stopped", registry.finishStatus(cancelled, true));
    }

    @Test
    void continuingSameSessionCancelsItsOldWorkerAfterNavigatingBack() {
        Instant now = Instant.now();
        var a = new ChatStreamRegistry.Key(1L, "first-visit");
        var b = new ChatStreamRegistry.Key(1L, "second-visit");
        var other = new ChatStreamRegistry.Key(1L, "other-session");
        registry.startOrJoin(a, now, "first-page", 1L, 7L);
        registry.startOrJoin(other, now, "other-page", 1L, 8L);
        registry.startOrJoin(b, now, "reopened-page", 1L, 7L);
        assertTrue(registry.get(a).cancellation.isCancelled());
        assertFalse(registry.get(b).cancellation.isCancelled());
        assertFalse(registry.get(other).cancellation.isCancelled());
    }

}
