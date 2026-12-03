package com.loanqueues.orchestrator.rebalance;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Works out how many items to move. Pure calculation on READY counts. */
public final class RebalancePlanner {

    public record Move(UUID sourceId, UUID targetId, int count) {}

    private RebalancePlanner() {}

    /** Excess over the limit, but never more than the target can take without exceeding its own threshold (FR-7). */
    public static int excess(int sourceDepth, int sourceLimit, int targetDepth, int targetThreshold) {
        return Math.max(0, Math.min(sourceDepth - sourceLimit, targetThreshold - targetDepth));
    }

    /** Moves as few items as possible to leave all depths within 1 of each other. */
    public static List<Move> even(Map<UUID, Integer> depths) {
        // Fullest first, so that the queues allowed one extra item are those that already have the most
        List<UUID> fullestFirst = depths.keySet().stream()
                .sorted(Comparator.<UUID>comparingInt(depths::get).reversed().thenComparing(UUID::toString))
                .toList();
        int total = depths.values().stream().mapToInt(Integer::intValue).sum();
        int base = total / depths.size();
        int extra = total % depths.size();
        Map<UUID, Integer> surplus = new HashMap<>();
        for (int i = 0; i < fullestFirst.size(); i++) {
            UUID id = fullestFirst.get(i);
            surplus.put(id, depths.get(id) - base - (i < extra ? 1 : 0));
        }

        List<Move> moves = new ArrayList<>();
        for (UUID source : fullestFirst) {
            for (UUID target : fullestFirst.reversed()) {
                int count = Math.min(surplus.get(source), -surplus.get(target));
                if (count > 0) {
                    moves.add(new Move(source, target, count));
                    surplus.merge(source, -count, Integer::sum);
                    surplus.merge(target, count, Integer::sum);
                }
            }
        }
        return moves;
    }
}
