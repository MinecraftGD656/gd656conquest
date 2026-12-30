package org.mods.gd656conquest.server.room.config;

import org.junit.jupiter.api.Test;
import org.mods.gd656conquest.server.room.model.RoomDefinition;
import org.mods.gd656conquest.server.room.model.RoomGameplayId;
import org.mods.gd656conquest.server.room.model.RoomLifecycleState;
import org.mods.gd656conquest.server.room.model.RoomPosition;
import org.mods.gd656conquest.server.room.model.RoomSpawnGroupConfig;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GD656Mods: 位置 y 精度规则的回归。
 *
 * <p>锁定两条口径: 边界类向下取整为整数; 出生点类保留 1 位小数(贴合半砖/地毯高度)。
 */
class RoomPositionPrecisionTest {
    @Test
    void boundaryYTakesFloor() {
        assertEquals(63.0D, RoomPositionPrecision.boundaryY(63.4375D));
        assertEquals(64.0D, RoomPositionPrecision.boundaryY(64.0D), "已经是整数时不应变化");
        assertEquals(63.0D, RoomPositionPrecision.boundaryY(63.999D));
        assertEquals(-64.0D, RoomPositionPrecision.boundaryY(-63.4D), "负坐标向下取整");
    }

    @Test
    void spawnYKeepsOneDecimal() {
        assertEquals(63.4D, RoomPositionPrecision.spawnY(63.4375D));
        assertEquals(63.5D, RoomPositionPrecision.spawnY(63.46D));
        assertEquals(64.0D, RoomPositionPrecision.spawnY(64.0D), "整数出生点不受影响");
        assertEquals(63.4D, RoomPositionPrecision.spawnY(63.4D));
    }

    @Test
    void keyDetectionMatchesBoundaryAndSpawnConfigs() {
        assertTrue(RoomPositionPrecision.isBoundaryKey("conquestConfig.sharedBoundary|campABoundary"));
        assertTrue(RoomPositionPrecision.isBoundaryKey("breakthroughConfig.stageBoundaryA"));
        assertFalse(RoomPositionPrecision.isBoundaryKey("conquestConfig.captureConfig.points[A].innerSpawnGroup"));

        assertTrue(RoomPositionPrecision.isSpawnKey("conquestConfig.captureConfig.points[A].innerSpawnGroup"));
        assertTrue(RoomPositionPrecision.isSpawnKey("commonConfig.queueSpawn"));
        assertFalse(RoomPositionPrecision.isSpawnKey("conquestConfig.sharedBoundary"));
    }

    @Test
    void boundaryValueIsFlooredAndSpawnValueKeepsOneDecimal() {
        RoomPosition raw = new RoomPosition(10, 63.4375D, 20);
        String boundaryKey = "conquestConfig.sharedBoundary|sharedBoundary";
        String spawnKey = "conquestConfig.captureConfig.points[A].innerSpawnGroup|innerSpawnGroup";

        assertEquals(new RoomPosition(10, 63.0D, 20), RoomPositionPrecision.normalizeValue(raw, boundaryKey));
        assertEquals(new RoomPosition(10, 63.4D, 20), RoomPositionPrecision.normalizeValue(raw, spawnKey));
        assertSame(raw, RoomPositionPrecision.normalizeValue(raw, "conquestConfig.deployViewPosition"),
            "既非边界也非出生点的位置项必须原样保留");
    }

    @Test
    void positionListAndSpawnGroupAreNormalized() {
        List<RoomPosition> polygon = List.of(
            new RoomPosition(1, 63.9D, 1),
            new RoomPosition(2, 63.1D, 2)
        );
        Object normalized = RoomPositionPrecision.normalizeValue(polygon, "breakthroughConfig.stageBoundaryA|stageBoundaryA");

        assertEquals(List.of(
            new RoomPosition(1, 63.0D, 1),
            new RoomPosition(2, 63.0D, 2)
        ), normalized);

        RoomSpawnGroupConfig group = new RoomSpawnGroupConfig(true, List.of(new RoomPosition(5, 70.46D, 5)));
        Object normalizedGroup = RoomPositionPrecision.normalizeValue(group, "commonConfig.campASpawnGroup|campASpawnGroup");

        assertEquals(new RoomSpawnGroupConfig(true, List.of(new RoomPosition(5, 70.5D, 5))), normalizedGroup);
    }

    @Test
    void alreadyNormalizedValuesAreReturnedUnchanged() {
        RoomPosition boundary = new RoomPosition(1, 64.0D, 1);
        assertSame(boundary, RoomPositionPrecision.normalizeValue(boundary, "sharedBoundary"), "已取整的边界不应产生新对象");

        RoomPosition spawn = new RoomPosition(1, 64.4D, 1);
        assertSame(spawn, RoomPositionPrecision.normalizeValue(spawn, "campASpawnGroup"), "已 1 位小数的出生点不应产生新对象");
    }

    /**
     * GD656Mods: 端到端校验 —— 归一化必须真的作用在"房间配置路径"上
     * (descriptor 遍历 -> RoomConfigValueResolver 解析 -> RoomConfigBindingAccess 反射写回)。
     */
    @Test
    void normalizeRewritesRealRoomConfigPaths() {
        RoomDefinition room = new RoomDefinition("room_01", RoomGameplayId.CONQUEST, RoomLifecycleState.IDLE);
        room = RoomConfigBindingAccess.write(
            room,
            "conquestConfig.sharedBoundary",
            List.of(new RoomPosition(1, 63.4375D, 2), new RoomPosition(3, 64.9375D, 4))
        );
        room = RoomConfigBindingAccess.write(room, "commonConfig.queueSpawn", new RoomPosition(5, 70.46D, 6));

        RoomDefinition normalized = RoomPositionPrecision.normalize(room);

        assertEquals(
            List.of(new RoomPosition(1, 63.0D, 2), new RoomPosition(3, 64.0D, 4)),
            normalized.conquestConfig().sharedBoundary(),
            "边界组必须整体向下取整"
        );
        assertEquals(
            new RoomPosition(5, 70.5D, 6),
            normalized.commonConfig().queueSpawn(),
            "出生点必须保留 1 位小数"
        );
    }

    /** GD656Mods: 据点"外出生组"按阵营存成 Map, 归一化必须递归到每个阵营。 */
    @Test
    void mapShapedSpawnGroupsAreNormalized() {
        Map<String, RoomSpawnGroupConfig> byTeam = new LinkedHashMap<>();
        byTeam.put("CAMP_A", new RoomSpawnGroupConfig(true, List.of(new RoomPosition(1, 63.4375D, 1))));
        byTeam.put("CAMP_B", new RoomSpawnGroupConfig(true, List.of(new RoomPosition(2, 64.9375D, 2))));

        Object normalized = RoomPositionPrecision.normalizeValue(byTeam, "captureConfig.points[A].outerSpawnGroup|outerSpawnGroup");

        assertEquals(
            new RoomSpawnGroupConfig(true, List.of(new RoomPosition(1, 63.4D, 1))),
            ((Map<?, ?>) normalized).get("CAMP_A")
        );
        assertEquals(
            new RoomSpawnGroupConfig(true, List.of(new RoomPosition(2, 64.9D, 2))),
            ((Map<?, ?>) normalized).get("CAMP_B")
        );
    }
}
