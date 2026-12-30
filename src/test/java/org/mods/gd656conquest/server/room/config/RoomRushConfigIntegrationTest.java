package org.mods.gd656conquest.server.room.config;

import org.junit.jupiter.api.Test;
import org.mods.gd656conquest.server.room.model.RoomDefinition;
import org.mods.gd656conquest.server.room.model.RoomGameplayId;
import org.mods.gd656conquest.server.room.model.RoomLifecycleState;
import org.mods.gd656conquest.server.room.model.RoomPosition;
import org.mods.gd656conquest.server.room.model.RoomViewPosition;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoomRushConfigIntegrationTest {
    @Test
    void rushLegacyCommandIdsResolveAndApplyAcrossRegistryAndEditors() {
        RoomDefinition base = new RoomDefinition("room_01", RoomGameplayId.RUSH, RoomLifecycleState.IDLE);
        List<String> legacyIds = RoomConfigDescriptorRegistry.legacyRushCommandIds();

        assertFalse(legacyIds.isEmpty(), "rush 遗留指令 ID 列表不应为空");

        for (String legacyId : legacyIds) {
            RoomConfigDescriptor descriptor = RoomConfigDescriptorRegistry.find(legacyId).orElse(null);
            assertNotNull(descriptor, "未解析 rush 配置项: " + legacyId);

            if (descriptor.supportsGroupOperations()) {
                String sample = sampleGroupValue(descriptor);
                RoomDefinition added = RoomDefinitionGroupConfigEditor.add(base, legacyId, sample, null);
                List<String> listed = RoomDefinitionGroupConfigEditor.list(added, legacyId);
                assertFalse(listed.isEmpty(), "组配置写入后仍为空: " + legacyId);

                RoomDefinition removed = RoomDefinitionGroupConfigEditor.delete(added, legacyId, sample, null);
                assertTrue(RoomDefinitionGroupConfigEditor.list(removed, legacyId).isEmpty(), "组配置删除后仍残留: " + legacyId);
                continue;
            }

            String sample = sampleScalarValue(descriptor);
            RoomDefinition updated;
            try {
                updated = RoomDefinitionScalarConfigEditor.apply(base, descriptor, sample, null);
            } catch (Exception exception) {
                throw new IllegalArgumentException("标量配置写入失败: " + legacyId + " -> " + descriptor.newPath(), exception);
            }
            Object actual = RoomConfigBindingAccess.resolve(updated, descriptor.newPath());
            assertScalarWritten(descriptor, actual, legacyId);
        }
    }

    private static void assertScalarWritten(RoomConfigDescriptor descriptor, Object actual, String legacyId) {
        switch (descriptor.valueType()) {
            case NUMBER -> assertInstanceOf(Number.class, actual, "数字配置未写入: " + legacyId);
            case BOOLEAN -> assertInstanceOf(Boolean.class, actual, "布尔配置未写入: " + legacyId);
            case STRING -> assertNotNull(actual, "字符串配置未写入: " + legacyId);
            case POSITION -> assertInstanceOf(RoomPosition.class, actual, "坐标配置未写入: " + legacyId);
            case VIEW_POSITION -> assertInstanceOf(RoomViewPosition.class, actual, "朝向坐标配置未写入: " + legacyId);
            case POSITION_GROUP, DATA_GROUP -> throw new IllegalStateException("组配置不应走标量断言: " + legacyId);
        }
    }

    private static String sampleScalarValue(RoomConfigDescriptor descriptor) {
        if (descriptor.valueType() == RoomConfigValueType.POSITION) {
            return "1,2,3";
        }
        if (descriptor.valueType() == RoomConfigValueType.VIEW_POSITION) {
            return "1,2,3,90,15";
        }
        if (!descriptor.suggestionValues().isEmpty()) {
            return descriptor.suggestionValues().get(0);
        }
        return switch (descriptor.valueType()) {
            case NUMBER -> "3";
            case BOOLEAN -> "true";
            case STRING -> "rush-test";
            case POSITION -> "1,2,3";
            case VIEW_POSITION -> "1,2,3,90,15";
            case POSITION_GROUP, DATA_GROUP -> throw new IllegalStateException("组配置不应走标量写入: " + descriptor.configId());
        };
    }

    private static String sampleGroupValue(RoomConfigDescriptor descriptor) {
        if (descriptor.valueType() == RoomConfigValueType.DATA_GROUP) {
            return "1,2,3";
        }
        String configId = descriptor.configId().toLowerCase(Locale.ROOT);
        if (configId.contains("boundary")) {
            return "1,2";
        }
        return "1,2,3";
    }
}
