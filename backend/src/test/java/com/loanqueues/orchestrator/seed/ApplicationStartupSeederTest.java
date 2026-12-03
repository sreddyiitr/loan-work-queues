package com.loanqueues.orchestrator.seed;

import static java.util.concurrent.CompletableFuture.completedFuture;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.sqs.SqsAsyncClient;
import software.amazon.awssdk.services.sqs.model.BatchResultErrorEntry;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlResponse;
import software.amazon.awssdk.services.sqs.model.SendMessageBatchRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageBatchResponse;

class ApplicationStartupSeederTest {

    private final SqsAsyncClient sqs = mock(SqsAsyncClient.class, CALLS_REAL_METHODS);
    private final ApplicationStartupSeeder seeder = new ApplicationStartupSeeder(sqs, "events");

    @BeforeEach
    void setUp() {
        doReturn(completedFuture(GetQueueUrlResponse.builder().queueUrl("url").build()))
                .when(sqs).getQueueUrl(any(GetQueueUrlRequest.class));
    }

    @Test
    void publishesEveryApplicationOnceInFullBatches() {
        sendReturns(SendMessageBatchResponse.builder().failed(List.of()).build());

        seeder.run(null);

        ArgumentCaptor<SendMessageBatchRequest> batches = ArgumentCaptor.forClass(SendMessageBatchRequest.class);
        verify(sqs, times(26)).sendMessageBatch(batches.capture());
        assertThat(batches.getAllValues().stream().flatMap(b -> b.entries().stream()).map(e -> e.messageBody()))
                .containsExactlyElementsOf(IntStream.rangeClosed(1001, 1260)
                        .mapToObj("{\"applicationId\":\"APP-%d\"}"::formatted).toList());
    }

    @Test
    void rejectedEventsAreReported() {
        sendReturns(SendMessageBatchResponse.builder()
                .failed(BatchResultErrorEntry.builder().id("1001").build()).build());
        assertThatThrownBy(seeder::seed).isInstanceOf(IllegalStateException.class).hasMessageContaining("1001");
    }

    private void sendReturns(SendMessageBatchResponse response) {
        doReturn(completedFuture(response)).when(sqs).sendMessageBatch(any(SendMessageBatchRequest.class));
    }
}
