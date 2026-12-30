package org.mods.gd656conquest.server.room.config;

import org.junit.jupiter.api.Test;
import org.mods.gd656conquest.server.data.equipment.EquipmentDataModel;
import org.mods.gd656conquest.server.loadout.domain.PlayerClassType;
import org.mods.gd656conquest.server.room.model.RoomCommonConfig;
import org.mods.gd656conquest.server.room.model.RoomConquestConfig;
import org.mods.gd656conquest.server.room.model.RoomDefinition;
import org.mods.gd656conquest.server.room.model.RoomGameplayId;
import org.mods.gd656conquest.server.room.model.RoomLifecycleState;
import org.mods.gd656conquest.server.room.runtime.RoomFixedLoadoutRules;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GD656Mods: 房间配置项 {@code commonConfig.ignoreClassLimitOnRestriction} 的语义锁定。
 *
 * <p>背景: 历史上"某槽位一旦配置了限定列表, 该槽位就无视兵种限制(全兵种可用, 包括跨兵种道具)"。
 * 该行为被保留为默认值, 由这个配置项控制。这里锁定两点:
 * <ol>
 *     <li>未配置时(老房间配置反序列化为 null)必须回落到 true —— 否则升级会静默改变对局行为;</li>
 *     <li>显式关掉后, 限定分支的兵种判定必须真正按 availableClasses 过滤。</li>
 * </ol>
 */
class RoomIgnoreClassLimitConfigTest {

    /** 只有一个兵种(数字 1)可用, 用于验证过滤是否真的生效。 */
    private static final int SINGLE_CLASS_DIGIT = 1;

    @Test
    void 默认配置回落为true() {
        assertTrue(RoomCommonConfig.defaults().ignoresClassLimitOnRestriction());
        // 房间为空时同样按"保持历史行为"处理
        assertTrue(RoomFixedLoadoutRules.ignoresClassLimitOnRestriction(null));
    }

    @Test
    void 未配置时回落为true() {
        // 模拟老房间配置: 该字段缺失 -> null -> 必须回落成 true, 而不是 false
        RoomDefinition room = roomWithValue(null);
        assertTrue(RoomFixedLoadoutRules.ignoresClassLimitOnRestriction(room));
    }

    @Test
    void 默认时忽略兵种限制() {
        RoomDefinition room = roomWithValue(Boolean.TRUE);
        EquipmentDataModel.EquipmentEntry entry = singleClassEntry();
        // 默认行为: 限定槽位全兵种可用(含非该兵种的兵种)
        assertTrue(RoomFixedLoadoutRules.allowsEntryForClass(room, entry, classWithDigit(SINGLE_CLASS_DIGIT)));
        assertTrue(RoomFixedLoadoutRules.allowsEntryForClass(room, entry, classWithDigit(2)));
    }

    @Test
    void 关闭后按兵种过滤() {
        RoomDefinition room = roomWithValue(Boolean.FALSE);
        assertFalse(RoomFixedLoadoutRules.ignoresClassLimitOnRestriction(room));

        EquipmentDataModel.EquipmentEntry entry = singleClassEntry();
        assertTrue(RoomFixedLoadoutRules.allowsEntryForClass(room, entry, classWithDigit(SINGLE_CLASS_DIGIT)));
        assertFalse(RoomFixedLoadoutRules.allowsEntryForClass(room, entry, classWithDigit(2)));
        // 空装备项永远不可用, 避免调用方拿到 null 引用
        assertFalse(RoomFixedLoadoutRules.allowsEntryForClass(room, null, classWithDigit(SINGLE_CLASS_DIGIT)));
    }

    private static RoomDefinition roomWithValue(Boolean value) {
        RoomDefinition base = new RoomDefinition(
            "test_room",
            "测试房间",
            RoomGameplayId.CONQUEST,
            RoomLifecycleState.DISABLED,
            RoomCommonConfig.defaults(),
            RoomConquestConfig.defaults()
        );
        return RoomConfigBindingAccess.write(base, "commonConfig.ignoreClassLimitOnRestriction", value);
    }

    private static EquipmentDataModel.EquipmentEntry singleClassEntry() {
        EquipmentDataModel.EquipmentEntry entry = new EquipmentDataModel.EquipmentEntry();
        entry.setId("test_equipment");
        entry.setSlot(0);
        entry.setAvailableClasses(SINGLE_CLASS_DIGIT);
        return entry;
    }

    private static PlayerClassType classWithDigit(int digit) {
        for (PlayerClassType type : PlayerClassType.values()) {
            if (type.getDigit() == digit) {
                return type;
            }
        }
        throw new IllegalStateException("找不到数字为 " + digit + " 的兵种");
    }
}
