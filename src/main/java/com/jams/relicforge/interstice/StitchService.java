package com.jams.relicforge.interstice;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.spine.Spine;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.blight.spine.Step;
import com.jams.relicforge.core.interstice.IntersticeLayout;
import com.jams.relicforge.core.interstice.SeamPlan;
import com.jams.relicforge.core.interstice.Stitches;
import com.jams.relicforge.core.juice.JuiceRules;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.research.Research;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Unpicking a Stitch (Nether/End expansion 4.2). Hold use on it: every {@link Stitches#PICK_TICKS} ticks held a staple
 * pops out (a pluck, a puff of fibre), top first. Let go and they draw back in one by one. With the last out, the toll
 * is taken (strand fibre, or a Rare shard), the tear opens for {@link Stitches#OPEN_TICKS}, and whoever steps into it
 * then crosses into the Seam's room; all of them land together. Each player may cross a given Seam once a day (they
 * may follow someone else through, and that counts as their crossing). Refusals are a thunk, never words: the
 * staples just won't give.
 *
 * <p>Crossing gives the {@code SEAM} spine step (Crew present counts) and the advancement that writes the Stitch page
 * into the Smith's Guide.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class StitchService {
    private StitchService() {}

    private static final class Unpick {
        final ServerLevel level;
        final BlockPos pos;
        UUID who;
        long last;
        int held;
        int picked;
        long openUntil = -1;
        IntersticeArrivals.Target target;
        long seam;
        final Set<UUID> through = new HashSet<>();

        Unpick(ServerLevel level, BlockPos pos) {
            this.level = level;
            this.pos = pos;
        }
    }

    private static final Map<BlockPos, Unpick> ACTIVE = new HashMap<>();

    /** {@code p} is holding use on the Stitch whose lower half is {@code lower}. */
    public static void hold(ServerLevel level, BlockPos lower, ServerPlayer p) {
        BlockState s = level.getBlockState(lower);
        if (!(s.getBlock() instanceof StitchBlock) || s.getValue(StitchBlock.OPEN)) return;
        long now = level.getGameTime();
        Unpick u = ACTIVE.get(lower);
        if (u != null && u.openUntil < 0 && !u.who.equals(p.getUUID()) && now - u.last <= Stitches.LET_GO) return; // someone else's hands are on it
        if (u == null || !p.getUUID().equals(u.who) || now - u.last > Stitches.LET_GO) {
            // Starting (or starting again): will it give for them at all?
            SeamPlan.Seam seam = seamAt(level, lower);
            if (seam == null || !ServerConfig.intersticeStitches() || !mayCross(p, seam) || !canPay(p)) {
                refuse(level, lower, p);
                return;
            }
            if (u == null) {
                u = new Unpick(level, lower);
                ACTIVE.put(lower.immutable(), u);
            }
            u.who = p.getUUID();
            u.seam = seam.id();
            u.last = now;
            return;
        }
        u.held += (int) Math.min(now - u.last, 5);
        u.last = now;
        int picked = Math.max(u.picked, Stitches.picked(u.held));
        if (picked > u.picked) {
            u.picked = picked;
            pop(level, lower, picked);
            if (picked >= Stitches.STITCHES) open(u, p);
            else StitchBlock.set(level, lower, picked, false);
        }
    }

    /** {@code p} walked into an open tear. */
    public static void through(ServerLevel level, BlockPos lower, ServerPlayer p) {
        Unpick u = ACTIVE.get(lower);
        if (u == null || u.openUntil < 0 || u.target == null || !u.through.add(p.getUUID())) return;
        IntersticeData.of(p.server).cross(u.seam, p.getUUID(), Research.day(p.server));
        Spine.reach(Spine.present(p, p.position()), Step.SEAM);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "stitch");
        SeamPlan.Seam into = seamAt(level, lower);
        if (into != null) NetherEndDeeds.crossed(p, into.room());
        if (into != null) IntersticeData.of(p.server).know(p.getUUID(), into.strand().i + "," + into.strand().j + "," + into.strand().way.name());
        level.playSound(null, lower, IntersticeRegistry.STITCH_CLOSE.get(), SoundSource.BLOCKS, 1.0f, 1.2f);
        if (!IntersticeArrivals.send(p, u.target)) u.through.remove(p.getUUID());
    }

    private static void open(Unpick u, ServerPlayer p) {
        ServerLevel level = u.level;
        SeamPlan.Seam seam = seamAt(level, u.pos);
        long salt = Seeds.combine(u.seam, level.getGameTime());
        IntersticeArrivals.Target t = seam == null ? null : IntersticeArrivals.find(p, seam, salt);
        if (t == null || !pay(p)) {
            refuse(level, u.pos, p);
            u.held = 0;
            u.last = 0; // draws back in from here
            return;
        }
        u.target = t;
        u.openUntil = level.getGameTime() + Stitches.OPEN_TICKS;
        StitchBlock.set(level, u.pos, Stitches.STITCHES, true);
        level.playSound(null, u.pos, IntersticeRegistry.STITCH_OPEN.get(), SoundSource.BLOCKS, 1.4f, 1.0f);
        SceneFx.play(level, SceneVerb.SWIRL, SceneLook.THREAD, new Vec3(u.pos.getX() + 0.5, u.pos.getY() + 1, u.pos.getZ() + 0.5), 0.45f, 13); // was REVERSE_PORTAL
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "stitch");
    }

    private static void pop(ServerLevel level, BlockPos lower, int picked) {
        // top first: the sixth staple sits at the top of the upper half
        int k = Stitches.STITCHES - picked;
        double y = lower.getY() + (k < 3 ? 0.2 + k * 0.31 : 1.2 + (k - 3) * 0.31);
        level.playSound(null, lower, IntersticeRegistry.STITCH_POP.get(), SoundSource.BLOCKS, 0.9f, 0.85f + picked * 0.06f);
        SceneFx.play(level, SceneVerb.SPARKS, SceneLook.THREAD, new Vec3(lower.getX() + 0.5, y, lower.getZ() + 0.5), 0.375f, 2); // was CRIT
    }

    private static void refuse(ServerLevel level, BlockPos lower, ServerPlayer p) {
        Juice.refused(p, -1, JuiceRules.Refusal.OTHER);
        level.playSound(null, lower, SoundEvents.WOOL_HIT, SoundSource.BLOCKS, 1.0f, 0.5f);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        for (Iterator<Unpick> it = ACTIVE.values().iterator(); it.hasNext(); ) {
            Unpick u = it.next();
            long now = u.level.getGameTime();
            if (!(u.level.getBlockState(u.pos).getBlock() instanceof StitchBlock)) {
                it.remove();
                continue;
            }
            if (u.openUntil >= 0) {
                if (now < u.openUntil) continue;
                StitchBlock.set(u.level, u.pos, 0, false);
                u.level.playSound(null, u.pos, IntersticeRegistry.STITCH_CLOSE.get(), SoundSource.BLOCKS, 1.0f, 0.7f);
                it.remove();
                continue;
            }
            // Let go: the staples draw back in, one every few ticks.
            if (now - u.last > Stitches.LET_GO && (now - u.last) % 5 == 0) {
                u.picked = Math.max(0, u.picked - 1);
                u.held = u.picked * Stitches.PICK_TICKS;
                StitchBlock.set(u.level, u.pos, u.picked, false);
                if (u.picked == 0) it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        for (Unpick u : ACTIVE.values()) StitchBlock.set(u.level, u.pos, 0, false);
        ACTIVE.clear();
    }

    // ---- the Seam, the day, the toll ----------------------------------------------------------------------------------

    private static SeamPlan.Seam seamAt(ServerLevel level, BlockPos lower) {
        return IntersticeLayout.seamNear(IntersticeWorld.web(level.getSeed()), lower.getX(), lower.getZ(), SeamPlan.REACH);
    }

    private static boolean mayCross(ServerPlayer p, SeamPlan.Seam seam) {
        IntersticeData d = IntersticeData.of(p.server);
        long today = Research.day(p.server);
        d.prune(today);
        return Stitches.mayCross(d.lastCrossed(seam.id(), p.getUUID()), today);
    }

    private static boolean canPay(ServerPlayer p) {
        return p.getAbilities().instabuild || fibre(p.getInventory()) >= Stitches.FIBRE_TOLL || rareShard(p.getInventory()) >= 0;
    }

    /** Takes the toll: strand fibre first, else one Rare shard. */
    private static boolean pay(ServerPlayer p) {
        if (p.getAbilities().instabuild) return true;
        Inventory inv = p.getInventory();
        if (fibre(inv) >= Stitches.FIBRE_TOLL) {
            int left = Stitches.FIBRE_TOLL;
            for (int i = 0; i < inv.getContainerSize() && left > 0; i++) {
                ItemStack s = inv.getItem(i);
                if (!s.is(IntersticeRegistry.STRAND_FIBRE.get())) continue;
                int take = Math.min(left, s.getCount());
                s.shrink(take);
                left -= take;
            }
            return true;
        }
        int slot = rareShard(inv);
        if (slot < 0) return false;
        inv.getItem(slot).shrink(1);
        return true;
    }

    private static int fibre(Inventory inv) {
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(IntersticeRegistry.STRAND_FIBRE.get())) n += inv.getItem(i).getCount();
        return n;
    }

    private static int rareShard(Inventory inv) {
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            Optional<Rarity> r = s.getItem() instanceof RelicShardItem ? RelicShardItem.rarity(s) : Optional.empty();
            if (r.isPresent() && r.get() == Rarity.RARE) return i;
        }
        return -1;
    }
}
