package com.loanqueues.orchestrator.ingestion;

import jakarta.annotation.PostConstruct;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsAsyncClient;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;

/** Creates the event queue and its dead-letter queue if absent. Runs before listeners start. */
@Component
public class SqsQueueSetup {

    private final SqsAsyncClient sqs;
    private final String queue;
    private final String deadLetterQueue;
    private final int visibilityTimeoutSeconds;
    private final int maxReceiveCount;

    public SqsQueueSetup(SqsAsyncClient sqs,
            @Value("${ingestion.queue}") String queue,
            @Value("${ingestion.dead-letter-queue}") String deadLetterQueue,
            @Value("${ingestion.visibility-timeout-seconds}") int visibilityTimeoutSeconds,
            @Value("${ingestion.max-receive-count}") int maxReceiveCount) {
        this.sqs = sqs;
        this.queue = queue;
        this.deadLetterQueue = deadLetterQueue;
        this.visibilityTimeoutSeconds = visibilityTimeoutSeconds;
        this.maxReceiveCount = maxReceiveCount;
    }

    @PostConstruct
    void createQueues() {
        String deadLetterUrl = create(deadLetterQueue);
        String deadLetterArn = sqs.getQueueAttributes(r -> r.queueUrl(deadLetterUrl)
                        .attributeNames(QueueAttributeName.QUEUE_ARN))
                .join().attributes().get(QueueAttributeName.QUEUE_ARN);
        String queueUrl = create(queue);
        sqs.setQueueAttributes(r -> r.queueUrl(queueUrl).attributes(Map.of(
                QueueAttributeName.VISIBILITY_TIMEOUT, String.valueOf(visibilityTimeoutSeconds),
                QueueAttributeName.REDRIVE_POLICY, "{\"deadLetterTargetArn\":\"%s\",\"maxReceiveCount\":\"%d\"}"
                        .formatted(deadLetterArn, maxReceiveCount)))).join();
    }

    private String create(String name) {
        return sqs.createQueue(r -> r.queueName(name)).join().queueUrl();
    }
}
