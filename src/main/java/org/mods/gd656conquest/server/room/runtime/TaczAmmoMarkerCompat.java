package org.mods.gd656conquest.server.room.runtime;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;
import java.util.Optional;

/** Optional TaCZ access; method metadata is stable, but gun data is read afresh. */
final class TaczAmmoMarkerCompat {
    private static final Method GET_GUN = method(
        loadClass("com.tacz.guns.api.item.IGun"), "getIGunOrNull", ItemStack.class);
    private static final Method GET_GUN_INDEX = method(
        loadClass("com.tacz.guns.api.TimelessAPI"), "getCommonGunIndex", ResourceLocation.class);
    private static final Class<?> BUILDER_CLASS = loadClass("com.tacz.guns.api.item.builder.AmmoItemBuilder");
    private static final Method CREATE = method(BUILDER_CLASS, "create");
    private static final Method SET_ID = method(BUILDER_CLASS, "setId", ResourceLocation.class);
    private static final Method SET_COUNT = method(BUILDER_CLASS, "setCount", int.class);
    private static final Method BUILD = method(BUILDER_CLASS, "build");

    private record GunMethods(Method useDummyAmmo, Method getDummyAmmoAmount, Method getGunId) {}
    private record DataMethod(Method method) {}

    private static final ClassValue<GunMethods> GUN_METHODS = new ClassValue<>() {
        @Override
        protected GunMethods computeValue(Class<?> type) {
            return new GunMethods(
                method(type, "useDummyAmmo", ItemStack.class),
                method(type, "getDummyAmmoAmount", ItemStack.class),
                method(type, "getGunId", ItemStack.class)
            );
        }
    };
    private static final ClassValue<DataMethod> GUN_DATA = new ClassValue<>() {
        @Override
        protected DataMethod computeValue(Class<?> type) {
            return new DataMethod(method(type, "getGunData"));
        }
    };
    private static final ClassValue<DataMethod> AMMO_ID = new ClassValue<>() {
        @Override
        protected DataMethod computeValue(Class<?> type) {
            return new DataMethod(method(type, "getAmmoId"));
        }
    };

    private TaczAmmoMarkerCompat() {
    }

    static boolean needsAmmo(ServerPlayer player) {
        return player != null && (isReserveEmpty(player, 0) || isReserveEmpty(player, 1));
    }

    private static boolean isReserveEmpty(ServerPlayer player, int slot) {
        if (slot < 0 || slot >= player.getInventory().items.size() || GET_GUN == null) {
            return false;
        }
        ItemStack weapon = player.getInventory().items.get(slot);
        if (weapon == null || weapon.isEmpty()) {
            return false;
        }
        try {
            Object gun = GET_GUN.invoke(null, weapon);
            if (gun == null) {
                return false;
            }
            GunMethods methods = GUN_METHODS.get(gun.getClass());
            int dummyAmmo = dummyAmmo(methods, gun, weapon);
            return dummyAmmo + reserveAmmo(player, methods, gun, weapon) <= 0;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static int dummyAmmo(GunMethods methods, Object gun, ItemStack weapon) {
        try {
            if (methods.useDummyAmmo() != null && methods.getDummyAmmoAmount() != null
                && Boolean.TRUE.equals(methods.useDummyAmmo().invoke(gun, weapon))) {
                Object amount = methods.getDummyAmmoAmount().invoke(gun, weapon);
                if (amount instanceof Integer value) {
                    return Math.max(0, value);
                }
            }
        } catch (Exception ignored) {
        }
        return 0;
    }

    private static int reserveAmmo(ServerPlayer player, GunMethods methods, Object gun, ItemStack weapon) {
        try {
            if (methods.getGunId() == null || GET_GUN_INDEX == null || CREATE == null
                || SET_ID == null || SET_COUNT == null || BUILD == null) {
                return 0;
            }
            Object gunId = methods.getGunId().invoke(gun, weapon);
            if (!(gunId instanceof ResourceLocation)) {
                return 0;
            }
            Object optional = GET_GUN_INDEX.invoke(null, gunId);
            if (!(optional instanceof Optional<?> index) || index.isEmpty()) {
                return 0;
            }
            Object gunIndex = index.get();
            Method getData = GUN_DATA.get(gunIndex.getClass()).method();
            Object data = getData == null ? null : getData.invoke(gunIndex);
            if (data == null) {
                return 0;
            }
            Method getAmmoId = AMMO_ID.get(data.getClass()).method();
            Object ammoId = getAmmoId == null ? null : getAmmoId.invoke(data);
            if (!(ammoId instanceof ResourceLocation)) {
                return 0;
            }
            Object builder = CREATE.invoke(null);
            builder = SET_ID.invoke(builder, ammoId);
            builder = SET_COUNT.invoke(builder, 1);
            Object built = BUILD.invoke(builder);
            if (!(built instanceof ItemStack sample)) {
                return 0;
            }
            int total = 0;
            for (ItemStack stack : player.getInventory().items) {
                if (stack != null && !stack.isEmpty() && ItemStack.isSameItemSameTags(stack, sample)) {
                    total += stack.getCount();
                }
            }
            return total;
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static Class<?> loadClass(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException | SecurityException | LinkageError ignored) {
            return null;
        }
    }

    private static Method method(Class<?> type, String name, Class<?>... arguments) {
        if (type == null) {
            return null;
        }
        try {
            return type.getMethod(name, arguments);
        } catch (NoSuchMethodException | SecurityException | LinkageError ignored) {
            return null;
        }
    }
}
