package com.jams.relicforge.sundry;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.sundry.Chassis;
import com.jams.relicforge.core.sundry.SundryGenome;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;
import java.util.Set;

/**
 * Bearers (S10 A): now and then a hostile mob spawns with a sundry in its off hand, uses it once when it has someone to
 * use it on (a pillager throws a wall packet, a skeleton crushes a cleanse stone), and drops what's left when it dies.
 * That is the tell: you see a sundry used before you find one.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SundryBearers {
    private SundryBearers() {}

    /** The odds a hostile spawn carries one (before the server's bearer dial and the farmed-chunk share). */
    static final double CHANCE = 0.02;
    /** How near its target must be for it to use the sundry. */
    static final double REACH = 14;
    private static final String USED = "RelicforgeSundryUsed";

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onFinalizeSpawn(MobSpawnEvent.FinalizeSpawn event) {
        if (event.isSpawnCancelled()) return;
        Mob mob = event.getEntity();
        if (!(mob instanceof Enemy) || !mob.getOffhandItem().isEmpty() || com.jams.relicforge.fight.BossFights.reads(mob)) return;
        if (mob instanceof com.jams.relicforge.entity.Facsimile) return;
        var cfg = com.jams.relicforge.bearer.BearerData.config();
        if (!cfg.spawnReasons().contains(event.getSpawnType().name().toLowerCase(Locale.ROOT))) return;
        ServerLevel level = event.getLevel().getLevel();
        double chance = CHANCE * com.jams.relicforge.config.ServerConfig.bearerSpawnMultiplier()
                * com.jams.relicforge.loot.ChunkRelicBudget.share(level, mob.blockPosition());
        if (mob.getRandom().nextDouble() >= chance) return;
        int roll = mob.getRandom().nextInt(100);
        Rarity rank = roll < 70 ? Rarity.COMMON : roll < 95 ? Rarity.UNCOMMON : Rarity.RARE;
        for (int tries = 0; tries < 4; tries++) {
            SundryGenome g = Sundries.found(rank, mob.getRandom().nextLong(), Set.of(), Quality.PLAIN, Sundries.where(level));
            if (g == null || !usable(g)) continue;
            mob.setItemSlot(EquipmentSlot.OFFHAND, SundryNbt.toStack(g));
            mob.setDropChance(EquipmentSlot.OFFHAND, 2.0f); // always dropped, never damaged
            return;
        }
    }

    /** What a creature can use: anything cast (a fuse waits on a player's moments; a lent boon is a player's). */
    static boolean usable(SundryGenome g) {
        if (g.chassis() == Chassis.FUSE || g.chassis() == Chassis.LENS) return false;
        if (g.isSetPiece()) {
            var sp = Sundries.setPieces().get(g.setPiece());
            if (sp == null || !sp.runtime().isEmpty() || sp.payloads().contains("homeward")) return false; // a bridge or a way home is a player's
        }
        return g.relic().isActive() || !g.relic().isPassive();
    }

    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) return;
        if ((mob.tickCount + mob.getId()) % 10 != 0) return;
        ItemStack stack = mob.getOffhandItem();
        if (!(stack.getItem() instanceof SundryItem item) || mob.getPersistentData().getBoolean(USED)) return;
        LivingEntity target = mob.getTarget();
        if (target == null || !target.isAlive() || mob.distanceToSqr(target) > REACH * REACH || !mob.hasLineOfSight(target)) return;
        SundryGenome g = SundryNbt.fromStack(stack).orElse(null);
        if (g == null || SundryNbt.uses(stack) <= 0 || !usable(g)) return;
        mob.getPersistentData().putBoolean(USED, true);
        mob.swing(InteractionHand.OFF_HAND, true);
        level.playSound(null, mob.blockPosition(), SundryWear.breakSound(item.chassis()), SoundSource.HOSTILE, 0.8f, 1.2f);
        SundryCaster.fireMob(mob, g.relic(), target);
        SundryNbt.setUses(stack, SundryNbt.uses(stack) - 1);
        if (SundryNbt.uses(stack) <= 0 && !com.jams.relicforge.core.sundry.SundryRules.reusable(g.rarity())) {
            mob.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        }
    }
}
