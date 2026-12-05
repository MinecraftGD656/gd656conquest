package org.mods.gd656conquest.server.botsapi;

/**
 * 玩家当前的运行态事实（供外部驱动者推导自己的状态机）。
 *
 * @param roomId    所在对局 id；不在任何对局时为空串
 * @param phase     对局生命周期名（{@code MATCHING} / {@code RUNNING} / {@code ENDING} / ...）
 * @param inDeploy  是否还没上场（在复活/部署流程里，或处于旁观、或实体已不存在）
 * @param downed    是否倒地中（含"即将倒地"的待处理窗口）
 * @param alive     是否存活
 * @param spectator 是否处于旁观模式
 */
public record BotKernelPlayerFacts(
        String roomId,
        String phase,
        boolean inDeploy,
        boolean downed,
        boolean alive,
        boolean spectator
) {
    /** 查不到任何信息时的空事实。 */
    public static final BotKernelPlayerFacts NONE = new BotKernelPlayerFacts("", "", false, false, false, false);
}
