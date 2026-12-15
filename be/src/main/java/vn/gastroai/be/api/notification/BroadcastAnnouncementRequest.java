package vn.gastroai.be.api.notification;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record BroadcastAnnouncementRequest(
        @NotBlank(message = "Tieu de khong duoc de trong")
        @Size(min = 5, max = 160, message = "Tieu de phai tu 5 den 160 ky tu")
        String title,

        @NotBlank(message = "Noi dung khong duoc de trong")
        @Size(min = 10, max = 2000, message = "Noi dung phai tu 10 den 2000 ky tu")
        String message,

        String targetGroup,

        @Size(max = 255, message = "actionUrl khong duoc vuot qua 255 ky tu")
        @Pattern(
                regexp = "^(\\s*|/[^/\\s].*|https?://\\S+)$",
                message = "actionUrl phai bat dau bang /, http:// hoac https://"
        )
        String actionUrl,

        Boolean sendWebSocket
) {
}
