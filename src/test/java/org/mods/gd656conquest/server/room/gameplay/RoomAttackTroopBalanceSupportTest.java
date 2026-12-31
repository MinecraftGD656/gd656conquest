package org.mods.gd656conquest.server.room.gameplay;

import org.junit.jupiter.api.Test;
import org.mods.gd656conquest.server.room.core.RunningRuntimeState;
import org.mods.gd656conquest.server.room.model.RoomTeamId;
import org.mods.gd656conquest.server.room.model.RoomTroopBalanceReference;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * GD656Mods: 突破/突袭兵力计算的人数口径。
 *
 * <p>兵力的参考人数按“兵力计算基准”所选阵营统计，且该阵营的 bot 与真人一样计入。
 * 在状态里 bot 与真人都是 roomPlayers 的参与者；这里的用例锁定“统计全部在场参与者”这条语义。
 */
class RoomAttackTroopBalanceSupportTest {

    @Test
    void 进攻方参考人数统计该阵营全部参与者含bot() {
        RunningRuntimeState state = new RunningRuntimeState();
        // 2 真人 + 3 bot，均属于进攻方；bot 在状态里同样以参与者形式存在。
        for (int i = 0; i < 5; i++) {
            state.addRoomPlayer(UUID.randomUUID(), RoomTeamId.CAMP_A);
        }

        RoomAttackTroopBalanceSupport.AttackTroopBalanceSnapshot balance =
            RoomAttackTroopBalanceSupport.resolve(state, RoomTroopBalanceReference.ATTACKER, 120, 0.5D);

        assertEquals(5, balance.referencePlayerCount());
        assertEquals(50, balance.troopCap()); // ceil(120 * 5 / 12)
        assertEquals(25, balance.stageReward()); // ceil(50 * 0.5)
    }

    @Test
    void 防守方参考只统计防守方且同样包含该阵营bot() {
        RunningRuntimeState state = new RunningRuntimeState();
        state.addRoomPlayer(UUID.randomUUID(), RoomTeamId.CAMP_A);
        state.addRoomPlayer(UUID.randomUUID(), RoomTeamId.CAMP_A);
        for (int i = 0; i < 3; i++) {
            state.addRoomPlayer(UUID.randomUUID(), RoomTeamId.CAMP_B);
        }

        RoomAttackTroopBalanceSupport.AttackTroopBalanceSnapshot balance =
            RoomAttackTroopBalanceSupport.resolve(state, RoomTroopBalanceReference.DEFENDER, 120, 0.5D);

        assertEquals(3, balance.referencePlayerCount());
        assertEquals(30, balance.troopCap()); // ceil(120 * 3 / 12)
        assertEquals(15, balance.stageReward()); // ceil(30 * 0.5)
    }
}
