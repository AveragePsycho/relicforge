package com.jams.relicforge.secret;

import com.jams.relicforge.core.secret.Evidence;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * A player's Casebook (secrets design, "The Casebook"): the evidence cards they have seen, kept in their player data
 * (seasons: the "what a player has learned" section, PlayerKeys KNOWLEDGE). It fills itself; the only tell is the soft
 * scratch of a pencil and, the first time, the notebook turning up in their pack.
 */
public final class Casebook {
    private Casebook() {}

    static final String KEY = "relicforge_casebook";
    /** Whether they have been handed their first Casebook. */
    static final String GIVEN = "relicforge_casebook_given";
    /**
     * Jams 2026-11-03: cards pinned from the Casebook to a board leave it (so what's left is what's new). Their keys stay
     * here so seeing the same thing again doesn't file it back in, or pay its Finding twice: "key|1" firsthand, "key|0" not.
     */
    static final String FILED = "relicforge_casebook_filed";
    /** Most filed keys remembered (the oldest go first). */
    static final int MOST_FILED = 1024;
    /** Final review Q3 A: service pins, one per seal opened with you there: kind ordinal x 65536 + the secret's roll. */
    static final String PINS = "relicforge_service_pins";
    /** Most cards one Casebook keeps (the oldest yellowed ones go first). */
    static final int MOST = 400;
    /** Most cards of one label that aren't clues (one level's plaques, say). */
    static final int PER_LABEL = 24;

    public static List<Evidence> cards(ServerPlayer p) {
        List<Evidence> out = new ArrayList<>();
        int roll = WorldSecrets.of(p.server).roll();
        SecretWeb w = null;
        for (Tag t : p.getPersistentData().getList(KEY, Tag.TAG_COMPOUND)) {
            Evidence e = read((CompoundTag) t);
            // Final review Q1 A: a card seen before stamps were drawn takes its seal's stamp (this secret's cards only).
            if (e.stamp() < 0 && e.clue() >= 0 && e.roll() == roll) {
                if (w == null) w = WorldSecrets.web(p.server);
                e = e.stamped(com.jams.relicforge.core.secret.SealStamps.ofClue(w, e.clue()));
            }
            out.add(e);
        }
        return out;
    }

    private static void save(ServerPlayer p, List<Evidence> cards) {
        ListTag l = new ListTag();
        for (Evidence e : cards) l.add(write(e));
        p.getPersistentData().put(KEY, l);
    }

    /**
     * {@code p} saw {@code e} with their own eyes: a new card, or a secondhand one made firsthand. False if they already
     * had it firsthand.
     */
    public static boolean witness(ServerPlayer p, Evidence e) {
        Evidence seen = e.firsthand(p.getGameProfile().getName());
        boolean added = add(p, seen, true);
        if (added) com.jams.relicforge.journey.Journeys.touch(p, "casebook");
        return added;
    }

    /** {@code p} copied {@code e} off a board: secondhand, unless they have it already (taking it back counts too). */
    public static boolean copy(ServerPlayer p, Evidence e) {
        unfile(p, e.key());
        return add(p, e.secondhand(), false);
    }

    /**
     * Jams 2026-11-03: {@code p} took {@code e} out of a board's drawer: back in their Casebook, firsthand if it was
     * theirs firsthand, else secondhand.
     */
    public static void takeBack(ServerPlayer p, Evidence e) {
        unfile(p, e.key());
        boolean mine = e.firsthand() && e.finder().equals(p.getGameProfile().getName());
        if (mine) add(p, e, true);
        else add(p, e.secondhand(), false);
    }

    /** {@code p} pinned card {@code index} of their Casebook to a board: it leaves the book, remembered as filed. */
    public static void file(ServerPlayer p, int index) {
        List<Evidence> cards = cards(p);
        if (index < 0 || index >= cards.size()) return;
        Evidence e = cards.remove(index);
        save(p, cards);
        unfile(p, e.key());
        ListTag filed = p.getPersistentData().getList(FILED, Tag.TAG_STRING);
        filed.add(net.minecraft.nbt.StringTag.valueOf(e.key() + "|" + (e.firsthand() ? 1 : 0)));
        while (filed.size() > MOST_FILED) filed.remove(0);
        p.getPersistentData().put(FILED, filed);
    }

    /** Whether {@code key} was filed away (firsthand, when {@code firsthand}). */
    static boolean filed(ServerPlayer p, String key, boolean firsthand) {
        for (Tag t : p.getPersistentData().getList(FILED, Tag.TAG_STRING)) {
            String s = t.getAsString();
            if (s.equals(key + "|1") || !firsthand && s.equals(key + "|0")) return true;
        }
        return false;
    }

    private static void unfile(ServerPlayer p, String key) {
        ListTag filed = p.getPersistentData().getList(FILED, Tag.TAG_STRING);
        filed.removeIf(t -> t.getAsString().startsWith(key + "|"));
        p.getPersistentData().put(FILED, filed);
    }

    private static boolean add(ServerPlayer p, Evidence e, boolean firsthand) {
        // Filed on a board already: seeing it again doesn't put it back (a firsthand sighting of a filed copy does).
        if (filed(p, e.key(), firsthand)) return false;
        if (firsthand) unfile(p, e.key());
        List<Evidence> cards = cards(p);
        String k = e.key();
        for (int i = 0; i < cards.size(); i++) {
            Evidence c = cards.get(i);
            if (!c.key().equals(k)) continue;
            if (c.firsthand() || !firsthand) return false;
            cards.set(i, e);
            save(p, cards);
            scratch(p);
            return true;
        }
        cards.add(e);
        // Plain evidence (plaques, pages) keeps only the newest few of each label, so plaques can't bury the clues.
        if (e.clue() < 0) {
            int same = 0;
            for (Evidence c : cards) if (c.clue() < 0 && c.label().equals(e.label())) same++;
            for (int i = 0; i < cards.size() && same > PER_LABEL; i++) {
                if (cards.get(i).clue() < 0 && cards.get(i).label().equals(e.label())) { cards.remove(i--); same--; }
            }
        }
        int roll = WorldSecrets.of(p.server).roll();
        while (cards.size() > MOST) {
            int old = -1;
            for (int i = 0; i < cards.size() && old < 0; i++) if (cards.get(i).roll() != roll) old = i;
            cards.remove(Math.max(0, old));
        }
        save(p, cards);
        scratch(p);
        hand(p);
        if (firsthand) WorldSecrets.record(p.server, e);
        return true;
    }

    /** The one tell a card went in: a pencil scratching, to them alone. */
    private static void scratch(ServerPlayer p) {
        p.playNotifySound(SoundEvents.VILLAGER_WORK_CARTOGRAPHER, SoundSource.PLAYERS, 0.35f, 1.6f);
    }

    /** Their first card puts a Casebook in their pack (once; a lost one is crafted). */
    private static void hand(ServerPlayer p) {
        CompoundTag d = p.getPersistentData();
        if (d.getBoolean(GIVEN)) return;
        d.putBoolean(GIVEN, true);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "incidents/root");   // step 9: the building's file on you
        ItemStack book = new ItemStack(ModItems.CASEBOOK.get());
        if (!p.getInventory().add(book)) p.drop(book, false);
    }

    /** A clue of the world's secret, seen. */
    public static boolean witnessClue(ServerPlayer p, int clue) {
        return witnessClue(p, clue, null);
    }

    /** As {@link #witnessClue(ServerPlayer, int)}, as written on its carrier (a loud one shows more; null: as rolled). */
    public static boolean witnessClue(ServerPlayer p, int clue, @javax.annotation.Nullable int[] shown) {
        SecretWeb w = WorldSecrets.web(p.server);
        if (clue < 0 || clue >= w.clues.size()) return false;
        SecretWeb.Clue c = w.clues.get(clue);
        int[] glyphs = shown != null && shown.length == w.glyphs(c).length ? shown : w.glyphs(c);
        boolean firsthand = true;
        for (Evidence e : cards(p)) if (e.clue() == clue && e.roll() == WorldSecrets.of(p.server).roll() && e.firsthand()) firsthand = false;
        if (filed(p, "c" + WorldSecrets.of(p.server).roll() + ":" + clue, true)) firsthand = false;   // pinned up already
        if (firsthand) finding(p, w, c);
        SurveyStakes.read(p.server, w, clue);   // final review Q2 A: a Place line's stake goes up
        return witness(p, new Evidence(Evidence.of(c.carrier()), clue, WorldSecrets.of(p.server).roll(), glyphs,
                c.carrier().name().toLowerCase(java.util.Locale.ROOT), true, "", com.jams.relicforge.core.secret.SealStamps.ofClue(w, clue)));
    }

    /**
     * Step 9 (S10 A): firsthand still matters. A clue seen with your own eyes is a small Finding; one whose seal is
     * already open (walking the trail behind those who opened it) is a bigger one, "unseal".
     */
    private static void finding(ServerPlayer p, SecretWeb w, SecretWeb.Clue c) {
        SecretWeb.Seal seal = w.seals.get(w.facts.get(c.fact()).seal());
        boolean open = WorldSecrets.openSeals(p.server).contains(seal.id());
        String kind = seal.kind().name().toLowerCase(java.util.Locale.ROOT);
        java.util.Set<com.jams.relicforge.core.research.Qualifier> qs = java.util.EnumSet.noneOf(com.jams.relicforge.core.research.Qualifier.class);
        java.util.Set<String> tags = new java.util.LinkedHashSet<>(java.util.Set.of("secret"));
        com.jams.relicforge.research.ResearchEvents.snapshot(p, qs, tags, false);
        com.jams.relicforge.research.Research.observe(p, new com.jams.relicforge.core.research.Deed(com.jams.relicforge.core.research.Verb.ACHIEVE,
                open ? "unseal:" + kind : "clue:" + kind, open ? "a seal's trail, walked" : "a clue of the building",
                open ? 20 + 10 * seal.kind().layer : 6 + 4 * seal.kind().layer, -1, com.jams.relicforge.research.Research.level(p), qs, tags, 1, 1));
    }

    /**
     * Final review 3: the one who works a line out gets something for it, not only whoever stands by when its seal
     * gives. A Fact answered (keyed, knocked or done) is a Finding for whoever answered it.
     */
    public static void answered(ServerPlayer p, SecretWeb w, SecretWeb.Fact f) {
        SecretWeb.Seal seal = w.seals.get(f.seal());
        deed(p, "line:" + seal.kind().name().toLowerCase(java.util.Locale.ROOT) + ":" + f.id(), "a line of the building, answered",
                12 + 8 * seal.kind().layer);
    }

    /** Final review 3: glyphs inked into a board's Key (three right at once) are a Finding for whoever wrote the last. */
    public static void inked(ServerPlayer p, int glyphs) {
        // One subject per secret: a second board's Key inking the same glyphs again pays less each time (the Dossier's repeats).
        deed(p, "key:" + WorldSecrets.of(p.server).roll(), "the building's script, read",
                8 * glyphs);
    }

    private static void deed(ServerPlayer p, String id, String what, int worth) {
        java.util.Set<com.jams.relicforge.core.research.Qualifier> qs = java.util.EnumSet.noneOf(com.jams.relicforge.core.research.Qualifier.class);
        java.util.Set<String> tags = new java.util.LinkedHashSet<>(java.util.Set.of("secret"));
        com.jams.relicforge.research.ResearchEvents.snapshot(p, qs, tags, false);
        com.jams.relicforge.research.Research.observe(p, new com.jams.relicforge.core.research.Deed(com.jams.relicforge.core.research.Verb.ACHIEVE,
                id, what, worth, -1, com.jams.relicforge.research.Research.level(p), qs, tags, 1, 1));
    }

    /**
     * Final review Q3 A: {@code p} stood there when {@code kind}'s seal gave under secret {@code roll}: a brass service
     * pin on the Casebook's cover, kept for good (an older season's is tarnished). One per seal kind per secret.
     */
    public static void pin(ServerPlayer p, com.jams.relicforge.core.secret.SealKind kind, int roll) {
        int v = pinValue(kind.ordinal(), roll);
        int[] have = pins(p);
        for (int h : have) if (h == v) return;
        int[] out = java.util.Arrays.copyOf(have, have.length + 1);
        out[have.length] = v;
        p.getPersistentData().putIntArray(PINS, out);
        p.playNotifySound(SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.5f, 1.4f);
    }

    public static int[] pins(ServerPlayer p) {
        return p.getPersistentData().getIntArray(PINS);
    }

    /** A pin's stored value; {@link #pinKind}/{@link #pinRoll} take it apart. */
    public static int pinValue(int kind, int roll) {
        return kind * 65536 + (roll & 0xFFFF);
    }

    public static int pinKind(int v) {
        return v / 65536;
    }

    public static int pinRoll(int v) {
        return v % 65536;
    }

    // --- NBT and the wire --------------------------------------------------------------------------

    public static CompoundTag write(Evidence e) {
        CompoundTag t = new CompoundTag();
        t.putString("Kind", e.kind().name());
        t.putInt("Clue", e.clue());
        t.putInt("Roll", e.roll());
        t.putIntArray("Glyphs", e.glyphs());
        t.putString("Label", e.label());
        t.putBoolean("First", e.firsthand());
        t.putString("Finder", e.finder());
        if (e.stamp() >= 0) t.putInt("Stamp", e.stamp());
        return t;
    }

    public static Evidence read(CompoundTag t) {
        Evidence.Kind k;
        try {
            k = Evidence.Kind.valueOf(t.getString("Kind"));
        } catch (IllegalArgumentException ex) {
            k = Evidence.Kind.PAGE;
        }
        return new Evidence(k, t.getInt("Clue"), t.getInt("Roll"), t.getIntArray("Glyphs"), t.getString("Label"),
                t.getBoolean("First"), t.getString("Finder"), t.contains("Stamp") ? t.getInt("Stamp") : -1);
    }

    public static void encode(Evidence e, FriendlyByteBuf buf) {
        buf.writeByte(e.kind().ordinal());
        buf.writeVarInt(e.clue() + 1);
        buf.writeVarInt(e.roll());
        buf.writeVarIntArray(e.glyphs());
        buf.writeUtf(e.label(), 64);
        buf.writeBoolean(e.firsthand());
        buf.writeUtf(e.finder(), 32);
        buf.writeVarInt(e.stamp() + 1);
    }

    public static Evidence decode(FriendlyByteBuf buf) {
        Evidence.Kind k = Evidence.Kind.values()[Math.floorMod(buf.readByte(), Evidence.Kind.values().length)];
        int clue = buf.readVarInt() - 1, roll = buf.readVarInt();
        int[] g = buf.readVarIntArray(32);
        String label = buf.readUtf(64);
        boolean first = buf.readBoolean();
        String finder = buf.readUtf(32);
        return new Evidence(k, clue, roll, g, label, first, finder, buf.readVarInt() - 1);
    }
}
