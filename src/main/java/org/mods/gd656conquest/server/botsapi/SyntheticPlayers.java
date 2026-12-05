package org.mods.gd656conquest.server.botsapi;

import net.minecraft.server.level.ServerPlayer;

/**
 * 识别"合成玩家"（bot）。
 *
 * <p>判据是<b>名字前缀</b>（{@code [AI]_}），不是 UUID 注册表：
 * 没有跨模组状态、没有启动顺序依赖、bot 下线后也不会残留。
 * 该前缀是 bots 模组的保留命名空间，真人无法通过服务器插件的字符集校验取到。
 *
 * <p>用途：好友、组队、私聊这类"只应作用于真人"的功能，在解析目标时先过一遍这里。
 */
public final class SyntheticPlayers {

    /** bots 模组固定的名字前缀。 */
    public static final String NAME_PREFIX = "[AI]_";

    private SyntheticPlayers() {
    }

    public static boolean isSynthetic(String name) {
        return name != null && name.length() > NAME_PREFIX.length()
                && name.regionMatches(true, 0, NAME_PREFIX, 0, NAME_PREFIX.length());
    }

    public static boolean isSynthetic(ServerPlayer player) {
        return player != null && isSynthetic(player.getGameProfile().getName());
    }
}
