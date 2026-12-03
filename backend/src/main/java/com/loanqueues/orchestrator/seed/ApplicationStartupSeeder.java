package com.loanqueues.orchestrator.seed;

import java.util.List;
import java.util.stream.IntStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsAsyncClient;
import software.amazon.awssdk.services.sqs.model.SendMessageBatchRequestEntry;
import software.amazon.awssdk.services.sqs.model.SendMessageBatchResponse;

/** Publishes the 260 WireMock applications as events, so seeding uses the real pipeline. Safe to repeat. */
@Component
@Profile({"local", "dev"})
@Order(2)
public class ApplicationStartupSeeder implements ApplicationRunner {

    private static final int FIRST = 1001;
    private static final int LAST = 1260;
    private static final int SQS_BATCH_LIMIT = 10;

    private final SqsAsyncClient sqs;
    private final String queue;

    public ApplicationStartupSeeder(SqsAsyncClient sqs, @Value("${ingestion.queue}") String queue) {
        this.sqs = sqs;
        this.queue = queue;
    }

    @Override
    public void run(ApplicationArguments args) {
        seed();
    }

    /** @return the number of events published */
    public int seed() {
        String url = sqs.getQueueUrl(r -> r.queueName(queue)).join().queueUrl();
        for (int start = FIRST; start <= LAST; start += SQS_BATCH_LIMIT) {
            List<SendMessageBatchRequestEntry> entries =
                    IntStream.rangeClosed(start, Math.min(start + SQS_BATCH_LIMIT - 1, LAST))
                            .mapToObj(ApplicationStartupSeeder::event).toList();
            SendMessageBatchResponse response = sqs.sendMessageBatch(r -> r.queueUrl(url).entries(entries)).join();
            if (!response.failed().isEmpty()) {
                throw new IllegalStateException("SQS rejected seed events: " + response.failed());
            }
        }
        return LAST - FIRST + 1;
    }

    private static SendMessageBatchRequestEntry event(int number) {
        return SendMessageBatchRequestEntry.builder()
                .id(String.valueOf(number))
                .messageBody("{\"applicationId\":\"APP-%d\"}".formatted(number))
                .build();
    }
}
