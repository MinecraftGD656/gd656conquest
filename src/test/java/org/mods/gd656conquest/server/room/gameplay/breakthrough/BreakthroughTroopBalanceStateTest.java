package org.mods.gd656conquest.server.room.gameplay.breakthrough;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * GD656Mods: 参考人数增加时，推进方兵力上限提高并按差额补发当前兵力。
 */
class BreakthroughTroopBalanceStateTest {

    @Test
    void 上限提高时按差额补发兵力() {
        BreakthroughRuntimeState state = new BreakthroughRuntimeState();
        state.initializeAttackTroops(30);

        int added = state.refillAttackTroops(50, 50 - 30);

        assertEquals(20, added);
        assertEquals(50, state.getAttackTroopCap());
        assertEquals(50, state.getAttackTroops());
    }

    @Test
    void 已损失兵力时只补上限差额() {
        BreakthroughRuntimeState state = new BreakthroughRuntimeState();
        state.initializeAttackTroops(30);
        state.consumeAttackTroop(10); // 当前 20

        int added = state.refillAttackTroops(50, 50 - 30);

        assertEquals(20, added);
        assertEquals(50, state.getAttackTroopCap());
        assertEquals(40, state.getAttackTroops()); // 原 20 + 差额 20，不会凭空补满
    }
}
