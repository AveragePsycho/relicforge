package com.jams.relicforge.secret;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.ArchivistStageEvent;
import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.blight.annex.Breaches;
import com.jams.relicforge.blight.block.BlightSpecimenBlockEntity;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.secret.DeepRules;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SealKind;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.dome.Dome;
import com.jams.relicforge.dome.Pillar;
import com.jams.relicforge.item.TornPageItem;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntFunction;

/**
 * The deep layer in game (secrets step 10, {@link DeepRules}): the Sky Hatch, the Breach word, the Archivist's name, a
 * canon recipe and the author. Each is answered on the same House Script panel as the lifts, at a place that already
 * exists; each gives something the world keeps. Nothing says any of it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DeepSeals {
    private DeepSeals() {}

    /** Persistent data: a readied canon forging (seal id and the roll it was struck in); the hatch's way back down. */
    static final String CANON = "relicforge_canon", CANON_ROLL = "relicforge_canon_roll", HATCH_BACK = "relicforge_hatch_back";
    /** The canon book's page readied (Jams 2026-11-01). */
    static final String CANON_PAGE = "relicforge_canon_page";
    /**
     * A canon page's odds of falling from a boss a player brings down, while the book has pages nobody has found yet
     * (Jams 2026-11-01: each rhythm past the seal's own is its own rare discovery); a found page's odds after that.
     */
    static final double CANON_DROP = 0.06, CANON_DROP_FOUND = 0.015;
    /** How far from the way back down the roof still leads there. */
    static final int BACK_NEAR = 64;

    /** Panels opened on something held (a journal page), by player: where it was opened. */
    private static final Map<UUID, BlockPos> HELD = new HashMap<>();

    // --- where ---------------------------------------------------------------------------------------

    /** The deep site a block is, or null. */
    @Nullable
    static SealRules.Site site(Level level, BlockPos pos, BlockState s) {
        if (s.is(ModBlocks.FORGE_ANVIL.get())) return SealRules.Site.ANVIL;
        if (s.is(ModBlocks.BELLOWS_FURNACE.get())) return SealRules.Site.FURNACE;
        if (s.is(ModBlocks.ATHANOR.get())) return SealRules.Site.ATHANOR;
        if (s.is(ModBlocks.INLAY_BENCH.get())) return SealRules.Site.TABLE;
        if (s.is(ModBlocks.BREACH_GATE.get()) && !level.dimension().equals(Breaches.ANNEX)) return SealRules.Site.BREACH_GATE;
        if (s.is(ModBlocks.BLIGHT_SPECIMEN.get()) && level.dimension().equals(Breaches.ANNEX)) return SealRules.Site.INDEX;
        if (s.is(ModBlocks.PREMISES_WALL.get()) && level.dimension() == Level.OVERWORLD && Dome.wall()
                && DeepRules.hatch(Dome.column(pos.getX(), pos.getZ()), Dome.radius(), Pillar.OUT, Dome.THICK, pos.getY(), level.getMaxBuildHeight()))
            return SealRules.Site.HATCH;
        return null;
    }

    /** The held site {@code p} opened a panel for at {@code lower}, or null. */
    @Nullable
    static SealRules.Site held(ServerPlayer p, BlockPos lower) {
        return lower.equals(HELD.get(p.getUUID())) ? SealRules.Site.JOURNAL : null;
    }

    /** Whether the world rolled a seal of {@code kind} and it's open. */
    static boolean rolledOpen(MinecraftServer server, SealKind kind) {
        Set<Integer> open = WorldSecrets.openSeals(server);
        for (SecretWeb.Seal s : WorldSecrets.web(server).seals) if (s.kind() == kind && open.contains(s.id())) return true;
        return false;
    }

    /**
     * Seals that count open without being answered: the Sky Hatch on a world with no wall, the Breach word on a world
     * that has already been to the Annex, the Archivist's name once Act 1 has come and gone.
     */
    static void passed(MinecraftServer server, SecretWeb w, Set<Integer> out) {
        for (SecretWeb.Seal s : w.seals) {
            boolean by = switch (s.kind()) {
                case SKY_HATCH -> !Dome.wall();
                case BREACH_WORD -> Breaches.of(server).everOpened();
                case ARCHIVIST_NAME -> !DeepRules.beforeActOne(ArchivistState.of(server).stage());
                default -> false;
            };
            if (by) out.add(s.id());
        }
    }

    // --- pressing ------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getHand() != InteractionHand.MAIN_HAND || !p.getMainHandItem().isEmpty()) return;
        ServerLevel level = p.serverLevel();
        BlockPos pos = event.getPos();
        SealRules.Site site = site(level, pos, level.getBlockState(pos));
        if (site == null || site == SealRules.Site.BREACH_GATE) return;   // the gate asks from its own use
        boolean shut = Seals.shut(p.server, site);
        boolean station = site == SealRules.Site.ANVIL || site == SealRules.Site.FURNACE || site == SealRules.Site.ATHANOR || site == SealRules.Site.TABLE;
        if (station && !p.isShiftKeyDown()) return;   // the station's own work comes first
        if (shut) Seals.panel(p, pos, site);
        else if (site == SealRules.Site.HATCH && rolledOpen(p.server, SealKind.SKY_HATCH) && Dome.wall()) hatch(p, pos);
        else return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    /** A bare hand on a shut Breach Gate with nothing to go back for: its frame's panel, while the word is uncut. */
    public static boolean gatePanel(ServerPlayer p, BlockPos pos) {
        if (!Seals.shut(p.server, SealRules.Site.BREACH_GATE)) return false;
        Seals.panel(p, pos, SealRules.Site.BREACH_GATE);
        return true;
    }

    /** Whether no key opens a gate: the world's word isn't cut. */
    public static boolean gateHeld(MinecraftServer server) {
        return !WorldSecrets.off(server) && Seals.shut(server, SealRules.Site.BREACH_GATE);
    }

    /** {@code p} crouched over a page of the Archivist's journal: its name's panel, before Act 1. */
    public static boolean journal(ServerPlayer p) {
        if (!DeepRules.beforeActOne(ArchivistState.of(p.server).stage()) || !Seals.shut(p.server, SealRules.Site.JOURNAL)) return false;
        BlockPos at = p.blockPosition();
        HELD.put(p.getUUID(), at);
        Seals.panel(p, at, SealRules.Site.JOURNAL);
        return true;
    }

    // --- the hatch -----------------------------------------------------------------------------------

    /** Up through the hatch onto the wall's top, or from the top back down where you came up. */
    static void hatch(ServerPlayer p, BlockPos pos) {
        ServerLevel level = p.serverLevel();
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getBlockX(), p.getBlockZ());
        CompoundTag d = p.getPersistentData();
        if (p.getY() < top - 1) {
            d.putLong(HATCH_BACK, p.blockPosition().asLong());
            level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.LATCH, SoundSource.BLOCKS, 1.0f, 0.6f);
            p.teleportTo(p.getBlockX() + 0.5, top, p.getBlockZ() + 0.5);
            level.playSound(null, p.blockPosition(), SoundEvents.PHANTOM_FLAP, SoundSource.AMBIENT, 0.6f, 0.5f);
            return;
        }
        if (pos.getY() >= p.getY()) return;   // on the roof, only the roof underfoot leads down
        BlockPos back = d.contains(HATCH_BACK) ? BlockPos.of(d.getLong(HATCH_BACK)) : null;
        level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.LATCH, SoundSource.BLOCKS, 1.0f, 0.6f);
        if (back != null && back.distManhattan(p.blockPosition()) <= BACK_NEAR + (top - back.getY())) {
            p.teleportTo(back.getX() + 0.5, back.getY(), back.getZ() + 0.5);
            d.remove(HATCH_BACK);
        } else {
            // Came up some other way: the long way down, gently.
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 40, 0, false, false, true));
        }
    }

    // --- opening ---------------------------------------------------------------------------------------

    /** A deep seal just gave way at {@code at}. */
    static void opened(MinecraftServer server, SecretWeb.Seal seal, ServerLevel level, BlockPos at, List<ServerPlayer> there) {
        Vec3 c = Vec3.atCenterOf(at);
        switch (seal.kind()) {
            case SKY_HATCH -> {
                level.playSound(null, at, com.jams.relicforge.secret.BuildingSounds.LATCH, SoundSource.BLOCKS, 1.2f, 0.4f);
                SceneFx.play(level, SceneVerb.PUFF, SceneLook.HOUSE_INK, c, 0.9f, 7); // was CLOUD
            }
            case BREACH_WORD -> {
                level.playSound(null, at, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 1.0f, 0.5f);
                SceneFx.play(level, SceneVerb.SWIRL, SceneLook.HOUSE_INK, new Vec3(c.x, c.y + 0.5, c.z), 0.75f, 13); // was REVERSE_PORTAL
            }
            case ARCHIVIST_NAME -> level.playSound(null, at, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0f, 0.4f);
            case CANON_RECIPE -> {
                level.playSound(null, at, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 1.0f, 0.5f);
                SceneFx.play(level, SceneVerb.RISE, SceneLook.PAPER, new Vec3(c.x, c.y + 0.6, c.z), 0.6f, 10); // was ENCHANT
            }
            case THE_AUTHOR -> author(level, at, there);
            case UNWRITTEN_GLYPHS -> {
                // The glyphs no guide shows: every lost word of this world's grand writs, on Leaves, for whoever stood there.
                level.playSound(null, at, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1.0f, 0.5f);
                for (ServerPlayer o : there)
                    for (ItemStack leaf : com.jams.relicforge.rune.WritLeaves.all(level)) if (!o.getInventory().add(leaf)) o.drop(leaf, false);
            }
            case NAMED_ALLOY, HIDDEN_BREW -> level.playSound(null, at, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 1.0f, 0.6f);
            default -> {
            }
        }
    }

    /** The author's case: whoever stood nearest wears it, and everyone there gets the last page, signed by them. */
    static void author(ServerLevel level, BlockPos at, List<ServerPlayer> there) {
        ServerPlayer nearest = null;
        double best = Double.MAX_VALUE;
        for (ServerPlayer o : there) {
            double d = o.distanceToSqr(Vec3.atCenterOf(at));
            if (d < best) {
                best = d;
                nearest = o;
            }
        }
        if (nearest == null) return;
        if (level.getBlockEntity(at) instanceof BlightSpecimenBlockEntity be) {
            List<ItemStack> armour = new ArrayList<>();
            for (ItemStack a : nearest.getInventory().armor) armour.add(a.copy());
            be.holdPlayer(nearest.getGameProfile().getName(), nearest.getUUID(), armour, Aspect.ANNEX.colour);
        }
        level.playSound(null, at, com.jams.relicforge.secret.BuildingSounds.GLASS, SoundSource.BLOCKS, 0.6f, 0.4f);
        level.playSound(null, at, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1.0f, 0.6f);
        String by = nearest.getGameProfile().getName();
        for (ServerPlayer o : there) {
            ItemStack page = TornPageItem.last(by);
            if (!o.getInventory().add(page)) o.drop(page, false);
        }
    }

    @SubscribeEvent
    public static void onStage(ArchivistStageEvent event) {
        if (event.to() != Stage.OPENING || event.from().ordinal() >= Stage.OPENING.ordinal()) return;
        MinecraftServer server = event.server();
        WorldSecrets d = WorldSecrets.of(server);
        for (SecretWeb.Seal s : WorldSecrets.web(server).seals) {
            // Only a name really cut counts: one anchor beyond the wall has already let go.
            if (s.kind() != SealKind.ARCHIVIST_NAME || !d.opened().containsKey(s.id())) continue;
            ArchivistState.cutAnchor(server, DeepRules.anchor(d.roll(), s.id(), ArchivistState.ANCHORS));
        }
    }

    // --- unlisted recipes ------------------------------------------------------------------------------

    /** The first open seal of {@code kind}'s Fact of {@code fact}: its line, or null. */
    @Nullable
    static int[] openLine(MinecraftServer server, SealKind kind, FactKind fact) {
        if (WorldSecrets.off(server)) return null;
        SecretWeb w = WorldSecrets.web(server);
        Set<Integer> open = WorldSecrets.openSeals(server);
        for (SecretWeb.Seal s : w.seals) {
            if (s.kind() != kind || !open.contains(s.id())) continue;
            for (int f : s.facts()) if (w.facts.get(f).kind() == fact) return w.facts.get(f).line();
        }
        return null;
    }

    /** The two materials of this world's unlisted alloy, or an empty list. */
    static List<String> alloyPair(MinecraftServer server) {
        int[] l = openLine(server, SealKind.NAMED_ALLOY, FactKind.ALLOY_WORD);
        if (l == null) return List.of();
        List<String> ids = new ArrayList<>();
        for (var m : RelicContent.artifacts().materials()) ids.add(m.id());
        return DeepRules.picks(new int[] {l[0], l[1]}, ids);
    }

    /**
     * An artifact {@code p} just forged from {@code clutch}: with the unlisted alloy's two materials in it (the named alloy
     * seal open), it comes out a grade finer. A low bell at the anvil is all that says so.
     */
    public static com.jams.relicforge.core.artifact.ArtifactGenome alloy(ServerPlayer p, com.jams.relicforge.core.artifact.ArtifactGenome a,
                                                                        java.util.Map<String, Integer> clutch, BlockPos at) {
        Acts.alloyed(p, clutch.keySet(), at);
        List<String> pair = alloyPair(p.server);
        if (pair.size() < 2 || !clutch.keySet().containsAll(pair)) return a;
        com.jams.relicforge.core.artifact.Quality[] qs = com.jams.relicforge.core.artifact.Quality.values();
        int q = a.quality().ordinal();
        if (q + 1 >= qs.length) return a;
        p.serverLevel().playSound(null, at, com.jams.relicforge.secret.BuildingSounds.TOLL, SoundSource.BLOCKS, 0.6f, 0.7f);
        a = a.withQuality(qs[q + 1]);
        // Audit Q4 A: it's called what the alloy word calls it, in the script's own letters.
        int[] l = openLine(p.server, SealKind.NAMED_ALLOY, FactKind.ALLOY_WORD);
        if (l != null && l.length >= 4 && FactKind.raw(l[2]) && FactKind.raw(l[3])
                && com.jams.relicforge.core.secret.HouseScript.leading(a.name()) == 0)
            a = a.withName(com.jams.relicforge.core.secret.HouseScript.chars(l[2] - FactKind.RAW, l[3] - FactKind.RAW) + " " + a.name());
        return a;
    }

    /** This world's hidden brew: three reagents in order, or an empty list. */
    static List<String> brewOrder(MinecraftServer server) {
        int[] l = openLine(server, SealKind.HIDDEN_BREW, FactKind.BREW_ORDER);
        if (l == null) return List.of();
        List<String> ids = new ArrayList<>();
        for (var r : RelicContent.reagents().all()) ids.add(r.id());
        return DeepRules.picks(new int[] {l[0], l[1], l[2]}, ids);
    }

    /** A brew sealed with the hidden brew's reagents in its order (the seal open): twice the flasks. */
    public static void brew(ServerPlayer p, List<String> reagents, ItemStack flasks, BlockPos at) {
        Acts.brewed(p, reagents, at);
        List<String> want = brewOrder(p.server);
        if (want.isEmpty() || !DeepRules.inOrder(reagents, want)) return;
        flasks.setCount(Math.min(flasks.getMaxStackSize(), flasks.getCount() * 2));
        p.serverLevel().playSound(null, at, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.8f, 0.6f);
    }

    // --- canon ---------------------------------------------------------------------------------------

    /** Whether striking an anvil can ready a canon forging: a canon seal is open. */
    static boolean canonOpen(MinecraftServer server) {
        return !WorldSecrets.off(server) && rolledOpen(server, SealKind.CANON_RECIPE);
    }

    /** {@code p} struck {@code blows} on an anvil: the rhythm of an open canon seal readies their next relic. */
    static void struck(ServerPlayer p, BlockPos at, int[] blows) {
        MinecraftServer server = p.server;
        SecretWeb w = WorldSecrets.web(server);
        Set<Integer> open = WorldSecrets.openSeals(server);
        for (SecretWeb.Seal s : w.seals) {
            if (s.kind() != SealKind.CANON_RECIPE || !open.contains(s.id())) continue;
            int page = DeepRules.page(book(server, s.id()), blows);
            if (page >= 0) {
                p.getPersistentData().putInt(CANON, s.id());
                p.getPersistentData().putInt(CANON_ROLL, WorldSecrets.of(server).roll());
                p.getPersistentData().putInt(CANON_PAGE, page);
                ServerLevel level = p.serverLevel();
                Vec3 c = Vec3.atCenterOf(at);
                level.playSound(null, at, com.jams.relicforge.secret.BuildingSounds.TOLL, SoundSource.BLOCKS, 0.5f, 1.4f);
                SceneFx.play(level, SceneVerb.RISE, SceneLook.PAPER, new Vec3(c.x, c.y + 0.6, c.z), 0.45f, 6); // was ENCHANT
                return;
            }
        }
    }

    /** Canon seal {@code seal}'s book: its pages' rhythms and powers (ones any relic can roll); empty for none. */
    static List<DeepRules.Canon> book(MinecraftServer server, int seal) {
        SecretWeb w = WorldSecrets.web(server);
        if (seal < 0 || seal >= w.seals.size()) return List.of();
        int[] first = null;
        for (int f : w.seals.get(seal).facts()) if (w.facts.get(f).kind() == FactKind.FORGE_SEQUENCE) first = SealRules.knocks(w.facts.get(f));
        if (first == null) return List.of();
        List<String> ids = new ArrayList<>();
        for (AxisEntry e : RelicContent.pool().entries(AxisType.PAYLOAD))
            if (e.weight() > 0 && e.minRarity() == Rarity.COMMON && e.requiresAny().isEmpty()) ids.add(e.id());
        return DeepRules.canonBook(ids, WorldSecrets.of(server).roll(), seal, first);
    }

    /** The pages of every open canon book found so far (seal * 16 + page), kept with the world. */
    static final class CanonFound extends net.minecraft.world.level.saveddata.SavedData {
        final Set<Integer> found = new java.util.HashSet<>();
        int roll;

        @Override
        public CompoundTag save(CompoundTag tag) {
            tag.putIntArray("Found", found.stream().mapToInt(Integer::intValue).toArray());
            tag.putInt("Roll", roll);
            return tag;
        }

        static CanonFound load(CompoundTag tag) {
            CanonFound c = new CanonFound();
            for (int i : tag.getIntArray("Found")) c.found.add(i);
            c.roll = tag.getInt("Roll");
            return c;
        }
    }

    static CanonFound found(MinecraftServer server) {
        CanonFound c = server.overworld().getDataStorage().computeIfAbsent(CanonFound::load, CanonFound::new, "relicforge_canon_found");
        int roll = WorldSecrets.of(server).roll();
        if (c.roll != roll) {   // a new season's secret: its books are unread
            c.found.clear();
            c.roll = roll;
            c.setDirty();
        }
        return c;
    }

    /**
     * A boss brought down by a player: now and then a canon page falls from it (an open canon seal's book, a page past
     * the seal's own), its rhythm in the House Script. Pages nobody has found yet come first; once every page is out, a
     * lost one can still turn up, more rarely.
     */
    @SubscribeEvent
    public static void onBossDeath(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        net.minecraft.world.entity.LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level) || !com.jams.relicforge.cast.EffectPrimitives.boss(e)) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer) && !(e.getLastHurtByMob() instanceof ServerPlayer)) return;
        MinecraftServer server = level.getServer();
        if (!canonOpen(server)) return;
        SecretWeb w = WorldSecrets.web(server);
        Set<Integer> open = WorldSecrets.openSeals(server);
        CanonFound found = found(server);
        List<int[]> fresh = new ArrayList<>(), all = new ArrayList<>();
        for (SecretWeb.Seal s : w.seals) {
            if (s.kind() != SealKind.CANON_RECIPE || !open.contains(s.id())) continue;
            List<DeepRules.Canon> book = book(server, s.id());
            for (int pg = 1; pg < book.size(); pg++) {
                all.add(new int[] {s.id(), pg});
                if (!found.found.contains(s.id() * 16 + pg)) fresh.add(new int[] {s.id(), pg});
            }
        }
        List<int[]> from = fresh.isEmpty() ? all : fresh;
        if (from.isEmpty() || level.random.nextDouble() >= (fresh.isEmpty() ? CANON_DROP_FOUND : CANON_DROP)) return;
        int[] pick = from.get(level.random.nextInt(from.size()));
        int[] blows = book(server, pick[0]).get(pick[1]).blows(), glyphs = new int[blows.length];
        for (int i = 0; i < blows.length; i++) glyphs[i] = w.script.glyph(com.jams.relicforge.core.secret.Word.digit(blows[i]));
        if (found.found.add(pick[0] * 16 + pick[1])) found.setDirty();
        e.spawnAtLocation(com.jams.relicforge.item.TornPageItem.canon(glyphs, WorldSecrets.of(server).roll()));
    }

    /**
     * A relic {@code p} just forged: if they struck a canon rhythm first, the one of its near variants that carries the
     * world's canon power (the readiness is spent either way).
     */
    public static RelicGenome canon(ServerPlayer p, RelicGenome made, IntFunction<RelicGenome> variant) {
        CompoundTag d = p.getPersistentData();
        if (!d.contains(CANON)) return made;
        int seal = d.getInt(CANON), roll = d.getInt(CANON_ROLL), page = d.getInt(CANON_PAGE);
        d.remove(CANON);
        d.remove(CANON_ROLL);
        d.remove(CANON_PAGE);
        if (roll != WorldSecrets.of(p.server).roll()) return made;
        List<DeepRules.Canon> book = book(p.server, seal);
        if (page < 0 || page >= book.size()) return made;
        String want = book.get(page).payload();
        RelicGenome out = null;
        if (made.payloads().contains(want)) out = made;
        for (int i = 0; out == null && i < DeepRules.CANON_TRIES; i++) {
            RelicGenome g = variant.apply(DeepRules.CANON_FIRST + i);
            if (g != null && g.payloads().contains(want)) out = g;
        }
        return out == null ? made : out;
    }
}
