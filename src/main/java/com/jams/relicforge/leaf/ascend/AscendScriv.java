package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.rune.BodyArrays;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Scrivener (New Leaf, a new Path with its Illumination; depth pass step 5f). The rule: the arrays carved into your
 * armour fire as relics do, half again as hard ({@link PathRules#SCRIV_POWER}), and a piece run dry draws its firing
 * from your Mana instead of going quiet; the last {@link PathRules#SCRIV_DARK} relic slots sit dark. Branches:
 * Calligrapher (Light Hand, Blotting; Clean Line: just after a relic crit your arrays fire for nothing), Rubricator (Red
 * Ink, Heavy Stroke; Grand Hand: twice as hard rather than half again), Copyist (Margin Note, Carbon; Fair Copy: every
 * firing fires twice). Trials: three hundred firings, fifty kills by them, all four pieces carved and worn, a boss
 * downed so dressed.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendScriv {
    private AscendScriv() {}

    static final int INK = 0x5A6AA8;
    private static final EquipmentSlot[] ARMOUR = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
    /** Grand Hand: worn arrays' power. Red Ink and Heavy Stroke (all four pieces carved): more on top. */
    static final double GRAND_HAND = 2.0, RED_INK = 1.15, HEAVY_STROKE = 1.25;
    /** Light Hand: charge a firing costs. Blotting: Mana a dry piece draws. */
    static final double LIGHT_HAND = 0.7, BLOTTING = 0.5;
    /** Clean Line: how long after a relic crit the arrays fire for nothing (ticks). */
    static final int CLEAN_LINE = 60;
    /** Margin Note: what a firing mends. Carbon: Mana a kill gives back soon after a firing. */
    static final float MARGIN_NOTE = 1;
    static final double CARBON = 5;
    /** How long after a firing at a creature its death is the arrays' (ticks). */
    static final int CREDIT = 40;

    private static final class Live {
        long critAt = Long.MIN_VALUE / 2, firedAt = Long.MIN_VALUE / 2;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);
    /** Creatures a walker's arrays fired at, by id: whose and when. */
    private static final Map<Integer, AscendKit.Hit> FIRED_AT = new HashMap<>();

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.SCRIVENER, id);
    }

    private static ServerPlayer walker(LivingEntity e) {
        return e instanceof ServerPlayer p && AscendKit.walks(p, Path.SCRIVENER) ? p : null;
    }

    /** How many armour pieces worn have an array carved in them. */
    static int carved(LivingEntity e) {
        int n = 0;
        for (EquipmentSlot s : ARMOUR) if (BodyArrays.worn(e.getItemBySlot(s)) != null) n++;
        return n;
    }

    static double power(LivingEntity e) {
        ServerPlayer p = walker(e);
        if (p == null) return 1;
        double f = has(p, "grand_hand") ? GRAND_HAND : PathRules.SCRIV_POWER;
        if (has(p, "red_ink")) f *= RED_INK;
        if (has(p, "heavy_stroke") && carved(p) >= ARMOUR.length) f *= HEAVY_STROKE;
        return f;
    }

    static double costBy(LivingEntity e) {
        ServerPlayer p = walker(e);
        if (p == null) return 1;
        if (has(p, "clean_line") && p.level().getGameTime() - LIVE.of(p).critAt <= CLEAN_LINE) return 0;
        return has(p, "light_hand") ? LIGHT_HAND : 1;
    }

    private static double mana(ServerPlayer p, double cost) {
        return cost * PathRules.SCRIV_MANA_PER_CHARGE * (has(p, "blotting") ? BLOTTING : 1);
    }

    static boolean canDraw(LivingEntity e, double cost) {
        ServerPlayer p = walker(e);
        return p != null && SpatialCore.get(p).map(core -> core.pool(ResourceKind.MANA).current() + 1e-9 >= mana(p, cost)).orElse(false);
    }

    static void draw(LivingEntity e, double cost) {
        ServerPlayer p = walker(e);
        if (p == null) return;
        SpatialCore.get(p).ifPresent(core -> {
            var pool = core.pool(ResourceKind.MANA);
            pool.set(Math.max(0, pool.current() - mana(p, cost)), SpatialCore.max(p, ResourceKind.MANA));
            core.markResourcesDirty();
        });
    }

    static boolean copies(LivingEntity e) {
        ServerPlayer p = walker(e);
        return p != null && has(p, "fair_copy");
    }

    static void fired(LivingEntity e, List<LivingEntity> targets) {
        ServerPlayer p = walker(e);
        if (p == null) return;
        long now = p.level().getGameTime();
        LIVE.of(p).firedAt = now;
        AscendService.advance(p, "scriv_fires", 1);
        for (LivingEntity t : targets) FIRED_AT.put(t.getId(), new AscendKit.Hit(p.getUUID(), now, false));
        if (FIRED_AT.size() > 512) FIRED_AT.values().removeIf(h -> now - h.at() > CREDIT);
        if (has(p, "margin_note")) p.heal(MARGIN_NOTE);
    }

    static void crit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        LIVE.of(p).critAt = p.level().getGameTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        if (AscendKit.boss(dead))
            for (ServerPlayer p : AscendKit.walkersNear(dead, Path.SCRIVENER)) if (carved(p) >= ARMOUR.length) AscendService.advance(p, "scriv_boss", 1);
        AscendKit.Hit h = FIRED_AT.remove(dead.getId());
        long now = dead.level().getGameTime();
        ServerPlayer p = h != null && now - h.at() <= CREDIT ? AscendKit.who(dead, h) : null;
        if (p != null && AscendKit.walks(p, Path.SCRIVENER)) AscendService.advance(p, "scriv_kills", 1);
        ServerPlayer k = event.getSource().getEntity() instanceof ServerPlayer sp ? sp : p;
        if (k != null && has(k, "carbon") && now - LIVE.of(k).firedAt <= CREDIT) EffectPrimitives.restore(k, ResourceKind.MANA, CARBON);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 40 != 21) return;
        if (AscendKit.walks(p, Path.SCRIVENER) && carved(p) >= ARMOUR.length) AscendService.advance(p, "scriv_full", 1);
    }
}
