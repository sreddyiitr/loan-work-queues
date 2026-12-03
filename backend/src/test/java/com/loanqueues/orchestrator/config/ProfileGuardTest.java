package com.loanqueues.orchestrator.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.loanqueues.orchestrator.QueueOrchestratorApplication;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;

class ProfileGuardTest {

    @Test
    void allowsLocalProfiles() {
        assertThatCode(() -> ProfileGuard.check(List.of("local"))).doesNotThrowAnyException();
        assertThatCode(() -> ProfileGuard.check(List.of("dev", "test"))).doesNotThrowAnyException();
    }

    @Test
    void rejectsMissingOrOtherProfiles() {
        assertThatThrownBy(() -> ProfileGuard.check(List.of())).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> ProfileGuard.check(List.of("local", "prod")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("prod");
    }

    @Test
    void applicationRefusesToStartWithProdProfile() {
        assertThatThrownBy(() -> SpringApplication.run(
                        QueueOrchestratorApplication.class, "--spring.profiles.active=prod"))
                .hasStackTraceContaining("Active profiles must be one or more of");
    }
}
