package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.core.leaf.ascend.AscendBook;
import com.jams.relicforge.core.leaf.ascend.Vows;
import com.jams.relicforge.party.Crews;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Oathbound (New Leaf, a new Path with its Illumination; depth pass step 5f). The rule: once a day, crouching at a
 * Ledger board, you swear the day's vow ({@link Vows}); every vow kept is a stack, each adding
 * {@link PathRules#OATH_STACK} to everything you deal (up to {@link PathRules#OATH_STACKS}); a vow broken bars the next
 * day's, and dying loses them all. Swearing rings a bell over you; keeping one rings it bright and gilds you, breaking
 * one cracks it. Branches: Penitent (Scourge: a broken vow costs no day; Penance; Hair Shirt: each stack also takes from
 * what you're dealt), Zealot (Witness, Banner; Crusade: twice the stacks), Knight (Chivalry, Sworn Blade; Unbroken Word:
 * death takes no stacks and breaks no vow). Trials: three vows kept, eight stacks held, three days' vows kept in a row,
 * a boss downed with five stacks.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendOath {
    private AscendOath() {}

    static final int GILT = 0xD8C890;
    /** Penance: what you're dealt with no vow standing. Hair Shirt: what each stack takes off it. */
    static final double PENANCE = 0.85, HAIR_SHIRT = 0.03;
    /** Witness: how near a crewmate's kill counts for your vow. Banner: how far keeping one mends. */
    static final double WITNESS_RANGE = 32, BANNER_RANGE = 16;
    /** Chivalry: against a creature set on a crewmate. Sworn Blade: while a vow stands sworn and not yet kept. */
    static final double CHIVALRY = 1.15, SWORN_BLADE = 1.10;
    /** Oath Boss: stacks held when a boss falls. */
    static final int BOSS_STACKS = 5;
    /** How long after a relic hit a kill is still the walker's (ticks). */
    static final int CREDIT = 10;

    private static final class Live {
        long seenDay = -1;
        Vec3 last;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.OATHBOUND, id);
    }

    static long day(ServerPlayer p) {
        return p.server.overworld().getDayTime() / 24000L;
    }

    private static AscendBook book(ServerPlayer p) {
        return SpatialCore.get(p).map(core -> core.stats().leaf().ascend()).orElse(null);
    }

    private static void dirty(ServerPlayer p) {
        SpatialCore.get(p).ifPresent(core -> core.stats().markDirty());
    }

    static int max(ServerPlayer p) {
        return PathRules.OATH_STACKS * (has(p, "crusade") ? 2 : 1);
    }

    /** A crouching walker at a Ledger board swears the day's vow; true if the board shouldn't open. */
    public static boolean swear(ServerPlayer p) {
        if (!AscendKit.walks(p, Path.OATHBOUND) || !p.isCrouching() || !p.getMainHandItem().isEmpty()) return false;
        AscendBook b = book(p);
        if (b == null) return false;
        settle(p, b);
        Vows.Swear r = Vows.swear(b, p.getUUID(), day(p));
        ServerLevel level = p.serverLevel();
        if (r != Vows.Swear.OK) {
            level.playSound(null, p.blockPosition(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.8f, 0.5f);
            return true;
        }
        dirty(p);
        LIVE.of(p).seenDay = day(p);
        level.playSound(null, p.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 0.9f, 0.8f);
        AscendKit.motes(p, GILT, 12, 0.9f);
        return true;
    }

    /** {@code by} toward the walker's vow of {@code kind}. */
    static void toward(ServerPlayer p, Vows.Kind kind, int by) {
        if (!AscendKit.walks(p, Path.OATHBOUND)) return;
        AscendBook b = book(p);
        if (b == null || Vows.sworn(b) != kind) return;
        boolean kept = Vows.advance(b, kind, by);
        dirty(p);
        if (kept) kept(p, b);
    }

    private static void kept(ServerPlayer p, AscendBook b) {
        int streak = Vows.keep(b, max(p));
        dirty(p);
        ServerLevel level = p.serverLevel();
        level.playSound(null, p.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 1f, 1.5f);
        level.playSound(null, p.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5f, 1.3f);
        AscendKit.motes(p, GILT, 30, 1.3f);
        AscendService.advance(p, "oath_kept", 1);
        AscendService.advance(p, "oath_stacks", 1);
        if (streak == 1) AscendService.reset(p, "oath_streak");
        AscendService.advance(p, "oath_streak", 1);
        if (has(p, "banner"))
            for (ServerPlayer o : Crews.near(p, p.position(), BANNER_RANGE)) {
                o.heal(o.getMaxHealth());
                o.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 1));
                AscendKit.motes(o, GILT, 10, 1f);
            }
    }

    private static void broken(ServerPlayer p, AscendBook b) {
        Vows.breakVow(b, !has(p, "scourge"));
        dirty(p);
        ServerLevel level = p.serverLevel();
        level.playSound(null, p.blockPosition(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.8f, 0.5f);
        level.playSound(null, p.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.4f, 0.5f);
        AscendKit.motes(p, 0x6A6050, 16, 1f);
    }

    /** A day gone by since the vow was sworn: a vow to do something is broken; one to keep from something, kept. */
    private static void settle(ServerPlayer p, AscendBook b) {
        Vows.Kind k = Vows.sworn(b);
        long today = day(p);
        if (k == null || Vows.swornOn(b) >= today) return;
        Live l = LIVE.of(p);
        if (!Vows.kept(b)) {
            // Kept from it only if the day was seen out (a walker offline when it turned just lets it lapse).
            if (k.abstain && l.seenDay == Vows.swornOn(b)) kept(p, b);
            else if (!k.abstain) broken(p, b);
        }
        Vows.clearVow(b);
        dirty(p);
    }

    /** A dose drunk breaks a vow of keeping sober. */
    static void drank(ServerPlayer p) {
        if (!AscendKit.walks(p, Path.OATHBOUND)) return;
        AscendBook b = book(p);
        if (b != null && Vows.sworn(b) == Vows.Kind.SOBER && !Vows.kept(b)) broken(p, b);
    }

    /** A Ledger contract finished. */
    static void contract(ServerPlayer p) {
        toward(p, Vows.Kind.CONTRACT, 1);
    }

    /** What the walker deals and is dealt. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        if (event.getSource().getEntity() instanceof ServerPlayer p && p != victim && AscendKit.walks(p, Path.OATHBOUND)) {
            AscendBook b = book(p);
            if (b != null) {
                double f = 1 + PathRules.OATH_STACK * Vows.stacks(b);
                if (has(p, "sworn_blade") && Vows.sworn(b) != null && !Vows.kept(b)) f *= SWORN_BLADE;
                if (has(p, "chivalry") && victim instanceof Mob m && m.getTarget() instanceof ServerPlayer t && t != p && Crews.same(p, t)) f *= CHIVALRY;
                event.setAmount(event.getAmount() * (float) f);
            }
        }
        if (victim instanceof ServerPlayer p && AscendKit.walks(p, Path.OATHBOUND)) {
            AscendBook b = book(p);
            if (b == null) return;
            double f = 1;
            if (has(p, "penance") && Vows.sworn(b) == null) f *= PENANCE;
            if (has(p, "hair_shirt")) f *= Math.max(0.4, 1 - HAIR_SHIRT * Vows.stacks(b));
            event.setAmount(event.getAmount() * (float) f);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        LivingEntity dead = event.getEntity();
        if (dead instanceof ServerPlayer p) {
            if (!AscendKit.walks(p, Path.OATHBOUND) || has(p, "unbroken_word")) return;
            AscendBook b = book(p);
            if (b == null) return;
            if (Vows.sworn(b) == Vows.Kind.UNBOWED && !Vows.kept(b)) broken(p, b);
            if (Vows.stacks(b) > 0) {
                Vows.clearStacks(b);
                AscendService.reset(p, "oath_stacks");
                dirty(p);
            }
            return;
        }
        if (AscendKit.boss(dead))
            for (ServerPlayer p : AscendKit.walkersNear(dead, Path.OATHBOUND)) {
                AscendBook b = book(p);
                if (b != null && Vows.stacks(b) >= BOSS_STACKS) AscendService.advance(p, "oath_boss", 1);
            }
        if (!(dead instanceof Enemy)) return;
        ServerPlayer k = event.getSource().getEntity() instanceof ServerPlayer sp ? sp : AscendKit.who(dead, AscendKit.credit(dead, CREDIT));
        if (k == null) return;
        boolean elite = AscendKit.elite(dead);
        if (AscendKit.walks(k, Path.OATHBOUND)) {
            toward(k, Vows.Kind.HUNT, 1);
            if (elite) toward(k, Vows.Kind.ELITES, 1);
        }
        // Witness: a crewmate's kill near a Zealot counts for the Zealot's vow.
        if (dead.level() instanceof ServerLevel level)
            for (ServerPlayer o : level.getEntitiesOfClass(ServerPlayer.class, dead.getBoundingBox().inflate(WITNESS_RANGE),
                    o -> o != k && has(o, "witness") && Crews.same(o, k))) {
                toward(o, Vows.Kind.HUNT, 1);
                if (elite) toward(o, Vows.Kind.ELITES, 1);
            }
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 11) return;
        if (!AscendKit.walks(p, Path.OATHBOUND) || !p.isAlive()) return;
        AscendBook b = book(p);
        if (b == null) return;
        settle(p, b);
        Live l = LIVE.of(p);
        l.seenDay = day(p);
        Vec3 at = p.position();
        if (l.last != null && Vows.sworn(b) == Vows.Kind.ROAD && !p.isPassenger()) {
            double moved = Math.sqrt(at.distanceToSqr(l.last.x, at.y, l.last.z));
            if (moved < 20) toward(p, Vows.Kind.ROAD, (int) Math.round(moved));
        }
        l.last = at;
    }
}
