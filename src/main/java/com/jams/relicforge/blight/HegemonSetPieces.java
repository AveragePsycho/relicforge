package com.jams.relicforge.blight;

import com.jams.relicforge.core.blight.CruciblePlan;
import com.jams.relicforge.core.blight.Sovereign;
import com.jams.relicforge.core.blight.hegemon.Hegemon;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonLattice;
import com.jams.relicforge.core.blight.hegemon.HegemonMoves;
import com.jams.relicforge.core.blight.hegemon.HegemonPart;
import com.jams.relicforge.core.blight.hegemon.HegemonSetPiece;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.entity.BlightHegemon;
import com.jams.relicforge.entity.HegemonBud;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.network.BlightStrikePacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * A Hegemon's set pieces in its Crucible (part 3, section 8), played from {@link HegemonSetPiece}'s timing and shapes.
 * One runs at a time, every {@link HegemonSetPiece#EVERY} ticks or so when nothing else is under way, taking turns
 * through what it has (its phase 3 piece first once it's in phase 3); its ordinary moves wait while one runs. Each
 * has its tell (marks on the floor, a double helix, a fan, a wireframe) before anything lands.
 */
public final class HegemonSetPieces {
    private HegemonSetPieces() {}

    /** Ticks into the fight before its first set piece. */
    public static final int FIRST = 300;

    private static final class State {
        long next;
        int round;
        /** Starts in a row that couldn't begin: it tries the same one twice more, then moves on. */
        int failed;
        boolean finaleDone;
        HegemonSetPiece active;
        long start;
        final SeededRandom rng;
        // What the piece under way is working with.
        final List<HegemonSetPiece.Cell> cells = new ArrayList<>();
        final List<double[]> drops = new ArrayList<>(); // x, z, light, drop (Tessellate, world)
        final List<UUID> buds = new ArrayList<>();
        final List<HegemonLattice.Piece> blueprint = new ArrayList<>();
        final Map<UUID, Long> hitAt = new HashMap<>();
        Vec3 centre;
        double outer, angle;
        int sign, part = -1, last;
        List<Double> slits = List.of();
        boolean broken, opened;
        /** Tessellate's safe paths this wave, drawn as lines of motes between their cells (rf263). */
        final List<Vec3[]> paths = new ArrayList<>();
        /** A Rewrite's blueprint (rf263: one on every Rewrite), and when it fills in. */
        final List<HegemonLattice.Piece> rewriteBlueprint = new ArrayList<>();
        long rewriteAt = -1;

        State(long seed, long next) {
            this.rng = new SeededRandom(seed);
            this.next = next;
        }
    }

    private static final Map<BlightHegemon, State> STATES = new WeakHashMap<>();

    /** A conduit was cut: a Lantern under way opens (its plates part for good). */
    public static void conduitCut(BlightHegemon h) {
        State st = STATES.get(h);
        if (st != null && st.active == HegemonSetPiece.LANTERN) st.broken = true;
    }

    /**
     * A Rewrite's blueprint is up (rf263: Blueprint runs on every Rewrite, as the design says): shapes are drawn
     * round the players in light, and fill in as lattice when its new body does.
     */
    public static void rewriting(ServerLevel level, BlightHegemon h) {
        Crucibles.Crucible c = Crucibles.of(level, h);
        HegemonGenome g = h.genome();
        if (c == null || g == null) return;
        long now = level.getGameTime();
        State st = STATES.computeIfAbsent(h, k -> new State(Seeds.combine(g.seed(), h.getUUID().getMostSignificantBits()), now + FIRST));
        st.rewriteBlueprint.clear();
        blueprint(h, c, st, h.fighters(level), st.rewriteBlueprint);
        st.rewriteAt = st.rewriteBlueprint.isEmpty() ? -1 : now + HegemonSetPiece.BLUEPRINT_TELL;
    }

    /** Whether one is under way (its moves wait). */
    public static boolean busy(BlightHegemon h) {
        State st = STATES.get(h);
        return st != null && st.active != null;
    }

    /** Its set pieces' turn, each tick in its Crucible. True while one is under way. */
    public static boolean tick(ServerLevel level, BlightHegemon h, long now) {
        Crucibles.Crucible c = Crucibles.of(level, h);
        HegemonGenome g = h.genome();
        if (c == null || g == null) return false;
        State st = STATES.computeIfAbsent(h, k -> new State(Seeds.combine(g.seed(), h.getUUID().getMostSignificantBits()), now + FIRST));
        if (st.rewriteAt >= 0 && now >= st.rewriteAt) {
            for (HegemonLattice.Piece p : st.rewriteBlueprint) Crucibles.raise(level, h, p, true, now + 300);
            if (!st.rewriteBlueprint.isEmpty()) level.playSound(null, h.blockPosition(), SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.HOSTILE, 4f, 0.6f);
            st.rewriteBlueprint.clear();
            st.rewriteAt = -1;
        }
        if (st.active == null) {
            if (now < st.next || h.rewriting() || h.act() != BlightHegemon.REST) return false;
            List<ServerPlayer> players = h.fighters(level);
            if (players.isEmpty()) return false;
            List<HegemonSetPiece> mine = HegemonSetPiece.forPhase(g, h.phase());
            HegemonSetPiece pick;
            boolean finale = h.phase() >= 3 && !st.finaleDone;
            if (finale) {
                pick = HegemonSetPiece.finale(g);
                st.finaleDone = true;
            } else {
                pick = mine.get(st.round++ % mine.size());
            }
            if (!begin(level, h, c, st, pick, players, now)) {
                // Try the same one again rather than skipping it (rf262), but not forever.
                if (++st.failed <= 2) {
                    if (finale) st.finaleDone = false;
                    else st.round--;
                } else {
                    st.failed = 0;
                }
                st.next = now + 100;
                return false;
            }
            st.active = pick;
            st.failed = 0;
            st.start = now;
            level.playSound(null, h.blockPosition(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 4f, 0.4f);
            Component name = Component.translatable("blight.relicforge.set_piece." + pick.name().toLowerCase(java.util.Locale.ROOT));
            for (ServerPlayer p : players) p.displayClientMessage(name, true);
        }
        boolean done = h.rewriting() || step(level, h, c, st, now - st.start, now);
        if (done) {
            if (st.active == HegemonSetPiece.LANTERN) h.ward(false);
            if (st.active == HegemonSetPiece.RECURSION) budsHome(level, h, st, false);
            st.active = null;
            st.paths.clear();
            st.opened = false;
            st.next = now + HegemonSetPiece.EVERY;
            st.cells.clear();
            st.drops.clear();
            st.blueprint.clear();
            st.hitAt.clear();
            st.broken = false;
            return false;
        }
        return true;
    }

    private static void send(BlightHegemon h, int kind, Entity target, Vec3 at, int colour, int ticks, float size) {
        send(h, kind, target == null ? -1 : target.getId(), at, colour, ticks, size);
    }

    private static void send(BlightHegemon h, int kind, int target, Vec3 at, int colour, int ticks, float size) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> h),
                new BlightStrikePacket(kind, h.getId(), target, at.x, at.y, at.z, colour, ticks, size));
    }

    private static boolean cooled(State st, ServerPlayer p, long now, int every) {
        Long at = st.hitAt.get(p.getUUID());
        if (at != null && now - at < every) return false;
        st.hitAt.put(p.getUUID(), now);
        return true;
    }

    private static Vec3 world(Crucibles.Crucible c, double x, double y, double z) {
        return new Vec3(c.origin().getX() + x, c.origin().getY() + y, c.origin().getZ() + z);
    }

    private static int find(HegemonGenome g, boolean[] alive, HegemonPart.Kind kind) {
        for (int i = 0; i < g.parts().size(); i++) if (alive[i] && g.parts().get(i).kind() == kind && !g.parts().get(i).has(HegemonPart.BUDDED)) return i;
        return -1;
    }

    /** Starts {@code s}: false if it can't go now (what it's made from was cut off). */
    private static boolean begin(ServerLevel level, BlightHegemon h, Crucibles.Crucible c, State st, HegemonSetPiece s, List<ServerPlayer> players, long now) {
        HegemonGenome g = h.genome();
        boolean[] alive = h.alive();
        CruciblePlan.Plan plan = c.plan();
        int colour = h.aspect().colour;
        switch (s) {
            case ACCRETION -> {
                double keep = Hegemon.span(h.strain()) * 0.45;
                Vec3 body = h.position();
                // It spirals in from the edge a ring at a time (rf263), from a turn of its own.
                for (HegemonSetPiece.Cell cell : HegemonSetPiece.accretion(plan, 3, st.rng.nextDouble() * Math.PI * 2)) {
                    Vec3 w = world(c, cell.x(), 0, cell.z());
                    if (w.distanceTo(new Vec3(body.x, w.y, body.z)) < keep) continue;
                    if (!level.getBlockState(BlockPos.containing(w)).isAir()) continue;
                    st.cells.add(cell);
                    if (st.cells.size() >= 3 * HegemonSetPiece.ACCRETION_PER_RING) break;
                }
                st.part = find(g, alive, HegemonPart.Kind.LOOM);
                if (st.part < 0) st.part = find(g, alive, HegemonPart.Kind.CORE);
                h.focusOn(st.part);
                return !st.cells.isEmpty();
            }
            case HELIX -> {
                st.part = find(g, alive, HegemonPart.Kind.FILAMENT);
                if (st.part < 0) return false;
                st.centre = Vec3.atBottomCenterOf(c.centre());
                st.outer = plan.radius() - 2;
                st.sign = st.rng.chance(0.5) ? 1 : -1;
                st.angle = st.rng.nextDouble() * Math.PI * 2;
                int deg = Math.floorMod((int) Math.round(Math.toDegrees(st.angle)), 360);
                send(h, BlightStrikePacket.HELIX, deg | (st.sign > 0 ? 1 << 9 : 0), st.centre.add(0, 0.1, 0), colour,
                        HegemonSetPiece.HELIX_BEATS * HegemonMoves.BEAT, (float) st.outer);
                h.focusOn(st.part);
                level.playSound(null, st.centre.x, st.centre.y, st.centre.z, SoundEvents.ELYTRA_FLYING, SoundSource.HOSTILE, 3f, 0.4f);
                return true;
            }
            case TESSELLATE -> {
                st.centre = Vec3.atBottomCenterOf(c.centre());
                return true;
            }
            case LANTERN -> {
                st.part = find(g, alive, HegemonPart.Kind.CORE);
                if (st.part < 0 || find(g, alive, HegemonPart.Kind.PLATE) < 0) return false;
                st.slits = HegemonSetPiece.slits(g, st.rng.nextDouble() * Math.PI * 2);
                h.ward(true);
                h.focusOn(st.part);
                level.playSound(null, h.blockPosition(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.HOSTILE, 4f, 0.4f);
                return true;
            }
            case RECURSION -> {
                List<Integer> buds = new ArrayList<>();
                for (int i = 0; i < g.parts().size(); i++) if (alive[i] && g.parts().get(i).kind() == HegemonPart.Kind.BUD) buds.add(i);
                if (buds.size() < 3) return false;
                // The buds themselves leave its body (rf263), each a small construct of its own subtree carrying
                // the move it copied; their places on the body stand empty till they come home.
                List<Integer> out = new ArrayList<>();
                for (int i = 0; i < buds.size() && i < 6; i++) {
                    HegemonBud b = ModEntities.HEGEMON_BUD.get().create(level);
                    if (b == null) continue;
                    Vec3 at = h.partPoint(buds.get(i), 0);
                    b.moveTo(at.x, at.y, at.z, st.rng.nextInt(360), 0);
                    b.bind(h, buds.get(i));
                    b.setBoundOrigin(h.blockPosition());
                    b.setLimitedLife(HegemonSetPiece.RECURSION_AWAY + 40);
                    if (!level.addFreshEntity(b)) continue;
                    Blight.blight(b, h.strain(), h.aspect(), h.hive());
                    b.setTarget(players.get(i % players.size()));
                    st.buds.add(b.getUUID());
                    out.add(buds.get(i));
                    level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 8, 0.4, 0.4, 0.4, 0.05);
                }
                if (out.isEmpty()) return false;
                h.away(out);
                level.playSound(null, h.blockPosition(), SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.HOSTILE, 4f, 0.5f);
                return true;
            }
            case ORRERY -> {
                st.centre = h.position();
                st.angle = st.rng.nextDouble() * Math.PI * 2;
                double[] radii = HegemonSetPiece.orreryRadii(Hegemon.span(h.strain()));
                int deg = Math.floorMod((int) Math.round(Math.toDegrees(st.angle)), 360);
                for (int ring = 0; ring < 3; ring++) {
                    send(h, BlightStrikePacket.HELIX, deg | ((ring + 1) << 10), st.centre.add(0, 0.1, 0), colour,
                            HegemonSetPiece.ORRERY_BEATS * HegemonMoves.BEAT, (float) Math.min(64, radii[ring]));
                }
                h.exposeNow(); // its core comes down into the middle: the prize for crossing
                level.playSound(null, h.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 4f, 0.4f);
                return true;
            }
            case VOLLEY -> {
                st.part = find(g, alive, HegemonPart.Kind.CROWN);
                if (st.part < 0) return false;
                st.angle = Math.atan2(players.get(0).getZ() - h.getZ(), players.get(0).getX() - h.getX());
                h.focusOn(st.part);
                return true;
            }
            case BLUEPRINT -> {
                blueprint(h, c, st, players, st.blueprint);
                level.playSound(null, h.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 4f, 0.7f);
                return !st.blueprint.isEmpty();
            }
        }
        return false;
    }

    /** A blueprint's shapes round {@code players} (a cage, a wall across their line to it, or a ring of posts), drawn in light. */
    private static void blueprint(BlightHegemon h, Crucibles.Crucible c, State st, List<ServerPlayer> players, List<HegemonLattice.Piece> into) {
        CruciblePlan.Plan plan = c.plan();
        int colour = h.aspect().colour;
        BlockPos o = c.origin();
        for (int i = 0; i < players.size() && i < 4; i++) {
            ServerPlayer p = players.get(i);
            int px = p.getBlockX() - o.getX(), pz = p.getBlockZ() - o.getZ();
            int py = Math.max(0, p.getBlockY() - o.getY());
            int kind = st.rng.nextInt(3);
            List<HegemonLattice.Piece> shape = new ArrayList<>();
            List<int[]> boxes = new ArrayList<>(); // x, y, z, width, height, depth
            if (kind == 0) {
                shape.add(HegemonLattice.cage(plan, px, py, pz, 2, 4));
                boxes.add(new int[]{px - 2, py, pz - 2, 5, 5, 5});
            } else if (kind == 1) {
                double ax = h.getX() - p.getX(), az = h.getZ() - p.getZ(), len = Math.max(1e-3, Math.hypot(ax, az));
                ax /= len;
                az /= len;
                int cx = (int) Math.round(px + ax * 3), cz = (int) Math.round(pz + az * 3);
                int x0 = (int) Math.round(cx - az * 4), z0 = (int) Math.round(cz + ax * 4);
                int x1 = (int) Math.round(cx + az * 4), z1 = (int) Math.round(cz - ax * 4);
                HegemonLattice.Piece w = HegemonLattice.wall(plan, x0, z0, x1, z1, py, 4);
                shape.add(w);
                Set<Long> cols = new HashSet<>();
                for (int[] b : w.blocks()) if (cols.add(HegemonLattice.cell(b[0], b[2]))) boxes.add(new int[]{b[0], py, b[2], 1, 4, 1});
            } else {
                List<int[]> ring = new ArrayList<>();
                for (int k = 0; k < 6; k++) {
                    double a = k * Math.PI / 3 + st.rng.nextDouble() * 0.3;
                    ring.add(new int[]{(int) Math.round(px + Math.cos(a) * 4), (int) Math.round(pz + Math.sin(a) * 4)});
                }
                shape.add(HegemonLattice.cluster(plan, ring, 0, 5));
                for (int[] r : ring) boxes.add(new int[]{r[0], py, r[1], 1, 5, 1});
            }
            into.addAll(shape);
            for (int[] b : boxes) {
                send(h, BlightStrikePacket.BLUEPRINT, b[3] | b[4] << 8 | b[5] << 16, world(c, b[0], b[1], b[2]), colour,
                        HegemonSetPiece.BLUEPRINT_TELL, 0);
            }
        }
    }

    /** A tick of the set piece under way, {@code t} ticks in. True once it's over. */
    private static boolean step(ServerLevel level, BlightHegemon h, Crucibles.Crucible c, State st, long t, long now) {
        int colour = h.aspect().colour;
        int strain = h.strain();
        switch (st.active) {
            case ACCRETION -> {
                int last = 0;
                for (HegemonSetPiece.Cell cell : st.cells) {
                    last = Math.max(last, cell.punch());
                    Vec3 at = world(c, cell.x() + 0.5, 0.05, cell.z() + 0.5);
                    if (t == cell.light()) send(h, BlightStrikePacket.MARK, null, at, colour, HegemonSetPiece.ACCRETION_TELL, 2.2f);
                    if (t != cell.punch()) continue;
                    // A column punches up where it glowed: whoever is on it is thrown.
                    for (ServerPlayer p : h.fighters(level)) {
                        if (Math.hypot(p.getX() - at.x, p.getZ() - at.z) > 2.4 || Math.abs(p.getY() - at.y) > 2) continue;
                        p.hurt(h.damageSources().mobAttack(h), (float) Sovereign.strikeDamage(strain));
                        p.setDeltaMovement(p.getDeltaMovement().add(0, 1.0, 0));
                        p.hurtMarked = true;
                    }
                    send(h, BlightStrikePacket.SPIKE, null, at, colour, 16, 2f);
                    Crucibles.raise(level, h, HegemonLattice.column(c.plan(), cell.x(), cell.z(), 1, 5 + st.rng.nextInt(6)), true, -1);
                    level.playSound(null, at.x, at.y, at.z, SoundEvents.POINTED_DRIPSTONE_LAND, SoundSource.HOSTILE, 2f, 0.5f);
                }
                return t > last + 5;
            }
            case HELIX -> {
                int end = HegemonSetPiece.HELIX_BEATS * HegemonMoves.BEAT;
                if (t > 0 && t % HegemonMoves.BEAT == 0) {
                    double was = HegemonSetPiece.helixRadius(st.outer, t - HegemonMoves.BEAT), now2 = HegemonSetPiece.helixRadius(st.outer, t);
                    double gap = HegemonSetPiece.helixGap(st.angle, st.sign, t);
                    float dmg = (float) Sovereign.sweepDamage(strain);
                    for (ServerPlayer p : h.fighters(level)) {
                        double dx = p.getX() - st.centre.x, dz = p.getZ() - st.centre.z, d = Math.hypot(dx, dz);
                        if (d < 1e-3 || d > was + 0.8 || d < now2 - 0.8 || p.getY() - st.centre.y > HegemonSetPiece.HELIX_HEIGHT) continue;
                        if (HegemonSetPiece.inGap(Math.atan2(dz, dx), gap, HegemonSetPiece.HELIX_GAP)) continue;
                        // Caught in the strand as it closes: struck and dragged in with it.
                        p.hurt(h.damageSources().mobAttack(h), dmg);
                        p.setDeltaMovement(-dx / d * 0.6, 0.35, -dz / d * 0.6);
                        p.hurtMarked = true;
                    }
                    level.playSound(null, st.centre.x, st.centre.y, st.centre.z, SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 3f, 0.4f);
                }
                return t >= end;
            }
            case TESSELLATE -> {
                tessellate(level, h, c, st, t);
                // Done once its last wave is out and every cell lit has dropped (the far side of a big hall too, rf262).
                if (t < (long) HegemonMoves.BEAT * 2 * HegemonSetPiece.TESSELLATE_WAVES) return false;
                for (double[] d : st.drops) if (t <= (long) d[3]) return false;
                return true;
            }
            case LANTERN -> {
                return lantern(level, h, st, t, colour, strain);
            }
            case RECURSION -> {
                boolean out = false;
                for (UUID u : st.buds) out |= level.getEntity(u) instanceof HegemonBud b && b.isAlive();
                if (t < HegemonSetPiece.RECURSION_AWAY && out) return false;
                budsHome(level, h, st, true);
                return true;
            }
            case ORRERY -> {
                double[] radii = HegemonSetPiece.orreryRadii(Hegemon.span(strain));
                float dmg = (float) (Sovereign.sweepDamage(strain) * 0.8);
                for (ServerPlayer p : h.fighters(level)) {
                    double dx = p.getX() - st.centre.x, dz = p.getZ() - st.centre.z, d = Math.hypot(dx, dz);
                    if (d < 1e-3 || p.getY() - st.centre.y > 5) continue;
                    double a = Math.atan2(dz, dx);
                    for (int ring = 0; ring < 3; ring++) {
                        if (Math.abs(d - radii[ring]) > 0.8 || HegemonSetPiece.inGap(a, HegemonSetPiece.orreryGap(ring, st.angle, t), HegemonSetPiece.ORRERY_GAP)) continue;
                        if (!cooled(st, p, now, 10)) break;
                        p.hurt(h.damageSources().mobAttack(h), dmg);
                        double push = d < radii[ring] ? -0.7 : 0.7; // thrown back the way you came
                        p.setDeltaMovement(dx / d * push, 0.3, dz / d * push);
                        p.hurtMarked = true;
                        break;
                    }
                }
                if (t % (HegemonSetPiece.ORRERY_CHORD * HegemonMoves.BEAT) == 0) {
                    level.playSound(null, st.centre.x, st.centre.y, st.centre.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 4f, 0.5f);
                }
                return t >= HegemonSetPiece.ORRERY_BEATS * HegemonMoves.BEAT;
            }
            case VOLLEY -> {
                return volley(level, h, st, t, colour, strain);
            }
            case BLUEPRINT -> {
                if (t == HegemonSetPiece.BLUEPRINT_TELL) {
                    for (HegemonLattice.Piece p : st.blueprint) Crucibles.raise(level, h, p, true, now + 300);
                    level.playSound(null, h.blockPosition(), SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.HOSTILE, 4f, 0.6f);
                }
                return t > HegemonSetPiece.BLUEPRINT_TELL + 5;
            }
        }
        return true;
    }

    /**
     * Tessellate: each wave, a path is chosen from each player to it; every other floor cell near a player lights as
     * the wave front crosses it and drops away a beat later (you fall, and it costs you, but it doesn't kill you).
     */
    private static void tessellate(ServerLevel level, BlightHegemon h, Crucibles.Crucible c, State st, long t) {
        int colour = h.aspect().colour;
        int waveLen = HegemonMoves.BEAT * 2;
        if (t % waveLen == 0 && t / waveLen < HegemonSetPiece.TESSELLATE_WAVES) {
            int wave = (int) (t / waveLen);
            st.paths.clear();
            Vec3 o = st.centre;
            int[] to = HegemonSetPiece.hexCell(h.getX() - o.x, h.getZ() - o.z);
            Set<Long> safe = new HashSet<>();
            Set<Long> doomed = new HashSet<>();
            List<ServerPlayer> players = h.fighters(level);
            for (ServerPlayer p : players) {
                int[] from = HegemonSetPiece.hexCell(p.getX() - o.x, p.getZ() - o.z);
                List<int[]> path = HegemonSetPiece.path(from, to, c.plan().seed() + p.getId(), wave);
                safe.addAll(HegemonSetPiece.safe(path));
                for (int i = 1; i < path.size(); i++) {
                    double[] a = HegemonSetPiece.hexCentre(path.get(i - 1)[0], path.get(i - 1)[1]), b = HegemonSetPiece.hexCentre(path.get(i)[0], path.get(i)[1]);
                    st.paths.add(new Vec3[]{o.add(a[0], 0.25, a[1]), o.add(b[0], 0.25, b[1])});
                }
                for (int[] cell : path) {
                    double[] m = HegemonSetPiece.hexCentre(cell[0], cell[1]);
                    if (Math.hypot(m[0] - (p.getX() - o.x), m[1] - (p.getZ() - o.z)) > 20) continue;
                    send(h, BlightStrikePacket.MARK, null, o.add(m[0], 0.08, m[1]), brighter(colour), waveLen, 1.0f);
                }
            }
            CruciblePlan.Plan plan = c.plan();
            for (ServerPlayer p : players) {
                int[] at = HegemonSetPiece.hexCell(p.getX() - o.x, p.getZ() - o.z);
                for (int dq = -6; dq <= 6; dq++) {
                    for (int dr = -6; dr <= 6; dr++) {
                        int[] cell = {at[0] + dq, at[1] + dr};
                        if (HegemonSetPiece.hexSteps(cell, at) > 6) continue;
                        long k = HegemonLattice.cell(cell[0], cell[1]);
                        if (safe.contains(k) || !doomed.add(k)) continue;
                        double[] m = HegemonSetPiece.hexCentre(cell[0], cell[1]);
                        if (!plan.inside(m[0] + plan.cx(), m[1] + plan.cz())) continue;
                        double front = m[0] + plan.radius(); // the wave runs in from the entry's side
                        int light = HegemonSetPiece.tessellateLight(wave, front);
                        st.drops.add(new double[]{m[0], m[1], light, light + HegemonSetPiece.TESSELLATE_DROP, cell[0], cell[1]});
                    }
                }
            }
            level.playSound(null, o.x, o.y, o.z, SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 4f, 0.5f);
        }
        // The safe paths, drawn as lines of motes from cell to cell while the wave runs.
        if (t % 5 == 0 && !st.paths.isEmpty()) {
            DustParticleOptions mote = dust(brighter(colour), 0.8f);
            for (Vec3[] seg : st.paths) {
                for (int i = 0; i <= 4; i++) {
                    Vec3 p = seg[0].lerp(seg[1], i / 4.0);
                    level.sendParticles(mote, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0);
                }
            }
        }
        for (double[] d : st.drops) {
            Vec3 at = st.centre.add(d[0], 0.08, d[1]);
            if (t == (long) d[2]) send(h, BlightStrikePacket.MARK, null, at, colour, HegemonSetPiece.TESSELLATE_DROP, HegemonSetPiece.TESSELLATE_CELL * 0.95f);
            if (t != (long) d[3]) continue;
            // The cell's floor really drops into the undercroft (rf263, Jams's answer 67A): the ramps lead back up.
            boolean real = CrucibleWorks.drop(level, h, d[0], d[1], HegemonSetPiece.TESSELLATE_CELL);
            float hurt = real ? 0.15f : 0.3f;
            boolean anyone = false;
            for (ServerPlayer p : h.fighters(level)) {
                int[] cell = HegemonSetPiece.hexCell(p.getX() - st.centre.x, p.getZ() - st.centre.z);
                if (cell[0] != (int) d[4] || cell[1] != (int) d[5] || p.getY() - st.centre.y > 1.5) continue;
                // The cell drops away under you: a fall to a lower ring, costly but never the end of you.
                float dmg = Math.min(p.getHealth() - 1, p.getMaxHealth() * hurt);
                if (dmg > 0) p.hurt(h.damageSources().fall(), dmg);
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 2));
                if (real) p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 40, 0, false, false));
                p.setDeltaMovement(0, -0.6, 0);
                p.hurtMarked = true;
                anyone = true;
            }
            if (anyone || ((int) d[4] + (int) d[5]) % 3 == 0) send(h, BlightStrikePacket.SPIKE, null, at, colour, 12, 1.4f);
        }
    }

    /**
     * Lantern: its plates close round its cores (nothing gets in), then part in slits; the sight line down each slit
     * flickers on before a beam sweeps through it. Cutting a conduit opens it early.
     */
    private static boolean lantern(ServerLevel level, BlightHegemon h, State st, long t, int colour, int strain) {
        Vec3 core = h.partPoint(Math.max(0, st.part), 0);
        double span = Hegemon.span(strain);
        if (st.broken && !st.opened) {
            // A conduit cut: its plates part for good (rf263), but its sweeps go on.
            st.opened = true;
            h.ward(false);
            level.playSound(null, core.x, core.y, core.z, SoundEvents.SHIELD_BREAK, SoundSource.HOSTILE, 4f, 0.5f);
        }
        DustParticleOptions dust = dust(colour, 1.6f);
        double shell = t < HegemonSetPiece.LANTERN_CLOSE ? span * 0.45 - (span * 0.45 - 3) * t / HegemonSetPiece.LANTERN_CLOSE : 3;
        if (t % 4 == 0 && !st.opened) {
            for (int i = 0; i < 40; i++) {
                double u = st.rng.nextDouble() * 2 - 1, a = st.rng.nextDouble() * Math.PI * 2, r = Math.sqrt(1 - u * u);
                Vec3 p = core.add(Math.cos(a) * r * shell, u * shell, Math.sin(a) * r * shell);
                // Leave the slits open once it has closed.
                boolean slit = false;
                if (t >= HegemonSetPiece.LANTERN_CLOSE) for (double s : st.slits) slit |= HegemonSetPiece.inGap(a, s, HegemonSetPiece.LANTERN_WIDTH);
                if (!slit) level.sendParticles(dust, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            }
        }
        double reach = 48;
        float dmg = (float) (Sovereign.strikeDamage(strain) * 1.2);
        for (int i = 0; i < st.slits.size(); i++) {
            double dir = st.slits.get(i);
            int sweep = HegemonSetPiece.lanternSweep(i);
            if (t == sweep - HegemonSetPiece.LANTERN_FLICKER) {
                send(h, BlightStrikePacket.SWEEP, null, core.add(Math.cos(dir) * reach, 0, Math.sin(dir) * reach), colour,
                        HegemonSetPiece.LANTERN_FLICKER, (float) Math.min(64, reach));
                level.playSound(null, core.x, core.y, core.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 3f, 1.6f);
            }
            if (t >= sweep && t < sweep + HegemonSetPiece.LANTERN_SWEEP && (t - sweep) % 3 == 0) {
                double a = dir - HegemonSetPiece.LANTERN_WIDTH / 2 + HegemonSetPiece.LANTERN_WIDTH * (t - sweep) / HegemonSetPiece.LANTERN_SWEEP;
                Vec3 end = core.add(Math.cos(a) * reach, -core.y + h.getY() + 1, Math.sin(a) * reach);
                send(h, BlightStrikePacket.BEAM, null, end, colour, 8, 1);
                for (ServerPlayer p : h.fighters(level)) {
                    // Whoever the slit faces as the beam passes (and the core can see).
                    double pa = Math.atan2(p.getZ() - core.z, p.getX() - core.x);
                    if (Math.hypot(p.getX() - core.x, p.getZ() - core.z) > reach || !HegemonSetPiece.inGap(pa, a, 0.25)) continue;
                    if (!h.hasLineOfSight(p) || !cooled(st, p, level.getGameTime(), 10)) continue;
                    p.hurt(h.damageSources().mobAttack(h), dmg);
                }
            }
        }
        return t > HegemonSetPiece.lanternSweep(st.slits.size()) + 4;
    }

    /** The buds come home: their places on its body fill again, and each that's still out heals it ({@code heal}). */
    private static void budsHome(ServerLevel level, BlightHegemon h, State st, boolean heal) {
        int back = 0;
        for (UUID u : st.buds) {
            Entity e = level.getEntity(u);
            if (e == null || !e.isAlive()) continue;
            Vec3 from = e.position();
            Vec3 to = e instanceof HegemonBud b && b.part() >= 0 ? h.partPoint(b.part(), 0) : h.partPoint(0, 0);
            e.discard();
            back++;
            line(level, from, to, h.aspect().colour);
        }
        st.buds.clear();
        h.away(List.of());
        if (heal && back > 0) {
            h.healCores(HegemonSetPiece.RECURSION_HEAL * back);
            level.playSound(null, h.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 4f, 0.8f);
        }
    }

    /** Volley: its crown's star of spokes, the tips flaring in the order they'll fire, then again half a spoke round. */
    private static boolean volley(ServerLevel level, BlightHegemon h, State st, long t, int colour, int strain) {
        HegemonGenome g = h.genome();
        int n = HegemonSetPiece.spokes(g);
        int tell = Hegemon.tell(strain);
        if (t == 0 || t == 30) {
            Vec3 from = h.partPoint(Math.max(0, st.part), 0);
            Vec3 base = new Vec3(from.x, h.getY(), from.z);
            HegemonPart crown = st.part >= 0 && st.part < g.parts().size() ? g.parts().get(st.part) : g.parts().get(0);
            double reach = HegemonMoves.reach(HegemonMoves.Move.VOLLEY, crown, Hegemon.span(strain));
            double turn = st.angle + (t == 30 ? Math.PI / n : 0);
            float dmg = (float) HegemonMoves.damage(HegemonMoves.Move.VOLLEY, strain, 1);
            for (int k = 0; k < n; k++) {
                double a = turn + k * Math.PI * 2 / n;
                for (double d = 3; d <= reach; d += 3.5) {
                    Vec3 at = base.add(Math.cos(a) * d, 0, Math.sin(a) * d);
                    BlightSetPieces.strike(level, h, at, 1.4, dmg, tell + k * 3 + (int) (d / 4), colour);
                }
            }
            level.playSound(null, from.x, from.y, from.z, SoundEvents.TRIDENT_RIPTIDE_1, SoundSource.HOSTILE, 3f, 0.6f);
        }
        return t > 30 + tell + n * 3 + 20;
    }

    private static int brighter(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return (r + 255) / 2 << 16 | (g + 255) / 2 << 8 | (b + 255) / 2;
    }

    private static DustParticleOptions dust(int c, float size) {
        return new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), size);
    }

    private static void line(ServerLevel level, Vec3 a, Vec3 b, int colour) {
        DustParticleOptions d = dust(colour, 1.2f);
        int n = Math.max(3, (int) (a.distanceTo(b) / 1.2));
        for (int i = 0; i <= n; i++) {
            Vec3 p = a.lerp(b, i / (double) n);
            level.sendParticles(d, p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0);
        }
    }
}
