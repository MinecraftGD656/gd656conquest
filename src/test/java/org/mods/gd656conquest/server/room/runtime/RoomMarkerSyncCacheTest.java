package org.mods.gd656conquest.server.room.runtime;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoomMarkerSyncCacheTest {
    @Test
    void cachesBothResultsSeparatelyForEachPlayer() {
        RoomMarkerSyncCache cache = new RoomMarkerSyncCache();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        AtomicInteger calls = new AtomicInteger();

        assertFalse(cache.needsAmmo(first, () -> {
            calls.incrementAndGet();
            return false;
        }));
        assertFalse(cache.needsAmmo(first, () -> {
            calls.incrementAndGet();
            return true;
        }));
        assertTrue(cache.needsAmmo(second, () -> {
            calls.incrementAndGet();
            return true;
        }));
        assertTrue(cache.needsAmmo(second, () -> {
            calls.incrementAndGet();
            return false;
        }));
        assertEquals(2, calls.get());
    }

    @Test
    void eachSyncRechecksChangedAmmo() {
        UUID player = UUID.randomUUID();
        assertTrue(new RoomMarkerSyncCache().needsAmmo(player, () -> true));
        assertFalse(new RoomMarkerSyncCache().needsAmmo(player, () -> false));
    }
}
