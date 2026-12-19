package vn.gastroai.be.infrastructure.mail;

import org.springframework.mail.MailSendException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vn.gastroai.be.application.notification.RenderedEmail;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Gui mail qua REST API cua Brevo (https://api.brevo.com), chay tren HTTPS port 443 nen khong bi
 * Render chan nhu SMTP. Xem EmailTransportConfig de biet dieu kien kich hoat. */
public class BrevoEmailTransport implements EmailTransport {

    private final RestClient restClient;
    private final String fromEmail;
    private final String fromName;

    public BrevoEmailTransport(RestClient.Builder restClientBuilder, String apiKey, String fromEmail, String fromName) {
        this.restClient = restClientBuilder
                .baseUrl("https://api.brevo.com/v3")
                .defaultHeader("api-key", apiKey)
                .defaultHeader("Content-Type", "application/json")
                .defaultHeader("Accept", "application/json")
                .build();
        this.fromEmail = fromEmail;
        this.fromName = fromName;
    }

    @Override
    public void send(String recipient, RenderedEmail email) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sender", Map.of("email", fromEmail, "name", fromName));
        body.put("to", List.of(Map.of("email", recipient)));
        body.put("subject", email.subject());
        body.put("htmlContent", email.htmlBody());
        try {
            restClient.post()
                    .uri("/smtp/email")
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException exception) {
            throw new MailSendException("Không thể gọi Brevo API", exception);
        }
    }
}
