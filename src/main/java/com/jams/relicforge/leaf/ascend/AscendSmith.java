package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactArmorItem;
import com.jams.relicforge.artifact.ArtifactItem;
import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.ascend.AscendBook;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The Smith-Born Ascendancy (New Leaf depth pass, step 5c). Roots: Steady Anvil, Forge-Hardened, Shard Sense.
 * Weaponsmith's forged weapons cut deeper and grow with kills, Armourer's forged armour mends itself, Alloyist forges
 * better and makes named alloys count. Trials: a Perfect artifact, ten forgings, two hundred kills with a forged
 * weapon, and a boss beaten in forged armour from head to foot with a forged weapon in hand. Tells: forge sparks.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendSmith {
    private AscendSmith() {}

    static final int EMBER = 0xD08A3A;
    /** Steady Anvil and Flux: how much more each played stage is lifted toward perfect. Shard Sense: shards more. */
    static final double STEADY_ANVIL = 0.1, FLUX = 0.05;
    static final int SHARD_SENSE = 1;
    /** Whetted: blows with a forged weapon. Living Steel: a percent per this many kills, up to this much. */
    static final double WHETTED = 1.1, STEEL_MAX = 0.25;
    static final int STEEL_EVERY = 10;
    /** Second Skin: in a fight, forged armour mends a point this often. */
    static final int SECOND_SKIN_EVERY = 40;
    /** Named Metal: each named-alloy piece worn or held. */
    static final double NAMED_DEALT = 0.05, NAMED_TAKEN = 0.05;

    private static boolean has(Player p, String id) {
        return AscendKit.has(p, Path.SMITH_BORN, id);
    }

    private static boolean forgedWeapon(ItemStack s) {
        return s.getItem() instanceof ArtifactItem a && a.kind().category == ArtifactCategory.WEAPON;
    }

    private static final EquipmentSlot[] ARMOUR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private static int forgedArmour(Player p) {
        int n = 0;
        for (EquipmentSlot s : ARMOUR) if (p.getItemBySlot(s).getItem() instanceof ArtifactArmorItem) n++;
        return n;
    }

    /** Pieces of a named alloy worn or held. */
    private static int named(Player p) {
        int n = 0;
        for (EquipmentSlot s : EquipmentSlot.values()) {
            ItemStack st = p.getItemBySlot(s);
            if (st.getItem() instanceof ArtifactItem && com.jams.relicforge.artifact.ArtifactNbt.fromStack(st)
                    .map(g -> !g.alloy().named().isEmpty()).orElse(false)) n++;
        }
        return n;
    }

    private static void mend(Player p, int by) {
        for (EquipmentSlot s : ARMOUR) {
            ItemStack st = p.getItemBySlot(s);
            if (st.getItem() instanceof ArtifactArmorItem && st.isDamaged()) st.setDamageValue(Math.max(0, st.getDamageValue() - by));
        }
    }

    // ---- what the game's code asks ----------------------------------------------------------------------------------

    public static double lift(ServerPlayer p) {
        return (has(p, "steady_anvil") ? STEADY_ANVIL : 0) + (has(p, "flux") ? FLUX : 0);
    }

    /** Shard Sense: more shards from a relic the walker frees ({@code killer} may be anything). */
    public static int shards(Entity killer) {
        return killer instanceof ServerPlayer p && has(p, "shard_sense") ? SHARD_SENSE : 0;
    }

    public static boolean keepsBlueprints(Player p) {
        return has(p, "tempering");
    }

    /** An artifact forged at a Hearth (not skipped). */
    public static void forged(ServerPlayer p, Quality q) {
        if (!AscendKit.walks(p, Path.SMITH_BORN)) return;
        AscendService.advance(p, "smith_forge", 1);
        if (q == Quality.PERFECT) AscendService.advance(p, "smith_perfect", 1);
    }

    // ---- events ------------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        float f = 1;
        if (victim instanceof ServerPlayer p && has(p, "named_metal")) f *= (float) Math.max(0.5, 1 - NAMED_TAKEN * named(p));
        if (event.getSource().getEntity() instanceof ServerPlayer p && p != victim && AscendKit.reaches(p, Path.SMITH_BORN)) {
            if (has(p, "named_metal")) f *= (float) (1 + NAMED_DEALT * named(p));
            if (event.getSource().getDirectEntity() == p && forgedWeapon(p.getMainHandItem())) {
                if (has(p, "whetted")) f *= (float) WHETTED;
                if (has(p, "living_steel")) {
                    int kills = SpatialCore.get(p).map(c -> c.stats().leaf().ascend().counter("steel_kills")).orElse(0);
                    f *= (float) (1 + Math.min(STEEL_MAX, kills / STEEL_EVERY * 0.01));
                }
            }
        }
        if (f != 1) event.setAmount(event.getAmount() * f);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        if (event.getSource().getEntity() instanceof ServerPlayer p && AscendKit.reaches(p, Path.SMITH_BORN)) {
            if (forgedWeapon(p.getMainHandItem())) {
                AscendService.advance(p, "smith_steel", 1);
                SpatialCore.get(p).ifPresent(c -> {
                    AscendBook b = c.stats().leaf().ascend();
                    if (b.count("steel_kills", 1) % STEEL_EVERY == 0 && has(p, "living_steel")) AscendKit.motes(p, EMBER, 6, 0.8f);
                    c.stats().markDirty();
                });
            }
            if (has(p, "field_repair")) mend(p, 1);
        }
        if (AscendKit.boss(dead))
            for (ServerPlayer p : AscendKit.walkersNear(dead, Path.SMITH_BORN))
                if (forgedArmour(p) == ARMOUR.length && forgedWeapon(p.getMainHandItem())) AscendService.advance(p, "smith_boss", 1);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % SECOND_SKIN_EVERY != 0) return;
        if (!has(p, "second_skin")) return;
        SpatialCore.get(p).ifPresent(c -> {
            if (!c.stats().outOfCombat(p.level().getGameTime())) mend(p, 1);
        });
    }
}
