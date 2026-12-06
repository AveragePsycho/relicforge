package com.jams.relicforge.secret;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.core.secret.Board;
import com.jams.relicforge.core.secret.Reactions;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.item.TornPageItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.player.PlayerSleepInBedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The building reacts (secrets step 8, {@link Reactions}): the world side.
 * <ul>
 *   <li><b>Your places become clues.</b> Where a player died, a bed slept in, a Hive brought down: remembered, and now
 *   and then, with someone near, a Torn Page turns up pinned in a frame on a wall there.</li>
 *   <li><b>The dead keep what they knew.</b> A Facsimile that kills a player keeps the last clue they read; kill it and
 *   the page drops, their name on its corner.</li>
 *   <li><b>Housekeeping tidies.</b> A board with two of a Fact's clues pinned: that Fact's other placed clues vanish in a
 *   blink (the room moved) and come back elsewhere, louder.</li>
 *   <li><b>The Blight eats evidence.</b> Hives seeding near a pinned-up page in the wild take root there first
 *   ({@link #evidenceNear}).</li>
 * </ul>
 * Nothing says any of it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Haunting {
    private Haunting() {}

    /** How near a place a player has to be for a page to turn up there; the odds a pass pins one when they are. */
    static final int PLACE_NEAR = 32;
    static final double FRAME_CHANCE = 0.25;

    /** Whether things that happen here are remembered: out in the world, not the building's own floors. */
    static boolean world(Level level) {
        return !BackroomsLevels.is(level) && level.dimension() != ResearchFloor.LEVEL && level.dimension() != OffPlan.level()
                && !level.dimension().equals(com.jams.relicforge.dimension.ModDimensions.POCKET);
    }

    /** Remembers a place that happened to someone. */
    public static void remember(ServerLevel level, BlockPos at, Reactions.Kind kind) {
        if (!world(level) || WorldSecrets.off(level.getServer())) return;
        Clues d = Clues.of(level.getServer());
        d.places = Reactions.remember(d.places, new Reactions.Place(level.dimension().location().toString(),
                at.getX(), at.getY(), at.getZ(), kind, level.getGameTime()));
        d.setDirty();
    }

    @SubscribeEvent
    public static void onSleep(PlayerSleepInBedEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && p.level() instanceof ServerLevel level) remember(level, event.getPos(), Reactions.Kind.BED);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && p.level() instanceof ServerLevel level) {
            remember(level, p.blockPosition(), Reactions.Kind.DEATH);
            // The dead keep what they knew: its killer, if a Facsimile, keeps their last clue.
            Entity killer = event.getSource().getEntity();
            if (killer instanceof com.jams.relicforge.entity.FacsimilePart part) killer = part.getParent();
            if (killer instanceof Facsimile f) keep(f, p);
        }
    }

    /** {@code f} killed {@code p}: it keeps the last clue they read this season (if any). */
    static void keep(Facsimile f, ServerPlayer p) {
        int roll = WorldSecrets.of(p.server).roll();
        List<com.jams.relicforge.core.secret.Evidence> cards = Casebook.cards(p);
        for (int i = cards.size() - 1; i >= 0; i--) {
            com.jams.relicforge.core.secret.Evidence e = cards.get(i);
            if (e.clue() < 0 || e.roll() != roll) continue;
            CompoundTag d = f.getPersistentData();
            d.putInt("relicforge_kept_clue", e.clue());
            d.putInt("relicforge_kept_roll", roll);
            d.putString("relicforge_kept_from", p.getGameProfile().getName());
            return;
        }
    }

    @SubscribeEvent
    public static void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Facsimile f) || f.level().isClientSide) return;
        CompoundTag d = f.getPersistentData();
        if (!d.contains("relicforge_kept_clue")) return;
        ItemStack page = TornPageItem.clue(d.getInt("relicforge_kept_clue"), d.getInt("relicforge_kept_roll"));
        page.getOrCreateTag().putString("From", d.getString("relicforge_kept_from"));
        event.getDrops().add(new ItemEntity(f.level(), f.getX(), f.getY() + 0.5, f.getZ(), page));
        d.remove("relicforge_kept_clue");
    }

    /**
     * One placing pass for {@code p} out in the world: near a remembered place, now and then, a Torn Page pinned up in a
     * frame on a wall there. True if one was.
     */
    static boolean frame(ServerLevel level, ServerPlayer p, RandomSource rng, boolean eager) {
        if (!world(level)) return false;
        MinecraftServer server = level.getServer();
        Clues d = Clues.of(server);
        String dim = level.dimension().location().toString();
        Reactions.Place best = null;
        double bestD = PLACE_NEAR * PLACE_NEAR;
        Set<Long> used = new HashSet<>();
        for (Clues.Spot s : d.framed.values()) used.add(s.pos().asLong());
        for (Reactions.Place pl : d.places) {
            if (!pl.dim().equals(dim)) continue;
            double dd = pl.distSq(p.getBlockX(), p.getBlockY(), p.getBlockZ());
            if (dd >= bestD || framedNear(d, dim, pl)) continue;
            best = pl;
            bestD = dd;
        }
        if (best == null || !eager && rng.nextDouble() >= FRAME_CHANCE) return false;
        SecretWeb w = WorldSecrets.web(server);
        Set<Integer> open = WorldSecrets.openSeals(server);
        List<SecretWeb.Clue> pages = new ArrayList<>();
        for (SecretWeb.Clue c : w.clues)
            if (SealRules.paged(c) && !d.framed.containsKey(c.id()) && SealRules.reachable(w, c, open)) pages.add(c);
        if (pages.isEmpty()) return false;
        BlockPos center = new BlockPos(best.x(), best.y(), best.z());
        for (int t = 0; t < 40; t++) {
            BlockPos at = center.offset(rng.nextInt(13) - 6, rng.nextInt(4) - 1, rng.nextInt(13) - 6);
            if (!level.isLoaded(at) || !level.getBlockState(at).isAir() || used.contains(at.asLong())) continue;
            Direction facing = Clues.facing(level, at);
            if (facing == null) continue;
            ItemFrame frame = new ItemFrame(level, at, facing);
            if (!frame.survives()) continue;
            SecretWeb.Clue c = pages.get(rng.nextInt(pages.size()));
            frame.setItem(TornPageItem.clue(c.id(), WorldSecrets.of(server).roll()), false);
            // Jams 2026-11-03: the page pinned straight to the wall: the frame unseen, fixed (it never drops or turns).
            CompoundTag ft = new CompoundTag();
            frame.addAdditionalSaveData(ft);
            ft.putBoolean("Fixed", true);
            frame.readAdditionalSaveData(ft);
            frame.setInvisible(true);
            frame.getPersistentData().putBoolean(CLUE_FRAME, true);
            level.addFreshEntity(frame);
            d.framed.put(c.id(), new Clues.Spot(level.dimension().location(), at.immutable()));
            d.setDirty();
            return true;
        }
        return false;
    }

    /** A frame holding a framed clue page (its persistent tag). */
    static final String CLUE_FRAME = "relicforge_clue_frame";

    /** Whether {@code e} is a clue page's frame: tagged, or (placed before the tag) standing on a framed clue's spot. */
    static boolean clueFrame(Entity e) {
        if (!(e instanceof ItemFrame f) || !(f.level() instanceof ServerLevel level)) return false;
        if (f.getPersistentData().getBoolean(CLUE_FRAME)) return true;
        if (!(f.getItem().getItem() instanceof TornPageItem)) return false;
        String dim = level.dimension().location().toString();
        for (Clues.Spot s : Clues.of(level.getServer()).framed.values())
            if (s.dim().toString().equals(dim) && s.pos().equals(f.getPos())) return true;
        return false;
    }

    /**
     * Jams 2026-11-03: a clue page's frame isn't a frame to use. Right-clicking (or hitting) it pops the page out toward
     * whoever reached for it, to pick up, and the frame goes with nothing dropped; it never turns the page.
     */
    @SubscribeEvent
    public static void onFrameUse(net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide || !clueFrame(event.getTarget())) return;
        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        if (event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) eject((ItemFrame) event.getTarget(), event.getEntity());
    }

    @SubscribeEvent
    public static void onFrameHit(net.minecraftforge.event.entity.player.AttackEntityEvent event) {
        if (event.getEntity().level().isClientSide || !clueFrame(event.getTarget())) return;
        event.setCanceled(true);
        eject((ItemFrame) event.getTarget(), event.getEntity());
    }

    static void eject(ItemFrame f, net.minecraft.world.entity.player.Player by) {
        ItemStack page = f.getItem().copy();
        net.minecraft.world.phys.Vec3 at = f.position();
        f.setItem(ItemStack.EMPTY, false);
        f.discard();
        if (page.isEmpty()) return;
        ItemEntity drop = new ItemEntity(f.level(), at.x, at.y, at.z, page);
        net.minecraft.world.phys.Vec3 toward = by.getEyePosition().subtract(at).normalize().scale(0.18);
        drop.setDeltaMovement(toward.x, 0.15, toward.z);
        drop.setPickUpDelay(5);
        f.level().addFreshEntity(drop);
        f.level().playSound(null, f.blockPosition(), SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.8f, 1.2f);
    }

    private static boolean framedNear(Clues d, String dim, Reactions.Place pl) {
        for (Clues.Spot s : d.framed.values())
            if (s.dim().toString().equals(dim) && pl.distSq(s.pos().getX(), s.pos().getY(), s.pos().getZ()) < 16 * 16) return true;
        return false;
    }

    /** The Blight eats evidence: pages pinned up in the wild (not by a bed) within {@code r} of {@code p}, nearest first. */
    public static List<BlockPos> evidenceNear(ServerLevel level, BlockPos p, int r) {
        if (WorldSecrets.off(level.getServer())) return List.of();
        Clues d = Clues.of(level.getServer());
        String dim = level.dimension().location().toString();
        List<BlockPos> out = new ArrayList<>();
        for (Clues.Spot s : d.framed.values()) {
            if (!s.dim().toString().equals(dim) || s.pos().distSqr(p) > (double) r * r) continue;
            boolean bed = false;
            for (Reactions.Place pl : d.places)
                if (pl.kind() == Reactions.Kind.BED && pl.distSq(s.pos().getX(), s.pos().getY(), s.pos().getZ()) < 16 * 16) bed = true;
            if (!bed) out.add(s.pos());
        }
        out.sort(java.util.Comparator.comparingDouble(q -> q.distSqr(p)));
        return out;
    }

    // --- housekeeping ------------------------------------------------------------------------------

    /**
     * A board changed: any new clue pinned starts the stall clock over; any Fact it now has two clues of is tidied
     * (once a season): its other placed clues blink out and will turn up again elsewhere, louder.
     */
    static void pinned(MinecraftServer server, Board b) {
        if (WorldSecrets.off(server)) return;
        int roll = WorldSecrets.of(server).roll();
        SecretWeb w = WorldSecrets.web(server);
        Clues d = Clues.of(server);
        Set<Integer> pins = new HashSet<>();
        for (Board.Pin pin : b.pins) if (pin.card != null && pin.card.clue() >= 0 && pin.card.roll() == roll) pins.add(pin.card.clue());
        for (int c : pins) {
            if (d.pinnedEver.add(c)) {
                d.lastPin = WorldSecrets.clock(server).ticks;
                d.setDirty();
            }
        }
        for (int fact : Reactions.nearSolved(w, pins)) {
            if (!d.tidied.add(fact)) continue;
            d.setDirty();
            for (int c : Reactions.unpinned(w, fact, pins)) {
                d.loud.add(c);
                Clues.Spot s = d.spots.remove(c);
                if (s == null) continue;
                ServerLevel level = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, s.dim()));
                if (level == null || !level.isLoaded(s.pos()) || !(level.getBlockState(s.pos()).getBlock() instanceof ClueBlock)) continue;
                // The room moved: a blink, the hum of a shift, and it isn't there.
                level.setBlock(s.pos(), Blocks.AIR.defaultBlockState(), 3);
                SceneFx.play(level, SceneVerb.SEEP, SceneLook.HOUSE_INK, new Vec3(s.pos().getX() + 0.5, s.pos().getY() + 0.5, s.pos().getZ() + 0.5), 0.3f, 2); // was SMOKE
                level.playSound(null, s.pos(), com.jams.relicforge.secret.BuildingSounds.HUM_DROP, SoundSource.BLOCKS, 0.4f, 1.6f);
            }
        }
    }

    /** For the admin readout. */
    @Nullable
    public static String describe(MinecraftServer server) {
        Clues d = Clues.of(server);
        return d.places.size() + " places remembered, " + d.framed.size() + " pages pinned up, " + d.loud.size() + " loud clues, "
                + d.tidied.size() + " Facts tidied, " + (Clues.stalled(server) ? "stalled" : "not stalled");
    }
}
