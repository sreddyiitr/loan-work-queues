package com.loanqueues.orchestrator.ingestion;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.web.client.RestClientException;

class ExternalApiClientTest {

    @RegisterExtension
    static final WireMockExtension SERVER =
            WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @Test
    void combinesDetailsAndTasks() {
        SERVER.stubFor(get("/external-api/applications/A1")
                .willReturn(okJson("{\"applicationId\":\"A1\",\"appStatus\":\"FUNDING\"}")));
        SERVER.stubFor(get("/external-api/applications/A1/tasks")
                .willReturn(okJson("{\"openTasks\":[\"GAP_STIP\"]}")));

        assertThat(client().fetch("A1").facts().openTasks()).containsExactly("GAP_STIP");
    }

    @Test
    void serverErrorIsThrown() {
        SERVER.stubFor(get("/external-api/applications/A1").willReturn(serverError()));
        assertThatThrownBy(() -> client().fetch("A1")).isInstanceOf(RestClientException.class);
    }

    private static ExternalApiClient client() {
        return new ExternalApiClient(SERVER.baseUrl());
    }
}
