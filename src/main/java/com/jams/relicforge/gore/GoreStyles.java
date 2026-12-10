package com.jams.relicforge.gore;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.compat.BetterCombatCompat;
import com.jams.relicforge.core.gore.WoundStyle;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;

import java.lang.reflect.Method;

/**
 * Which {@link WoundStyle} a blow leaves (gore impact pass, section 8; Jams V14/V15 A). A melee blow goes by what's in
 * hand: the item tag {@code relicforge:wound_style/<style>} first (any mod's weapon can be given a look), then its
 * Better Combat weapon category, then its class. Arrows and bolts by the projectile. A relic hit by its delivery, which
 * the cast sets here for the moment its damage lands ({@link #relic}); its element adds the material on the client.
 */
public final class GoreStyles {
    private GoreStyles() {}

    /** The relic delivery whose damage is landing now (server thread; set round the hit by cast.PayloadApplier). */
    public static String relicDelivery;
    public static String relicShape;

    private static final WoundStyle[] STYLES = WoundStyle.values();
    @SuppressWarnings("unchecked")
    private static final TagKey<Item>[] TAGS = new TagKey[STYLES.length];

    static {
        for (WoundStyle s : STYLES) TAGS[s.ordinal()] = TagKey.create(Registries.ITEM, RelicForge.id("wound_style/" + s.key()));
    }

    /** A gun's round landing now (server thread; set round its hit by gun.GunService): its line and whether it went on. */
    public static net.minecraft.world.phys.Vec3 shotFrom, shotDir;
    public static boolean shotThrough;
    public static String shotDelivery;

    /** Runs a gun's hit with its round's line known to the gore (entry where it struck, exit where it went on). */
    public static <T> T shot(net.minecraft.world.phys.Vec3 from, net.minecraft.world.phys.Vec3 dir, boolean through, String delivery,
                             java.util.function.Supplier<T> hit) {
        var f = shotFrom;
        var d = shotDir;
        boolean t = shotThrough;
        String del = shotDelivery;
        shotFrom = from;
        shotDir = dir;
        shotThrough = through;
        shotDelivery = delivery;
        try {
            return hit.get();
        } finally {
            shotFrom = f;
            shotDir = d;
            shotThrough = t;
            shotDelivery = del;
        }
    }

    /** Runs a relic's hit with its delivery known to the gore (so the wound takes its shape). */
    public static <T> T relic(String delivery, String shape, java.util.function.Supplier<T> hit) {
        String d = relicDelivery, s = relicShape;
        relicDelivery = delivery;
        relicShape = shape;
        try {
            return hit.get();
        } finally {
            relicDelivery = d;
            relicShape = s;
        }
    }

    /** The style of a blow, and the swing angle (0..255 a half turn) written into {@code angle[0]}. */
    public static WoundStyle of(DamageSource src, RandomSource random, int[] angle) {
        angle[0] = random.nextInt(256);
        if (shotFrom != null) {
            WoundStyle s = shotDelivery == null ? null : WoundStyle.forDelivery(shotDelivery, "");
            return s == WoundStyle.BORE ? s : WoundStyle.BULLET;
        }
        if (relicDelivery != null) {
            WoundStyle s = WoundStyle.forDelivery(relicDelivery, relicShape);
            return s == null ? WoundStyle.FAMILY : s;
        }
        Entity direct = src.getDirectEntity();
        if (direct instanceof ThrownTrident) return WoundStyle.TRIDENT;
        if (direct instanceof AbstractArrow arrow) return arrow.shotFromCrossbow() ? WoundStyle.BOLT : WoundStyle.ARROW;
        if (!GoreFamilies.melee(src) || !(direct instanceof LivingEntity attacker)) return WoundStyle.FAMILY;
        ItemStack held = attacker.getMainHandItem();
        if (held.isEmpty()) {
            if (attacker instanceof Player || attacker instanceof Zombie || attacker instanceof AbstractIllager || attacker instanceof AbstractPiglin) {
                return WoundStyle.BRUISE;
            }
            return WoundStyle.BITE;
        }
        for (WoundStyle s : STYLES) {
            if (s != WoundStyle.FAMILY && held.is(TAGS[s.ordinal()])) return s;
        }
        if (BetterCombatCompat.loaded()) {
            String cat = BetterCombat.category(held);
            WoundStyle s = WoundStyle.forCategory(cat);
            if (s != null) {
                if (attacker instanceof Player p) {
                    int a = BetterCombat.swingAngle(p, held);
                    if (a >= 0) angle[0] = a;
                }
                return s;
            }
        }
        Item item = held.getItem();
        if (item instanceof SwordItem) return WoundStyle.SLASH;
        if (item instanceof AxeItem) return WoundStyle.CHOP;
        if (item instanceof PickaxeItem) return WoundStyle.SPIKE;
        if (item instanceof ShovelItem) return WoundStyle.CRATER;
        if (item instanceof HoeItem) return WoundStyle.HOOK;
        if (item instanceof TridentItem) return WoundStyle.TRIDENT;
        return WoundStyle.FAMILY;
    }

    /** Better Combat read by reflection (it's optional and we don't compile against it). */
    static final class BetterCombat {
        private static boolean failed;
        private static Method attributes, category, attacks, animation, combo;

        static String category(ItemStack stack) {
            Object at = attributes(stack);
            if (at == null) return null;
            try {
                if (category == null) category = at.getClass().getMethod("category");
                Object c = category.invoke(at);
                return c == null ? null : c.toString();
            } catch (ReflectiveOperationException | RuntimeException e) {
                return null;
            }
        }

        /** The current swing's angle from its animation's name (horizontal 0, vertical half way, diagonal between), or -1. */
        static int swingAngle(Player p, ItemStack stack) {
            Object at = attributes(stack);
            if (at == null) return -1;
            try {
                if (attacks == null) attacks = at.getClass().getMethod("attacks");
                Object[] list = (Object[]) attacks.invoke(at);
                if (list == null || list.length == 0) return -1;
                if (combo == null) {
                    for (Class<?> c : p.getClass().getInterfaces()) {
                        if (c.getName().endsWith("PlayerAttackProperties")) combo = c.getMethod("getComboCount");
                    }
                    if (combo == null) {
                        Class<?> c = Class.forName("net.bettercombat.logic.PlayerAttackProperties");
                        combo = c.getMethod("getComboCount");
                    }
                }
                int n = (Integer) combo.invoke(p);
                // The swing that just landed is the one before the count moved on.
                Object attack = list[Math.floorMod(n - 1, list.length)];
                if (animation == null) animation = attack.getClass().getMethod("animation");
                String anim = String.valueOf(animation.invoke(attack)).toLowerCase(java.util.Locale.ROOT);
                if (anim.contains("horizontal")) return anim.contains("left") ? 8 : 248;
                if (anim.contains("vertical") || anim.contains("overhead") || anim.contains("slam")) return 128;
                if (anim.contains("stab") || anim.contains("thrust") || anim.contains("pierce")) return 128;
                return anim.contains("left") ? 64 : 192;
            } catch (ReflectiveOperationException | RuntimeException e) {
                return -1;
            }
        }

        private static Object attributes(ItemStack stack) {
            if (failed) return null;
            try {
                if (attributes == null) {
                    Class<?> reg = Class.forName("net.bettercombat.logic.WeaponRegistry");
                    attributes = reg.getMethod("getAttributes", ItemStack.class);
                }
                return attributes.invoke(null, stack);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                failed = true;
                return null;
            }
        }
    }
}
