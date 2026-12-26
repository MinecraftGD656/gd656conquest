package org.mods.gd656conquest.server.botsapi;

import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.mods.gd656conquest.common.item.ConquestItems;
import org.mods.gd656conquest.server.room.core.RunningRuntimeState;
import org.mods.gd656conquest.server.room.entry.RoomCoreRuntimeManager;
import org.mods.gd656conquest.server.room.model.RoomLifecycleState;

/** Authoritative use of the same consumables and nearby boxes as normal players. */
final class BotKernelSupplies {
    private BotKernelSupplies() {
    }

    static int find(MinecraftServer server, UUID id, String kind) {
        ServerPlayer player = active(server, id);
        Item item = item(kind);
        if (player == null || item == null || player.getCooldowns().isOnCooldown(item)) {
            return -1;
        }
        if ("radio_beacon".equals(kind)
                && !RoomCoreRuntimeManager.of(server).canPlaceSquadBeacon(player)) {
            return -1;
        }
        for (int slot = 0; slot < 36; slot++) {
            if (player.getInventory().getItem(slot).is(item)) {
                return slot;
            }
        }
        return -1;
    }

    static boolean use(MinecraftServer server, UUID id, String kind) {
        ServerPlayer player = active(server, id);
        Item item = item(kind);
        if (player == null || item == null || player.getCooldowns().isOnCooldown(item)) {
            return false;
        }
        ItemStack stack = player.getMainHandItem();
        if (!stack.is(item)) {
            return false;
        }
        int before = stack.getCount();
        boolean accepted = item.use(player.serverLevel(), player, InteractionHand.MAIN_HAND)
                .getResult().consumesAction();
        if ("radio_beacon".equals(kind)) {
            return accepted && (player.getAbilities().instabuild || stack.getCount() < before);
        }
        return accepted;
    }

    static boolean canSupport(MinecraftServer server, UUID giverId, UUID receiverId) {
        if (giverId == null || giverId.equals(receiverId)) {
            return false;
        }
        ServerPlayer giver = active(server, giverId);
        ServerPlayer receiver = active(server, receiverId);
        return giver != null && receiver != null && giver.serverLevel() == receiver.serverLevel()
                && RoomCoreRuntimeManager.of(server).isSameCampPlayer(giver, receiver);
    }

    static boolean give(MinecraftServer server, UUID giverId, UUID receiverId, String kind) {
        if (!"medical_bag".equals(kind) && !"ammo_bag".equals(kind)
                || !canSupport(server, giverId, receiverId)) {
            return false;
        }
        ServerPlayer giver = server.getPlayerList().getPlayer(giverId);
        ServerPlayer receiver = server.getPlayerList().getPlayer(receiverId);
        Item item = item(kind);
        ItemStack stack = giver.getMainHandItem();
        if (giver.distanceToSqr(receiver) > 4.0D || !stack.is(item)
                || giver.getCooldowns().isOnCooldown(item)) {
            return false;
        }
        return item.interactLivingEntity(stack, giver, receiver, InteractionHand.MAIN_HAND).consumesAction();
    }

    static boolean nearbyAmmo(MinecraftServer server, UUID id) {
        ServerPlayer player = active(server, id);
        if (player == null) {
            return false;
        }
        return RoomCoreRuntimeManager.of(server).tryUseNearbyAmmoBoxForBot(player, server.getTickCount());
    }

    static UUID latestBoxThrow(MinecraftServer server, UUID owner, String kind) {
        if (active(server, owner) == null || !isBox(kind)) {
            return null;
        }
        return RoomCoreRuntimeManager.of(server).latestBotBoxThrow(owner, kind);
    }

    static int boxStatus(MinecraftServer server, UUID owner, UUID receiver, String kind, UUID item) {
        if (!isBox(kind) || item == null || !canSupport(server, owner, receiver)) {
            return -1;
        }
        return RoomCoreRuntimeManager.of(server).botBoxStatus(owner, receiver, kind, item);
    }

    private static boolean isBox(String kind) {
        return "medical_box".equals(kind) || "ammo_box".equals(kind);
    }

    private static Item item(String kind) {
        if (kind == null) {
            return null;
        }
        return switch (kind) {
            case "medical_bag" -> ConquestItems.MEDIC_BAG.get();
            case "medical_box" -> ConquestItems.MED_BOX.get();
            case "ammo_bag" -> ConquestItems.AMMO_BAG.get();
            case "ammo_box" -> ConquestItems.AMMO_BOX.get();
            case "radio_beacon" -> ConquestItems.RADIO_BEACON.get();
            default -> null;
        };
    }

    private static ServerPlayer active(MinecraftServer server, UUID id) {
        if (server == null || id == null) {
            return null;
        }
        RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
        String room = manager.findPlayerRoomId(id).orElse(null);
        if (room == null || manager.findRoom(room)
                .filter(value -> value.lifecycleState() == RoomLifecycleState.RUNNING).isEmpty()) {
            return null;
        }
        RunningRuntimeState state = manager.findRunningState(room).orElse(null);
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        if (state == null || player == null || !player.isAlive() || player.isSpectator()
                || !state.getRoomPlayers().contains(id) || state.isPlayerDowned(id)
                || state.isPlayerPendingDowned(id) || state.isInRespawnFlow(id)) {
            return null;
        }
        return player;
    }
}
