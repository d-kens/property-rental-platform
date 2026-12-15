package com.example.backend.notification.client;

import com.example.backend.config.NovuConfig;
import com.example.backend.notification.dto.NovuSubscriber;
import com.example.backend.notification.exception.NovuTriggerException;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.HttpClientErrorException;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NovuClientTest {

    private static final NovuSubscriber JANE = new NovuSubscriber("42", "jane@example.com", "Jane", "Doe");

    private HttpServer server;
    private NovuClient novuClient;
    private int responseStatus = 201;
    private String responseBody = "{\"data\": {\"acknowledged\": true, \"status\": \"processed\"}}";
    private String receivedAuthorization;
    private String receivedBody;

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/v1/events/trigger", exchange -> {
            receivedAuthorization = exchange.getRequestHeaders().getFirst("Authorization");
            receivedBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(responseStatus, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        String url = "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort();
        novuClient = new NovuClient(new NovuConfig().novuRestClient(url, "secret"));
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void sendsWorkflowSubscriberDetailsAndPayload() {
        novuClient.trigger("PASSWORD_RESET", JANE, Map.of("firstName", "Jane", "expiresInHours", "24"));

        assertThat(receivedAuthorization).isEqualTo("ApiKey secret");
        assertThat(JsonPath.<String>read(receivedBody, "$.name")).isEqualTo("PASSWORD_RESET");
        assertThat(JsonPath.<Map<String, Object>>read(receivedBody, "$.to")).isEqualTo(Map.of(
                "subscriberId", "42", "email", "jane@example.com", "firstName", "Jane", "lastName", "Doe"));
        assertThat(JsonPath.<Map<String, Object>>read(receivedBody, "$.payload"))
                .isEqualTo(Map.of("firstName", "Jane", "expiresInHours", "24"));
    }

    @Test
    void acceptsResponseWithoutDataWrapper() {
        responseBody = "{\"acknowledged\": true, \"status\": \"processed\"}";

        assertThatCode(() -> novuClient.trigger("PASSWORD_RESET", JANE, Map.of())).doesNotThrowAnyException();
    }

    @Test
    void failsWhenNovuAcceptsButDoesNotProcess() {
        responseBody = "{\"data\": {\"acknowledged\": true, \"status\": \"trigger_not_active\"}}";

        assertThatThrownBy(() -> novuClient.trigger("PASSWORD_RESET", JANE, Map.of()))
                .isInstanceOf(NovuTriggerException.class)
                .hasMessageContaining("trigger_not_active");
    }

    @Test
    void failsWhenNovuRejectsTheKey() {
        responseStatus = 401;
        responseBody = "{\"message\": \"API Key not found\"}";

        assertThatThrownBy(() -> novuClient.trigger("PASSWORD_RESET", JANE, Map.of()))
                .isInstanceOf(HttpClientErrorException.Unauthorized.class);
    }
}
