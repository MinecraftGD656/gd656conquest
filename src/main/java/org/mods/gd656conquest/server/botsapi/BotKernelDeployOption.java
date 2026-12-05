package org.mods.gd656conquest.server.botsapi;

/**
 * 一个可选的部署点（门面视角）。
 *
 * @param id    稳定标识，交给 {@link BotKernelSupport#selectDeploy} 使用（例如 {@code team:CAMP_A}）
 * @param kind  粗分类：{@code BASE} / {@code POINT} / {@code SQUADMATE} / {@code VEHICLE}
 * @param label 给日志与调试用的展示名
 */
public record BotKernelDeployOption(String id, String kind, String label) {
}
