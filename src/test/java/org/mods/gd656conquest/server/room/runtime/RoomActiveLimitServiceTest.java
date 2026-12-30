package org.mods.gd656conquest.server.room.runtime;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GD656Mods: 活跃房间上限的语义回归。
 *
 * <p>这里锁的是一条容易记混的约定: <strong>-1/负数 = 禁用限制(不锁任何房间),
 * 0 = 上限为零(锁定全部房间)</strong>。改动 {@code hasFreeSlot} 前先看这个测试。
 */
class RoomActiveLimitServiceTest {
    @Test
    void negativeLimitMeansDisabledSoAlwaysHasFreeSlot() {
        assertTrue(RoomActiveLimitService.hasFreeSlot(-1, 0), "-1 表示不限制");
        assertTrue(RoomActiveLimitService.hasFreeSlot(-1, 99));
        assertTrue(RoomActiveLimitService.hasFreeSlot(-7, 32), "任意负数都视为禁用");
    }

    @Test
    void zeroLimitLocksEverything() {
        assertFalse(RoomActiveLimitService.hasFreeSlot(0, 0), "上限为 0 时必须锁定全部房间");
        assertFalse(RoomActiveLimitService.hasFreeSlot(0, 5));
    }

    @Test
    void positiveLimitUsesActiveCount() {
        assertTrue(RoomActiveLimitService.hasFreeSlot(1, 0), "还有空位");
        assertFalse(RoomActiveLimitService.hasFreeSlot(1, 1), "已达上限");
        assertFalse(RoomActiveLimitService.hasFreeSlot(1, 2));
        assertTrue(RoomActiveLimitService.hasFreeSlot(3, 2));
    }
}
