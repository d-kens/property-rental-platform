package com.example.backend.notification.client;

import com.example.backend.notification.dto.NovuSubscriber;
import com.example.backend.notification.exception.NovuTriggerException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.util.Map;

@Component
@RequiredArgsConstructor
public class NovuClient {

    private final RestClient novuRestClient;

    public void trigger(String workflowId, NovuSubscriber subscriber, Map<String, String> payload) {
        JsonNode response = novuRestClient.post()
                .uri("/v1/events/trigger")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new TriggerRequest(workflowId, subscriber, payload))
                .retrieve()
                .body(JsonNode.class);

        if (response == null) {
            throw new NovuTriggerException(workflowId, "empty response");
        }

        JsonNode result = response.has("data") ? response.get("data") : response;
        String status = result.path("status").asString("missing");
        if (!status.equals("processed")) {
            throw new NovuTriggerException(workflowId, status);
        }
    }

    private record TriggerRequest(String name, NovuSubscriber to, Map<String, String> payload) {
    }
}
