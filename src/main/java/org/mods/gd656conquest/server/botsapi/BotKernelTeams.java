package org.mods.gd656conquest.server.botsapi;

import java.util.Locale;
import org.mods.gd656conquest.server.room.model.RoomTeamId;

/**
 * 阵营标识的解析工具（门面内部共用）。
 *
 * <p>外部驱动者传进来的是字符串（{@code "A"} / {@code "campB"} / {@code "RED"} 之类），
 * 内核内部只认 {@link RoomTeamId}，翻译只在这一次发生。
 */
final class BotKernelTeams {

    private BotKernelTeams() {
    }

    /** 解析阵营别名；无法识别返回 {@code null}。 */
    static RoomTeamId parseTeam(String raw) {
        if (raw == null) {
            return null;
        }
        String v = raw.trim().toUpperCase(Locale.ROOT);
        if (v.equals("A") || v.equals("CAMPA") || v.equals("CAMP_A") || v.equals("RED")) {
            return RoomTeamId.CAMP_A;
        }
        if (v.equals("B") || v.equals("CAMPB") || v.equals("CAMP_B") || v.equals("BLUE")) {
            return RoomTeamId.CAMP_B;
        }
        return null;
    }
}
