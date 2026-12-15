package vn.gastroai.be.api.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
/**
 * UC0017 - body cua POST /api/v1/chat/messages.
 * sessionId tuy chon: null = bat dau phien moi, co gia tri = tiep tuc phien hien tai.
 * clientRequestId tuy chon (UC0030, chi dung cho API streaming): ma FE tu sinh cho moi tin nhan,
 * "Gui lai" dung lai dung ma cu de BE khong tra loi va luu trung - xem ChatStreamRegistry.
 */
public record ChatMessageRequest(
        @NotBlank(message = "Vui lòng nhập nội dung tin nhắn")
        @Size(max = 1000, message = "Nội dung tối đa 1000 ký tự") String content,
        Long sessionId,
        @Size(max = 64, message = "Mã tin nhắn tối đa 64 ký tự") String clientRequestId
) {
    public ChatMessageRequest(String content, Long sessionId) {
        this(content, sessionId, null);
    }
}
