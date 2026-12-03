package com.loanqueues.orchestrator.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import io.awspring.cloud.sqs.annotation.SqsListener;
import io.awspring.cloud.sqs.operations.SqsTemplate;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ActiveProfiles;

/** Proves Spring Cloud AWS works with this Spring Boot version and Floci. */
@SpringBootTest
@ActiveProfiles("test")
class SqsRoundTripIT {

    private static final String QUEUE = "it-round-trip";

    @Autowired
    SqsTemplate sqs;

    @Autowired
    Receiver receiver;

    @Test
    void listenerReceivesMessageFromFloci() throws InterruptedException {
        String body = UUID.randomUUID().toString();

        sqs.send(QUEUE, body);

        assertThat(receiver.messages.poll(15, TimeUnit.SECONDS)).isEqualTo(body);
    }

    static class Receiver {
        final BlockingQueue<String> messages = new LinkedBlockingQueue<>();

        @SqsListener(QUEUE)
        void receive(String body) {
            messages.add(body);
        }
    }

    @TestConfiguration
    static class Config {
        @Bean
        Receiver receiver() {
            return new Receiver();
        }
    }
}
