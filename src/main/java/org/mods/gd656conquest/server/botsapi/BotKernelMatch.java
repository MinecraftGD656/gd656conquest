package org.mods.gd656conquest.server.botsapi;

import net.minecraft.server.MinecraftServer;
import org.mods.gd656conquest.server.room.entry.RoomCoreRuntimeManager;

/**
 * 门面的对局生命周期部分（结算相关）。
 *
 * <p>结束对局必须走内核的结算入口，不能只摘参与者——否则房间会卡在运行中。
 */
final class BotKernelMatch {

    private BotKernelMatch() {
    }

    /** 请求结束一局对局（走内核的结算入口，保证 ENDING 与清理流程一致）。 */
    static boolean endMatch(MinecraftServer server, String roomId, String reason) {
        if (server == null || roomId == null) {
            return false;
        }
        try {
            return RoomCoreRuntimeManager.of(server).coreService().requestMatchEnd(roomId, reason);
        } catch (Throwable t) {
            return false;
        }
    }
}
