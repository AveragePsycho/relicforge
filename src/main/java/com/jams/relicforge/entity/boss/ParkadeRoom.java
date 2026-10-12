package com.jams.relicforge.entity.boss;

import com.jams.relicforge.backrooms.FluorescentPanelBlock;
import com.jams.relicforge.backrooms.ParkedCarBlock;
import com.jams.relicforge.backrooms.ShopWindowBlock;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.backrooms.boss.BossSheet.ParkadeMoves;
import com.jams.relicforge.effect.LentBlocks;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.realm.PlacedBlocks;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The Attendant's room moves on the Parkade's roof (rf282, design 3.2): High Beams (its signature), Barrier, Pay and
 * Display, Car Alarm and Exhaust. Its stages take the parked cars (the bays go empty), the lamps, then the ticket booth.
 */
public final class ParkadeRoom implements RoomMoves {
    private static final DustParticleOptions SODIUM = new DustParticleOptions(new Vector3f(1.0f, 0.62f, 0.15f), 1.6f);
    private static final DustParticleOptions STRIPE_RED = new DustParticleOptions(new Vector3f(0.85f, 0.12f, 0.1f), 1.2f);
    private static final DustParticleOptions STRIPE_WHITE = new DustParticleOptions(new Vector3f(0.95f, 0.95f, 0.95f), 1.2f);
    private static final DustParticleOptions TICKET = new DustParticleOptions(new Vector3f(1.0f, 0.9f, 0.3f), 1.0f);

    /** High Beams: the tell, its beams locking this many ticks before they land; the cone; how long the lamps stay dark; the charge. */
    static final int BEAM_TELL = 34, BEAM_LOCK = 10, DARK_TICKS = 110, BLIND_TICKS = 50, CHARGE_TICKS = 14;
    static final double BEAM_RANGE = 18, BEAM_HALF_ANGLE = 30, CHARGE_SPEED = 0.85;
    /** Barrier: a blade this long, sweeping round once in this many ticks, at shin height (jump it). */
    static final int SWEEP_TICKS = 20;
    static final double SWEEP_REACH = 7, SHIN = 0.55;
    /** Pay and Display: the fine lands this long after the ticket; ran this far from where you were ticketed, it costs half as much again (design 3.2: "more if you ran"). */
    static final int FINE_TICKS = 100;
    static final double FINE_SCALE = 0.9, TICKET_RADIUS = 4, MOVED_ON = 8, RAN_SCALE = 1.5;
    /** Car Alarm: cars this near the target unfold; at most this many of them up at once (one more from the second stage). */
    static final int ALARM_CAP = 2;
    static final double ALARM_REACH = 18;
    /** Exhaust: the cloud's radius and life, how long it backs away and how fast. */
    static final int CLOUD_TICKS = 100, REVERSE_TICKS = 12;
    static final double CLOUD_RADIUS = 3.5, REVERSE_SPEED = 0.55;
    /** A whole car: three by five, the cabin a second block over its middle three rows. */
    static final int CAR_BLOCKS = Tile.CAR_WIDTH * Tile.CAR_LENGTH + Tile.CAR_WIDTH * 3;

    /** What each Attendant has going: a charge, a sweep, fines due, the cars it called up, its cloud. */
    private static final class State {
        int tell;
        Vec3 beam;
        int charge;
        Vec3 chargeDir;
        final Set<UUID> run = new HashSet<>();
        int sweep;
        double angle;
        final Set<UUID> swept = new HashSet<>();
        final List<Fine> fines = new ArrayList<>();
        final List<BlockPos> alarm = new ArrayList<>();
        final List<UUID> lessers = new ArrayList<>();
        int reverse;
        Vec3 reverseDir;
        Vec3 cloud;
        int cloudTicks;
        /** rf282: every lamp panel round the roof, found once (the whole roof loaded) and checked again as it's used; a stage looks again. */
        List<BlockPos> lamps;
    }

    private record Fine(UUID who, long due, Vec3 at) {}

    private final Map<DepartmentHead, State> states = new WeakHashMap<>();

    private State state(DepartmentHead h) {
        return states.computeIfAbsent(h, k -> new State());
    }

    // --- the room ---------------------------------------------------------------------------------

    @Override
    public boolean madeOf(String part, BlockState s) {
        Block b = s.getBlock();
        return switch (BossSheet.id(part)) {
            case "car_shell", "car_doors" -> b instanceof ParkedCarBlock;
            case "sodium_lure", "headlight_eyes" -> b instanceof FluorescentPanelBlock;
            // The booth's windows and the lamp inside it (the only sodium lamp up on the roof).
            case "ticket_booth", "payment_machine" -> b instanceof ShopWindowBlock || b == ModBlocks.SODIUM_LAMP.get();
            default -> false;
        };
    }

    /** A stage that took cars leaves no half cars behind: what's left of one it took part of goes too. */
    @Override
    public void onStage(DepartmentHead h, ServerLevel sl, int stage) {
        State st = states.get(h);
        if (st != null) st.lamps = null;   // rf282: a stage may have pulled lamps off
        List<String> parts = h.parts();
        String last = parts.isEmpty() ? "" : BossSheet.id(parts.get(parts.size() - 1));
        if (!last.equals("car_doors") && !last.equals("car_shell")) return;
        int[] a = h.arena();
        if (a == null) return;
        Set<BlockPos> seen = new HashSet<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = a[1] + 1; y <= a[1] + 2; y++)
            for (int x = a[0]; x <= a[3]; x++)
                for (int z = a[2]; z <= a[5]; z++) {
                    p.set(x, y, z);
                    if (seen.contains(p) || !sl.isLoaded(p) || !(sl.getBlockState(p).getBlock() instanceof ParkedCarBlock)) continue;
                    List<BlockPos> car = car(sl, p.immutable());
                    seen.addAll(car);
                    if (car.size() < CAR_BLOCKS && free(sl, car)) clear(sl, car);
                }
    }

    @Override
    public void tick(DepartmentHead h, ServerLevel sl) {
        State st = states.get(h);
        if (st == null) return;
        if (st.charge > 0) charge(h, sl, st);
        if (st.sweep > 0) sweep(h, sl, st);
        if (st.reverse > 0) reverse(h, st);
        if (st.cloudTicks > 0) cloud(h, sl, st);
        if (!st.fines.isEmpty()) fines(h, sl, st);
        if (h.tickCount % 20 == 0) st.lessers.removeIf(id -> !(sl.getEntity(id) instanceof Facsimile f) || !f.isAlive());
    }

    @Override
    public boolean ready(DepartmentHead h, String move, LivingEntity target) {
        double d = h.distanceTo(target);
        return switch (move) {
            case ParkadeMoves.HIGH_BEAMS -> d <= BEAM_RANGE;
            case ParkadeMoves.BARRIER -> d <= SWEEP_REACH * reach(h);
            case ParkadeMoves.EXHAUST -> d <= 10;
            case ParkadeMoves.CAR_ALARM -> h.arena() != null && d <= 24 && alive(h) < cap(h);
            default -> d <= 24;
        };
    }

    @Override
    public int tellTicks(String move) {
        return switch (move) {
            case ParkadeMoves.HIGH_BEAMS -> BEAM_TELL;
            case ParkadeMoves.CAR_ALARM -> 30;
            case ParkadeMoves.BARRIER -> 25;
            default -> 20;
        };
    }

    // --- tells ------------------------------------------------------------------------------------

    @Override
    public void startTell(DepartmentHead h, ServerLevel sl, String move) {
        State st = state(h);
        st.tell = 0;
        switch (move) {
            case ParkadeMoves.HIGH_BEAMS -> {
                st.beam = null;
                lampsOut(h, sl, st);
                sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 2.5f, 0.6f);
            }
            case ParkadeMoves.BARRIER -> sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.HOSTILE, 2.0f, 0.5f);
            case ParkadeMoves.PAY_AND_DISPLAY -> sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.HOSTILE, 2.0f, 1.4f);
            case ParkadeMoves.CAR_ALARM -> pickCars(h, sl, st);
            case ParkadeMoves.EXHAUST -> sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1.6f, 0.5f);
            default -> {}
        }
    }

    @Override
    public void tell(DepartmentHead h, ServerLevel sl, String move) {
        State st = state(h);
        st.tell++;
        LivingEntity target = h.getTarget();
        switch (move) {
            case ParkadeMoves.HIGH_BEAMS -> {
                // Two headlights come on and follow you; then they stop following (the charge is coming down them).
                if (st.tell <= BEAM_TELL - BEAM_LOCK && target != null) {
                    h.getLookControl().setLookAt(target, 30, 30);
                    st.beam = flat(target.position().subtract(h.position()));
                }
                if (st.beam != null && h.tickCount % 2 == 0) beams(h, sl, st.beam, st.tell > BEAM_TELL - BEAM_LOCK);
            }
            case ParkadeMoves.BARRIER -> {
                // The arm lowers: a striped ring at shin height round it.
                if (h.tickCount % 3 == 0) ring(h, sl, SWEEP_REACH * reach(h) * Math.min(1, st.tell / 15.0));
            }
            case ParkadeMoves.PAY_AND_DISPLAY -> {
                if (target != null && h.tickCount % 3 == 0) sl.sendParticles(TICKET, target.getX(), target.getY() + target.getBbHeight() + 0.6, target.getZ(), 3, 0.2, 0.1, 0.2, 0);
                if (st.tell % 5 == 0) sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.HOSTILE, 1.5f, 1.2f + st.tell * 0.02f);
            }
            case ParkadeMoves.CAR_ALARM -> {
                // The cars it's calling chirp and flash their lights.
                if (st.tell % 5 == 0) {
                    float pitch = (st.tell / 5) % 2 == 0 ? 1.6f : 1.1f;
                    for (BlockPos c : st.alarm) {
                        sl.playSound(null, c, SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.HOSTILE, 1.4f, pitch);
                        sl.sendParticles(SODIUM, c.getX() + 0.5, c.getY() + 1.2, c.getZ() + 0.5, 12, 1.2, 0.3, 1.6, 0);
                    }
                }
            }
            case ParkadeMoves.EXHAUST -> {
                if (h.tickCount % 2 == 0 && target != null) {
                    Vec3 back = h.position().subtract(flat(target.position().subtract(h.position())).scale(h.getBbWidth() * 0.6));
                    sl.sendParticles(ParticleTypes.LARGE_SMOKE, back.x, h.getY(0.3), back.z, 4, 0.3, 0.2, 0.3, 0.02);
                }
            }
            default -> {}
        }
    }

    // --- landing ----------------------------------------------------------------------------------

    @Override
    public void land(DepartmentHead h, ServerLevel sl, String move, LivingEntity target) {
        State st = state(h);
        switch (move) {
            case ParkadeMoves.HIGH_BEAMS -> highBeams(h, sl, st, target);
            case ParkadeMoves.BARRIER -> {
                st.sweep = SWEEP_TICKS;
                st.swept.clear();
                // It starts behind it and comes round, so the arm reaches you half a second in.
                Vec3 to = target.position().subtract(h.position());
                st.angle = Math.atan2(to.z, to.x) + Math.PI;
                sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 2.0f, 0.5f);
            }
            case ParkadeMoves.PAY_AND_DISPLAY -> payAndDisplay(h, sl, st, target);
            case ParkadeMoves.CAR_ALARM -> carAlarm(h, sl, st);
            case ParkadeMoves.EXHAUST -> {
                st.cloud = h.position();
                st.cloudTicks = CLOUD_TICKS;
                st.reverse = REVERSE_TICKS;
                st.reverseDir = flat(h.position().subtract(target.position()));
                sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 2.0f, 0.5f);
            }
            default -> {}
        }
    }

    /** A cone of light blinds what it falls on, then it comes down the beams. */
    private static void highBeams(DepartmentHead h, ServerLevel sl, State st, LivingEntity target) {
        Vec3 dir = st.beam != null ? st.beam : flat(target.position().subtract(h.position()));
        double cos = Math.cos(Math.toRadians(BEAM_HALF_ANGLE));
        for (Player p : sl.getEntitiesOfClass(Player.class, h.getBoundingBox().inflate(BEAM_RANGE))) {
            if (p.isCreative() || p.isSpectator()) continue;
            Vec3 to = p.position().subtract(h.position());
            double d = to.length();
            if (d > BEAM_RANGE || d < 0.01 || flat(to).dot(dir) < cos || !h.hasLineOfSight(p)) continue;
            p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, BLIND_TICKS, 0), h);
        }
        beams(h, sl, dir, true);
        sl.sendParticles(ParticleTypes.FLASH, h.getX() + dir.x * 1.5, h.getY(0.5), h.getZ() + dir.z * 1.5, 1, 0, 0, 0, 0);
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 2.5f, 0.7f);
        st.charge = CHARGE_TICKS;
        st.chargeDir = dir;
        st.run.clear();
    }

    /** The charge: straight down the beams; what it runs into goes up over the bonnet. */
    private void charge(DepartmentHead h, ServerLevel sl, State st) {
        st.charge--;
        h.getNavigation().stop();
        Vec3 d = st.chargeDir;
        Vec3 next = h.position().add(d.scale(CHARGE_SPEED));
        if (h.horizontalCollision && st.charge < CHARGE_TICKS - 2 || !inArena(h, next)) {
            st.charge = 0;
            return;
        }
        h.setDeltaMovement(d.x * CHARGE_SPEED, h.getDeltaMovement().y, d.z * CHARGE_SPEED);
        h.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        h.yBodyRot = h.getYRot();
        sl.sendParticles(ParticleTypes.CLOUD, h.getX() - d.x * h.getBbWidth() * 0.5, h.getY() + 0.1, h.getZ() - d.z * h.getBbWidth() * 0.5, 2, 0.3, 0, 0.3, 0.01);
        float damage = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * 1.3);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, h.getBoundingBox().inflate(0.5))) {
            if (h.spares(e) || !st.run.add(e.getUUID())) continue;   // rf282: its own lessers, not every Facsimile
            if (e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (e.hurt(sl.damageSources().mobAttack(h), damage)) {
                // Up and over: it keeps going underneath.
                e.setDeltaMovement(d.x * 0.25, 0.9, d.z * 0.25);
                e.hurtMarked = true;
                sl.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.0f, 0.7f);
            }
        }
    }

    /** The boom-barrier arm going round at shin height: jump it. */
    private void sweep(DepartmentHead h, ServerLevel sl, State st) {
        double step = Math.PI * 2 / SWEEP_TICKS, from = st.angle, to = st.angle + step;
        st.angle = to;
        st.sweep--;
        double reach = SWEEP_REACH * reach(h), floor = floorY(h), y = floor + 0.35;
        Vec3 arm = new Vec3(Math.cos(to), 0, Math.sin(to));
        for (double r = 0.8; r <= reach; r += 0.5) {
            DustParticleOptions c = ((int) (r * 2)) % 4 < 2 ? STRIPE_RED : STRIPE_WHITE;
            sl.sendParticles(c, h.getX() + arm.x * r, y, h.getZ() + arm.z * r, 1, 0, 0, 0, 0);
        }
        float damage = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.9);
        for (Player p : sl.getEntitiesOfClass(Player.class, h.getBoundingBox().inflate(reach, 1, reach))) {
            if (p.isCreative() || p.isSpectator() || st.swept.contains(p.getUUID())) continue;
            double dx = p.getX() - h.getX(), dz = p.getZ() - h.getZ(), dist = Math.sqrt(dx * dx + dz * dz);
            if (dist > reach + p.getBbWidth() * 0.5 || p.getY() > floor + SHIN || p.getY() + p.getBbHeight() < floor) continue;
            // How far round from where the arm was last tick (0 to a full turn): hit if it swept past you this tick.
            double a = Math.atan2(dz, dx);
            double off = a - from - Math.floor((a - from) / (Math.PI * 2)) * Math.PI * 2;
            if (off > step + 0.15 && off < Math.PI * 2 - 0.15) continue;
            st.swept.add(p.getUUID());
            if (p.hurt(sl.damageSources().mobAttack(h), damage)) {
                p.setDeltaMovement(-Math.sin(to) * 0.6, 0.25, Math.cos(to) * 0.6);
                p.hurtMarked = true;
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1), h);
            }
        }
    }

    /** It backs away from its cloud. */
    private void reverse(DepartmentHead h, State st) {
        st.reverse--;
        Vec3 d = st.reverseDir;
        if (!inArena(h, h.position().add(d.scale(REVERSE_SPEED * 2)))) {
            st.reverse = 0;
            return;
        }
        h.getNavigation().stop();
        h.setDeltaMovement(d.x * REVERSE_SPEED, h.getDeltaMovement().y, d.z * REVERSE_SPEED);
    }

    /** The exhaust cloud: blinding and choking while you stand in it (poison never kills). */
    private void cloud(DepartmentHead h, ServerLevel sl, State st) {
        st.cloudTicks--;
        double r = CLOUD_RADIUS + 0.5 * h.stage();
        Vec3 c = st.cloud;
        if (h.tickCount % 3 == 0) sl.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y + 0.8, c.z, 10, r * 0.5, 0.5, r * 0.5, 0.01);
        if (h.tickCount % 10 != 0) return;
        for (Player p : sl.getEntitiesOfClass(Player.class, new net.minecraft.world.phys.AABB(c, c).inflate(r, 3, r))) {
            if (p.isCreative() || p.isSpectator() || flat2(p.position().subtract(c)) > r) continue;
            p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0), h);
            p.addEffect(new MobEffectInstance(MobEffects.POISON, 50, 0), h);
        }
    }

    /** A ticket on everyone round the target: Marked now, the fine in five seconds. */
    private static void payAndDisplay(DepartmentHead h, ServerLevel sl, State st, LivingEntity target) {
        long due = sl.getGameTime() + FINE_TICKS;
        for (Player p : sl.getEntitiesOfClass(Player.class, target.getBoundingBox().inflate(TICKET_RADIUS))) {
            if (p.isCreative() || p.isSpectator()) continue;
            p.addEffect(new MobEffectInstance(ModEffects.MARKED.get(), FINE_TICKS + 20, 0), h);
            st.fines.add(new Fine(p.getUUID(), due, p.position()));
            sl.sendParticles(TICKET, p.getX(), p.getY() + p.getBbHeight() + 0.5, p.getZ(), 12, 0.3, 0.2, 0.3, 0);
        }
        sl.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.VILLAGER_WORK_CARTOGRAPHER, SoundSource.HOSTILE, 2.0f, 0.8f);
    }

    /** Fines counting down over their heads, and landing. */
    private static void fines(DepartmentHead h, ServerLevel sl, State st) {
        long now = sl.getGameTime();
        for (int i = st.fines.size() - 1; i >= 0; i--) {
            Fine f = st.fines.get(i);
            if (!(sl.getEntity(f.who()) instanceof Player p) || !p.isAlive()) {
                st.fines.remove(i);
                continue;
            }
            if (now < f.due()) {
                if ((f.due() - now) % 20 == 0) {
                    sl.sendParticles(TICKET, p.getX(), p.getY() + p.getBbHeight() + 0.5, p.getZ(), 4, 0.2, 0.1, 0.2, 0);
                    sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.HOSTILE, 1.0f, 1.5f);
                }
                continue;
            }
            st.fines.remove(i);
            // Ran from where you were ticketed: the fine goes up.
            double scale = p.position().distanceTo(f.at()) >= MOVED_ON ? RAN_SCALE : 1;
            p.hurt(sl.damageSources().indirectMagic(h, h), (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * FINE_SCALE * scale));
            sl.sendParticles(ParticleTypes.CRIT, p.getX(), p.getY(0.6), p.getZ(), 16, 0.3, 0.4, 0.3, 0.1);
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ANVIL_PLACE, SoundSource.HOSTILE, 0.8f, 1.6f);
        }
    }

    /** The cars round its target it'll wake: one block of each (the middle of its body). */
    private void pickCars(DepartmentHead h, ServerLevel sl, State st) {
        st.alarm.clear();
        int[] a = h.arena();
        LivingEntity target = h.getTarget();
        if (a == null || target == null) return;
        int want = cap(h) - alive(h);
        int middle = Tile.carPart(1, 2, 0);
        List<BlockPos> cars = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int y = a[1] + 1;
        for (int x = a[0]; x <= a[3]; x++)
            for (int z = a[2]; z <= a[5]; z++) {
                p.set(x, y, z);
                if (target.position().distanceToSqr(x + 0.5, y, z + 0.5) > ALARM_REACH * ALARM_REACH || !sl.isLoaded(p)) continue;
                BlockState s = sl.getBlockState(p);
                if (s.getBlock() instanceof ParkedCarBlock && s.getValue(ParkedCarBlock.PART) == middle) cars.add(p.immutable());
            }
        cars.sort((u, v) -> Double.compare(u.distToCenterSqr(target.position()), v.distToCenterSqr(target.position())));
        for (int i = 0; i < Math.min(want, cars.size()); i++) st.alarm.add(cars.get(i));
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.HOSTILE, 2.0f, 1.6f);
    }

    /** The cars it chirped unfold into lesser Facsimiles (the bays go empty; never more than its cap up at once). */
    private void carAlarm(DepartmentHead h, ServerLevel sl, State st) {
        for (BlockPos c : st.alarm) {
            if (alive(h) >= cap(h)) break;
            if (!(sl.getBlockState(c).getBlock() instanceof ParkedCarBlock)) continue;
            List<BlockPos> car = car(sl, c);
            if (!free(sl, car)) continue;
            clear(sl, car);
            Facsimile f = h.lesser(sl, Vec3.atBottomCenterOf(c));
            if (f != null) state(h).lessers.add(f.getUUID());
            sl.playSound(null, c, SoundEvents.IRON_GOLEM_REPAIR, SoundSource.HOSTILE, 1.5f, 0.6f);
        }
        st.alarm.clear();
    }

    // --- helpers ----------------------------------------------------------------------------------

    /** The car a car block is part of: its blocks joined face to face (at most a car's worth and a bit). */
    private static List<BlockPos> car(ServerLevel sl, BlockPos start) {
        List<BlockPos> out = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        todo.add(start);
        seen.add(start);
        while (!todo.isEmpty() && out.size() <= CAR_BLOCKS + 6) {
            BlockPos p = todo.poll();
            out.add(p);
            for (Direction d : Direction.values()) {
                BlockPos q = p.relative(d);
                if (seen.add(q) && sl.isLoaded(q) && sl.getBlockState(q).getBlock() instanceof ParkedCarBlock) todo.add(q);
            }
        }
        return out;
    }

    /** Whether a car is the room's own (nothing in it put there by someone, nothing lent). */
    private static boolean free(ServerLevel sl, List<BlockPos> car) {
        PlacedBlocks placed = PlacedBlocks.get(sl);
        LentBlocks lent = LentBlocks.get(sl);
        for (BlockPos p : car) if (placed.placed(p) || lent.lent(p)) return false;
        return true;
    }

    private static void clear(ServerLevel sl, List<BlockPos> car) {
        for (BlockPos p : car) {
            BlockState s = sl.getBlockState(p);
            sl.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 3, 0.3, 0.3, 0.3, 0);
        }
    }

    /** The lamps on the roof go dark for a while (they come back by themselves). */
    private static void lampsOut(DepartmentHead h, ServerLevel sl, State st) {
        int[] a = h.arena();
        if (a == null) return;
        List<BlockPos> lamps = st.lamps;
        if (lamps == null) {
            // rf282: the roof is big: it's searched once for its panels, not at every High Beams.
            lamps = new ArrayList<>();
            boolean whole = true;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int y = a[1]; y <= a[4]; y++)
                for (int x = a[0] - 1; x <= a[3] + 1; x++)
                    for (int z = a[2] - 1; z <= a[5] + 1; z++) {
                        p.set(x, y, z);
                        if (!sl.isLoaded(p)) whole = false;
                        else if (sl.getBlockState(p).getBlock() instanceof FluorescentPanelBlock) lamps.add(p.immutable());
                    }
            if (whole) st.lamps = lamps;
        }
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + BEAM_TELL + DARK_TICKS;
        for (BlockPos p : lamps) {
            if (!sl.isLoaded(p)) continue;
            BlockState s = sl.getBlockState(p);
            if (!(s.getBlock() instanceof FluorescentPanelBlock) || !s.getValue(FluorescentPanelBlock.LIT) || lent.lent(p)) continue;
            lent.lendQuietly(sl, p, s.setValue(FluorescentPanelBlock.LIT, false).setValue(FluorescentPanelBlock.FLICKERS, false), due);
        }
    }

    /** Its two headlights: beams of light along {@code dir} from either side of its front. */
    private static void beams(DepartmentHead h, ServerLevel sl, Vec3 dir, boolean locked) {
        Vec3 side = new Vec3(-dir.z, 0, dir.x).scale(Math.max(0.6, h.getBbWidth() * 0.3));
        Vec3 front = h.position().add(dir.scale(h.getBbWidth() * 0.5)).add(0, h.getBbHeight() * 0.4, 0);
        double spread = Math.tan(Math.toRadians(BEAM_HALF_ANGLE)) * 0.35;
        for (int s = -1; s <= 1; s += 2) {
            Vec3 lamp = front.add(side.scale(s));
            sl.sendParticles(locked ? ParticleTypes.FLASH : ParticleTypes.END_ROD, lamp.x, lamp.y, lamp.z, 1, 0, 0, 0, 0);
            for (double r = 1.5; r <= BEAM_RANGE; r += 1.5) {
                Vec3 q = lamp.add(dir.scale(r));
                sl.sendParticles(ParticleTypes.END_ROD, q.x, q.y, q.z, 1, r * spread * 0.3, 0.1, r * spread * 0.3, 0);
            }
        }
    }

    /** The barrier arm's ring: red and white at shin height. */
    private static void ring(DepartmentHead h, ServerLevel sl, double r) {
        double y = floorY(h) + 0.35;
        int n = Math.max(12, (int) (r * 6));
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n;
            sl.sendParticles(i % 4 < 2 ? STRIPE_RED : STRIPE_WHITE, h.getX() + Math.cos(a) * r, y, h.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    /** The deck it stands on (its arena's floor, else its feet). */
    private static double floorY(DepartmentHead h) {
        int[] a = h.arena();
        return a != null && Math.abs(h.getY() - (a[1] + 1)) < 3 ? a[1] + 1 : h.getY();
    }

    private static boolean inArena(DepartmentHead h, Vec3 at) {
        int[] a = h.arena();
        return a == null || at.x >= a[0] + 1 && at.x <= a[3] && at.z >= a[2] + 1 && at.z <= a[5];
    }

    private static double reach(DepartmentHead h) {
        return Math.min(1.4, h.rangeScale());
    }

    private int cap(DepartmentHead h) {
        return ALARM_CAP + (h.stage() >= 2 ? 1 : 0);
    }

    private int alive(DepartmentHead h) {
        State st = states.get(h);
        if (st == null || !(h.level() instanceof ServerLevel sl)) return 0;
        int n = 0;
        for (UUID id : st.lessers) if (sl.getEntity(id) instanceof Facsimile f && f.isAlive()) n++;
        return n;
    }

    private static Vec3 flat(Vec3 v) {
        Vec3 f = new Vec3(v.x, 0, v.z);
        return f.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : f.normalize();
    }

    private static double flat2(Vec3 v) {
        return Math.sqrt(v.x * v.x + v.z * v.z);
    }
}
