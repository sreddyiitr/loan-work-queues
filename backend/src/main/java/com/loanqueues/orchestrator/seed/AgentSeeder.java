package com.loanqueues.orchestrator.seed;

import com.loanqueues.orchestrator.agents.AgentRepository;
import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Creates 25 synthetic agents, 5 per geography. Existing agents are left as they are. */
@Component
@Profile({"local", "dev"})
@Order(1)
public class AgentSeeder implements ApplicationRunner {

    private record Seed(String code, String geography, String... skills) {}

    private static final String INCOME = "PROOF_OF_INCOME";
    private static final String RESIDENCE = "PROOF_OF_RESIDENCE";
    private static final String GAP = "GAP_STIP";
    private static final String ID = "ID_VERIFICATION";
    private static final String OUTBOUND = "OUTBOUND_CALL";
    private static final String FRAUD = "FRAUD_INVESTIGATION";
    private static final String CLEAN = "CLEAN_FUNDING";
    private static final String OPS = "GENERAL_OPS";
    private static final String GENERALIST = "STIPULATIONS_GENERALIST";

    private static final List<Seed> AGENTS = List.of(
            new Seed("AG-USC-1", "US_CENTRAL", FRAUD),
            new Seed("AG-USC-2", "US_CENTRAL", OUTBOUND),
            new Seed("AG-USC-3", "US_CENTRAL", CLEAN, GAP, GENERALIST),
            new Seed("AG-USC-4", "US_CENTRAL", CLEAN, OPS),
            new Seed("AG-USC-5", "US_CENTRAL", INCOME, RESIDENCE, GAP, ID),
            new Seed("AG-USE-1", "US_EAST", FRAUD),
            new Seed("AG-USE-2", "US_EAST", OUTBOUND),
            new Seed("AG-USE-3", "US_EAST", CLEAN, ID, GENERALIST),
            new Seed("AG-USE-4", "US_EAST", OPS),
            new Seed("AG-USE-5", "US_EAST", INCOME, RESIDENCE, GAP, ID, OUTBOUND, CLEAN, OPS, GENERALIST),
            new Seed("AG-USW-1", "US_WEST", FRAUD, ID),
            new Seed("AG-USW-2", "US_WEST", OUTBOUND, OPS),
            new Seed("AG-USW-3", "US_WEST", CLEAN),
            new Seed("AG-USW-4", "US_WEST", GAP, ID, GENERALIST),
            new Seed("AG-USW-5", "US_WEST", INCOME, RESIDENCE),
            new Seed("AG-LAT-1", "LATAM_NEARSHORE", INCOME),
            new Seed("AG-LAT-2", "LATAM_NEARSHORE", RESIDENCE),
            new Seed("AG-LAT-3", "LATAM_NEARSHORE", INCOME, RESIDENCE),
            new Seed("AG-LAT-4", "LATAM_NEARSHORE", GAP, ID, GENERALIST),
            new Seed("AG-LAT-5", "LATAM_NEARSHORE", INCOME, RESIDENCE, GAP),
            new Seed("AG-APC-1", "APAC_OPS", INCOME),
            new Seed("AG-APC-2", "APAC_OPS", RESIDENCE),
            new Seed("AG-APC-3", "APAC_OPS", INCOME, RESIDENCE),
            new Seed("AG-APC-4", "APAC_OPS", ID, GENERALIST),
            new Seed("AG-APC-5", "APAC_OPS", INCOME, RESIDENCE, ID));

    private final AgentRepository agents;

    public AgentSeeder(AgentRepository agents) {
        this.agents = agents;
    }

    @Override
    public void run(ApplicationArguments args) {
        AGENTS.forEach(a -> agents.insertIfAbsent(
                a.code(), "Test Agent " + a.code().substring(3), a.geography(), List.of(a.skills())));
    }
}
