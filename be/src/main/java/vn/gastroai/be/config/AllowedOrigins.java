package vn.gastroai.be.config;

import java.util.Arrays;
import java.util.List;

/**
 * Đọc {@code app.cors.allowed-origin}: một hoặc nhiều origin cách nhau dấu phẩy, được dùng mẫu {@code *}
 * (vd {@code http://localhost:5173,http://192.168.1.*:5173}). Dùng chung cho CORS HTTP và handshake WebSocket.
 */
public final class AllowedOrigins {

    private AllowedOrigins() {
    }

    public static List<String> parse(String raw) {
        List<String> origins = Arrays.stream(raw == null ? new String[0] : raw.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList();
        if (origins.isEmpty()) {
            throw new IllegalStateException("app.cors.allowed-origin (CORS_ALLOWED_ORIGIN) đang trống");
        }
        if (origins.contains("*")) {
            throw new IllegalStateException(
                    "app.cors.allowed-origin không được là \"*\" vì CMS đăng nhập bằng cookie; "
                            + "hãy liệt kê origin cụ thể hoặc mẫu như http://192.168.1.*:5173");
        }
        return origins;
    }
}
