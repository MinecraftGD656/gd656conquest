package org.mods.gd656conquest.server.room.runtime;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Instrument;
import net.minecraft.world.item.InstrumentItem;
import net.minecraft.world.item.Instruments;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;
import org.mods.gd656conquest.common.item.ConquestItems;
import org.mods.gd656conquest.server.compat.superbwarfare.SuperbWarfareCompatBridge;
import org.mods.gd656conquest.server.compat.curios.CuriosCompatBridge;
import org.mods.gd656conquest.server.data.ConquestDataManager;
import org.mods.gd656conquest.server.data.attachment.WeaponAttachmentDataModel;
import org.mods.gd656conquest.server.data.equipment.EquipmentDataStore;
import org.mods.gd656conquest.server.data.equipmentset.EquipmentSetDataModel;
import org.mods.gd656conquest.server.data.playerdata.PlayerDataStore;
import org.mods.gd656conquest.server.data.equipment.EquipmentDataModel;
import org.mods.gd656conquest.server.data.playerdata.PlayerDataModel;
import org.mods.gd656conquest.server.loadout.TaczAttachmentCompatService;
import org.mods.gd656conquest.server.loadout.application.WeaponAttachmentService;
import org.mods.gd656conquest.server.loadout.application.CustomLoadoutService;
import org.mods.gd656conquest.server.loadout.domain.CustomLoadoutSlot;
import org.mods.gd656conquest.server.loadout.domain.PlayerClassType;
import org.mods.gd656conquest.server.player.level.PlayerLevelService;
import org.mods.gd656conquest.server.room.core.RunningRuntimeState;
import org.mods.gd656conquest.server.room.entry.RoomCoreRuntimeManager;
import org.mods.gd656conquest.server.data.serverconfig.ServerConfigStore;
import org.mods.gd656conquest.server.room.model.RoomDefinition;
import org.mods.gd656conquest.server.room.model.RoomTeamId;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class RoomPlayerLoadoutService {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String RANDOM_ATTACHMENT_NONE_SELECTION_ID = "__none__";
    private static final int RANDOM_ATTACHMENT_WITH_ITEM_WEIGHT = 3;
    private static final int RANDOM_ATTACHMENT_NONE_WEIGHT = 1;
    private static final int PRIMARY_WEAPON_HOTBAR_SLOT = 0;
    private static final int SECONDARY_WEAPON_HOTBAR_SLOT = 1;
    private static final int MELEE_HOTBAR_SLOT = 2;
    private static final int GADGET_1_HOTBAR_SLOT = 3;
    private static final int GADGET_2_HOTBAR_SLOT = 4;
    private static final int THROWABLE_HOTBAR_SLOT = 5;
    private static final int GOAT_HORN_HOTBAR_SLOT = 7;
    private static final int SUPPORT_HOTBAR_SLOT = 8;
    private static final int PRIMARY_AMMO_ROW_START = 18;
    private static final int PRIMARY_AMMO_ROW_END = 26;
    private static final int SECONDARY_AMMO_ROW_START = 29;
    private static final int SECONDARY_AMMO_ROW_END = 35;
    private static final int OTHER_GUN_AMMO_ROW_START = 31;
    private static final int OTHER_GUN_AMMO_ROW_END = 35;
    private static final ResourceLocation AMMO_BAG_PICKUP_SOUND_ID = ResourceLocation.fromNamespaceAndPath("gd656conquest", "sfx.ammo_bag_pickup");
    private static final List<ResourceKey<Instrument>> ROOM_GOAT_HORN_VARIANTS = List.of(
        Instruments.PONDER_GOAT_HORN,
        Instruments.SING_GOAT_HORN,
        Instruments.SEEK_GOAT_HORN,
        Instruments.FEEL_GOAT_HORN,
        Instruments.ADMIRE_GOAT_HORN,
        Instruments.CALL_GOAT_HORN,
        Instruments.YEARN_GOAT_HORN,
        Instruments.DREAM_GOAT_HORN
    );

    private final MinecraftServer server;
    private final RoomLoadoutGrantService grantService;

    public RoomPlayerLoadoutService(MinecraftServer server) {
        this.server = Objects.requireNonNull(server, "server");
        this.grantService = new RoomLoadoutGrantService(server);
    }

    public void applySpawnLoadout(RunningRuntimeState state, ServerPlayer player) {
        if (state == null || player == null || player.server == null) {
            return;
        }
        RoomDefinition room = resolvePlayerRoom(player);
        applyLoadout(room, state, state.getRoomTeams().get(player.getUUID()), player, true, true, true, true, false);
        initializeConsumableReplenishBaseline(state, player, server.getTickCount());
    }

    public void applyStandaloneLoadout(ServerPlayer player, boolean grantTaczAmmo) {
        if (player == null || player.server == null) {
            return;
        }
        applyLoadout(null, null, null, player, grantTaczAmmo, false, false, true, false);
    }

    /**
     * 强制随机配装：不管房间有没有开 {@code enableRandomLoadout}，都按“随机兵种 + 按限制随机抽满槽位”
     * 重新发一次装备。
     *
     * <p>给外部驱动者（bot）在每次重生后用：房间级随机开关对真人有效，而 bot 需要无条件随机。
     * 兵种覆盖优先，槽位候选受房间和兵种约束；Bot 槽位按装备权重抽取。
     */
    public void applyForcedRandomSpawnLoadout(RunningRuntimeState state, ServerPlayer player) {
        if (state == null || player == null || player.server == null) {
            return;
        }
        if (!state.getRoomPlayers().contains(player.getUUID())) {
            return;
        }
        RoomDefinition room = resolvePlayerRoom(player);
        applyLoadout(room, state, state.getRoomTeams().get(player.getUUID()), player, true, true, true, true, true);
        initializeConsumableReplenishBaseline(state, player, server.getTickCount());
    }

    public boolean tryRefillLoadoutByAmmoBox(RoomTeamId teamId, ServerPlayer player) {
        if (teamId == null || player == null || player.server == null) {
            return false;
        }
        RoomRuntimeContext roomContext = resolveRoomRuntimeContext(player);
        AmmoBoxBlockedState blockedState = snapshotAmmoBoxBlockedState(player);
        applyLoadout(roomContext.room(), roomContext.state(), teamId, player, true, true, false, !blockedState.blockTotemOffhandAutoMove(), false);
        restoreBlockedState(player, blockedState);
        return true;
    }

    private void applyLoadout(
        RoomDefinition room,
        RunningRuntimeState state,
        RoomTeamId teamId,
        ServerPlayer player,
        boolean grantTaczAmmo,
        boolean grantArmor,
        boolean refreshRandomSelection,
        boolean moveTotemToOffhand,
        boolean forceRandomSelection
    ) {
        if (player == null || player.server == null) {
            return;
        }
        RoomRuntimeContext roomContext = room == null || state == null ? resolveRoomRuntimeContext(player) : new RoomRuntimeContext(room, state);
        ConquestDataManager dataManager = ConquestDataManager.of(server);
        EquipmentDataStore equipmentDataHandler = dataManager.equipmentData();
        PlayerDataStore playerDataHandler = dataManager.playerData();
        EquipmentDataModel equipmentData = equipmentDataHandler.getData();
        if (equipmentData == null) {
            return;
        }
        int playerLevel = PlayerLevelService.getEffectiveLevel(player);
        if (CustomLoadoutService.sanitizePlayerSelection(player, equipmentData, null, false, allowsLockedWeaponTrial(player))) {
            equipmentData = equipmentDataHandler.getData();
        }
        PlayerDataModel playerData = playerDataHandler.getPlayerData(player.getUUID());
        WeaponAttachmentDataModel attachmentData = dataManager.weaponAttachments().getData();
        TaczAttachmentCompatService attachmentCompatService = TaczAttachmentCompatService.getInstance();
        ActiveLoadoutSelection selection = resolveActiveLoadoutSelection(
            roomContext,
            equipmentData,
            playerData,
            player,
            teamId,
            playerLevel,
            refreshRandomSelection,
            true,
            forceRandomSelection
        );
        PlayerClassType classType = selection.classType();

        if (player.isUsingItem()) {
            player.stopUsingItem();
        }
        player.getInventory().clearContent();
        for (CustomLoadoutSlot slot : CustomLoadoutSlot.values()) {
            if (isGadgetSlotDisabled(roomContext.room(), slot)) {
                continue;
            }
            EquipmentDataModel.EquipmentEntry selectedEntry = selection.entriesBySlot().get(slot);
            if (selectedEntry == null) {
                continue;
            }
            ItemStack equipmentStack = deserializeEquipmentItem(selectedEntry.getItemSnbt());
            if (equipmentStack.isEmpty()) {
                continue;
            }
            PreparedLoadoutStack preparedStack = prepareConfiguredLoadoutStack(
                slot,
                selectedEntry,
                equipmentStack,
                playerData,
                attachmentData,
                playerLevel,
                attachmentCompatService,
                roomContext,
                player,
                refreshRandomSelection,
                !selection.randomized()
            );
            ItemStack placedStack = placeLoadoutItem(player, slot, preparedStack.stack());
            if (grantTaczAmmo && slot == CustomLoadoutSlot.PRIMARY_WEAPON) {
                grantConfiguredWeaponAmmoByExtraData(player, placedStack, selectedEntry.getExtraData(), buildSlotRange(PRIMARY_AMMO_ROW_START, PRIMARY_AMMO_ROW_END));
            } else if (grantTaczAmmo && slot == CustomLoadoutSlot.SECONDARY_WEAPON) {
                grantConfiguredWeaponAmmoByExtraData(player, placedStack, selectedEntry.getExtraData(), buildSlotRange(SECONDARY_AMMO_ROW_START, SECONDARY_AMMO_ROW_END));
            } else if (grantTaczAmmo) {
                grantConfiguredWeaponAmmoByExtraData(player, placedStack, selectedEntry.getExtraData(), resolveOtherGunAmmoSlots(slot));
            }
        }
        if (grantArmor && teamId != null) {
            applyArmorLoadout(player, roomContext.room(), equipmentData, classType, teamId);
        }
        if (roomContext.room() != null && roomContext.room().commonConfig().disableUndyingTotem()) {
            if (removeTotems(player)) {
                org.mods.gd656conquest.server.shared.log.ServerLogger.sendToClient(
                    player,
                    org.mods.gd656conquest.common.log.ClientMessageType.WARNING,
                    "当前房间已禁用不死图腾"
                );
            }
        } else if (moveTotemToOffhand) {
            moveConfiguredTotemToOffhand(player);
        }
        grantService.applyOptionalRoomItems(player, roomContext.room());
        if (selection.playerDataChanged()) {
            playerDataHandler.savePlayerData(player.getUUID(), playerData);
        }
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
    }

    /**
     * GD656Mods: 当前房间是否开启"忽略枪械等级" —— 决定房间内是否允许玩家试用未解锁武器。
     * 这里只做判断, 不做修正; 修正统一走 {@link CustomLoadoutService#sanitizePlayerSelection}。
     */
    private boolean allowsLockedWeaponTrial(ServerPlayer player) {
        RoomRuntimeContext context = resolveRoomRuntimeContext(player);
        return context != null && RoomFixedLoadoutRules.ignoresGunLevel(context.room());
    }

    private AmmoBoxBlockedState snapshotAmmoBoxBlockedState(ServerPlayer player) {
        if (player == null || player.server == null) {
            return AmmoBoxBlockedState.empty();
        }
        ConquestDataManager dataManager = ConquestDataManager.of(server);
        EquipmentDataModel equipmentData = dataManager.equipmentData().getData();
        if (equipmentData == null) {
            return AmmoBoxBlockedState.empty();
        }
        if (CustomLoadoutService.sanitizePlayerSelection(player, equipmentData, null, false, allowsLockedWeaponTrial(player))) {
            equipmentData = dataManager.equipmentData().getData();
        }
        PlayerDataModel playerData = dataManager.playerData().getPlayerData(player.getUUID());
        int playerLevel = PlayerLevelService.getEffectiveLevel(player);
        RoomRuntimeContext roomContext = resolveRoomRuntimeContext(player);
        ActiveLoadoutSelection selection = resolveActiveLoadoutSelection(
            roomContext,
            equipmentData,
            playerData,
            player,
            resolveRoomTeamId(roomContext, player),
            playerLevel,
            false,
            false,
            false
        );
        Map<Integer, ItemStack> snapshots = new HashMap<>();
        boolean blockTotemOffhandAutoMove = false;
        for (CustomLoadoutSlot slot : CustomLoadoutSlot.values()) {
            EquipmentDataModel.EquipmentEntry selectedEntry = selection.entriesBySlot().get(slot);
            if (selectedEntry == null || selectedEntry.isAmmoBoxRefillEnabled()) {
                continue;
            }
            int hotbarSlot = getHotbarSlot(slot);
            if (hotbarSlot < 0 || hotbarSlot >= player.getInventory().items.size()) {
                continue;
            }
            snapshots.put(hotbarSlot, player.getInventory().getItem(hotbarSlot).copy());
            ItemStack configuredStack = deserializeEquipmentItem(selectedEntry.getItemSnbt());
            if (!configuredStack.isEmpty() && configuredStack.is(Items.TOTEM_OF_UNDYING)) {
                blockTotemOffhandAutoMove = true;
            }
        }
        ItemStack offhandSnapshot = blockTotemOffhandAutoMove ? player.getOffhandItem().copy() : ItemStack.EMPTY;
        return new AmmoBoxBlockedState(Map.copyOf(snapshots), offhandSnapshot, blockTotemOffhandAutoMove);
    }

    private void restoreBlockedState(ServerPlayer player, AmmoBoxBlockedState blockedState) {
        if (player == null || blockedState == null) {
            return;
        }
        for (Map.Entry<Integer, ItemStack> entry : blockedState.slotSnapshots().entrySet()) {
            Integer slot = entry.getKey();
            if (slot == null || slot < 0 || slot >= player.getInventory().items.size()) {
                continue;
            }
            ItemStack restore = entry.getValue();
            player.getInventory().setItem(slot, restore == null ? ItemStack.EMPTY : restore.copy());
        }
        if (blockedState.blockTotemOffhandAutoMove()) {
            ItemStack offhandSnapshot = blockedState.offhandSnapshot();
            player.setItemSlot(EquipmentSlot.OFFHAND, offhandSnapshot == null ? ItemStack.EMPTY : offhandSnapshot.copy());
        }
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
    }

    private void applyArmorLoadout(ServerPlayer player, RoomDefinition room, EquipmentDataModel equipmentData, PlayerClassType classType, RoomTeamId teamId) {
        grantService.applyArmorLoadout(player, room, equipmentData, classType, teamId);
    }

    private ItemStack deserializeEquipmentItem(String itemSnbt) {
        return grantService.deserializeEquipmentItem(itemSnbt);
    }

    private PreparedLoadoutStack prepareConfiguredLoadoutStack(
        CustomLoadoutSlot slot,
        EquipmentDataModel.EquipmentEntry entry,
        ItemStack equipmentStack,
        PlayerDataModel playerData,
        WeaponAttachmentDataModel attachmentData,
        int playerLevel,
        TaczAttachmentCompatService attachmentCompatService,
        RoomRuntimeContext roomContext,
        ServerPlayer player,
        boolean refreshRandomSelection,
        boolean applyStoredAttachments
    ) {
        RoomLoadoutGrantService.PreparedWeaponStack prepared = grantService.prepareConfiguredWeaponStack(
            slot,
            entry,
            equipmentStack,
            playerData,
            attachmentData,
            playerLevel,
            roomContext == null ? null : roomContext.state(),
            player,
            isRandomizedAttachmentEnabled(roomContext),
            refreshRandomSelection,
            applyStoredAttachments
        );
        return new PreparedLoadoutStack(prepared.stack(), prepared.playerDataChanged());
    }

    public Map<CustomLoadoutSlot, ResolvedLoadoutItem> resolveConfiguredLoadoutItems(ServerPlayer player) {
        return resolveConfiguredLoadoutItems(player, false);
    }

    Map<CustomLoadoutSlot, ResolvedLoadoutItem> resolveReplenishableLoadoutItems(ServerPlayer player) {
        return resolveConfiguredLoadoutItems(player, true);
    }

    private Map<CustomLoadoutSlot, ResolvedLoadoutItem> resolveConfiguredLoadoutItems(
        ServerPlayer player, boolean replenishableOnly
    ) {
        if (player == null || player.server == null) {
            return Map.of();
        }
        ConquestDataManager dataManager = ConquestDataManager.of(server);
        EquipmentDataStore equipmentDataHandler = dataManager.equipmentData();
        PlayerDataStore playerDataHandler = dataManager.playerData();
        EquipmentDataModel equipmentData = equipmentDataHandler.getData();
        if (equipmentData == null) {
            return Map.of();
        }
        if (CustomLoadoutService.sanitizePlayerSelection(player, equipmentData, null, false, allowsLockedWeaponTrial(player))) {
            equipmentData = equipmentDataHandler.getData();
        }
        PlayerDataModel playerData = playerDataHandler.getPlayerData(player.getUUID());
        int playerLevel = PlayerLevelService.getEffectiveLevel(player);
        RoomRuntimeContext roomContext = resolveRoomRuntimeContext(player);
        ActiveLoadoutSelection selection = resolveActiveLoadoutSelection(
            roomContext,
            equipmentData,
            playerData,
            player,
            roomContext == null || roomContext.state() == null ? null : roomContext.state().getRoomTeams().get(player.getUUID()),
            playerLevel,
            false,
            false,
            false
        );
        Map<CustomLoadoutSlot, ResolvedLoadoutItem> resolved = new EnumMap<>(CustomLoadoutSlot.class);
        for (CustomLoadoutSlot slot : CustomLoadoutSlot.values()) {
            EquipmentDataModel.EquipmentEntry entry = selection.entriesBySlot().get(slot);
            if (entry == null || (replenishableOnly && !RoomReplenishmentCandidate.eligible(entry))) {
                continue;
            }
            resolved.put(slot, new ResolvedLoadoutItem(
                slot,
                getHotbarSlot(slot),
                entry,
                deserializeEquipmentItem(entry.getItemSnbt())
            ));
        }
        if (selection.playerDataChanged()) {
            playerDataHandler.savePlayerData(player.getUUID(), playerData);
        }
        return resolved;
    }

    public boolean isTaczGunItem(ItemStack stack) {
        return stack != null && !stack.isEmpty() && resolveTaczAmmoMeta(stack) != null;
    }

    public boolean isSuperbWarfareGunItem(ItemStack stack) {
        return SuperbWarfareCompatBridge.isGunItem(stack);
    }

    public boolean isAmmoManagedGunItem(ItemStack stack) {
        return isTaczGunItem(stack) || isSuperbWarfareGunItem(stack);
    }

    public void initializeConsumableReplenishBaseline(RunningRuntimeState state, ServerPlayer player, long gameTick) {
        if (state == null || player == null) {
            return;
        }
        Map<Integer, Long> ticksBySlot = state.getLoadoutItemLastReplenishTickByPlayerSlot()
            .computeIfAbsent(player.getUUID(), ignored -> new HashMap<>());
        ticksBySlot.clear();
        if (gameTick <= 0L) {
            return;
        }
        for (ResolvedLoadoutItem item : resolveReplenishableLoadoutItems(player).values()) {
            if (item == null || item.hotbarSlot() < 0 || item.entry() == null) {
                continue;
            }
            if (item.entry().getReplenishSeconds() <= 0 || item.configuredStack().isEmpty() || isAmmoManagedGunItem(item.configuredStack())) {
                continue;
            }
            if (item.configuredStack().is(Items.TOTEM_OF_UNDYING)) {
                continue;
            }
            ticksBySlot.put(item.slot().getIndex(), gameTick);
        }
    }

    /**
     * GD656Mods: 弹药包单次补给。
     * 规则(单个弹药包只补一个槽位, 允许超过该武器备弹上限):
     * 1. 按快捷栏槽位顺序(0→8)扫描有弹药配置(附加数据 extraData>0)的武器, 跳过无弹药物品;
     * 2. 优先选择第一个"剩余弹药为0"的武器;
     * 3. 否则选择第一个"未达备弹(当前弹药<备弹)"的武器;
     * 4. 全部满备弹则默认补给第一槽位(槽位1)的武器;
     * 5. 补给量 = 该武器类型对应的配置值(自己用组 supportGroup=false / 支援组 supportGroup=true)。
     *
     * @param supportGroup true=支援组配置(自己使用/给予他人), false=自己用组配置(拾取弹药包掉落物)
     */
    public AmmoSupplyResult trySupplyAmmoByBag(ServerPlayer player, boolean supportGroup) {
        if (player == null || player.server == null) {
            return AmmoSupplyResult.EMPTY;
        }
        // GD656Mods: 弹药包单次补给数量为全局服务端配置(/gdc config set)
        ServerConfigStore configStore = ConquestDataManager.of(player.server).serverConfig();
        if (configStore == null) {
            return AmmoSupplyResult.EMPTY;
        }
        RoomRuntimeContext roomContext = resolveRoomRuntimeContext(player);
        ConquestDataManager dataManager = ConquestDataManager.of(server);
        EquipmentDataStore equipmentDataHandler = dataManager.equipmentData();
        PlayerDataStore playerDataHandler = dataManager.playerData();
        EquipmentDataModel equipmentData = equipmentDataHandler.getData();
        if (equipmentData == null) {
            return AmmoSupplyResult.EMPTY;
        }
        if (CustomLoadoutService.sanitizePlayerSelection(player, equipmentData, null, false, allowsLockedWeaponTrial(player))) {
            equipmentData = equipmentDataHandler.getData();
        }
        PlayerDataModel playerData = playerDataHandler.getPlayerData(player.getUUID());
        ActiveLoadoutSelection selection = resolveActiveLoadoutSelection(
            roomContext,
            equipmentData,
            playerData,
            player,
            resolveRoomTeamId(roomContext, player),
            PlayerLevelService.getEffectiveLevel(player),
            false,
            false,
            false
        );
        List<HotbarWeapon> weapons = new ArrayList<>();
        for (int hotbar = 0; hotbar < 9; hotbar++) {
            ItemStack stack = player.getInventory().getItem(hotbar);
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            int targetAmmo = resolveHotbarExtraData(selection, hotbar);
            if (targetAmmo <= 0) {
                continue;
            }
            TaczAmmoMeta ammoMeta = resolveTaczAmmoMeta(stack);
            if (ammoMeta != null && ammoMeta.ammoId() != null) {
                String type = grantService.resolveTaczGunType(stack);
                int current = countAmmoInInventory(player, ammoMeta);
                weapons.add(new HotbarWeapon(hotbar, "tacz", type, ammoMeta, targetAmmo, current, resolveAmmoSlotsForHotbar(hotbar)));
                continue;
            }
            if (SuperbWarfareCompatBridge.isGunItem(stack)) {
                int current = SuperbWarfareCompatBridge.getReserveAmmo(stack);
                weapons.add(new HotbarWeapon(hotbar, "sbw", "sbw", null, targetAmmo, current, null));
            }
        }
        if (weapons.isEmpty()) {
            return AmmoSupplyResult.EMPTY;
        }
        HotbarWeapon target = resolveAmmoBagTarget(weapons, configStore, supportGroup);
        if (target == null) {
            return AmmoSupplyResult.EMPTY;
        }
        int supply = resolveAmmoBagSupplyAmount(configStore, supportGroup, target.kind(), target.type());
        if (supply <= 0) {
            return AmmoSupplyResult.EMPTY;
        }
        int added;
        if ("sbw".equals(target.kind())) {
            added = addSuperbWarfareAmmoToHotbarSlot(player, target.hotbarSlot(), supply);
        } else {
            added = addTaczAmmoToPreferredSlots(player, target.ammoMeta(), null, supply, target.preferredSlots());
        }
        if (added <= 0) {
            return AmmoSupplyResult.EMPTY;
        }
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        player.serverLevel().playSound(
                null,
                player.getX(),
                player.getY(),
                player.getZ(),
                SoundEvent.createVariableRangeEvent(AMMO_BAG_PICKUP_SOUND_ID),
                SoundSource.PLAYERS,
                1.0F,
                1.0F
        );
        return new AmmoSupplyResult(added, target.hotbarSlot());
    }

    /**
     * 选择补给目标槽位: 0弹优先 -> 未满备弹 -> 全部满则补第一槽位武器。
     * 每个候选武器仅当"该武器类型的补给数量配置 > 0"时才会被选中,
     * 配置为 0(不补给该类型)的武器直接跳过, 继续寻找下一个可补武器。
     */
    private HotbarWeapon resolveAmmoBagTarget(List<HotbarWeapon> weapons, ServerConfigStore configStore, boolean supportGroup) {
        if (weapons == null || weapons.isEmpty()) {
            return null;
        }
        for (HotbarWeapon weapon : weapons) {
            if (weapon.currentAmmo() <= 0 && resolveAmmoBagSupplyAmount(configStore, supportGroup, weapon.kind(), weapon.type()) > 0) {
                return weapon;
            }
        }
        for (HotbarWeapon weapon : weapons) {
            if (weapon.currentAmmo() < weapon.targetAmmo() && resolveAmmoBagSupplyAmount(configStore, supportGroup, weapon.kind(), weapon.type()) > 0) {
                return weapon;
            }
        }
        for (HotbarWeapon weapon : weapons) {
            if (weapon.hotbarSlot() == 0 && resolveAmmoBagSupplyAmount(configStore, supportGroup, weapon.kind(), weapon.type()) > 0) {
                return weapon;
            }
        }
        for (HotbarWeapon weapon : weapons) {
            if (resolveAmmoBagSupplyAmount(configStore, supportGroup, weapon.kind(), weapon.type()) > 0) {
                return weapon;
            }
        }
        return null;
    }

    /** 从快捷栏槽位取装备配置的备弹上限(附加数据), 无对应配置返回 0 */
    private int resolveHotbarExtraData(ActiveLoadoutSelection selection, int hotbarSlot) {
        CustomLoadoutSlot loadoutSlot = hotbarSlotToLoadoutSlot(hotbarSlot);
        if (loadoutSlot == null || selection == null || selection.entriesBySlot() == null) {
            return 0;
        }
        EquipmentDataModel.EquipmentEntry entry = selection.entriesBySlot().get(loadoutSlot);
        return entry == null ? 0 : Math.max(0, entry.getExtraData());
    }

    private CustomLoadoutSlot hotbarSlotToLoadoutSlot(int hotbarSlot) {
        return switch (hotbarSlot) {
            case 0 -> CustomLoadoutSlot.PRIMARY_WEAPON;
            case 1 -> CustomLoadoutSlot.SECONDARY_WEAPON;
            case 2 -> CustomLoadoutSlot.MELEE;
            case 3 -> CustomLoadoutSlot.GADGET_1;
            case 4 -> CustomLoadoutSlot.GADGET_2;
            case 5 -> CustomLoadoutSlot.THROWABLE;
            default -> null;
        };
    }

    /** 快捷栏槽位对应的 TACZ 弹药行(主武器行/副武器行/其他武器行) */
    private int[] resolveAmmoSlotsForHotbar(int hotbarSlot) {
        if (hotbarSlot == PRIMARY_WEAPON_HOTBAR_SLOT) {
            return buildSlotRange(PRIMARY_AMMO_ROW_START, PRIMARY_AMMO_ROW_END);
        }
        if (hotbarSlot == SECONDARY_WEAPON_HOTBAR_SLOT) {
            return buildSlotRange(SECONDARY_AMMO_ROW_START, SECONDARY_AMMO_ROW_END);
        }
        int mapped = OTHER_GUN_AMMO_ROW_START + Math.max(0, hotbarSlot - 3);
        if (mapped > OTHER_GUN_AMMO_ROW_END) {
            return new int[0];
        }
        return new int[]{mapped};
    }

    /** 按武器类型取弹药包单次补给数量(全局服务端配置, 自己用组/支援组) */
    private int resolveAmmoBagSupplyAmount(ServerConfigStore configStore, boolean supportGroup, String kind, String type) {
        if (configStore == null) {
            return 0;
        }
        if ("sbw".equals(kind)) {
            return supportGroup ? configStore.getSupportAmmoBagSbw() : configStore.getAmmoBagSbw();
        }
        String t = type == null ? "" : type.toLowerCase(Locale.ROOT);
        return switch (t) {
            case "pistol" -> supportGroup ? configStore.getSupportAmmoBagTaczPistol() : configStore.getAmmoBagTaczPistol();
            case "smg" -> supportGroup ? configStore.getSupportAmmoBagTaczSmg() : configStore.getAmmoBagTaczSmg();
            case "rifle" -> supportGroup ? configStore.getSupportAmmoBagTaczRifle() : configStore.getAmmoBagTaczRifle();
            case "sniper" -> supportGroup ? configStore.getSupportAmmoBagTaczSniper() : configStore.getAmmoBagTaczSniper();
            case "shotgun" -> supportGroup ? configStore.getSupportAmmoBagTaczShotgun() : configStore.getAmmoBagTaczShotgun();
            case "mg" -> supportGroup ? configStore.getSupportAmmoBagTaczMg() : configStore.getAmmoBagTaczMg();
            case "rpg" -> supportGroup ? configStore.getSupportAmmoBagTaczRpg() : configStore.getAmmoBagTaczRpg();
            default -> 0;
        };
    }

    /** 给指定快捷栏槽位的 SBW 枪械直接补充备弹(允许超过配置备弹上限) */
    private int addSuperbWarfareAmmoToHotbarSlot(ServerPlayer player, int hotbarSlot, int amount) {
        if (player == null || amount <= 0 || hotbarSlot < 0 || hotbarSlot >= player.getInventory().items.size()) {
            return 0;
        }
        ItemStack gunStack = player.getInventory().getItem(hotbarSlot);
        if (!SuperbWarfareCompatBridge.isGunItem(gunStack)) {
            return 0;
        }
        int currentReserveAmmo = SuperbWarfareCompatBridge.getReserveAmmo(gunStack);
        int added = Math.max(0, Math.min(amount, Integer.MAX_VALUE - Math.max(0, currentReserveAmmo)));
        if (added <= 0) {
            return 0;
        }
        return SuperbWarfareCompatBridge.applyReserveAmmo(gunStack, Math.max(0, currentReserveAmmo) + added) ? added : 0;
    }

    private void grantConfiguredWeaponAmmoByExtraData(ServerPlayer player, ItemStack gunStack, int extraData, int[] preferredSlots) {
        grantService.grantConfiguredWeaponAmmoByExtraData(player, gunStack, extraData, preferredSlots);
    }

    private boolean grantTaczAmmoByExtraData(ServerPlayer player, ItemStack gunStack, int extraData, int[] preferredSlots) {
        if (player == null || gunStack == null || gunStack.isEmpty() || extraData <= 0 || preferredSlots == null || preferredSlots.length == 0) {
            return false;
        }
        TaczAmmoMeta ammoMeta = resolveTaczAmmoMeta(gunStack);
        if (ammoMeta == null || ammoMeta.ammoId() == null || ammoMeta.stackSize() <= 0) {
            return false;
        }
        ItemStack sampleAmmo = createTaczAmmoStack(ammoMeta.ammoId(), 1);
        if (sampleAmmo.isEmpty()) {
            return false;
        }
        addTaczAmmoToPreferredSlots(player, ammoMeta, sampleAmmo, extraData, preferredSlots);
        return true;
    }

    private void grantSuperbWarfareAmmoByExtraData(ItemStack gunStack, int extraData) {
        if (gunStack == null || gunStack.isEmpty() || extraData <= 0) {
            return;
        }
        SuperbWarfareCompatBridge.applyReserveAmmo(gunStack, extraData);
    }

    private int addSuperbWarfareAmmoToConfiguredSlot(ServerPlayer player, ResolvedLoadoutItem item, int amount) {
        if (player == null || item == null || amount <= 0) {
            return 0;
        }
        if (item.entry() == null || item.entry().getExtraData() <= 0) {
            return 0;
        }
        if (item.hotbarSlot() < 0 || item.hotbarSlot() >= player.getInventory().items.size()) {
            return 0;
        }
        ItemStack gunStack = player.getInventory().getItem(item.hotbarSlot());
        if (!SuperbWarfareCompatBridge.isGunItem(gunStack)) {
            return 0;
        }
        int currentReserveAmmo = SuperbWarfareCompatBridge.getReserveAmmo(gunStack);
        int targetReserveAmmo = Math.max(0, item.entry().getExtraData());
        int missing = Math.max(0, targetReserveAmmo - currentReserveAmmo);
        if (missing <= 0) {
            return 0;
        }
        int added = Math.min(amount, missing);
        return SuperbWarfareCompatBridge.applyReserveAmmo(gunStack, currentReserveAmmo + added) ? added : 0;
    }

    private int addTaczAmmoToPreferredSlots(ServerPlayer player, TaczAmmoMeta ammoMeta, ItemStack sampleAmmoStack, int amount, int[] preferredSlots) {
        return grantService.addTaczAmmoToPreferredSlots(
            player,
            ammoMeta == null ? null : new RoomLoadoutGrantService.TaczAmmoMeta(ammoMeta.ammoId(), ammoMeta.stackSize()),
            sampleAmmoStack,
            amount,
            preferredSlots
        );
    }

    private int countAmmoInInventory(ServerPlayer player, TaczAmmoMeta ammoMeta) {
        if (player == null || ammoMeta == null || ammoMeta.ammoId() == null) {
            return 0;
        }
        ItemStack sampleAmmo = createTaczAmmoStack(ammoMeta.ammoId(), 1);
        if (sampleAmmo.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack != null && !stack.isEmpty() && ItemStack.isSameItemSameTags(stack, sampleAmmo)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private LoadoutAmmoContext resolveLoadoutAmmoContext(
            ServerPlayer player,
            CustomLoadoutSlot slot,
            int hotbarSlot,
            int preferredStart,
            int preferredEnd
    ) {
        if (player == null || slot == null) {
            return null;
        }
        ConquestDataManager dataManager = ConquestDataManager.of(server);
        EquipmentDataStore equipmentDataHandler = dataManager.equipmentData();
        PlayerDataStore playerDataHandler = dataManager.playerData();
        EquipmentDataModel equipmentData = equipmentDataHandler.getData();
        if (equipmentData == null) {
            return null;
        }
        if (CustomLoadoutService.sanitizePlayerSelection(player, equipmentData, null, false, allowsLockedWeaponTrial(player))) {
            equipmentData = equipmentDataHandler.getData();
        }
        PlayerDataModel playerData = playerDataHandler.getPlayerData(player.getUUID());
        int playerLevel = PlayerLevelService.getEffectiveLevel(player);
        RoomRuntimeContext roomContext = resolveRoomRuntimeContext(player);
        ActiveLoadoutSelection selection = resolveActiveLoadoutSelection(
            roomContext,
            equipmentData,
            playerData,
            player,
            resolveRoomTeamId(roomContext, player),
            playerLevel,
            false,
            false,
            false
        );
        EquipmentDataModel.EquipmentEntry selectedEntry = selection.entriesBySlot().get(slot);

        int targetAmmo = selectedEntry == null ? 0 : Math.max(0, selectedEntry.getExtraData());
        ItemStack hotbarStack = (hotbarSlot >= 0 && hotbarSlot < player.getInventory().items.size())
                ? player.getInventory().getItem(hotbarSlot)
                : ItemStack.EMPTY;
        ItemStack fallbackLoadoutGun = selectedEntry == null ? ItemStack.EMPTY : deserializeEquipmentItem(selectedEntry.getItemSnbt());
        ItemStack sourceGun = !hotbarStack.isEmpty() ? hotbarStack : fallbackLoadoutGun;
        if (sourceGun.isEmpty()) {
            return null;
        }
        TaczAmmoMeta ammoMeta = resolveTaczAmmoMeta(sourceGun);
        if (ammoMeta == null || ammoMeta.ammoId() == null || ammoMeta.stackSize() <= 0) {
            return null;
        }
        return new LoadoutAmmoContext(slot, targetAmmo, ammoMeta, buildSlotRange(preferredStart, preferredEnd));
    }

    private ActiveLoadoutSelection resolveActiveLoadoutSelection(
        RoomRuntimeContext roomContext,
        EquipmentDataModel equipmentData,
        PlayerDataModel playerData,
        ServerPlayer player,
        RoomTeamId teamId,
        int playerLevel,
        boolean refreshRandomSelection,
        boolean notifyPlayer,
        boolean forceRandomSelection
    ) {
        if (equipmentData == null || player == null) {
            return new ActiveLoadoutSelection(PlayerClassType.defaultType(), Map.of(), false, false, false);
        }
        Map<String, String> stored = roomContext == null || roomContext.state() == null ? null
            : roomContext.state().getRandomizedLoadoutSelectionIdsByPlayerSlot().get(player.getUUID());
        boolean botSelection = forceRandomSelection || (!refreshRandomSelection && BotLoadoutWeights.isBotSelection(stored));
        if (botSelection || isRandomizedLoadoutEnabled(roomContext)) {
            return resolveRandomizedLoadoutSelection(roomContext, equipmentData, player, teamId,
                refreshRandomSelection, notifyPlayer, botSelection);
        }
        PlayerClassType selectedClassType = CustomLoadoutService.resolveCurrentClass(playerData);
        ActiveLoadoutSelection selection = resolveManualLoadoutSelectionForClass(
            equipmentData,
            playerData,
            selectedClassType,
            playerLevel,
            false,
            // GD656Mods: 本房间开启"忽略枪械等级"时, 手动配装也允许未解锁的武器槽装备
            RoomFixedLoadoutRules.ignoresGunLevel(roomContext == null ? null : roomContext.room())
        );
        return applyRoomLoadoutRestrictions(roomContext, equipmentData, player, teamId, selection, notifyPlayer);
    }

    private ActiveLoadoutSelection resolveManualLoadoutSelectionForClass(
        EquipmentDataModel equipmentData,
        PlayerDataModel playerData,
        PlayerClassType classType,
        int playerLevel,
        boolean classForcedByRoom,
        boolean allowLockedWeapons
    ) {
        if (equipmentData == null || classType == null) {
            return new ActiveLoadoutSelection(PlayerClassType.defaultType(), Map.of(), false, false, classForcedByRoom);
        }
        Map<CustomLoadoutSlot, EquipmentDataModel.EquipmentEntry> entriesBySlot = new EnumMap<>(CustomLoadoutSlot.class);
        boolean playerDataChanged = false;
        for (CustomLoadoutSlot slot : CustomLoadoutSlot.values()) {
            String selectedId = CustomLoadoutService.getSelectedIdForClassSlot(playerData, classType, slot);
            EquipmentDataModel.EquipmentEntry selectedEntry = equipmentData.getEquipmentById().get(selectedId);
            // GD656Mods: 房间开启"忽略枪械等级"时武器槽的未解锁装备照常发放(否则玩家选了"试用"武器仍会被换成默认)
            boolean lockedAllowed = allowLockedWeapons && CustomLoadoutService.isWeaponSlot(slot);
            boolean valid = selectedEntry != null
                && selectedEntry.getSlot() == slot.getIndex()
                && (lockedAllowed || CustomLoadoutService.isEntryUnlocked(selectedEntry, playerLevel))
                && CustomLoadoutService.isEntryAvailableForClass(selectedEntry, classType);
            if (!valid) {
                String fallbackId = CustomLoadoutService.resolveFallbackIdForClassSlot(equipmentData, classType, slot, playerLevel);
                if (fallbackId == null || fallbackId.isBlank()) {
                    if (!selectedId.isBlank()) {
                        CustomLoadoutService.setSelectedIdForClassSlot(playerData, classType, slot, "");
                        playerDataChanged = true;
                    }
                    continue;
                }
                selectedEntry = equipmentData.getEquipmentById().get(fallbackId);
                CustomLoadoutService.setSelectedIdForClassSlot(playerData, classType, slot, fallbackId);
                playerDataChanged = true;
                if (selectedEntry == null || selectedEntry.getSlot() != slot.getIndex()) {
                    continue;
                }
            }
            entriesBySlot.put(slot, selectedEntry);
        }
        return new ActiveLoadoutSelection(classType, entriesBySlot, false, playerDataChanged, classForcedByRoom);
    }

    private ActiveLoadoutSelection resolveRandomizedLoadoutSelection(
        RoomRuntimeContext roomContext,
        EquipmentDataModel equipmentData,
        ServerPlayer player,
        RoomTeamId teamId,
        boolean refreshRandomSelection,
        boolean notifyPlayer,
        boolean botWeighted
    ) {
        RunningRuntimeState state = roomContext == null ? null : roomContext.state();
        if (state == null || equipmentData == null || player == null) {
            return new ActiveLoadoutSelection(PlayerClassType.defaultType(), Map.of(), true, false, false);
        }
        UUID playerId = player.getUUID();
        if (!refreshRandomSelection) {
            Map<String, String> stored = state.getRandomizedLoadoutSelectionIdsByPlayerSlot().get(playerId);
            ActiveLoadoutSelection existing = resolveStoredRandomizedLoadoutSelection(
                roomContext, equipmentData, playerId, teamId, botWeighted);
            if (!existing.entriesBySlot().isEmpty()
                || (botWeighted && BotLoadoutWeights.isBotSelection(stored)
                    && PlayerClassType.fromInput(state.getRandomizedLoadoutClassKeysByPlayer().get(playerId)) != null)) {
                return applyRoomLoadoutRestrictions(roomContext, equipmentData, player, teamId, existing, notifyPlayer);
            }
        }
        List<PlayerClassType> candidates = new ArrayList<>();
        List<PlayerClassType> fullCoverageClasses = new ArrayList<>();
        List<PlayerClassType> partialCoverageClasses = new ArrayList<>();
        for (PlayerClassType classType : PlayerClassType.values()) {
            int coveredSlots = 0;
            for (CustomLoadoutSlot slot : CustomLoadoutSlot.values()) {
                if (!listRandomSelectableIds(roomContext, equipmentData, teamId, classType, slot).isEmpty()) {
                    coveredSlots++;
                }
            }
            if (coveredSlots > 0) {
                candidates.add(classType);
            }
            if (coveredSlots >= CustomLoadoutSlot.values().length) {
                fullCoverageClasses.add(classType);
            } else if (coveredSlots > 0) {
                partialCoverageClasses.add(classType);
            }
        }
        if (!botWeighted) {
            candidates = !fullCoverageClasses.isEmpty() ? fullCoverageClasses : partialCoverageClasses;
        }
        if (candidates.isEmpty()) {
            if (botWeighted) {
                Map<String, String> emptySelection = new LinkedHashMap<>();
                BotLoadoutWeights.mark(emptySelection);
                state.getRandomizedLoadoutClassKeysByPlayer().put(playerId, PlayerClassType.defaultType().getKey());
                state.getRandomizedLoadoutSelectionIdsByPlayerSlot().put(playerId, emptySelection);
                LOG.warn("Bot 随机配装没有可用候选: room={} bot={} team={}",
                    roomContext.room() == null ? "" : roomContext.room().roomId(), player.getGameProfile().getName(), teamId);
                return new ActiveLoadoutSelection(PlayerClassType.defaultType(), Map.of(), true, false, false);
            }
            state.getRandomizedLoadoutClassKeysByPlayer().remove(playerId);
            state.getRandomizedLoadoutSelectionIdsByPlayerSlot().remove(playerId);
            return new ActiveLoadoutSelection(PlayerClassType.defaultType(), Map.of(), true, false, false);
        }
        PlayerClassType chosenClass = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        Map<CustomLoadoutSlot, EquipmentDataModel.EquipmentEntry> entriesBySlot = new EnumMap<>(CustomLoadoutSlot.class);
        Map<String, String> storedSelectionIds = new LinkedHashMap<>();
        if (botWeighted) {
            BotLoadoutWeights.mark(storedSelectionIds);
        }
        for (CustomLoadoutSlot slot : CustomLoadoutSlot.values()) {
            List<String> candidateIds = listRandomSelectableIds(roomContext, equipmentData, teamId, chosenClass, slot);
            if (candidateIds.isEmpty()) {
                EquipmentDataModel.EquipmentEntry fallback = botWeighted
                    ? resolveBotGenericFallback(roomContext, equipmentData, teamId, chosenClass, slot, player)
                    : null;
                if (fallback != null) {
                    entriesBySlot.put(slot, fallback);
                    storedSelectionIds.put(slot.getKey(),
                        CustomLoadoutService.normalizeEquipmentId(fallback.getId()));
                    continue;
                }
                if (botWeighted) {
                    storedSelectionIds.put(slot.getKey(), BotLoadoutWeights.NO_CANDIDATE);
                }
                continue;
            }
            String selectedId = botWeighted
                ? BotLoadoutWeights.select(new ArrayList<>(new LinkedHashSet<>(candidateIds)),
                    id -> botWeight(equipmentData, id), ThreadLocalRandom.current())
                : candidateIds.get(ThreadLocalRandom.current().nextInt(candidateIds.size()));
            if (selectedId == null) {
                storedSelectionIds.put(slot.getKey(), BotLoadoutWeights.NO_CANDIDATE);
                LOG.warn("Bot 随机配装槽位无正权重候选: room={} bot={} team={} class={} slot={}",
                    roomContext.room() == null ? "" : roomContext.room().roomId(), player.getGameProfile().getName(),
                    teamId, chosenClass.getKey(), slot.getKey());
                continue;
            }
            if (CustomLoadoutService.isReservedEmptyEquipmentId(selectedId)) {
                storedSelectionIds.put(slot.getKey(), CustomLoadoutService.EMPTY_EQUIPMENT_ID);
                continue;
            }
            EquipmentDataModel.EquipmentEntry selectedEntry = equipmentData.getEquipmentById().get(CustomLoadoutService.normalizeEquipmentId(selectedId));
            if (selectedEntry == null) {
                continue;
            }
            entriesBySlot.put(slot, selectedEntry);
            storedSelectionIds.put(slot.getKey(), CustomLoadoutService.normalizeEquipmentId(selectedEntry.getId()));
        }
        state.getRandomizedLoadoutClassKeysByPlayer().put(playerId, chosenClass.getKey());
        state.getRandomizedLoadoutSelectionIdsByPlayerSlot().put(playerId, storedSelectionIds);
        return applyRoomLoadoutRestrictions(roomContext, equipmentData, player, teamId, new ActiveLoadoutSelection(chosenClass, entriesBySlot, true, false, false), notifyPlayer);
    }

    private static int botWeight(EquipmentDataModel data, String id) {
        if (CustomLoadoutService.isReservedEmptyEquipmentId(id)) {
            return 1;
        }
        EquipmentDataModel.EquipmentEntry entry = data.getEquipmentById().get(CustomLoadoutService.normalizeEquipmentId(id));
        return entry == null ? 0 : entry.getBotWeight();
    }

    private EquipmentDataModel.EquipmentEntry resolveBotGenericFallback(
        RoomRuntimeContext roomContext,
        EquipmentDataModel equipmentData,
        RoomTeamId teamId,
        PlayerClassType classType,
        CustomLoadoutSlot slot,
        ServerPlayer player
    ) {
        RoomDefinition room = roomContext == null ? null : roomContext.room();
        if (room != null && RoomFixedLoadoutRules.hasRestriction(room, teamId, slot)) {
            return RoomFixedLoadoutRules.resolveFallbackEntry(
                room, equipmentData, teamId, slot,
                PlayerLevelService.getEffectiveLevel(player), true, classType);
        }
        List<String> genericIds = new ArrayList<>();
        for (EquipmentDataModel.EquipmentEntry entry : CustomLoadoutService.listEntriesBySlot(equipmentData, slot)) {
            if (entry == null || entry.getId() == null || entry.getItemSnbt() == null
                || entry.getItemSnbt().isBlank()
                || !PlayerClassType.parseAvailableDigits(entry.getAvailableClasses()).isEmpty()) {
                continue;
            }
            genericIds.add(CustomLoadoutService.normalizeEquipmentId(entry.getId()));
        }
        String selected = BotLoadoutWeights.select(genericIds,
            id -> botWeight(equipmentData, id), ThreadLocalRandom.current());
        return selected == null ? null : equipmentData.getEquipmentById().get(selected);
    }

    private ActiveLoadoutSelection resolveStoredRandomizedLoadoutSelection(
        RoomRuntimeContext roomContext,
        EquipmentDataModel equipmentData,
        UUID playerId,
        RoomTeamId teamId,
        boolean botWeighted
    ) {
        RunningRuntimeState state = roomContext == null ? null : roomContext.state();
        if (state == null || equipmentData == null || playerId == null) {
            return new ActiveLoadoutSelection(PlayerClassType.defaultType(), Map.of(), true, false, false);
        }
        PlayerClassType classType = PlayerClassType.fromInput(state.getRandomizedLoadoutClassKeysByPlayer().get(playerId));
        Map<String, String> storedIds = state.getRandomizedLoadoutSelectionIdsByPlayerSlot().get(playerId);
        if (classType == null || storedIds == null || storedIds.isEmpty()) {
            return new ActiveLoadoutSelection(PlayerClassType.defaultType(), Map.of(), true, false, false);
        }
        Map<CustomLoadoutSlot, EquipmentDataModel.EquipmentEntry> entriesBySlot = new EnumMap<>(CustomLoadoutSlot.class);
        for (CustomLoadoutSlot slot : CustomLoadoutSlot.values()) {
            String selectedId = CustomLoadoutService.normalizeEquipmentId(storedIds.get(slot.getKey()));
            if (selectedId.isBlank() || BotLoadoutWeights.isDisabledSlot(storedIds, slot.getKey())) {
                continue;
            }
            if (CustomLoadoutService.isReservedEmptyEquipmentId(selectedId)) {
                continue;
            }
            EquipmentDataModel.EquipmentEntry entry = equipmentData.getEquipmentById().get(selectedId);
            boolean restrictedBotSlot = botWeighted && roomContext.room() != null
                && RoomFixedLoadoutRules.hasRestriction(roomContext.room(), teamId, slot);
            if (entry == null
                || entry.getSlot() != slot.getIndex()
                || (restrictedBotSlot && !RoomFixedLoadoutRules.allowsEntryId(roomContext.room(), teamId, slot, selectedId))
                || !(restrictedBotSlot ? RoomFixedLoadoutRules.allowsEntryForClass(roomContext.room(), entry, classType)
                    : CustomLoadoutService.isEntryAvailableForClass(entry, classType))) {
                if (botWeighted) {
                    continue;
                }
                return new ActiveLoadoutSelection(PlayerClassType.defaultType(), Map.of(), true, false, false);
            }
            entriesBySlot.put(slot, entry);
        }
        return new ActiveLoadoutSelection(classType, entriesBySlot, true, false, false);
    }

    private boolean isRandomizedLoadoutEnabled(RoomRuntimeContext roomContext) {
        return roomContext != null
            && roomContext.room() != null
            && roomContext.state() != null
            && roomContext.room().commonConfig().enableRandomLoadout();
    }

    private boolean isGadgetSlotDisabled(RoomDefinition room, CustomLoadoutSlot slot) {
        return room != null
            && room.commonConfig().forceDisableGadgets()
            && (slot == CustomLoadoutSlot.GADGET_1
                || slot == CustomLoadoutSlot.GADGET_2
                || slot == CustomLoadoutSlot.THROWABLE);
    }

    private ActiveLoadoutSelection applyRoomLoadoutRestrictions(
        RoomRuntimeContext roomContext,
        EquipmentDataModel equipmentData,
        ServerPlayer player,
        RoomTeamId teamId,
        ActiveLoadoutSelection selection,
        boolean notifyPlayer
    ) {
        if (selection == null || roomContext == null || roomContext.room() == null) {
            return selection;
        }

        PlayerClassType classType = selection.classType();
        Map<CustomLoadoutSlot, EquipmentDataModel.EquipmentEntry> entries = new EnumMap<>(CustomLoadoutSlot.class);
        entries.putAll(selection.entriesBySlot());
        Map<String, String> stored = roomContext.state() == null || player == null ? null
            : roomContext.state().getRandomizedLoadoutSelectionIdsByPlayerSlot().get(player.getUUID());
        // Bot entries were already checked against the room rules when selected or restored.
        // The regular fallback is unweighted and must never refill a Bot's empty slot.
        if (selection.randomized() && BotLoadoutWeights.isBotSelection(stored)) {
            return selection;
        }
        for (CustomLoadoutSlot slot : CustomLoadoutSlot.values()) {
            if (!RoomFixedLoadoutRules.hasRestriction(roomContext.room(), teamId, slot)) {
                continue;
            }
            EquipmentDataModel.EquipmentEntry resolvedEntry = resolveRoomRestrictedEntry(
                roomContext,
                equipmentData,
                player,
                teamId,
                classType,
                slot,
                entries.get(slot),
                selection.randomized()
            );
            if (resolvedEntry == null) {
                entries.remove(slot);
            } else {
                entries.put(slot, resolvedEntry);
            }
        }

        return new ActiveLoadoutSelection(classType, entries, selection.randomized(), selection.playerDataChanged(), selection.classForcedByRoom());
    }

    private EquipmentDataModel.EquipmentEntry resolveRoomRestrictedEntry(
        RoomRuntimeContext roomContext,
        EquipmentDataModel equipmentData,
        ServerPlayer player,
        RoomTeamId teamId,
        PlayerClassType classType,
        CustomLoadoutSlot slot,
        EquipmentDataModel.EquipmentEntry currentEntry,
        boolean randomizedSelection
    ) {
        if (roomContext == null || roomContext.room() == null || equipmentData == null || slot == null) {
            return currentEntry;
        }
        RoomDefinition room = roomContext.room();
        if (!RoomFixedLoadoutRules.hasRestriction(room, teamId, slot)) {
            return currentEntry;
        }
        int playerLevel = player == null ? 0 : PlayerLevelService.getEffectiveLevel(player);
        if (!randomizedSelection) {
            String roomSelectedId = CustomLoadoutService.getSelectedIdForRoomSlot(
                roomContext.state(),
                player == null ? null : player.getUUID(),
                classType,
                slot
            );
            if (!roomSelectedId.isBlank()) {
                if (CustomLoadoutService.isReservedEmptyEquipmentId(roomSelectedId)) {
                    return RoomFixedLoadoutRules.allowsEmpty(room, teamId, slot)
                        ? null
                        : resolveRoomRestrictionFallback(roomContext, player, teamId, classType, slot, equipmentData, playerLevel, false);
                }
                EquipmentDataModel.EquipmentEntry roomSelectedEntry = equipmentData.getEquipmentById().get(roomSelectedId);
                // GD656Mods: 房间开启"忽略枪械等级"时, 武器槽的未解锁装备也算有效选择
                boolean lockedAllowed = RoomFixedLoadoutRules.ignoresGunLevel(room) && CustomLoadoutService.isWeaponSlot(slot);
                if (roomSelectedEntry != null
                    && roomSelectedEntry.getSlot() == slot.getIndex()
                    && (lockedAllowed || CustomLoadoutService.isEntryUnlocked(roomSelectedEntry, playerLevel))
                    // GD656Mods: 房间关掉"忽略兵种限制"时, 手动选的房间配装同样要受兵种约束
                    && RoomFixedLoadoutRules.allowsEntryForClass(room, roomSelectedEntry, classType)
                    && RoomFixedLoadoutRules.allowsEntryId(room, teamId, slot, roomSelectedId)) {
                    return roomSelectedEntry;
                }
                CustomLoadoutService.setSelectedIdForRoomSlot(roomContext.state(), player == null ? null : player.getUUID(), classType, slot, "");
            }
        }
        String currentId = currentEntry == null ? "" : CustomLoadoutService.normalizeEquipmentId(currentEntry.getId());
        if (!currentId.isBlank()
            // GD656Mods: 沿用当前装备时同样要满足兵种可见性
            && RoomFixedLoadoutRules.allowsEntryForClass(room, currentEntry, classType)
            && RoomFixedLoadoutRules.allowsEntryId(room, teamId, slot, currentId)) {
            return currentEntry;
        }
        return resolveRoomRestrictionFallback(roomContext, player, teamId, classType, slot, equipmentData, playerLevel, randomizedSelection);
    }

    private EquipmentDataModel.EquipmentEntry resolveRoomRestrictionFallback(
        RoomRuntimeContext roomContext,
        ServerPlayer player,
        RoomTeamId teamId,
        PlayerClassType classType,
        CustomLoadoutSlot slot,
        EquipmentDataModel equipmentData,
        int playerLevel,
        boolean ignoreUnlockLevel
    ) {
        RoomDefinition room = roomContext == null ? null : roomContext.room();
        EquipmentDataModel.EquipmentEntry fallbackEntry = RoomFixedLoadoutRules.resolveFallbackEntry(room, equipmentData, teamId, slot, playerLevel, ignoreUnlockLevel, classType);
        if (fallbackEntry != null) {
            return fallbackEntry;
        }
        return RoomFixedLoadoutRules.allowsEmpty(room, teamId, slot) ? null : null;
    }

    private List<String> listRandomSelectableIds(
        RoomRuntimeContext roomContext,
        EquipmentDataModel equipmentData,
        RoomTeamId teamId,
        PlayerClassType classType,
        CustomLoadoutSlot slot
    ) {
        if (equipmentData == null || classType == null || slot == null) {
            return List.of();
        }
        if (roomContext != null && roomContext.room() != null && RoomFixedLoadoutRules.hasRestriction(roomContext.room(), teamId, slot)) {
            List<String> ids = new ArrayList<>();
            for (String allowedId : RoomFixedLoadoutRules.idsForTeamSlot(roomContext.room(), teamId, slot)) {
                if (CustomLoadoutService.isReservedEmptyEquipmentId(allowedId)) {
                    ids.add(CustomLoadoutService.EMPTY_EQUIPMENT_ID);
                    continue;
                }
                EquipmentDataModel.EquipmentEntry entry = equipmentData.getEquipmentById().get(CustomLoadoutService.normalizeEquipmentId(allowedId));
                // GD656Mods: 限定槽位默认忽略兵种限制(历史行为); 房间关掉该开关时才按兵种过滤
                if (entry != null && entry.getSlot() == slot.getIndex()
                    && RoomFixedLoadoutRules.allowsEntryForClass(roomContext.room(), entry, classType)) {
                    ids.add(CustomLoadoutService.normalizeEquipmentId(entry.getId()));
                }
            }
            return ids;
        }
        List<String> ids = new ArrayList<>();
        for (EquipmentDataModel.EquipmentEntry entry : CustomLoadoutService.listEntriesByClassAndSlot(equipmentData, classType, slot)) {
            if (entry == null) {
                continue;
            }
            String normalizedId = CustomLoadoutService.normalizeEquipmentId(entry.getId());
            if (!normalizedId.isBlank()) {
                ids.add(normalizedId);
            }
        }
        return ids;
    }

    private boolean isRandomizedAttachmentEnabled(RoomRuntimeContext roomContext) {
        return roomContext != null
            && roomContext.room() != null
            && roomContext.state() != null
            && roomContext.room().commonConfig().enableRandomAttachments();
    }

    private int[] buildSlotRange(int startInclusive, int endInclusive) {
        if (endInclusive < startInclusive) {
            return new int[0];
        }
        int[] result = new int[endInclusive - startInclusive + 1];
        for (int i = 0; i < result.length; i++) {
            result[i] = startInclusive + i;
        }
        return result;
    }

    private int[] resolveOtherGunAmmoSlots(CustomLoadoutSlot slot) {
        if (slot == null) {
            return new int[0];
        }
        int mappedSlot = OTHER_GUN_AMMO_ROW_START + Math.max(0, slot.getIndex() - 3);
        if (mappedSlot > OTHER_GUN_AMMO_ROW_END) {
            return new int[0];
        }
        return new int[]{mappedSlot};
    }

    private TaczAmmoMeta resolveTaczAmmoMeta(ItemStack gunStack) {
        RoomLoadoutGrantService.TaczAmmoMeta ammoMeta = grantService.resolveTaczAmmoMeta(gunStack);
        return ammoMeta == null ? null : new TaczAmmoMeta(ammoMeta.ammoId(), ammoMeta.stackSize());
    }

    private ItemStack createTaczAmmoStack(ResourceLocation ammoId, int count) {
        return grantService.createTaczAmmoStack(ammoId, count);
    }

    private ItemStack placeLoadoutItem(ServerPlayer player, CustomLoadoutSlot slot, ItemStack stack) {
        if (player == null || slot == null || stack == null || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        int targetSlot = getHotbarSlot(slot);
        if (targetSlot >= 0 && targetSlot < player.getInventory().items.size()) {
            player.getInventory().setItem(targetSlot, stack.copy());
            return player.getInventory().getItem(targetSlot);
        }
        player.getInventory().add(stack.copy());
        return stack;
    }

    private boolean removeTotems(ServerPlayer player) {
        return grantService.removeTotems(player);
    }

    private void moveConfiguredTotemToOffhand(ServerPlayer player) {
        grantService.moveConfiguredTotemToOffhand(player);
    }

    private RoomDefinition resolvePlayerRoom(ServerPlayer player) {
        return resolveRoomRuntimeContext(player).room();
    }

    private RoomRuntimeContext resolveRoomRuntimeContext(ServerPlayer player) {
        if (player == null || player.server == null) {
            return RoomRuntimeContext.EMPTY;
        }
        RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(player.server);
        String roomId = manager.findPlayerRoomId(player.getUUID()).orElse(null);
        if (roomId == null || roomId.isBlank()) {
            return RoomRuntimeContext.EMPTY;
        }
        RoomDefinition room = manager.findRoom(roomId).orElse(null);
        RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
        return new RoomRuntimeContext(room, state);
    }

    private RoomTeamId resolveRoomTeamId(RoomRuntimeContext roomContext, ServerPlayer player) {
        if (roomContext == null || roomContext.state() == null || player == null) {
            return null;
        }
        return roomContext.state().getRoomTeams().get(player.getUUID());
    }

    private ItemStack createRandomRoomGoatHorn(ServerPlayer player) {
        if (player == null || player.server == null || ROOM_GOAT_HORN_VARIANTS.isEmpty()) {
            return ItemStack.EMPTY;
        }
        Registry<Instrument> instrumentRegistry = player.server.registryAccess().registryOrThrow(Registries.INSTRUMENT);
        ResourceKey<Instrument> selectedKey = ROOM_GOAT_HORN_VARIANTS.get(player.getRandom().nextInt(ROOM_GOAT_HORN_VARIANTS.size()));
        Holder.Reference<Instrument> selectedInstrument = instrumentRegistry.getHolder(selectedKey).orElse(null);
        if (selectedInstrument == null) {
            return new ItemStack(Items.GOAT_HORN);
        }
        return InstrumentItem.create(Items.GOAT_HORN, selectedInstrument);
    }

    private int getHotbarSlot(CustomLoadoutSlot slot) {
        if (slot == null) {
            return -1;
        }
        return switch (slot) {
            case PRIMARY_WEAPON -> PRIMARY_WEAPON_HOTBAR_SLOT;
            case SECONDARY_WEAPON -> SECONDARY_WEAPON_HOTBAR_SLOT;
            case MELEE -> MELEE_HOTBAR_SLOT;
            case GADGET_1 -> GADGET_1_HOTBAR_SLOT;
            case GADGET_2 -> GADGET_2_HOTBAR_SLOT;
            case THROWABLE -> THROWABLE_HOTBAR_SLOT;
            default -> -1;
        };
    }

    public record AmmoSupplyResult(int totalAdded, int slotIndex) {
        public static final AmmoSupplyResult EMPTY = new AmmoSupplyResult(0, -1);
    }

    /** 快捷栏武器补给上下文: kind=tacz/sbw, type=tacz 类型字符串, preferredSlots 为 null 表示 sbw */
    private record HotbarWeapon(
        int hotbarSlot,
        String kind,
        String type,
        TaczAmmoMeta ammoMeta,
        int targetAmmo,
        int currentAmmo,
        int[] preferredSlots
    ) {
    }

    private record LoadoutAmmoContext(
            CustomLoadoutSlot slot,
            int targetAmmo,
            TaczAmmoMeta ammoMeta,
            int[] preferredSlots
    ) {
    }

    private record TaczAmmoMeta(ResourceLocation ammoId, int stackSize) {
    }

    private record PreparedLoadoutStack(ItemStack stack, boolean playerDataChanged) {
    }

    private record ActiveLoadoutSelection(
        PlayerClassType classType,
        Map<CustomLoadoutSlot, EquipmentDataModel.EquipmentEntry> entriesBySlot,
        boolean randomized,
        boolean playerDataChanged,
        boolean classForcedByRoom
    ) {
    }

    private record RoomRuntimeContext(RoomDefinition room, RunningRuntimeState state) {
        private static final RoomRuntimeContext EMPTY = new RoomRuntimeContext(null, null);
    }

    public record ResolvedLoadoutItem(
        CustomLoadoutSlot slot,
        int hotbarSlot,
        EquipmentDataModel.EquipmentEntry entry,
        ItemStack configuredStack
    ) {
    }

    private record AmmoBoxBlockedState(
        Map<Integer, ItemStack> slotSnapshots,
        ItemStack offhandSnapshot,
        boolean blockTotemOffhandAutoMove
    ) {
        private static AmmoBoxBlockedState empty() {
            return new AmmoBoxBlockedState(Map.of(), ItemStack.EMPTY, false);
        }
    }
}
