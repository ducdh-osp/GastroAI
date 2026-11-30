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
        @NotBlank @Size(max = 1000, message = "noi dung toi da 1000 ky tu") String content,
        Long sessionId,
        @Size(max = 64, message = "ma tin nhan toi da 64 ky tu") String clientRequestId
) {
    public ChatMessageRequest(String content, Long sessionId) {
        this(content, sessionId, null);
    }
}
