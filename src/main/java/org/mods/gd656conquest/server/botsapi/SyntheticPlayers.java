package org.mods.gd656conquest.server.botsapi;

import net.minecraft.server.level.ServerPlayer;

/**
 * 识别"合成玩家"（bot）。
 *
 * <p>判据是<b>名字前缀</b>，不是 UUID 注册表：没有跨模组状态、没有启动顺序依赖、
 * bot 下线后也不会残留。前缀是 bots 模组的保留命名空间，真人无法通过服务器插件的
 * 字符集校验取到方括号。
 *
 * <p>两个前缀同属合成玩家：
 * <ul>
 *   <li>{@link #NAME_PREFIX}：正式 bot，加入对局；</li>
 *   <li>{@link #DEBUG_NAME_PREFIX}：调试 bot，不加入任何对局，但会生成在世界里并移动。</li>
 * </ul>
 *
 * <p>用途：好友、组队、私聊、人数口径、大厅/房间流转这类"只应作用于真人"的功能，
 * 在解析目标时先过一遍这里。调试 bot 若被漏掉，会被当成"未通过房间流程闯进该维度的真人"，
 * 由 {@code StandalonePlayerStateService} 每 10 tick 传回大厅维度。
 */
public final class SyntheticPlayers {

    /** bots 模组固定的名字前缀（正式 bot）。 */
    public static final String NAME_PREFIX = "[AI]_";

    /** 调试 bot 的名字前缀（不参与对局，但与正式 bot 同样是合成玩家）。 */
    public static final String DEBUG_NAME_PREFIX = "[DEBUG]_";

    private SyntheticPlayers() {
    }

    public static boolean isSynthetic(String name) {
        return matches(name, NAME_PREFIX) || matches(name, DEBUG_NAME_PREFIX);
    }

    public static boolean isSynthetic(ServerPlayer player) {
        return player != null && isSynthetic(player.getGameProfile().getName());
    }

    /** 大小写不敏感的前缀匹配；长度必须大于前缀本身（光有前缀不算一个玩家名）。 */
    private static boolean matches(String name, String prefix) {
        return name != null
                && name.length() > prefix.length()
                && name.regionMatches(true, 0, prefix, 0, prefix.length());
    }
}
