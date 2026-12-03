package com.loanqueues.orchestrator.rebalance;

import static org.assertj.core.api.Assertions.assertThat;

import com.loanqueues.orchestrator.rebalance.RebalancePlanner.Move;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RebalancePlannerTest {

    @ParameterizedTest
    @CsvSource({
        "60, 40, 0, 100, 20", // the seeded income spike
        "40, 40, 0, 100, 0",
        "10, 40, 0, 100, 0",
        "60, 40, 95, 100, 5", // the target has room for only 5
        "60, 40, 100, 100, 0",
        "60, 40, 120, 100, 0",
    })
    void excess(int sourceDepth, int limit, int targetDepth, int targetThreshold, int expected) {
        assertThat(RebalancePlanner.excess(sourceDepth, limit, targetDepth, targetThreshold)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "'18,3,3,3,3', 12", // the seeded approved queues: 30 items in 5 queues
        "'10,0',       5",
        "'5,4',        0",
        "'0,0,0',      0",
        "'7,0,0',      4", // becomes 3,2,2
        "'1,9,5,2',    5", // becomes 4,5,4,4
    })
    void even(String input, int expectedMoved) {
        Map<UUID, Integer> depths = new HashMap<>();
        Arrays.stream(input.split(",")).forEach(d -> depths.put(UUID.randomUUID(), Integer.parseInt(d)));

        List<Move> moves = RebalancePlanner.even(depths);

        assertThat(moves.stream().mapToInt(Move::count).sum()).isEqualTo(expectedMoved);
        for (Move move : moves) {
            depths.merge(move.sourceId(), -move.count(), Integer::sum);
            depths.merge(move.targetId(), move.count(), Integer::sum);
        }
        assertThat(Collections.max(depths.values()) - Collections.min(depths.values())).isLessThanOrEqualTo(1);
    }
}
