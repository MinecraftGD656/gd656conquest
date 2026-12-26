package org.mods.gd656conquest.server.botsapi;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Immutable phase and configuration data for a breakthrough match. */
public record BotKernelBreakthroughSnapshot(
    int stage, int stageCount, String phase, long phaseDeadline,
    int attackTroops, int attackTroopCap, String desperateMode,
    Map<String, Integer> pointStages, double attackDrive, double defenseDrive,
    double riskWeight, int fillTarget, boolean allowNoHumanMatch, Set<UUID> retreatDefenders
) {
    public BotKernelBreakthroughSnapshot {
        pointStages = Map.copyOf(pointStages);
        retreatDefenders = Set.copyOf(retreatDefenders);
    }
}
