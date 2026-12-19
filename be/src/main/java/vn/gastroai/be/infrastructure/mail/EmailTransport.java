package vn.gastroai.be.infrastructure.mail;

import vn.gastroai.be.application.notification.RenderedEmail;

/**
 * Render chan outbound SMTP (port 465/587) tren Free Web Service, nen local dev dung SmtpEmailTransport
 * (MailHog/Gmail SMTP) con production dung BrevoEmailTransport (REST API qua HTTPS, khong bi chan).
 * Xem EmailTransportConfig de biet cach chon implementation.
 */
public interface EmailTransport {
    void send(String recipient, RenderedEmail email);
}
