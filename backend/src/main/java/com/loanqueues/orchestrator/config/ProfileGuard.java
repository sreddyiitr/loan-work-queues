package com.loanqueues.orchestrator.config;

import java.util.List;
import java.util.Set;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;

/**
 * Refuses to start outside local profiles, because header roles are not real security (FR-20).
 * Registered in spring.factories so it runs before any bean, including Flyway, is created.
 */
public class ProfileGuard implements ApplicationListener<ApplicationEnvironmentPreparedEvent> {

    private static final Set<String> ALLOWED = Set.of("local", "dev", "test");

    @Override
    public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
        check(List.of(event.getEnvironment().getActiveProfiles()));
    }

    static void check(List<String> activeProfiles) {
        if (activeProfiles.isEmpty() || !ALLOWED.containsAll(activeProfiles)) {
            throw new IllegalStateException(
                    "Active profiles must be one or more of local, dev, test but were " + activeProfiles);
        }
    }
}
