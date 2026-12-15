package vn.gastroai.be.application.auth;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * UC0045 / SCR-AD-01 - email KHÔNG có tài khoản CMS cũng bị "khoá tạm" y hệt email có thật.
 *
 * Trước đây sai mật khẩu nhiều lần với email thật thì nhận 423 "bị khoá", còn email không tồn
 * tại thì mãi mãi 401: kẻ dò chỉ cần gõ sai vài lần là biết email nào là tài khoản CMS, trái với
 * quy tắc "không để lộ email tồn tại hay không" của tài liệu BA. Lớp này đếm số lần sai theo
 * email (chỉ trong bộ nhớ) để email không tồn tại đi đúng một vòng 401 rồi 423 như email thật.
 *
 * Dữ liệu mất khi khởi động lại máy chủ, không sao: mục tiêu là câu trả lời giống nhau, không
 * phải lưu vết. Bộ nhớ có giới hạn: bỏ các email lâu không thử lại.
 */
@Component
public class UnknownEmailLoginThrottle {

    static final int MAX_TRACKED_EMAILS = 10_000;
    static final Duration FORGET_AFTER = Duration.ofHours(24);

    private final LoginSecurityPolicy policy;
    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();

    public UnknownEmailLoginThrottle(LoginSecurityPolicy policy) {
        this.policy = policy;
    }

    /** Thời điểm hết khoá nếu email (không tồn tại) này đang bị khoá tạm, ngược lại rỗng. */
    public Optional<Instant> lockedUntil(String email, Instant now) {
        Attempts current = attempts.get(key(email));
        if (current == null || current.lockedUntil() == null || !current.lockedUntil().isAfter(now)) {
            return Optional.empty();
        }
        return Optional.of(current.lockedUntil());
    }

    /** Ghi 1 lần sai, đủ ngưỡng thì khoá tạm - cùng quy tắc với registerFailedAttempt của tài khoản thật. */
    public void registerFailure(String email, Instant now) {
        forgetOldEntries(now);
        if (attempts.size() >= MAX_TRACKED_EMAILS) {
            return;
        }
        attempts.compute(key(email), (ignored, current) -> {
            int count = current == null ? 1 : current.count() + 1;
            Instant lockedUntil = count >= policy.maxFailedAttempts()
                    ? now.plus(policy.lockDuration())
                    : current == null ? null : current.lockedUntil();
            return new Attempts(count, lockedUntil, now);
        });
    }

    int trackedCount() {
        return attempts.size();
    }

    private void forgetOldEntries(Instant now) {
        Instant cutoff = now.minus(FORGET_AFTER);
        attempts.entrySet().removeIf(entry -> entry.getValue().lastAttempt().isBefore(cutoff));
    }

    private static String key(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }

    private record Attempts(int count, Instant lockedUntil, Instant lastAttempt) {
    }
}
