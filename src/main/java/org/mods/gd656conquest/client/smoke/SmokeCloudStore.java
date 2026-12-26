package org.mods.gd656conquest.client.smoke;

import org.mods.gd656conquest.common.smoke.SmokeCloudInstance;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Client copy of server-published smoke clouds, partitioned by dimension.
 */
public final class SmokeCloudStore {
    private static final double INTERPOLATION_TICKS = 2.0D;
    private static final Map<String, Map<UUID, Cloud>> CLOUDS_BY_DIMENSION = new LinkedHashMap<>();

    private static final class Cloud {
        private SmokeCloudInstance target;
        private double x, y, z, changedAt;

        private Cloud(SmokeCloudInstance value, double now) {
            target = value;
            x = value.x();
            y = value.y();
            z = value.z();
            changedAt = now;
        }

        private SmokeCloudInstance at(double now) {
            double t = Math.max(0.0D, Math.min(1.0D, (now - changedAt) / INTERPOLATION_TICKS));
            return new SmokeCloudInstance(target.id(), target.dimensionId(),
                x + (target.x() - x) * t, y + (target.y() - y) * t, z + (target.z() - z) * t,
                target.radiusXZ(), target.radiusY(), target.seed(), target.startTick(), target.endTick());
        }

        private void update(SmokeCloudInstance value, double now) {
            SmokeCloudInstance current = at(now);
            double dx = value.x() - current.x(), dy = value.y() - current.y(), dz = value.z() - current.z();
            boolean teleport = dx * dx + dy * dy + dz * dz > 64.0D;
            x = teleport ? value.x() : current.x();
            y = teleport ? value.y() : current.y();
            z = teleport ? value.z() : current.z();
            target = value;
            changedAt = now;
        }
    }

    private SmokeCloudStore() {
    }

    public static void put(SmokeCloudInstance instance) {
        if (instance == null || instance.dimensionId() == null || instance.dimensionId().isBlank()) {
            return;
        }
        double now = now(instance.dimensionId());
        Map<UUID, Cloud> clouds = CLOUDS_BY_DIMENSION
            .computeIfAbsent(instance.dimensionId(), ignored -> new LinkedHashMap<>());
        Cloud cloud = clouds.get(instance.id());
        if (cloud == null) {
            clouds.put(instance.id(), new Cloud(instance, now));
        } else {
            cloud.update(instance, now);
        }
    }

    public static void remove(UUID id, String dimensionId) {
        Map<UUID, Cloud> clouds = CLOUDS_BY_DIMENSION.get(dimensionId);
        if (clouds == null) {
            return;
        }
        Cloud cloud = clouds.get(id);
        Minecraft minecraft = Minecraft.getInstance();
        if (cloud != null && minecraft.level != null
            && dimensionId.equals(minecraft.level.dimension().location().toString())) {
            SmokeCloudInstance value = cloud.target;
            long stop = Math.min(value.endTick(), minecraft.level.getGameTime());
            cloud.update(new SmokeCloudInstance(value.id(), value.dimensionId(), value.x(), value.y(), value.z(),
                value.radiusXZ(), value.radiusY(), value.seed(), value.startTick(), stop), stop);
        } else {
            clouds.remove(id);
        }
        if (clouds.isEmpty()) {
            CLOUDS_BY_DIMENSION.remove(dimensionId);
        }
    }

    public static List<SmokeCloudInstance> get(String dimensionId, double gameTick) {
        Map<UUID, Cloud> clouds = CLOUDS_BY_DIMENSION.get(dimensionId);
        if (clouds == null || clouds.isEmpty()) {
            return List.of();
        }
        clouds.values().removeIf(cloud -> cloud.target.endTick() != Long.MAX_VALUE
            && gameTick >= cloud.target.endTick() + SmokeCloudRenderer.PARTICLE_LIFETIME_TICKS);
        List<SmokeCloudInstance> result = new ArrayList<>();
        clouds.values().forEach(cloud -> result.add(cloud.at(gameTick)));
        if (clouds.isEmpty()) {
            CLOUDS_BY_DIMENSION.remove(dimensionId);
        }
        return result;
    }

    private static double now(String dimension) {
        var level = Minecraft.getInstance().level;
        return level != null && level.dimension().location().toString().equals(dimension)
            ? level.getGameTime() : 0.0D;
    }

    public static void reset() {
        CLOUDS_BY_DIMENSION.clear();
    }
}
