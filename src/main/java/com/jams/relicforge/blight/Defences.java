package com.jams.relicforge.blight;

import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightTetherBlock;
import com.jams.relicforge.blight.block.BlightThornBlock;
import com.jams.relicforge.blight.block.BlightTurretBlockEntity;
import com.jams.relicforge.blight.block.BlightWardBlockEntity;
import com.jams.relicforge.core.blight.works.Defence;
import com.jams.relicforge.core.blight.works.HivePlan;
import com.jams.relicforge.core.blight.works.Part;
import com.jams.relicforge.entity.BlightFilament;
import com.jams.relicforge.entity.BlightSentry;
import com.jams.relicforge.entity.BlightShard;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A Hive's defences in the world (rf214; part 4, the Works, step 4; project file blight/blight-works-design.md section
 * 7, Jams's answers 40A to 43A). Everything is the Blight's own machinery, no creatures (its sentries aside, which it
 * prints): the Ward's pylons and the shield membrane between them, lens turrets, thorn fields, tether posts on its
 * conduits, the galleries' mortars and sentry ports, the Pulse and the Crown's Static. The fixed parts are cells of its
 * Works ({@link HivePlan}), so they are built, broken and mended like the rest; this is what makes them act.
 *
 * <p>They act only at players the Hive has noticed (Tenders' list), in its territory; before that they are quiet
 * machinery to study. The Heart can't be struck while any Ward pylon stands (or its Lord is near). A Crown that sees
 * you, or a mark a Lancet or a sentry left on you, makes the turrets and mortars lead their shots.
 */
public final class Defences {
    private Defences() {}

    /** What a Hive's defences are doing (not saved: they start quiet). */
    static final class State {
        int pylonsUp;
        final Map<Long, Long> mortarAt = new HashMap<>();
        final Map<Long, Spin> spinning = new HashMap<>();
        final Map<Long, Long> tetherRest = new HashMap<>();
        final Map<Long, UUID> sentries = new HashMap<>();
        final Map<Long, Long> portAt = new HashMap<>();
        final Map<UUID, Long> crownSaw = new HashMap<>();
        double pulse = -1;
        final Set<UUID> pulseHit = new HashSet<>();
        boolean pulseNext;
    }

    /** A tether post spinning up at someone, to fire at {@code at}. */
    record Spin(UUID target, long at) {}

    private static final Map<Long, State> STATES = new HashMap<>();

    static State state(Hives.Hive h) {
        return STATES.computeIfAbsent(h.id, k -> new State());
    }

    /** How many of a Hive's Ward pylons stand (at the last look). */
    public static int pylonsUp(Hives.Hive h) {
        State st = STATES.get(h.id);
        return st == null ? 0 : st.pylonsUp;
    }

    // --- every tick, for a Hive near a player ----------------------------------------------------------------------

    static void tick(ServerLevel level, Hives.Hive h, long now) {
        State st = state(h);
        if (HiveMind.hushed(level, h)) return; // they hold their fire through the hush (rf217)
        if (now == h.hushAt + com.jams.relicforge.core.blight.works.Notice.HUSH) {
            // The hush ends: the chord comes back a semitone down, everything turned to you.
            for (ServerPlayer p : level.players()) {
                if (!p.blockPosition().closerThan(h.heart, h.radius() + 32)) continue;
                level.playSound(null, p.blockPosition(), net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), net.minecraft.sounds.SoundSource.HOSTILE, 3f, 0.5f);
                level.playSound(null, p.blockPosition(), net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), net.minecraft.sounds.SoundSource.HOSTILE, 3f, (float) (0.5 * Math.pow(2, 6 / 12.0)));
                level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, net.minecraft.sounds.SoundSource.HOSTILE, 3f, 0.5f);
            }
        }
        if ((now + Math.floorMod(h.id, 20)) % 20 == 0) ward(level, h, st);
        if ((now + Math.floorMod(h.id, 20)) % 20 == 5) watch(level, h);
        int strain = h.strain(now);
        List<ServerPlayer> foes = foes(level, h, now);
        if (now % 10 == 0) crown(level, h, st, foes, strain, now);
        for (BlockPos p : HiveWorks.parts(level, h, Part.TURRET)) {
            if (level.isLoaded(p) && level.getBlockEntity(p) instanceof BlightTurretBlockEntity be) turret(level, h.aspect.colour, st, be, foes, strain, now);
        }
        if (now % 5 == 0) {
            tethers(level, h, st, foes, strain, now);
            mortars(level, h, st, foes, strain, now);
        }
        if ((now + Math.floorMod(h.id, 20)) % 20 == 10) ports(level, h, st, foes, strain, now);
        pulse(level, h, st, foes, strain, now);
    }

    /** How near a standing Work a player may come before the Works notice them (the design's section 2: 24 blocks). */
    static final int NOTICE = 24;

    /**
     * The Works notice whoever comes within {@link #NOTICE} of one that stands, or into a turret's or a tether post's
     * sight (rf221: they used to wait for a Tender or a broken block, so walking up to a turret did nothing).
     */
    static void watch(ServerLevel level, Hives.Hive h) {
        Map<UUID, Long> noticed = Tenders.noticed(h);
        long now = level.getGameTime();
        for (ServerPlayer p : level.players()) {
            if (p.isCreative() || p.isSpectator() || !near(h, p) || noticed.getOrDefault(p.getUUID(), 0L) > now) continue;
            if (seen(level, h, p)) Tenders.notice(level, h, p);
        }
    }

    private static boolean seen(ServerLevel level, Hives.Hive h, ServerPlayer p) {
        var plan = HiveWorks.plan(h);
        // Marked (the Annex, step 7c): the Works know them from 64 blocks, not 24.
        int notice = Marks.marked(p) ? com.jams.relicforge.core.rank.Grafts.MARK_NOTICE : NOTICE;
        for (HiveWorks.Work w : h.works.values()) {
            if (!w.stood()) continue;
            var site = plan.site(w.kind());
            double dx = p.getX() - (h.heart.getX() + site.x() + 0.5), dz = p.getZ() - (h.heart.getZ() + site.z() + 0.5);
            double reach = notice + com.jams.relicforge.core.blight.works.HivePlan.siteRadius(w.kind(), plan.order(), plan.proportion());
            if (dx * dx + dz * dz <= reach * reach && Math.abs(p.getY() - (h.heart.getY() + w.y)) <= notice) return true;
        }
        Vec3 eye = p.getEyePosition();
        for (BlockPos t : HiveWorks.parts(level, h, Part.TURRET)) {
            Vec3 at = Vec3.atCenterOf(t);
            if (at.distanceTo(eye) <= Defence.TURRET_RANGE && clear(level, at.add(eye.subtract(at).normalize().scale(0.8)), eye)) return true;
        }
        for (BlockPos t : HiveWorks.parts(level, h, Part.TETHER)) {
            Vec3 at = Vec3.atCenterOf(t).add(0, 0.4, 0);
            if (at.distanceTo(eye) <= Defence.TETHER_RANGE && clear(level, at.add(eye.subtract(at).normalize().scale(0.8)), eye)) return true;
        }
        return false;
    }

    /** The players the Hive has noticed that are still in its territory, alive and playing. */
    static List<ServerPlayer> foes(ServerLevel level, Hives.Hive h, long now) {
        Map<UUID, Long> noticed = Tenders.noticed(h);
        if (noticed.isEmpty()) return List.of();
        List<ServerPlayer> out = new ArrayList<>();
        for (Map.Entry<UUID, Long> e : noticed.entrySet()) {
            if (e.getValue() < now) continue;
            Player p = level.getPlayerByUUID(e.getKey());
            if (p instanceof ServerPlayer sp && sp.isAlive() && !sp.isCreative() && !sp.isSpectator() && near(h, sp)) out.add(sp);
        }
        return out;
    }

    /** Whether the Hive has noticed {@code p} (and they're in its territory). */
    static boolean foe(ServerLevel level, Hives.Hive h, Player p) {
        Long until = Tenders.noticed(h).get(p.getUUID());
        return until != null && until >= level.getGameTime() && !p.isCreative() && !p.isSpectator() && near(h, p);
    }

    /** In its territory, or by its Works where they stand past it (a young Hive's reach is smaller than its plan), or up its Apex. */
    static boolean near(Hives.Hive h, Entity p) {
        double dx = p.getX() - h.heart.getX() - 0.5, dz = p.getZ() - h.heart.getZ() - 0.5, dy = p.getY() - h.heart.getY();
        double r = Math.max(h.radius(), 48);
        return dx * dx + dz * dz <= r * r && dy >= -BELOW && dy <= 128;
    }

    private static final int BELOW = com.jams.relicforge.core.blight.HiveGrowth.HEIGHT;

    /** Whether its defences lead their shots at {@code p}: a Crown sees them, or they carry a mark. */
    static boolean sharp(State st, Player p, long now) {
        Long saw = st.crownSaw.get(p.getUUID());
        return (saw != null && saw >= now) || p.getPersistentData().getLong(Tenders.MARKED) >= now;
    }

    // --- the Ward ---------------------------------------------------------------------------------------------------

    /** How many shield blocks the Ward regrows per look (every second). */
    private static final int SHIELD_GROW = 10;

    /**
     * The Ward: which pylons' cores stand; between every two neighbours that do, a beam and a shield membrane (grown a
     * little at a time); where either has fallen, its wall comes down. The Heart is warded while any stands.
     */
    private static void ward(ServerLevel level, Hives.Hive h, State st) {
        HiveWorks.Work apex = h.works.get(HivePlan.Kind.APEX);
        HivePlan.Plan p = HiveWorks.plan(h);
        int was = st.pylonsUp;
        if (apex == null) {
            st.pylonsUp = 0;
        } else {
            List<int[]> pylons = HivePlan.wardPylons(p);
            int n = pylons.size();
            BlockPos[] cores = new BlockPos[n];
            boolean[] up = new boolean[n];
            int count = 0;
            for (int i = 0; i < n; i++) {
                cores[i] = h.heart.offset(pylons.get(i)[0], apex.y + HivePlan.WARD_CORE, pylons.get(i)[1]);
                up[i] = level.isLoaded(cores[i]) && level.getBlockState(cores[i]).is(ModBlocks.BLIGHT_WARD.get());
                if (up[i]) count++;
            }
            st.pylonsUp = count;
            int[] grow = {SHIELD_GROW};
            BlockState shield = ModBlocks.BLIGHT_SHIELD.get().defaultBlockState().setValue(BlightBlocks.ASPECT, h.aspect.ordinal());
            for (int i = 0; i < n; i++) {
                boolean want = up[i] && up[(i + 1) % n];
                if (up[i] && level.getBlockEntity(cores[i]) instanceof BlightWardBlockEntity be) be.link(want ? cores[(i + 1) % n] : null);
                for (int[] c : HivePlan.wardWall(p, i)) {
                    for (int y = 0; y <= HivePlan.SHIELD_TOP; y++) {
                        BlockPos q = h.heart.offset(c[0], apex.y + y, c[1]);
                        if (!level.isLoaded(q)) continue;
                        BlockState s = level.getBlockState(q);
                        if (want) {
                            if (grow[0] > 0 && (s.isAir() || s.canBeReplaced()) && !s.is(ModBlocks.BLIGHT_SHIELD.get())) {
                                level.setBlock(q, shield, 3);
                                grow[0]--;
                                if (level.getRandom().nextInt(4) == 0) level.playSound(null, q, SoundEvents.HONEY_BLOCK_PLACE, SoundSource.HOSTILE, 0.7f, 0.6f);
                            }
                        } else if (s.is(ModBlocks.BLIGHT_SHIELD.get())) {
                            // Its pylon is down: this section falls.
                            level.removeBlock(q, false);
                            if (y == 0 || level.getRandom().nextInt(3) == 0)
                                level.sendParticles(dust(h, 1.4f), q.getX() + 0.5, q.getY() + 0.5, q.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0);
                            if (y == 0) level.playSound(null, q, SoundEvents.HONEY_BLOCK_BREAK, SoundSource.HOSTILE, 1f, 0.5f);
                        }
                    }
                }
            }
            if (count < was) {
                level.playSound(null, h.heart, SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 4, 0.5f);
            }
        }
        if ((was > 0) != (st.pylonsUp > 0)) Hives.refreshWard(level, h);
    }

    // --- the Crown and the Static -----------------------------------------------------------------------------------

    /** The Crown's lens, where it stands (null if the Hive has no Crown, or it is broken). */
    static BlockPos crownLens(ServerLevel level, Hives.Hive h, int strain) {
        HiveWorks.Work apex = h.works.get(HivePlan.Kind.APEX);
        if (apex == null || !HivePlan.crown(apex.shapeStrain)) return null;
        BlockPos p = h.heart.offset(0, apex.y + HivePlan.crownLens(apex.shapeStrain), 0);
        return level.isLoaded(p) && level.getBlockState(p).is(ModBlocks.BLIGHT_LENS.get()) ? p : null;
    }

    /** Every half second: the Crown looks for the noticed; whoever it sees carries the Static, and is led. */
    private static void crown(ServerLevel level, Hives.Hive h, State st, List<ServerPlayer> foes, int strain, long now) {
        st.crownSaw.values().removeIf(t -> t < now);
        if (foes.isEmpty()) return;
        BlockPos lens = crownLens(level, h, strain);
        if (lens == null) return;
        Vec3 eye = Vec3.atCenterOf(lens);
        for (ServerPlayer p : foes) {
            Vec3 at = p.getEyePosition();
            if (at.distanceTo(eye) > Defence.STATIC_REACH) continue;
            Vec3 from = eye.add(at.subtract(eye).normalize().scale(0.9)); // out of the lens's own block
            if (!clear(level, from, at)) continue;
            boolean fresh = !st.crownSaw.containsKey(p.getUUID());
            st.crownSaw.put(p.getUUID(), now + Defence.STATIC_HOLD);
            p.addEffect(new MobEffectInstance(ModEffects.BLIGHT_STATIC.get(), Defence.STATIC_HOLD, 0, true, false, true));
            if (fresh) level.playSound(null, p.blockPosition(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 0.5f, 1.8f);
        }
    }

    /** Whether nothing solid lies between two points (the Hive's membranes and shields count as solid). */
    static boolean clear(ServerLevel level, Vec3 a, Vec3 b) {
        return level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null)).getType() == HitResult.Type.MISS;
    }

    // --- lens turrets -----------------------------------------------------------------------------------------------

    private static void turret(ServerLevel level, int colour, State st, BlightTurretBlockEntity be, List<ServerPlayer> foes, int strain, long now) {
        Vec3 eye = be.eye();
        if (be.target >= 0) {
            Entity e = level.getEntity(be.target);
            long t = now - be.lockedAt;
            if (!(e instanceof ServerPlayer p) || !foes.contains(p) || p.getEyePosition().distanceTo(eye) > Defence.TURRET_RANGE + 4) {
                unlock(be);
                return;
            }
            Vec3 chest = p.position().add(0, p.getBbHeight() * 0.55, 0);
            if (be.held == null) {
                // Tracking: break its line of sight and it lets go.
                if (!clear(level, eye.add(chest.subtract(eye).normalize().scale(0.5)), chest)) {
                    unlock(be);
                    return;
                }
                if (t >= Defence.TURRET_CHARGE - Defence.TURRET_HOLD) {
                    if (be.lead) {
                        Vec3 v = p.getDeltaMovement();
                        double[] l = Defence.lead(new double[]{chest.x, chest.y, chest.z}, new double[]{v.x, v.y, v.z}, Defence.TURRET_HOLD);
                        be.held = new Vec3(l[0], l[1], l[2]);
                    } else be.held = chest;
                    be.sync();
                    level.playSound(null, be.getBlockPos(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 1.5f, 1.8f);
                }
            } else if (t >= Defence.TURRET_CHARGE) {
                fire(level, colour, be, eye, be.held, strain, now);
            }
            return;
        }
        if (foes.isEmpty() || now - be.firedAt < Defence.TURRET_REST || (now + be.getBlockPos().hashCode()) % 5 != 0) return;
        ServerPlayer best = null;
        double bd = Defence.TURRET_RANGE;
        for (ServerPlayer p : foes) {
            Vec3 chest = p.position().add(0, p.getBbHeight() * 0.55, 0);
            double d = chest.distanceTo(eye);
            if (d < bd && clear(level, eye.add(chest.subtract(eye).normalize().scale(0.5)), chest)) {
                bd = d;
                best = p;
            }
        }
        if (best == null) return;
        be.target = best.getId();
        be.lockedAt = now;
        be.held = null;
        be.lead = sharp(st, best, now);
        be.sync();
        level.playSound(null, be.getBlockPos(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.6f, 1.7f);
    }

    private static void unlock(BlightTurretBlockEntity be) {
        be.target = -1;
        be.held = null;
        be.sync();
    }

    /** The beam: along the held aim to the first block or the first creature not of the Blight. */
    private static void fire(ServerLevel level, int colour, BlightTurretBlockEntity be, Vec3 eye, Vec3 aim, int strain, long now) {
        Vec3 dir = aim.subtract(eye).normalize();
        Vec3 start = eye.add(dir.scale(0.5)), far = eye.add(dir.scale(Defence.TURRET_RANGE + 4));
        var block = level.clip(new ClipContext(start, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
        Vec3 end = block.getType() == HitResult.Type.MISS ? far : block.getLocation();
        LivingEntity hit = null;
        double hd = Double.MAX_VALUE;
        for (Entity e : level.getEntities((Entity) null, new AABB(start, end).inflate(1), e -> e instanceof LivingEntity l && l.isAlive() && !kin(l))) {
            var on = e.getBoundingBox().inflate(0.3).clip(start, end);
            if (on.isEmpty()) continue;
            double d = on.get().distanceToSqr(start);
            if (d < hd) {
                hd = d;
                hit = (LivingEntity) e;
                end = on.get();
            }
        }
        if (hit != null && !(hit instanceof Player pl && (pl.isCreative() || pl.isSpectator()))) {
            hit.hurt(level.damageSources().magic(), Defence.turretDamage(strain));
            hit.setSecondsOnFire(2);
        }
        be.beam = end;
        be.firedAt = now;
        be.target = -1;
        be.held = null;
        be.sync();
        level.playSound(null, be.getBlockPos(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 0.7f, 1.9f);
        double len = end.distanceTo(start);
        for (double s = 0; s < len; s += 1.5) {
            Vec3 q = start.add(dir.scale(s));
            level.sendParticles(dust(colour, 1f), q.x, q.y, q.z, 1, 0.05, 0.05, 0.05, 0);
        }
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z, 10, 0.2, 0.2, 0.2, 0.3);
    }

    /** Whether something is the Blight's own (never a defence's target). */
    static boolean kin(LivingEntity e) {
        if (e instanceof com.jams.relicforge.entity.BlightTender || e instanceof com.jams.relicforge.entity.BlightConstruct || e instanceof BlightSentry
                || e instanceof com.jams.relicforge.entity.AnnexConstruct) return true;
        return e instanceof Mob m && Blight.get(m) != null;
    }

    // --- thorn fields -----------------------------------------------------------------------------------------------

    /** Someone stepped on a quiet thorn cell: if the Hive has noticed them, it flares, and spikes a moment later. */
    public static void thornStep(ServerLevel level, BlockPos pos, BlockState state, Entity entity) {
        if (!(entity instanceof ServerPlayer p) || p.isCreative() || p.isSpectator()) return;
        Hives.Hive h = Hives.of(level).at(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
        // On a Hold's floor (rf233) everyone is noticed; elsewhere the Hive must have noticed them.
        int[] hold = Holds.trapsAt(level, pos);
        if (hold == null && (h == null || !foe(level, h, p))) return;
        level.setBlock(pos, state.setValue(BlightThornBlock.PHASE, 1), 3);
        level.scheduleTick(pos, state.getBlock(), Defence.THORN_FLARE);
        level.playSound(null, pos, SoundEvents.SCULK_CLICKING, SoundSource.HOSTILE, 1.2f, 1.6f);
        level.sendParticles(dust(hold != null ? hold[1] : h.aspect.colour, 1.1f), pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 8, 0.3, 0.02, 0.3, 0);
    }

    /** A thorn cell's next phase: flaring to spiked (hurting whatever stands on it), spiked to resting, resting to quiet. */
    public static void thornTick(ServerLevel level, BlockPos pos, BlockState state) {
        int phase = state.getValue(BlightThornBlock.PHASE);
        switch (phase) {
            case 1 -> {
                level.setBlock(pos, state.setValue(BlightThornBlock.PHASE, 2), 3);
                level.scheduleTick(pos, state.getBlock(), Defence.THORN_SPIKED);
                Hives.Hive h = Hives.of(level).at(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
                int[] hold = Holds.trapsAt(level, pos);
                int strain = hold != null ? hold[0] : h != null ? h.strain(level.getGameTime()) : 0;
                level.playSound(null, pos, SoundEvents.POINTED_DRIPSTONE_LAND, SoundSource.HOSTILE, 1.4f, 0.6f);
                level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 1f, 0.5f);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos.above()).expandTowards(0, 0.5, 0), e -> !kin(e))) {
                    if (e instanceof Player pl && (pl.isCreative() || pl.isSpectator())) continue;
                    e.hurt(level.damageSources().stalagmite(), Defence.thornDamage(strain));
                    e.setDeltaMovement(e.getDeltaMovement().add(0, 0.45, 0));
                    e.hurtMarked = true;
                }
            }
            case 2 -> {
                level.setBlock(pos, state.setValue(BlightThornBlock.PHASE, 3), 3);
                level.scheduleTick(pos, state.getBlock(), Defence.THORN_REST);
            }
            case 3 -> level.setBlock(pos, state.setValue(BlightThornBlock.PHASE, 0), 3);
            default -> {}
        }
    }

    // --- tether posts -----------------------------------------------------------------------------------------------

    private static void tethers(ServerLevel level, Hives.Hive h, State st, List<ServerPlayer> foes, int strain, long now) {
        for (BlockPos p : HiveWorks.parts(level, h, Part.TETHER)) {
            if (!level.isLoaded(p)) continue;
            BlockState s = level.getBlockState(p);
            long key = p.asLong();
            if (!s.is(ModBlocks.BLIGHT_TETHER.get())) {
                st.spinning.remove(key);
                continue;
            }
            Vec3 tip = Vec3.atLowerCornerOf(p).add(0.5, 0.9, 0.5);
            Spin spin = st.spinning.get(key);
            if (spin != null) {
                if (now < spin.at()) {
                    if ((spin.at() - now) % 10 == 0) level.playSound(null, p, SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 1.5f, 2f);
                    continue;
                }
                st.spinning.remove(key);
                level.setBlock(p, s.setValue(BlightTetherBlock.SPIN, false), 3);
                st.tetherRest.put(key, now + Defence.TETHER_REST);
                Player target = level.getPlayerByUUID(spin.target());
                if (target instanceof ServerPlayer sp && foes.contains(sp) && sp.getEyePosition().distanceTo(tip) <= Defence.TETHER_RANGE + 1
                        && clear(level, tip.add(0, 0.4, 0), sp.getEyePosition()) && !held(level, sp)) {
                    BlightFilament f = ModEntities.BLIGHT_FILAMENT.get().create(level);
                    if (f != null) {
                        f.setup(p, sp, h.aspect.colour, Defence.tetherHold(strain));
                        level.addFreshEntity(f);
                        level.playSound(null, p, SoundEvents.FISHING_BOBBER_THROW, SoundSource.HOSTILE, 1.5f, 0.5f);
                        level.playSound(null, sp.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 1.5f, 0.6f);
                        sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("blight.relicforge.tethered"), true);
                    }
                }
                continue;
            }
            if (foes.isEmpty() || st.tetherRest.getOrDefault(key, 0L) > now) continue;
            for (ServerPlayer sp : foes) {
                if (sp.getEyePosition().distanceTo(tip) > Defence.TETHER_RANGE || held(level, sp) || !clear(level, tip.add(0, 0.4, 0), sp.getEyePosition())) continue;
                st.spinning.put(key, new Spin(sp.getUUID(), now + Defence.TETHER_SPIN));
                level.setBlock(p, s.setValue(BlightTetherBlock.SPIN, true), 3);
                level.playSound(null, p, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.2f, 2f);
                break;
            }
        }
    }

    private static boolean held(ServerLevel level, Player p) {
        return !level.getEntitiesOfClass(BlightFilament.class, p.getBoundingBox().inflate(4), f -> f.heldId() == p.getId()).isEmpty();
    }

    // --- mortars ----------------------------------------------------------------------------------------------------

    private static void mortars(ServerLevel level, Hives.Hive h, State st, List<ServerPlayer> foes, int strain, long now) {
        if (foes.isEmpty()) return;
        for (BlockPos p : HiveWorks.parts(level, h, Part.MORTAR)) mortar(level, p, st, foes, strain, h.aspect.colour, h.id, now);
    }

    private static void mortar(ServerLevel level, BlockPos p, State st, List<ServerPlayer> foes, int strain, int colour, long hive, long now) {
        long key = p.asLong();
        if (st.mortarAt.getOrDefault(key, 0L) > now || !level.isLoaded(p) || !level.getBlockState(p).is(ModBlocks.BLIGHT_MORTAR.get())) return;
        ServerPlayer best = null;
        double bd = Defence.MORTAR_RANGE;
        for (ServerPlayer sp : foes) {
            double d = Math.hypot(sp.getX() - p.getX() - 0.5, sp.getZ() - p.getZ() - 0.5);
            if (d < bd && d > 4 && sp.getY() < p.getY()) {
                bd = d;
                best = sp;
            }
        }
        if (best == null) return;
        // Each mortar on its own count, so a gallery's don't all lob at once.
        st.mortarAt.put(key, now + Defence.MORTAR_EVERY + Math.floorMod(key * 31, 40));
        Vec3 at = best.position();
        if (sharp(st, best, now)) {
            Vec3 v = best.getDeltaMovement();
            double[] l = Defence.lead(new double[]{at.x, at.y, at.z}, new double[]{v.x, 0, v.z}, Defence.MORTAR_FLIGHT / 2);
            at = new Vec3(l[0], at.y, l[2]);
        }
        at = new Vec3(at.x, floor(level, at), at.z);
        BlightShard shard = ModEntities.BLIGHT_SHARD.get().create(level);
        if (shard == null) return;
        Vec3 muzzle = Vec3.atLowerCornerOf(p).add(0.5, 1.1, 0.5);
        shard.setup(muzzle, at, colour, hive, strain);
        level.addFreshEntity(shard);
        level.playSound(null, p, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.HOSTILE, 2f, 0.5f);
        level.sendParticles(dust(colour, 1.4f), muzzle.x, muzzle.y, muzzle.z, 10, 0.2, 0.2, 0.2, 0.02);
    }

    // --- in a Hold (rf233) ------------------------------------------------------------------------------------------

    /**
     * A Hold floor's machinery, every tick while someone is on it: its turrets and mortars act at every player on the
     * floor (a Hold has noticed you the moment you're in it). {@code key} names the floor's state.
     */
    static void hold(ServerLevel level, long key, int colour, long hive, int strain, List<BlockPos> turrets, List<BlockPos> mortars,
                     List<ServerPlayer> foes, long now) {
        State st = STATES.computeIfAbsent(key, k -> new State());
        for (BlockPos p : turrets) {
            if (level.isLoaded(p) && level.getBlockEntity(p) instanceof BlightTurretBlockEntity be) turret(level, colour, st, be, foes, strain, now);
        }
        if (now % 5 == 0 && !foes.isEmpty()) for (BlockPos p : mortars) mortar(level, p, st, foes, strain, colour, hive, now);
    }

    // --- in the Annex (part 5, step 4) --------------------------------------------------------------------------------

    /**
     * An Annex region's lens turrets, every tick while someone is in it: each acts only at those within its sight
     * ({@code sight}, blocks, per player: less for whoever keeps low). Returns the players a turret locked on this tick
     * (being seen is noise). {@code key} names the region's state.
     */
    public static List<ServerPlayer> annex(ServerLevel level, long key, int colour, int strain, List<BlockPos> turrets, List<ServerPlayer> foes,
                                           java.util.function.ToDoubleFunction<ServerPlayer> sight, long now) {
        State st = STATES.computeIfAbsent(key, k -> new State());
        List<ServerPlayer> locked = new java.util.ArrayList<>();
        List<ServerPlayer> sees = new java.util.ArrayList<>(foes.size());
        for (BlockPos p : turrets) {
            if (!level.isLoaded(p) || !(level.getBlockEntity(p) instanceof BlightTurretBlockEntity be)) continue;
            Vec3 eye = be.eye();
            sees.clear();
            for (ServerPlayer f : foes) if (f.getEyePosition().distanceTo(eye) <= sight.applyAsDouble(f)) sees.add(f);
            int before = be.target;
            turret(level, colour, st, be, sees, strain, now);
            if (be.target >= 0 && be.target != before && level.getEntity(be.target) instanceof ServerPlayer seen) locked.add(seen);
        }
        return locked;
    }

    /** An Annex region closed: its turrets' state goes. */
    public static void forget(long key) {
        STATES.remove(key);
    }

    /** The top of the ground under a point (within a few blocks down), where a shard bursts. */
    private static double floor(ServerLevel level, Vec3 at) {
        BlockPos.MutableBlockPos q = BlockPos.containing(at.x, at.y + 0.5, at.z).mutable();
        for (int i = 0; i < 8; i++) {
            BlockState s = level.getBlockState(q.below());
            if (!s.getCollisionShape(level, q.below()).isEmpty()) return q.getY();
            q.move(0, -1, 0);
        }
        return at.y;
    }

    /** A shard lands: a burst in a ring. */
    public static void shardBurst(ServerLevel level, BlightShard shard) {
        Vec3 at = shard.to();
        int c = shard.colour();
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), 1.6f);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.HOSTILE, 2f, 0.6f);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 0.8f, 1.6f);
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI / 12;
            level.sendParticles(dust, at.x + Math.cos(a) * Defence.MORTAR_RING, at.y + 0.2, at.z + Math.sin(a) * Defence.MORTAR_RING, 1, 0, 0.1, 0, 0);
        }
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 0.5, at.z, 30, 0.8, 0.4, 0.8, 0.4);
        level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.5, at.z, 1, 0, 0, 0, 0);
        double r = Defence.MORTAR_RING;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r, 2, r), e -> !kin(e))) {
            double dx = e.getX() - at.x, dz = e.getZ() - at.z, d = Math.sqrt(dx * dx + dz * dz);
            if (d > r || (e instanceof Player p && (p.isCreative() || p.isSpectator()))) continue;
            e.hurt(level.damageSources().explosion(shard, null), Defence.mortarDamage(shard.strain));
            Vec3 push = d < 1e-3 ? new Vec3(0, 0.4, 0) : new Vec3(dx / d * 0.6, 0.35, dz / d * 0.6);
            e.setDeltaMovement(e.getDeltaMovement().add(push));
            e.hurtMarked = true;
        }
    }

    // --- sentries ---------------------------------------------------------------------------------------------------

    /** Every second: a port whose sentry is gone prints another while the Hive has noticed someone. */
    private static void ports(ServerLevel level, Hives.Hive h, State st, List<ServerPlayer> foes, int strain, long now) {
        for (BlockPos p : HiveWorks.parts(level, h, Part.PORT)) {
            long key = p.asLong();
            UUID u = st.sentries.get(key);
            if (u != null && level.getEntity(u) instanceof BlightSentry s && s.isAlive()) continue;
            st.sentries.remove(key);
            if (foes.isEmpty() || st.portAt.getOrDefault(key, 0L) > now || !level.isLoaded(p) || !level.getBlockState(p).is(ModBlocks.BLIGHT_PORT.get())) continue;
            BlightSentry s = ModEntities.BLIGHT_SENTRY.get().create(level);
            if (s == null) continue;
            s.moveTo(p.getX() + 0.5, p.getY() + 0.7, p.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
            s.setup(h.id, p, h.aspect.colour, strain);
            s.idleSince = now;
            if (!level.addFreshEntity(s)) continue;
            st.sentries.put(key, s.getUUID());
            st.portAt.put(key, now + Defence.SENTRY_EVERY);
            level.playSound(null, p, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.5f, 1.4f);
            level.playSound(null, p, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 1.5f, 1.2f);
            level.sendParticles(dust(h, 1.2f), p.getX() + 0.5, p.getY() + 0.8, p.getZ() + 0.5, 16, 0.3, 0.3, 0.3, 0);
        }
    }

    /**
     * A sentry's thinking, every tick: after the nearest noticed player it can see (chiming as it turns to them; it
     * marks them for the turrets while it sees them, and zaps them now and then), circling over them; otherwise
     * circling its port, docking there again a while after the Hive has no one to watch.
     */
    public static void sentryThink(BlightSentry s) {
        if (!(s.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (s.idleSince == 0) s.idleSince = now;
        if (s.tickCount % 10 == 0) {
            Hives.Hive h = Hives.of(level).byId(s.hive);
            if (h == null) {
                s.kill(); // its Hive is dead
                return;
            }
            LivingEntity best = null;
            double bd = 32;
            for (ServerPlayer p : foes(level, h, now)) {
                double d = p.distanceTo(s);
                if (d < bd && s.hasLineOfSight(p)) {
                    bd = d;
                    best = p;
                }
            }
            // It spots for its Hive: someone it sees close by, the Hive notices.
            if (best == null) {
                for (Player p : level.getEntitiesOfClass(Player.class, s.getBoundingBox().inflate(12), p -> !p.isCreative() && !p.isSpectator())) {
                    if (s.hasLineOfSight(p) && near(h, p)) {
                        Tenders.notice(level, h, p);
                        break;
                    }
                }
            }
            LivingEntity was = s.getTarget();
            s.setTarget(best);
            s.watch(best);
            if (best != null && best != was) {
                level.playSound(null, s.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 2f, 1.5f);
                level.playSound(null, s.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 2f, 1.9f);
            }
        }
        LivingEntity t = s.getTarget();
        double spin = s.tickCount * 0.04 + s.getId() * 1.7;
        if (t != null && t.isAlive()) {
            s.idleSince = now;
            s.want = t.position().add(Math.cos(spin) * 6, 3.5 + Math.sin(s.tickCount * 0.1) * 0.5, Math.sin(spin) * 6);
            boolean sees = s.tickCount % 5 == 0 ? s.hasLineOfSight(t) : s.getSensing().hasLineOfSight(t);
            if (sees && t instanceof Player) t.getPersistentData().putLong(Tenders.MARKED, now + 100);
            if (sees && s.tickCount >= s.zapAt && s.distanceTo(t) <= Defence.SENTRY_REACH) {
                s.zapAt = s.tickCount + Defence.SENTRY_ZAP_EVERY;
                t.hurt(level.damageSources().indirectMagic(s, s), Defence.sentryDamage(s.strain));
                Vec3 a = s.position().add(0, 0.35, 0), b = t.position().add(0, t.getBbHeight() * 0.6, 0);
                for (double k = 0; k <= 1; k += 0.1) {
                    Vec3 q = a.lerp(b, k);
                    level.sendParticles(ParticleTypes.ELECTRIC_SPARK, q.x, q.y, q.z, 1, 0.02, 0.02, 0.02, 0);
                }
                level.playSound(null, s.blockPosition(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.HOSTILE, 1.5f, 2f);
            }
            return;
        }
        Vec3 home = Vec3.atCenterOf(s.home);
        if (now - s.idleSince > 1200 && s.position().distanceTo(home) < 2.5) {
            // Back in its port with no one to watch: it docks.
            level.playSound(null, s.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 1f, 0.8f);
            s.discard();
            return;
        }
        double r = now - s.idleSince > 1000 ? 0.5 : 4;
        s.want = home.add(Math.cos(spin * 0.6) * r, 1.5 + Math.sin(s.tickCount * 0.05) * 0.6, Math.sin(spin * 0.6) * r);
    }

    // --- the Pulse --------------------------------------------------------------------------------------------------

    /**
     * The Pulse: while the Hive has noticed someone, a shockwave ring runs out from the plinth on every 8th beat; on the
     * three counts up to it the Apex brightens and the heartbeat sounds. It hits the noticed it passes under who are on
     * the ground and not behind cover; jump it, or duck behind something.
     */
    private static void pulse(ServerLevel level, Hives.Hive h, State st, List<ServerPlayer> foes, int strain, long now) {
        HiveWorks.Work apex = h.works.get(HivePlan.Kind.APEX);
        if (apex == null || !apex.stood()) {
            st.pulse = -1;
            return;
        }
        HivePlan.Plan p = HiveWorks.plan(h);
        int r0 = HivePlan.plinth(p.order(), p.proportion()), field = HivePlan.apexApron(p.order(), p.proportion()) + HivePlan.THORN_FIELD;
        if (now % 40 == 0 && (!foes.isEmpty() || st.pulseNext)) {
            long beat = now / 40;
            int count = Defence.pulseCount(beat);
            if (st.pulseNext) count = 0;
            if (Defence.counting(beat) && !st.pulseNext) {
                level.playSound(null, h.heart, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 5f, 0.5f + 0.1f * (count - 4));
                // The Apex brightens: light up its spine and round its plinth.
                int top = HivePlan.apexHeight(apex.shapeStrain);
                for (int y = HivePlan.PLINTH_TOP; y <= top; y += 3)
                    level.sendParticles(dust(h, 1.8f), h.heart.getX() + 0.5, h.heart.getY() + apex.y + y, h.heart.getZ() + 0.5, 3, 1.2, 0.8, 1.2, 0);
                ring(level, h, r0 + 0.6, apex.y + 0.2, 1.6f, field);
            }
            if (count == 0) {
                st.pulseNext = false;
                st.pulse = r0 + 0.5;
                st.pulseHit.clear();
                level.playSound(null, h.heart, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 4f, 0.5f);
                level.playSound(null, h.heart, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3f, 0.5f);
            }
        }
        if (st.pulse < 0) return;
        double a = st.pulse, b = a + Defence.PULSE_SPEED;
        st.pulse = b;
        ring(level, h, b, apex.y + 0.15, 2f, field);
        for (ServerPlayer pl : foes) {
            if (st.pulseHit.contains(pl.getUUID())) continue;
            double dx = pl.getX() - h.heart.getX() - 0.5, dz = pl.getZ() - h.heart.getZ() - 0.5, d = Math.sqrt(dx * dx + dz * dz);
            if (d <= a - 0.5 || d > b + 0.5) continue;
            st.pulseHit.add(pl.getUUID());
            if (!pl.onGround() || covered(level, pl, dx / d, dz / d)) continue; // jumped it, or behind cover
            pl.hurt(level.damageSources().magic(), Defence.pulseDamage(strain));
            pl.setDeltaMovement(pl.getDeltaMovement().add(dx / d * 0.9, 0.35, dz / d * 0.9));
            pl.hurtMarked = true;
        }
        if (b > field + Defence.PULSE_BEYOND) st.pulse = -1;
    }

    /** Whether something solid stands between {@code p} and the Heart, right beside them (at their feet or chest). */
    private static boolean covered(ServerLevel level, Player p, double ox, double oz) {
        for (double k = 0.6; k <= 1.6; k += 0.5) {
            for (int y = 0; y <= 1; y++) {
                BlockPos q = BlockPos.containing(p.getX() - ox * k, p.getY() + 0.2 + y, p.getZ() - oz * k);
                if (!level.getBlockState(q).getCollisionShape(level, q).isEmpty()) return true;
            }
        }
        return false;
    }

    /** A ring of the Hive's light round the Heart at radius r, on the apron and field, then on the land beyond. */
    private static void ring(ServerLevel level, Hives.Hive h, double r, double apronY, float size, int field) {
        int k = Math.max(12, (int) (r * 2 * Math.PI / 1.4));
        DustParticleOptions dust = dust(h, size);
        for (int i = 0; i < k; i++) {
            double ang = i * 2 * Math.PI / k;
            double x = h.heart.getX() + 0.5 + Math.cos(ang) * r, z = h.heart.getZ() + 0.5 + Math.sin(ang) * r;
            double y = r <= field ? h.heart.getY() + apronY
                    : level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z)) + 0.15;
            level.sendParticles(dust, x, y, z, 1, 0, 0.05, 0, 0);
        }
    }

    // --- debug and the end ------------------------------------------------------------------------------------------

    /** Debug: the next beat is the Pulse. */
    public static void pulseNow(Hives.Hive h) {
        state(h).pulseNext = true;
    }

    public static String report(ServerLevel level, Hives.Hive h) {
        State st = state(h);
        long now = level.getGameTime();
        int strain = h.strain(now);
        return "Defences: Ward " + st.pylonsUp + "/" + HivePlan.wardPylons(HiveWorks.plan(h)).size() + " pylons, "
                + HiveWorks.parts(level, h, Part.TURRET).size() + " turrets, " + HiveWorks.parts(level, h, Part.MORTAR).size() + " mortars, "
                + HiveWorks.parts(level, h, Part.PORT).size() + " ports (" + st.sentries.size() + " sentries out), "
                + HiveWorks.parts(level, h, Part.TETHER).size() + " tether posts; Crown "
                + (crownLens(level, h, strain) != null ? "sees" : "none or blind") + "; " + foes(level, h, now).size() + " noticed here";
    }

    /** The Hive died: its walls fall, its sentries break. */
    static void collapse(ServerLevel level, Hives.Hive h) {
        State st = STATES.remove(h.id);
        HiveWorks.Work apex = h.works.get(HivePlan.Kind.APEX);
        if (apex != null) {
            HivePlan.Plan p = HiveWorks.plan(h);
            for (int i = 0; i < p.order(); i++)
                for (int[] c : HivePlan.wardWall(p, i))
                    for (int y = 0; y <= HivePlan.SHIELD_TOP; y++) {
                        BlockPos q = h.heart.offset(c[0], apex.y + y, c[1]);
                        if (level.isLoaded(q) && level.getBlockState(q).is(ModBlocks.BLIGHT_SHIELD.get())) level.setBlock(q, Blocks.AIR.defaultBlockState(), 3);
                    }
        }
        if (st != null) {
            for (UUID u : st.sentries.values()) if (level.getEntity(u) instanceof BlightSentry s) s.kill();
        }
    }

    private static DustParticleOptions dust(Hives.Hive h, float size) {
        return dust(h.aspect.colour, size);
    }

    private static DustParticleOptions dust(int c, float size) {
        return new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), size);
    }
}
