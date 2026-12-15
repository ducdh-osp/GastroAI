package vn.gastroai.be.application.triage;

import java.time.Instant;
import java.util.List;

public record TriageAlertDetailResponse(
        TriageAlertResponse alert,
        List<ActionItem> actions,
        List<MessageItem> messages,
        EmergencyContact emergencyContact) {
    public TriageAlertDetailResponse(TriageAlertResponse alert, List<ActionItem> actions, List<MessageItem> messages) {
        this(alert, actions, messages, null);
    }

    public record EmergencyContact(String name, String phone, String relationship) {}

    /** actorName: họ tên nhân sự CMS thực hiện; null với bệnh nhân/hệ thống. */
    public record ActionItem(
            Long id,
            String actionType,
            String actorType,
            Long actorId,
            String detail,
            Instant createdAt,
            String actorName) {
        public ActionItem(Long id, String actionType, String actorType, Long actorId, String detail,
                Instant createdAt) {
            this(id, actionType, actorType, actorId, detail, createdAt, null);
        }
    }

    /** senderName: họ tên nhân sự CMS đã nhắn; null khi bệnh nhân nhắn. */
    public record MessageItem(
            Long id,
            String senderType,
            Long senderId,
            String content,
            Instant readAt,
            Instant createdAt,
            String senderName) {
        public MessageItem(Long id, String senderType, Long senderId, String content, Instant readAt,
                Instant createdAt) {
            this(id, senderType, senderId, content, readAt, createdAt, null);
        }
    }
}
