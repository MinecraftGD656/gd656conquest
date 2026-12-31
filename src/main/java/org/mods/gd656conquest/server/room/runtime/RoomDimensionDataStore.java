package org.mods.gd656conquest.server.room.runtime;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * GD656Mods: 房间维度数据的受管目录读写。
 *
 * <p>只处理 {@link #MANAGED_DIRECTORIES} 中列出的顶层目录；维度数据根/模板根下的其他文件和
 * 目录可以存在，但模组不会复制、删除、移动或覆盖它们。后续要调整受管范围时只改该列表即可。
 */
public final class RoomDimensionDataStore {
    /**
     * GD656Mods: 受管控的维度数据目录（只处理数据根下的顶层目录）。
     * 这是受管范围的唯一来源，修改这里即可扩展/收缩保存与重置范围。
     */
    public static final List<String> MANAGED_DIRECTORIES = List.of("region", "poi", "entities");

    private static final String STAGING_MARKER = "__gd656_staging";
    private static final String BACKUP_MARKER = "__gd656_backup";

    private RoomDimensionDataStore() {
    }

    /**
     * GD656Mods: 用 sourceRoot 下的受管目录替换 targetRoot 下的同名受管目录。
     * 其他文件/目录不参与；sourceRoot 缺少某个受管目录时，targetRoot 的对应目录也会被移除。
     */
    public static void replaceManagedDirectories(Path sourceRoot, Path targetRoot) {
        Objects.requireNonNull(sourceRoot, "sourceRoot");
        Objects.requireNonNull(targetRoot, "targetRoot");
        Path source = sourceRoot.toAbsolutePath().normalize();
        Path target = targetRoot.toAbsolutePath().normalize();
        if (source.equals(target)) {
            throw new IllegalArgumentException("源目录与目标目录不能相同: " + source);
        }
        if (target.startsWith(source) || source.startsWith(target)) {
            throw new IllegalArgumentException("源目录与目标目录不能互相包含: " + source + " / " + target);
        }
        if (!Files.isDirectory(source)) {
            throw new IllegalStateException("源目录不存在或不是目录: " + source);
        }
        try {
            Files.createDirectories(target);
        } catch (IOException exception) {
            throw new IllegalStateException("创建目标目录失败: " + target, exception);
        }
        Path parent = target.getParent();
        if (parent == null) {
            throw new IllegalStateException("目标目录没有父目录: " + target);
        }
        String baseName = target.getFileName() == null ? "dimension" : target.getFileName().toString();
        Path staging = null;
        Path backup = null;
        List<String> movedToBackup = new ArrayList<>();
        List<String> movedIntoPlace = new ArrayList<>();
        try {
            staging = Files.createTempDirectory(parent, baseName + STAGING_MARKER + "_");
            for (String name : MANAGED_DIRECTORIES) {
                Path sourceEntry = source.resolve(name);
                if (Files.exists(sourceEntry)) {
                    copyEntry(sourceEntry, staging.resolve(name));
                }
            }
            backup = Files.createTempDirectory(parent, baseName + BACKUP_MARKER + "_");
            for (String name : MANAGED_DIRECTORIES) {
                Path targetEntry = target.resolve(name);
                if (Files.exists(targetEntry)) {
                    moveEntry(targetEntry, backup.resolve(name));
                    movedToBackup.add(name);
                }
            }
            for (String name : MANAGED_DIRECTORIES) {
                Path stagedEntry = staging.resolve(name);
                if (Files.exists(stagedEntry)) {
                    moveEntry(stagedEntry, target.resolve(name));
                    movedIntoPlace.add(name);
                }
            }
        } catch (IOException exception) {
            throw rollbackAndMerge(target, backup, staging, movedToBackup, movedIntoPlace, exception);
        } catch (RuntimeException exception) {
            throw rollbackAndMerge(target, backup, staging, movedToBackup, movedIntoPlace, exception);
        }
        deleteTreeQuietly(staging);
        deleteTreeQuietly(backup);
    }

    /**
     * GD656Mods: 清空 targetRoot 下的受管目录，其他文件/目录保持不变。
     */
    public static void clearManagedDirectories(Path targetRoot) {
        Objects.requireNonNull(targetRoot, "targetRoot");
        Path target = targetRoot.toAbsolutePath().normalize();
        try {
            Files.createDirectories(target);
        } catch (IOException exception) {
            throw new IllegalStateException("创建目标目录失败: " + target, exception);
        }
        for (String name : MANAGED_DIRECTORIES) {
            Path targetEntry = target.resolve(name);
            try {
                deleteTreeIfExists(targetEntry);
            } catch (RuntimeException exception) {
                throw new IllegalStateException("清空受管维度目录失败: " + targetEntry, exception);
            }
        }
    }

    /** GD656Mods: 判断目录下是否包含可用的 region/*.mca 区块数据。 */
    public static boolean hasRegionChunkData(Path root) {
        if (root == null || !Files.isDirectory(root)) {
            return false;
        }
        Path regionDir = root.resolve("region");
        if (!Files.isDirectory(regionDir)) {
            return false;
        }
        try (Stream<Path> stream = Files.list(regionDir)) {
            return stream.anyMatch(path -> {
                String name = path.getFileName() == null ? "" : path.getFileName().toString().toLowerCase(Locale.ROOT);
                return Files.isRegularFile(path) && name.endsWith(".mca");
            });
        } catch (IOException exception) {
            return false;
        }
    }

    /**
     * GD656Mods: 在模板目录内定位维度数据根（包含 region/*.mca 的目录）。
     * 支持模板根、dimensions/&lt;命名空间&gt;/&lt;路径&gt;、以及子目录内的维度数据根；
     * 会忽略本类创建的 staging/backup 临时目录。
     */
    public static Optional<Path> findTemplateDataRoot(Path templatePath, String namespace, String dimensionPath) {
        if (templatePath == null || !Files.isDirectory(templatePath)) {
            return Optional.empty();
        }
        if (hasRegionChunkData(templatePath)) {
            return Optional.of(templatePath);
        }
        Path nestedDimensionPath = resolveNestedDimensionPath(templatePath, namespace, dimensionPath);
        if (nestedDimensionPath != null && hasRegionChunkData(nestedDimensionPath)) {
            return Optional.of(nestedDimensionPath);
        }
        try (Stream<Path> children = Files.list(templatePath)) {
            List<Path> directories = children
                .filter(Files::isDirectory)
                .filter(path -> !isInternalTempDirectory(path))
                .toList();
            for (Path child : directories) {
                if (hasRegionChunkData(child)) {
                    return Optional.of(child);
                }
                Path childNestedDimensionPath = resolveNestedDimensionPath(child, namespace, dimensionPath);
                if (childNestedDimensionPath != null && hasRegionChunkData(childNestedDimensionPath)) {
                    return Optional.of(childNestedDimensionPath);
                }
            }
        } catch (IOException ignored) {
        }
        return Optional.empty();
    }

    /** GD656Mods: 判断目录名是否为内部临时 staging/backup 目录。 */
    public static boolean isInternalTempDirectoryName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        return name.contains(STAGING_MARKER) || name.contains(BACKUP_MARKER);
    }

    private static Path resolveNestedDimensionPath(Path root, String namespace, String dimensionPath) {
        if (root == null || namespace == null || namespace.isBlank() || dimensionPath == null || dimensionPath.isBlank()) {
            return null;
        }
        return root.resolve("dimensions").resolve(namespace).resolve(dimensionPath);
    }

    private static boolean isInternalTempDirectory(Path path) {
        return path != null
            && isInternalTempDirectoryName(path.getFileName() == null ? "" : path.getFileName().toString());
    }

    private static RuntimeException rollbackAndMerge(
        Path target,
        Path backup,
        Path staging,
        List<String> movedToBackup,
        List<String> movedIntoPlace,
        Exception original
    ) {
        RuntimeException rollbackFailure = null;
        for (int index = movedIntoPlace.size() - 1; index >= 0; index--) {
            Path targetEntry = target.resolve(movedIntoPlace.get(index));
            try {
                deleteTreeIfExists(targetEntry);
            } catch (RuntimeException exception) {
                rollbackFailure = appendFailure(rollbackFailure, exception);
            }
        }
        if (backup != null) {
            for (int index = movedToBackup.size() - 1; index >= 0; index--) {
                String name = movedToBackup.get(index);
                Path backupEntry = backup.resolve(name);
                if (!Files.exists(backupEntry)) {
                    continue;
                }
                try {
                    moveEntry(backupEntry, target.resolve(name));
                } catch (IOException | RuntimeException exception) {
                    rollbackFailure = appendFailure(
                        rollbackFailure,
                        new IllegalStateException("回滚时无法恢复受管目录: " + name, exception)
                    );
                }
            }
        }
        deleteTreeQuietly(staging);
        if (rollbackFailure == null) {
            deleteTreeQuietly(backup);
            return original instanceof RuntimeException runtimeException
                ? runtimeException
                : new IllegalStateException("受管维度目录替换失败: " + target, original);
        }
        IllegalStateException combined = new IllegalStateException(
            "受管维度目录替换失败且回滚失败（原备份保留在 " + backup + "）: " + target,
            original
        );
        combined.addSuppressed(rollbackFailure);
        return combined;
    }

    private static RuntimeException appendFailure(RuntimeException current, RuntimeException failure) {
        if (current == null) {
            return failure;
        }
        current.addSuppressed(failure);
        return current;
    }

    private static void copyEntry(Path source, Path target) throws IOException {
        if (Files.isDirectory(source)) {
            Files.createDirectories(target);
            try (Stream<Path> stream = Files.walk(source)) {
                for (Path path : stream.toList()) {
                    Path destination = target.resolve(source.relativize(path).toString());
                    if (Files.isDirectory(path)) {
                        Files.createDirectories(destination);
                    } else {
                        Path parent = destination.getParent();
                        if (parent != null) {
                            Files.createDirectories(parent);
                        }
                        Files.copy(path, destination, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
            return;
        }
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void moveEntry(Path source, Path target) throws IOException {
        if (Files.exists(target)) {
            throw new IllegalStateException("目标已存在，无法移动: " + target);
        }
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.move(source, target);
    }

    private static void deleteTreeIfExists(Path root) {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try {
            List<Path> allPaths;
            try (Stream<Path> stream = Files.walk(root)) {
                allPaths = stream.sorted(Comparator.reverseOrder()).toList();
            }
            for (Path path : allPaths) {
                Files.deleteIfExists(path);
            }
        } catch (IOException exception) {
            throw new IllegalStateException("删除目录失败: " + root, exception);
        }
    }

    private static void deleteTreeQuietly(Path root) {
        try {
            deleteTreeIfExists(root);
        } catch (RuntimeException ignored) {
        }
    }
}
