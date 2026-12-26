package org.mods.gd656conquest.server.smoke;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.registries.ForgeRegistries;
import org.mods.gd656conquest.common.entity.ShellingSmokeEntity;
import org.mods.gd656conquest.common.smoke.SmokeCloudInstance;
import org.mods.gd656conquest.network.NetworkManager;
import org.mods.gd656conquest.network.packet.SmokeCloudSyncPacket;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Publishes smoke clouds independently of entity tracking range.
 */
public final class SmokeCloudSyncService {
    private static final String SHELLING_SMOKE_ID = "gd656conquest:shelling_smoke";
    // ModEntities registers the current LR smoke grenade as "smoke_grenade".
    // Keep the old internal-build name as a compatibility alias.
    private static final String LR_SMOKE_GRENADE_ID = "lrtactical:smoke_grenade";
    private static final String LR_SMOKE_GRENADE_LEGACY_ID = "lrtactical:smoke_grenade_entity";
    private final Map<UUID, SmokeCloudInstance> activeClouds = new LinkedHashMap<>();
    private final Map<UUID, SmokeCloudInstance> publishedClouds = new LinkedHashMap<>();
    private final Map<UUID, Long> lastUpdate = new LinkedHashMap<>();

    public void tick(MinecraftServer server) {
        if (server == null) {
            return;
        }
        Map<UUID, SmokeCloudInstance> seen = new LinkedHashMap<>();
        for (ServerLevel level : server.getAllLevels()) {
            long gameTick = level.getGameTime();
            for (Entity entity : level.getAllEntities()) {
                SmokeCloudInstance instance = resolveCloud(level, entity, gameTick);
                if (instance == null) {
                    continue;
                }
                SmokeCloudInstance previous = activeClouds.get(instance.id());
                if (previous != null && previous.dimensionId().equals(instance.dimensionId())) {
                    instance = new SmokeCloudInstance(instance.id(), instance.dimensionId(),
                        instance.x(), instance.y(), instance.z(), previous.radiusXZ(), previous.radiusY(),
                        previous.seed(), previous.startTick(), instance.endTick());
                }
                seen.put(instance.id(), instance);
                activeClouds.put(instance.id(), instance);
                SmokeCloudInstance published = publishedClouds.get(instance.id());
                if (published == null || !published.dimensionId().equals(instance.dimensionId())) {
                    if (published != null) {
                        broadcast(server, SmokeCloudSyncPacket.remove(published.id(), published.dimensionId()));
                    }
                    broadcast(server, SmokeCloudSyncPacket.create(instance));
                    publishedClouds.put(instance.id(), instance);
                    lastUpdate.put(instance.id(), gameTick);
                } else if (gameTick - lastUpdate.getOrDefault(instance.id(), gameTick) >= 2
                    && (moved(published, instance, 0.125D) || published.endTick() != instance.endTick())) {
                    broadcast(server, SmokeCloudSyncPacket.create(instance));
                    publishedClouds.put(instance.id(), instance);
                    lastUpdate.put(instance.id(), gameTick);
                }
            }
        }
        Iterator<Map.Entry<UUID, SmokeCloudInstance>> iterator = activeClouds.entrySet().iterator();
        while (iterator.hasNext()) {
            SmokeCloudInstance instance = iterator.next().getValue();
            if (seen.containsKey(instance.id())) {
                continue;
            }
            SmokeCloudInstance published = publishedClouds.get(instance.id());
            if (published != null && moved(published, instance, 0.001D)) {
                broadcast(server, SmokeCloudSyncPacket.create(instance));
            }
            broadcast(server, SmokeCloudSyncPacket.remove(instance.id(), instance.dimensionId()));
            iterator.remove();
            publishedClouds.remove(instance.id());
            lastUpdate.remove(instance.id());
        }
    }

    public void syncPlayer(ServerPlayer player) {
        if (player == null) {
            return;
        }
        for (SmokeCloudInstance instance : activeClouds.values()) {
            NetworkManager.sendToPlayer(player, SmokeCloudSyncPacket.create(instance));
        }
    }

    public void clear() {
        activeClouds.clear();
        publishedClouds.clear();
        lastUpdate.clear();
    }

    private static boolean moved(SmokeCloudInstance a, SmokeCloudInstance b, double threshold) {
        double x = a.x() - b.x(), y = a.y() - b.y(), z = a.z() - b.z();
        return x * x + y * y + z * z >= threshold * threshold;
    }

    private SmokeCloudInstance resolveCloud(ServerLevel level, Entity entity, long gameTick) {
        ResourceLocation entityId = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (entityId == null) {
            return null;
        }
        String id = entityId.toString();
        if (LR_SMOKE_GRENADE_ID.equals(id) || LR_SMOKE_GRENADE_LEGACY_ID.equals(id)) {
            // Match LR's original smoke activation threshold. Its custom bouncing
            // projectile does not reliably report vanilla onGround state.
            if (entity.tickCount < 40) {
                return null;
            }
            return createCloud(level, entity, gameTick, Long.MAX_VALUE);
        }
        if (SHELLING_SMOKE_ID.equals(id) && entity instanceof ShellingSmokeEntity shellingSmoke) {
            return createCloud(level, entity, gameTick, gameTick + shellingSmoke.getRemainingDurationTicks());
        }
        return null;
    }

    private SmokeCloudInstance createCloud(ServerLevel level, Entity entity, long startTick, long endTick) {
        UUID id = entity.getUUID();
        return new SmokeCloudInstance(
            id,
            level.dimension().location().toString(),
            entity.getX(),
            entity.getY(),
            entity.getZ(),
            5.5D,
            4.5D,
            id.getMostSignificantBits() ^ id.getLeastSignificantBits(),
            startTick,
            endTick
        );
    }

    private void broadcast(MinecraftServer server, SmokeCloudSyncPacket packet) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            NetworkManager.sendToPlayer(player, packet);
        }
    }
}
