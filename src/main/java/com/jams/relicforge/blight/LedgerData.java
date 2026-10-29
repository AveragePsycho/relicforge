package com.jams.relicforge.blight;

import com.jams.relicforge.core.blight.ledger.Board;
import com.jams.relicforge.core.blight.ledger.Contract;
import com.jams.relicforge.core.blight.ledger.LedgerView;
import com.jams.relicforge.core.blight.ledger.QuestKind;
import com.jams.relicforge.core.research.Finding;
import com.jams.relicforge.core.research.ResearchPage;
import com.jams.relicforge.core.research.Title;
import com.jams.relicforge.research.ResearchData;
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
        t.put("Research", research(d.research()));
        t.put("Journal", journal(d.journal()));
        ListTag tr = new ListTag();
        for (LedgerView.Transcended x : d.transcended()) {
            CompoundTag e = new CompoundTag();
            e.putString("Relic", x.relic());
            e.putString("Bearer", x.bearer());
            ListTag ch = new ListTag();
            for (String n : x.chorus()) ch.add(net.minecraft.nbt.StringTag.valueOf(n));
            e.put("Chorus", ch);
            e.putLong("Day", x.day());
            tr.add(e);
        }
        t.put("Transcended", tr);
        t.put("Leaves", leaves(d.leaves()));
        ListTag hs = new ListTag();
        for (LedgerView.Hall h : d.halls()) {
            CompoundTag e = new CompoundTag();
            e.putString("Name", h.name());
            e.putInt("Season", h.season());
            ListTag ls = new ListTag();
            for (String l : h.lines()) ls.add(net.minecraft.nbt.StringTag.valueOf(l));
            e.put("Lines", ls);
            hs.add(e);
        }
        t.put("Halls", hs);
        return t;
    }

    /** New Leaf: the Pages tab. */
    private static CompoundTag leaves(com.jams.relicforge.core.leaf.LeafPage l) {
        CompoundTag t = new CompoundTag();
        t.putInt("Level", l.level());
        t.putInt("Peak", l.peak());
        t.putInt("Leaves", l.leaves());
        t.putBoolean("Can", l.canTurn());
        t.putInt("Points", l.points());
        t.putInt("Paragon", l.paragon());
        t.putString("Path", l.path());
        t.put("Echoes", strings(l.echoes()));
        t.put("Offers", strings(l.offers()));
        ListTag ps = new ListTag();
        for (com.jams.relicforge.core.leaf.LeafBook.Page p : l.pages()) {
            CompoundTag e = new CompoundTag();
            e.putInt("N", p.number());
            e.putString("Path", p.path().id());
            if (p.echo() != null) e.putString("Echo", p.echo().id());
            e.putInt("Paragon", p.paragon());
            e.putLong("Day", p.day());
            ps.add(e);
        }
        t.put("Pages", ps);
        return t;
    }

    private static ListTag strings(List<String> l) {
        ListTag out = new ListTag();
        for (String x : l) out.add(net.minecraft.nbt.StringTag.valueOf(x));
        return out;
    }

    private static List<String> strings(ListTag l) {
        List<String> out = new ArrayList<>();
        for (Tag x : l) out.add(x.getAsString());
        return out;
    }

    private static com.jams.relicforge.core.leaf.LeafPage leaves(CompoundTag t) {
        List<com.jams.relicforge.core.leaf.LeafBook.Page> pages = new ArrayList<>();
        for (Tag x : t.getList("Pages", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) x;
            com.jams.relicforge.core.leaf.Path path = com.jams.relicforge.core.leaf.Path.byId(e.getString("Path"));
            pages.add(new com.jams.relicforge.core.leaf.LeafBook.Page(e.getInt("N"), path == null ? com.jams.relicforge.core.leaf.Path.UNBOUND : path,
                    com.jams.relicforge.core.leaf.Echo.byId(e.getString("Echo")), e.getInt("Paragon"), e.getLong("Day")));
        }
        return new com.jams.relicforge.core.leaf.LeafPage(t.getInt("Level"), t.getInt("Peak"), t.getInt("Leaves"), t.getBoolean("Can"),
                t.getInt("Points"), t.getInt("Paragon"), t.getString("Path"), strings(t.getList("Echoes", Tag.TAG_STRING)),
                strings(t.getList("Offers", Tag.TAG_STRING)), pages);
    }

    /** rf398: the Research and Titles pages (without their words: the client adds those). */
    public static CompoundTag research(ResearchPage r) {
        CompoundTag t = new CompoundTag();
        t.putDouble("Fund", r.fund());
        t.putDouble("Cap", r.capacity());
        t.putDouble("Owed", r.owed());
        t.put("Inquiries", ResearchData.strings(r.inquiries()));
        ListTag fs = new ListTag();
        for (Finding f : r.findings()) fs.add(ResearchData.finding(f));
        t.put("Findings", fs);
        ListTag ts = new ListTag();
        for (Title x : r.titles()) ts.add(ResearchData.title(x));
        t.put("Titles", ts);
        t.put("Worn", ResearchData.strings(r.worn()));
        t.putInt("Slots", r.slots());
        long[] ready = new long[r.readyIn().size()];
        for (int i = 0; i < ready.length; i++) ready[i] = r.readyIn().get(i);
        t.putLongArray("Ready", ready);
        CompoundTag awake = new CompoundTag();
        r.awake().forEach(awake::putBoolean);
        t.put("Awake", awake);
        ListTag firsts = new ListTag();
        for (ResearchPage.FirstNote f : r.firsts()) {
            CompoundTag x = new CompoundTag();
            x.putString("Title", f.title());
            x.putString("Player", f.player());
            x.putLong("Day", f.day());
            firsts.add(x);
        }
        t.put("Firsts", firsts);
        return t;
    }

    public static ResearchPage research(CompoundTag t) {
        if (t.isEmpty()) return ResearchPage.EMPTY;
        List<Finding> fs = new ArrayList<>();
        for (Tag x : t.getList("Findings", Tag.TAG_COMPOUND)) {
            Finding f = ResearchData.finding((CompoundTag) x);
            if (f != null) fs.add(f);
        }
        List<Title> ts = new ArrayList<>();
        for (Tag x : t.getList("Titles", Tag.TAG_COMPOUND)) {
            Title ti = ResearchData.title((CompoundTag) x);
            if (ti != null) ts.add(ti);
        }
        List<Long> ready = new ArrayList<>();
        for (long l : t.getLongArray("Ready")) ready.add(l);
        Map<String, Boolean> awake = new HashMap<>();
        CompoundTag a = t.getCompound("Awake");
        for (String k : a.getAllKeys()) awake.put(k, a.getBoolean(k));
        List<ResearchPage.FirstNote> firsts = new ArrayList<>();
        for (Tag x : t.getList("Firsts", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            firsts.add(new ResearchPage.FirstNote(c.getString("Title"), c.getString("Player"), c.getLong("Day")));
        }
        return new ResearchPage(t.getDouble("Fund"), t.getDouble("Cap"), t.getDouble("Owed"), ResearchData.strings(t.getList("Inquiries", Tag.TAG_STRING)),
                fs, ts, ResearchData.strings(t.getList("Worn", Tag.TAG_STRING)), Math.max(1, t.getInt("Slots")), ready, awake, firsts, Map.of(), Map.of());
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
                        t.getCompound("Deepest").getString("Party"), t.getCompound("Deepest").getLong("Day")) : null, bs,
                research(t.getCompound("Research"))).withJournal(journal(t.getCompound("Journal"))).withTranscended(transcended(t))
                .withLeaves(leaves(t.getCompound("Leaves"))).withHalls(halls(t));
    }

    /** Seasons: the closed seasons' Halls of Records. */
    private static List<LedgerView.Hall> halls(CompoundTag t) {
        List<LedgerView.Hall> out = new ArrayList<>();
        for (Tag x : t.getList("Halls", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) x;
            List<String> lines = new ArrayList<>();
            for (Tag l : e.getList("Lines", Tag.TAG_STRING)) lines.add(l.getAsString());
            out.add(new LedgerView.Hall(e.getString("Name"), e.getInt("Season"), lines));
        }
        return out;
    }

    private static List<LedgerView.Transcended> transcended(CompoundTag t) {
        List<LedgerView.Transcended> out = new ArrayList<>();
        for (Tag x : t.getList("Transcended", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) x;
            List<String> chorus = new ArrayList<>();
            for (Tag n : e.getList("Chorus", Tag.TAG_STRING)) chorus.add(n.getAsString());
            out.add(new LedgerView.Transcended(e.getString("Relic"), e.getString("Bearer"), chorus, e.getLong("Day")));
        }
        return out;
    }

    /** rf418: the Archivist's journal as this reader sees it. */
    public static CompoundTag journal(com.jams.relicforge.core.archivist.JournalPage j) {
        CompoundTag t = new CompoundTag();
        t.putInt("Corruption", j.corruption());
        t.putIntArray("Waiting", j.waiting().stream().mapToInt(Integer::intValue).toArray());
        t.putInt("Read", j.readMask());
        t.putBoolean("KernelWanted", j.kernelWanted());
        t.putBoolean("HasKernel", j.hasKernel());
        int[] cracks = new int[j.cracks().size() * 2];
        for (int i = 0; i < j.cracks().size(); i++) {
            cracks[i * 2] = j.cracks().get(i).x();
            cracks[i * 2 + 1] = j.cracks().get(i).z();
        }
        t.putIntArray("Cracks", cracks);
        t.putBoolean("Cured", j.cured());
        return t;
    }

    public static com.jams.relicforge.core.archivist.JournalPage journal(CompoundTag t) {
        List<Integer> waiting = new ArrayList<>();
        for (int n : t.getIntArray("Waiting")) waiting.add(n);
        List<com.jams.relicforge.core.archivist.JournalPage.Crack> cracks = new ArrayList<>();
        int[] c = t.getIntArray("Cracks");
        for (int i = 0; i + 1 < c.length; i += 2) cracks.add(new com.jams.relicforge.core.archivist.JournalPage.Crack(c[i], c[i + 1]));
        return new com.jams.relicforge.core.archivist.JournalPage(t.getInt("Corruption"), waiting, t.getInt("Read"), t.getBoolean("KernelWanted"),
                t.getBoolean("HasKernel"), cracks, t.getBoolean("Cured"));
    }
}
