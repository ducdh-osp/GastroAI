package vn.gastroai.be.api.chat;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.gastroai.be.application.chat.GenerationCancellation;
import vn.gastroai.be.application.rag.StreamingDoneEvent;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Single-server registry: retry joins the same work; only an explicit supersession cancels it. */
final class ChatStreamRegistry {
    static final Duration KEEP_FOR = Duration.ofMinutes(15);
    static final int MAX_ENTRIES = 5_000;
    record Key(Long patientId, String clientRequestId) {}
    private record Lane(Long patientId, String clientConversationId) {}
    private record SessionKey(Long patientId, Long sessionId) {}
    private record Latest(long sequence, Key key, Instant touchedAt) {}
    private record Completed(String answer, StreamingDoneEvent done) {}

    static final class Entry {
        final GenerationCancellation cancellation = new GenerationCancellation();
        private final Instant startedAt;
        private Completed completed;
        private boolean failed;
        private volatile boolean running;
        private boolean terminal;
        private final List<SseEmitter> waiters = new ArrayList<>();
        private Entry(Instant now) { startedAt = now; }
    }

    private final Map<Key, Entry> entries = new HashMap<>();
    private final Map<Lane, Latest> lanes = new HashMap<>();
    private final Map<SessionKey, Key> activeSessions = new HashMap<>();

    synchronized Entry startOrJoin(Key key, Instant now) {
        return startOrJoin(key, now, null, null);
    }

    synchronized Entry startOrJoin(Key key, Instant now, String laneId, Long sequence) {
        return startOrJoin(key, now, laneId, sequence, null);
    }

    synchronized Entry startOrJoin(Key key, Instant now, String laneId, Long sequence, Long sessionId) {
        forgetOld(now);
        Entry existing = entries.get(key);
        if (existing != null) return existing;
        if (entries.size() >= MAX_ENTRIES) throw new IllegalStateException("Quá nhiều yêu cầu chat, vui lòng thử lại");
        Entry entry = new Entry(now);
        entries.put(key, entry);
        if (laneId != null && sequence != null) {
            Lane lane = new Lane(key.patientId(), laneId);
            Latest latest = lanes.get(lane);
            if (latest != null && sequence <= latest.sequence() && !latest.key().equals(key)) {
                entry.cancellation.cancel();
                return entry;
            }
            if (latest != null && !latest.key().equals(key)) cancel(latest.key());
            lanes.put(lane, new Latest(sequence, key, now));
        }
        if (sessionId != null) {
            Key previous = activeSessions.put(new SessionKey(key.patientId(), sessionId), key);
            if (previous != null && !previous.equals(key)) cancel(previous);
        }
        return null;
    }

    synchronized Entry get(Key key) { return entries.get(key); }

    synchronized void markRunning(Key key) { entries.get(key).running = true; }

    /** Remember cancellation even if an uploading request has not reached the controller yet. */
    synchronized void cancel(Key key) {
        forgetOld(Instant.now());
        Entry entry = entries.get(key);
        if (entry == null) {
            if (entries.size() >= MAX_ENTRIES) throw new IllegalStateException("Quá nhiều yêu cầu chat");
            entry = new Entry(Instant.now());
            entries.put(key, entry);
        }
        synchronized (entry) {
            if (!entry.terminal) entry.cancellation.cancel();
        }
    }

    /** Completion and cancellation choose exactly one outcome, without holding locks during DB or SSE I/O. */
    String finishStatus(Key key, boolean failed) {
        Entry entry = get(key);
        synchronized (entry) {
            entry.terminal = true;
            return entry.cancellation.isCancelled() ? "stopped" : failed ? "failed" : "sent";
        }
    }

    void join(Entry entry, SseEmitter emitter) {
        Completed completed;
        boolean cancelled;
        synchronized (entry) {
            completed = entry.completed;
            cancelled = entry.cancellation.isCancelled();
            if (completed == null && !cancelled && !entry.failed) {
                entry.waiters.add(emitter);
                Runnable leave = () -> { synchronized (entry) { entry.waiters.remove(emitter); } };
                emitter.onTimeout(leave);
                emitter.onError(error -> leave.run());
                emitter.onCompletion(leave);
                return;
            }
        }
        if (completed != null) replay(emitter, completed);
        else if (cancelled) terminal(emitter, "cancelled", "Đã dừng do gửi câu hỏi mới");
        else terminal(emitter, "error", "Không thể nhận được câu trả lời từ AI. Vui lòng thử lại.");
    }

    void complete(Key key, String answer, StreamingDoneEvent done) {
        Entry entry = get(key);
        if (entry == null) return;
        Completed completed = new Completed(answer, done);
        List<SseEmitter> waiting;
        synchronized (entry) {
            entry.completed = completed;
            entry.terminal = true;
            entry.running = false;
            waiting = List.copyOf(entry.waiters);
            entry.waiters.clear();
        }
        waiting.forEach(emitter -> replay(emitter, completed));
    }

    void fail(Key key) {
        Entry entry;
        synchronized (this) {
            entry = entries.get(key);
            if (entry != null && !entry.cancellation.isCancelled()) entries.remove(key);
        }
        if (entry == null) return;
        List<SseEmitter> waiting;
        synchronized (entry) {
            entry.failed = true;
            entry.running = false;
            waiting = List.copyOf(entry.waiters);
            entry.waiters.clear();
        }
        waiting.forEach(emitter -> terminal(emitter, "error", "Không thể nhận được câu trả lời từ AI. Vui lòng thử lại."));
    }

    synchronized int size() { return entries.size(); }

    private static void replay(SseEmitter emitter, Completed completed) {
        try {
            if (completed.answer() != null && !completed.answer().isEmpty())
                emitter.send(SseEmitter.event().data(completed.answer()));
            emitter.send(SseEmitter.event().name("done").data(completed.done()));
            emitter.complete();
        } catch (Exception ignored) { }
    }

    private static void terminal(SseEmitter emitter, String event, String data) {
        try { emitter.send(SseEmitter.event().name(event).data(data)); emitter.complete(); }
        catch (Exception ignored) { }
    }

    private void forgetOld(Instant now) {
        Instant cutoff = now.minus(KEEP_FOR);
        entries.entrySet().removeIf(item -> !item.getValue().running && item.getValue().startedAt.isBefore(cutoff));
        lanes.entrySet().removeIf(item -> item.getValue().touchedAt().isBefore(cutoff)
                && !entries.containsKey(item.getValue().key()));
        activeSessions.entrySet().removeIf(item -> !entries.containsKey(item.getValue()));
    }
}
