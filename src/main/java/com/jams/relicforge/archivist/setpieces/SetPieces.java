package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.core.juice.JuiceRules;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.ArchivistStageEvent;
import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.archivist.fight.FightBlocks;
import com.jams.relicforge.archivist.writing.WritingService;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import com.jams.relicforge.core.archivist.setpieces.SetPiece;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Act 3, the Return (blight/archivist-finale-design.md Act 3, W1 + W3 finished with W6): the players come back through
 * the wall carrying the Font's share, Ascend ({@link Ascension}), and win the set pieces in order, the whole server
 * together (F8 A): the {@link Fingers} (the Archivist fighting back throughout, {@link Attacks}), the {@link Wheels} and
 * the {@link Heart}, which the Recall finishes (reworked after Jams's playtest, R1-R10 A; the {@link Rim} and the
 * {@link FallingSky} only run from the test command now). Then the world moves to {@link Stage#AFTERMATH} and everyone who took part is paid, once per world.
 *
 * <p>The Return starts while the finale is {@link Stage#OPENING}, the first time someone is back inside the dish holding
 * a share of the Font with one of the blighted arms' anchors all cut beyond the wall. Its clock only runs while someone
 * is online. A boss bar carries the Archivist's Blight left across the whole Return and the set piece on.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SetPieces {
    private SetPieces() {}

    private static ServerBossEvent bar;
    /** When each player was last told a part is closed to them (server ticks), so it isn't said every swing. */
    private static final Map<UUID, Integer> TOLD = new HashMap<>();

    // ---- the clock ------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        ArchivistState s = ArchivistState.of(server);
        if (s.stage() == Stage.OPENING) {
            if (server.getTickCount() % 20 == 0 && ready(server)) ArchivistState.stage(server, Stage.RETURN);
            return;
        }
        if (s.stage() != Stage.RETURN) {
            if (bar != null) hideBar();
            return;
        }
        if (server.getPlayerList().getPlayerCount() == 0) return; // nobody online: it holds still
        ServerLevel level = server.overworld();
        ReturnData d = ReturnData.of(server);
        if (!d.begun) begin(level, d);
        d.clock++;
        if (d.clock % 20 == 0) d.setDirty();
        switch (d.piece) {
            case INSIDE -> com.jams.relicforge.archivist.inside.Boarding.tick(level, d.clock);
            case FINGERS -> {
                Fingers.tick(level, d);
                if (d.fState == Fingers.LIVE) Attacks.stareTick(level, d);
                Attacks.leanTick(level, d);
            }
            case RIM -> Rim.tick(level, d);
            case FALLING_SKY -> FallingSky.tick(level, d);
            case WHEELS -> Wheels.tick(level, d);
            case HEART -> {
                // fought in its chamber inside the sun-eye once that's open (archivist/inside/HeartFight); else out here
                if (!com.jams.relicforge.archivist.inside.HeartFight.inside(server)) Heart.tick(level, d);
            }
        }
        if (d.clock % 20 == 0) updateBar(level, d);
    }

    /** Whether the Return can start: someone back in the dish with a share of the Font, and an arm's threads all cut. */
    static boolean ready(MinecraftServer server) {
        boolean loose = false;
        for (int a = 0; a < 4 && !loose; a++) loose = Beyond.armLoose(server, a);
        if (!loose) return false;
        for (ServerPlayer p : server.overworld().players()) {
            if (!p.isSpectator() && Beyond.share(server, p.getUUID()) >= ReturnRules.MIN_TO_ASCEND) return true;
        }
        return false;
    }

    static void begin(ServerLevel level, ReturnData d) {
        d.begun = true;
        d.piece = SetPiece.INSIDE;
        d.pieceAt = d.clock;
        d.setDirty();
        start(level, d, SetPiece.INSIDE);
    }

    /** Sets {@code piece} going. */
    static void start(ServerLevel level, ReturnData d, SetPiece piece) {
        d.piece = piece;
        d.pieceAt = d.clock;
        d.setDirty();
        // the Heart names its own forms as they come (HeartFight.banner)
        Component name = piece == SetPiece.HEART ? null : Component.translatable("archivist.relicforge.return.name." + piece.id());
        for (ServerPlayer p : level.players()) {
            if (name != null) Juice.banner(p, name, null, 0xFFE9A8, "banner");
            level.playSound(null, p.blockPosition(), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 0.6f, 0.5f);
        }
        switch (piece) {
            case INSIDE -> {}
            case FINGERS -> Fingers.start(level, d);
            case RIM -> Rim.start(level, d);
            case FALLING_SKY -> FallingSky.start(level, d);
            case WHEELS -> Wheels.start(level, d);
            case HEART -> Heart.start(level, d);
        }
        updateBar(level, d);
    }

    /**
     * The set piece on is won: everyone near enough counts as having taken part and gets a fresh draw of the Font's share,
     * and the next one starts (or, after the Heart, the fight ends).
     */
    static void won(ServerLevel level, ReturnData d, double siteX, double siteZ) {
        SetPiece was = d.piece;
        MinecraftServer server = level.getServer();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            if (Math.hypot(p.getX() - siteX, p.getZ() - siteZ) < 400 || Ascension.ascended(p)) tookPart(p);
            if (d.took.contains(p.getUUID())) {
                ArchivistState.addShare(server, p.getUUID(), (float) ReturnRules.SHARE_PER_PIECE);
                Beyond.sync(p);
            }
            level.playSound(null, p.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 1f, 0.7f);
        }
        SetPiece next = was.next();
        if (next == null) finish(level, d);
        else start(level, d, next);
    }

    /**
     * Ring one's spoke inward opened (inside the Archivist): the piece is won by everyone inside or who boarded. Rings two
     * and three come next build; until then the Heart follows.
     */
    public static void insideWon(MinecraftServer server) {
        ReturnData d = ReturnData.of(server);
        if (ArchivistState.of(server).stage() != Stage.RETURN || d.piece != SetPiece.INSIDE) return;
        for (ServerPlayer p : com.jams.relicforge.archivist.inside.Inside.players(server)) tookPart(p);
        ArchivistState s = ArchivistState.of(server);
        won(server.overworld(), d, s.tearX(), s.tearZ());
    }

    /** The Heart was broken in its chamber inside the sun-eye: everyone inside took part, and the Return is won. */
    public static void heartWon(MinecraftServer server) {
        ReturnData d = ReturnData.of(server);
        if (ArchivistState.of(server).stage() != Stage.RETURN || d.piece != SetPiece.HEART) return;
        for (ServerPlayer p : com.jams.relicforge.archivist.inside.Inside.players(server)) tookPart(p);
        ArchivistState s = ArchivistState.of(server);
        won(server.overworld(), d, s.tearX(), s.tearZ());
    }

    /** Every Finding any player of this server has been paid (the Recall's measure). */
    public static long findings(MinecraftServer server) {
        return Heart.findings(server.overworld());
    }

    /** What's left of the Heart, 1 to 0: in its chamber inside, or out here. */
    static float heartLeft(ServerLevel level, ReturnData d) {
        MinecraftServer server = level.getServer();
        return com.jams.relicforge.archivist.inside.HeartFight.inside(server) ? com.jams.relicforge.archivist.inside.HeartFight.left(server)
                : Heart.progress(level, d);
    }

    /** The Recall went home: the Blight comes off it all at once and the fight is over (Act 4 follows). */
    static void finish(ServerLevel level, ReturnData d) {
        MinecraftServer server = level.getServer();
        ArchivistState s = ArchivistState.of(server);
        // the Blight falls upward out through the peel
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, s.tearX() + 0.5, level.getMaxBuildHeight() - 40, s.tearZ() + 0.5, 600, 40, 30, 40, 0.4);
        for (ServerPlayer p : level.players()) {
            level.playSound(null, p.blockPosition(), ArchivistSounds.SEAL_SLEEP, SoundSource.MASTER, 1f, 0.5f);
            level.playSound(null, p.blockPosition(), SoundEvents.ENDER_DRAGON_DEATH, SoundSource.HOSTILE, 0.4f, 0.6f);
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Juice.banner(p, Component.translatable("archivist.relicforge.return.banner_cured"), null, 0x8FD8FF, "banner");
        }
        for (int a = 0; a < 4; a++) {
            if (!d.freed(a)) {
                d.freedMask |= 1 << a;
                ArchivistState.freeArm(server);
            }
        }
        d.setDirty();
        ArchivistState.stage(server, Stage.AFTERMATH);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) reward(p, d);
    }

    /** Pays {@code p} the fight's rewards if they took part and haven't been paid in this world. */
    static void reward(ServerPlayer p, ReturnData d) {
        if (!d.took.contains(p.getUUID())) return;
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "beyond/archivist");
        if (!ArchivistState.markRewarded(p.server, p.getUUID())) return;
        WritingService.reward(p);
    }

    /**
     * Audit 2026-10-25 (P1, Q4 A): {@code p}, who didn't fight the Return, did a boss deed worth a Discovery or better in
     * the world after it: once, one Ink and one Vellum (WritingService.lateReward). Those who fought it are paid in full
     * (above, on login if they missed the end), and never again here.
     */
    public static void lateDeed(ServerPlayer p) {
        if (!ArchivistState.of(p.server).stage().atLeast(Stage.AFTERMATH)) return;
        if (ReturnData.of(p.server).took.contains(p.getUUID())) return;
        if (!ArchivistState.markRewarded(p.server, p.getUUID())) return;
        WritingService.lateReward(p);
    }

    // ---- who took part --------------------------------------------------------------------------------------------

    /** {@code p} did something for the fight (hurt a part, Ascended, was there when a set piece was won). */
    public static void tookPart(ServerPlayer p) {
        ReturnData d = ReturnData.of(p.server);
        if (d.took.add(p.getUUID())) d.setDirty();
    }

    /** {@code p} hit a part that can't be hurt yet: said why, now and then. */
    static void closed(ServerPlayer p, ArchivistPart part) {
        int now = p.server.getTickCount();
        Integer last = TOLD.get(p.getUUID());
        if (last != null && now - last < 60) return;
        TOLD.put(p.getUUID(), now);
        String why = switch (part.kind()) {
            case ArchivistPart.WRIST -> "wrist";
            case ArchivistPart.SEAM -> "seam";
            case ArchivistPart.LIMB -> "limb";
            case ArchivistPart.EYE -> "eye";
            case ArchivistPart.HEART -> "heart";
            case ArchivistPart.SOCKET -> "socket";
            default -> "closed";
        };
        Juice.refused(p, -1, JuiceRules.Refusal.OTHER);
    }

    /** A part was broken. */
    static void partDied(ServerLevel level, ArchivistPart part) {
        if (ArchivistState.of(level.getServer()).stage() != Stage.RETURN) return;
        ReturnData d = ReturnData.of(level.getServer());
        switch (part.kind()) {
            case ArchivistPart.SEAM -> Fingers.seamBroken(level, d, part);
            case ArchivistPart.SOCKET -> Attacks.eyeStruck(level, d, part);
            case ArchivistPart.CLIMBER -> Rim.climberKilled(level, d, part);
            case ArchivistPart.EYE -> Wheels.eyeOpened(level, d, part);
            case ArchivistPart.HEART -> Heart.broken(level, d, part);
            default -> {}
        }
    }

    // ---- parts ----------------------------------------------------------------------------------------------------

    /** Every part alive, looked up once a tick (the level's whole entity list is walked to find them). */
    private static final List<ArchivistPart> CACHE = new ArrayList<>();
    private static long cachedAt = Long.MIN_VALUE;

    static List<ArchivistPart> parts(ServerLevel level, int kind) {
        if (cachedAt != level.getGameTime()) {
            CACHE.clear();
            for (Entity e : level.getEntities(SetPieceContent.PART.get(), p -> true)) CACHE.add((ArchivistPart) e);
            cachedAt = level.getGameTime();
        }
        List<ArchivistPart> out = new ArrayList<>();
        for (ArchivistPart p : CACHE) if (p.kind() == kind && p.isAlive() && !p.isRemoved()) out.add(p);
        return out;
    }

    @Nullable
    static ArchivistPart part(ServerLevel level, int kind, int index) {
        for (ArchivistPart p : parts(level, kind)) if (p.index() == index) return p;
        return null;
    }

    static ArchivistPart spawn(ServerLevel level, int kind, int index, float health, double x, double y, double z) {
        ArchivistPart p = new ArchivistPart(SetPieceContent.PART.get(), level).setup(kind, index, health);
        p.moveTo(x, y, z, 0, 0);
        FightBlocks.mark(p);
        level.addFreshEntity(p);
        if (cachedAt == level.getGameTime()) CACHE.add(p);
        return p;
    }

    /** Every part of one kind let go (or every part at all, for -1). */
    static void clear(ServerLevel level, int kind) {
        for (Entity e : level.getEntities(SetPieceContent.PART.get(), p -> kind < 0 || p.kind() == kind)) e.discard();
    }

    /** How near the tear a player must be to count toward a piece's scaling. */
    static final double FIGHTING_NEAR = 400;

    /**
     * Who the pieces scale by (audit P12, finding 20): players fighting, in the overworld within {@link #FIGHTING_NEAR}
     * of the tear (or Ascended), not everyone online; AFK players elsewhere and other dimensions don't count. At least 1.
     */
    static int online(ServerLevel level) {
        ArchivistState s = ArchivistState.of(level.getServer());
        int n = 0;
        for (ServerPlayer p : here(level)) {
            if (Ascension.ascended(p) || Math.hypot(p.getX() - s.tearX(), p.getZ() - s.tearZ()) < FIGHTING_NEAR) n++;
        }
        return Math.max(1, n);
    }

    /** Players in the overworld, not watching. */
    static List<ServerPlayer> here(ServerLevel level) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && p.isAlive()) out.add(p);
        return out;
    }

    // ---- the boss bar ---------------------------------------------------------------------------------------------

    static void updateBar(ServerLevel level, ReturnData d) {
        if (bar == null) {
            bar = new ServerBossEvent(Component.translatable("archivist.relicforge.return.bar"), BossEvent.BossBarColor.YELLOW,
                    BossEvent.BossBarOverlay.NOTCHED_10);
            bar.setDarkenScreen(false);
        }
        // the Archivist's Blight, one bar for the whole Return (R1A); the piece on under its name
        float left = blight(level, d);
        bar.setName(Component.translatable("archivist.relicforge.return.bar_blight", Math.round(left * 100),
                Component.translatable("archivist.relicforge.return.name." + d.piece.id())));
        bar.setProgress(Math.max(0, Math.min(1, left)));
        bar.setColor(d.piece == SetPiece.HEART ? BossEvent.BossBarColor.RED : BossEvent.BossBarColor.YELLOW);
        // everyone in the dish or inside the Archivist sees it; nobody elsewhere does
        for (ServerPlayer p : List.copyOf(bar.getPlayers())) {
            if (p.level() != level && !com.jams.relicforge.archivist.inside.Inside.in(p.level()) || p.hasDisconnected()) bar.removePlayer(p);
        }
        for (ServerPlayer p : level.players()) bar.addPlayer(p);
        for (ServerPlayer p : com.jams.relicforge.archivist.inside.Inside.players(level.getServer())) bar.addPlayer(p);
        Ascension.syncAll(level.getServer());
    }

    /** The Archivist's Blight left, 1 to 0. */
    static float blight(ServerLevel level, ReturnData d) {
        float done = d.piece == SetPiece.HEART ? 1 - heartLeft(level, d) : progress(level, d);
        return ReturnRules.blight(d.piece, done);
    }

    /** How far the piece on has come, 0 to 1. */
    static float progress(ServerLevel level, ReturnData d) {
        return switch (d.piece) {
            case INSIDE -> com.jams.relicforge.archivist.inside.InsideCommands.progress(level.getServer());
            case FINGERS -> Fingers.progress(d);
            case RIM -> (float) d.meter;
            case FALLING_SKY -> FallingSky.progress(level, d);
            case WHEELS -> Wheels.progress(d);
            case HEART -> heartLeft(level, d);
        };
    }

    static void hideBar() {
        if (bar != null) bar.removeAllPlayers();
        bar = null;
    }

    // ---- events ---------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onStage(ArchivistStageEvent event) {
        MinecraftServer server = event.server();
        ServerLevel level = server.overworld();
        ReturnData d = ReturnData.of(server);
        if (event.to() == Stage.RETURN && !event.from().atLeast(Stage.RETURN)) {
            Fingers.unbuild(level, d);
            clear(level, -1);
            clearLoose(level);
            d.reset();
            return;
        }
        if (event.to() != Stage.RETURN) {
            Ascension.descendAll(server);
            Fingers.unbuild(level, d);
            Attacks.strandCheck(level);
            clear(level, -1);
            clearLoose(level);
            for (Entity e : level.getEntities(SetPieceContent.CORE.get(), c -> true)) e.discard();
            hideBar();
            // the fight thrown back to before the Return (a test command): forget it
            if (!event.to().atLeast(Stage.AFTERMATH) && d.begun) d.reset();
            Wheels.clear();
            Ascension.syncAll(server);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        if (ArchivistState.of(p.server).stage().atLeast(Stage.AFTERMATH)) reward(p, ReturnData.of(p.server));
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        bar = null;
        TOLD.clear();
        CACHE.clear();
        cachedAt = Long.MIN_VALUE;
        Ascension.clear();
        Wheels.clear();
        Fingers.clear();
        Attacks.clear();
        Carry.clear();
    }

    /** The motes and shoulder seats lying about. */
    static void clearLoose(ServerLevel level) {
        for (Entity e : level.getEntities(SetPieceContent.MOTE.get(), m -> true)) e.discard();
        for (Entity e : level.getEntities(SetPieceContent.SEAT.get(), m -> true)) {
            e.ejectPassengers();
            e.discard();
        }
    }

    /** How much of what lands a part takes: a parried finger's seams take double. */
    static float takes(ArchivistPart part) {
        if (part.kind() != ArchivistPart.SEAM || part.level().isClientSide) return 1;
        ReturnData d = ReturnData.of(part.level().getServer());
        return d.piece == SetPiece.FINGERS && Attacks.staggered(d) ? ReturnRules.STAGGER_TAKES : 1;
    }
}
