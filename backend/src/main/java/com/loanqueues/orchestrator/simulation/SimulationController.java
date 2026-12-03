package com.loanqueues.orchestrator.simulation;

import com.loanqueues.orchestrator.config.RequiresRole;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SimulationController {

    private final SimulationService simulation;

    public SimulationController(SimulationService simulation) {
        this.simulation = simulation;
    }

    @RequiresRole("SUPERVISOR")
    @PostMapping("/api/v1/rules/simulate")
    public SimulationResponse simulate(@RequestBody SimulationRequest request) {
        return simulation.simulate(request);
    }
}
