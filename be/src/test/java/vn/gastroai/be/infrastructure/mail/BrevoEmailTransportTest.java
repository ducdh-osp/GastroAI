package vn.gastroai.be.infrastructure.mail;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import vn.gastroai.be.application.notification.RenderedEmail;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class BrevoEmailTransportTest {

    @Test
    void postsToBrevoSmtpEmailEndpointWithApiKeyHeader() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.brevo.com/v3/smtp/email"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(header("api-key", "test-api-key"))
                .andExpect(jsonPath("$.sender.email").value("no-reply@gastroai.vn"))
                .andExpect(jsonPath("$.sender.name").value("GastroAI"))
                .andExpect(jsonPath("$.to[0].email").value("user@example.com"))
                .andExpect(jsonPath("$.subject").value("Nhắc uống thuốc"))
                .andExpect(jsonPath("$.htmlContent").value("<p>Đã đến giờ uống thuốc</p>"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        BrevoEmailTransport transport = new BrevoEmailTransport(
                builder, "test-api-key", "no-reply@gastroai.vn", "GastroAI");

        transport.send("user@example.com", new RenderedEmail(
                "Nhắc uống thuốc", "<p>Đã đến giờ uống thuốc</p>", "Đã đến giờ uống thuốc"));

        server.verify();
    }
}
