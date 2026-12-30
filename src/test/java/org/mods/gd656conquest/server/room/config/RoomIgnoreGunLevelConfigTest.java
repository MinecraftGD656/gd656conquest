package org.mods.gd656conquest.server.room.config;

import org.junit.jupiter.api.Test;
import org.mods.gd656conquest.server.loadout.application.CustomLoadoutService;
import org.mods.gd656conquest.server.loadout.domain.CustomLoadoutSlot;
import org.mods.gd656conquest.server.room.model.RoomCommonConfig;
import org.mods.gd656conquest.server.room.model.RoomConquestConfig;
import org.mods.gd656conquest.server.room.model.RoomDefinition;
import org.mods.gd656conquest.server.room.model.RoomGameplayId;
import org.mods.gd656conquest.server.room.model.RoomLifecycleState;
import org.mods.gd656conquest.server.room.runtime.RoomFixedLoadoutRules;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GD656Mods: 房间配置项 {@code commonConfig.ignoreGunLevel} 的语义锁定。
 *
 * <p>两个要点:
 * <ol>
 *     <li>默认必须是 false —— 老房间配置里没有该字段, Gson 对缺失的基本类型字段填 false, 与默认一致;</li>
 *     <li>开启后只有"武器槽"受豁免 —— 道具/配件仍按等级限制,
 *         否则玩家会连未解锁的投掷物、道具一起拿到, 超出"武器忽略枪械等级"的范围。</li>
 * </ol>
 */
class RoomIgnoreGunLevelConfigTest {

    @Test
    void 默认关闭() {
        assertFalse(RoomCommonConfig.defaults().ignoreGunLevel());
        // 房间为空时同样按"不忽略"处理
        assertFalse(RoomFixedLoadoutRules.ignoresGunLevel(null));
    }

    @Test
    void 开启后只对武器槽生效() {
        RoomDefinition room = roomWithIgnoreGunLevel(true);
        assertTrue(RoomFixedLoadoutRules.ignoresGunLevel(room));

        assertTrue(CustomLoadoutService.isWeaponSlot(CustomLoadoutSlot.PRIMARY_WEAPON));
        assertTrue(CustomLoadoutService.isWeaponSlot(CustomLoadoutSlot.SECONDARY_WEAPON));
        assertTrue(CustomLoadoutService.isWeaponSlot(CustomLoadoutSlot.MELEE));

        assertFalse(CustomLoadoutService.isWeaponSlot(CustomLoadoutSlot.GADGET_1));
        assertFalse(CustomLoadoutService.isWeaponSlot(CustomLoadoutSlot.GADGET_2));
        assertFalse(CustomLoadoutService.isWeaponSlot(CustomLoadoutSlot.THROWABLE));
    }

    @Test
    void 显式关闭时不豁免() {
        RoomDefinition room = roomWithIgnoreGunLevel(false);
        assertFalse(RoomFixedLoadoutRules.ignoresGunLevel(room));
    }

    private static RoomDefinition roomWithIgnoreGunLevel(boolean value) {
        RoomDefinition base = new RoomDefinition(
            "test_room",
            "测试房间",
            RoomGameplayId.CONQUEST,
            RoomLifecycleState.DISABLED,
            RoomCommonConfig.defaults(),
            RoomConquestConfig.defaults()
        );
        return RoomConfigBindingAccess.write(base, "commonConfig.ignoreGunLevel", value);
    }
}
