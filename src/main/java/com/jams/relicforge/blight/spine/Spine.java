package com.jams.relicforge.blight.spine;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.HiveGrowth;
import com.jams.relicforge.core.blight.spine.SpineRules;
import com.jams.relicforge.core.blight.spine.Step;
import com.jams.relicforge.core.party.CrewRules;
import com.jams.relicforge.core.research.Deed;
import com.jams.relicforge.core.research.Verb;
import com.jams.relicforge.party.Crews;
import com.jams.relicforge.stats.StatService;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The mid-game spine (project files midgame/midgame-gap-brainstorm.md, G1-G13 all A): each player's own firsts, Mutant
 * to Annex, kept server-wide in the overworld's data. "Personal in what it counts, shared in what it shows": a first
 * counts for every Crew-mate present when it happens (P1b, the presence rule research already uses), and a Crew-mate
 * who already had it is paid as a mentor (F4). Other features keep free-form firsts here too ({@link #firsts}).
 */
public final class Spine extends SavedData {
    private static final String NAME = RelicForge.MODID + "_spine";

    /** One player's book: the steps they've taken, their other firsts, and their Reprisal (step 2). */
    /** No position kept. */
    static final long NONE = Long.MIN_VALUE;

    static final class Book {
        final EnumSet<Step> steps = EnumSet.noneOf(Step.class);
        final Set<String> firsts = new HashSet<>();
        int reprisal;
        /** Tone-down T6: the last overworld Heart they broke, and where their Summons grows ({@link #NONE}: none). */
        long lastHeart = NONE, summons = NONE;
        /** When their Summons grew (game time; audit P12: it withers after {@code BlightPace.SUMMONS_WAITS}). */
        long summonsAt;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            ListTag s = new ListTag();
            for (Step st : steps) s.add(StringTag.valueOf(st.id()));
            t.put("Steps", s);
            ListTag f = new ListTag();
            for (String k : firsts) f.add(StringTag.valueOf(k));
            t.put("Firsts", f);
            t.putInt("Reprisal", reprisal);
            if (lastHeart != NONE) t.putLong("LastHeart", lastHeart);
            if (summons != NONE) t.putLong("Summons", summons);
            if (summons != NONE) t.putLong("SummonsAt", summonsAt);
            return t;
        }

        static Book load(CompoundTag t) {
            Book b = new Book();
            for (Tag s : t.getList("Steps", Tag.TAG_STRING)) {
                Step st = Step.byId(s.getAsString());
                if (st != null) b.steps.add(st);
            }
            for (Tag f : t.getList("Firsts", Tag.TAG_STRING)) b.firsts.add(f.getAsString());
            b.reprisal = t.getInt("Reprisal");
            if (t.contains("LastHeart")) b.lastHeart = t.getLong("LastHeart");
            if (t.contains("Summons")) b.summons = t.getLong("Summons");
            b.summonsAt = t.getLong("SummonsAt"); // saved before: 0, its clock starts at its next look
            return b;
        }
    }

    private final Map<UUID, Book> books = new HashMap<>();
    /** The Crews' threads in the sky (A1'), kept with the books (see {@link SpineThreads}). */
    final List<SpineThreads.Thread> threads = new ArrayList<>();
    int nextThread;

    public static Spine of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Spine::load, Spine::new, NAME);
    }

    /** Season wipe: takes {@code id}'s spine book out as it saves (empty with none); threads they followed come down. */
    public CompoundTag seasonTake(UUID id) {
        Book b = books.remove(id);
        threads.removeIf(t -> t.members.contains(id));
        setDirty();
        SpineSync.dirty();
        return b == null ? new CompoundTag() : b.save();
    }

    /** Season undo: puts back a book {@link #seasonTake} took. */
    public void seasonGive(UUID id, CompoundTag t) {
        if (t.isEmpty()) return;
        books.put(id, Book.load(t));
        setDirty();
        SpineSync.dirty();
    }

    Book book(UUID id) {
        return books.computeIfAbsent(id, k -> new Book());
    }

    private static Spine load(CompoundTag t) {
        Spine s = new Spine();
        CompoundTag b = t.getCompound("Books");
        for (String k : b.getAllKeys()) {
            try {
                s.books.put(UUID.fromString(k), Book.load(b.getCompound(k)));
            } catch (IllegalArgumentException ignored) {
                // not a player id: skip it
            }
        }
        for (Tag th : t.getList("Threads", Tag.TAG_COMPOUND)) s.threads.add(SpineThreads.Thread.load((CompoundTag) th));
        s.nextThread = t.getInt("NextThread");
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        CompoundTag b = new CompoundTag();
        books.forEach((k, v) -> b.put(k.toString(), v.save()));
        t.put("Books", b);
        ListTag l = new ListTag();
        for (SpineThreads.Thread th : threads) l.add(th.save());
        t.put("Threads", l);
        t.putInt("NextThread", nextThread);
        return t;
    }

    // --- who is present (P1b) -------------------------------------------------------------------------------------

    /**
     * Who shares something {@code actor} did at {@code at}: them, and their Crew-mates on the same level within the
     * Crew share range (the rule research already uses for kills). Just {@code actor} with no Crew.
     */
    public static List<ServerPlayer> present(ServerPlayer actor, Vec3 at) {
        return Crews.near(actor, at, CrewRules.SHARE_RANGE);
    }

    /** {@link #present(ServerPlayer, Vec3)} for several actors (everyone who struck it), each once. */
    public static List<ServerPlayer> present(Collection<ServerPlayer> actors, Vec3 at) {
        Set<ServerPlayer> out = new LinkedHashSet<>();
        for (ServerPlayer a : actors) out.addAll(present(a, at));
        return new ArrayList<>(out);
    }

    /** Each of {@code players} and their Crew-mates near them where they stand, each once. */
    public static List<ServerPlayer> presentAround(Collection<ServerPlayer> players) {
        Set<ServerPlayer> out = new LinkedHashSet<>();
        for (ServerPlayer a : players) out.addAll(present(a, a.position()));
        return new ArrayList<>(out);
    }

    // --- firsts ---------------------------------------------------------------------------------------------------

    public static boolean has(ServerPlayer p, Step step) {
        Book b = of(p.server).books.get(p.getUUID());
        return b != null && b.steps.contains(step);
    }

    /** {@code p}'s steps so far (a copy). */
    public static Set<Step> steps(ServerPlayer p) {
        Book b = of(p.server).books.get(p.getUUID());
        return b == null ? EnumSet.noneOf(Step.class) : EnumSet.copyOf(b.steps);
    }

    /**
     * {@code step} happened with {@code present} there: it's marked for each of them who hadn't taken it, and those are
     * returned (in order). Crew-mates present who had it already and are clearly further along are paid as mentors (F4).
     */
    public static List<ServerPlayer> reach(List<ServerPlayer> present, Step step) {
        List<ServerPlayer> fresh = new ArrayList<>();
        if (present.isEmpty()) return fresh;
        Spine s = of(present.get(0).server);
        for (ServerPlayer p : present) if (s.book(p.getUUID()).steps.add(step)) fresh.add(p);
        if (fresh.isEmpty()) return fresh;
        s.setDirty();
        // Guide pass (2026-10-27): the spine's own firsts in the binder (the thread in the sky writes the strain crowns page).
        String adv = step == Step.AWOKEN ? "ledger/awoken" : step == Step.COURIER ? "ledger/courier" : null;
        if (adv != null) for (ServerPlayer p : fresh) com.jams.relicforge.advancement.CodeAdvancements.award(p, adv);
        for (ServerPlayer m : present) {
            if (fresh.contains(m)) continue;
            int ml = level(m);
            for (ServerPlayer n : fresh) {
                if (!Crews.of(m.server).same(m.getUUID(), n.getUUID()) || !SpineRules.mentors(ml, level(n))) continue;
                mentor(m, step);
            }
        }
        return fresh;
    }

    /** A free-form first ({@code key}, e.g. "head:lobby") for each of {@code present}: those it was new for, marked. */
    public static List<ServerPlayer> firsts(List<ServerPlayer> present, String key) {
        List<ServerPlayer> fresh = new ArrayList<>();
        if (present.isEmpty()) return fresh;
        Spine s = of(present.get(0).server);
        for (ServerPlayer p : present) if (s.book(p.getUUID()).firsts.add(key)) fresh.add(p);
        if (!fresh.isEmpty()) s.setDirty();
        return fresh;
    }

    /** {@link #firsts} for one player: whether {@code key} was new for them (it's marked now). */
    public static boolean first(ServerPlayer p, String key) {
        return !firsts(List.of(p), key).isEmpty();
    }

    /**
     * Whether a Breach Gate takes {@code p}'s key (H1): they've struck a Courier or been there when a Hegemon was unmade,
     * or have been through a Breach (or did either before the spine kept track: the advancements).
     */
    public static boolean attuned(ServerPlayer p) {
        Set<Step> s = steps(p);
        if (s.contains(Step.COURIER) || s.contains(Step.HEGEMON) || s.contains(Step.BREACH)) return true;
        return com.jams.relicforge.advancement.CodeAdvancements.has(p, "hegemon") || com.jams.relicforge.advancement.CodeAdvancements.has(p, "annex");
    }

    /** A player's level for the spine: the Blight's (Paragon levels count past 60). */
    public static int level(ServerPlayer p) {
        return HiveGrowth.level(StatService.xp(p));
    }

    private static void mentor(ServerPlayer m, Step step) {
        com.jams.relicforge.blight.Ledger.earnRenown(m, SpineRules.mentorRenown(step));
        com.jams.relicforge.research.Research.observe(m, new Deed(Verb.MENTOR, "mentor:" + step.id(), SpineRules.mentorWords(step),
                4 + SpineRules.mentorRenown(step) * 2, -1, com.jams.relicforge.research.Research.level(m),
                EnumSet.noneOf(com.jams.relicforge.core.research.Qualifier.class), new LinkedHashSet<>(Set.of("blight", "crew")), 1, 1));
    }

    // --- Reprisal (B1', step 2) -----------------------------------------------------------------------------------

    static int reprisal(MinecraftServer server, UUID id) {
        Book b = of(server).books.get(id);
        return b == null ? 0 : b.reprisal;
    }

    static void setReprisal(MinecraftServer server, UUID id, int v) {
        Spine s = of(server);
        s.book(id).reprisal = Math.max(0, v);
        s.setDirty();
    }

    // --- the Summons (tone-down T6) --------------------------------------------------------------------------------

    static long lastHeart(MinecraftServer server, UUID id) {
        Book b = of(server).books.get(id);
        return b == null ? NONE : b.lastHeart;
    }

    static void setLastHeart(MinecraftServer server, UUID id, long pos) {
        Spine s = of(server);
        s.book(id).lastHeart = pos;
        s.setDirty();
    }

    static long summons(MinecraftServer server, UUID id) {
        Book b = of(server).books.get(id);
        return b == null ? NONE : b.summons;
    }

    static void setSummons(MinecraftServer server, UUID id, long pos) {
        setSummons(server, id, pos, server.overworld().getGameTime());
    }

    /** Their Summons is at {@code pos} (or {@link #NONE}), grown at game time {@code at}. */
    static void setSummons(MinecraftServer server, UUID id, long pos, long at) {
        Spine s = of(server);
        Book b = s.book(id);
        if (b.summons != pos || b.summonsAt <= 0) b.summonsAt = pos == NONE ? 0 : at;
        b.summons = pos;
        s.setDirty();
    }

    static long summonsAt(MinecraftServer server, UUID id) {
        Book b = of(server).books.get(id);
        return b == null ? 0 : b.summonsAt;
    }

    /** Everyone whose Summons is at {@code pos}. */
    static List<UUID> summoned(MinecraftServer server, long pos) {
        List<UUID> out = new ArrayList<>();
        of(server).books.forEach((k, v) -> {
            if (v.summons == pos) out.add(k);
        });
        return out;
    }
}
