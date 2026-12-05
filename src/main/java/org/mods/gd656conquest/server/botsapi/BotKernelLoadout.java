package org.mods.gd656conquest.server.botsapi;

import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.mods.gd656conquest.server.room.core.RunningRuntimeState;
import org.mods.gd656conquest.server.room.entry.RoomCoreRuntimeManager;

/**
 * 门面的配装部分：给外部驱动者（bot）一个"强制随机"入口。
 *
 * <p>房间的 {@code enableRandomLoadout} 是给真人用的开关；bot 需要无条件随机，所以走这里。
 * 抽取规则不在这里重复实现——直接复用内核自己的随机配装
 * （{@code RoomPlayerLoadoutService#applyForcedRandomSpawnLoadout}），
 * 包括"兵种覆盖优先"与"槽位候选受房间限定槽位、兵种过滤约束"。
 */
final class BotKernelLoadout {

    private BotKernelLoadout() {
    }

    /** 按随机兵种 + 随机槽位重发一次配装；不在对局内或拿不到实体时返回 false。 */
    static boolean forceRandomLoadout(MinecraftServer server, UUID playerId) {
        if (server == null || playerId == null) {
            return false;
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            String roomId = manager.coreService().findPlayerRoomId(playerId).orElse(null);
            if (roomId == null) {
                return false;
            }
            RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (state == null || player == null) {
                return false;
            }
            manager.coreService().playerLoadoutService().applyForcedRandomSpawnLoadout(state, player);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
