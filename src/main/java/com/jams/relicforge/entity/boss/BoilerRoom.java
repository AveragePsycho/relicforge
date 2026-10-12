package com.jams.relicforge.entity.boss;

import com.jams.relicforge.backrooms.BackroomsFixtureBlock;
import com.jams.relicforge.backrooms.BackroomsVariantBlock;
import com.jams.relicforge.backrooms.BoilerBlock;
import com.jams.relicforge.backrooms.MachineBlock;
import com.jams.relicforge.backrooms.ProcessingBlock;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.backrooms.boss.BossSheet.BoilerMoves;
import com.jams.relicforge.effect.LentBlocks;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.realm.PlacedBlocks;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModDamageTypes;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * The Foreman's room moves in its processing hall (rf282, design 3.3): Line Speed (its signature: a klaxon, then every
 * belt in the hall runs flat out, carrying whatever stands on them to the saw and the hatch), Stamp (a square of floor
 * striped in hazard paint, then the press comes down on it), Scald (a cone of steam from its pipes), Batch (wrapped
 * forms drop off the rails and stand up as lesser Facsimiles, three at most) and Pressure, which is no move it starts:
 * its gauges climb as it's hurt, and at the red line it blows unless someone turns one of the hall's valves. Each valve
 * bleeds it once a stage. What it keeps between ticks lives on the boss ({@link DepartmentHead#roomData()}).
 */
public final class BoilerRoom implements RoomMoves {
    private static final DustParticleOptions HAZARD = new DustParticleOptions(new Vector3f(1.0f, 0.82f, 0.1f), 1.3f);
    private static final DustParticleOptions RUNNING = new DustParticleOptions(new Vector3f(1.0f, 0.5f, 0.1f), 1.0f);
    /** Line Speed runs the belts this long (and this much longer each stage). */
    static final int LINE_TICKS = 120, LINE_PER_STAGE = 30;
    /** Stamp: the square's half-width (and one more each stage, at most two more); damage as a share of its attack. */
    static final int STAMP_HALF = 1;
    static final double STAMP_HIT = 1.4, SCALD_HIT = 0.8, BLAST_HIT = 2.2;
    static final int ROOT_TICKS = 40, SHRED_TICKS = 100, SCALD_SLOW_TICKS = 80;
    /** Scald: the cone's reach (one more each stage) and half-angle in degrees. */
    static final double SCALD_REACH = 8, SCALD_HALF_ANGLE = 35;
    /** Batch: most lesser Facsimiles about at once; how long a dropped form's hook stays empty. */
    static final int BATCH_MOST = 3, FORM_GONE_TICKS = 1200;
    /** Pressure: the share of its health it takes in hurt to go from slack to the red line; the warnings; the blast. */
    static final double PRESSURE_FILL = 0.22, WARN = 0.6, DANGER = 0.85, BLAST_RADIUS = 9;
    /** Ticks from the red line to the blast: time to reach a valve (or get clear). */
    static final int BLOW_TICKS = 70;
    /** How far a valve turned reaches for a boss whose hall it's in. */
    static final double VALVE_REACH = 48;

    /** Stamp's tell: the hazard square shows this long before the press comes down. */
    static final int STAMP_TELL = 30;

    @Override
    public int tellTicks(String move) {
        return switch (move) {
            case BoilerMoves.LINE_SPEED -> 40;
            case BoilerMoves.STAMP -> STAMP_TELL;
            case BoilerMoves.SCALD -> 24;
            case BoilerMoves.BATCH -> 30;
            default -> 20;
        };
    }

    // --- what its parts are made of ---------------------------------------------------------------

    @Override
    public boolean madeOf(String part, BlockState s) {
        Block b = s.getBlock();
        int piece = b instanceof ProcessingBlock ? ProcessingBlock.piece(s) : -1;
        return switch (BossSheet.id(part)) {
            case "belt_spine", "band_saw" -> piece == Tile.LINE_BELT || piece == Tile.LINE_BLADE;
            // The press: the hatches' steel housings at the lines' ends, and any machine press that stands in the hall.
            case "press_ram", "press_head" -> piece == Tile.LINE_END || piece == Tile.LINE_END_TOP
                    || b instanceof MachineBlock && (MachineBlock.piece(s) == Tile.MACH_PRESS_RAM || MachineBlock.piece(s) == Tile.MACH_PRESS_HEAD);
            case "scald_vat" -> piece == Tile.LINE_VAT;
            case "hooked_forms" -> piece == Tile.LINE_FORM || piece == Tile.LINE_FORM_LOW;
            case "steam_pipes" -> b == ModBlocks.WALL_PIPES.get();
            case "boiler_belly", "gauge_eyes" -> b instanceof BoilerBlock;
            default -> piece == Tile.LINE_BELT;
        };
    }

    // --- the tells --------------------------------------------------------------------------------

    @Override
    public void startTell(DepartmentHead h, ServerLevel sl, String move) {
        CompoundTag d = h.roomData();
        switch (move) {
            case BoilerMoves.LINE_SPEED -> {
                // The klaxon: every belt in the hall is about to run.
                sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 2.5f, 1.4f);
                d.putLongArray("Belts", longs(find(sl, h.arena(), ProcessingBlock::carries)));
            }
            case BoilerMoves.STAMP -> {
                LivingEntity t = h.getTarget();
                if (t == null) return;
                int half = STAMP_HALF + Math.min(h.stage(), 2);
                BlockPos floor = floorUnder(sl, t.blockPosition());
                d.putIntArray("Stamp", new int[] {floor.getX() - half, floor.getY(), floor.getZ() - half, floor.getX() + half, floor.getZ() + half});
                paint(h, sl, d.getIntArray("Stamp"));
                sl.playSound(null, floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5, SoundEvents.PISTON_CONTRACT, SoundSource.HOSTILE, 2.0f, 0.5f);
            }
            case BoilerMoves.SCALD -> {
                LivingEntity t = h.getTarget();
                if (t != null) d.putFloat("ScaldYaw", (float) Math.toDegrees(Math.atan2(-(t.getX() - h.getX()), t.getZ() - h.getZ())));
                sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.HOSTILE, 1.5f, 0.5f);
            }
            case BoilerMoves.BATCH -> sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 2.0f, 0.5f);
            default -> {}
        }
    }

    @Override
    public void tell(DepartmentHead h, ServerLevel sl, String move) {
        CompoundTag d = h.roomData();
        switch (move) {
            case BoilerMoves.LINE_SPEED -> {
                // Sparks off every belt; the klaxon again halfway.
                if (h.tickCount % 3 == 0) {
                    long[] belts = d.getLongArray("Belts");
                    for (int i = 0; i < Math.min(12, belts.length); i++) {
                        BlockPos p = BlockPos.of(belts[h.getRandom().nextInt(belts.length)]);
                        sl.sendParticles(RUNNING, p.getX() + 0.5, p.getY() + 1.05, p.getZ() + 0.5, 2, 0.35, 0.02, 0.35, 0);
                    }
                }
                if (h.tickCount % 20 == 0) sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 2.0f, 1.4f);
            }
            case BoilerMoves.STAMP -> {
                int[] sq = d.getIntArray("Stamp");
                if (sq.length != 5 || h.tickCount % 3 != 0) return;
                for (int x = sq[0]; x <= sq[3]; x++)
                    for (int z = sq[2]; z <= sq[4]; z++) {
                        boolean edge = x == sq[0] || x == sq[3] || z == sq[2] || z == sq[4];
                        if (edge || h.getRandom().nextInt(4) == 0) sl.sendParticles(HAZARD, x + 0.5, sq[1] + 1.1, z + 0.5, 1, 0.25, 0, 0.25, 0);
                    }
            }
            case BoilerMoves.SCALD -> {
                // It turns to its aim and holds it; its pipes knock as the steam builds.
                float yaw = d.getFloat("ScaldYaw");
                h.setYRot(yaw);
                h.yBodyRot = yaw;
                h.yHeadRot = yaw;
                Vec3 dir = Vec3.directionFromRotation(0, yaw);
                if (h.tickCount % 2 == 0) {
                    Vec3 at = h.position().add(0, h.getBbHeight() * 0.6, 0).add(dir.scale(h.getBbWidth() * 0.6));
                    sl.sendParticles(ParticleTypes.CLOUD, at.x, at.y, at.z, 3, 0.2, 0.2, 0.2, 0.02);
                }
                if (h.tickCount % 6 == 0) sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.HOSTILE, 1.0f, 0.6f);
            }
            case BoilerMoves.BATCH -> {
                // The forms on the rails start swinging.
                if (h.tickCount % 4 == 0) {
                    for (BlockPos p : forms(h, sl, 4)) {
                        sl.sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST, sl.getBlockState(p)), p.getX() + 0.5, p.getY(),
                                p.getZ() + 0.5, 3, 0.3, 0.1, 0.3, 0);
                    }
                }
            }
            default -> {}
        }
    }

    @Override
    public void land(DepartmentHead h, ServerLevel sl, String move, LivingEntity target) {
        switch (move) {
            case BoilerMoves.LINE_SPEED -> lineSpeed(h, sl);
            case BoilerMoves.STAMP -> stamp(h, sl);
            case BoilerMoves.SCALD -> scald(h, sl);
            case BoilerMoves.BATCH -> batch(h, sl, target);
            default -> {}
        }
    }

    @Override
    public boolean ready(DepartmentHead h, String move, LivingEntity target) {
        double dist = h.distanceTo(target);
        return switch (move) {
            case BoilerMoves.LINE_SPEED -> h.arena() != null && dist <= 24;
            case BoilerMoves.STAMP -> dist <= 20;
            case BoilerMoves.SCALD -> dist <= SCALD_REACH + h.stage();
            case BoilerMoves.BATCH -> h.arena() != null && dist <= 24 && h.level() instanceof ServerLevel sl
                    && h.broodAlive(sl) < BATCH_MOST && !forms(h, sl, 1).isEmpty();
            default -> false; // Pressure: never started, it builds
        };
    }

    // --- the moves --------------------------------------------------------------------------------

    /** Every belt in the hall runs flat out for a while (a running belt carries a creature off its feet). */
    private static void lineSpeed(DepartmentHead h, ServerLevel sl) {
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + LINE_TICKS + LINE_PER_STAGE * Math.min(h.stage(), 2);
        for (long l : h.roomData().getLongArray("Belts")) {
            BlockPos p = BlockPos.of(l);
            BlockState s = sl.getBlockState(p);
            if (!ProcessingBlock.carries(s) || s.getValue(ProcessingBlock.RUNNING) || lent.lent(p)) continue;
            lent.lendQuietly(sl, p, s.setValue(ProcessingBlock.RUNNING, true), due);
        }
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.MINECART_RIDING, SoundSource.HOSTILE, 2.0f, 1.6f);
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.HOSTILE, 2.0f, 0.5f);
    }

    /** The hazard square (striped through its tell) under a press: hard, rooted and its armour opened. */
    private static void stamp(DepartmentHead h, ServerLevel sl) {
        int[] sq = h.roomData().getIntArray("Stamp");
        h.roomData().remove("Stamp");
        if (sq.length != 5) return;
        AABB box = new AABB(sq[0], sq[1] + 1, sq[2], sq[3] + 1, sq[1] + 5, sq[4] + 1);
        float hit = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * STAMP_HIT);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !h.spares(e))) {   // rf282: never its own lessers
            if (e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (e.hurt(ModDamageTypes.source(sl, ModDamageTypes.MACHINERY, h), hit)) {
                e.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), ROOT_TICKS, 0), h);
                e.addEffect(new MobEffectInstance(ModEffects.SHREDDED.get(), SHRED_TICKS, 1), h);
            }
        }
        BlockState steel = ModBlocks.MACHINE.get().defaultBlockState();
        for (int x = sq[0]; x <= sq[3]; x++)
            for (int z = sq[2]; z <= sq[4]; z++)
                sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, steel), x + 0.5, sq[1] + 1.2, z + 0.5, 3, 0.3, 0.1, 0.3, 0.1);
        double cx = (sq[0] + sq[3] + 1) / 2.0, cz = (sq[2] + sq[4] + 1) / 2.0;
        sl.sendParticles(ParticleTypes.EXPLOSION, cx, sq[1] + 1.5, cz, 1, 0, 0, 0, 0);
        sl.playSound(null, cx, sq[1] + 1, cz, SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 2.0f, 0.5f);
        sl.playSound(null, cx, sq[1] + 1, cz, SoundEvents.PISTON_EXTEND, SoundSource.HOSTILE, 2.0f, 0.4f);
    }

    /** A cone of steam the way it was facing when its pipes started knocking: scalded, thrown back and slowed. */
    private static void scald(DepartmentHead h, ServerLevel sl) {
        float yaw = h.roomData().getFloat("ScaldYaw");
        Vec3 dir = Vec3.directionFromRotation(0, yaw);
        Vec3 from = h.position().add(0, h.getBbHeight() * 0.5, 0);
        double reach = (SCALD_REACH + h.stage()) * h.rangeScale();
        double cos = Math.cos(Math.toRadians(SCALD_HALF_ANGLE));
        float hit = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * SCALD_HIT);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, h.getBoundingBox().inflate(reach), e -> e.isAlive() && !h.spares(e))) {
            if (e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            Vec3 to = e.getBoundingBox().getCenter().subtract(from);
            double flat = Math.hypot(to.x, to.z);
            if (flat > reach + e.getBbWidth() * 0.5 || flat < 1e-3 || (to.x * dir.x + to.z * dir.z) / flat < cos) continue;
            if (e.hurt(ModDamageTypes.source(sl, ModDamageTypes.STEAM, h), hit)) {
                e.knockback(1.2, -dir.x, -dir.z);
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SCALD_SLOW_TICKS, 1), h);
            }
        }
        for (int i = 0; i < 60; i++) {
            double t = h.getRandom().nextDouble() * reach;
            double a = Math.toRadians(yaw + (h.getRandom().nextDouble() * 2 - 1) * SCALD_HALF_ANGLE);
            Vec3 d = Vec3.directionFromRotation(0, (float) Math.toDegrees(a));
            sl.sendParticles(ParticleTypes.CLOUD, from.x + d.x * t, from.y + (h.getRandom().nextDouble() - 0.5) * 1.5, from.z + d.z * t, 1,
                    0.1, 0.1, 0.1, 0.05);
        }
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 2.0f, 0.5f);
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.LAVA_EXTINGUISH, SoundSource.HOSTILE, 2.0f, 0.6f);
    }

    /** Wrapped forms drop off the rails nearest its target and stand up as lesser Facsimiles; three about at most. */
    private static void batch(DepartmentHead h, ServerLevel sl, LivingEntity target) {
        int room = BATCH_MOST - h.broodAlive(sl);
        int count = Math.min(room, 1 + Math.min(h.stage(), 2));
        if (count <= 0) return;
        List<BlockPos> forms = forms(h, sl, 32);
        forms.sort((u, v) -> Double.compare(u.distToCenterSqr(target.position()), v.distToCenterSqr(target.position())));
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + FORM_GONE_TICKS;
        for (BlockPos low : forms) {
            if (count <= 0) break;
            BlockPos ground = floorUnder(sl, low.below());
            Vec3 at = new Vec3(low.getX() + 0.5, ground.getY() + 1, low.getZ() + 0.5);
            BlockState was = sl.getBlockState(low);
            // The form and its hook come away (the rail stays); what stands up is a Facsimile.
            lent.lendQuietly(sl, low, Blocks.AIR.defaultBlockState(), due);
            BlockPos hook = low.above();
            if (sl.getBlockState(hook).getBlock() instanceof ProcessingBlock && ProcessingBlock.piece(sl.getBlockState(hook)) == Tile.LINE_FORM && !lent.lent(hook)) {
                lent.lendQuietly(sl, hook, Blocks.AIR.defaultBlockState(), due);
            }
            for (int k = 0; k <= 6; k++) {
                double y = low.getY() + 0.5 - (low.getY() + 0.5 - at.y) * k / 6.0;
                sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, was), at.x, y, at.z, 3, 0.25, 0.1, 0.25, 0);
            }
            if (h.brood(sl, at) != null) count--;
            sl.playSound(null, at.x, at.y, at.z, SoundEvents.HONEY_BLOCK_FALL, SoundSource.HOSTILE, 1.5f, 0.5f);
        }
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.HOSTILE, 2.0f, 0.5f);
    }

    // --- pressure ---------------------------------------------------------------------------------

    @Override
    public void tick(DepartmentHead h, ServerLevel sl) {
        if (!h.roomMoves().contains(BoilerMoves.PRESSURE) || h.arena() == null) return;
        CompoundTag d = h.roomData();
        float hp = h.getHealth();
        if (!d.contains("LastHealth")) d.putFloat("LastHealth", hp);
        float last = d.getFloat("LastHealth");
        double p = d.getDouble("Pressure");
        if (hp < last) p += (last - hp) / (h.getMaxHealth() * PRESSURE_FILL);
        d.putFloat("LastHealth", hp);
        if (!d.contains("Valves") || h.tickCount % 200 == 0) d.putLongArray("Valves", longs(find(sl, h.arena(), s -> s.getBlock() == ModBlocks.VALVE_WHEEL.get())));
        // A hall with no valve left in it never lets its gauges reach the red line: nothing it does is unanswerable.
        boolean answerable = unused(d).length > 0;
        p = Math.min(answerable ? 1.0 : DANGER, p);
        int warned = d.getInt("Warned");
        int blow = d.getInt("Blow");
        if (p >= 1.0 && blow <= 0) {
            blow = BLOW_TICKS;
            say(h, sl, Component.translatable("message.relicforge.backrooms.boss.foreman.red").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
        } else if (p >= DANGER && warned < 2 && answerable) {
            warned = 2;
            say(h, sl, Component.translatable("message.relicforge.backrooms.boss.foreman.danger").withStyle(ChatFormatting.RED));
            sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 2.0f, 0.7f);
        } else if (p >= WARN && warned < 1) {
            warned = 1;
            say(h, sl, Component.translatable("message.relicforge.backrooms.boss.foreman.rising").withStyle(ChatFormatting.GOLD));
            sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 1.5f, 1.0f);
        }
        if (blow > 0) {
            if (blow % 20 == 0) {
                sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 2.5f, 1.8f);
                say(h, sl, Component.translatable("message.relicforge.backrooms.boss.foreman.count", (blow + 19) / 20).withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
            }
            if (--blow == 0) {
                blast(h, sl);
                p = 0;
                warned = 0;
            }
        }
        // Its gauges smoke as they climb, and the valves still to turn glint.
        if (p >= WARN && h.tickCount % 4 == 0) {
            sl.sendParticles(p >= DANGER ? ParticleTypes.LARGE_SMOKE : ParticleTypes.CLOUD, h.getX(), h.getY() + h.getBbHeight(), h.getZ(), 2, 0.3, 0.1, 0.3, 0.02);
        }
        if (p >= WARN && h.tickCount % 10 == 0) {
            for (long l : unused(d)) {
                BlockPos v = BlockPos.of(l);
                sl.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.getX() + 0.5, v.getY() + 0.5, v.getZ() + 0.5, 3, 0.3, 0.3, 0.3, 0);
            }
        }
        d.putDouble("Pressure", p);
        d.putInt("Warned", warned);
        d.putInt("Blow", blow);
        if (h.tickCount % 10 == 0) gauge(h, p);
    }

    /** Each valve bleeds it once more after a stage. */
    @Override
    public void onStage(DepartmentHead h, ServerLevel sl, int stage) {
        FORMS.remove(h);   // rf282: a stage may have pulled forms off the rails
        h.roomData().remove("Used");
        h.roomData().remove("Valves");
    }

    /** The gauge after its name on the boss bar, yellow to red as it climbs. */
    private static void gauge(DepartmentHead h, double p) {
        if (p <= 0.02) {
            h.barNote(null);
            return;
        }
        ChatFormatting colour = p >= DANGER ? ChatFormatting.RED : p >= WARN ? ChatFormatting.GOLD : ChatFormatting.YELLOW;
        h.barNote(Component.translatable("message.relicforge.backrooms.boss.foreman.gauge", (int) Math.round(p * 100)).withStyle(colour));
    }

    /** It blows: steam out to nine blocks, hardest close in, throwing everything back. */
    private static void blast(DepartmentHead h, ServerLevel sl) {
        double r = BLAST_RADIUS * h.rangeScale();
        float hit = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * BLAST_HIT);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, h.getBoundingBox().inflate(r), e -> e.isAlive() && !h.spares(e))) {
            if (e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            double dist = e.distanceTo(h);
            if (dist > r) continue;
            Vec3 away = e.position().subtract(h.position()).multiply(1, 0, 1);
            away = away.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : away.normalize();
            if (e.hurt(ModDamageTypes.source(sl, ModDamageTypes.STEAM, h), (float) (hit * (1 - 0.6 * dist / r)))) {
                e.knockback(1.6, -away.x, -away.z);
                e.push(0, 0.35, 0);
            }
        }
        for (int i = 0; i < 80; i++) {
            double a = h.getRandom().nextDouble() * Math.PI * 2, t = h.getRandom().nextDouble() * r;
            sl.sendParticles(ParticleTypes.CLOUD, h.getX() + Math.cos(a) * t, h.getY() + h.getRandom().nextDouble() * h.getBbHeight(),
                    h.getZ() + Math.sin(a) * t, 1, 0.1, 0.1, 0.1, 0.1);
        }
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, h.getX(), h.getY(0.5), h.getZ(), 1, 0, 0, 0, 0);
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3.0f, 0.6f);
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.LAVA_EXTINGUISH, SoundSource.HOSTILE, 3.0f, 0.4f);
        h.barNote(null);
    }

    /**
     * A valve wheel turned by hand (backrooms.BackroomsFixtureBlock): if it's in a Foreman's hall and that Foreman's
     * gauges are up, it bleeds them down to nothing, once per valve each stage. Whether a Foreman heard it.
     */
    public static boolean turned(ServerLevel sl, BlockPos pos, Player by) {
        boolean heard = false;
        for (DepartmentHead h : sl.getEntitiesOfClass(DepartmentHead.class, new AABB(pos).inflate(VALVE_REACH),
                h -> h.isAlive() && h.levelId().equals("boiler_rooms") && h.arena() != null)) {
            int[] a = h.arena();
            if (pos.getX() < a[0] - 1 || pos.getX() > a[3] + 1 || pos.getZ() < a[2] - 1 || pos.getZ() > a[5] + 1
                    || pos.getY() < a[1] || pos.getY() > a[4] + 1) continue;
            heard = true;
            CompoundTag d = h.roomData();
            long[] used = d.getLongArray("Used");
            for (long u : used) {
                if (u == pos.asLong()) {
                    by.displayClientMessage(Component.translatable("message.relicforge.backrooms.boss.foreman.spent").withStyle(ChatFormatting.GRAY), true);
                    return true;
                }
            }
            if (d.getDouble("Pressure") < 0.25) {
                by.displayClientMessage(Component.translatable("message.relicforge.backrooms.boss.foreman.slack").withStyle(ChatFormatting.GRAY), true);
                return true;
            }
            long[] more = java.util.Arrays.copyOf(used, used.length + 1);
            more[used.length] = pos.asLong();
            d.putLongArray("Used", more);
            d.putDouble("Pressure", 0);
            d.putInt("Blow", 0);
            d.putInt("Warned", 0);
            gauge(h, 0);
            say(h, sl, Component.translatable("message.relicforge.backrooms.boss.foreman.bled").withStyle(ChatFormatting.AQUA));
            sl.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 30, 0.3, 0.4, 0.3, 0.08);
            sl.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.5f, 0.6f);
            sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.LAVA_EXTINGUISH, SoundSource.HOSTILE, 2.0f, 0.5f);
        }
        return heard;
    }

    // --- the hall ---------------------------------------------------------------------------------

    /** Valves in the hall not turned yet this stage. */
    private static long[] unused(CompoundTag d) {
        long[] all = d.getLongArray("Valves"), used = d.getLongArray("Used");
        List<Long> out = new ArrayList<>();
        outer:
        for (long v : all) {
            for (long u : used) if (u == v) continue outer;
            out.add(v);
        }
        long[] arr = new long[out.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = out.get(i);
        return arr;
    }

    /** Every block in the hall (and its walls) that {@code what} matches, not one a player put there or one lent. */
    private static List<BlockPos> find(ServerLevel sl, int[] a, Predicate<BlockState> what) {
        List<BlockPos> out = new ArrayList<>();
        if (a == null) return out;
        PlacedBlocks placed = PlacedBlocks.get(sl);
        LentBlocks lent = LentBlocks.get(sl);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = a[1]; y <= a[4]; y++)
            for (int x = a[0] - 1; x <= a[3] + 1; x++)
                for (int z = a[2] - 1; z <= a[5] + 1; z++) {
                    p.set(x, y, z);
                    if (!sl.isLoaded(p) || !what.test(sl.getBlockState(p)) || placed.placed(p) || lent.lent(p)) continue;
                    out.add(p.immutable());
                }
        return out;
    }

    /**
     * rf282: where each Foreman's hall hangs its forms (lower halves), found once: a scan of the whole hall each move
     * picked and every few ticks of Batch's wind-up was too much. Kept only once the whole hall was loaded for it; a
     * stage looks again. Server side only.
     */
    private static final Map<DepartmentHead, List<BlockPos>> FORMS = new WeakHashMap<>();

    private static boolean form(BlockState s) {
        return s.getBlock() instanceof ProcessingBlock && ProcessingBlock.piece(s) == Tile.LINE_FORM_LOW;
    }

    /** Up to {@code most} hung forms (their lower halves) still on the rails in its hall. */
    private static List<BlockPos> forms(DepartmentHead h, ServerLevel sl, int most) {
        List<BlockPos> spots = FORMS.get(h);
        int[] a = h.arena();
        if (spots == null) {
            spots = new ArrayList<>();
            boolean whole = true;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            if (a != null)
                for (int y = a[1]; y <= a[4]; y++)
                    for (int x = a[0] - 1; x <= a[3] + 1; x++)
                        for (int z = a[2] - 1; z <= a[5] + 1; z++) {
                            p.set(x, y, z);
                            if (!sl.isLoaded(p)) whole = false;
                            else if (form(sl.getBlockState(p))) spots.add(p.immutable());
                        }
            if (whole) FORMS.put(h, spots);
        }
        // Each spot checked again as it's used: a form dropped (lent away) is skipped until it's given back.
        PlacedBlocks placed = PlacedBlocks.get(sl);
        LentBlocks lent = LentBlocks.get(sl);
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : spots) {
            if (out.size() >= most) break;
            if (sl.isLoaded(p) && form(sl.getBlockState(p)) && !placed.placed(p) && !lent.lent(p)) out.add(p);
        }
        return out;
    }

    /** The solid block under {@code from} (itself if it's solid), at most eight down; {@code from} itself if none. */
    private static BlockPos floorUnder(ServerLevel sl, BlockPos from) {
        BlockPos.MutableBlockPos p = from.mutable();
        for (int i = 0; i < 8; i++) {
            if (!sl.getBlockState(p).getCollisionShape(sl, p).isEmpty()) return p.immutable();
            p.move(0, -1, 0);
        }
        return from.below();
    }

    /** The square's floor striped in hazard paint through the tell (only the hall's own floor tiles). */
    private static void paint(DepartmentHead h, ServerLevel sl, int[] sq) {
        LentBlocks lent = LentBlocks.get(sl);
        PlacedBlocks placed = PlacedBlocks.get(sl);
        long due = sl.getGameTime() + STAMP_TELL + 10;
        for (int x = sq[0]; x <= sq[3]; x++)
            for (int z = sq[2]; z <= sq[4]; z++) {
                BlockPos p = new BlockPos(x, sq[1], z);
                BlockState s = sl.getBlockState(p);
                if (s.getBlock() != ModBlocks.BOILER_FLOOR.get() || lent.lent(p) || placed.placed(p)) continue;
                lent.lendQuietly(sl, p, s.setValue(BackroomsVariantBlock.VARIANT, 4), due);
            }
    }


    /** A line in the action bar of everyone in its hall. */
    private static void say(DepartmentHead h, ServerLevel sl, Component line) {
        int[] a = h.arena();
        AABB box = a == null ? h.getBoundingBox().inflate(24) : new AABB(a[0] - 1, a[1], a[2] - 1, a[3] + 2, a[4] + 2, a[5] + 2);
        for (ServerPlayer p : sl.getEntitiesOfClass(ServerPlayer.class, box)) p.displayClientMessage(line, true);
    }

    private static long[] longs(List<BlockPos> ps) {
        long[] out = new long[ps.size()];
        for (int i = 0; i < out.length; i++) out[i] = ps.get(i).asLong();
        return out;
    }
}
