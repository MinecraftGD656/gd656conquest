package org.mods.gd656conquest.server.room.runtime;

import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import java.util.random.RandomGenerator;

/** Bot-only weighted selection and markers stored in the match's existing selection cache. */
final class BotLoadoutWeights {
    private static final String MODE_KEY = "#bot_weighted";
    private static final String MODE_VALUE = "1";
    static final String NO_CANDIDATE = "#bot_no_weighted_candidate";

    private BotLoadoutWeights() {
    }

    static String select(List<String> candidates, ToIntFunction<String> weight, RandomGenerator random) {
        long total = 0L;
        for (String candidate : candidates) {
            total += Math.max(0, weight.applyAsInt(candidate));
        }
        if (total == 0L) {
            return null;
        }
        long selected = random.nextLong(total);
        for (String candidate : candidates) {
            selected -= Math.max(0, weight.applyAsInt(candidate));
            if (selected < 0L) {
                return candidate;
            }
        }
        throw new IllegalStateException("Inconsistent bot equipment weights");
    }

    static void mark(Map<String, String> stored) {
        stored.put(MODE_KEY, MODE_VALUE);
    }

    static boolean isBotSelection(Map<String, String> stored) {
        return stored != null && MODE_VALUE.equals(stored.get(MODE_KEY));
    }

    static boolean isDisabledSlot(Map<String, String> stored, String slot) {
        return isBotSelection(stored) && NO_CANDIDATE.equals(stored.get(slot));
    }
}
