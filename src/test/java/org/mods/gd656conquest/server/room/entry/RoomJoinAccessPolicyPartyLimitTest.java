package org.mods.gd656conquest.server.room.entry;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GD656Mods: 组队进入门槛(房间人数 >= 3 x 队伍人数)的语义锁定。
 *
 * <p>两个要点:
 * <ol>
 *     <li>单人(x &lt; 2)不受限制 —— 否则单人将无法进入任何人数 &lt; 3 的房间;</li>
 *     <li>组队时严格按 3 倍判定, 空房对任何组队都是拒绝的。</li>
 * </ol>
 */
class RoomJoinAccessPolicyPartyLimitTest {

    @Test
    void 单人不受门槛限制() {
        assertTrue(RoomJoinAccessPolicy.isPartyJoinCountSatisfied(0, 0));
        assertTrue(RoomJoinAccessPolicy.isPartyJoinCountSatisfied(1, 0));
        assertTrue(RoomJoinAccessPolicy.isPartyJoinCountSatisfied(1, 2));
    }

    @Test
    void 两人队需要房间已有六人() {
        assertFalse(RoomJoinAccessPolicy.isPartyJoinCountSatisfied(2, 5));
        assertTrue(RoomJoinAccessPolicy.isPartyJoinCountSatisfied(2, 6));
        assertTrue(RoomJoinAccessPolicy.isPartyJoinCountSatisfied(2, 7));
    }

    @Test
    void 多人队按三倍判定() {
        assertFalse(RoomJoinAccessPolicy.isPartyJoinCountSatisfied(3, 8));
        assertTrue(RoomJoinAccessPolicy.isPartyJoinCountSatisfied(3, 9));
        assertFalse(RoomJoinAccessPolicy.isPartyJoinCountSatisfied(4, 11));
        assertTrue(RoomJoinAccessPolicy.isPartyJoinCountSatisfied(4, 12));
        assertTrue(RoomJoinAccessPolicy.isPartyJoinCountSatisfied(5, 15));
    }

    @Test
    void 空房拒绝任何组队进入() {
        assertFalse(RoomJoinAccessPolicy.isPartyJoinCountSatisfied(2, 0));
        assertFalse(RoomJoinAccessPolicy.isPartyJoinCountSatisfied(4, 0));
    }
}
