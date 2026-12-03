package com.loanqueues.orchestrator.seed;

import com.loanqueues.orchestrator.config.RequiresRole;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile({"local", "dev"})
public class SeedController {

    private final ApplicationStartupSeeder seeder;

    public SeedController(ApplicationStartupSeeder seeder) {
        this.seeder = seeder;
    }

    /** 202 because the events are processed after the response. */
    @RequiresRole("SUPERVISOR")
    @PostMapping("/api/v1/admin/seed-test-data")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String, Integer> seed() {
        return Map.of("published", seeder.seed());
    }
}
