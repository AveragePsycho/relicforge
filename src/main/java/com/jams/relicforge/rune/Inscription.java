package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.ArrayClock;
import com.jams.relicforge.core.rune.ArrayCompiler;
import com.jams.relicforge.core.rune.Awl;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.core.rune.Stroke;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * One carved block face (rf90): who cut it, its strokes in order, the relic set in it as its focus,
 * the charge poured in, and the awl it was last cut with (whose limits it keeps).
 */
public final class Inscription {
    /** The carver of every wild array (rf148, core.rune.TrapPlanner): the world itself, nobody's ally. */
    public static final UUID WILD = UUID.nameUUIDFromBytes("relicforge:wild_arrays".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    /** The carver of the Research Floor's own arrays (Jams 2026-11-02, core.secret.HouseArrays): the House. */
    public static final UUID HOUSE = UUID.nameUUIDFromBytes("relicforge:house_arrays".getBytes(java.nio.charset.StandardCharsets.UTF_8));

    public final UUID owner;
    public final List<Stroke> strokes = new ArrayList<>();
    public ItemStack focus = ItemStack.EMPTY;
    public double charge;
    public Awl awl;

    /** Its timing as it runs (rf92; not saved: a restart lets every array fire afresh). */
    public final ArrayClock clock = new ArrayClock();
    /** The entity a turret's head watches (rf94; -1 for none), as last told to clients. */
    public int watching = -1;
    /** When it last heard a signal (rf102; not saved, a signal is only heard the tick after it's sent). */
    public long heardAt = Long.MIN_VALUE;
    /** Its latch rune has the carved block powered (rf102). */
    public boolean latched;
    /** Game times its pulse_out power and kindled light run out (rf102; 0 for none). */
    public long pulseUntil, litUntil;
    /** When its ripe trigger last looked over its crops, and what it saw (rf102; it looks twice a second). */
    public long ripeLooked = Long.MIN_VALUE;
    public boolean ripeSeen;
    /** A module keystone's buffers and heat (Runeworks; null on every other face). */
    public ModuleState module;
    /** Works settings picked on its Works page (Runeworks, rf353): an Etcher's operation, an Appraise port's bar. */
    public final java.util.Map<String, String> settings = new java.util.TreeMap<>();
    /** A Split outflow's next turn (Runeworks; not saved). */
    public int turn;
    /** When it was carved, as a count kept per level (rf391): ports past their module's cap idle newest first. 0 until put. */
    public long order;
    /**
     * Its writ (a module keystone's; null until one is cut), and whether its module needs one to wake: keystones carved
     * before writs came in don't, so old works keep running (design automation/inscriptions/writs-design.md).
     */
    public Writ writ;
    public boolean needsWrit;
    /**
     * A grand work's other folios, one per wall of its frame, in the order they were begun ({@link #writ} is its crown,
     * the folio on the keystone's wall). Empty for every other face.
     */
    public final List<Writ> folios = new ArrayList<>();
    /** A grand rubbing's stencil: the writs it was taken from, laid as ghosts on the Writ page to trace (null for none). */
    public List<Writ> stencil;
    /** A port's or groove's doing this cycle, a lang key (rf391, Runeworks; not saved): moving, idle, gated or spare. */
    public String portStatus;
    private ArrayCompiler.Result compiled;
    private RuneBook compiledWith;
    private RelicGenome focusGenome;
    private boolean focusRead;

    public Inscription(UUID owner, Awl awl) {
        this.owner = owner;
        this.awl = awl;
    }

    /** Its strokes compiled against the runes loaded now (kept until it or the runes change). */
    public ArrayCompiler.Result compiled() {
        RuneBook book = RelicContent.runes();
        if (compiled == null || compiledWith != book) {
            compiled = ArrayCompiler.compile(strokes, book, awl, InscriptionService.focus(focus));
            compiledWith = book;
        }
        return compiled;
    }

    /** The focus relic's genome, or null. */
    public RelicGenome focusGenome() {
        if (!focusRead) {
            focusGenome = focus.isEmpty() ? null : RelicNbt.fromStack(focus).orElse(null);
            focusRead = true;
        }
        return focusGenome;
    }

    /** Its strokes or focus changed: compile again when next asked. */
    public void changed() {
        compiled = null;
        focusRead = false;
    }

    /** Ready to run: carved without a problem (a focus too, when its runes borrow one). */
    public boolean live() {
        ArrayCompiler.Result r = compiled();
        return !strokes.isEmpty() && r.program() != null && r.problems().isEmpty();
    }

    /** What part of a works it is (Runeworks), or null for an ordinary array (or one that doesn't compile). */
    public com.jams.relicforge.core.rune.works.Works.Role worksRole() {
        return live() ? com.jams.relicforge.core.rune.works.Works.role(compiled().program()) : null;
    }

    /** Carved by the world (a trap in a ruin), not a player: it hunts players, whatever the PvP setting. */
    public boolean wild() {
        return WILD.equals(owner);
    }

    /** Carved by the House (the Research Floor's circuits, bands, rings and plates). */
    public boolean house() {
        return HOUSE.equals(owner);
    }

    public boolean empty() {
        return strokes.isEmpty() && focus.isEmpty();
    }

    /** The strokes as the client needs them: each encoded, "|" between. */
    public String encoded() {
        return String.join("|", strokes.stream().map(Stroke::encode).toList());
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("Owner", owner);
        ListTag list = new ListTag();
        for (Stroke s : strokes) list.add(StringTag.valueOf(s.encode()));
        t.put("Strokes", list);
        if (!focus.isEmpty()) t.put("Focus", focus.save(new CompoundTag()));
        t.putDouble("Charge", charge);
        t.putInt("AwlTier", awl.tier());
        t.putInt("AwlRank", awl.rank());
        ListTag fam = new ListTag();
        for (String f : awl.families()) fam.add(StringTag.valueOf(f));
        t.put("AwlFamilies", fam);
        if (latched) t.putBoolean("Latched", true);
        if (pulseUntil != 0) t.putLong("PulseUntil", pulseUntil);
        if (litUntil != 0) t.putLong("LitUntil", litUntil);
        if (module != null && !module.isEmpty()) t.put("Works", module.save());
        if (order != 0) t.putLong("Order", order);
        if (writ != null) t.put("Writ", writ.save());
        if (needsWrit) t.putBoolean("NeedsWrit", true);
        if (!folios.isEmpty()) {
            ListTag fl = new ListTag();
            for (Writ w : folios) fl.add(w.save());
            t.put("Folios", fl);
        }
        if (stencil != null && !stencil.isEmpty()) {
            ListTag sl = new ListTag();
            for (Writ w : stencil) sl.add(w.save());
            t.put("Stencil", sl);
        }
        if (!settings.isEmpty()) {
            CompoundTag set = new CompoundTag();
            settings.forEach(set::putString);
            t.put("Settings", set);
        }
        return t;
    }

    public static Inscription load(CompoundTag t) {
        Set<String> fam = new HashSet<>();
        for (Tag f : t.getList("AwlFamilies", Tag.TAG_STRING)) fam.add(f.getAsString());
        Inscription i = new Inscription(t.getUUID("Owner"), new Awl(t.getInt("AwlTier"), t.getInt("AwlRank"), fam));
        for (Tag s : t.getList("Strokes", Tag.TAG_STRING)) {
            Stroke st = Stroke.decode(s.getAsString());
            if (st != null) i.strokes.add(st);
        }
        if (t.contains("Focus")) i.focus = ItemStack.of(t.getCompound("Focus"));
        i.charge = t.getDouble("Charge");
        i.latched = t.getBoolean("Latched");
        i.pulseUntil = t.getLong("PulseUntil");
        i.litUntil = t.getLong("LitUntil");
        if (t.contains("Works")) i.module = ModuleState.load(t.getCompound("Works"));
        i.order = t.getLong("Order");
        if (t.contains("Writ")) i.writ = Writ.load(t.getCompound("Writ"));
        i.needsWrit = t.getBoolean("NeedsWrit");
        for (Tag f : t.getList("Folios", Tag.TAG_COMPOUND)) {
            Writ w = Writ.load((CompoundTag) f);
            if (!w.strokes.isEmpty()) i.folios.add(w);
        }
        if (t.contains("Stencil")) {
            i.stencil = new ArrayList<>();
            for (Tag f : t.getList("Stencil", Tag.TAG_COMPOUND)) i.stencil.add(Writ.load((CompoundTag) f));
        }
        CompoundTag set = t.getCompound("Settings");
        for (String k : set.getAllKeys()) i.settings.put(k, set.getString(k));
        return i;
    }
}
