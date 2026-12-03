package com.loanqueues.orchestrator.ingestion;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

@Component
public class ExternalApiClient {

    private final RestClient http;

    public ExternalApiClient(@Value("${external-api.base-url}") String baseUrl) {
        // Short timeouts: a database connection and the application lock are held during the calls
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    public ExternalApplication fetch(String applicationId) {
        return ExternalApplication.from(applicationId,
                get("/external-api/applications/{id}", applicationId),
                get("/external-api/applications/{id}/tasks", applicationId));
    }

    private JsonNode get(String path, String applicationId) {
        return http.get().uri(path, applicationId).retrieve().requiredBody(JsonNode.class);
    }
}
