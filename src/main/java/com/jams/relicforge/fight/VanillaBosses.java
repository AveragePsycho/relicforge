package com.jams.relicforge.fight;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bearer.MobLevels;
import com.jams.relicforge.blight.spine.Spine;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.blight.spine.Step;
import com.jams.relicforge.core.fight.BossSpoils;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.interstice.NetherEndDeeds;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.party.CrewLoot;
import com.jams.relicforge.party.Crews;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Nether/End step 8 (design 4b.1): the Ender Dragon and the Wither as Relicforge bosses. The boss reader takes them
 * through {@link BossFights#profile}; here their level trails the players near them (a new player meets the vanilla
 * fight, a strong Crew no longer deletes either), the fight is watched for a cage (how far it got from where it was
 * first struck, whether it ever hurt anyone), and when it dies everyone who struck it, and their Crew-mates beside
 * them, is paid: its material, a relic roll and an artifact roll, each halved for every fight that player has been
 * paid for already ({@link BossSpoils}). A cage pays the material only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class VanillaBosses {
    private VanillaBosses() {}

    /** In the boss's persistent data: where it was first struck, how far it has got from there, whether it hurt anyone. */
    static final String RUN = "relicforge_boss_run";
    /** Under the player's persisted data: how many fights against each boss they've been paid for. */
    static final String PAID = "relicforge_boss_paid";
    /** How far round a Dragon its fight's players are measured from as it's first struck. */
    static final double DRAGON_MEASURE = 160;

    /** Which of the two {@code e} is ("dragon", "wither"), or null. */
    @Nullable
    public static String kind(Entity e) {
        if (e instanceof EnderDragon) return "dragon";
        if (e instanceof WitherBoss) return "wither";
        return null;
    }

    /** As it first joins the world, it takes the level of the players round it (before MobLevels puts it on, at LOW). */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel sl && event.getEntity() instanceof Mob m && kind(m) != null) MobLevels.presetBoss(sl, m);
    }

    /** Whose blow it is, if a player's (themselves, or a creature or shot of theirs). */
    @Nullable
    private static ServerPlayer player(ServerLevel sl, @Nullable Entity by) {
        if (by == null) return null;
        java.util.UUID side = Crews.side(by);
        return side == null ? null : sl.getServer().getPlayerList().getPlayer(side);
    }

    /** The boss behind a blow on a player (itself, its skulls, its fireballs, its breath). */
    @Nullable
    private static LivingEntity bossBehind(@Nullable Entity by, @Nullable Entity direct) {
        if (kind(by) != null) return (LivingEntity) by;
        if (direct instanceof Projectile pr && kind(pr.getOwner()) != null) return (LivingEntity) pr.getOwner();
        if (direct instanceof net.minecraft.world.entity.AreaEffectCloud c && kind(c.getOwner()) != null) return c.getOwner();
        if (direct instanceof OwnableEntity o && kind(o.getOwner()) != null) return o.getOwner();
        return null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel sl) || event.getAmount() <= 0) return;
        if (e instanceof ServerPlayer p) {
            LivingEntity boss = bossBehind(event.getSource().getEntity(), event.getSource().getDirectEntity());
            if (boss != null && !p.isCreative() && !p.isSpectator()) {
                CompoundTag run = boss.getPersistentData().getCompound(RUN);
                if (run.contains("X")) {
                    run.putBoolean("Reached", true);
                    boss.getPersistentData().put(RUN, run);
                }
            }
            return;
        }
        if (kind(e) == null || player(sl, event.getSource().getEntity()) == null) return;
        CompoundTag run = e.getPersistentData().getCompound(RUN);
        if (run.contains("X")) return;
        // Its first blow: the fight starts here, and the Dragon (measured from the island's middle before anyone came
        // near) is measured again where it is, over its whole island.
        run.putDouble("X", e.getX());
        run.putDouble("Y", e.getY());
        run.putDouble("Z", e.getZ());
        run.putLong("Since", sl.getGameTime());
        e.getPersistentData().put(RUN, run);
        if (e instanceof EnderDragon d) {
            int level = MobLevels.measure(sl, d, DRAGON_MEASURE);
            if (level >= 0 && level != MobLevels.level(d)) MobLevels.rescale(d, level);
        }
    }

    /** Once a second, how far it's got from where its fight began. */
    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (e.tickCount % 20 != 0 || e.level().isClientSide() || kind(e) == null) return;
        CompoundTag run = e.getPersistentData().getCompound(RUN);
        if (!run.contains("X")) return;
        double dx = e.getX() - run.getDouble("X"), dy = e.getY() - run.getDouble("Y"), dz = e.getZ() - run.getDouble("Z");
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d > run.getDouble("Moved")) {
            run.putDouble("Moved", d);
            e.getPersistentData().put(RUN, run);
        }
    }

    /** Its strikers, as it dies (before CrewLoot forgets its blows at the drops). */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity e = event.getEntity();
        String kind = kind(e);
        if (kind == null || !(e.level() instanceof ServerLevel sl)) return;
        BossFights.Profile profile = BossFights.profile(e);
        double range = profile == null ? 64 : profile.range() + e.getBbWidth();
        List<ServerPlayer> struck = CrewLoot.strikers(e, CrewLoot.TOOK_PART_BOSS, range);
        // Step 8: what was offered at its altar goes back, evolved for those who struck it.
        com.jams.relicforge.evolve.BossOfferings.died(sl, e, kind, struck);
        if (struck.isEmpty()) return;
        Set<ServerPlayer> paid = new LinkedHashSet<>(Spine.presentAround(struck));
        CompoundTag run = e.getPersistentData().getCompound(RUN);
        double seconds = (sl.getGameTime() - run.getLong("Since")) / 20.0;
        boolean real = BossSpoils.real(run.getDouble("Moved"), run.getBoolean("Reached"), seconds);
        int level = MobLevels.level(e);
        RelicForge.LOGGER.info("[fight] {} down: {} paid, moved {}, reached {}, {} s{}", kind, paid.size(), Math.round(run.getDouble("Moved")),
                run.getBoolean("Reached"), Math.round(seconds), real ? "" : " (held still: materials only)");
        for (ServerPlayer p : paid) pay(sl, e, kind, p, real, level);
        List<ServerPlayer> all = new ArrayList<>(paid);
        if (kind.equals("dragon")) {
            Spine.reach(all, Step.KNOT);
            for (ServerPlayer p : all) NetherEndDeeds.award(p, "interstice/keeper");
        } else {
            boolean stoked = com.jams.relicforge.plenum.Incinerators.band(e) >= 0;
            for (ServerPlayer p : all) {
                NetherEndDeeds.award(p, "plenum/incinerator");
                if (stoked) NetherEndDeeds.award(p, "plenum/stoked");
            }
        }
    }

    /** One player's share: its material, then the two rolls, each at the novelty chance. */
    private static void pay(ServerLevel sl, LivingEntity boss, String kind, ServerPlayer p, boolean real, int level) {
        CompoundTag counts = persisted(p).getCompound(PAID);
        int repeats = counts.getInt(kind);
        SeededRandom rng = new SeededRandom(sl.getRandom().nextLong() ^ p.getUUID().getLeastSignificantBits());
        double chance = BossSpoils.chance(repeats);
        ItemStack material = material(kind);
        // A Wither summoned in an Incinerator pays by the Main's pressure it was stoked with (design 4b.3).
        int band = com.jams.relicforge.plenum.Incinerators.band(boss);
        if (band > 0) material.setCount(1 + band / 2);
        if (!material.isEmpty() && BossSpoils.material(repeats, rng.nextDouble())) give(p, material);
        if (real) {
            double fabled = BossSpoils.fabled(level) + Math.max(0, band) * BossSpoils.STOKED_FABLED;
            Rarity rarity = rng.nextDouble() < fabled ? Rarity.FABLED : Rarity.RARE;
            if (rng.nextDouble() < chance) give(p, RelicNbt.toStack(RelicContent.generator().generate(rarity, rng.nextLong(), lean(kind))));
            if (rng.nextDouble() < chance) {
                var art = RelicContent.artifactGenerator().generate(rng.nextLong(), ArtifactGenerator.Request.of(rarity, ArtifactGenerator.Source.FORGE));
                art.ifPresent(g -> give(p, ArtifactNbt.toStack(g)));
            }
            counts.putInt(kind, repeats + 1);
            persisted(p).put(PAID, counts);
        }
    }

    /** What each leans to: the Wither to fire and slag, the Dragon to slipping between places. */
    static Set<String> lean(String kind) {
        return kind.equals("wither") ? Set.of("ignite", "slag", "fire", "wither") : Set.of("blink", "phase", "teleport", "slip", "splice", "stitch");
    }

    /** The material each gives every striker (Knot Scale, Incinerator Ash). */
    static ItemStack material(String kind) {
        return new ItemStack(kind.equals("dragon") ? com.jams.relicforge.interstice.IntersticeRegistry.KNOT_SCALE.get()
                : com.jams.relicforge.plenum.PlenumRegistry.INCINERATOR_ASH.get());
    }

    /** Lands at {@code p}'s feet for them alone (a Dragon dies in the sky, a Wither over a grate). */
    public static void give(ServerPlayer p, ItemStack stack) {
        ItemEntity item = new ItemEntity(p.level(), p.getX(), p.getY() + 0.5, p.getZ(), stack);
        item.setTarget(p.getUUID());
        item.setNoPickUpDelay();
        p.level().addFreshEntity(item);
    }

    private static CompoundTag persisted(Player p) {
        CompoundTag data = p.getPersistentData();
        if (!data.contains(Player.PERSISTED_NBT_TAG)) data.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        return data.getCompound(Player.PERSISTED_NBT_TAG);
    }
}
