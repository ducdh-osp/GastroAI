package vn.gastroai.be.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.web.client.RestClient;
import vn.gastroai.be.infrastructure.mail.BrevoEmailTransport;
import vn.gastroai.be.infrastructure.mail.EmailTransport;
import vn.gastroai.be.infrastructure.mail.SmtpEmailTransport;

/**
 * Render chan outbound SMTP (port 465/587) tren goi Free Web Service (xem
 * https://render.com/docs/outbound-connections), nen SMTP that su chi dung duoc o local/goi tra phi.
 * Set BREVO_API_KEY (vd tren Render) de chuyen sang goi REST API cua Brevo qua HTTPS, khong bi chan.
 * Khong set thi mac dinh dung lai SMTP nhu truoc gio — khong anh huong setup local cua ai.
 */
@Configuration
public class EmailTransportConfig {

    @Bean
    public EmailTransport emailTransport(
            @Value("${app.mail.brevo.api-key}") String brevoApiKey,
            @Value("${app.mail.from}") String fromEmail,
            @Value("${app.mail.brevo.sender-name}") String fromName,
            JavaMailSender mailSender) {
        if (brevoApiKey != null && !brevoApiKey.isBlank()) {
            // RestClient.Builder khong duoc auto-config san trong app nay (giong cach GeminiConfig
            // phai tu goi RestClient.builder() tinh thay vi inject Builder) nen tao truc tiep o day.
            return new BrevoEmailTransport(RestClient.builder(), brevoApiKey, fromEmail, fromName);
        }
        return new SmtpEmailTransport(mailSender, fromEmail);
    }
}
