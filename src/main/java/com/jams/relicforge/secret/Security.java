package com.jams.relicforge.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.secret.DefenderBodies;
import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.core.secret.SecurityRules;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/**
 * The Research Floor's security (plan 3, Jams 2026-10-31: "its own boss and a suite of more sci-fi robotic defender
 * facsimiles"). The floor is a hub, so its defenders stand dark in their docks and let people walk by
 * ({@link Facsimile#calmStoker}); the building only answers trespass. Turning a cell's valve, striking a defender or
 * walking into the Security hall sounds the alarm: the red lamps light, the klaxon goes, and every defender on the floor
 * comes for whoever set it off, for {@link SecurityRules#ALARM_TICKS} after the last offence. Walking into the hall also
 * wakes the Head of Security in its cradle if it's had its rest ({@link SecurityRules#HEAD_REST} after it was last let
 * go), or at once with a Security Keycard. Nothing is ever said: the lamps, the klaxon and the defenders turning are
 * the whole of it.
 *
 * <p>Defenders a dock lost come back {@link SecurityRules#DOCK_REST} after, while someone is on the floor and the alarm is
 * off. A sentry never leaves its post: it charges its lens (a red glow and a rising whine) and fires along its sight, so
 * the hall's pillars are cover. A seeker that sees someone lights them up for every defender to find.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Security {
    private Security() {}

    /** The floor's security in this world: the alarm, each dock's defender and the Head. */
    static final class State extends SavedData {
        long alarmUntil;
        boolean lit;
        final UUID[] docked = new UUID[ResearchPlan.PLAN.docks.size()];
        final long[] readyAt = new long[ResearchPlan.PLAN.docks.size()];
        @Nullable
        UUID head;
        long headReady;
        int headsLetGo;
        /** When a docked defender or the Head was last looked for and not found, with its chunks' entities all loaded. */
        long missingSince = -1;
        /** Bumped whenever the docks change (a new floor, a re-filing): a defender from an older one stands down. */
        int epoch;

        @Override
        public CompoundTag save(CompoundTag tag) {
            tag.putLong("AlarmUntil", alarmUntil);
            tag.putBoolean("Lit", lit);
            CompoundTag d = new CompoundTag();
            for (int i = 0; i < docked.length; i++) if (docked[i] != null) d.putUUID(Integer.toString(i), docked[i]);
            tag.put("Docked", d);
            tag.put("ReadyAt", new LongArrayTag(readyAt));
            if (head != null) tag.putUUID("Head", head);
            tag.putLong("HeadReady", headReady);
            tag.putInt("HeadsLetGo", headsLetGo);
            tag.putInt("Epoch", epoch);
            return tag;
        }

        static State load(CompoundTag tag) {
            State s = new State();
            s.alarmUntil = tag.getLong("AlarmUntil");
            s.lit = tag.getBoolean("Lit");
            CompoundTag d = tag.getCompound("Docked");
            for (int i = 0; i < s.docked.length; i++) if (d.hasUUID(Integer.toString(i))) s.docked[i] = d.getUUID(Integer.toString(i));
            long[] r = tag.getLongArray("ReadyAt");
            System.arraycopy(r, 0, s.readyAt, 0, Math.min(r.length, s.readyAt.length));
            s.head = tag.hasUUID("Head") ? tag.getUUID("Head") : null;
            s.headReady = tag.getLong("HeadReady");
            s.headsLetGo = tag.getInt("HeadsLetGo");
            s.epoch = tag.getInt("Epoch");
            return s;
        }
    }

    static State of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(State::load, State::new, "relicforge_research_security");
    }

    /** Whether the alarm is sounding on {@code level} (only ever on the Research Floor, and only on the server). */
    public static boolean roused(Level level) {
        return level instanceof ServerLevel sl && ResearchFloor.is(sl) && of(sl).alarmUntil > sl.getGameTime();
    }

    // --- the alarm ---------------------------------------------------------------------------------

    /** Someone did something the building won't stand for at {@code at}: the alarm, and every defender after them. */
    public static void rouse(ServerLevel level, BlockPos at, @Nullable Player culprit) {
        if (!ResearchFloor.is(level)) return;
        if (culprit != null && (culprit.isCreative() || culprit.isSpectator())) return;
        State s = of(level);
        long now = level.getGameTime();
        boolean was = s.alarmUntil > now;
        s.alarmUntil = now + SecurityRules.ALARM_TICKS;
        s.setDirty();
        if (!was) {
            lamps(level, s, true);
            level.playSound(null, at, com.jams.relicforge.secret.BuildingSounds.HUM_DROP, SoundSource.BLOCKS, 2.5f, 0.5f);
        }
        if (culprit == null) return;
        for (Facsimile f : defenders(level)) {
            f.provoke(SecurityRules.ALARM_TICKS);
            LivingEntity t = f.getTarget();
            if (t == null || !t.isAlive() || t.distanceToSqr(f) > culprit.distanceToSqr(f)) f.setTarget(culprit);
        }
    }

    private static void lamps(ServerLevel level, State s, boolean on) {
        s.lit = on;
        s.setDirty();
        HouseRunes.alarm(level);   // Jams 2026-11-02: the House's circuits and bands run red
        for (int[] a : ResearchPlan.PLAN.alarms) {
            BlockPos p = ResearchFloor.world(a);
            if (!level.isLoaded(p)) continue;
            BlockState st = level.getBlockState(p);
            if (st.is(Blocks.REDSTONE_LAMP) && st.getValue(RedstoneLampBlock.LIT) != on)
                level.setBlock(p, st.setValue(RedstoneLampBlock.LIT, on), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    /** Every defender loaded on the floor. */
    static List<Facsimile> defenders(ServerLevel level) {
        BlockPos o = ResearchFloor.ORIGIN;
        AABB box = new AABB(o.getX(), o.getY(), o.getZ(), o.getX() + ResearchPlan.PLAN.xs, o.getY() + ResearchPlan.Y, o.getZ() + ResearchPlan.PLAN.zs);
        // (by class: a Facsimile's hit parts share its entity type, and a type lookup would hand them back as Facsimiles)
        return level.getEntitiesOfClass(Facsimile.class, box, f -> f.isAlive() && f.defender() != null);
    }

    // --- every half second on the floor --------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !ResearchFloor.is(level)) return;
        long now = level.getGameTime();
        if (now % 10 != 0 || level.players().isEmpty()) return;
        State s = of(level);
        boolean on = s.alarmUntil > now;
        // Trespass: anyone in the Security hall.
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isCreative()) continue;
            BlockPos l = p.blockPosition().subtract(ResearchFloor.ORIGIN);
            if (!SecurityRules.inHall(ResearchPlan.PLAN, l.getX(), l.getY(), l.getZ())) continue;
            rouse(level, p.blockPosition(), p);
            on = true;
            wakeHead(level, p, false);
        }
        if (on) {
            if (!s.lit || now % 20 == 0) lamps(level, s, true);
            if (now % 40 == 0) klaxon(level);
            if (now % 40 == 0) seekersLook(level);
        } else if (s.lit) {
            lamps(level, s, false);
            level.playSound(null, ResearchFloor.world(ResearchPlan.PLAN.cradle), com.jams.relicforge.secret.BuildingSounds.RELAY, SoundSource.BLOCKS, 2f, 0.6f);
        }
        if (now % 200 == 0) {
            // A defender docked on an older floor (or before a re-filing) has no dock any more.
            // ...and one built before its kind's gait changed (rf700: servo, not stutter) is rebuilt at its dock.
            for (Facsimile f : defenders(level))
                if (f.getPersistentData().getInt(EPOCH) != s.epoch || !f.genome().gait().equals(f.defender().gait)) f.discard();
            restock(level, s, on);
        }
    }

    /** The klaxon, at the alarm lamp nearest each player (so it's everywhere, and loudest where the trouble is). */
    private static void klaxon(ServerLevel level) {
        for (ServerPlayer p : level.players()) {
            BlockPos best = null;
            double bd = Double.MAX_VALUE;
            for (int[] a : ResearchPlan.PLAN.alarms) {
                BlockPos w = ResearchFloor.world(a);
                double d = w.distSqr(p.blockPosition());
                if (d < bd) {
                    bd = d;
                    best = w;
                }
            }
            if (best == null || bd > 40 * 40) continue;
            boolean high = level.getGameTime() / 40 % 2 == 0;
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                    net.minecraft.core.Holder.direct(com.jams.relicforge.secret.BuildingSounds.KLAXON), SoundSource.BLOCKS,
                    best.getX() + 0.5, best.getY() + 0.5, best.getZ() + 0.5, 1.6f, high ? 0.75f : 0.6f, level.getRandom().nextLong()));
        }
    }

    /** A seeker that sees someone lights them up, and every defender near it turns on them. */
    private static void seekersLook(ServerLevel level) {
        List<Facsimile> all = defenders(level);
        for (Facsimile f : all) {
            if (f.defender() != DefenderBodies.Role.SEEKER) continue;
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator() || p.isCreative() || p.distanceToSqr(f) > SecurityRules.SEEKER_SIGHT * SecurityRules.SEEKER_SIGHT
                        || !f.hasLineOfSight(p)) continue;
                boolean fresh = !p.hasEffect(MobEffects.GLOWING);
                p.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100, 0, false, false, true));
                if (fresh) level.playSound(null, f.getX(), f.getEyeY(), f.getZ(), SoundEvents.SCULK_CLICKING, SoundSource.HOSTILE, 1.4f, 1.6f);
                for (Facsimile o : all)
                    if (o != f && o.distanceToSqr(p) < 32 * 32 && (o.getTarget() == null || !o.getTarget().isAlive())) o.setTarget(p);
                break;
            }
        }
    }

    /** Docks that lost their defender get one back once rested (only with the alarm off); the Head is checked on. */
    private static void restock(ServerLevel level, State s, boolean alarm) {
        long now = level.getGameTime();
        List<ResearchPlan.Dock> docks = ResearchPlan.PLAN.docks;
        boolean allLoaded = entitiesLoaded(level);
        boolean missing = false;
        for (int i = 0; i < docks.size() && i < s.docked.length; i++) {
            if (s.docked[i] != null) {
                Entity e = level.getEntity(s.docked[i]);
                if (e != null && e.isAlive()) continue;
                if (!entitiesLoaded(level, docks.get(i))) continue;   // it may be in a chunk that isn't in yet
                missing = true;
                if (s.missingSince < 0 || now - s.missingSince < 200) continue;
                s.docked[i] = null;   // gone some way that wasn't a death (a command): the dock fills again
            }
            if (alarm || now < s.readyAt[i]) continue;
            ResearchPlan.Dock d = docks.get(i);
            Facsimile f = spawn(level, i, d, Seeds.dock(level.getSeed(), i, now));
            if (f != null) s.docked[i] = f.getUUID();
        }
        if (s.head != null && allLoaded) {
            Entity h = level.getEntity(s.head);
            if (h == null || !h.isAlive()) {
                missing = true;
                if (s.missingSince >= 0 && now - s.missingSince >= 200) s.head = null;
            }
        }
        s.missingSince = missing ? (s.missingSince < 0 ? now : s.missingSince) : -1;
        s.setDirty();
    }

    /**
     * Whether the Security hall's chunks have their entities in (where the Head and most docks are; the unstable floor
     * is far too big to ask the same of all of it).
     */
    private static boolean entitiesLoaded(ServerLevel level) {
        BlockPos o = ResearchFloor.ORIGIN;
        int[] h = ResearchPlan.PLAN.hall;
        for (int cx = SectionPos.blockToSectionCoord(o.getX() + h[0]); cx <= SectionPos.blockToSectionCoord(o.getX() + h[3]); cx++)
            for (int cz = SectionPos.blockToSectionCoord(o.getZ() + h[2]); cz <= SectionPos.blockToSectionCoord(o.getZ() + h[5]); cz++)
                if (!level.areEntitiesLoaded(ChunkPos.asLong(cx, cz))) return false;
        return true;
    }

    /** Whether the chunk dock {@code d} stands in has its entities in. */
    private static boolean entitiesLoaded(ServerLevel level, ResearchPlan.Dock d) {
        BlockPos at = ResearchFloor.ORIGIN.offset(d.x(), d.y(), d.z());
        return level.areEntitiesLoaded(ChunkPos.asLong(SectionPos.blockToSectionCoord(at.getX()), SectionPos.blockToSectionCoord(at.getZ())));
    }

    /**
     * A new floor (or a new layout of it): the docks start empty and the alarm off; whatever defenders are loaded from
     * the old one are gone with it (the rest find no dock of theirs and stand down).
     */
    static void reset(ServerLevel level) {
        for (Facsimile f : defenders(level)) f.discard();
        State fresh = new State();
        fresh.epoch = of(level).epoch + 1;
        fresh.headsLetGo = of(level).headsLetGo;
        level.getDataStorage().set("relicforge_research_security", fresh);
    }

    static final String EPOCH = "relicforge_dock_epoch";

    /** Whether nothing's afoot that holds the building's shift: no alarm, no Head up. */
    static boolean quiet(ServerLevel level) {
        State s = of(level);
        if (s.alarmUntil > level.getGameTime() || s.lit) return false;
        if (s.head == null) return true;
        Entity h = level.getEntity(s.head);
        return h == null || !h.isAlive();
    }

    /** A defender for dock {@code index}, standing on its pad facing out. */
    @Nullable
    static Facsimile spawn(ServerLevel level, int index, ResearchPlan.Dock d, long seed) {
        BlockPos at = ResearchFloor.ORIGIN.offset(d.x(), d.y(), d.z());
        if (!level.isLoaded(at)) return null;
        Facsimile f = ModEntities.FACSIMILE.get().create(level);
        if (f == null) return null;
        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, d.yaw(), 0);
        f.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
        f.makeDefender(DefenderBodies.forDock(d.zone(), index), seed, index);
        f.getPersistentData().putInt(EPOCH, of(level).epoch);
        f.setYRot(d.yaw());
        f.setYHeadRot(d.yaw());
        f.yBodyRot = d.yaw();
        level.addFreshEntity(f);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 12, 0.3, 0.8, 0.3, 0.05);
        level.playSound(null, at, com.jams.relicforge.secret.BuildingSounds.HUM_BACK, SoundSource.HOSTILE, 0.6f, 1.6f);
        return f;
    }

    // --- the Head of Security -------------------------------------------------------------------------

    /** The Head rises from its cradle for {@code culprit} if it isn't up and has had its rest (a keycard: rest or not). */
    public static boolean wakeHead(ServerLevel level, @Nullable ServerPlayer culprit, boolean keycard) {
        if (!ResearchFloor.is(level)) return false;
        State s = of(level);
        long now = level.getGameTime();
        if (s.head != null) {
            Entity e = level.getEntity(s.head);
            if (e != null && e.isAlive() || !entitiesLoaded(level)) return false;
            s.head = null;
        }
        if (!keycard && now < s.headReady) return false;
        ResearchPlan plan = ResearchPlan.PLAN;
        BlockPos at = ResearchFloor.world(plan.cradle);
        int[] h = plan.hall;
        BlockPos o = ResearchFloor.ORIGIN;
        int[] arena = {o.getX() + h[0], o.getY() + h[1], o.getZ() + h[2], o.getX() + h[3], o.getY() + h[4], o.getZ() + h[5]};
        DepartmentHead head = DepartmentHead.summon(level, Vec3.atBottomCenterOf(at), BossSheet.RESEARCH_FLOOR,
                Seeds.head(level.getSeed(), s.headsLetGo), arena, null, culprit);
        if (head == null) return false;
        s.head = head.getUUID();
        s.setDirty();
        rouse(level, at, culprit);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.getX() + 0.5, at.getY() + 3, at.getZ() + 0.5, 60, 1.5, 2, 1.5, 0.2);
        level.playSound(null, at, com.jams.relicforge.secret.BuildingSounds.BOLT, SoundSource.HOSTILE, 3f, 0.4f);
        return true;
    }

    // --- what sets it off --------------------------------------------------------------------------

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Facsimile f) || f.defender() == null || !(f.level() instanceof ServerLevel level)) return;
        if (event.getSource().getEntity() instanceof Player p) rouse(level, f.blockPosition(), p);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level) || !ResearchFloor.is(level)) return;
        State s = of(level);
        long now = level.getGameTime();
        if (event.getEntity() instanceof Facsimile f && f.defender() != null && f.dock() >= 0 && f.dock() < s.docked.length) {
            if (f.getUUID().equals(s.docked[f.dock()])) s.docked[f.dock()] = null;
            s.readyAt[f.dock()] = now + SecurityRules.DOCK_REST;
            s.setDirty();
        } else if (event.getEntity() instanceof DepartmentHead h && h.getUUID().equals(s.head)) {
            s.head = null;
            s.headReady = now + SecurityRules.HEAD_REST;
            s.headsLetGo++;
            // The alarm winds down a few seconds after it falls.
            s.alarmUntil = Math.min(s.alarmUntil, now + 100);
            s.setDirty();
        }
    }

    /** For the op command: sound the alarm (or wake the Head, rest or not) where {@code p} stands. */
    public static boolean command(ServerPlayer p, boolean boss) {
        if (!(p.level() instanceof ServerLevel level) || !ResearchFloor.is(level)) return false;
        State s = of(level);
        long now = level.getGameTime();
        s.alarmUntil = now + SecurityRules.ALARM_TICKS;
        s.setDirty();
        lamps(level, s, true);
        return !boss || wakeHead(level, null, true);
    }

    /** Seeds for the defenders and the Head: the world's, so the same dock and the same visit build the same robot. */
    static final class Seeds {
        static long dock(long world, int index, long now) {
            return com.jams.relicforge.core.random.Seeds.combine(world, com.jams.relicforge.core.random.Seeds.ofString("defender" + index + "/" + now / 6000));
        }

        static long head(long world, int letGo) {
            return com.jams.relicforge.core.random.Seeds.combine(world, com.jams.relicforge.core.random.Seeds.ofString("head_of_security" + letGo));
        }
    }

    // --- goals -----------------------------------------------------------------------------------

    /** A calm defender goes back to its dock and stands there facing out; it lets go of anyone it was after. */
    public static final class PostGoal extends Goal {
        private final Facsimile f;
        private int repath;

        public PostGoal(Facsimile f) {
            this.f = f;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Nullable
        private ResearchPlan.Dock dock() {
            int i = f.dock();
            List<ResearchPlan.Dock> docks = ResearchPlan.PLAN.docks;
            return f.defender() == null || i < 0 || i >= docks.size() ? null : docks.get(i);
        }

        @Override
        public boolean canUse() {
            if (dock() == null || !f.calmStoker()) return false;
            if (f.getTarget() != null) f.setTarget(null);
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return canUse();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            ResearchPlan.Dock d = dock();
            if (d == null) return;
            Vec3 at = Vec3.atBottomCenterOf(ResearchFloor.ORIGIN.offset(d.x(), d.y(), d.z()));
            if (f.position().distanceToSqr(at) > 0.6) {
                if (repath-- <= 0 || f.getNavigation().isDone()) {
                    repath = 20;
                    f.getNavigation().moveTo(at.x, at.y, at.z, 0.9);
                }
                return;
            }
            f.getNavigation().stop();
            f.setYRot(d.yaw());
            f.setYHeadRot(d.yaw());
            f.yBodyRot = d.yaw();
            f.setXRot(0);
        }
    }

    /**
     * A roused sentry holds its post and fires along its sight: its lens glows and whines for {@link SecurityRules#CHARGE}
     * ticks, and if its quarry is still in sight it lands; break the line (a pillar, a corner) and the charge is lost.
     */
    public static final class SentryGoal extends Goal {
        private static final DustParticleOptions RED = new DustParticleOptions(new Vector3f(1f, 0.15f, 0.1f), 1.2f);
        private final Facsimile f;
        private int charge, cooldown;

        public SentryGoal(Facsimile f) {
            this.f = f;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return f.defender() == DefenderBodies.Role.SENTRY && !f.calmStoker() && f.getTarget() != null && f.getTarget().isAlive();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void stop() {
            charge = 0;
        }

        @Override
        public void tick() {
            LivingEntity t = f.getTarget();
            if (t == null || !(f.level() instanceof ServerLevel sl)) return;
            f.getNavigation().stop();
            f.getLookControl().setLookAt(t, 30, 30);
            if (cooldown > 0) {
                cooldown--;
                return;
            }
            boolean sees = f.distanceToSqr(t) < SecurityRules.SENTRY_RANGE * SecurityRules.SENTRY_RANGE && f.hasLineOfSight(t);
            if (!sees) {
                if (charge > 0) sl.playSound(null, f.getX(), f.getEyeY(), f.getZ(), com.jams.relicforge.secret.BuildingSounds.HUM_DROP, SoundSource.HOSTILE, 0.5f, 2f);
                charge = 0;
                return;
            }
            Vec3 eye = f.getEyePosition();
            if (charge == 0) sl.playSound(null, eye.x, eye.y, eye.z, com.jams.relicforge.secret.BuildingSounds.RELAY, SoundSource.HOSTILE, 1.2f, 1.8f);
            charge++;
            if (charge % 2 == 0) {
                Vec3 lens = eye.add(f.getLookAngle().scale(0.6));
                sl.sendParticles(RED, lens.x, lens.y, lens.z, 1 + charge / 10, 0.05, 0.05, 0.05, 0);
            }
            if (charge < SecurityRules.CHARGE) return;
            charge = 0;
            cooldown = SecurityRules.SENTRY_COOLDOWN;
            Vec3 to = t.getBoundingBox().getCenter();
            HitResult block = sl.clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, f));
            Vec3 end = block.getType() == HitResult.Type.MISS ? to : block.getLocation();
            int steps = (int) Math.ceil(eye.distanceTo(end) * 2);
            for (int i = 0; i <= steps; i++) {
                Vec3 q = eye.lerp(end, i / (double) Math.max(1, steps));
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, q.x, q.y, q.z, 1, 0.02, 0.02, 0.02, 0);
            }
            sl.playSound(null, eye.x, eye.y, eye.z, com.jams.relicforge.secret.BuildingSounds.CRACK, SoundSource.HOSTILE, 0.5f, 2f);
            if (block.getType() != HitResult.Type.MISS) return;
            float dmg = (float) (f.getAttributeValue(Attributes.ATTACK_DAMAGE) * SecurityRules.BOLT_SCALE);
            if (t.hurt(sl.damageSources().mobAttack(f), Math.max(2f, dmg)))
                t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 1));
        }
    }
}
