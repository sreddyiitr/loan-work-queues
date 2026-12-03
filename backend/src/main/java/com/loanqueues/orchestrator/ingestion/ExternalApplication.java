package com.loanqueues.orchestrator.ingestion;

import com.loanqueues.orchestrator.rules.ApplicationFacts;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/** An application as the external APIs describe it now. */
public record ExternalApplication(String applicationId, ApplicationFacts facts, String rawPayload) {

    /** Strict about what routing depends on: a missing openTasks must fail, not look like "no open tasks". */
    static ExternalApplication from(String applicationId, JsonNode details, JsonNode tasks) {
        if (!applicationId.equals(text(details, "applicationId"))) {
            throw new IllegalStateException("External API returned a different application for " + applicationId);
        }
        String status = text(details, "appStatus");
        if (status == null) {
            throw new IllegalStateException("No appStatus for " + applicationId);
        }
        ApplicationFacts facts = new ApplicationFacts(text(details, "state"), status,
                openTasks(applicationId, tasks), amount(details), text(details, "customerCountry"));
        ObjectNode raw = JsonNodeFactory.instance.objectNode();
        raw.set("details", details);
        raw.set("tasks", tasks);
        return new ExternalApplication(applicationId, facts, raw.toString());
    }

    private static List<String> openTasks(String applicationId, JsonNode tasks) {
        JsonNode array = tasks.path("openTasks");
        if (!array.isArray()) {
            throw new IllegalStateException("No openTasks array for " + applicationId);
        }
        List<String> result = new ArrayList<>();
        for (JsonNode task : array) {
            result.add(task.stringValue());
        }
        return result;
    }

    private static String text(JsonNode node, String key) {
        return node.hasNonNull(key) ? node.get(key).stringValue() : null;
    }

    private static BigDecimal amount(JsonNode details) {
        return details.hasNonNull("loanAmount") ? details.get("loanAmount").decimalValue() : null;
    }
}
