package org.mods.gd656conquest.server.botsapi;

import java.util.List;

/** Immutable, server-authoritative snapshot for one running match. */
public record BotKernelObjectiveSnapshot(String roomId, long matchStartedTick, String mode,
                                         String navMap, List<Point> points) {
    public BotKernelObjectiveSnapshot {
        points = List.copyOf(points);
    }

    /** Progress is the conquest scale: 0 = CAMP_B, 100 = CAMP_A. */
    public record Point(String code, String name, double x, double y, double z,
                        String owner, double progress, int campA, int campB) {
    }
}
