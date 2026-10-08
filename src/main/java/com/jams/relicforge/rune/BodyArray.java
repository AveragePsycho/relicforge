package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.ArrayCompiler;
import com.jams.relicforge.core.rune.Awl;
import com.jams.relicforge.core.rune.Focus;
import com.jams.relicforge.core.rune.Ground;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.item.RelicNbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * An array carved into a body (armour and flesh awling): into a piece of armour (kept on the item, so it
 * goes wherever the piece goes) or into a living body (kept on the creature, lost when it dies). Like a
 * carved face ({@link Inscription}): who cut it, its strokes, the relic set in it and its charge (armour only;
 * flesh bleeds instead), and the awl it was last cut with.
 */
public final class BodyArray {
    /** Where it lives: the armour piece's tag element, or the creature's persistent data. */
    public static final String TAG = "RelicforgeRunes";

    public UUID owner;
    public final List<Stroke> strokes = new ArrayList<>();
    public ItemStack focus = ItemStack.EMPTY;
    public double charge;
    public Awl awl;
    /** The focus's colour (worked out when it's set, so clients can draw it without reading the relic). */
    public int color;

    private ArrayCompiler.Result compiled;
    private Ground compiledFor;
    private RuneBook compiledWith;
    private RelicGenome genome;
    private boolean genomeRead;

    public BodyArray(UUID owner, Awl awl) {
        this.owner = owner;
        this.awl = awl;
    }

    public boolean empty() {
        return strokes.isEmpty() && focus.isEmpty();
    }

    public ArrayCompiler.Result compiled(Ground ground) {
        RuneBook book = RelicContent.runes();
        if (compiled == null || compiledFor != ground || compiledWith != book) {
            compiled = ArrayCompiler.compile(strokes, book, awl, focusInfo(), ground);
            compiledFor = ground;
            compiledWith = book;
        }
        return compiled;
    }

    public boolean live(Ground ground) {
        ArrayCompiler.Result r = compiled(ground);
        return !strokes.isEmpty() && r.program() != null;
    }

    @Nullable
    public Focus focusInfo() {
        return focus.isEmpty() ? null : InscriptionService.focus(focus);
    }

    @Nullable
    public RelicGenome genome() {
        if (!genomeRead) {
            genome = focus.isEmpty() ? null : RelicNbt.fromStack(focus).orElse(null);
            genomeRead = true;
        }
        return genome;
    }

    public String encoded() {
        return String.join("|", strokes.stream().map(Stroke::encode).toList());
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("Owner", owner);
        t.putString("Strokes", encoded());
        if (!focus.isEmpty()) t.put("Focus", focus.save(new CompoundTag()));
        if (charge > 0) t.putDouble("Charge", charge);
        if (color != 0) t.putInt("Color", color);
        t.putInt("AwlTier", awl.tier());
        t.putInt("AwlRank", awl.rank());
        ListTag fam = new ListTag();
        for (String f : awl.families()) fam.add(StringTag.valueOf(f));
        t.put("AwlFamilies", fam);
        return t;
    }

    @Nullable
    public static BodyArray load(@Nullable CompoundTag t) {
        if (t == null || !t.hasUUID("Owner")) return null;
        Set<String> fam = new HashSet<>();
        for (Tag f : t.getList("AwlFamilies", Tag.TAG_STRING)) fam.add(f.getAsString());
        BodyArray a = new BodyArray(t.getUUID("Owner"), new Awl(t.getInt("AwlTier"), t.getInt("AwlRank"), fam));
        a.strokes.addAll(strokes(t.getString("Strokes")));
        if (t.contains("Focus")) a.focus = ItemStack.of(t.getCompound("Focus"));
        a.charge = t.getDouble("Charge");
        a.color = t.getInt("Color");
        return a;
    }

    /** Strokes encoded "|" between, as saved and as clients get them. */
    public static List<Stroke> strokes(String encoded) {
        List<Stroke> out = new ArrayList<>();
        if (encoded == null || encoded.isEmpty()) return out;
        for (String s : encoded.split("\\|")) {
            Stroke st = Stroke.decode(s);
            if (st != null) out.add(st);
        }
        return out;
    }
}
