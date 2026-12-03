package com.loanqueues.orchestrator.ingestion;

import io.awspring.cloud.sqs.annotation.SqsListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Any exception leaves the message unacknowledged, so SQS retries it and then dead-letters it (FR-5). */
@Component
public class ApplicationEventListener {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final IngestionService ingestion;

    public ApplicationEventListener(IngestionService ingestion) {
        this.ingestion = ingestion;
    }

    @SqsListener(queueNames = "${ingestion.queue}", maxConcurrentMessages = "10")
    public void onMessage(String body) {
        JsonNode id = MAPPER.readTree(body).path("applicationId");
        if (!id.isString() || id.stringValue().isBlank()) {
            throw new IllegalArgumentException("Event has no applicationId");
        }
        ingestion.process(id.stringValue());
    }
}
