package org.mods.gd656conquest.network.packet;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import org.mods.gd656conquest.server.loadout.LoadoutUiService;

import java.util.function.Supplier;

public final class RoomEditorRequestPacket {
    private final boolean openPanel;
    /** 请求哪个房间的配置项；空串表示只请求左侧列表。 */
    private final String roomId;
    /** 只请求这个 scope 的配置项；空串表示服务端按默认集合（COMMON + 房间模式）发送。 */
    private final String scope;

    public RoomEditorRequestPacket(boolean openPanel) {
        this(openPanel, "", "");
    }

    public RoomEditorRequestPacket(boolean openPanel, String roomId) {
        this(openPanel, roomId, "");
    }

    public RoomEditorRequestPacket(boolean openPanel, String roomId, String scope) {
        this.openPanel = openPanel;
        this.roomId = roomId == null ? "" : roomId;
        this.scope = scope == null ? "" : scope;
    }

    public boolean openPanel() {
        return openPanel;
    }

    public String roomId() {
        return roomId;
    }

    public String scope() {
        return scope;
    }

    public static void encode(RoomEditorRequestPacket packet, FriendlyByteBuf buffer) {
        buffer.writeBoolean(packet.openPanel);
        buffer.writeUtf(packet.roomId);
        buffer.writeUtf(packet.scope);
    }

    public static RoomEditorRequestPacket decode(FriendlyByteBuf buffer) {
        return new RoomEditorRequestPacket(buffer.readBoolean(), buffer.readUtf(), buffer.readUtf());
    }

    public static void handle(RoomEditorRequestPacket message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> {
            ServerPlayer sender = context.getSender();
            if (sender == null) {
                return;
            }
            LoadoutUiService.sendAdminRoomSnapshot(sender, message.openPanel(), message.roomId(), message.scope());
        });
        context.setPacketHandled(true);
    }
}
