package com.jams.relicforge.sundry;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.sundry.SundryRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

/**
 * Sundries and Mainsprings from bosses (S16 A, design v2.1 "Found"): every player who fought rolls on their own (a crewmate
 * who joined last week and came along has the same chance), so it lands in their inventory, not on the floor for whoever
 * grabs first. A boss now and then leaves a sundry at its own rank (Department Heads their sheet's, Hegemons and the
 * Leviathan Fabled or Mythic); the Archivist's finale gives each of its fighters a Mainspring (WritingService.reward).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SundryDrops {
    private SundryDrops() {}

    /** Who counts as having fought: in the same level and this near the boss when it fell. */
    static final double REACH = 48;

    /** The odds, per fighter, of a sundry at the boss's rank. */
    static final double FOUND_CHANCE = 0.2;

    /** A boss's Mainspring kind, how hard it is (0-3, shifting the rank up) and the rank of the sundries it leaves. */
    record Boss(String kind, int toughness, Rarity found, boolean mythicToo) {}

    @Nullable
    static Boss boss(LivingEntity e) {
        if (e instanceof com.jams.relicforge.entity.DepartmentHead h) return new Boss("department_head", 0, h.sheet().relic(), false);
        if (e instanceof com.jams.relicforge.entity.MutantFacsimile) return new Boss("mutant", 1, Rarity.RARE, false);
        if (e instanceof com.jams.relicforge.entity.BlightHegemon) return new Boss("hegemon", 2, Rarity.FABLED, true);
        if (e instanceof com.jams.relicforge.entity.Leviathan) return new Boss("leviathan", 2, Rarity.FABLED, true);
        return null;
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level)) return;
        Boss b = boss(e);
        if (b == null) return;
        double chance = SundryRules.mainspringChance(b.kind());
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, e.getBoundingBox().inflate(REACH))) {
            if (p.isSpectator() || !p.isAlive()) continue;
            if (p.getRandom().nextDouble() < FOUND_CHANCE) {
                Rarity r = b.mythicToo() && p.getRandom().nextInt(4) == 0 ? Rarity.MYTHIC : b.found();
                hand(p, SundryNbt.toStack(Sundries.found(r, p.getRandom().nextLong(), java.util.Set.of(),
                        com.jams.relicforge.core.artifact.Quality.PLAIN, Sundries.where(level))));
            }
            if (p.getRandom().nextDouble() < chance) give(p, roll(p, b.kind(), b.toughness(), Rarity.RARE));
        }
    }

    /** One Mainspring for {@code p}, its rank rolled. */
    public static ItemStack roll(ServerPlayer p, String kind, int toughness, Rarity floor) {
        long seed = Seeds.combine(p.getRandom().nextLong(), Seeds.combine(p.level().getGameTime(), kind.hashCode()));
        return MainspringItem.of(SundryRules.mainspringRank(seed, toughness, floor));
    }

    private static void give(ServerPlayer p, ItemStack stack) {
        p.level().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 0.6f);
        p.level().playSound(null, p.blockPosition(), SoundEvents.CROSSBOW_LOADING_END, SoundSource.PLAYERS, 0.6f, 0.7f); // the click of a wound spring
        com.jams.relicforge.juice.Juice.banner(p, stack.getHoverName().copy(), null, 0xE8C860, "banner");
        hand(p, stack);
    }

    private static void hand(ServerPlayer p, ItemStack stack) {
        if (!p.getInventory().add(stack) || !stack.isEmpty()) p.drop(stack, false);
    }
}
