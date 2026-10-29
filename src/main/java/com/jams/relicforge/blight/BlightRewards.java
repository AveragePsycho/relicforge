package com.jams.relicforge.blight;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.bearer.BearerData;
import com.jams.relicforge.bearer.BearerEvents;
import com.jams.relicforge.bearer.BearerService;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.blight.BlightLoot;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.stats.StatService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Optional;
import java.util.Set;

/**
 * What the Blight pays (step 5): a creature that turns may carry relics ranked by its strain (never above Rare),
 * a blighted kill pays Assimilation XP and drops ichor and sometimes an ichor artifact, and a Heart drops a relic and
 * an artifact ranked well above its strain. Numbers in {@link BlightLoot}. Buds and cocooned victims pay nothing.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BlightRewards {
    private BlightRewards() {}

    /** In persistent data: the creature's relics have been rolled for the Blight (once, when it first turns). */
    private static final String ARMED = "relicforge_blight_armed";

    /** A creature has just turned: it may take up relics, ranked by its strain. */
    static void turned(Mob mob, Blight.State s) {
        if (mob.getPersistentData().getBoolean(ARMED) || mob.getPersistentData().getBoolean(BlightBehaviour.BUD)) return;
        mob.getPersistentData().putBoolean(ARMED, true);
        RelicBearer b = RelicBearer.get(mob).orElse(null);
        if (b == null || b.bears()) return;
        SeededRandom rng = new SeededRandom(s.seed() ^ 0x5DEECE66DL);
        if (!rng.chance(BlightLoot.bearerChance(s.strain()))) return;
        b.markRolled();
        Set<String> affinity = BearerData.config().affinityOf(BearerData.matcher(mob.getType()));
        int level = BlightLoot.level(s.strain());
        for (int i = BlightLoot.relics(s.strain()); i > 0; i--) {
            Rarity rarity = BlightLoot.rarity(s.strain(), rng);
            RelicGenome g = null;
            for (int tries = 0; tries < 6 && g == null; tries++) {
                RelicGenome candidate = RelicContent.generator().generate(rarity, rng.nextLong(), affinity);
                if (BearerService.usable(mob, candidate)) g = candidate;
            }
            if (g == null) continue;
            if (level > 1) g = g.withLevel(level);
            b.add(RelicNbt.toStack(g));
        }
        b.setElite(b.count() > 1);
        if (b.bears()) BearerEvents.armed(mob, b);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide()) return;
        ServerPlayer player = killer(mob, event.getSource());
        if (player == null) return;
        Blight.State s = Blight.get(mob);
        if (s != null && s.stage() >= Strain.INFECTED && s.stage() < Strain.SALVAGED) com.jams.relicforge.advancement.CodeAdvancements.award(player, "ledger/blight_mob");
        if (s == null || s.stage() < Strain.BLIGHTED || mob.getPersistentData().getBoolean(BlightBehaviour.BUD)) return;
        // Audit 2026-10-25 (P1): a Sovereign, Warden or Lord pays everyone who fought it in full; the rest split as any kill.
        // XP balancing pass (X4, X6): bosses pay levels at each fighter's level; a Tender (the Hive's endless hands) 5 + strain.
        if (boss(mob)) {
            var kind = mob instanceof com.jams.relicforge.entity.BlightSovereign ? com.jams.relicforge.core.stats.XpRules.Boss.SOVEREIGN
                    : BlightForms.warden(mob) ? com.jams.relicforge.core.stats.XpRules.Boss.HOLD_WARDEN : com.jams.relicforge.core.stats.XpRules.Boss.HIVE_LORD;
            com.jams.relicforge.stats.KillPay.boss(com.jams.relicforge.stats.KillPay.fought(mob, player), kind, null, 0);
        } else if (mob instanceof com.jams.relicforge.entity.BlightTender) {
            int strain = s.strain();
            com.jams.relicforge.stats.KillPay.split(com.jams.relicforge.stats.KillPay.strikers(mob, player),
                    p -> com.jams.relicforge.core.stats.XpRules.tender(strain, com.jams.relicforge.stats.StatService.level(p)));
        } else {
            com.jams.relicforge.stats.KillPay.split(com.jams.relicforge.stats.KillPay.strikers(mob, player), BlightLoot.xp(s.strain()));
        }
    }

    /** A Sovereign, a Hold Warden or a Hive Lord. */
    private static boolean boss(Mob mob) {
        return mob instanceof com.jams.relicforge.entity.BlightSovereign || BlightForms.warden(mob) || BlightForms.lord(mob);
    }

    /** The player behind the killing blow (a pet's or thrall's for its owner), else whoever last hurt it. */
    private static ServerPlayer killer(Mob mob, net.minecraft.world.damagesource.DamageSource source) {
        ServerPlayer p = com.jams.relicforge.pvp.PvpZones.playerBehind(source.getEntity());
        if (p == null && mob.getKillCredit() instanceof ServerPlayer credit) p = credit;
        return p;
    }

    /** Each of those who fought a boss gets their own prize, theirs alone to pick up (audit 2026-10-25, P1). */
    private static void prizes(ServerLevel level, Mob mob, net.minecraft.world.damagesource.DamageSource source, int ranked, int each,
                               java.util.function.Consumer<ItemEntity> out) {
        ServerPlayer killer = killer(mob, source);
        java.util.List<ServerPlayer> fought = com.jams.relicforge.stats.KillPay.fought(mob, killer);
        if (fought.isEmpty()) {
            for (int i = 0; i < each; i++) prize(level, mob.position(), ranked, out);
            return;
        }
        for (ServerPlayer p : fought) {
            for (int i = 0; i < each; i++) prize(level, mob.position(), ranked, e -> {
                e.setTarget(p.getUUID());
                out.accept(e);
            });
        }
    }

    @SubscribeEvent
    public static void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level) || !event.isRecentlyHit()) return;
        if (mob.getPersistentData().getBoolean(BlightBehaviour.BUD)) return;
        Blight.State s = Blight.get(mob);
        if (s == null || s.stage() < Strain.BLIGHTED) return;
        int ichor = BlightLoot.ichor(s.strain()) + event.getLootingLevel();
        // Tenders are the Hive's own hands, not taken creatures: they bleed no ichor (Jams, 2026-10-28).
        boolean bleeds = !(mob instanceof com.jams.relicforge.entity.BlightTender);
        boolean boss = mob instanceof com.jams.relicforge.entity.BlightSovereign || BlightForms.warden(mob) || BlightForms.lord(mob);
        if (bleeds && (boss || mob.getRandom().nextDouble() < BlightLoot.ICHOR_CHANCE)) {
            event.getDrops().add(drop(level, mob.position(), new ItemStack(ModItems.BLIGHT_ICHOR.get(), ichor)));
        }
        if (mob instanceof com.jams.relicforge.entity.BlightSovereign) {
            // A Sovereign's prize: two relics and two artifacts ranked well above its strain, and a heap of ichor.
            prizes(level, mob, event.getSource(), s.strain() + com.jams.relicforge.core.blight.Sovereign.PRIZE_BONUS,
                    com.jams.relicforge.core.blight.Sovereign.PRIZES, event.getDrops()::add);
            event.getDrops().add(drop(level, mob.position(), new ItemStack(ModItems.BLIGHT_ICHOR.get(), 4 + ichor * 2)));
            return;
        }
        if (BlightForms.warden(mob)) {
            prizes(level, mob, event.getSource(), s.strain() + com.jams.relicforge.core.blight.Sovereign.WARDEN_PRIZE_BONUS, 1, event.getDrops()::add);
            return;
        }
        if (BlightForms.lord(mob)) {
            // A Lord's prize: a relic and an artifact ranked above its strain, like a Heart's.
            prizes(level, mob, event.getSource(), s.strain() + com.jams.relicforge.core.blight.HiveLord.PRIZE_BONUS, 1, event.getDrops()::add);
            return;
        }
        // Loot rebalance Q8: the ichor artifact roll answers to the chunk budget, as a bearer's relics do.
        SeededRandom rng = new SeededRandom(mob.getRandom().nextLong());
        if (rng.chance(BlightLoot.artifactChance(s.strain()) * com.jams.relicforge.loot.ChunkRelicBudget.killShare(mob))) {
            artifact(rng, BlightLoot.rarity(s.strain(), rng)).ifPresent(st -> {
                event.getDrops().add(drop(level, mob.position(), st));
                com.jams.relicforge.loot.ChunkRelicBudget.spendKill(mob, com.jams.relicforge.core.drop.ChunkBudget.ARTIFACT);
            });
        }
    }

    /** A Heart's prize, dropped where it stood. */
    static void heart(ServerLevel level, Vec3 at, int strain) {
        prize(level, at, strain + BlightLoot.HEART_BONUS, level::addFreshEntity);
        level.addFreshEntity(drop(level, at, new ItemStack(ModItems.BLIGHT_ICHOR.get(), 2 + BlightLoot.ichor(strain))));
        level.addFreshEntity(drop(level, at, new ItemStack(ModItems.HEART_SEED.get()))); // tone-down T3A: plant it to call another
    }

    /** A Hold's Ossuary cache: a relic and an artifact ranked as {@code strain}, and ichor. */
    static java.util.List<ItemStack> cache(ServerLevel level, int strain) {
        java.util.List<ItemStack> out = new java.util.ArrayList<>();
        prize(level, Vec3.ZERO, strain, e -> out.add(e.getItem()));
        out.add(new ItemStack(ModItems.BLIGHT_ICHOR.get(), 1 + BlightLoot.ichor(strain)));
        // Grand writs: a Hold's vault now and then keeps a Writ Leaf.
        if (level.getRandom().nextDouble() < com.jams.relicforge.rune.WritLeaves.VAULT_CHANCE) out.add(com.jams.relicforge.rune.WritLeaves.blank());
        return out;
    }

    /** A relic and an artifact ranked as a prize at {@code ranked} strain. */
    private static void prize(ServerLevel level, Vec3 at, int ranked, java.util.function.Consumer<ItemEntity> out) {
        SeededRandom rng = new SeededRandom(level.getRandom().nextLong());
        RelicGenome g = RelicContent.generator().generate(BlightLoot.prizeRarity(ranked, rng), rng.nextLong(), Set.of());
        int lvl = BlightLoot.level(ranked);
        out.accept(drop(level, at, RelicNbt.toStack(lvl > 1 ? g.withLevel(lvl) : g)));
        artifact(rng, BlightLoot.prizeRarity(ranked, rng)).ifPresent(st -> out.accept(drop(level, at, st)));
    }

    /** An artifact made of ichor at {@code rarity} (falling back to what bearers carry, and then a rank lower, if nothing fits). */
    static Optional<ItemStack> artifact(SeededRandom rng, Rarity rarity) {
        var gen = RelicContent.artifactGenerator();
        for (int down = 0; down < Rarity.values().length; down++) {
            Rarity r = Rarity.values()[Math.max(0, rarity.ordinal() - down)];
            for (ArtifactGenerator.Source src : new ArtifactGenerator.Source[]{ArtifactGenerator.Source.BLIGHT, ArtifactGenerator.Source.BEARER}) {
                var g = gen.generate(rng.nextLong(), ArtifactGenerator.Request.of(r, src));
                if (g.isPresent()) return Optional.of(ArtifactNbt.toStack(g.get()));
            }
        }
        return Optional.empty();
    }

    private static ItemEntity drop(ServerLevel level, Vec3 at, ItemStack stack) {
        ItemEntity e = new ItemEntity(level, at.x, at.y + 0.5, at.z, stack);
        e.setDefaultPickUpDelay();
        return e;
    }
}
