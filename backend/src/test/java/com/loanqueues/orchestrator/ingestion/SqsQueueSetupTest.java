package com.loanqueues.orchestrator.ingestion;

import static java.util.concurrent.CompletableFuture.completedFuture;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.sqs.SqsAsyncClient;
import software.amazon.awssdk.services.sqs.model.CreateQueueRequest;
import software.amazon.awssdk.services.sqs.model.CreateQueueResponse;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesResponse;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;
import software.amazon.awssdk.services.sqs.model.SetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.SetQueueAttributesResponse;

class SqsQueueSetupTest {

    @Test
    void eventQueueRedrivesToDeadLetterQueue() {
        SqsAsyncClient sqs = mock(SqsAsyncClient.class, CALLS_REAL_METHODS);
        doAnswer(call -> completedFuture(CreateQueueResponse.builder()
                        .queueUrl("url/" + call.<CreateQueueRequest>getArgument(0).queueName()).build()))
                .when(sqs).createQueue(any(CreateQueueRequest.class));
        doReturn(completedFuture(GetQueueAttributesResponse.builder()
                        .attributes(Map.of(QueueAttributeName.QUEUE_ARN, "arn:dlq")).build()))
                .when(sqs).getQueueAttributes(any(GetQueueAttributesRequest.class));
        doReturn(completedFuture(SetQueueAttributesResponse.builder().build()))
                .when(sqs).setQueueAttributes(any(SetQueueAttributesRequest.class));

        new SqsQueueSetup(sqs, "events", "dlq", 30, 3).createQueues();

        ArgumentCaptor<SetQueueAttributesRequest> set = ArgumentCaptor.forClass(SetQueueAttributesRequest.class);
        verify(sqs).setQueueAttributes(set.capture());
        assertThat(set.getValue().queueUrl()).isEqualTo("url/events");
        assertThat(set.getValue().attributes())
                .containsEntry(QueueAttributeName.VISIBILITY_TIMEOUT, "30")
                .containsEntry(QueueAttributeName.REDRIVE_POLICY,
                        "{\"deadLetterTargetArn\":\"arn:dlq\",\"maxReceiveCount\":\"3\"}");
    }
}
