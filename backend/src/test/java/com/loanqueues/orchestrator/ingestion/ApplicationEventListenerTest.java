package com.loanqueues.orchestrator.ingestion;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ApplicationEventListenerTest {

    private final IngestionService ingestion = mock();
    private final ApplicationEventListener listener = new ApplicationEventListener(ingestion);

    @Test
    void processesApplicationId() {
        listener.onMessage("{\"applicationId\":\"APP-1\"}");
        verify(ingestion).process("APP-1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"not json", "{}", "{\"applicationId\":5}", "{\"applicationId\":\" \"}"})
    void rejectsMalformedEvents(String body) {
        assertThatThrownBy(() -> listener.onMessage(body)).isInstanceOf(RuntimeException.class);
        verifyNoInteractions(ingestion);
    }
}
