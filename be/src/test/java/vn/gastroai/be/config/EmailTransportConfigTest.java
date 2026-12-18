package vn.gastroai.be.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import vn.gastroai.be.infrastructure.mail.BrevoEmailTransport;
import vn.gastroai.be.infrastructure.mail.EmailTransport;
import vn.gastroai.be.infrastructure.mail.SmtpEmailTransport;

import static org.assertj.core.api.Assertions.assertThat;

/** Bao ve regression cho EmailTransportConfig: local test khong set BREVO_API_KEY nen test suite
 * khac khong bao gio thuc su di qua nhanh Brevo — day la noi duy nhat lam dieu do (vd bug thuc te:
 * RestClient.Builder khong duoc auto-config san trong app nay, chi lo khi deploy that voi key that). */
class EmailTransportConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MailSenderAutoConfiguration.class))
            .withUserConfiguration(EmailTransportConfig.class)
            .withPropertyValues("app.mail.from=no-reply@gastroai.vn", "spring.mail.host=localhost");

    @Test
    void usesSmtpTransportWhenBrevoApiKeyIsBlank() {
        runner.withPropertyValues("app.mail.brevo.api-key=", "app.mail.brevo.sender-name=GastroAI")
                .run(context -> {
                    assertThat(context).hasSingleBean(EmailTransport.class);
                    assertThat(context.getBean(EmailTransport.class)).isInstanceOf(SmtpEmailTransport.class);
                });
    }

    @Test
    void usesBrevoTransportWhenBrevoApiKeyIsSet() {
        runner.withPropertyValues("app.mail.brevo.api-key=test-key", "app.mail.brevo.sender-name=GastroAI")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(EmailTransport.class)).isInstanceOf(BrevoEmailTransport.class);
                });
    }
}
