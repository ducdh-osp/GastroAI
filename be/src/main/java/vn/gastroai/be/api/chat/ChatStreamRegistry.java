package vn.gastroai.be.api.chat;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.gastroai.be.application.rag.StreamingDoneEvent;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * UC0030 - chống trả lời trùng khi người dùng bấm "Gửi lại" sau lúc mất kết nối.
 *
 * Mất kết nối giữa chừng thì BE vẫn sinh tiếp và lưu câu trả lời (để lịch sử đầy đủ). Trước đây
 * FE bấm "Gửi lại" là BE sinh thêm một câu trả lời nữa và lưu thêm một cặp hỏi-đáp. Giờ mỗi tin
 * nhắn mang một mã do FE tự sinh (clientRequestId), gửi lại thì dùng đúng mã cũ:
 * - lần đầu đã lưu xong: trả ngay câu trả lời đó, không gọi AI, không lưu lần hai;
 * - lần đầu còn đang sinh: chờ rồi nhận chung câu trả lời của lần đầu;
 * - lần đầu lỗi (AI lỗi, không lưu được): mã bị xoá, gửi lại được sinh câu trả lời mới.
 *
 * Chỉ nhớ trong bộ nhớ của một máy chủ, trong {@link #KEEP_FOR}; đủ cho quy mô đồ án.
 */
final class ChatStreamRegistry {

    static final Duration KEEP_FOR = Duration.ofMinutes(15);
    static final int MAX_ENTRIES = 5_000;

    record Key(Long patientId, String clientRequestId) {
    }

    private record Completed(String answer, StreamingDoneEvent done) {
    }

    static final class Entry {
        private final Instant startedAt;
        private Completed completed;
        private final List<SseEmitter> waiters = new ArrayList<>();

        private Entry(Instant startedAt) {
            this.startedAt = startedAt;
        }
    }

    private final Map<Key, Entry> entries = new ConcurrentHashMap<>();

    /**
     * Lần gửi đầu của mã này: giữ chỗ và trả null, bên gọi tự sinh câu trả lời.
     * Mã đã có (gửi lại): trả về mục cũ để {@link #join} chờ chung.
     */
    Entry startOrJoin(Key key, Instant now) {
        forgetOld(now);
        if (entries.size() >= MAX_ENTRIES) {
            // Quá nhiều thì thôi không nhớ: vẫn trả lời bình thường, chỉ mất khả năng chống trùng.
            return null;
        }
        return entries.putIfAbsent(key, new Entry(now));
    }

    /** Gắn kết nối của lần gửi lại vào câu trả lời của lần đầu. */
    void join(Entry entry, SseEmitter emitter) {
        Completed completed;
        synchronized (entry) {
            completed = entry.completed;
            if (completed == null) {
                entry.waiters.add(emitter);
                Runnable leave = () -> {
                    synchronized (entry) {
                        entry.waiters.remove(emitter);
                    }
                };
                emitter.onTimeout(leave);
                emitter.onError(error -> leave.run());
                return;
            }
        }
        replay(emitter, completed);
    }

    /** Lần đầu đã lưu xong câu trả lời: báo cho các lần gửi lại đang chờ, nhớ lại cho lần sau. */
    void complete(Key key, String answer, StreamingDoneEvent done) {
        Entry entry = entries.get(key);
        if (entry == null) {
            return;
        }
        Completed completed = new Completed(answer, done);
        List<SseEmitter> waiting;
        synchronized (entry) {
            entry.completed = completed;
            waiting = List.copyOf(entry.waiters);
            entry.waiters.clear();
        }
        waiting.forEach(emitter -> replay(emitter, completed));
    }

    /** Lần đầu lỗi: quên mã để lần gửi lại được sinh mới, báo lỗi cho các kết nối đang chờ. */
    void fail(Key key) {
        Entry entry = entries.remove(key);
        if (entry == null) {
            return;
        }
        List<SseEmitter> waiting;
        synchronized (entry) {
            waiting = List.copyOf(entry.waiters);
            entry.waiters.clear();
        }
        for (SseEmitter emitter : waiting) {
            try {
                emitter.send(SseEmitter.event().name("error")
                        .data("Không thể nhận được câu trả lời từ AI. Vui lòng thử lại."));
                emitter.complete();
            } catch (Exception ignored) {
                // Kết nối chờ đã đóng - bỏ qua.
            }
        }
    }

    int size() {
        return entries.size();
    }

    private static void replay(SseEmitter emitter, Completed completed) {
        try {
            if (completed.answer() != null && !completed.answer().isEmpty()) {
                emitter.send(SseEmitter.event().data(completed.answer()));
            }
            emitter.send(SseEmitter.event().name("done").data(completed.done()));
            emitter.complete();
        } catch (Exception ignored) {
            // Kết nối của lần gửi lại cũng đã đóng - câu trả lời vẫn nằm trong lịch sử chat.
        }
    }

    private void forgetOld(Instant now) {
        Instant cutoff = now.minus(KEEP_FOR);
        entries.entrySet().removeIf(item -> item.getValue().startedAt.isBefore(cutoff));
    }
}
