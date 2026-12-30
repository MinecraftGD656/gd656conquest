package org.mods.gd656conquest.server.room.config;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.mods.gd656conquest.server.room.model.RoomCommonConfig;
import org.mods.gd656conquest.server.room.model.RoomConquestConfig;
import org.mods.gd656conquest.server.room.model.RoomDefinition;
import org.mods.gd656conquest.server.room.model.RoomGameplayId;
import org.mods.gd656conquest.server.room.model.RoomLifecycleState;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GD656Mods: 房间配置项 {@code commonConfig.settlementScoreMultiplier} 的语义锁定。
 *
 * <p>结算时该倍率会在服务器活动倍率基础上再乘一次; 为 1.0 时保持原有结算且不显示附加文案。
 * 这里锁住:
 * <ol>
 *     <li>默认值为 1.0 —— 即无附加;</li>
 *     <li>老房间配置缺字段时 Gson 填 0.0, 必须归一为 1.0, 不能变成"无加分";</li>
 *     <li>命令解析支持小数, 且 del 能回默认值。</li>
 * </ol>
 */
class RoomSettlementScoreMultiplierConfigTest {
    private final Gson gson = new Gson();

    @Test
    void 默认值为1表示无附加() {
        assertEquals(1.0D, RoomCommonConfig.defaults().settlementScoreMultiplier(), 0.0D);
    }

    @Test
    void 描述符注册为common数字类型() {
        var descriptor = RoomConfigDescriptorRegistry.find("settlementScoreMultiplier").orElseThrow();
        assertEquals(RoomConfigScope.COMMON, descriptor.scope());
        assertEquals(RoomConfigCategory.RESULT, descriptor.category());
        assertEquals(RoomConfigValueType.NUMBER, descriptor.valueType());
        assertEquals("对局结算加分倍率", descriptor.displayName());
        assertEquals("commonConfig.settlementScoreMultiplier", descriptor.newPath());
        assertTrue(descriptor.enabled());
        assertTrue(descriptor.suggestionValues().isEmpty());
    }

    @Test
    void 老房间缺字段时回落到1() {
        JsonObject old = gson.toJsonTree(RoomCommonConfig.defaults()).getAsJsonObject();
        old.remove("settlementScoreMultiplier");
        RoomCommonConfig config = gson.fromJson(old, RoomCommonConfig.class);
        assertEquals(1.0D, config.settlementScoreMultiplier(), 0.0D);
    }

    @Test
    void 非正或非有限值归一为1() {
        RoomDefinition room = baseRoom();
        assertEquals(1.0D, RoomConfigBindingAccess.write(room, "commonConfig.settlementScoreMultiplier", 0.0D)
            .commonConfig().settlementScoreMultiplier(), 0.0D);
        assertEquals(1.0D, RoomConfigBindingAccess.write(room, "commonConfig.settlementScoreMultiplier", -2.0D)
            .commonConfig().settlementScoreMultiplier(), 0.0D);
        assertEquals(1.0D, RoomConfigBindingAccess.write(room, "commonConfig.settlementScoreMultiplier", Double.NaN)
            .commonConfig().settlementScoreMultiplier(), 0.0D);
    }

    @Test
    void 命令解析支持小数并可del回默认() {
        RoomDefinition room = baseRoom();
        var descriptor = RoomConfigDescriptorRegistry.find("settlementScoreMultiplier").orElseThrow();
        RoomDefinition updated = RoomDefinitionScalarConfigEditor.apply(room, descriptor, "1.5", null);
        assertEquals(1.5D, updated.commonConfig().settlementScoreMultiplier(), 0.0D);

        RoomDefinition reset = RoomDefinitionScalarConfigEditor.apply(updated, descriptor, "del", null);
        assertEquals(1.0D, reset.commonConfig().settlementScoreMultiplier(), 0.0D);

        RoomDefinition current = updated;
        assertThrows(IllegalArgumentException.class,
            () -> RoomDefinitionScalarConfigEditor.apply(current, descriptor, "0", null));
        assertThrows(IllegalArgumentException.class,
            () -> RoomDefinitionScalarConfigEditor.apply(current, descriptor, "-1", null));
        assertThrows(IllegalArgumentException.class,
            () -> RoomDefinitionScalarConfigEditor.apply(current, descriptor, "abc", null));
    }

    private static RoomDefinition baseRoom() {
        return new RoomDefinition(
            "test_room",
            "测试房间",
            RoomGameplayId.CONQUEST,
            RoomLifecycleState.DISABLED,
            RoomCommonConfig.defaults(),
            RoomConquestConfig.defaults()
        );
    }
}
