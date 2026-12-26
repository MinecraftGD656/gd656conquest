package org.mods.gd656conquest.server.room.model;

/** Room-local settings for external bot drivers. */
public record RoomBreakthroughBotConfig(
    int fillTarget,
    Double attackObjectiveDrive,
    Double defenseObjectiveDrive,
    Double riskWeight,
    boolean allowNoHumanMatch
) {
    public RoomBreakthroughBotConfig {
        fillTarget = Math.max(0, fillTarget);
        attackObjectiveDrive = normalize(attackObjectiveDrive);
        defenseObjectiveDrive = normalize(defenseObjectiveDrive);
        riskWeight = normalize(riskWeight);
    }

    public static RoomBreakthroughBotConfig defaults() {
        return new RoomBreakthroughBotConfig(0, 1.0D, 1.0D, 1.0D, false);
    }

    private static double normalize(Double value) {
        return value == null || !Double.isFinite(value) ? 1.0D : Math.max(0.0D, Math.min(2.0D, value));
    }
}
