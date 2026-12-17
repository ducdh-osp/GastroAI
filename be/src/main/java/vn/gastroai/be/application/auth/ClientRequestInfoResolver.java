package vn.gastroai.be.application.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import vn.gastroai.be.application.geo.IpAddressParser;
import vn.gastroai.be.domain.auth.DeviceLabel;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * UC0007 - Trích thông tin thiết bị/IP thật của người dùng để ghi vào lịch sử đăng nhập và nhật ký
 * hoạt động, phục vụ việc tự phát hiện truy cập lạ.
 */
@Component
public class ClientRequestInfoResolver {
    // Danh sách IP reverse proxy được tin cậy (vd Nginx). Chỉ đọc header X-Forwarded-For
    // khi request đến TỪ 1 trong các IP này - nếu đọc header đó vô điều kiện, ai cũng có
    // thể tự set X-Forwarded-For giả để giả mạo IP nguồn trong log.
    // Lưu dạng byte để "::1" và "0:0:0:0:0:0:0:1" (cùng 1 địa chỉ) được coi là một.
    private final List<byte[]> trustedProxies;

    public ClientRequestInfoResolver(@Value("${app.security.trusted-proxies:}") String configured) {
        trustedProxies = Arrays.stream(configured.split(","))
                .map(String::trim)
                .filter(value -> !value.isBlank())
                .map(IpAddressParser::parse)
                .filter(Objects::nonNull)
                .toList();
    }

    public ClientRequestInfo resolve(HttpServletRequest request) {
        String remote = Optional.ofNullable(request.getRemoteAddr()).orElse("unknown");
        String ip = clientIp(remote, request.getHeader("X-Forwarded-For"));
        // Cắt bớt cho khớp giới hạn cột ip_address/user_agent trong migration (VARCHAR(45)/
        // VARCHAR(1024)) - tránh lỗi ghi DB nếu header bị client gửi dữ liệu bất thường/quá dài.
        if (ip.length() > 45) {
            ip = ip.substring(0, 45);
        }
        String userAgent = Optional.ofNullable(request.getHeader("User-Agent"))
                .filter(value -> !value.isBlank())
                .orElse("unknown");
        if (userAgent.length() > 1024) {
            userAgent = userAgent.substring(0, 1024);
        }
        return new ClientRequestInfo(ip, userAgent, DeviceLabel.of(userAgent));
    }

    /**
     * IP thật của người dùng. Mỗi proxy NỐI THÊM IP nó nhận được vào CUỐI X-Forwarded-For, nên
     * phần bên phải do proxy của mình ghi (tin được), còn phần bên trái do người dùng tự gửi
     * (giả được). Vì vậy duyệt TỪ PHẢI SANG: bỏ qua các IP là proxy tin cậy, IP đầu tiên không
     * phải proxy chính là người dùng. Gặp giá trị không phải IP thì dừng, không tin phần bên trái.
     */
    String clientIp(String remote, String forwarded) {
        if (!isTrustedProxy(remote) || forwarded == null || forwarded.isBlank()) {
            return remote;
        }
        String[] hops = forwarded.split(",");
        String client = remote;
        for (int i = hops.length - 1; i >= 0; i--) {
            String hop = normalizeIp(hops[i]);
            if (hop == null) {
                break;
            }
            client = hop;
            if (!isTrustedProxy(hop)) {
                break;
            }
        }
        return client;
    }

    private boolean isTrustedProxy(String ip) {
        byte[] address = IpAddressParser.parse(ip);
        return address != null && trustedProxies.stream().anyMatch(trusted -> Arrays.equals(trusted, address));
    }

    /**
     * Chuẩn hoá 1 phần tử của X-Forwarded-For: bỏ khoảng trắng và cổng ("1.2.3.4:5678",
     * "[::1]:443"). Không phải địa chỉ IP hợp lệ (vd "khong-phai-ip") -> null.
     */
    static String normalizeIp(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.startsWith("[")) {
            int close = value.indexOf(']');
            if (close < 0 || !isPortSuffix(value.substring(close + 1))) {
                return null;
            }
            value = value.substring(1, close);
        } else if (value.indexOf(':') >= 0 && value.indexOf(':') == value.lastIndexOf(':')) {
            // Đúng 1 dấu ":" -> IPv4 kèm cổng (IPv6 luôn có từ 2 dấu ":" trở lên).
            int colon = value.indexOf(':');
            if (!isPortSuffix(value.substring(colon))) {
                return null;
            }
            value = value.substring(0, colon);
        }
        return IpAddressParser.parse(value) == null ? null : value;
    }

    private static boolean isPortSuffix(String suffix) {
        return suffix.isEmpty() || suffix.matches(":\\d{1,5}");
    }
}
