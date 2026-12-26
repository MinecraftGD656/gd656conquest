package org.mods.gd656conquest.server.room.runtime;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** State shared only by the viewers of one room marker synchronization. */
final class RoomMarkerSyncCache {
    private final Map<UUID, Boolean> needsAmmo = new HashMap<>();

    boolean needsAmmo(UUID playerId, BooleanSupplier calculate) {
        return needsAmmo.computeIfAbsent(playerId, ignored -> calculate.getAsBoolean());
    }
}
