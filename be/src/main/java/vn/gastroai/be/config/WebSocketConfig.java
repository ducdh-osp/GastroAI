package vn.gastroai.be.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import vn.gastroai.be.infrastructure.security.AdminWebSocketHandlerDecoratorFactory;
import vn.gastroai.be.infrastructure.security.AdminWebSocketHandshakeInterceptor;
import vn.gastroai.be.infrastructure.security.StompClientSendBlockingInterceptor;
import vn.gastroai.be.infrastructure.security.PatientWebSocketHandshakeInterceptor;
import vn.gastroai.be.infrastructure.security.PatientWebSocketAuthorizationInterceptor;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    @Value("${app.cors.allowed-origin}")
    private String allowedOrigin;

    private final AdminWebSocketHandshakeInterceptor adminWebSocketHandshakeInterceptor;
    private final AdminWebSocketHandlerDecoratorFactory adminWebSocketHandlerDecoratorFactory;
    private final StompClientSendBlockingInterceptor stompClientSendBlockingInterceptor;
    private final PatientWebSocketHandshakeInterceptor patientWebSocketHandshakeInterceptor;
    private final PatientWebSocketAuthorizationInterceptor patientAuthorization;

    public WebSocketConfig(
            AdminWebSocketHandshakeInterceptor adminWebSocketHandshakeInterceptor,
            AdminWebSocketHandlerDecoratorFactory adminWebSocketHandlerDecoratorFactory,
            StompClientSendBlockingInterceptor stompClientSendBlockingInterceptor,
            PatientWebSocketHandshakeInterceptor patientWebSocketHandshakeInterceptor,
            PatientWebSocketAuthorizationInterceptor patientAuthorization) {
        this.adminWebSocketHandshakeInterceptor = adminWebSocketHandshakeInterceptor;
        this.adminWebSocketHandlerDecoratorFactory = adminWebSocketHandlerDecoratorFactory;
        this.stompClientSendBlockingInterceptor = stompClientSendBlockingInterceptor;
        this.patientWebSocketHandshakeInterceptor = patientWebSocketHandshakeInterceptor;
        this.patientAuthorization = patientAuthorization;
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
        registry.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        String[] origins = AllowedOrigins.parse(allowedOrigin).toArray(String[]::new);
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns(origins)
                .addInterceptors(adminWebSocketHandshakeInterceptor)
                .withSockJS();
        registry.addEndpoint("/ws/patient")
                .setAllowedOriginPatterns(origins)
                .addInterceptors(patientWebSocketHandshakeInterceptor)
                .withSockJS();
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        registration.addDecoratorFactory(adminWebSocketHandlerDecoratorFactory);
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(patientAuthorization, stompClientSendBlockingInterceptor);
    }

    @Override
    public void configureClientOutboundChannel(ChannelRegistration registration) {
        registration.interceptors(patientAuthorization);
    }
}
