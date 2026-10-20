package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.archivist.inside.cells.Cell;
import com.jams.relicforge.archivist.inside.cells.CellContent;
import com.jams.relicforge.archivist.inside.heart.HeartContent;
import com.jams.relicforge.archivist.inside.heart.HeartCues;
import com.jams.relicforge.archivist.inside.heart.HeartTendril;
import com.jams.relicforge.archivist.inside.heart.TheHeart;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.HeartPlan;
import com.jams.relicforge.core.archivist.inside.HeartProgress;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.RingProgress;
import com.jams.relicforge.core.archivist.inside.cells.CellMix;
import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

import static com.jams.relicforge.core.archivist.inside.Bands.HEART_R;
import static com.jams.relicforge.core.archivist.inside.Bands.HEART_X;
import static com.jams.relicforge.core.archivist.inside.Bands.HEART_Z;
import static com.jams.relicforge.core.archivist.inside.RingPlan.FLOOR;

/**
 * The Heart's fight in its chamber inside the sun-eye (blight/archivist-inside-design.md H4 again, three forms; H5A, H7A),
 * as the server runs it: its state is {@link InsideState#heart}. It begins when the first player comes into the chamber
 * once ring three's spoke is open. Form 1, the Root: the Heart hangs caged and six tendrils slam the floor; pour Font into
 * the six ledge batteries and each full one fires its lance at the cage, or cut the tendrils at their blooms, and it
 * falls. Form 2, the Fallen, fought at player size (a full ledge's lance stuns it). At a quarter of its health the Recall
 * goes off: strong enough, it ends the fight; weaker, the last stand, where all six ledges full at once end it. Gold
 * spawners left standing on the rings send gold cells in to help (H5A); the vault drips blighted ones in (they leave
 * Font when killed). Won, the Return is won ({@code SetPieces.heartWon}) and everyone is set down (H7A).
 */
public final class HeartFight {
    private HeartFight() {}

    /** The chamber's box, for finding what's in it. */
    static final AABB ROOM = new AABB(HEART_X - HEART_R - 2, FLOOR - 4, HEART_Z - HEART_R - 2,
            HEART_X + HEART_R + 3, FLOOR + Bands.HEART_HIGH + 2, HEART_Z + HEART_R + 3);
    /** How close to a ledge battery a pour has to land. */
    static final double POUR_NEAR = 3.2;

    /** Whether the Heart is fought in here: the chamber is open and ring three's spoke is (else the Heart is outside). */
    public static boolean inside(MinecraftServer server) {
        return Chamber.OPEN && InsideState.of(server).three.spokeOpen;
    }

    /** What's left of the fight, 1 to 0 (as the Return's bar reads the Heart). */
    public static float left(MinecraftServer server) {
        InsideState s = InsideState.of(server);
        ServerLevel level = Inside.level(server);
        TheHeart h = level == null ? null : heart(level);
        float hp = h == null ? 1 : h.getHealth() / h.getMaxHealth();
        return 1 - s.heart.progress(Math.max(1, Inside.onRing(server, 4).size()), hp);
    }

    /** Players in the chamber now (the fight scales by them). */
    public static int players(MinecraftServer server) {
        return Math.max(1, Inside.onRing(server, 4).size());
    }

    static boolean allowed(InsideState s) {
        return Chamber.trial || Chamber.OPEN && s.three.spokeOpen;
    }

    // ---- ticking ----------------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server, ServerLevel level, InsideState s, List<ServerPlayer> inside) {
        HeartProgress h = s.heart;
        List<ServerPlayer> here = new ArrayList<>();
        for (ServerPlayer p : inside) if (Chamber.on(p) && !p.isSpectator()) here.add(p);
        if (h.form == HeartProgress.NONE) {
            if (!here.isEmpty() && allowed(s)) begin(server, level, s, here.size());
            return;
        }
        if (!h.running()) {
            // won: the room settles back flush at its own pace
            if (s.time % 2 == 0) HeartRoom.settle(level, s);
            return;
        }
        if (here.isEmpty()) return;
        int n = here.size();
        h.tick();
        if (h.form == HeartProgress.LAST && s.time % 20 == 0) refresh(level, s);
        TheHeart heart = heart(level);
        if (s.time % 20 == 0) heart = keep(server, level, s, heart, n);
        if (heart == null) return;
        switch (h.form) {
            case HeartProgress.ROOT -> {
                if (h.bars < HeartPlan.BARS) {
                    breaking(server, level, s, heart);
                } else {
                    for (int i = 0; i < HeartProgress.RIBS; i++) if (h.full(i)) lanceCage(server, level, s, heart, i, n);
                    if (h.rootBroken(n)) breakCage(server, level, s, heart);
                }
            }
            case HeartProgress.FALLEN -> {
                for (int i = 0; i < HeartProgress.RIBS; i++) if (h.full(i)) lanceFallen(level, s, heart, i);
                if (heart.isAlive() && heart.getHealth() <= heart.getMaxHealth() * HeartProgress.RECALL_AT) recall(server, level, s, heart);
            }
            case HeartProgress.LAST -> {
                if (h.allFull()) finale(server, level, s, heart);
            }
            default -> {}
        }
        HeartRoom.tick(server, level, s, here, heart);
        if (s.time % 10 == 0) {
            for (int i = 0; i < HeartProgress.RIBS; i++) if (h.ledgeLevel(i) >= 2) HeartCues.ledgeHum(level, i, h.ledgeLevel(i));
        }
        if (s.time % HeartProgress.HELP_EVERY == 0) help(server, level, here);
        if (s.time % HeartProgress.DRIP_EVERY == 0 && h.form != HeartProgress.LAST) drip(level, here);
    }

    static void begin(MinecraftServer server, ServerLevel level, InsideState s, int n) {
        HeartProgress h = s.heart;
        boolean moved = h.arena.unsettled();
        h.reset();
        if (moved) HeartRoom.redrawAll(level);
        h.enter(HeartProgress.ROOT, s.time);
        s.setDirty();
        clear(level);
        spawnHeart(server, level, s, n);
        for (int i = 0; i < HeartProgress.RIBS; i++) spawnTendril(level, i, n);
        refresh(level, s);
        tellChamber(server, Component.translatable("message.relicforge.inside.heart_root"));
        banner(server, "root", 0x9B5CFF);
        for (ServerPlayer p : Inside.onRing(server, 4)) {
            level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 2f, 0.5f);
            level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 3f, 0.4f);
        }
    }

    /** Puts back a Heart or tendril that's gone missing (unloaded, or let go by a command) as the fight stands. */
    @Nullable
    static TheHeart keep(MinecraftServer server, ServerLevel level, InsideState s, @Nullable TheHeart heart, int n) {
        HeartProgress h = s.heart;
        if (heart == null) heart = spawnHeart(server, level, s, n);
        if (h.form == HeartProgress.ROOT) {
            boolean[] have = new boolean[HeartProgress.RIBS];
            for (HeartTendril t : tendrils(level)) if (t.rib() >= 0 && t.rib() < HeartProgress.RIBS) have[t.rib()] = true;
            for (int i = 0; i < HeartProgress.RIBS; i++) if (!have[i] && !h.cut(i)) spawnTendril(level, i, n);
        }
        return heart;
    }

    @Nullable
    static TheHeart spawnHeart(MinecraftServer server, ServerLevel level, InsideState s, int n) {
        ArchivistState a = ArchivistState.of(server);
        float max = HeartProgress.fallenHealth(n, ArchivistState.ANCHORS - a.anchorsCutCount());
        TheHeart heart = TheHeart.spawnCaged(level, HEART_X + 0.5, FLOOR + HeartPlan.HANG, HEART_Z + 0.5, max);
        if (heart == null) return null;
        HeartProgress h = s.heart;
        if (h.form >= HeartProgress.FALLEN) heart.fall();
        if (h.form == HeartProgress.LAST) {
            heart.setHealth(Math.max(1, max * ReturnRules.afterRecall(h.recallStrength)));
            heart.lastStand();
        }
        return heart;
    }

    /** Where rib i's tendril roots: the cage's foot, toward its rib. */
    public static Vec3 tendrilBase(int i) {
        double a = HeartPlan.ribAngle(i);
        return new Vec3(HEART_X + 0.5 + Math.cos(a) * HeartPlan.CAGE_R, FLOOR + HeartPlan.CAGE_LO, HEART_Z + 0.5 + Math.sin(a) * HeartPlan.CAGE_R);
    }

    static void spawnTendril(ServerLevel level, int i, int n) {
        HeartTendril t = HeartTendril.spawn(level, i, tendrilBase(i));
        if (t != null) {
            t.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(HeartProgress.bloom(n));
            t.setHealth(t.getMaxHealth());
        }
    }

    /** Where rib i's Font lance stands: the ledge's lip, aimed in. */
    public static Vec3 lanceAt(int i) {
        double a = HeartPlan.ribAngle(i), r = HEART_R - HeartPlan.LEDGE_DEEP + 1;
        return new Vec3(HEART_X + 0.5 + Math.cos(a) * r, HeartPlan.LEDGE_STAND + 0.5, HEART_Z + 0.5 + Math.sin(a) * r);
    }

    /** A lance's beam, from its ledge to {@code to}. */
    static void beam(ServerLevel level, Vec3 from, Vec3 to) {
        InsideCues.lance(level, from, to);
        HeartCues.lanceScar(level, from, to);
        level.playSound(null, BlockPos.containing(from), SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 3f, 1.4f);
        level.playSound(null, BlockPos.containing(to), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 2f, 0.7f);
    }

    static Vec3 middle(TheHeart heart) {
        return heart.position().add(0, heart.getBbHeight() * 0.5, 0);
    }

    /** Form 1: a full ledge's lance strikes the cage. */
    static void lanceCage(MinecraftServer server, ServerLevel level, InsideState s, TheHeart heart, int i, int n) {
        HeartProgress h = s.heart;
        h.fire(i);
        h.cracks++;
        s.setDirty();
        Vec3 from = lanceAt(i);
        beam(level, from, middle(heart));
        heart.lance(0, from);
        level.playSound(null, heart.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 3f, 0.4f);
        tellChamber(server, Component.translatable("message.relicforge.inside.heart_cage_cracks", i + 1, Math.min(h.cracks, HeartProgress.cageNeeds(n)),
                HeartProgress.cageNeeds(n)));
        refresh(level, s);
    }

    /** Form 2: a full ledge's lance strikes the Fallen, hurting and stunning it. */
    static void lanceFallen(ServerLevel level, InsideState s, TheHeart heart, int i) {
        s.heart.fire(i);
        s.setDirty();
        Vec3 from = lanceAt(i);
        beam(level, from, middle(heart));
        heart.lance(heart.getMaxHealth() * HeartProgress.LANCE_HURT, from);
        refresh(level, s);
    }

    /** Form 1 is broken: the tendrils wither and the cage's bars begin to snap, one every few ticks (P5A). */
    static void breakCage(MinecraftServer server, ServerLevel level, InsideState s, TheHeart heart) {
        HeartProgress h = s.heart;
        for (HeartTendril t : tendrils(level)) {
            InsideCues.tendrilDeath(level, t.position());
            t.discard();
        }
        java.util.Arrays.fill(h.ledge, 0);
        h.bars = HeartPlan.BARS;
        s.setDirty();
        snapBar(level, s);
        for (ServerPlayer p : Inside.onRing(server, 4)) level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 2f, 0.4f);
        tellChamber(server, Component.translatable("message.relicforge.inside.heart_cage_breaking"));
    }

    /** The cage breaking: another bar snaps every five ticks; with the last, the Heart falls. */
    static void breaking(MinecraftServer server, ServerLevel level, InsideState s, TheHeart heart) {
        if (s.time % 5 != 0) return;
        if (s.heart.bars > 0) snapBar(level, s);
        if (s.heart.bars <= 0) fall(server, level, s, heart);
    }

    /** One bar of the cage snaps: chips, a crack of light, a clang carried across the hall. */
    static void snapBar(ServerLevel level, InsideState s) {
        HeartProgress h = s.heart;
        int k = HeartPlan.barSnapping(h.bars);
        h.bars--;
        s.setDirty();
        double a = (double) k / HeartPlan.BARS * Math.PI * 2;
        Vec3 at = new Vec3(HEART_X + 0.5 + Math.cos(a) * HeartPlan.CAGE_R, FLOOR + (HeartPlan.CAGE_LO + HeartPlan.CAGE_HI) * 0.5,
                HEART_Z + 0.5 + Math.sin(a) * HeartPlan.CAGE_R);
        HeartCues.barSnap(level, at, net.minecraft.world.level.block.Block.getId(InsideChunkGenerator.state(com.jams.relicforge.core.archivist.inside.InsidePlan.Fill.CRUST, 1)));
        level.playSound(null, BlockPos.containing(at), SoundEvents.CHAIN_BREAK, SoundSource.HOSTILE, 4f, 0.5f);
        level.playSound(null, BlockPos.containing(at), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 3f, 0.4f + 0.05f * h.bars);
        refresh(level, s);
    }

    /** Form 1 is over: the tendrils wither, the cage's bars are gone, and the Heart falls onto the iris. */
    static void fall(MinecraftServer server, ServerLevel level, InsideState s, TheHeart heart) {
        HeartProgress h = s.heart;
        h.enter(HeartProgress.FALLEN, s.time);
        java.util.Arrays.fill(h.ledge, 0);
        s.setDirty();
        for (HeartTendril t : tendrils(level)) {
            InsideCues.tendrilDeath(level, t.position());
            t.discard();
        }
        h.bars = 0;
        heart.fall();
        refresh(level, s);
        for (ServerPlayer p : Inside.onRing(server, 4)) level.playSound(null, p.blockPosition(), SoundEvents.WITHER_BREAK_BLOCK, SoundSource.HOSTILE, 2f, 0.5f);
        tellChamber(server, Component.translatable("message.relicforge.inside.heart_fallen"));
        banner(server, "fallen", 0xF6C35A);
    }

    /** At a quarter of its health: every Finding the server's players were paid, given back to it (W6). */
    static void recall(MinecraftServer server, ServerLevel level, InsideState s, TheHeart heart) {
        HeartProgress h = s.heart;
        long found = com.jams.relicforge.archivist.setpieces.SetPieces.findings(server);
        int strength = ReturnRules.recallStrength(found);
        h.recallStrength = strength;
        s.setDirty();
        Vec3 c = middle(heart);
        InsideCues.recall(level, c);
        for (ServerPlayer p : Inside.onRing(server, 4)) level.playSound(null, p.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.MASTER, 1f, 0.5f);
        tellChamber(server, Component.translatable("archivist.relicforge.return.recall", found, strength));
        float left = ReturnRules.afterRecall(strength);
        if (left <= 0) {
            heart.hurt(level.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
            if (h.running()) won(server, level, s);
            return;
        }
        heart.setHealth(Math.min(heart.getHealth(), Math.max(1, heart.getMaxHealth() * left)));
        h.enter(HeartProgress.LAST, s.time);
        java.util.Arrays.fill(h.ledge, 0);
        heart.lastStand(true);
        HeartRoom.lastStand(level);
        refresh(level, s);
        tellChamber(server, Component.translatable("message.relicforge.inside.heart_last_stand"));
        banner(server, "last", 0x2FC9D8);
    }

    /** The last stand: all six ledges full at once, and all six lances fire together. */
    static void finale(MinecraftServer server, ServerLevel level, InsideState s, TheHeart heart) {
        Vec3 c = middle(heart);
        for (int i = 0; i < HeartProgress.RIBS; i++) {
            s.heart.fire(i);
            beam(level, lanceAt(i), c);
        }
        s.setDirty();
        InsideCues.finale(level, c);
        Vec3[] from = new Vec3[HeartProgress.RIBS];
        for (int i = 0; i < HeartProgress.RIBS; i++) from[i] = lanceAt(i);
        HeartCues.finale(level, c, from);
        heart.hurt(level.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
        if (s.heart.running()) won(server, level, s);
    }

    /** The Heart is broken: the Return is won, and everyone is set down by the tear (H7A). */
    static void won(MinecraftServer server, ServerLevel level, InsideState s) {
        s.heart.enter(HeartProgress.WON, s.time);
        s.setDirty();
        for (Entity e : level.getEntities((Entity) null, ROOM, e -> e instanceof HeartTendril)) e.discard();
        refresh(level, s);
        tellChamber(server, Component.translatable("message.relicforge.inside.heart_broken"));
        for (ServerPlayer p : Inside.onRing(server, 4)) level.playSound(null, p.blockPosition(), SoundEvents.ENDER_DRAGON_DEATH, SoundSource.HOSTILE, 0.6f, 0.6f);
        if (ArchivistState.of(server).stage() == Stage.RETURN) com.jams.relicforge.archivist.setpieces.SetPieces.heartWon(server);
    }

    // ---- what its creatures tell it ---------------------------------------------------------------------------------

    /** The Heart died (whatever killed it). */
    public static void heartDied(TheHeart heart) {
        if (!(heart.level() instanceof ServerLevel level) || !Inside.in(level)) return;
        InsideState s = InsideState.of(level.getServer());
        if (!s.heart.running()) return;
        won(level.getServer(), level, s);
    }

    /** A tendril was severed at its bloom. */
    public static void tendrilCut(HeartTendril t) {
        if (!(t.level() instanceof ServerLevel level) || !Inside.in(level)) return;
        MinecraftServer server = level.getServer();
        InsideState s = InsideState.of(server);
        HeartProgress h = s.heart;
        if (h.form != HeartProgress.ROOT || t.rib() < 0 || t.rib() >= HeartProgress.RIBS || h.cut(t.rib())) return;
        h.cutMask |= 1 << t.rib();
        s.setDirty();
        level.playSound(null, t.blockPosition(), SoundEvents.WARDEN_DEATH, SoundSource.HOSTILE, 2f, 0.6f);
        tellChamber(server, Component.translatable("message.relicforge.inside.heart_tendril_cut", h.cutCount(), HeartProgress.RIBS));
    }

    /** A tendril slammed rib {@code rib}'s ledge: some of its charge spills. */
    public static void ledgeStruck(ServerLevel level, int rib) {
        if (!Inside.in(level) || rib < 0 || rib >= HeartProgress.RIBS) return;
        InsideState s = InsideState.of(level.getServer());
        if (!s.heart.running() || s.heart.ledge[rib] <= 0) return;
        s.heart.spill(rib);
        s.setDirty();
        refresh(level, s);
    }

    /** The current form (HeartProgress.NONE .. WON), for the creatures to read. */
    public static int form(MinecraftServer server) {
        return InsideState.of(server).heart.form;
    }

    // ---- pouring ----------------------------------------------------------------------------------------------------

    /** Rib i whose ledge battery {@code pos} is part of, or -1. */
    static int ledgeAt(BlockPos pos) {
        if (pos.getY() < HeartPlan.LEDGE_STAND - 1 || pos.getY() > HeartPlan.LEDGE_STAND + 4) return -1;
        for (int i = 0; i < HeartProgress.RIBS; i++) {
            double[] c = HeartPlan.cell(i);
            if (Math.hypot(pos.getX() + 0.5 - c[0], pos.getZ() + 0.5 - c[1]) <= POUR_NEAR) return i;
        }
        return -1;
    }

    /** {@code p} pours at {@code pos} in the chamber. True if it was a ledge battery. */
    static boolean pour(ServerPlayer p, BlockPos pos) {
        int i = ledgeAt(pos);
        if (i < 0) return false;
        MinecraftServer server = p.server;
        InsideState s = InsideState.of(server);
        HeartProgress h = s.heart;
        if (!h.running()) {
            p.displayClientMessage(Component.translatable("message.relicforge.inside.ledge_asleep"), true);
            return true;
        }
        double have = Beyond.share(server, p.getUUID());
        if (have <= 1e-6) {
            if (server.getTickCount() % 10 < 4) p.displayClientMessage(Component.translatable("message.relicforge.inside.no_font"), true);
            return true;
        }
        int was = h.ledgeLevel(i);
        double used = h.pour(i, Math.min(have, InsideRules.POUR));
        if (used <= 0) {
            p.displayClientMessage(Component.translatable("message.relicforge.inside.ledge_full"), true);
            return true;
        }
        Beyond.spendShare(p, used);
        com.jams.relicforge.archivist.setpieces.SetPieces.tookPart(p);
        s.setDirty();
        Pouring.beam(p.serverLevel(), p, pos);
        p.displayClientMessage(Component.translatable(h.form == HeartProgress.LAST ? "message.relicforge.inside.poured_ledge_last" : "message.relicforge.inside.poured_ledge",
                (int) Math.round(h.ledge[i] * 100), h.fullCount(), HeartProgress.RIBS), true);
        if (h.ledgeLevel(i) != was) refresh(p.serverLevel(), s);
        return true;
    }

    // ---- help and pressure ------------------------------------------------------------------------------------------

    /** Gold spawners left on the rings: each may send a gold cell in to help (H5A). */
    static int goldSpawners(InsideState s) {
        int n = 0;
        for (RingProgress g : new RingProgress[] {s.progress, s.stacks, s.three}) for (boolean b : g.spawnerClean) if (b) n++;
        return n;
    }

    static void help(MinecraftServer server, ServerLevel level, List<ServerPlayer> here) {
        InsideState s = InsideState.of(server);
        int cap = Math.min(HeartProgress.HELP_CAP, goldSpawners(s));
        if (cap <= 0) return;
        int gold = 0;
        for (Entity e : level.getEntities((Entity) null, ROOM, e -> e instanceof Cell c && c.isAlive() && c.gold())) gold++;
        if (gold >= cap) return;
        Cell c = cell(level, level.random.nextBoolean() ? CellMix.Kind.LANCER : CellMix.Kind.SWARMER, true);
        if (c != null && gold == 0) tellChamber(server, Component.translatable("message.relicforge.inside.heart_help"));
    }

    static void drip(ServerLevel level, List<ServerPlayer> here) {
        int blighted = 0;
        for (Entity e : level.getEntities((Entity) null, ROOM, e -> e instanceof Cell c && c.isAlive() && !c.gold())) blighted++;
        if (blighted >= HeartProgress.dripCap(here.size())) return;
        double r = level.random.nextDouble();
        cell(level, r < 0.6 ? CellMix.Kind.SWARMER : r < 0.85 ? CellMix.Kind.LANCER : CellMix.Kind.MARKER, false);
    }

    /** A cell come into the chamber at the foot of its wall, between two ribs. */
    @Nullable
    static Cell cell(ServerLevel level, CellMix.Kind kind, boolean gold) {
        Cell c = CellContent.type(kind).create(level);
        if (c == null) return null;
        RandomSource r = level.random;
        int gap = r.nextInt(HeartProgress.RIBS);
        double a = HeartPlan.ribAngle(gap) + Math.PI / HeartProgress.RIBS + (r.nextDouble() - 0.5) * 0.3;
        double rr = HEART_R - 6 - r.nextDouble() * 6;
        double x = HEART_X + 0.5 + Math.cos(a) * rr, z = HEART_Z + 0.5 + Math.sin(a) * rr;
        boolean flies = kind == CellMix.Kind.MARKER || kind == CellMix.Kind.MENDER;
        c.moveTo(x, FLOOR + 1 + (flies ? 1.5 : 0), z, r.nextFloat() * 360f, 0);
        if (!level.noCollision(c)) {
            c.discard();
            return null;
        }
        c.setGold(gold);
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(c.blockPosition()), MobSpawnType.MOB_SUMMONED, null, null);
        if (!level.addFreshEntity(c)) return null;
        InsideCues.cellSpawn(level, c, gold ? InsideCues.GOLD : InsideCues.SCULK);
        return c;
    }

    // ---- finding and redrawing --------------------------------------------------------------------------------------

    @Nullable
    static TheHeart heart(ServerLevel level) {
        for (TheHeart h : level.getEntities(HeartContent.HEART.get(), ROOM, e -> e.isAlive())) return h;
        return null;
    }

    static List<HeartTendril> tendrils(ServerLevel level) {
        return level.getEntities(HeartContent.TENDRIL.get(), ROOM, e -> e.isAlive());
    }

    /** The Heart and its tendrils let go (the fight reset, or begins again). */
    static void clear(ServerLevel level) {
        for (Entity e : level.getEntities((Entity) null, ROOM, e -> e instanceof TheHeart || e instanceof HeartTendril)) e.discard();
    }

    /** Redraws the ledges and the cage as the fight stands. */
    static void refresh(ServerLevel level, InsideState s) {
        s.publish();
        for (int i = 0; i < HeartProgress.RIBS; i++) {
            double[] c = HeartPlan.cell(i);
            int x = (int) Math.floor(c[0]), z = (int) Math.floor(c[1]);
            InsideWork.restampHeart(level, x - 4, z - 4, x + 4, z + 4, HeartPlan.LEDGE_STAND - 1, HeartPlan.LEDGE_STAND + 4);
            Vec3 l = lanceAt(i);
            InsideWork.restampHeart(level, (int) Math.floor(l.x) - 2, (int) Math.floor(l.z) - 2, (int) Math.floor(l.x) + 2, (int) Math.floor(l.z) + 2,
                    HeartPlan.LEDGE_STAND - 1, HeartPlan.LEDGE_STAND + 1);
        }
        int cr = HeartPlan.CAGE_R + 2;
        InsideWork.restampHeart(level, HEART_X - cr, HEART_Z - cr, HEART_X + cr, HEART_Z + cr, FLOOR + HeartPlan.CAGE_LO - 1, FLOOR + HeartPlan.CAGE_HI);
    }

    /** A form's title across the screen of everyone in the chamber (the juice pass's banner), its name and a line under it. */
    static void banner(MinecraftServer server, String form, int rgb) {
        Component title = Component.translatable("message.relicforge.inside.heart_banner_" + form);
        Component line = Component.translatable("message.relicforge.inside.heart_banner_" + form + "_line");
        for (ServerPlayer p : Inside.onRing(server, 4)) com.jams.relicforge.juice.Juice.banner(p, title, line, rgb, "banner");
    }

    // ---- what the room and its creatures read ----------------------------------------------------------------------

    /** Tendrils cut so far (the rest grow quicker for each). */
    public static int cutCount(MinecraftServer server) {
        return InsideState.of(server).heart.cutCount();
    }

    /** Rib i's ledge battery charge, 0..1. */
    public static double ledgeCharge(MinecraftServer server, int rib) {
        HeartProgress h = InsideState.of(server).heart;
        return rib < 0 || rib >= HeartProgress.RIBS ? 0 : h.ledge[rib];
    }

    /** Whether the cage stands whole (not breaking). */
    public static boolean cageWhole(MinecraftServer server) {
        return InsideState.of(server).heart.bars >= HeartPlan.BARS;
    }

    static void tellChamber(MinecraftServer server, Component c) {
        for (ServerPlayer p : Inside.players(server)) p.displayClientMessage(c, false);
    }
}
