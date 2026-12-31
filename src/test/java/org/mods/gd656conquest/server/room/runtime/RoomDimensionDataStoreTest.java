package org.mods.gd656conquest.server.room.runtime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GD656Mods: 维度受管目录读写的语义锁定。
 *
 * <p>只允许操作 {@code region/poi/entities}; 维度数据根/模板根下的其他文件必须原样保留。
 */
class RoomDimensionDataStoreTest {
    @TempDir
    Path tempDir;

    @Test
    void 受管目录清单为region_poi_entities() {
        assertEquals(List.of("region", "poi", "entities"), RoomDimensionDataStore.MANAGED_DIRECTORIES);
    }

    @Test
    void 替换只处理受管目录并保留其他文件() throws IOException {
        Path source = tempDir.resolve("source");
        Path target = tempDir.resolve("target");
        write(source.resolve("region/a.mca"), "new-region");
        write(source.resolve("poi/p.dat"), "new-poi");
        write(source.resolve("entities/e.dat"), "new-entities");
        write(source.resolve("source-only.txt"), "source-extra");
        write(source.resolve("data/source.dat"), "source-data");
        write(target.resolve("region/old.mca"), "old-region");
        write(target.resolve("poi/old.poi"), "old-poi");
        write(target.resolve("entities/old.dat"), "old-entities");
        write(target.resolve("level.dat"), "level");
        write(target.resolve("data/target.dat"), "target-data");
        write(target.resolve("custom.txt"), "custom");

        RoomDimensionDataStore.replaceManagedDirectories(source, target);

        assertEquals("new-region", Files.readString(target.resolve("region/a.mca")));
        assertFalse(Files.exists(target.resolve("region/old.mca")));
        assertEquals("new-poi", Files.readString(target.resolve("poi/p.dat")));
        assertFalse(Files.exists(target.resolve("poi/old.poi")));
        assertEquals("new-entities", Files.readString(target.resolve("entities/e.dat")));
        assertFalse(Files.exists(target.resolve("entities/old.dat")));
        assertEquals("level", Files.readString(target.resolve("level.dat")));
        assertEquals("target-data", Files.readString(target.resolve("data/target.dat")));
        assertEquals("custom", Files.readString(target.resolve("custom.txt")));
        assertFalse(Files.exists(target.resolve("source-only.txt")));
        assertFalse(Files.exists(target.resolve("data/source.dat")));
        assertNoTemporaryDirectories(tempDir);
    }

    @Test
    void 模板缺少受管目录时目标对应目录被清空() throws IOException {
        Path source = tempDir.resolve("template");
        Path target = tempDir.resolve("dimension");
        write(source.resolve("region/r.mca"), "region");
        write(target.resolve("region/old.mca"), "old-region");
        write(target.resolve("poi/old.poi"), "old-poi");
        write(target.resolve("entities/old.dat"), "old-entities");
        write(target.resolve("level.dat"), "level");

        RoomDimensionDataStore.replaceManagedDirectories(source, target);

        assertEquals("region", Files.readString(target.resolve("region/r.mca")));
        assertFalse(Files.exists(target.resolve("poi")));
        assertFalse(Files.exists(target.resolve("entities")));
        assertEquals("level", Files.readString(target.resolve("level.dat")));
        assertNoTemporaryDirectories(tempDir);
    }

    @Test
    void 清空只删除受管目录() throws IOException {
        Path target = tempDir.resolve("dimension");
        write(target.resolve("region/r.mca"), "region");
        write(target.resolve("poi/p.dat"), "poi");
        write(target.resolve("entities/e.dat"), "entities");
        write(target.resolve("level.dat"), "level");
        write(target.resolve("data/keep.dat"), "keep");

        RoomDimensionDataStore.clearManagedDirectories(target);

        assertFalse(Files.exists(target.resolve("region")));
        assertFalse(Files.exists(target.resolve("poi")));
        assertFalse(Files.exists(target.resolve("entities")));
        assertEquals("level", Files.readString(target.resolve("level.dat")));
        assertEquals("keep", Files.readString(target.resolve("data/keep.dat")));
    }

    @Test
    void region区块数据检测() throws IOException {
        Path root = tempDir.resolve("dimension");
        assertFalse(RoomDimensionDataStore.hasRegionChunkData(root));
        Files.createDirectories(root.resolve("region"));
        assertFalse(RoomDimensionDataStore.hasRegionChunkData(root));
        write(root.resolve("region/r.0.0.mca"), "chunk");
        assertTrue(RoomDimensionDataStore.hasRegionChunkData(root));
    }

    @Test
    void 模板数据根支持根目录嵌套布局和子目录并忽略临时目录() throws IOException {
        Path rootTemplate = tempDir.resolve("root-template");
        write(rootTemplate.resolve("region/r.mca"), "chunk");
        assertEquals(rootTemplate, RoomDimensionDataStore.findTemplateDataRoot(
            rootTemplate, "gd656conquest", "room_01").orElseThrow());

        Path nestedTemplate = tempDir.resolve("nested-template");
        Path nestedRoot = nestedTemplate.resolve("dimensions/gd656conquest/room_01");
        write(nestedRoot.resolve("region/r.mca"), "chunk");
        assertEquals(nestedRoot, RoomDimensionDataStore.findTemplateDataRoot(
            nestedTemplate, "gd656conquest", "room_01").orElseThrow());

        Path childTemplate = tempDir.resolve("child-template");
        Path childRoot = childTemplate.resolve("world");
        write(childRoot.resolve("region/r.mca"), "chunk");
        assertEquals(childRoot, RoomDimensionDataStore.findTemplateDataRoot(
            childTemplate, "gd656conquest", "room_01").orElseThrow());

        Path stagingOnlyTemplate = tempDir.resolve("staging-only-template");
        write(stagingOnlyTemplate.resolve("foo__gd656_staging_1/region/r.mca"), "chunk");
        assertTrue(RoomDimensionDataStore.findTemplateDataRoot(
            stagingOnlyTemplate, "gd656conquest", "room_01").isEmpty());
    }

    @Test
    void 源目录不存在时不修改目标() throws IOException {
        Path target = tempDir.resolve("target");
        write(target.resolve("region/r.mca"), "old");
        write(target.resolve("level.dat"), "level");

        assertThrows(IllegalStateException.class, () ->
            RoomDimensionDataStore.replaceManagedDirectories(tempDir.resolve("missing"), target));

        assertEquals("old", Files.readString(target.resolve("region/r.mca")));
        assertEquals("level", Files.readString(target.resolve("level.dat")));
        assertNoTemporaryDirectories(tempDir);
    }

    private static void write(Path path, String content) throws IOException {
        Path parent = path.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(path, content);
    }

    private static void assertNoTemporaryDirectories(Path root) throws IOException {
        try (var stream = Files.list(root)) {
            List<String> names = stream
                .filter(Files::isDirectory)
                .map(path -> path.getFileName().toString())
                .toList();
            assertTrue(
                names.stream().noneMatch(RoomDimensionDataStore::isInternalTempDirectoryName),
                "临时目录未清理: " + names
            );
        }
    }
}
