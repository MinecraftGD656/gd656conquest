package org.mods.gd656conquest.server.limit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GD656Mods: 人数上限判定规则的回归。
 *
 * <p>重点锁定两条口径: 关闭时不生效; <strong>管理员既不计入人数、也不受限制</strong>。
 */
class PlayerLimitServiceTest {
    private static final int MAX = 128;

    @Test
    void disabledNeverKicks() {
        assertFalse(PlayerLimitService.shouldKickNewLogin(false, false, MAX + 10, MAX));
        assertFalse(PlayerLimitService.shouldKickNewLogin(false, true, MAX + 10, MAX));
    }

    @Test
    void operatorIsNeverKickedEvenWhenOverLimit() {
        assertFalse(PlayerLimitService.shouldKickNewLogin(true, true, MAX + 1, MAX));
        assertFalse(PlayerLimitService.shouldKickNewLogin(true, true, Integer.MAX_VALUE, MAX));
    }

    @Test
    void normalPlayerIsKickedOnlyWhenExceedingLimit() {
        assertFalse(PlayerLimitService.shouldKickNewLogin(true, false, MAX, MAX), "刚好到上限不该被踢");
        assertTrue(PlayerLimitService.shouldKickNewLogin(true, false, MAX + 1, MAX), "超出 1 人就该被踢");
    }

    @Test
    void limitBoundsFallBackToDefault() {
        assertEquals(128, PlayerLimitDataStore.sanitizeMaxPlayers(null));
        assertEquals(1, PlayerLimitDataStore.sanitizeMaxPlayers(0));
        assertEquals(1, PlayerLimitDataStore.sanitizeMaxPlayers(-5));
        assertEquals(4096, PlayerLimitDataStore.sanitizeMaxPlayers(99999));
        assertEquals(64, PlayerLimitDataStore.sanitizeMaxPlayers(64));
    }

    @Test
    void reasonFallsBackToDefaultWhenBlank() {
        assertEquals(PlayerLimitDataStore.DEFAULT_REASON, PlayerLimitDataStore.sanitizeReason(null));
        assertEquals(PlayerLimitDataStore.DEFAULT_REASON, PlayerLimitDataStore.sanitizeReason("   "));
        assertEquals("自定义提示", PlayerLimitDataStore.sanitizeReason("  自定义提示  "));
    }
}
