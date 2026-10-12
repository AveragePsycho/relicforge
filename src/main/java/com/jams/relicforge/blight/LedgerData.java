package com.jams.relicforge.blight;

import com.jams.relicforge.core.blight.ledger.Board;
import com.jams.relicforge.core.blight.ledger.Contract;
import com.jams.relicforge.core.blight.ledger.LedgerView;
import com.jams.relicforge.core.blight.ledger.QuestKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The Ledger's contracts and its book in NBT (rf228): saved by {@link Ledger}, sent to the client to draw. */
public final class LedgerData {
    private LedgerData() {}

    public static CompoundTag offer(Board.Offer o) {
        CompoundTag t = new CompoundTag();
        t.putString("Key", o.key());
        t.putString("Kind", o.kind().name());
        t.putString("Type", o.type().name());
        t.putLong("Target", o.target());
        t.putString("Dim", o.dim());
        t.putInt("X", o.x());
        t.putInt("Y", o.y());
        t.putInt("Z", o.z());
        t.putInt("Strain", o.strain());
        t.putInt("Goal", o.goal());
        t.putInt("Step", o.step());
        t.putInt("Of", o.of());
        if (!o.spec().isEmpty()) t.putString("Spec", o.spec());
        return t;
    }

    public static Board.Offer offer(CompoundTag t) {
        QuestKind k;
        Board.TargetType type;
        try {
            k = QuestKind.valueOf(t.getString("Kind"));
            type = Board.TargetType.valueOf(t.getString("Type"));
        } catch (IllegalArgumentException e) {
            return null;
        }
        return new Board.Offer(t.getString("Key"), k, type, t.getLong("Target"), t.getString("Dim"), t.getInt("X"), t.getInt("Y"), t.getInt("Z"),
                t.getInt("Strain"), Math.max(1, t.getInt("Goal")), t.getInt("Step"), t.getInt("Of"), t.getString("Spec"));
    }

    public static CompoundTag contract(Contract c) {
        CompoundTag t = offer(c.offer());
        t.putInt("Mods", c.mods());
        t.putInt("Progress", c.progress());
        t.putLong("Taken", c.taken());
        return t;
    }

    public static Contract contract(CompoundTag t) {
        Board.Offer o = offer(t);
        return o == null ? null : new Contract(o, t.getInt("Mods"), t.getInt("Progress"), t.getLong("Taken"));
    }

    public static CompoundTag unmade(LedgerView.Unmade u) {
        CompoundTag t = new CompoundTag();
        t.putString("Name", u.name());
        t.putInt("Strain", u.strain());
        t.putString("Class", u.kind());
        t.putString("Party", u.party());
        t.putLong("Day", u.day());
        return t;
    }

    public static LedgerView.Unmade unmade(CompoundTag t) {
        return new LedgerView.Unmade(t.getString("Name"), t.getInt("Strain"), t.getString("Class"), t.getString("Party"), t.getLong("Day"));
    }

    public static CompoundTag book(LedgerView.Data d) {
        CompoundTag t = new CompoundTag();
        t.putInt("Renown", d.renown());
        ListTag offers = new ListTag();
        for (Board.Offer o : d.offers()) offers.add(offer(o));
        t.put("Offers", offers);
        ListTag cs = new ListTag();
        for (Contract c : d.contracts()) cs.add(contract(c));
        t.put("Contracts", cs);
        if (d.tracked() != null) t.putString("Tracked", d.tracked());
        CompoundTag names = new CompoundTag();
        d.names().forEach(names::putString);
        t.put("Names", names);
        ListTag us = new ListTag();
        for (LedgerView.Unmade u : d.unmade()) us.add(unmade(u));
        t.put("Unmade", us);
        t.putString("Dim", d.dim());
        t.putDouble("X", d.x());
        t.putDouble("Z", d.z());
        t.putString("Source", d.source() == null ? "" : d.source());
        ListTag as = new ListTag();
        for (LedgerView.AnnexRecord r : d.annex()) {
            CompoundTag x = new CompoundTag();
            x.putInt("Tier", r.tier());
            x.putInt("Risks", r.risks());
            x.putString("Party", r.party());
            x.putLong("Day", r.day());
            as.add(x);
        }
        t.put("Annex", as);
        if (d.deepest() != null) {
            CompoundTag x = new CompoundTag();
            x.putInt("Tier", d.deepest().tier());
            x.putString("Party", d.deepest().party());
            x.putLong("Day", d.deepest().day());
            t.put("Deepest", x);
        }
        ListTag bs = new ListTag();
        for (LedgerView.Badge b : d.badges()) bs.add(badge(b));
        t.put("Badges", bs);
        return t;
    }

    /** rf292: a Department Head's name badge, for the Unmade page's row. */
    public static CompoundTag badge(LedgerView.Badge b) {
        CompoundTag x = new CompoundTag();
        x.putString("Title", b.title());
        x.putInt("Colour", b.colour());
        x.putLong("Day", b.day());
        return x;
    }

    public static LedgerView.Badge badge(CompoundTag x) {
        return new LedgerView.Badge(x.getString("Title"), x.getInt("Colour"), x.getLong("Day"));
    }

    public static LedgerView.Data book(CompoundTag t) {
        List<Board.Offer> offers = new ArrayList<>();
        for (Tag x : t.getList("Offers", Tag.TAG_COMPOUND)) {
            Board.Offer o = offer((CompoundTag) x);
            if (o != null) offers.add(o);
        }
        List<Contract> cs = new ArrayList<>();
        for (Tag x : t.getList("Contracts", Tag.TAG_COMPOUND)) {
            Contract c = contract((CompoundTag) x);
            if (c != null) cs.add(c);
        }
        Map<String, String> names = new HashMap<>();
        CompoundTag n = t.getCompound("Names");
        for (String k : n.getAllKeys()) names.put(k, n.getString(k));
        List<LedgerView.Unmade> us = new ArrayList<>();
        for (Tag x : t.getList("Unmade", Tag.TAG_COMPOUND)) us.add(unmade((CompoundTag) x));
        List<LedgerView.AnnexRecord> as = new ArrayList<>();
        for (Tag x : t.getList("Annex", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            as.add(new LedgerView.AnnexRecord(c.getInt("Tier"), c.getInt("Risks"), c.getString("Party"), c.getLong("Day")));
        }
        List<LedgerView.Badge> bs = new ArrayList<>();
        for (Tag x : t.getList("Badges", Tag.TAG_COMPOUND)) bs.add(badge((CompoundTag) x));
        return new LedgerView.Data(t.getInt("Renown"), offers, cs, t.contains("Tracked") ? t.getString("Tracked") : null, names, us,
                t.getString("Dim"), t.getDouble("X"), t.getDouble("Z"), t.getString("Source"), as,
                t.contains("Deepest") ? new LedgerView.AnnexRecord(t.getCompound("Deepest").getInt("Tier"), 0,
                        t.getCompound("Deepest").getString("Party"), t.getCompound("Deepest").getLong("Day")) : null, bs);
    }
}
