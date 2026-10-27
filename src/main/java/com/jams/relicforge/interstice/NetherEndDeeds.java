package com.jams.relicforge.interstice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.advancement.CodeAdvancements;
import com.jams.relicforge.core.interstice.Room;
import com.jams.relicforge.core.plenum.Mains;
import com.jams.relicforge.plenum.PlenumRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Nether/End step 7 (design 5.3): the Plenum's and the Interstice's deeds, as advancements under the binder's two new
 * dividers (tools/gen_advancements.py), the ones the Ledger takes note of named in tools/gen_titles.py DEEDS so they are
 * Research deeds too. What happens elsewhere calls {@link #award}; what is a matter of where a player walks (along a
 * Main over a lava sea, through one, island to island on a Strand) is watched here.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class NetherEndDeeds {
    private NetherEndDeeds() {}

    /** How far a walk has to go to count (blocks, level ground). */
    static final double LAVA_SEA = 48, INSIDE = 48, STRAND_WALK = 64;
    /** How often a player's footing is looked at (ticks). */
    static final int EVERY = 10;
    /** A segment cleaned this near its Strand's Seam counts as cut back by the Seam (blocks, level ground). */
    public static final int BY_SEAM = 72;

    private static final class Walk {
        double lava, inside, strand;
        Vec3 last;
    }

    private static final Map<UUID, Walk> WALKS = new HashMap<>();

    /** Grants a code advancement, {@code plenum/<name>} or {@code interstice/<name>}. */
    public static void award(ServerPlayer p, String id) {
        if (!p.isSpectator()) CodeAdvancements.award(p, id);
    }

    /** {@code p} came through a Stitch into a room of kind {@code room}: one of "every room in the house". */
    public static void crossed(ServerPlayer p, Room room) {
        if (room != Room.ANNEX) CodeAdvancements.award(p, "interstice/every_room", room.name().toLowerCase(java.util.Locale.ROOT));
    }

    /** A stretch of plating was cut clean at {@code at} by {@code by}: next to an overworld Strand's Seam counts as home. */
    public static void plating(ServerLevel level, com.jams.relicforge.core.interstice.StrandWeb.Strand s, BlockPos at, ServerPlayer by) {
        award(by, "interstice/plating");
        if (s.room != Room.OVERWORLD) return;
        var seam = com.jams.relicforge.core.interstice.SeamPlan.of(s);
        double dx = seam.ix() - at.getX(), dz = seam.iz() - at.getZ();
        if (dx * dx + dz * dz <= (double) BY_SEAM * BY_SEAM) award(by, "interstice/own_seam");
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % EVERY != 0) return;
        if (p.isSpectator() || p.isCreative()) return;
        boolean nether = p.level().dimension() == Level.NETHER, end = p.level().dimension() == Level.END;
        if (!nether && !end) {
            WALKS.remove(p.getUUID());
            return;
        }
        Walk w = WALKS.computeIfAbsent(p.getUUID(), k -> new Walk());
        Vec3 here = p.position();
        double step = w.last == null ? 0 : Math.min(8, Math.hypot(here.x - w.last.x, here.z - w.last.z));
        w.last = here;
        ServerLevel level = p.serverLevel();
        BlockPos feet = p.blockPosition();
        if (nether) {
            long seed = level.getSeed();
            // Over a lava sea on a Main's roof: standing on its plate, the lava sea right below the Main.
            BlockState under = level.getBlockState(feet.below());
            boolean roof = p.onGround() && (under.is(PlenumRegistry.PLATE.get()) || under.is(PlenumRegistry.BAND.get()) || under.is(PlenumRegistry.HATCH.get()));
            w.lava = roof && lavaBelow(level, feet) ? w.lava + step : 0;
            if (w.lava >= LAVA_SEA) award(p, "plenum/lava_sea");
            // Inside one: in its hollow (the Main's own space, not a junction), on its floor.
            boolean in = Mains.edgeAt(seed, feet.getX(), feet.getY(), feet.getZ()) != null && level.getBlockState(feet).isAir()
                    && !level.canSeeSky(feet.above(2));
            w.inside = in ? w.inside + step : 0;
            if (w.inside >= INSIDE) award(p, "plenum/inside");
        } else {
            // The stump at the top of the Strand that goes up.
            int[] tip = com.jams.relicforge.core.interstice.UpStrand.of(IntersticeWorld.web(level.getSeed())).tip();
            if (Math.abs(feet.getY() - tip[1]) <= 16 && Math.hypot(feet.getX() - tip[0], feet.getZ() - tip[2]) <= 24) award(p, "interstice/strand_up");
            // Island to island along a Strand: a run on the bundle that ends on solid ground that isn't the bundle.
            BlockState under = level.getBlockState(feet.below());
            if (!p.onGround()) return;
            if (Splicers.strand(under)) w.strand += step;
            else {
                if (w.strand >= STRAND_WALK && under.is(Blocks.END_STONE)) award(p, "interstice/strand_walk");
                w.strand = 0;
            }
        }
    }

    /** Whether the Nether's lava sea lies under (x, z) beneath {@code feet}: lava at sea level within 40 blocks down. */
    private static boolean lavaBelow(ServerLevel level, BlockPos feet) {
        int sea = level.getSeaLevel() - 1;
        if (feet.getY() - sea > 48) return false;
        return level.getFluidState(new BlockPos(feet.getX(), sea, feet.getZ())).is(net.minecraft.tags.FluidTags.LAVA);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;
        ServerPlayer killer = event.getSource().getEntity() instanceof ServerPlayer sp ? sp : null;
        if (killer != null && event.getEntity() instanceof com.jams.relicforge.entity.Facsimile f) {
            if (f.isStoker()) award(killer, "plenum/stoker");
            if (f.isSplicer()) award(killer, "interstice/splicer");
        }
        // A Courier on the Annex's own Strand (step 6 walks them there on Convergence days).
        if (killer != null && level.dimension() == Level.END && event.getEntity() instanceof com.jams.relicforge.entity.AnnexConstruct a
                && a.errandOf() >= 0) award(killer, "interstice/courier");
        // A Dragon killed on a respawn (the first one's death is already behind the fight) with two of a Crew there.
        if (event.getEntity() instanceof EnderDragon && level.dimension() == Level.END && level.getDragonFight() != null
                && level.getDragonFight().hasPreviouslyKilledDragon()) {
            List<ServerPlayer> there = level.getPlayers(pl -> !pl.isSpectator() && pl.distanceTo(event.getEntity()) < 160);
            for (ServerPlayer p : there) {
                for (ServerPlayer q : there) {
                    if (q != p && com.jams.relicforge.party.Crews.same(p, q)) {
                        award(p, "interstice/dragon_crew");
                        break;
                    }
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        WALKS.remove(event.getEntity().getUUID());
    }
}
