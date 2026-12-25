package org.mods.gd656conquest.server.room.runtime;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Short-lived receipts tied to one thrown item and the box it creates. */
final class RoomBotBoxReceipts {
    private static final long RETAIN_TICKS = 1200L;
    private record OwnerKind(UUID owner, String kind) {
    }
    private static final class Receipt {
        private final OwnerKind owner;
        private final long expires;
        private final Set<UUID> receivers = new HashSet<>();
        private UUID box;

        private Receipt(OwnerKind owner, long expires) {
            this.owner = owner;
            this.expires = expires;
        }
    }

    private final Map<UUID, Receipt> byThrow = new HashMap<>();
    private final Map<OwnerKind, UUID> latest = new HashMap<>();
    private final Map<UUID, UUID> byBox = new HashMap<>();

    void thrown(UUID owner, String kind, UUID item, long now) {
        prune(now);
        OwnerKind key = new OwnerKind(owner, kind);
        byThrow.put(item, new Receipt(key, now + RETAIN_TICKS));
        latest.put(key, item);
    }

    void placed(UUID item, UUID box, long now) {
        Receipt receipt = live(item, now);
        if (receipt != null) {
            receipt.box = box;
            byBox.put(box, item);
        }
    }

    void used(UUID box, UUID receiver, long now) {
        Receipt receipt = live(byBox.get(box), now);
        if (receipt != null) {
            receipt.receivers.add(receiver);
        }
    }

    UUID latest(UUID owner, String kind, long now) {
        UUID id = latest.get(new OwnerKind(owner, kind));
        return live(id, now) == null ? null : id;
    }

    int status(UUID owner, UUID receiver, String kind, UUID item, long now) {
        Receipt receipt = live(item, now);
        if (receipt == null || !receipt.owner.equals(new OwnerKind(owner, kind))) {
            return -1;
        }
        if (receipt.receivers.contains(receiver)) {
            return 2;
        }
        return receipt.box == null ? 0 : 1;
    }

    private Receipt live(UUID id, long now) {
        Receipt receipt = id == null ? null : byThrow.get(id);
        return receipt == null || receipt.expires <= now ? null : receipt;
    }

    private void prune(long now) {
        byThrow.entrySet().removeIf(entry -> entry.getValue().expires <= now);
        latest.entrySet().removeIf(entry -> !byThrow.containsKey(entry.getValue()));
        byBox.entrySet().removeIf(entry -> !byThrow.containsKey(entry.getValue()));
    }
}
