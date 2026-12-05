package org.mods.gd656conquest.server.room.config;

import org.mods.gd656conquest.server.room.model.RoomGameplayId;

public enum RoomConfigScope {
    COMMON,
    CONQUEST,
    BREAKTHROUGH,
    DEATHMATCH,
    GUNMASTER,
    RUSH;

    public String displayName() {
        return name();
    }

    /**
     * 房间的模式对应的 scope（{@code null} 或无法识别时退回 {@link #COMMON}）。
     *
     * <p>用途：打开某个房间时默认加载"COMMON + 该房间模式"，其它模式收起不加载。
     */
    public static RoomConfigScope forGameplay(RoomGameplayId gameplayId) {
        if (gameplayId == null) {
            return COMMON;
        }
        for (RoomConfigScope scope : values()) {
            if (scope != COMMON && scope.appliesTo(gameplayId)) {
                return scope;
            }
        }
        return COMMON;
    }

    public boolean appliesTo(RoomGameplayId gameplayId) {
        if (this == COMMON) {
            return true;
        }
        if (gameplayId == null) {
            return false;
        }
        return switch (this) {
            case COMMON -> true;
            case CONQUEST -> RoomGameplayId.CONQUEST.equals(gameplayId);
            case BREAKTHROUGH -> RoomGameplayId.BREAKTHROUGH.equals(gameplayId);
            case DEATHMATCH -> RoomGameplayId.DEATHMATCH.equals(gameplayId);
            case GUNMASTER -> RoomGameplayId.GUNMASTER.equals(gameplayId);
            case RUSH -> RoomGameplayId.RUSH.equals(gameplayId);
        };
    }
}
