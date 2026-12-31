package org.mods.gd656conquest.server.room.runtime;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import org.mods.gd656conquest.server.room.entry.RoomCoreRuntimeManager;
import org.mods.gd656conquest.server.room.model.RoomDefinition;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

public final class RoomDimensionResetService {
    private final MinecraftServer server;

    public RoomDimensionResetService(MinecraftServer server) {
        this.server = Objects.requireNonNull(server, "server");
    }

    public Path saveCurrentDimensionAsTemplate(RoomDefinition definition, Path templatePath) {
        Objects.requireNonNull(definition, "definition");
        Objects.requireNonNull(templatePath, "templatePath");
        ResourceKey<Level> dimensionKey = requireDimensionKey(definition);
        Path savePath = resolveDimensionSavePath(dimensionKey);
        if (Files.exists(templatePath) && !Files.isDirectory(templatePath)) {
            throw new IllegalStateException("地图模板路径不是目录: " + templatePath);
        }
        Path templateDataRoot = RoomDimensionDataStore.findTemplateDataRoot(
                templatePath,
                dimensionKey.location().getNamespace(),
                dimensionKey.location().getPath()
            )
            .orElse(templatePath);
        // GD656Mods: 先落盘再校验, 避免刚生成的维度因区块尚未写盘而被误判为空
        flushServerData();
        if (!RoomDimensionDataStore.hasRegionChunkData(savePath)) {
            throw new IllegalStateException("当前维度不包含可保存的区块数据（region/*.mca）: " + savePath);
        }
        prepareLevelForReplacement(dimensionKey);
        if (!RoomDimensionControlService.unloadRoomDimension(server, dimensionKey)) {
            throw new IllegalStateException("卸载维度失败: " + dimensionKey.location());
        }
        RuntimeException copyFailure = null;
        try {
            // GD656Mods: 只替换模板中的 region/poi/entities, 模板其余文件保持不变
            RoomDimensionDataStore.replaceManagedDirectories(savePath, templateDataRoot);
        } catch (RuntimeException exception) {
            copyFailure = exception;
        } finally {
            reloadAndVerifyDimension(dimensionKey);
            prepareLevelAfterReplacement(dimensionKey);
        }
        if (copyFailure != null) {
            throw copyFailure;
        }
        return templatePath;
    }

    public Path resetDimensionFromTemplate(RoomDefinition definition, Path templatePath) {
        return resetDimensionFromTemplate(definition, templatePath, true);
    }

    /**
     * GD656Mods: {@code reloadAfter=false} 时只做"卸载维度 + 从模板重建存档", 不重新加载维度 ——
     * 供"活跃上限锁定"使用: 被锁定的房间必须保持维度卸载状态。
     */
    public Path resetDimensionFromTemplate(RoomDefinition definition, Path templatePath, boolean reloadAfter) {
        Objects.requireNonNull(definition, "definition");
        Objects.requireNonNull(templatePath, "templatePath");
        ResourceKey<Level> dimensionKey = requireDimensionKey(definition);
        Path savePath = resolveDimensionSavePath(dimensionKey);
        Path templateDataRoot = resolveTemplateDataRoot(templatePath, dimensionKey.location());
        prepareLevelForReplacement(dimensionKey);
        if (!RoomDimensionControlService.unloadRoomDimension(server, dimensionKey)) {
            throw new IllegalStateException("卸载维度失败: " + dimensionKey.location());
        }
        try {
            // GD656Mods: 只替换维度数据根下的 region/poi/entities, 维度其余文件保持不变
            RoomDimensionDataStore.replaceManagedDirectories(templateDataRoot, savePath);
        } finally {
            if (reloadAfter) {
                reloadAndVerifyDimension(dimensionKey);
                prepareLevelAfterReplacement(dimensionKey);
            }
        }
        return savePath;
    }

    public Path clearDimensionData(RoomDefinition definition) {
        Objects.requireNonNull(definition, "definition");
        ResourceKey<Level> dimensionKey = requireDimensionKey(definition);
        Path savePath = resolveDimensionSavePath(dimensionKey);
        prepareLevelForReplacement(dimensionKey);
        if (!RoomDimensionControlService.unloadRoomDimension(server, dimensionKey)) {
            throw new IllegalStateException("卸载维度失败: " + dimensionKey.location());
        }
        try {
            // GD656Mods: 只清空 region/poi/entities, 维度目录和其他文件保持不变
            RoomDimensionDataStore.clearManagedDirectories(savePath);
        } finally {
            reloadAndVerifyDimension(dimensionKey);
            prepareLevelAfterReplacement(dimensionKey);
        }
        return savePath;
    }

    private ResourceKey<Level> requireDimensionKey(RoomDefinition definition) {
        ResourceKey<Level> dimensionKey = RoomDimensionControlService.resolveRoomDimensionKey(definition);
        if (dimensionKey == null) {
            throw new IllegalStateException("房间维度未配置，无法执行维度重置");
        }
        return dimensionKey;
    }

    private Path resolveDimensionSavePath(ResourceKey<Level> dimensionKey) {
        return server.getWorldPath(LevelResource.ROOT)
            .resolve("dimensions")
            .resolve(dimensionKey.location().getNamespace())
            .resolve(dimensionKey.location().getPath());
    }

    private void prepareLevelForReplacement(ResourceKey<Level> dimensionKey) {
        ServerLevel level = server.getLevel(dimensionKey);
        if (level == null) {
            return;
        }
        evacuatePlayersFromLevel(level);
        flushServerData();
        pumpChunkUnloads(level, 24, false);
        pumpChunkUnloads(level, 12, true);
        flushServerData();
    }

    private void prepareLevelAfterReplacement(ResourceKey<Level> dimensionKey) {
        ServerLevel level = server.getLevel(dimensionKey);
        if (level == null) {
            return;
        }
        flushServerData();
        pumpChunkUnloads(level, 16, true);
        pumpChunkUnloads(level, 8, false);
    }

    private void evacuatePlayersFromLevel(ServerLevel roomLevel) {
        RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
        List<ServerPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers());
        for (ServerPlayer player : players) {
            if (player == null || player.serverLevel() != roomLevel) {
                continue;
            }
            manager.sendPlayerToHub(player);
        }
    }

    private void reloadAndVerifyDimension(ResourceKey<Level> dimensionKey) {
        boolean reloaded = RoomDimensionControlService.reloadRoomDimension(server, dimensionKey);
        if (!reloaded) {
            throw new IllegalStateException("重载维度失败: " + dimensionKey.location());
        }
        if (server.getLevel(dimensionKey) == null) {
            throw new IllegalStateException("重载维度后未找到目标维度: " + dimensionKey.location());
        }
    }

    private void flushServerData() {
        try {
            var saveEverything = MinecraftServer.class.getMethod("saveEverything", boolean.class, boolean.class, boolean.class);
            saveEverything.invoke(server, true, false, true);
            return;
        } catch (Exception ignored) {
        }
        try {
            var saveEverything = MinecraftServer.class.getMethod("saveEverything", boolean.class, boolean.class, boolean.class, boolean.class);
            saveEverything.invoke(server, true, false, true, false);
            return;
        } catch (Exception ignored) {
        }
        try {
            var saveAllChunks = MinecraftServer.class.getMethod("saveAllChunks", boolean.class, boolean.class, boolean.class);
            saveAllChunks.invoke(server, true, false, true);
        } catch (Exception ignored) {
        }
    }

    private void pumpChunkUnloads(ServerLevel level, int cycles, boolean forceProcessAllChunks) {
        Object chunkSource = level.getChunkSource();
        if (chunkSource == null) {
            return;
        }
        BooleanSupplier keepTicking = () -> true;
        for (int i = 0; i < cycles; i++) {
            try {
                var tickMethod = chunkSource.getClass().getMethod("tick", BooleanSupplier.class, boolean.class);
                tickMethod.invoke(chunkSource, keepTicking, forceProcessAllChunks);
            } catch (Exception ignored) {
                break;
            }
        }
    }

    private Path resolveTemplateDataRoot(Path templatePath, ResourceLocation dimensionLocation) {
        if (!Files.exists(templatePath) || !Files.isDirectory(templatePath)) {
            throw new IllegalStateException("地图模板不存在或不是目录: " + templatePath);
        }
        return RoomDimensionDataStore.findTemplateDataRoot(
                templatePath,
                dimensionLocation.getNamespace(),
                dimensionLocation.getPath()
            )
            .orElseThrow(() -> new IllegalStateException("模板目录不包含可用区块数据（region/*.mca）: " + templatePath));
    }
}
