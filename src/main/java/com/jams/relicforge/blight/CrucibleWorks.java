package com.jams.relicforge.blight;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightConduitBlock;
import com.jams.relicforge.core.blight.CruciblePlan;
import com.jams.relicforge.core.blight.hegemon.CrucibleJobs;
import com.jams.relicforge.core.blight.hegemon.Hegemon;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonLattice;
import com.jams.relicforge.core.blight.hegemon.HegemonPart;
import com.jams.relicforge.core.blight.works.Tender;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.entity.BlightHegemon;
import com.jams.relicforge.entity.BlightTender;
import com.jams.relicforge.network.BlightStrikePacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The working parts of a Crucible (rf263, Jams's answers 65D, 66C, 67A, 68B, 69A): its conduits as supply lines (each
 * cut at its valve, re-lit by a Mender unless you stop it, a core starved when every conduit feeding it is cut, the
 * parts of a fed core charged), the jobs of its lattice (a Pylon's heart banks its Beam, a Mast's shields the core it
 * stands by, a Foundry's prints a Lancet), its lenses (a Kernel shard fires the hall's own light into it), the floor a
 * Tessellate drops into its undercroft, and its rooms (the fallen come back in the antechamber, a wipe's gear is kept
 * there, the gallery watches).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CrucibleWorks {
    private CrucibleWorks() {}

    /** Chance a broken plate drops a Kernel shard (a core always does). */
    public static final double PLATE_SHARD = 0.35;

    private static Crucibles.Crucible crucible(ServerLevel level, BlightHegemon h) {
        return Crucibles.of(level, h);
    }

    private static DustParticleOptions dust(int c, float size) {
        return new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), size);
    }

    /**
     * A thread of light from {@code a} to {@code b}, {@code width} blocks across, for {@code ticks}: one packet to the
     * players near it, drawn on their side ({@code client.blight.BlightStrikes}), not a trail of particles.
     */
    private static void line(ServerLevel level, Vec3 a, Vec3 b, int colour, float width, int ticks) {
        Vec3 mid = a.lerp(b, 0.5);
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(mid.x, mid.y, mid.z,
                64 + a.distanceTo(b) / 2, level.dimension())), BlightStrikePacket.line(a, b, colour, width, ticks));
    }

    private static boolean[] lit(Crucibles.Crucible c) {
        int n = c.plan().conduits().size();
        boolean[] lit = new boolean[n];
        for (int k = 0; k < n; k++) lit[k] = c.conduitLit(k);
        return lit;
    }

    private static void tell(ServerLevel level, Crucibles.Crucible c, String key) {
        Component msg = Component.translatable(key);
        for (ServerPlayer p : Crucibles.inside(level, c)) p.displayClientMessage(msg, true);
    }

    // --- what its body asks of the hall -------------------------------------------------------------------------

    /** What's left of a blow on part {@code part}: half while a standing Mast shields the core it hangs from. */
    public static double shield(ServerLevel level, BlightHegemon h, int part) {
        Crucibles.Crucible c = crucible(level, h);
        if (c == null) return 1;
        int core = h.coreOf(part);
        if (core < 0) return 1;
        for (Crucibles.Standing s : c.pieces) {
            if (s.down || s.heart == null || s.piece.kind() != HegemonLattice.Kind.MAST) continue;
            if (shielded(h, s.heart) == core) return CrucibleJobs.SHIELDED;
        }
        return 1;
    }

    /** The standing core nearest a Mast's heart (the one it shields), or -1. */
    private static int shielded(BlightHegemon h, BlockPos heart) {
        HegemonGenome g = h.genome();
        if (g == null) return -1;
        boolean[] alive = h.alive();
        Vec3 at = Vec3.atCenterOf(heart);
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (int i : h.coreParts()) {
            if (i >= alive.length || !alive[i] || g.parts().get(i).has(HegemonPart.BUDDED)) continue;
            double d = h.partPoint(i, 0).distanceToSqr(at);
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        return best;
    }

    /** What its move from {@code part} does: more while a lit conduit feeds the core it hangs from. */
    public static double charge(ServerLevel level, BlightHegemon h, int part) {
        Crucibles.Crucible c = crucible(level, h);
        if (c == null || c.version < 2) return 1;
        int core = h.coreOf(part);
        List<Integer> cores = h.coreParts();
        int i = cores.indexOf(core);
        return i >= 0 && CrucibleJobs.fed(i, cores.size(), lit(c)) ? CrucibleJobs.CHARGED : 1;
    }

    /** Whether the line from {@code a} to {@code b} is open (but for the block at {@code except}). */
    private static boolean clear(ServerLevel level, Vec3 a, Vec3 b, BlockPos except, Entity by) {
        BlockHitResult hit = level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, by));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(except);
    }

    /** Its Beam is blocked: where a Pylon with a line to it and to {@code target} banks it round the cover, or null. */
    public static Vec3 relay(ServerLevel level, BlightHegemon h, Vec3 from, LivingEntity target) {
        Crucibles.Crucible c = crucible(level, h);
        if (c == null) return null;
        Vec3 to = target.getEyePosition();
        Vec3 best = null;
        double bd = Double.MAX_VALUE;
        for (Crucibles.Standing s : c.pieces) {
            if (s.down || s.heart == null || s.piece.kind() != HegemonLattice.Kind.PYLON) continue;
            Vec3 bank = Vec3.atCenterOf(s.heart);
            if (!clear(level, from, bank, s.heart, h) || !clear(level, bank, to, s.heart, h)) continue;
            double d = bank.distanceToSqr(to);
            if (d < bd) {
                bd = d;
                best = bank;
            }
        }
        return best;
    }

    /** The banked leg of a Beam, from a Pylon's heart on to its target. */
    public static void beamLine(ServerLevel level, BlightHegemon h, Vec3 bank, Vec3 to) {
        int colour = h.aspect().colour;
        line(level, bank, to, colour, 0.14f, 10);
        SceneFx.play(level, SceneVerb.TRAIL, SceneLook.CHITIN, bank, 0.3f, 3); // was END_ROD
        level.playSound(null, bank.x, bank.y, bank.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 3f, 1.4f);
    }

    /** A part of it broken off: a core always leaves a Kernel shard, a plate sometimes. */
    public static void shard(ServerLevel level, BlightHegemon h, HegemonPart part, Vec3 at) {
        if (h.crucible() < 0 || part.has(HegemonPart.BUDDED)) return;
        boolean drop = part.kind() == HegemonPart.Kind.CORE || part.kind() == HegemonPart.Kind.PLATE && level.random.nextDouble() < PLATE_SHARD;
        if (!drop) return;
        Crucibles.Crucible c = crucible(level, h);
        // It falls to the floor under where it broke (never into the walls).
        Vec3 floor = c == null ? at : new Vec3(at.x, c.origin().getY() + 1.2, at.z);
        ItemEntity e = new ItemEntity(level, floor.x, floor.y, floor.z, new ItemStack(ModItems.HEGEMON_KERNEL_SHARD.get()));
        e.setDeltaMovement(0, 0.2, 0);
        e.setExtendedLifetime();
        level.addFreshEntity(e);
        SceneFx.play(level, SceneVerb.DRIP, SceneLook.CHITIN, floor, 0.45f, 4); // was END_ROD
    }

    // --- who is where ---------------------------------------------------------------------------------------------

    /** Ticks each player has kept away from it, and stayed at its body. */
    private static final Map<UUID, int[]> COUNTS = new HashMap<>();

    /** The players it builds in answer to (from its origin), with how long they've kept away or stayed close. */
    static List<CrucibleJobs.Player> players(ServerLevel level, Crucibles.Crucible c, BlightHegemon h) {
        List<CrucibleJobs.Player> out = new ArrayList<>();
        BlockPos o = c.origin();
        for (ServerPlayer p : h.fighters(level)) {
            int[] n = COUNTS.getOrDefault(p.getUUID(), new int[2]);
            out.add(new CrucibleJobs.Player(p.getX() - o.getX(), p.getZ() - o.getZ(), n[0], n[1]));
        }
        return out;
    }

    private static void count(ServerLevel level, BlightHegemon h) {
        double keep = Hegemon.span(h.strain()) * 0.45;
        for (ServerPlayer p : h.fighters(level)) {
            int[] n = COUNTS.computeIfAbsent(p.getUUID(), k -> new int[2]);
            double d = Math.hypot(p.getX() - h.getX(), p.getZ() - h.getZ());
            n[0] = d > CrucibleJobs.FAR ? n[0] + 5 : 0;
            n[1] = d < keep + 4 ? n[1] + 5 : 0;
        }
    }

    /** The players in its gallery (rf263), behind the glass. */
    static List<ServerPlayer> gallery(ServerLevel level, Crucibles.Crucible c) {
        List<ServerPlayer> out = new ArrayList<>();
        if (c.version < 2) return out;
        BlockPos o = c.origin();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            if (c.plan().gallery(p.getX() - o.getX(), p.getY() - o.getY(), p.getZ() - o.getZ())) out.add(p);
        }
        return out;
    }

    // --- its turn, each tick -----------------------------------------------------------------------------------------

    static void tick(ServerLevel level, Crucibles.Crucible c, BlightHegemon h, long now) {
        if (now % 5 == 0) count(level, h);
        if (c.version >= 2) mend(level, c, h, now);
        for (Crucibles.Standing s : c.pieces) {
            if (s.down || s.heart == null) continue;
            switch (s.piece.kind()) {
                case FOUNDRY -> foundry(level, c, h, s, now);
                case MAST -> {
                    // Its membrane: a thread of light from its heart to the core it shields, on the beat.
                    if (now % 20 == 0) {
                        int core = shielded(h, s.heart);
                        if (core >= 0) line(level, Vec3.atCenterOf(s.heart), h.partPoint(core, 0), h.aspect().colour, 0.05f, 14);
                    }
                }
                case PYLON -> {
                    if (now % 20 == 0) {
                        Vec3 at = Vec3.atCenterOf(s.heart);
                        SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(at.x, at.y + 0.6, at.z), 0.225f, 1); // was END_ROD
                    }
                }
                default -> {}
            }
        }
        if (!c.holes.isEmpty() && c.holesBack >= 0 && now >= c.holesBack) holesBack(level, c, now);
        lensCharges(level, c, h, now);
    }

    // --- hearts --------------------------------------------------------------------------------------------------

    /** A piece with a job is up: its heart lights at its top, and its time starts. */
    static void heart(ServerLevel level, Crucibles.Crucible c, Crucibles.Standing s) {
        int[] top = CrucibleJobs.heart(s.piece);
        if (top == null) return;
        BlockPos at = c.origin().offset(top[0], top[1], top[2]);
        if (!level.getBlockState(at).isAir()) {
            s.printed = true; // something stands there: it goes without a heart (or a print)
            return;
        }
        int aspect = c.aspect.ordinal();
        BlockState b = switch (s.piece.kind()) {
            case PYLON -> ModBlocks.BLIGHT_LENS.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            case MAST -> ModBlocks.BLIGHT_GRILLE.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
            default -> ModBlocks.BLIGHT_ROTOR.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
        };
        if (s.piece.kind() == HegemonLattice.Kind.FOUNDRY && b.hasProperty(com.jams.relicforge.blight.block.BlightLensBlock.HANGING)) {
            b = b.setValue(com.jams.relicforge.blight.block.BlightLensBlock.HANGING, true);
        }
        level.setBlock(at, b, 3);
        s.heart = at;
        long now = level.getGameTime();
        int life = CrucibleJobs.life(s.piece.kind());
        if (life > 0) s.until = now + life;
        SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5), 0.45f, 3); // was END_ROD
        level.playSound(null, at, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.5f, 1.2f);
    }

    /** Its heart goes dark with it (it's coming down). */
    static void unheart(ServerLevel level, Crucibles.Crucible c, Crucibles.Standing s) {
        BlockPos at = s.heart;
        s.heart = null;
        if (at == null) return;
        BlockState st = level.getBlockState(at);
        if (st.is(ModBlocks.BLIGHT_LENS.get()) || st.is(ModBlocks.BLIGHT_GRILLE.get()) || st.is(ModBlocks.BLIGHT_ROTOR.get())) {
            level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    private static Crucibles.Standing heartAt(Crucibles.Crucible c, BlockPos pos) {
        for (Crucibles.Standing s : c.pieces) if (!s.down && pos.equals(s.heart)) return s;
        return null;
    }

    /** A Foundry prints its Lancet over its time: threads to the floor under its heart, then one steps out. */
    private static void foundry(ServerLevel level, Crucibles.Crucible c, BlightHegemon h, Crucibles.Standing s, long now) {
        if (s.printed) return;
        Vec3 floor = Vec3.atBottomCenterOf(c.origin().offset(s.heart.getX() - c.origin().getX(), 0, s.heart.getZ() - c.origin().getZ()));
        long left = s.until - 40 - now;
        if (now % 10 == 0) {
            double f = 1 - Math.max(0, left) / (double) CrucibleJobs.PRINT;
            line(level, Vec3.atCenterOf(s.heart), floor.add(0, 0.2 + f * 0.4, 0), h.aspect().colour, 0.05f, 10);
            SceneFx.tint(level, h.aspect().colour, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(floor.x, floor.y + 0.2, floor.z), (float) Math.max(0.2, 0.2 * f * 1.5), Math.max(1, Math.min(15, ((int) (2 + f * 8)) / 3))); // was dust(h.aspect().colour, 1.2f)
            if (now % 40 == 0) level.playSound(null, floor.x, floor.y, floor.z, SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 1f, 0.6f + (float) f);
        }
        if (left > 0) return;
        s.printed = true;
        BlightTender t = tender(level, c, floor, Tender.Kind.LANCET, -1);
        if (t != null) level.playSound(null, t.blockPosition(), SoundEvents.CHAIN_BREAK, SoundSource.HOSTILE, 2f, 1.2f);
    }

    // --- conduits ----------------------------------------------------------------------------------------------

    /** A conduit was cut: its Mender is due, and the core it fed may be starved. */
    static void cut(ServerLevel level, Crucibles.Crucible c, int k) {
        if (c.mendAt != null && k < c.mendAt.length && (c.kept == null || !c.kept[k])) {
            c.mendAt[k] = level.getGameTime() + CrucibleJobs.MEND_AFTER;
        }
        if (c.hegemon == null || !(level.getEntity(c.hegemon) instanceof BlightHegemon h)) return;
        List<Integer> cores = h.coreParts();
        int i = CrucibleJobs.feeds(k, cores.size());
        if (i >= 0 && CrucibleJobs.starved(i, cores.size(), lit(c))) {
            // Every conduit feeding that core cut: it sinks and opens.
            h.exposeNow();
            level.playSound(null, h.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 4f, 0.4f);
            tell(level, c, "blight.relicforge.core_starved");
        }
    }

    /** Its Menders: one out of the wall for each cut that's due, walking to the valve. */
    private static void mend(ServerLevel level, Crucibles.Crucible c, BlightHegemon h, long now) {
        if (c.mendAt == null || now % 10 != 0) return;
        int n = c.plan().conduits().size();
        if (c.menders == null || c.menders.length != n) c.menders = new UUID[n];
        for (int k = 0; k < n && k < c.mendAt.length; k++) {
            if (c.conduitLit(k) || (c.kept != null && c.kept[k]) || c.mendAt[k] < 0 || now < c.mendAt[k]) continue;
            UUID u = c.menders[k];
            if (u != null && level.getEntity(u) instanceof BlightTender t && t.isAlive()) continue;
            int[] socket = c.plan().conduits().get(k).socket();
            BlightTender t = tender(level, c, Vec3.atBottomCenterOf(c.origin().offset(socket[0], 1, socket[1])), Tender.Kind.MENDER, k);
            if (t == null) continue;
            c.menders[k] = t.getUUID();
            level.playSound(null, t.blockPosition(), SoundEvents.CHAIN_BREAK, SoundSource.HOSTILE, 2f, 1.4f);
            tell(level, c, "blight.relicforge.mender_out");
        }
    }

    /** A Tender of the hall (a Mender for conduit {@code k}, or a Lancet for -1), standing at {@code at}. */
    private static BlightTender tender(ServerLevel level, Crucibles.Crucible c, Vec3 at, Tender.Kind kind, int k) {
        BlightTender t = ModEntities.BLIGHT_TENDER.get().create(level);
        if (t == null) return null;
        t.moveTo(at.x, at.y, at.z, level.random.nextFloat() * 360, 0);
        t.setup(kind, kind == Tender.Kind.LANCET ? 6 : 4, c.aspect.colour, c.hive, Direction.UP);
        t.crucible = c.id;
        t.conduit = k;
        Blight.sovereign(t, c.strain, c.aspect, c.hive);
        if (!level.addFreshEntity(t)) return null;
        SceneFx.tint(level, c.aspect.colour, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(at.x, at.y + 0.3, at.z), 0.375f, 3); // was dust(c.aspect.colour, 1f)
        return t;
    }

    /** Every Tender of the hall gone (it resets, or it's beaten). */
    static void menders(ServerLevel level, Crucibles.Crucible c, boolean all) {
        int r = c.plan().radius() + 24;
        BlockPos m = c.centre();
        for (BlightTender t : level.getEntitiesOfClass(BlightTender.class, new AABB(m).inflate(r, 32, r), t -> t.crucible == c.id)) {
            if (all || t.conduit >= 0) t.discard();
        }
        if (c.menders != null) java.util.Arrays.fill(c.menders, null);
    }

    /** A Tender of a Crucible's turn (from {@link Tenders#think}). */
    public static void think(ServerLevel level, BlightTender t) {
        Crucibles.Crucible c = Crucibles.of(level.getServer()).byId(t.crucible);
        if (c == null || c.hegemon == null || c.beaten) {
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.CHITIN, new Vec3(t.getX(), t.getY() + 0.2, t.getZ()), 0.3f, 2); // was SMOKE
            t.discard();
            return;
        }
        long now = level.getGameTime();
        if (now % Tender.BEAT == 0 && t.getDeltaMovement().horizontalDistanceSqr() > 1e-4) {
            level.playSound(null, t.blockPosition(), SoundEvents.CHAIN_STEP, SoundSource.HOSTILE, 0.35f, 1.6f);
        }
        if (t.conduit >= 0) mender(level, c, t, now);
        else lancet(level, c, t, now);
    }

    private static void mender(ServerLevel level, Crucibles.Crucible c, BlightTender t, long now) {
        int k = t.conduit;
        if (k >= c.plan().conduits().size() || c.conduitLit(k) || (c.kept != null && c.kept[k])) {
            t.discard(); // nothing to mend
            return;
        }
        int[] v = c.plan().conduits().get(k).valve();
        BlockPos valve = c.origin().offset(v[0], 0, v[1]);
        Vec3 at = Vec3.atBottomCenterOf(valve);
        double d = Math.hypot(t.getX() - at.x, t.getZ() - at.z);
        if (d > 1.6) {
            t.worked = 0;
            if (t.getNavigation().isDone() || now % 20 == 0) t.getNavigation().moveTo(at.x, at.y, at.z, 1.1);
            t.act(Math.max(0, t.act() - 0.1f));
            return;
        }
        // At the valve: it spins the Knot again, thread by thread.
        t.getNavigation().stop();
        t.getLookControl().setLookAt(at.x, at.y + 0.5, at.z);
        t.act(1);
        t.worked++;
        if (now % 4 == 0) line(level, t.position().add(0, 0.3, 0), at.add(0, 0.5, 0), c.aspect.colour, 0.04f, 4);
        if (now % 20 == 0) level.playSound(null, valve, SoundEvents.AMETHYST_BLOCK_STEP, SoundSource.HOSTILE, 1.2f, 0.6f + t.worked / 60f);
        if (t.worked < CrucibleJobs.MEND_TICKS) return;
        Crucibles.relight(level, c, k);
        Crucibles.of(level.getServer()).setDirty();
        level.playSound(null, valve, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 3f, 0.8f);
        tell(level, c, "blight.relicforge.conduit_mended");
        t.discard(); // back into the wall
    }

    private static void lancet(ServerLevel level, Crucibles.Crucible c, BlightTender t, long now) {
        ServerPlayer p = null;
        double best = Double.MAX_VALUE;
        for (ServerPlayer q : Crucibles.inside(level, c)) {
            if (q.isCreative()) continue;
            double d = q.distanceToSqr(t);
            if (d < best) {
                best = d;
                p = q;
            }
        }
        if (p == null) {
            t.getNavigation().stop();
            return;
        }
        t.getLookControl().setLookAt(p);
        if (t.worked > 0) {
            // In the air on its dart.
            t.worked++;
            if (t.getBoundingBox().inflate(0.35).intersects(p.getBoundingBox())) {
                p.hurt(t.damageSources().mobAttack(t), Tender.strike(c.strain));
                level.playSound(null, t.blockPosition(), SoundEvents.TRIDENT_HIT, SoundSource.HOSTILE, 0.6f, 1.6f);
                t.worked = -30; // darts off a while
            } else if (t.worked > 20) {
                t.worked = -10;
            }
            return;
        }
        if (t.worked < 0) {
            t.worked++;
            if (t.worked % 10 == -9) {
                Vec3 away = t.position().subtract(p.position()).normalize().scale(4).add(t.position());
                t.getNavigation().moveTo(away.x, away.y, away.z, 1.4);
            }
            t.act(Math.max(0, t.act() - 0.1f));
            return;
        }
        if (t.distanceTo(p) > 2.4) {
            if (t.getNavigation().isDone() || now % 10 == 0) t.getNavigation().moveTo(p, 1.4);
            t.act(0);
            return;
        }
        if (t.onGround()) {
            t.getNavigation().stop();
            Vec3 dir = p.position().add(0, p.getBbHeight() * 0.5, 0).subtract(t.position()).normalize();
            t.setDeltaMovement(dir.x * 0.6, 0.3 + Math.max(0, dir.y) * 0.3, dir.z * 0.6);
            t.act(1);
            t.worked = 1;
            level.playSound(null, t.blockPosition(), SoundEvents.CHAIN_HIT, SoundSource.HOSTILE, 0.6f, 1.8f);
        }
    }

    /** A Tender of the hall killed: a Mender's cut holds a while longer, and after enough of them, for good. */
    public static void tenderDied(ServerLevel level, BlightTender t) {
        if (t.conduit < 0) return;
        Crucibles.Crucible c = Crucibles.of(level.getServer()).byId(t.crucible);
        if (c == null || c.tries == null || t.conduit >= c.tries.length) return;
        int k = t.conduit;
        c.tries[k]++;
        if (c.tries[k] >= CrucibleJobs.MEND_TRIES) {
            c.kept[k] = true;
            c.mendAt[k] = -1;
            tell(level, c, "blight.relicforge.conduit_kept");
        } else {
            c.mendAt[k] = level.getGameTime() + CrucibleJobs.MEND_AGAIN;
        }
        Crucibles.of(level.getServer()).setDirty();
    }

    // --- the lenses ---------------------------------------------------------------------------------------------

    /** A lens charging: where, when it fires, who loaded it. */
    private record Shot(int crucible, BlockPos lens, long fireAt, UUID by) {}

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static final Map<Long, Long> COOLED = new HashMap<>();

    private static int lens(Crucibles.Crucible c, BlockPos pos) {
        if (c.version < 2) return -1;
        List<int[]> lenses = c.plan().lenses();
        for (int i = 0; i < lenses.size(); i++) {
            int[] l = lenses.get(i);
            if (c.origin().offset(l[0], l[1], l[2]).equals(pos)) return i;
        }
        return -1;
    }

    private static void lensCharges(ServerLevel level, Crucibles.Crucible c, BlightHegemon h, long now) {
        for (Iterator<Shot> it = SHOTS.iterator(); it.hasNext(); ) {
            Shot s = it.next();
            if (s.crucible != c.id) continue;
            Vec3 from = Vec3.atCenterOf(s.lens);
            if (now < s.fireAt) {
                SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, from, 0.375f, 1); // was END_ROD
                continue;
            }
            it.remove();
            int core = shielded(h, s.lens); // the standing core nearest the lens
            if (core < 0) continue;
            Vec3 to = h.partPoint(core, 0);
            line(level, from, to, h.aspect().colour, 0.22f, 12);
            SceneFx.play(level, SceneVerb.FLICKER, SceneLook.CHITIN, to, 2f, 6); // was FLASH
            SceneFx.play(level, SceneVerb.BURST, SceneLook.CHITIN, to, 0.9f, 10); // was END_ROD
            level.playSound(null, from.x, from.y, from.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 4f, 1.6f);
            level.playSound(null, to.x, to.y, to.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 2f, 1.4f);
            Player by = level.getPlayerByUUID(s.by);
            if (by != null) h.lensStruck(core, CrucibleJobs.LENS_SHARE, by);
        }
    }

    // --- the floor it drops (Tessellate, rf263, Jams's answer 67A) ---------------------------------------------------

    /**
     * Drops the hall's floor in the hex cell round (x, z) (from its middle, {@code r} across) into the undercroft:
     * never over a conduit, the entry, a ramp, or under its body. False if it couldn't (an old hall).
     */
    public static boolean drop(ServerLevel level, BlightHegemon h, double x, double z, double r) {
        Crucibles.Crucible c = crucible(level, h);
        if (c == null || c.version < 2) return false;
        CruciblePlan.Plan plan = c.plan();
        BlockPos o = c.origin();
        double mx = x + plan.cx(), mz = z + plan.cz();
        double keep = Hegemon.span(h.strain()) * 0.3;
        int n = (int) Math.ceil(r);
        boolean any = false;
        for (int dx = -n; dx <= n; dx++) {
            for (int dz = -n; dz <= n; dz++) {
                int bx = (int) Math.floor(mx) + dx, bz = (int) Math.floor(mz) + dz;
                if (Math.hypot(bx + 0.5 - mx, bz + 0.5 - mz) > r * 0.85) continue;
                if (!plan.inside(bx, bz) || plan.hexDistance(bx, bz) > plan.radius() - 2 || plan.entry(bx, bz) || plan.conduit(bx, bz, 1)) continue;
                if (!Double.isNaN(plan.rampSurface(bx + 0.5, bz + 0.5))) continue;
                if (Math.hypot(o.getX() + bx + 0.5 - h.getX(), o.getZ() + bz + 0.5 - h.getZ()) < keep) continue;
                for (int y = -1; y >= -CruciblePlan.WALL; y--) {
                    BlockPos at = o.offset(bx, y, bz);
                    BlockState s = level.getBlockState(at);
                    if (s.isAir() || s.is(ModBlocks.BLIGHT_SEAL.get()) || s.is(ModBlocks.BLIGHT_CONDUIT.get()) || s.is(ModBlocks.BLIGHT_KNOT.get())) continue;
                    level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
                    c.holes.add(at.asLong());
                    any = true;
                }
                if (Math.floorMod(bx + bz, 3) == 0) {
                    SceneFx.tint(level, c.aspect.colour, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(o.getX() + bx + 0.5, o.getY() - 0.5, o.getZ() + bz + 0.5), 0.45f, 1); // was dust(c.aspect.colour, 1.3f)
                }
            }
        }
        if (any) {
            c.holesBack = Math.max(c.holesBack, level.getGameTime() + com.jams.relicforge.core.blight.hegemon.HegemonSetPiece.TESSELLATE_OPEN);
            Crucibles.of(level.getServer()).setDirty();
        }
        return true;
    }

    /** The dropped floor closes again (round anyone standing in it, a moment later). */
    private static void holesBack(ServerLevel level, Crucibles.Crucible c, long now) {
        BlockPos o = c.origin();
        List<ServerPlayer> players = level.players();
        it.unimi.dsi.fastutil.longs.LongArrayList left = new it.unimi.dsi.fastutil.longs.LongArrayList();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (long p : c.holes) {
            at.set(p);
            boolean inWay = false;
            for (ServerPlayer q : players) inWay |= q.getBoundingBox().intersects(new AABB(at));
            if (inWay) {
                left.add(p);
                continue;
            }
            BlockState s = Crucibles.grown(c, at.getX() - o.getX(), at.getY() - o.getY(), at.getZ() - o.getZ());
            if (s != null && level.getBlockState(at).isAir()) level.setBlock(at, s, 2);
            if (Math.floorMod(at.getX() + at.getZ(), 4) == 0) {
                SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(at.getX() + 0.5, at.getY() + 1.1, at.getZ() + 0.5), 0.3f, 1); // was END_ROD
            }
        }
        boolean closed = left.size() < c.holes.size();
        c.holes.clear();
        c.holes.addAll(left);
        c.holesBack = left.isEmpty() ? -1 : now + 20;
        if (closed) level.playSound(null, c.centre(), SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.HOSTILE, 4f, 0.5f);
        Crucibles.of(level.getServer()).setDirty();
    }

    // --- resets ----------------------------------------------------------------------------------------------------

    /** It reset: the floor back, its Tenders gone, the fallen's gear carried to the antechamber. */
    static void wiped(ServerLevel level, Crucibles.Crucible c) {
        restore(level, c);
        menders(level, c, true);
        SHOTS.removeIf(s -> s.crucible == c.id);
        if (c.version < 2) return;
        BlockPos o = c.origin();
        CruciblePlan.Plan plan = c.plan();
        int r = plan.radius() + 2;
        AABB hall = new AABB(o.getX() + plan.cx() - r, o.getY() - CruciblePlan.UNDER, o.getZ() + plan.cz() - r,
                o.getX() + plan.cx() + r, o.getY() + plan.height() + 2, o.getZ() + plan.cz() + r);
        Vec3 to = Vec3.atBottomCenterOf(o.offset(CruciblePlan.RESPAWN[0] - 3, CruciblePlan.RESPAWN[1], CruciblePlan.RESPAWN[2] + 4));
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, hall)) {
            if (!plan.inside(e.getX() - o.getX(), e.getZ() - o.getZ())) continue;
            e.teleportTo(to.x + level.random.nextDouble() - 0.5, to.y + 0.2, to.z + level.random.nextDouble() - 0.5);
            e.setDeltaMovement(Vec3.ZERO);
            e.setExtendedLifetime(); // kept for whoever comes back for it
        }
    }

    /** It's beaten: the floor back, its Tenders gone. */
    static void won(ServerLevel level, Crucibles.Crucible c) {
        restore(level, c);
        menders(level, c, true);
        SHOTS.removeIf(s -> s.crucible == c.id);
    }

    private static void restore(ServerLevel level, Crucibles.Crucible c) {
        if (c.holes.isEmpty()) return;
        BlockPos o = c.origin();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (long p : c.holes) {
            at.set(p);
            BlockState s = Crucibles.grown(c, at.getX() - o.getX(), at.getY() - o.getY(), at.getZ() - o.getZ());
            if (s != null && level.getBlockState(at).isAir()) level.setBlock(at, s, 2);
        }
        c.holes.clear();
        c.holesBack = -1;
    }

    // --- what players do to it ----------------------------------------------------------------------------------

    private static Crucibles.Crucible at(ServerLevel level, BlockPos pos) {
        for (Crucibles.Crucible c : Crucibles.of(level.getServer()).all()) {
            if (!c.built || c.origin() == null || !level.dimension().equals(c.dim)) continue;
            CruciblePlan.Plan plan = c.plan();
            double x = pos.getX() - c.origin().getX(), z = pos.getZ() - c.origin().getZ();
            if (plan.hexDistance(x, z) <= plan.radius() + CruciblePlan.WALL + 1) return c;
        }
        return null;
    }

    private static int conduitAt(Crucibles.Crucible c, BlockPos pos) {
        List<CruciblePlan.Conduit> conduits = c.plan().conduits();
        for (int k = 0; k < conduits.size(); k++) {
            for (int[] cell : conduits.get(k).cells()) if (c.origin().offset(cell[0], 0, cell[1]).equals(pos)) return k;
        }
        return -1;
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getPlayer() == null) return;
        BlockState st = event.getState();
        boolean conduit = st.is(ModBlocks.BLIGHT_CONDUIT.get()), lens = st.is(ModBlocks.BLIGHT_LENS.get());
        boolean heart = lens || st.is(ModBlocks.BLIGHT_GRILLE.get()) || st.is(ModBlocks.BLIGHT_ROTOR.get());
        if (!conduit && !heart) return;
        Crucibles.Crucible c = at(level, event.getPos());
        if (c == null || c.version < 2) return;
        Player p = event.getPlayer();
        if (heart) {
            Crucibles.Standing s = heartAt(c, event.getPos());
            if (s != null) {
                // A piece's heart broken: it comes down now (and drops nothing).
                event.setCanceled(true);
                s.heart = null;
                level.setBlock(event.getPos(), Blocks.AIR.defaultBlockState(), 3);
                Crucibles.start(s, c);
                Crucibles.of(level.getServer()).setDirty();
                Vec3 at = Vec3.atCenterOf(event.getPos());
                SceneFx.play(level, SceneVerb.SHATTER, SceneLook.CHITIN, at, 0.6f, 7); // was END_ROD
                level.playSound(null, event.getPos(), SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.BLOCKS, 3f, 0.6f);
                p.displayClientMessage(Component.translatable("blight.relicforge.heart_broken." + s.piece.kind().name().toLowerCase(java.util.Locale.ROOT)), true);
                return;
            }
            if (lens && lens(c, event.getPos()) >= 0 && !p.isCreative()) {
                event.setCanceled(true); // the hall's own lenses are set in its walls
                p.displayClientMessage(Component.translatable("blight.relicforge.lens_fixed"), true);
            }
            return;
        }
        if (p.isCreative() || conduitAt(c, event.getPos()) < 0) return;
        // A conduit is cut at its valve, nowhere else.
        event.setCanceled(true);
        p.displayClientMessage(Component.translatable("blight.relicforge.conduit_valve"), true);
    }

    @SubscribeEvent
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof ServerPlayer p)) return;
        ItemStack held = event.getItemStack();
        if (!held.is(ModItems.HEGEMON_KERNEL_SHARD.get())) return;
        BlockPos pos = event.getPos();
        BlockState st = level.getBlockState(pos);
        Crucibles.Crucible c = at(level, pos);
        if (c == null || c.version < 2) return;
        long now = level.getGameTime();
        if (st.is(ModBlocks.BLIGHT_LENS.get()) && lens(c, pos) >= 0) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            if (c.hegemon == null || !(level.getEntity(c.hegemon) instanceof BlightHegemon)) return;
            Long ready = COOLED.get(pos.asLong());
            if (ready != null && now < ready) {
                p.displayClientMessage(Component.translatable("blight.relicforge.lens_cooling"), true);
                return;
            }
            // The shard set in the lens: it gathers the hall's light, then fires it into its nearest core.
            COOLED.put(pos.asLong(), now + CrucibleJobs.LENS_COOLDOWN);
            SHOTS.add(new Shot(c.id, pos.immutable(), now + CrucibleJobs.LENS_CHARGE, p.getUUID()));
            if (!p.isCreative()) held.shrink(1);
            level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 3f, 1.4f);
            p.displayClientMessage(Component.translatable("blight.relicforge.lens_charging"), true);
            return;
        }
        if (st.is(ModBlocks.BLIGHT_CONDUIT.get()) && !st.getValue(BlightConduitBlock.LIT)) {
            int k = conduitAt(c, pos);
            if (k < 0 || c.kept == null || k >= c.kept.length || c.kept[k]) return;
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            // A shard pressed into a dark conduit seals its cut for good.
            c.kept[k] = true;
            c.mendAt[k] = -1;
            if (c.menders != null && k < c.menders.length && c.menders[k] != null && level.getEntity(c.menders[k]) instanceof BlightTender t) t.discard();
            Crucibles.of(level.getServer()).setDirty();
            if (!p.isCreative()) held.shrink(1);
            level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 2f, 0.8f);
            tell(level, c, "blight.relicforge.conduit_sealed");
        }
    }

    // --- the antechamber: the fallen come back there while it fights ------------------------------------------------

    private static final Map<UUID, Integer> FELL = new HashMap<>();
    private static final List<ServerPlayer> BACK = new ArrayList<>();

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel level)) return;
        for (Crucibles.Crucible c : Crucibles.of(level.getServer()).all()) {
            if (!c.built || c.hegemon == null || !level.dimension().equals(c.dim) || !Crucibles.in(c, p)) continue;
            FELL.put(p.getUUID(), c.id);
            return;
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.isEndConquered() || !(event.getEntity() instanceof ServerPlayer p)) return;
        if (FELL.containsKey(p.getUUID())) BACK.add(p);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || BACK.isEmpty()) return;
        MinecraftServer server = event.getServer();
        for (ServerPlayer p : List.copyOf(BACK)) {
            BACK.remove(p);
            Integer id = FELL.remove(p.getUUID());
            Crucibles.Crucible c = id == null ? null : Crucibles.of(server).byId(id);
            if (c == null || c.hegemon == null || !p.isAlive() || p.hasDisconnected()) continue;
            // Audit 2026-10-25 (Q35 A): the Crew door. A hall grown before the antechamber (version 1) takes them back
            // in at its entry instead, sealed or not.
            Vec3 at = c.version < 2 ? Vec3.atBottomCenterOf(c.origin().offset(2, 0, 0))
                    : Vec3.atBottomCenterOf(c.origin().offset(CruciblePlan.RESPAWN[0], CruciblePlan.RESPAWN[1], CruciblePlan.RESPAWN[2]));
            DimensionTravel.send(p, c.dim, at, -90);
            p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 4, false, false));
            p.displayClientMessage(Component.translatable("blight.relicforge.antechamber"), true);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        COUNTS.clear();
        SHOTS.clear();
        COOLED.clear();
        FELL.clear();
        BACK.clear();
    }
}
