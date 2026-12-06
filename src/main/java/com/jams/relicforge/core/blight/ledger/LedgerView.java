package com.jams.relicforge.core.blight.ledger;

import com.jams.relicforge.core.archivist.Journal;
import com.jams.relicforge.core.archivist.JournalPage;
import com.jams.relicforge.core.archivist.JournalText;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.research.Dossier;
import com.jams.relicforge.core.research.Finding;
import com.jams.relicforge.core.research.Grade;
import com.jams.relicforge.core.research.ResearchPage;
import com.jams.relicforge.core.research.Title;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.ui.ForgeFrame;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Ledger's book (drawn like the Smith's Guide, all fills, so it renders offline too): the board's contracts
 * nearest first with one opened on the right (its arc, its target, the risks to take on and what it pays), your own
 * contracts with their progress, the Unmade: every Hegemon killed in the world, and (part 5, step 5) the Annex: the
 * hardest Breaches cleared, shown to legends. rf398: Research (the player's Findings, their fund and lines of inquiry) and
 * Titles (theirs, worn in slots by rank, and the server's Firsts).
 */
public final class LedgerView {
    public static final int W = 440, H = 238;
    /** The house-script strokes the Ledger's margin is written in (screen side). */
    public static final int HOUSE_SCRIPT = 0xC0603A2A;
    private static final int ROW = 18, TAB_X = 10, TAB_Y = 24, TAB_W = 52, TAB_H = 14, TAB_STEP = 54, LIST_Y = 44, LIST_X = 10,
            LIST_W = 164, SIDE_X = 186, SIDE_W = 244, BUTTON_Y = H - 26;

    /** rf418: JOURNAL (the Archivist's journal, as scraps) shows only once a player has had an entry. */
    public enum Tab { BOARD, CONTRACTS, UNMADE, ANNEX, RESEARCH, TITLES, JOURNAL, TRANSCENDED, PAGES, HALL }

    /** New Leaf: the Pages tab shows a fresh page to turn, or the pages turned over. */
    public enum LeafFilter { TURN, PAGES, MARGIN }

    /** Transcendent: a relic raised past Mythic, its bearer, everyone there, and the day (shows only once there is one). */
    public record Transcended(String relic, String bearer, List<String> chorus, long day) {}

    /**
     * Seasons: one closed season's Hall of Records (shows only once a season has closed). Each line is
     * "peak|name|level|pages", "first|player|title", "transcended|bearer|relic" or "unmade|party|Hegemon".
     */
    public record Hall(String name, int season, List<String> lines) {}

    /** rf398: the Titles page shows the reader's own titles, or the server's Firsts. */
    public enum TitleFilter { MINE, FIRSTS }

    /** Which of the board's contracts show (rf234): all, the Blight's, or errands. */
    public enum Filter { ALL, BLIGHT, ERRANDS }

    private static final int FILTER_Y = LIST_Y - 2, FILTER_H = 10, FILTER_W = 52;

    /** A Hegemon killed: its name, strain, class, who killed it, and the day. */
    public record Unmade(String name, int strain, String kind, String party, long day) {}

    /**
     * A Breach cleared (part 5, step 5): its tier, its key's risks ({@code KeyRisk} bits), who cleared it, and the day.
     * The deepest Underbelly floor reached (step 6) is one too, its floor as the tier.
     */
    public record AnnexRecord(int tier, int risks, String party, long day) {}

    /**
     * rf292 (Backrooms bosses, step 5): a Department Head let go somewhere in the world, for the row of name badges along
     * the Unmade page's foot: its title as it fell ("the Custodian of Floor 12"), its level's colour (0xRRGGBB) and the day.
     */
    public record Badge(String title, int colour, long day) {}

    /** How many badges the row holds (newest first). */
    public static final int BADGES = 12;

    /**
     * What the book shows: the reader's Renown, the board (nearest first), their contracts and which one they track,
     * names for the targets (by offer key), the Unmade, and where they stand.
     */
    public record Data(int renown, List<Board.Offer> offers, List<Contract> contracts, String tracked, Map<String, String> names,
                       List<Unmade> unmade, String dim, double x, double z, String source, List<AnnexRecord> annex, AnnexRecord deepest,
                       List<Badge> badges, ResearchPage research, JournalPage journal, List<Transcended> transcended,
                       com.jams.relicforge.core.leaf.LeafPage leaves, List<Hall> halls) {
        public Data {
            if (halls == null) halls = List.of();
            if (research == null) research = ResearchPage.EMPTY;
            if (journal == null) journal = JournalPage.EMPTY;
            if (transcended == null) transcended = List.of();
            if (leaves == null) leaves = com.jams.relicforge.core.leaf.LeafPage.EMPTY;
        }

        public Data(int renown, List<Board.Offer> offers, List<Contract> contracts, String tracked, Map<String, String> names,
                    List<Unmade> unmade, String dim, double x, double z, String source, List<AnnexRecord> annex, AnnexRecord deepest,
                    List<Badge> badges, ResearchPage research, JournalPage journal, List<Transcended> transcended,
                    com.jams.relicforge.core.leaf.LeafPage leaves) {
            this(renown, offers, contracts, tracked, names, unmade, dim, x, z, source, annex, deepest, badges, research, journal, transcended, leaves, null);
        }

        public Data(int renown, List<Board.Offer> offers, List<Contract> contracts, String tracked, Map<String, String> names,
                    List<Unmade> unmade, String dim, double x, double z, String source, List<AnnexRecord> annex, AnnexRecord deepest,
                    List<Badge> badges, ResearchPage research, JournalPage journal, List<Transcended> transcended) {
            this(renown, offers, contracts, tracked, names, unmade, dim, x, z, source, annex, deepest, badges, research, journal, transcended, null);
        }

        public Data(int renown, List<Board.Offer> offers, List<Contract> contracts, String tracked, Map<String, String> names,
                    List<Unmade> unmade, String dim, double x, double z, String source, List<AnnexRecord> annex, AnnexRecord deepest,
                    List<Badge> badges, ResearchPage research, JournalPage journal) {
            this(renown, offers, contracts, tracked, names, unmade, dim, x, z, source, annex, deepest, badges, research, journal, List.of());
        }

        public Data(int renown, List<Board.Offer> offers, List<Contract> contracts, String tracked, Map<String, String> names,
                    List<Unmade> unmade, String dim, double x, double z, String source, List<AnnexRecord> annex, AnnexRecord deepest,
                    List<Badge> badges, ResearchPage research) {
            this(renown, offers, contracts, tracked, names, unmade, dim, x, z, source, annex, deepest, badges, research, JournalPage.EMPTY);
        }

        public Data(int renown, List<Board.Offer> offers, List<Contract> contracts, String tracked, Map<String, String> names,
                    List<Unmade> unmade, String dim, double x, double z, String source, List<AnnexRecord> annex, AnnexRecord deepest,
                    List<Badge> badges) {
            this(renown, offers, contracts, tracked, names, unmade, dim, x, z, source, annex, deepest, badges, ResearchPage.EMPTY);
        }

        public Data(int renown, List<Board.Offer> offers, List<Contract> contracts, String tracked, Map<String, String> names,
                    List<Unmade> unmade, String dim, double x, double z, String source) {
            this(renown, offers, contracts, tracked, names, unmade, dim, x, z, source, List.of(), null, List.of());
        }

        public Data(int renown, List<Board.Offer> offers, List<Contract> contracts, String tracked, Map<String, String> names,
                    List<Unmade> unmade, String dim, double x, double z, String source, List<AnnexRecord> annex, AnnexRecord deepest) {
            this(renown, offers, contracts, tracked, names, unmade, dim, x, z, source, annex, deepest, List.of());
        }

        /** The same book with the row of name badges (rf292). */
        public Data withBadges(List<Badge> badges) {
            return new Data(renown, offers, contracts, tracked, names, unmade, dim, x, z, source, annex, deepest, List.copyOf(badges), research, journal, transcended, leaves, halls);
        }

        /** The same book with the reader's research and titles (rf398). */
        public Data withResearch(ResearchPage r) {
            return new Data(renown, offers, contracts, tracked, names, unmade, dim, x, z, source, annex, deepest, badges, r, journal, transcended, leaves, halls);
        }

        /** The same book with the Archivist's journal and the Kernel it wants (rf418). */
        public Data withJournal(JournalPage j) {
            return new Data(renown, offers, contracts, tracked, names, unmade, dim, x, z, source, annex, deepest, badges, research, j, transcended, leaves, halls);
        }

        /** The same book with the Transcended (Transcendent). */
        public Data withTranscended(List<Transcended> t) {
            return new Data(renown, offers, contracts, tracked, names, unmade, dim, x, z, source, annex, deepest, badges, research, journal, List.copyOf(t), leaves, halls);
        }

        /** The same book with the closed seasons' Halls of Records. */
        public Data withHalls(List<Hall> h) {
            return new Data(renown, offers, contracts, tracked, names, unmade, dim, x, z, source, annex, deepest, badges, research, journal, transcended, leaves, List.copyOf(h));
        }

        /** The same book with the reader's New Leaf pages. */
        public Data withLeaves(com.jams.relicforge.core.leaf.LeafPage l) {
            return new Data(renown, offers, contracts, tracked, names, unmade, dim, x, z, source, annex, deepest, badges, research, journal, transcended, l, halls);
        }
    }

    /** What a click asks of the server. */
    public record Action(Kind kind, String key, int mods) {
        /**
         * WEAR (rf398): put title {@code key} ("" to take one off) in slot {@code mods}. READ (rf418): journal entry
         * {@code key} was read and put down; SEND: the Kernel goes upstairs. TURN (New Leaf): turn a fresh page,
         * {@code key} "path|echo".
         */
        public enum Kind { ACCEPT, ABANDON, TRACK, WEAR, READ, SEND, TURN, MARGIN,
            /** Jams 2026-11-03: the secrets' pencilled margin line hovered: into the Casebook. */
            NOTED }
    }

    private Data data;
    private Tab tab = Tab.BOARD;
    private int selected, scroll;
    private Filter filter = Filter.ALL;
    private TitleFilter titleFilter = TitleFilter.MINE;
    private final Set<Modifier> mods = EnumSet.noneOf(Modifier.class);
    private int ticks;
    private float partial;

    public LedgerView(Data data) {
        this.data = data;
    }

    public void update(Data d) {
        int wasSpecials = specials();
        int wasSpecial = tab == Tab.BOARD && selected < wasSpecials ? special(selected) : 0;
        data = d;
        shown = null;
        // rf418: an entry read goes off the board; keep what was chosen chosen (the offer, or the entry).
        if (tab == Tab.BOARD && selected >= wasSpecials) selected = Math.max(specials(), selected - (wasSpecials - specials()));
        else if (tab == Tab.BOARD && wasSpecial != 0)
            for (int i = 0; i < specials(); i++) if (special(i) == wasSpecial) selected = i;
        if (!tabs().contains(tab)) tab(Tab.BOARD);
        selected = Math.min(selected, Math.max(0, rows() - 1));
    }

    private List<Board.Offer> shown;

    /** The board's offers under the filter. */
    public List<Board.Offer> offers() {
        if (shown == null) {
            shown = new ArrayList<>();
            for (Board.Offer o : data.offers())
                if (filter == Filter.ALL || (filter == Filter.ERRANDS) == o.kind().errand) shown.add(o);
        }
        return shown;
    }

    public void filter(Filter f) {
        filter = f;
        shown = null;
        selected = 0;
        scroll = 0;
    }

    public Filter filter() {
        return filter;
    }

    /** Where the list starts: lower on the board, under its filter row. */
    private int listY() {
        return tab == Tab.BOARD || tab == Tab.TITLES || tab == Tab.PAGES ? LIST_Y + FILTER_H + 2 : LIST_Y;
    }

    public void titleFilter(TitleFilter f) {
        titleFilter = f;
        selected = 0;
        scroll = 0;
    }

    public Data data() {
        return data;
    }

    public void tab(Tab t) {
        tab = t;
        selected = 0;
        scroll = 0;
    }

    public Tab tab() {
        return tab;
    }

    public void select(int i) {
        selected = i;
    }

    public void tick() {
        ticks++;
        if (fadeTicks > 0) fadeTicks--;
        int on = shownEntry();
        if (on != readingEntry) {
            readingEntry = on;
            readingSince = ticks;
        }
    }

    private int rows() {
        return switch (tab) {
            case BOARD -> specials() + offers().size();
            case CONTRACTS -> data.contracts().size();
            case UNMADE -> data.unmade().size();
            case ANNEX -> legend() ? data.annex().size() : 0;
            case RESEARCH -> data.research().findings().size();
            case TITLES -> titleFilter == TitleFilter.MINE ? data.research().titles().size() : data.research().firsts().size();
            case JOURNAL -> data.journal().scraps().size();
            case TRANSCENDED -> data.transcended().size();
            case PAGES -> leafFilter == LeafFilter.TURN ? com.jams.relicforge.core.leaf.Path.values().length : data.leaves().pages().size();
            case HALL -> data.halls().size();
        };
    }

    private int visible() {
        return (H - 10 - listY()) / ROW;
    }

    public void scroll(int by) {
        scroll = Math.max(0, Math.min(Math.max(0, rows() - visible()), scroll + by));
    }

    // --- what things are called --------------------------------------------------------------------------------

    /** Where the book was opened when the Bargainer opened it (rf232): his big contracts, at half again the pay. */
    public static final String BARGAINER = "ledger.relicforge.source.bargainer";

    public boolean bargainer() {
        return BARGAINER.equals(data.source());
    }

    public static String kindKey(QuestKind k) {
        return "ledger.relicforge.kind." + k.key();
    }

    public static int colour(QuestKind k) {
        return switch (k) {
            case SURVEY -> 0xFF8FB8E0;
            case PURGE -> 0xFFE0A050;
            case CUT -> 0xFF6BE0C8;
            case DETHRONE -> 0xFFE0524D;
            case SEVER -> 0xFFB78BFF;
            case WITNESS -> 0xFFE8D25A;
            case UNMAKE -> 0xFF5FB0FF;
            case RESCUE -> 0xFF8FE07A;
            case RECOVER -> 0xFFC9B08A;
            case HUNT -> 0xFFE07AB8;
            case HOLD_LINE -> 0xFFE0C070;
            case SEAL -> 0xFF7AD0E0;
            case COMMISSION -> 0xFFF0C27A;
            case TEMPER -> 0xFFE89A5A;
            case FORGE -> 0xFFD8783C;
            case ARMOURER -> 0xFFB8C4CC;
            case REQUISITION -> 0xFF9AA8B0;
            case CHART -> 0xFFE6D58C;
            case DESCEND -> 0xFFCDB86A;
            case WAY_OUT -> 0xFF7FD28A;
            case CULL -> 0xFFB0806A;
            case DISARM -> 0xFF8C9CFF;
            case DELVE -> 0xFFA0C878;
            case BOUNTY -> 0xFFD06A6A;
            case BREW -> 0xFFB48CE6;
            case GAUGES -> 0xFFD0B070;
            case SALVAGE -> 0xFFFF9628;
            case ROOT_CUT -> 0xFFE06A3C;
            case FIBRE -> 0xFFC9D2DC;
            case PLATING -> 0xFF5C8CD8;
        };
    }

    private String name(Board.Offer o) {
        String n = data.names().get(o.key());
        return n != null ? "=" + n : "ledger.relicforge.target." + o.type().name().toLowerCase(java.util.Locale.ROOT);
    }

    /** "312 blocks NE", or "elsewhere" in another dimension. */
    public static String where(Board.Offer o, String dim, double x, double z) {
        if (o.anywhere()) return "=" + (o.kind() == QuestKind.CHART || o.kind() == QuestKind.DESCEND || o.kind() == QuestKind.CULL
                || o.kind() == QuestKind.WAY_OUT ? "Backrooms" : Errands.nether(o.kind()) ? "Nether" : Errands.end(o.kind()) ? "End" : "anywhere");
        if (!o.dim().equals(dim)) return "=" + "…";
        return "=" + (int) Math.round(o.distance(dim, x, z)) + " " + compass(o.x() - x, o.z() - z);
    }

    public static String compass(double dx, double dz) {
        if (Math.abs(dx) < 1 && Math.abs(dz) < 1) return "here";
        String[] n = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        double a = Math.atan2(-dx, dz); // 0 = south (+z), as Minecraft's yaw
        int i = (int) Math.round(a / (Math.PI / 4));
        return n[Math.floorMod(i, 8)];
    }

    private boolean locked(Board.Offer o) {
        return o.strain() > Renown.maxStrain(Renown.rank(data.renown()));
    }

    private boolean taken(Board.Offer o) {
        for (Contract c : data.contracts()) if (c.offer().key().equals(o.key())) return true;
        return false;
    }

    private boolean full() {
        return data.contracts().size() >= Renown.slots(Renown.rank(data.renown()));
    }

    // --- drawing (rf229: the forge's walnut and brass, like the character sheet and the relic panels) ----------------

    private static final int INK = ForgeFrame.INK, MUTED = ForgeFrame.MUTED, BRASS = ForgeFrame.BRASS_LIGHT, VALUE = ForgeFrame.VALUE,
            GOOD = ForgeFrame.GOOD, ROW_TEXT = 0xFFD0C6B0, BAD = 0xFFE07A5F;

    public void draw(Canvas c, int ox, int oy, double mouseX, double mouseY, float partial) {
        int mx = (int) Math.floor(mouseX) - ox, my = (int) Math.floor(mouseY) - oy;
        this.partial = partial;
        ForgeFrame.window(c::fill, ox, oy, W, H, 228);
        // Title between two rules, where it was opened beside it.
        String title = "ledger.relicforge.title";
        boolean src = data.source() != null && !data.source().isEmpty();
        int tw = c.width(title) + (src ? 4 + c.width(data.source()) : 0);
        int tx = ox + W / 2 - tw / 2;
        c.text(title, tx, oy + 9, BRASS);
        if (src) c.text(data.source(), tx + c.width(title) + 4, oy + 9, MUTED);
        ForgeFrame.rule(c::fill, ox + 10, tx - 8, oy + 13);
        ForgeFrame.rule(c::fill, tx + tw + 8, ox + W - 10, oy + 13);
        // Tabs as plates.
        int rank = Renown.rank(data.renown());
        List<Tab> tabs = tabs();
        layTabs(c, tabs, rank);
        for (int ti = 0; ti < tabs.size(); ti++) {
            Tab t = tabs.get(ti);
            int x = ox + tabX[ti], y = oy + TAB_Y, tabW = tabWs[ti];
            boolean on = t == tab, hover = !on && in(mx, my, x - ox, TAB_Y, tabW, TAB_H);
            plate(c, x, y, tabW, TAB_H, on, hover);
            String key = tabKey(t);
            Object arg = tabArg(t, rank);
            int tc = on ? BRASS : hover ? INK : MUTED;
            int lw = (int) Math.ceil(c.width(key, arg) * tabScale);
            fit(c, key, lw <= tabW - 4 ? x + (tabW - lw) / 2 : x + 2, y + 3, tabW - 4, tc, tabScale, arg);
        }
        // Standing: rank, Renown and the bar to the next rank.
        String rk = "ledger.relicforge.rank." + Renown.RANKS[rank];
        int rx = ox + TAB_X + Tab.TITLES.ordinal() * TAB_STEP + TAB_STEP + 4, rw = ox + W - 10 - rx;
        c.scaled(rk, rx, oy + TAB_Y, 0.75f, VALUE);
        String rn = "ledger.relicforge.renown";
        c.scaled(rn, ox + W - 10 - c.width(rn, data.renown()) * 0.75f, oy + TAB_Y, 0.75f, MUTED, data.renown());
        int next = Renown.toNext(data.renown());
        double fill = next == 0 ? 1 : (data.renown() - Renown.AT[rank]) / (double) (Renown.AT[rank + 1] - Renown.AT[rank]);
        ForgeFrame.bar(c::fill, rx + 1, oy + TAB_Y + 10, rw - 2, 3, fill, 0xFFFFE6A0, ForgeFrame.BRASS);
        // The line between the columns.
        c.fill(ox + SIDE_X - 5, oy + LIST_Y - 2, ox + SIDE_X - 4, oy + H - 10, ForgeFrame.BRASS_DARK);
        c.fill(ox + SIDE_X - 4, oy + LIST_Y - 2, ox + SIDE_X - 3, oy + H - 10, 0x14FFFFFF);
        switch (tab) {
            case BOARD -> drawBoard(c, ox, oy, mx, my);
            case CONTRACTS -> drawContracts(c, ox, oy, mx, my);
            case UNMADE -> drawUnmade(c, ox, oy, mx, my);
            case ANNEX -> drawAnnex(c, ox, oy, mx, my);
            case RESEARCH -> drawResearch(c, ox, oy, mx, my);
            case TITLES -> drawTitles(c, ox, oy, mx, my);
            case JOURNAL -> drawJournal(c, ox, oy, mx, my);
            case TRANSCENDED -> drawTranscended(c, ox, oy, mx, my);
            case PAGES -> drawPages(c, ox, oy, mx, my);
            case HALL -> drawHall(c, ox, oy, mx, my);
        }
    }

    /** A brass-trimmed plate (tabs, rows' highlight, buttons), lit when chosen. */
    private static void plate(Canvas c, int x, int y, int w, int h, boolean on, boolean hover) {
        c.fill(x, y, x + w, y + h, on || hover ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
        c.fill(x, y, x + w, y + 1, 0x18FFFFFF);
        c.fill(x, y + h - 1, x + w, y + h, 0x40000000);
        Draw.outline(c, x, y, w, h, on ? ForgeFrame.BRASS : hover ? ForgeFrame.BRASS : ForgeFrame.BRASS_DARK);
    }

    /** A button plate with its label centred; greyed when it can't be pressed. */
    private static void button(Canvas c, int x, int y, int w, String key, boolean active, boolean hover, int ink, Object... args) {
        if (active) plate(c, x, y, w, 14, false, hover);
        else {
            c.fill(x, y, x + w, y + 14, 0xFF241A12);
            Draw.outline(c, x, y, w, 14, 0xFF3A2C1F);
        }
        float s = c.width(key, args) > w - 6 ? 0.75f : 1f;
        float tw = c.width(key, args) * s;
        if (s == 1f) c.text(key, x + Math.round(w / 2f - tw / 2), y + 3, active ? (hover ? 0xFFFFE6A0 : ink) : 0xFF6A6050, args);
        else c.scaled(key, x + w / 2f - tw / 2, y + 4, s, active ? ink : 0xFF6A6050, args);
    }

    /** A brass heading with a rule running to the column's edge. */
    private void heading(Canvas c, String key, int x, int y, int w, int colour, Object... args) {
        fit(c, key, x, y, w, colour, 1f, args);
        if (c.width(key, args) + 12 <= w) ForgeFrame.rule(c::fill, x + c.width(key, args) + 4, x + w, y + 4);
    }

    private void drawRowFrame(Canvas c, int ox, int oy, int i, int mx, int my) {
        int ry = oy + listY() + (i - scroll) * ROW;
        boolean on = i == selected, hover = !on && in(mx, my, LIST_X, ry - oy, LIST_W, ROW - 1);
        c.fill(ox + LIST_X, ry, ox + LIST_X + LIST_W, ry + ROW - 1, on || hover ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
        c.fill(ox + LIST_X, ry, ox + LIST_X + LIST_W, ry + 1, 0x18FFFFFF);
        c.fill(ox + LIST_X, ry + ROW - 2, ox + LIST_X + LIST_W, ry + ROW - 1, 0x40000000);
        if (on) Draw.outline(c, ox + LIST_X, ry, LIST_W, ROW - 1, ForgeFrame.BRASS);
    }

    private void drawScroll(Canvas c, int ox, int oy) {
        int n = rows(), v = visible();
        if (n <= v) return;
        int h = v * ROW, bar = Math.max(10, h * v / n), top = (h - bar) * scroll / Math.max(1, n - v);
        int bx = ox + LIST_X + LIST_W + 2, ly = oy + listY();
        c.fill(bx, ly, bx + 2, ly + h, 0x40000000);
        c.fill(bx, ly + top, bx + 2, ly + top + bar, ForgeFrame.BRASS);
    }

    /** A contract kind's mark: a small diamond in its colour. */
    private static void mark(Canvas c, int x, int y, int colour) {
        c.fill(x + 2, y, x + 3, y + 1, colour);
        c.fill(x + 1, y + 1, x + 4, y + 2, colour);
        c.fill(x, y + 2, x + 5, y + 3, colour);
        c.fill(x + 1, y + 3, x + 4, y + 4, colour);
        c.fill(x + 2, y + 4, x + 3, y + 5, colour);
    }

    private void drawBoard(Canvas c, int ox, int oy, int mx, int my) {
        for (Filter f : Filter.values()) {
            int fx = LIST_X + f.ordinal() * (FILTER_W + 4);
            boolean on = f == filter, hover = !on && in(mx, my, fx, FILTER_Y, FILTER_W, FILTER_H);
            plate(c, ox + fx, oy + FILTER_Y, FILTER_W, FILTER_H, on, hover);
            String key = "ledger.relicforge.filter." + f.name().toLowerCase(java.util.Locale.ROOT);
            c.scaled(key, ox + fx + FILTER_W / 2f - c.width(key) * 0.375f, oy + FILTER_Y + 2, 0.75f, on ? BRASS : hover ? INK : MUTED);
        }
        List<Board.Offer> offers = offers();
        int sp = specials();
        int corruption = data.journal().corruption();
        if (offers.isEmpty() && sp == 0) {
            if (fadeTicks > 0 && fadeEntry > 0) drawPage(c, ox + SIDE_X + 2, oy + LIST_Y, SIDE_W - 4, fadeEntry, fadeTicks / (float) FADE_TICKS);
            if (filter == Filter.ERRANDS) {
                c.paragraph("ledger.relicforge.errands_empty", ox + LIST_X + 2, oy + listY() + 2, LIST_W - 4, MUTED);
                return;
            }
            if (data.journal().cured()) {
                // rf423: the cured Archivist writes in the margins of its own board now.
                c.paragraph("archivist.relicforge.cured.board_empty", ox + LIST_X + 2, oy + listY() + 2, LIST_W - 4, SEAL);
                c.paragraph("archivist.relicforge.cured.board_empty_more", ox + SIDE_X + 2, oy + LIST_Y + 2, SIDE_W - 4, MUTED);
                return;
            }
            // rf418: the empty line flickers as the journal surfaces ("No incidents reported" and nothing).
            if (!JournalText.misprint(1, ticks, 6, corruption, 0.04))
                c.paragraph("ledger.relicforge.board_empty", ox + LIST_X + 2, oy + listY() + 2, LIST_W - 4, MUTED);
            c.paragraph("ledger.relicforge.board_empty_more", ox + SIDE_X + 2, oy + LIST_Y + 2, SIDE_W - 4, MUTED);
            return;
        }
        for (int i = scroll; i < Math.min(sp + offers.size(), scroll + visible()); i++) {
            if (i < sp) {
                drawSpecialRow(c, ox, oy, i, mx, my);
                continue;
            }
            Board.Offer o = offers.get(i - sp);
            drawRowFrame(c, ox, oy, i, mx, my);
            int ry = oy + listY() + (i - scroll) * ROW;
            boolean locked = locked(o);
            mark(c, ox + LIST_X + 4, ry + 3, locked ? 0xFF5A4630 : colour(o.kind()));
            fit(c, kindKey(o.kind()), ox + LIST_X + 12, ry + 1, 76, locked ? MUTED : INK);
            String w = where(o, data.dim(), data.x(), data.z());
            c.scaled(w, ox + LIST_X + LIST_W - 4 - c.width(w) * 0.75f, ry + 2, 0.75f, MUTED);
            fit(c, name(o), ox + LIST_X + 12, ry + 9, LIST_W - 16, locked ? 0xFF6A6050 : ROW_TEXT, 0.75f);
            if (taken(o)) c.scaled("ledger.relicforge.taken", ox + LIST_X + 92, ry + 2, 0.75f, GOOD);
        }
        drawScroll(c, ox, oy);
        if (fadeTicks > 0 && fadeEntry > 0) {
            drawPage(c, ox + SIDE_X + 2, oy + LIST_Y, SIDE_W - 4, fadeEntry, fadeTicks / (float) FADE_TICKS);
            return;
        }
        if (selected < sp) {
            drawSpecialSide(c, ox, oy, mx, my, special(selected));
            return;
        }
        Board.Offer o = offers.get(Math.min(selected - sp, offers.size() - 1));
        int sx = ox + SIDE_X + 2, sy = oy + LIST_Y, sw = SIDE_W - 4;
        mark(c, sx, sy + 2, colour(o.kind()));
        c.text(kindKey(o.kind()), sx + 8, sy, BRASS);
        // The arc: a stud per step, this one lit.
        for (int s = 1; s <= (o.kind().errand ? 0 : o.of()); s++) {
            int dx = sx + sw - (o.of() - s + 1) * 8;
            c.fill(dx, sy + 2, dx + 5, sy + 7, ForgeFrame.EDGE);
            c.fill(dx + 1, sy + 3, dx + 4, sy + 6, s == o.step() ? colour(o.kind()) : s < o.step() ? ForgeFrame.BRASS_DARK : 0xFF241A12);
        }
        ForgeFrame.rule(c::fill, sx, sx + sw, sy + 11);
        fit(c, name(o), sx, sy + 15, sw, INK);
        facts(c, o, sx, sy + 26);
        int h = c.paragraph("ledger.relicforge.desc." + o.kind().key(), sx, sy + 36, sw, ROW_TEXT);
        int y = sy + 38 + h;
        c.scaled("ledger.relicforge.goal." + o.kind().key(), sx, y, 0.75f, VALUE, o.goal());
        y += 10;
        // Risks.
        heading(c, "ledger.relicforge.risks", sx, y, sw, BRASS);
        y += 11;
        lastRiskTop = y - oy;
        for (Modifier m : Modifier.risks(o)) {
            boolean on = mods.contains(m), hover = in(mx, my, sx - ox, y - oy, sw, 9);
            c.fill(sx, y, sx + 8, y + 8, ForgeFrame.EDGE);
            c.fill(sx + 1, y + 1, sx + 7, y + 7, hover ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
            if (on) c.fill(sx + 2, y + 2, sx + 6, y + 6, BAD);
            c.scaled("ledger.relicforge.mod." + m.key(), sx + 11, y + 1, 0.75f, on ? INK : MUTED, Math.round((m.pay - 1) * 100));
            y += 9;
        }
        // Pay.
        Set<Modifier> paid = EnumSet.noneOf(Modifier.class);
        for (Modifier m : mods) if (m.fits(o)) paid.add(m);
        if (bargainer()) paid.add(Modifier.BARGAIN);
        Pay pay = Pay.of(o.kind(), o.strain(), o.goal(), paid);
        y += 2;
        heading(c, bargainer() ? "ledger.relicforge.pay_bargain" : "ledger.relicforge.pay", sx, y, sw, BRASS);
        y += 11;
        if (JournalText.misprint(Seeds.ofString(o.key()), ticks, 30, corruption, 0.02))
            c.scaled("=" + JournalText.GLYPHS + c.words("ledger.relicforge.pay_line"), sx, y, 0.75f, GOOD); // rf418: misprinted
        else c.scaled("ledger.relicforge.pay_line", sx, y, 0.75f, GOOD, pay.renown(), pay.xp());
        y += 8;
        if (pay.relics() > 0 || pay.ichor() > 0) c.scaled("ledger.relicforge.pay_items", sx, y, 0.75f, GOOD, pay.relics(), pay.ichor());
        // Accept.
        String why = locked(o) ? "ledger.relicforge.needs_rank" : taken(o) ? "ledger.relicforge.already" : full() ? "ledger.relicforge.full" : null;
        int by = oy + BUTTON_Y;
        boolean hover = why == null && in(mx, my, sx - ox, BUTTON_Y, sw, 14);
        if (why != null) button(c, sx, by, sw, why, false, false, MUTED, rankName(Renown.needed(o.strain())));
        else button(c, sx, by, sw, "ledger.relicforge.accept", true, hover, BRASS);
    }

    /** The offer's strain (an errand's difficulty), where it is, and its place in its arc. */
    private void facts(Canvas c, Board.Offer o, int x, int y) {
        String w = where(o, data.dim(), data.x(), data.z()).substring(1);
        if (o.kind().errand) c.scaled("ledger.relicforge.facts_errand", x, y, 0.75f, MUTED, o.strain(), w);
        else c.scaled("ledger.relicforge.facts", x, y, 0.75f, MUTED, o.strain(), w, o.step(), o.of());
    }

    /** A rank's display name, for drawing inside another line (the canvas formats args as given). */
    private static String rankName(int r) {
        String n = Renown.RANKS[r];
        return Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    private void drawContracts(Canvas c, int ox, int oy, int mx, int my) {
        List<Contract> cs = data.contracts();
        if (cs.isEmpty()) {
            c.paragraph("ledger.relicforge.contracts_empty", ox + LIST_X + 2, oy + LIST_Y + 2, LIST_W - 4, MUTED);
            drawRanks(c, ox + SIDE_X + 2, oy + LIST_Y);
            return;
        }
        for (int i = scroll; i < Math.min(cs.size(), scroll + visible()); i++) {
            Contract k = cs.get(i);
            drawRowFrame(c, ox, oy, i, mx, my);
            int ry = oy + listY() + (i - scroll) * ROW;
            mark(c, ox + LIST_X + 4, ry + 3, colour(k.offer().kind()));
            fit(c, kindKey(k.offer().kind()), ox + LIST_X + 12, ry + 1, 96, INK);
            if (k.offer().key().equals(data.tracked())) c.scaled("ledger.relicforge.tracking", ox + LIST_X + 116, ry + 2, 0.75f, VALUE);
            ForgeFrame.bar(c::fill, ox + LIST_X + 12, ry + 12, LIST_W - 46, 2, k.progress() / (double) k.offer().goal(), colour(k.offer().kind()),
                    ForgeFrame.mix(colour(k.offer().kind()), 0xFF000000, 0.4));
            c.scaled("=" + k.progress() + "/" + k.offer().goal(), ox + LIST_X + LIST_W - 28, ry + 10, 0.75f, MUTED);
        }
        drawScroll(c, ox, oy);
        Contract k = cs.get(Math.min(selected, cs.size() - 1));
        Board.Offer o = k.offer();
        int sx = ox + SIDE_X + 2, sy = oy + LIST_Y, sw = SIDE_W - 4;
        mark(c, sx, sy + 2, colour(o.kind()));
        c.text(kindKey(o.kind()), sx + 8, sy, BRASS);
        ForgeFrame.rule(c::fill, sx, sx + sw, sy + 11);
        fit(c, name(o), sx, sy + 15, sw, INK);
        facts(c, o, sx, sy + 26);
        int y = sy + 38;
        c.scaled("ledger.relicforge.goal." + o.kind().key(), sx, y, 0.75f, VALUE, o.goal());
        y += 10;
        ForgeFrame.bar(c::fill, sx + 1, y, sw - 2, 4, k.progress() / (double) o.goal(), colour(o.kind()), ForgeFrame.mix(colour(o.kind()), 0xFF000000, 0.4));
        y += 10;
        if (!k.modifiers().isEmpty()) {
            heading(c, "ledger.relicforge.risks", sx, y, sw, BRASS);
            y += 11;
            for (Modifier m : k.modifiers()) {
                c.scaled("ledger.relicforge.mod." + m.key(), sx, y, 0.75f, m.risk ? BAD : GOOD, Math.round((m.pay - 1) * 100));
                y += 8;
            }
            y += 2;
        }
        heading(c, "ledger.relicforge.pay", sx, y, sw, BRASS);
        y += 11;
        Pay pay = k.pay();
        c.scaled("ledger.relicforge.pay_line", sx, y, 0.75f, GOOD, pay.renown(), pay.xp());
        if (pay.relics() > 0 || pay.ichor() > 0) c.scaled("ledger.relicforge.pay_items", sx, y + 8, 0.75f, GOOD, pay.relics(), pay.ichor());
        int by = oy + BUTTON_Y, half = (sw - 4) / 2;
        boolean th = in(mx, my, sx - ox, BUTTON_Y, half, 14), ah = in(mx, my, sx + half + 4 - ox, BUTTON_Y, half, 14);
        button(c, sx, by, half, "ledger.relicforge.track", true, th, BRASS);
        button(c, sx + half + 4, by, half, "ledger.relicforge.abandon", true, ah, BAD);
    }

    /** The ranks and what each opens. */
    private void drawRanks(Canvas c, int x, int y) {
        heading(c, "ledger.relicforge.ranks", x, y, SIDE_W - 4, BRASS);
        int r = Renown.rank(data.renown());
        for (int i = 0; i < Renown.AT.length; i++) {
            int yy = y + 14 + i * 11;
            if (i == r) c.fill(x - 2, yy - 2, x + SIDE_W - 2, yy + 8, ForgeFrame.PLATE_HOVER);
            int col = i == r ? VALUE : i < r ? INK : MUTED;
            c.scaled("ledger.relicforge.rank." + Renown.RANKS[i], x, yy, 0.75f, col);
            String max = i == Renown.AT.length - 1 ? "=∞" : "=" + Renown.maxStrain(i);
            c.scaled("ledger.relicforge.rank_line", x + 50, yy, 0.75f, col, Renown.AT[i], max.substring(1), Renown.slots(i));
        }
    }

    private void drawUnmade(Canvas c, int ox, int oy, int mx, int my) {
        List<Unmade> us = data.unmade();
        int sx = ox + SIDE_X + 2, sw = SIDE_W - 4;
        c.paragraph("ledger.relicforge.unmade_intro", sx, oy + LIST_Y, sw, MUTED);
        drawBadges(c, sx, oy + H - 44, sw);
        if (us.isEmpty()) {
            c.paragraph("ledger.relicforge.unmade_empty", ox + LIST_X + 2, oy + LIST_Y + 2, LIST_W - 4, MUTED);
            return;
        }
        for (int i = scroll; i < Math.min(us.size(), scroll + visible()); i++) {
            Unmade u = us.get(i);
            drawRowFrame(c, ox, oy, i, mx, my);
            int ry = oy + listY() + (i - scroll) * ROW;
            mark(c, ox + LIST_X + 4, ry + 3, UNMAKE_BLUE);
            fit(c, "=" + u.name(), ox + LIST_X + 12, ry + 1, LIST_W - 16, INK);
            fit(c, "ledger.relicforge.unmade_line", ox + LIST_X + 12, ry + 9, LIST_W - 16, MUTED, 0.75f, u.strain(), u.kind(), u.day());
        }
        drawScroll(c, ox, oy);
        Unmade u = us.get(Math.min(selected, us.size() - 1));
        int sy = oy + LIST_Y + 30;
        heading(c, "=" + u.name(), sx, sy, sw, UNMAKE_BLUE);
        fit(c, "ledger.relicforge.unmade_line", sx, sy + 13, sw, INK, 0.75f, u.strain(), u.kind(), u.day());
        fit(c, "ledger.relicforge.unmade_party", sx, sy + 23, sw, ROW_TEXT, 0.75f, u.party());
    }

    private static final int UNMAKE_BLUE = 0xFF5FB0FF;

    /**
     * rf292: the Department Heads let go in this world, a row of their name badges pinned along the page's foot, newest
     * first: brass-edged cards with the level's colour across the top. Hovering one gives its title and day.
     */
    private void drawBadges(Canvas c, int x, int y, int w) {
        List<Badge> bs = data.badges();
        heading(c, "ledger.relicforge.badges", x, y, w, BRASS, bs.size());
        if (bs.isEmpty()) {
            c.scaled("ledger.relicforge.badges_none", x, y + 14, 0.75f, MUTED);
            return;
        }
        int n = Math.min(BADGES, bs.size()), step = Math.min(15, (w - 2) / n);
        for (int i = 0; i < n; i++) {
            Badge b = bs.get(i);
            int bx = x + 1 + i * step, by = y + 13 + (i % 2);   // pinned a little unevenly
            c.fill(bx + 1, by + 1, bx + 13, by + 17, 0x50000000);
            c.fill(bx, by, bx + 12, by + 16, ForgeFrame.BRASS);
            c.fill(bx + 1, by + 1, bx + 11, by + 15, 0xFFE9E4D6);
            c.fill(bx + 1, by + 1, bx + 11, by + 5, 0xFF000000 | b.colour());
            c.fill(bx + 3, by + 8, bx + 9, by + 9, 0xFF3A3530);
            c.fill(bx + 4, by + 11, bx + 8, by + 12, 0xFF6A6458);
            c.fill(bx + 5, by - 2, bx + 7, by, 0xFFB8B8B8);   // the clip
            c.tip(bx, by - 2, 12, 18, "ledger.relicforge.badge_tip", b.title(), b.day());
        }
    }

    /** The Ledger opens its Annex pages to its legends (section 3: the top rank). */
    private boolean legend() {
        return Renown.rank(data.renown()) >= Renown.AT.length - 1;
    }

    /** The Annex page: the hardest Breaches cleared in this world, with their risks and who cleared them. */
    private void drawAnnex(Canvas c, int ox, int oy, int mx, int my) {
        int sx = ox + SIDE_X + 2, sw = SIDE_W - 4;
        c.paragraph("ledger.relicforge.annex_intro", sx, oy + LIST_Y, sw, MUTED);
        // The deepest Underbelly floor reached (step 6), along the foot of the page.
        if (legend()) {
            AnnexRecord d = data.deepest();
            int fy = oy + H - 34;
            heading(c, "ledger.relicforge.annex_deepest", sx, fy, sw, ANNEX_TEAL);
            if (d == null) c.scaled("ledger.relicforge.annex_deepest_none", sx, fy + 12, 0.75f, MUTED);
            else fit(c, "ledger.relicforge.annex_deepest_line", sx, fy + 11, sw, INK, 0.75f, d.tier(), d.party(), d.day());
        }
        if (!legend()) {
            c.paragraph("ledger.relicforge.annex_sealed", ox + LIST_X + 2, oy + LIST_Y + 2, LIST_W - 4, MUTED);
            return;
        }
        List<AnnexRecord> rs = data.annex();
        if (rs.isEmpty()) {
            c.paragraph("ledger.relicforge.annex_empty", ox + LIST_X + 2, oy + LIST_Y + 2, LIST_W - 4, MUTED);
            return;
        }
        for (int i = scroll; i < Math.min(rs.size(), scroll + visible()); i++) {
            AnnexRecord r = rs.get(i);
            drawRowFrame(c, ox, oy, i, mx, my);
            int ry = oy + listY() + (i - scroll) * ROW;
            mark(c, ox + LIST_X + 4, ry + 3, ANNEX_TEAL);
            c.text("ledger.relicforge.annex_tier", ox + LIST_X + 12, ry + 1, INK, r.tier());
            fit(c, "=" + r.party(), ox + LIST_X + 12, ry + 10, LIST_W - 16, MUTED, 0.75f);
        }
        drawScroll(c, ox, oy);
        AnnexRecord r = rs.get(Math.min(selected, rs.size() - 1));
        int sy = oy + LIST_Y + 30;
        heading(c, "ledger.relicforge.annex_tier", sx, sy, sw, ANNEX_TEAL, r.tier());
        Set<com.jams.relicforge.core.blight.annex.KeyRisk> risks = com.jams.relicforge.core.blight.annex.KeyRisk.of(r.risks());
        c.scaled("ledger.relicforge.annex_line", sx, sy + 14, 0.75f, INK,
                com.jams.relicforge.core.blight.annex.AnnexPlan.strain(r.tier()) + com.jams.relicforge.core.blight.annex.KeyRisk.strain(risks), r.day());
        fit(c, "ledger.relicforge.unmade_party", sx, sy + 23, sw, ROW_TEXT, 0.75f, r.party());
        int y = sy + 38;
        if (risks.isEmpty()) c.scaled("ledger.relicforge.annex_no_risks", sx, y, 0.75f, MUTED);
        for (com.jams.relicforge.core.blight.annex.KeyRisk k : risks) {
            c.scaled("annex.relicforge.risk." + k.key(), sx, y, 0.75f, RISK_RED);
            y += 9;
        }
    }

    // --- research and titles (rf398) ---------------------------------------------------------------------------

    /** A grade's colour, and a title rank's (the grade that first gives it). */
    private static int gradeColour(Grade g) {
        return g == null ? MUTED : g.colour;
    }

    private static int rankColour(Rarity r) {
        for (Grade g : Grade.values()) if (g.titleRank == r) return g.colour;
        return INK;
    }

    private static String rankWord(Rarity r) {
        String n = r.id();
        return Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    private static final int FIRST_GOLD = 0xFFF0B640, ASLEEP = 0xFF6A6050, QUIRK = 0xFFC9A0E8;

    /** A finding in words: the client's translation, else its parts. */
    private String writeup(int i, Finding f) {
        String w = data.research().words().get("f" + i);
        return "=" + (w != null ? w : f.verb().id() + " " + f.subject());
    }

    private void drawResearch(Canvas c, int ox, int oy, int mx, int my) {
        ResearchPage r = data.research();
        int sx = ox + SIDE_X + 2, sw = SIDE_W - 4, y = oy + LIST_Y;
        // The fund: an ink line of what it holds now, and what it owes.
        heading(c, "ledger.relicforge.research.fund", sx, y, sw, BRASS);
        y += 12;
        double cap = Math.max(1, r.capacity());
        ForgeFrame.bar(c::fill, sx + 1, y, sw - 2, 4, Math.max(0, Math.min(1, r.fund() / cap)), 0xFF6FA3D8, 0xFF22324A);
        y += 7;
        c.scaled("ledger.relicforge.research.fund_line", sx, y, 0.75f, INK, Math.round(r.fund()), Math.round(cap));
        if (r.owed() > 0) {
            String ow = "ledger.relicforge.research.owed";
            c.scaled(ow, sx + sw - c.width(ow, Math.round(r.owed())) * 0.75f, y, 0.75f, VALUE, Math.round(r.owed()));
        }
        y += 12;
        // The lines of inquiry: what the Ledger wants to know, vaguely.
        heading(c, "ledger.relicforge.research.inquiries", sx, y, sw, BRASS);
        y += 12;
        if (r.inquiries().isEmpty()) {
            c.scaled("ledger.relicforge.research.no_inquiries", sx, y, 0.75f, MUTED);
            y += 9;
        }
        for (String q : r.inquiries()) {
            // rf423: the cured Archivist's own lines carry its seal.
            mark(c, sx, y + 1, com.jams.relicforge.core.research.Inquiry.postdoc(q) ? SEAL : 0xFF6FA3D8);
            // rf418: deep in the prelude, the marginalia answer themselves back now and then.
            boolean back = data.journal().corruption() >= 6 && JournalText.misprint(Seeds.ofString(q), ticks, 100, data.journal().corruption(), 0.03);
            fit(c, back ? "=" + JournalText.OTHER_HAND + c.words("archivist.relicforge.marginalia." + Math.floorMod(Seeds.ofString(q), MARGINALIA))
                    : "research.relicforge.inquiry." + q, sx + 8, y - 1, sw - 8, ROW_TEXT, 0.75f);
            y += 9;
        }
        if (data.journal().cured()) {
            // rf423: and a note from it, in its own hand, a different one each Finding.
            String note = "archivist.relicforge.cured.note." + Math.floorMod(r.findings().size(), CURED_NOTES);
            y += c.paragraph(note, sx, y + 1, sw, SEAL, 0.75f) + 2;
        }
        y += 4;
        List<Finding> fs = r.findings();
        if (fs.isEmpty()) {
            c.paragraph("ledger.relicforge.research.empty", ox + LIST_X + 2, oy + LIST_Y + 2, LIST_W - 4, MUTED);
            c.paragraph("ledger.relicforge.research.intro", sx, y, sw, MUTED);
            return;
        }
        for (int i = scroll; i < Math.min(fs.size(), scroll + visible()); i++) {
            Finding f = fs.get(i);
            drawRowFrame(c, ox, oy, i, mx, my);
            int ry = oy + listY() + (i - scroll) * ROW;
            mark(c, ox + LIST_X + 4, ry + 3, gradeColour(f.grade()));
            fit(c, writeup(i, f), ox + LIST_X + 12, ry + 1, LIST_W - 16, INK, 0.75f);
            c.scaled("ledger.relicforge.research.row", ox + LIST_X + 12, ry + 10, 0.75f, MUTED, f.day(), Math.round(f.paid()));
            if (!f.title().isEmpty()) c.scaled("ledger.relicforge.research.titled", ox + LIST_X + LIST_W - 30, ry + 10, 0.75f, FIRST_GOLD);
        }
        drawScroll(c, ox, oy);
        // The chosen Finding.
        int i = Math.min(selected, fs.size() - 1);
        Finding f = fs.get(i);
        heading(c, "research.relicforge.grade." + f.grade().id(), sx, y, sw, gradeColour(f.grade()));
        y += 12;
        y += c.paragraph(writeup(i, f), sx, y, sw, INK) + 2;
        String place = r.words().getOrDefault("p" + i, f.place());
        fit(c, "ledger.relicforge.research.when", sx, y - 1, sw, MUTED, 0.75f, f.day(), place);
        y += 9;
        c.scaled("ledger.relicforge.research.scored", sx, y, 0.75f, VALUE, Math.round(f.score()), Math.round(f.paid()));
        y += 9;
        if (f.inquiry()) {
            c.scaled("ledger.relicforge.research.answered", sx, y, 0.75f, 0xFF6FA3D8);
            y += 9;
        }
        if (!f.title().isEmpty()) fit(c, "ledger.relicforge.research.earned", sx, y - 1, sw, FIRST_GOLD, 0.75f, f.title());
    }

    private void drawTitles(Canvas c, int ox, int oy, int mx, int my) {
        ResearchPage r = data.research();
        for (TitleFilter f : TitleFilter.values()) {
            int fx = LIST_X + f.ordinal() * (FILTER_W + 4);
            boolean on = f == titleFilter, hover = !on && in(mx, my, fx, FILTER_Y, FILTER_W, FILTER_H);
            plate(c, ox + fx, oy + FILTER_Y, FILTER_W, FILTER_H, on, hover);
            String key = "ledger.relicforge.titles.filter." + f.name().toLowerCase(java.util.Locale.ROOT);
            c.scaled(key, ox + fx + FILTER_W / 2f - c.width(key) * 0.375f, oy + FILTER_Y + 2, 0.75f, on ? BRASS : hover ? INK : MUTED);
        }
        int sx = ox + SIDE_X + 2, sw = SIDE_W - 4;
        if (titleFilter == TitleFilter.FIRSTS) {
            drawFirsts(c, ox, oy, mx, my, sx, sw);
            return;
        }
        drawSlots(c, r, sx, oy + LIST_Y, sw);
        int y = oy + LIST_Y + 36;
        List<Title> ts = r.titles();
        if (ts.isEmpty()) {
            c.paragraph("ledger.relicforge.titles.empty", ox + LIST_X + 2, oy + listY() + 2, LIST_W - 4, MUTED);
            c.paragraph("ledger.relicforge.titles.intro", sx, y, sw, MUTED);
            return;
        }
        for (int i = scroll; i < Math.min(ts.size(), scroll + visible()); i++) {
            Title t = ts.get(i);
            drawRowFrame(c, ox, oy, i, mx, my);
            int ry = oy + listY() + (i - scroll) * ROW;
            mark(c, ox + LIST_X + 4, ry + 3, rankColour(t.rank()));
            fit(c, "=" + t.name(), ox + LIST_X + 12, ry + 1, LIST_W - 40, t.first() ? FIRST_GOLD : INK, 0.75f);
            int slot = r.slotOf(t.key());
            if (slot >= 0) c.scaled("ledger.relicforge.titles.worn", ox + LIST_X + LIST_W - 26, ry + 2, 0.75f, GOOD, slot + 1);
            c.scaled("rarity.relicforge." + t.rank().id(), ox + LIST_X + 12, ry + 10, 0.75f, rankColour(t.rank()));
            c.scaled("ledger.relicforge.titles.day", ox + LIST_X + 60, ry + 10, 0.75f, MUTED, t.day());
        }
        drawScroll(c, ox, oy);
        Title t = ts.get(Math.min(selected, ts.size() - 1));
        heading(c, "=" + t.name(), sx, y, sw, t.first() ? FIRST_GOLD : rankColour(t.rank()));
        y += 12;
        c.scaled(t.first() ? "ledger.relicforge.titles.rank_first" : "ledger.relicforge.titles.rank", sx, y, 0.75f, rankColour(t.rank()),
                rankWord(t.rank()), t.day());
        y += 9;
        String deed = r.words().get("t:" + t.key());
        if (deed != null) {
            fit(c, "=" + deed, sx, y - 1, sw, ROW_TEXT, 0.75f);
            y += 10;
        }
        boolean awake = r.awake().getOrDefault(t.key(), true);
        String conduct = r.words().get("c:" + t.key());
        for (ResearchPage.Line l : r.lines().getOrDefault(t.key(), List.of())) {
            if (y > oy + BUTTON_Y - 10) break;
            int col = l.boon() ? (awake ? GOOD : ASLEEP) : QUIRK;
            c.fill(sx, y + 2, sx + 3, y + 5, col);
            fit(c, "=" + l.text(), sx + 6, y - 1, sw - 6, col, 0.75f);
            y += 9;
        }
        if (conduct != null && y <= oy + BUTTON_Y - 10)
            c.scaled(awake ? "ledger.relicforge.titles.conduct" : "research.relicforge.conduct.broken", sx, y, 0.75f, awake ? MUTED : BAD, conduct);
        // Wear it: a button per slot this rank opens; the slot it's in takes it off.
        int slots = Math.max(1, r.slots()), bw = (sw - 4 * (slots - 1)) / slots, by = oy + BUTTON_Y;
        int at = r.slotOf(t.key());
        for (int i = 0; i < slots; i++) {
            int bx = sx + i * (bw + 4);
            boolean ready = r.readyIn(i) <= 0, hover = ready && in(mx, my, bx - ox, BUTTON_Y, bw, 14);
            if (!ready) button(c, bx, by, bw, "ledger.relicforge.titles.slot_wait", false, false, MUTED, i + 1);
            else if (at == i) button(c, bx, by, bw, "ledger.relicforge.titles.take_off", true, hover, BAD, i + 1);
            else button(c, bx, by, bw, "ledger.relicforge.titles.wear", true, hover, BRASS, i + 1);
        }
    }

    /** The title slots along the top: what each holds, and the ranks that open the rest. */
    private void drawSlots(Canvas c, ResearchPage r, int x, int y, int w) {
        heading(c, "ledger.relicforge.titles.slots", x, y, w, BRASS);
        int n = Math.max(Dossier.MAX_WORN, r.slots()); // New Leaf, Many Names: a fourth when it is open
        int sw = (w - 4 * (n - 1)) / n;
        for (int i = 0; i < n; i++) {
            int bx = x + i * (sw + 4), by = y + 12;
            boolean open = i < r.slots();
            c.fill(bx, by, bx + sw, by + 18, open ? ForgeFrame.PLATE : 0xFF241A12);
            Draw.outline(c, bx, by, sw, 18, open ? ForgeFrame.BRASS_DARK : 0xFF3A2C1F);
            if (!open) {
                c.scaled("ledger.relicforge.titles.slot_locked", bx + 3, by + 5, 0.75f, 0xFF6A6050, rankName(Dossier.SLOT_RANKS[i]));
                continue;
            }
            Title t = r.title(r.wornIn(i));
            if (t == null) c.scaled("ledger.relicforge.titles.slot_empty", bx + 3, by + 5, 0.75f, MUTED, i + 1);
            else {
                c.fill(bx + 1, by + 1, bx + 3, by + 17, rankColour(t.rank()));
                fit(c, "=" + t.name(), bx + 5, by + 4, sw - 7, t.first() ? FIRST_GOLD : INK, 0.75f);
            }
        }
    }

    private void drawFirsts(Canvas c, int ox, int oy, int mx, int my, int sx, int sw) {
        List<ResearchPage.FirstNote> fs = data.research().firsts();
        c.paragraph("ledger.relicforge.titles.firsts_intro", sx, oy + LIST_Y, sw, MUTED);
        if (fs.isEmpty()) {
            c.paragraph("ledger.relicforge.titles.firsts_empty", ox + LIST_X + 2, oy + listY() + 2, LIST_W - 4, MUTED);
            return;
        }
        for (int i = scroll; i < Math.min(fs.size(), scroll + visible()); i++) {
            ResearchPage.FirstNote f = fs.get(i);
            drawRowFrame(c, ox, oy, i, mx, my);
            int ry = oy + listY() + (i - scroll) * ROW;
            mark(c, ox + LIST_X + 4, ry + 3, FIRST_GOLD);
            fit(c, "=" + f.title(), ox + LIST_X + 12, ry + 1, LIST_W - 16, FIRST_GOLD, 0.75f);
            fit(c, "ledger.relicforge.titles.first_line", ox + LIST_X + 12, ry + 9, LIST_W - 16, MUTED, 0.75f, f.player(), f.day());
        }
        drawScroll(c, ox, oy);
        ResearchPage.FirstNote f = fs.get(Math.min(selected, fs.size() - 1));
        int sy = oy + LIST_Y + 40;
        heading(c, "=" + f.title(), sx, sy, sw, FIRST_GOLD);
        fit(c, "ledger.relicforge.titles.first_line", sx, sy + 13, sw, INK, 0.75f, f.player(), f.day());
    }

    private static final int ANNEX_TEAL = 0xFF4FE0C8, RISK_RED = 0xFFE07A6A;

    private void fit(Canvas c, String key, int x, int y, int maxW, int colour) {
        fit(c, key, x, y, maxW, colour, 1f);
    }

    /**
     * One line kept inside {@code maxW} at its own size (every row reads the same size): one too long is clipped to the
     * box and slides to its end and back, like the Pocket's names (hovering gives it whole). Small text sits a pixel lower.
     */
    private void fit(Canvas c, String key, int x, int y, int maxW, int colour, float scale, Object... args) {
        float w = c.width(key, args) * scale;
        int ty = scale == 1f ? y : y + 1;
        if (w <= maxW) {
            if (scale == 1f) c.text(key, x, y, colour, args);
            else c.scaled(key, x, ty, scale, colour, args);
            return;
        }
        c.tip(x, y - 2, maxW, 12, key, args);
        float off = Math.round(slide(w - maxW) / scale) * scale;
        c.clip(x, y - 1, maxW, (int) Math.ceil(9 * scale) + 2);
        c.scaled(key, x - off, ty, scale, colour, args);
        c.unclip();
    }

    /** How far a line {@code over} pixels too long has slid: a rest at each end, a pixel a tick between. */
    private float slide(float over) {
        float rest = 30, t = (ticks + partial) % (2 * (rest + over));
        if (t < rest) return 0;
        if (t < rest + over) return t - rest;
        if (t < 2 * rest + over) return over;
        return over - (t - 2 * rest - over);
    }

    private static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // --- clicks ----------------------------------------------------------------------------------------------------

    /** A click at (x, y) in book coordinates: switches tab or row, toggles a risk, or returns what to ask the server. */
    public Action click(int x, int y) {
        int was = readingEntry;
        boolean read = was > 0 && ticks - readingSince >= READ_TICKS;
        Action a = press(x, y);
        // rf418: a journal entry put down after it was read burns away (from the board, into the Journal's scraps).
        if (read && a == null && shownEntry() != was) return putDown(was);
        return a;
    }

    /** The screen is closing: an entry on show long enough is read. */
    public Action close() {
        return readingEntry > 0 && ticks - readingSince >= READ_TICKS ? putDown(readingEntry) : null;
    }

    private Action putDown(int entry) {
        fadeEntry = entry;
        fadeTicks = FADE_TICKS;
        readingEntry = 0;
        return new Action(Action.Kind.READ, Integer.toString(entry), 0);
    }

    private Action press(int x, int y) {
        if (tab == Tab.BOARD && fadeTicks > 0 && y >= LIST_Y && x >= SIDE_X) return null; // a page burning over the panel
        if (y >= TAB_Y && y < TAB_Y + TAB_H) {
            List<Tab> tabs = tabs();
            for (int ti = 0; ti < tabs.size(); ti++) {
                boolean laid = tabX != null && tabX.length == tabs.size();
                if (in(x, y, laid ? tabX[ti] : TAB_X + ti * (tabW() + 2), TAB_Y, laid ? tabWs[ti] : tabW(), TAB_H)) tab(tabs.get(ti));
            }
            return null;
        }
        if (tab == Tab.TITLES && y >= FILTER_Y && y < FILTER_Y + FILTER_H) {
            for (TitleFilter f : TitleFilter.values()) if (in(x, y, LIST_X + f.ordinal() * (FILTER_W + 4), FILTER_Y, FILTER_W, FILTER_H)) titleFilter(f);
            return null;
        }
        if (tab == Tab.PAGES && y >= FILTER_Y && y < FILTER_Y + FILTER_H) {
            for (LeafFilter f : LeafFilter.values()) {
                if (!in(x, y, LIST_X + f.ordinal() * (FILTER_W + 4), FILTER_Y, FILTER_W, FILTER_H)) continue;
                // The Margin opens its own screen (New Leaf depth pass), once a page has been turned.
                if (f == LeafFilter.MARGIN) return data.leaves().leaves() > 0 ? new Action(Action.Kind.MARGIN, "", 0) : null;
                leafFilter(f);
            }
            return null;
        }
        if (tab == Tab.PAGES && leafFilter == LeafFilter.TURN) {
            Action a = pressTurn(x, y);
            if (a != null || in(x, y, SIDE_X, LIST_Y, SIDE_W, H - LIST_Y)) return a;
        }
        if (tab == Tab.BOARD && y >= FILTER_Y && y < FILTER_Y + FILTER_H) {
            for (Filter f : Filter.values()) if (in(x, y, LIST_X + f.ordinal() * (FILTER_W + 4), FILTER_Y, FILTER_W, FILTER_H)) filter(f);
            return null;
        }
        if (in(x, y, LIST_X, listY(), LIST_W, visible() * ROW)) {
            int i = scroll + (y - listY()) / ROW;
            if (i < rows()) selected = i;
            leafArmed = false;
            return null;
        }
        int sx = SIDE_X + 2, sw = SIDE_W - 4, by = BUTTON_Y;
        if (tab == Tab.BOARD && selected < specials()) {
            if (special(selected) == KERNEL && data.journal().hasKernel() && in(x, y, sx, by, sw, 14)) return new Action(Action.Kind.SEND, "", 0);
            return null;
        }
        if (tab == Tab.BOARD && !offers().isEmpty()) {
            Board.Offer o = offers().get(Math.min(selected - specials(), offers().size() - 1));
            // The risks' rows sit under the description: find them the way draw lays them out.
            int ry = lastRiskTop;
            for (Modifier m : Modifier.risks(o)) {
                if (in(x, y, sx, ry, sw, 9)) {
                    if (!mods.remove(m)) mods.add(m);
                    return null;
                }
                ry += 9;
            }
            if (in(x, y, sx, by, sw, 14) && !locked(o) && !taken(o) && !full()) {
                Action a = new Action(Action.Kind.ACCEPT, o.key(), Modifier.bits(mods.stream().filter(m -> m.fits(o)).toList()));
                mods.clear();
                return a;
            }
        }
        if (tab == Tab.TITLES && titleFilter == TitleFilter.MINE && !data.research().titles().isEmpty()) {
            ResearchPage r = data.research();
            Title t = r.titles().get(Math.min(selected, r.titles().size() - 1));
            int slots = Math.max(1, r.slots()), bw = (sw - 4 * (slots - 1)) / slots;
            for (int i = 0; i < slots; i++) {
                if (!in(x, y, sx + i * (bw + 4), by, bw, 14) || r.readyIn(i) > 0) continue;
                return new Action(Action.Kind.WEAR, r.slotOf(t.key()) == i ? "" : t.key(), i);
            }
        }
        if (tab == Tab.CONTRACTS && !data.contracts().isEmpty()) {
            Contract k = data.contracts().get(Math.min(selected, data.contracts().size() - 1));
            int half = (sw - 4) / 2;
            if (in(x, y, sx, by, half, 14)) return new Action(Action.Kind.TRACK, k.offer().key(), 0);
            if (in(x, y, sx + half + 4, by, half, 14)) return new Action(Action.Kind.ABANDON, k.offer().key(), 0);
        }
        return null;
    }

    // --- rf418: the Archivist's journal -----------------------------------------------------------------------------

    /** The board's row for the Kernel the Ledger wants sent upstairs (other special rows are journal entries). */
    private static final int KERNEL = -1;
    /** The board's row for the cracks in the wall (rf421): the one new contract, in the journal's hand. */
    private static final int OUTSIDE = -2;
    /** How long an entry must be on show to count as read, and how long it takes to burn away. */
    static final int READ_TICKS = 40, FADE_TICKS = 30;
    /** How many marginalia answer back (archivist.relicforge.marginalia.N). */
    static final int MARGINALIA = 6;
    /** How many notes the cured Archivist leaves on the Research page (archivist.relicforge.cured.note.N). */
    static final int CURED_NOTES = 6;
    private static final int VELLUM = 0xFFE6DCC2, VELLUM_EDGE = 0xFFB9A27A, INK_DARK = 0xFF2B2117, SEAL = 0xFF5FB0FF, ASH = 0xFF2A1A10;
    private int readingEntry, readingSince, fadeEntry, fadeTicks;

    /** The tabs on show: the Journal only once there's something in it. */
    public List<Tab> tabs() {
        List<Tab> l = new ArrayList<>(List.of(Tab.values()));
        if (!data.journal().any()) l.remove(Tab.JOURNAL);
        if (data.transcended().isEmpty()) l.remove(Tab.TRANSCENDED);
        if (!data.leaves().any()) l.remove(Tab.PAGES);
        if (data.halls().isEmpty()) l.remove(Tab.HALL);
        return l;
    }

    /** Tab plates narrow to make room for the Journal's, keeping the Renown bar where it was. */
    private static String tabKey(Tab t) {
        return "ledger.relicforge.tab." + t.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** The count on a tab's label. */
    private Object tabArg(Tab t, int rank) {
        return t == Tab.CONTRACTS ? data.contracts().size() + "/" + Renown.slots(rank) : t == Tab.BOARD ? data.offers().size()
                : t == Tab.UNMADE ? data.unmade().size() : t == Tab.RESEARCH ? data.research().findings().size()
                : t == Tab.TITLES ? data.research().titles().size() : t == Tab.JOURNAL ? data.journal().scraps().size()
                : t == Tab.TRANSCENDED ? data.transcended().size()
                : t == Tab.PAGES ? data.leaves().leaves() + "/" + com.jams.relicforge.core.leaf.Leaves.MAX
                : t == Tab.HALL ? data.halls().size()
                : legend() ? data.annex().size() : "-";
    }

    private int[] tabX, tabWs;
    private float tabScale = 1f;

    /**
     * Where the tabs sit: each as wide as its label (and a share of what's left over), so a long one ("Research (45)")
     * isn't squeezed into the same box as "Annex (-)". Every label is the same size: full size, or all small when they
     * won't fit; one still too long slides.
     */
    private void layTabs(Canvas c, List<Tab> tabs, int rank) {
        int n = tabs.size(), room = (Tab.TITLES.ordinal() + 1) * TAB_STEP - 2 - 2 * (n - 1);
        int[] lw = new int[n];
        tabScale = 1f;
        for (float s : new float[]{1f, 0.75f}) {
            tabScale = s;
            int sum = 0;
            for (int i = 0; i < n; i++) sum += lw[i] = (int) Math.ceil(c.width(tabKey(tabs.get(i)), tabArg(tabs.get(i), rank)) * s) + 6;
            if (sum <= room) break;
        }
        int sum = 0;
        for (int w : lw) sum += w;
        int spare = room - sum;
        tabX = new int[n];
        tabWs = new int[n];
        int x = TAB_X;
        for (int i = 0; i < n; i++) {
            int w = spare >= 0 ? lw[i] + spare / n + (i < spare % n ? 1 : 0) : room / n;
            tabX[i] = x;
            tabWs[i] = w;
            x += w + 2;
        }
    }

    private int tabW() {
        return (Tab.TITLES.ordinal() + 1) * TAB_STEP / tabs().size() - 2;
    }

    /** The board's special rows (the Kernel, waiting entries), above its offers. */
    private int specials() {
        return data.journal().rows();
    }

    /** What special row {@code i} is: {@link #KERNEL} or a journal entry's number. */
    private int special(int i) {
        JournalPage j = data.journal();
        if (!j.cracks().isEmpty()) {
            if (i == 0) return OUTSIDE;
            i--;
        }
        if (j.kernelWanted()) {
            if (i == 0) return KERNEL;
            i--;
        }
        return i >= 0 && i < j.waiting().size() ? j.waiting().get(i) : 0;
    }

    /** The journal entry on show on the board (0: none). */
    private int shownEntry() {
        if (tab != Tab.BOARD || selected >= specials()) return 0;
        return Math.max(0, special(selected));
    }

    private void drawSpecialRow(Canvas c, int ox, int oy, int i, int mx, int my) {
        int ry = oy + listY() + (i - scroll) * ROW;
        boolean on = i == selected, hover = !on && in(mx, my, LIST_X, ry - oy, LIST_W, ROW - 1);
        int e = special(i);
        // Vellum, not the board's card: something that doesn't belong on it.
        c.fill(ox + LIST_X, ry, ox + LIST_X + LIST_W, ry + ROW - 1, on || hover ? 0xFFF2EAD4 : VELLUM);
        Draw.outline(c, ox + LIST_X, ry, LIST_W, ROW - 1, on ? SEAL : VELLUM_EDGE);
        c.fill(ox + LIST_X + 4, ry + 4, ox + LIST_X + 9, ry + 9, SEAL); // its seal, which isn't the Ledger's
        if (e == OUTSIDE) {
            JournalPage.Crack n = data.journal().nearest(data.x(), data.z());
            fit(c, "archivist.relicforge.outside.row", ox + LIST_X + 12, ry + 1, LIST_W - 16, INK_DARK);
            fit(c, "=" + c.words("archivist.relicforge.outside.row_sub").formatted(data.journal().cracks().size(), crackWhere(n)),
                    ox + LIST_X + 12, ry + 9, LIST_W - 16, 0xFF5A4A36, 0.75f);
            return;
        }
        if (e == KERNEL) {
            fit(c, "archivist.relicforge.kernel.row", ox + LIST_X + 12, ry + 1, LIST_W - 16, INK_DARK);
            fit(c, "archivist.relicforge.kernel.row_sub", ox + LIST_X + 12, ry + 9, LIST_W - 16, 0xFF5A4A36, 0.75f);
            return;
        }
        String title = "archivist.relicforge.journal." + e + ".title";
        fit(c, "=" + JournalText.title(c.words(title), e), ox + LIST_X + 12, ry + 1, LIST_W - 16, INK_DARK);
        fit(c, "archivist.relicforge.journal.row_sub", ox + LIST_X + 12, ry + 9, LIST_W - 16, 0xFF5A4A36, 0.75f);
    }

    private void drawSpecialSide(Canvas c, int ox, int oy, int mx, int my, int e) {
        int sx = ox + SIDE_X + 2, sy = oy + LIST_Y, sw = SIDE_W - 4;
        if (e == OUTSIDE) {
            drawOutside(c, sx, sy, sw);
            return;
        }
        if (e != KERNEL) {
            drawPage(c, sx, sy, sw, e, 1f);
            return;
        }
        heading(c, "archivist.relicforge.kernel.title", sx, sy, sw, SEAL);
        c.paragraph("archivist.relicforge.kernel.desc", sx, sy + 14, sw, ROW_TEXT, 0.75f);
        int by = oy + BUTTON_Y;
        boolean has = data.journal().hasKernel(), hover = has && in(mx, my, sx - ox, BUTTON_Y, sw, 14);
        button(c, sx, by, sw, has ? "archivist.relicforge.kernel.send" : "archivist.relicforge.kernel.none", has, hover, SEAL);
    }

    /** "outside.": the order, in its hand, on vellum, and every crack open, nearest first. */
    private void drawOutside(Canvas c, int x, int y, int w) {
        int bottom = y + (H - 12 - LIST_Y);
        c.fill(x - 2, y - 2, x + w + 2, bottom, VELLUM);
        Draw.outline(c, x - 2, y - 2, w + 4, bottom - y + 2, VELLUM_EDGE);
        c.text("archivist.relicforge.outside.title", x + 2, y + 2, INK_DARK);
        int yy = y + 14;
        yy += c.paragraph("=" + JournalText.line(c.words("archivist.relicforge.outside.desc"), Journal.ENTRIES, 1), x + 2, yy, w - 4, INK_DARK, 0.75f) + 6;
        List<JournalPage.Crack> cracks = new ArrayList<>(data.journal().cracks());
        cracks.sort(java.util.Comparator.comparingDouble(k -> (k.x() - data.x()) * (k.x() - data.x()) + (k.z() - data.z()) * (k.z() - data.z())));
        for (JournalPage.Crack k : cracks) {
            if (yy > bottom - 10) break;
            c.fill(x + 2, yy + 2, x + 6, yy + 6, SEAL);
            fit(c, "=" + crackWhere(k), x + 10, yy, w - 12, INK_DARK);
            yy += 10;
        }
        c.paragraph("archivist.relicforge.outside.foot", x + 2, Math.max(yy + 4, bottom - 22), w - 4, 0xFF5A4A36, 0.75f);
    }

    /** "312 NE" to a crack from where the reader stands; the wall is only in the overworld. */
    private String crackWhere(JournalPage.Crack k) {
        if (k == null) return "";
        if (!"minecraft:overworld".equals(data.dim())) return "…";
        double dx = k.x() - data.x(), dz = k.z() - data.z();
        return (int) Math.round(Math.sqrt(dx * dx + dz * dz)) + " " + compass(dx, dz);
    }

    /** A journal entry on its page; {@code alpha} below 1 while it burns away from the edges in. */
    private void drawPage(Canvas c, int x, int y, int w, int e, float alpha) {
        int bottom = y + (H - 12 - LIST_Y);
        int a = Math.round(255 * Math.max(0, Math.min(1, alpha)));
        c.fill(x - 2, y - 2, x + w + 2, bottom, withAlpha(VELLUM, a));
        Draw.outline(c, x - 2, y - 2, w + 4, bottom - y + 2, withAlpha(VELLUM_EDGE, a));
        if (alpha < 1) {
            // Burning in from the edges.
            int burn = Math.round((1 - alpha) * 40);
            c.fill(x - 2, y - 2, x + w + 2, y - 2 + burn / 2, withAlpha(ASH, 200));
            c.fill(x - 2, bottom - burn / 2, x + w + 2, bottom, withAlpha(ASH, 200));
            c.fill(x - 2, y - 2, x - 2 + burn, bottom, withAlpha(ASH, 200));
            c.fill(x + w + 2 - burn, y - 2, x + w + 2, bottom, withAlpha(ASH, 200));
        }
        if (a < 40) return;
        int ink = withAlpha(INK_DARK, a);
        String title = "archivist.relicforge.journal." + e + ".title";
        c.text("=" + JournalText.title(c.words(title), e), x + 2, y + 2, ink);
        int yy = y + 14;
        for (int i = 1; i <= Journal.lines(e) && yy < bottom - 8; i++) {
            String raw = c.words("archivist.relicforge.journal." + e + ".line." + i);
            yy += c.paragraph("=" + JournalText.line(raw, e, i), x + 2, yy, w - 4, ink, 0.75f) + 3;
        }
    }

    private static int withAlpha(int argb, int a) {
        return (a << 24) | (argb & 0xFFFFFF);
    }

    private void drawJournal(Canvas c, int ox, int oy, int mx, int my) {
        List<Integer> scraps = data.journal().scraps();
        int sx = ox + SIDE_X + 2, sy = oy + LIST_Y, sw = SIDE_W - 4;
        if (scraps.isEmpty()) {
            c.paragraph("archivist.relicforge.journal.empty", ox + LIST_X + 2, oy + LIST_Y + 2, LIST_W - 4, MUTED);
            return;
        }
        for (int i = scroll; i < Math.min(scraps.size(), scroll + visible()); i++) {
            int e = scraps.get(i);
            drawRowFrame(c, ox, oy, i, mx, my);
            int ry = oy + listY() + (i - scroll) * ROW;
            c.fill(ox + LIST_X + 4, ry + 4, ox + LIST_X + 9, ry + 9, SEAL);
            fit(c, "=" + JournalText.title(c.words("archivist.relicforge.journal." + e + ".title"), e), ox + LIST_X + 12, ry + 5, LIST_W - 16, INK);
        }
        drawScroll(c, ox, oy);
        int e = scraps.get(Math.min(selected, scraps.size() - 1));
        // A scrap: what survived the burning, the first line and the last, ragged.
        int bottom = sy + 120;
        c.fill(sx - 2, sy - 2, sx + sw + 2, bottom, VELLUM);
        for (int k = 0; k < sw + 4; k += 6) {
            int bite = (int) Math.floorMod(Seeds.combine(e, k), 5L);
            c.fill(sx - 2 + k, bottom - bite, sx + Math.min(sw + 2, k + 4), bottom, 0xFF1E140C);
        }
        c.text("=" + JournalText.title(c.words("archivist.relicforge.journal." + e + ".title"), e), sx + 2, sy + 2, INK_DARK);
        int yy = sy + 14;
        yy += c.paragraph("=" + JournalText.line(c.words("archivist.relicforge.journal." + e + ".line.1"), e, 1), sx + 2, yy, sw - 4, INK_DARK, 0.75f) + 4;
        c.scaled("archivist.relicforge.journal.ash", sx + 2, yy, 0.75f, 0xFF7A6A52);
        yy += 10;
        int last = Journal.lines(e);
        if (last > 1)
            c.paragraph("=" + JournalText.line(c.words("archivist.relicforge.journal." + e + ".line." + last), e, last), sx + 2, yy, sw - 4, INK_DARK, 0.75f);
        c.paragraph("archivist.relicforge.journal.intro", sx, bottom + 8, sw, MUTED);
    }

    // --- Transcendent: the Transcended ---------------------------------------------------------------------------------

    /** White gold, as the rank shows. */
    private static final int WHITE_GOLD = 0xFFFFF1C4, WHITE_GOLD_INK = 0xFF8A7440;

    private void drawTranscended(Canvas c, int ox, int oy, int mx, int my) {
        List<Transcended> all = data.transcended();
        for (int i = scroll; i < Math.min(all.size(), scroll + visible()); i++) {
            Transcended t = all.get(i);
            drawRowFrame(c, ox, oy, i, mx, my);
            int ry = oy + listY() + (i - scroll) * ROW;
            c.fill(ox + LIST_X + 4, ry + 4, ox + LIST_X + 9, ry + 9, WHITE_GOLD);
            fit(c, "=" + t.relic(), ox + LIST_X + 12, ry + 3, LIST_W - 16, INK);
            fit(c, "=" + t.bearer(), ox + LIST_X + 12, ry + 10, LIST_W - 16, 0xFF5A4A36, 0.75f);
        }
        drawScroll(c, ox, oy);
        Transcended t = all.get(Math.min(selected, all.size() - 1));
        int sx = ox + SIDE_X + 2, sy = oy + LIST_Y, sw = SIDE_W - 4;
        c.text("=" + t.relic(), sx + 2, sy + 2, WHITE_GOLD_INK);
        int yy = sy + 14;
        c.scaled("ledger.relicforge.transcended.bearer", sx + 2, yy, 0.75f, MUTED, t.bearer());
        yy += 10;
        c.scaled("ledger.relicforge.transcended.day", sx + 2, yy, 0.75f, MUTED, t.day());
        yy += 14;
        c.scaled("ledger.relicforge.transcended.chorus", sx + 2, yy, 0.75f, INK_DARK);
        yy += 10;
        c.paragraph("=" + String.join(", ", t.chorus()), sx + 2, yy, sw - 4, INK_DARK, 0.75f);
    }

    // --- Seasons: the Hall of Records ----------------------------------------------------------------------------------

    /** Newest season first: its name and number down the list, its records on the side. */
    private void drawHall(Canvas c, int ox, int oy, int mx, int my) {
        List<Hall> all = data.halls();
        for (int i = scroll; i < Math.min(all.size(), scroll + visible()); i++) {
            Hall h = all.get(all.size() - 1 - i);
            drawRowFrame(c, ox, oy, i, mx, my);
            int ry = oy + listY() + (i - scroll) * ROW;
            c.fill(ox + LIST_X + 4, ry + 4, ox + LIST_X + 9, ry + 9, 0xFF8C7B5E);
            fit(c, "=" + h.name(), ox + LIST_X + 12, ry + 3, LIST_W - 16, INK);
            fit(c, "ledger.relicforge.hall.season", ox + LIST_X + 12, ry + 10, LIST_W - 16, 0xFF5A4A36, 0.75f, h.season());
        }
        drawScroll(c, ox, oy);
        Hall h = all.get(all.size() - 1 - Math.min(selected, all.size() - 1));
        int sx = ox + SIDE_X + 2, sy = oy + LIST_Y;
        c.text("=" + h.name(), sx + 2, sy + 2, INK_DARK);
        int yy = sy + 14, bottom = oy + H - 14;
        String last = "";
        for (String line : h.lines()) {
            String[] f = line.split("\\|", -1);
            if (f.length < 3) continue;
            if (!f[0].equals(last)) {
                if (yy > bottom) break;
                yy += last.isEmpty() ? 0 : 3;
                c.scaled("ledger.relicforge.hall.head." + f[0], sx + 2, yy, 0.75f, MUTED);
                yy += 9;
                last = f[0];
            }
            if (yy > bottom) break;
            Object[] args = f.length > 3 ? new Object[] {f[1], f[2], f[3]} : new Object[] {f[1], f[2]};
            c.scaled("ledger.relicforge.hall." + f[0], sx + 6, yy, 0.7f, INK_DARK, args);
            yy += 8;
        }
    }

    // --- New Leaf: the Pages ----------------------------------------------------------------------------------------

    private LeafFilter leafFilter = LeafFilter.TURN;
    /** The Echo picked from the fresh page's offer (-1: none yet), and whether the turn button has been pressed once. */
    private int leafEcho = -1;
    private boolean leafArmed;
    /** Where draw last put the offered Echoes' rows. */
    private int lastEchoTop;

    public void leafFilter(LeafFilter f) {
        leafFilter = f;
        selected = 0;
        scroll = 0;
        leafArmed = false;
    }

    private void drawPages(Canvas c, int ox, int oy, int mx, int my) {
        com.jams.relicforge.core.leaf.LeafPage l = data.leaves();
        for (LeafFilter f : LeafFilter.values()) {
            if (f == LeafFilter.MARGIN && l.leaves() <= 0) continue;
            int fx = LIST_X + f.ordinal() * (FILTER_W + 4);
            boolean on = f == leafFilter, hover = !on && in(mx, my, fx, FILTER_Y, FILTER_W, FILTER_H);
            plate(c, ox + fx, oy + FILTER_Y, FILTER_W, FILTER_H, on, hover);
            String key = "leaf.relicforge.filter." + f.name().toLowerCase(java.util.Locale.ROOT);
            c.scaled(key, ox + fx + FILTER_W / 2f - c.width(key) * 0.375f, oy + FILTER_Y + 2, 0.75f, on ? BRASS : hover ? INK : MUTED);
        }
        int sx = ox + SIDE_X + 2, sy = oy + LIST_Y, sw = SIDE_W - 4;
        // Where the reader stands: pages turned, what XP costs now, the Path walked.
        c.scaled("leaf.relicforge.status", sx, sy, 0.75f, VALUE, l.leaves(), com.jams.relicforge.core.leaf.Leaves.MAX,
                com.jams.relicforge.core.leaf.Leaves.penaltyPercent(l.leaves()));
        if (!l.path().isEmpty()) {
            com.jams.relicforge.core.leaf.Path now = com.jams.relicforge.core.leaf.Path.byId(l.path());
            c.scaled("leaf.relicforge.walking", sx, sy + 9, 0.75f, now == null ? MUTED : now.ink, c.words("leaf.relicforge.path." + l.path()));
        }
        int y = sy + 22;
        if (leafFilter == LeafFilter.PAGES) {
            drawTurnedPages(c, ox, oy, mx, my, sx, y, sw);
            return;
        }
        com.jams.relicforge.core.leaf.Path[] paths = com.jams.relicforge.core.leaf.Path.values();
        java.util.Set<com.jams.relicforge.core.leaf.Path> walked = java.util.EnumSet.noneOf(com.jams.relicforge.core.leaf.Path.class);
        for (com.jams.relicforge.core.leaf.LeafBook.Page pg : l.pages()) walked.add(pg.path());
        for (int i = scroll; i < Math.min(paths.length, scroll + visible()); i++) {
            com.jams.relicforge.core.leaf.Path p = paths[i];
            drawRowFrame(c, ox, oy, i, mx, my);
            int ry = oy + listY() + (i - scroll) * ROW;
            mark(c, ox + LIST_X + 4, ry + 3, p.ink);
            fit(c, "leaf.relicforge.path." + p.id(), ox + LIST_X + 12, ry + 1, LIST_W - 16, INK, 0.75f);
            if (walked.contains(p)) c.scaled("leaf.relicforge.walked", ox + LIST_X + 12, ry + 10, 0.75f, MUTED);
        }
        drawScroll(c, ox, oy);
        com.jams.relicforge.core.leaf.Path p = paths[Math.min(selected, paths.length - 1)];
        heading(c, "leaf.relicforge.path." + p.id(), sx, y, sw, p.ink);
        y += 12;
        y += c.paragraph("leaf.relicforge.path." + p.id() + ".shift", sx, y, sw, ROW_TEXT, 0.75f) + 2;
        y += c.paragraph("leaf.relicforge.path." + p.id() + ".cost", sx, y, sw, QUIRK, 0.75f) + 6;
        if (!l.canTurn()) {
            String why = l.leaves() >= com.jams.relicforge.core.leaf.Leaves.MAX ? "leaf.relicforge.cant.max"
                    : l.level() < com.jams.relicforge.core.leaf.Leaves.LEVEL ? "leaf.relicforge.cant.level" : "leaf.relicforge.cant.board";
            c.paragraph(why, sx, y, sw, MUTED, 0.75f);
            lastEchoTop = -1;
            return;
        }
        List<String> offers = l.offers();
        if (!offers.isEmpty()) {
            c.scaled("leaf.relicforge.echo_heading", sx, y, 0.75f, BRASS);
            y += 10;
        }
        lastEchoTop = y - oy;
        for (int i = 0; i < offers.size(); i++) {
            boolean on = i == leafEcho, hover = !on && in(mx, my, SIDE_X + 2, y - oy, sw, 10);
            if (on || hover) c.fill(sx - 1, y - 1, sx + sw, y + 9, ForgeFrame.PLATE_HOVER);
            c.fill(sx + 1, y + 2, sx + 5, y + 6, on ? GOOD : MUTED);
            fit(c, "leaf.relicforge.echo." + offers.get(i), sx + 8, y, sw - 10, on ? GOOD : INK, 0.75f);
            y += 10;
        }
        if (leafEcho >= 0 && leafEcho < offers.size() && y < oy + BUTTON_Y - 12)
            c.paragraph("leaf.relicforge.echo." + offers.get(leafEcho) + ".desc", sx, y + 2, sw, MUTED, 0.75f);
        boolean ready = offers.isEmpty() || (leafEcho >= 0 && leafEcho < offers.size());
        boolean hover = ready && in(mx, my, SIDE_X + 2, BUTTON_Y, sw, 14);
        if (leafArmed && ready) button(c, sx, oy + BUTTON_Y, sw, "leaf.relicforge.turn_confirm", true, hover, BAD, l.level(), l.points());
        else button(c, sx, oy + BUTTON_Y, sw, ready ? "leaf.relicforge.turn" : "leaf.relicforge.pick_echo", ready, hover, BRASS);
    }

    private void drawTurnedPages(Canvas c, int ox, int oy, int mx, int my, int sx, int y, int sw) {
        List<com.jams.relicforge.core.leaf.LeafBook.Page> pages = data.leaves().pages();
        if (pages.isEmpty()) {
            c.paragraph("leaf.relicforge.no_pages", ox + LIST_X + 2, oy + listY() + 2, LIST_W - 4, MUTED);
            return;
        }
        for (int i = scroll; i < Math.min(pages.size(), scroll + visible()); i++) {
            com.jams.relicforge.core.leaf.LeafBook.Page pg = pages.get(i);
            drawRowFrame(c, ox, oy, i, mx, my);
            int ry = oy + listY() + (i - scroll) * ROW;
            mark(c, ox + LIST_X + 4, ry + 3, pg.path().ink);
            fit(c, "=" + c.words("leaf.relicforge.page_row").formatted(com.jams.relicforge.core.leaf.Leaves.roman(pg.number()),
                    c.words("leaf.relicforge.path." + pg.path().id())), ox + LIST_X + 12, ry + 1, LIST_W - 16, INK, 0.75f);
            c.scaled("ledger.relicforge.titles.day", ox + LIST_X + 12, ry + 10, 0.75f, MUTED, pg.day());
        }
        drawScroll(c, ox, oy);
        com.jams.relicforge.core.leaf.LeafBook.Page pg = pages.get(Math.min(selected, pages.size() - 1));
        heading(c, "=" + c.words("leaf.relicforge.page_row").formatted(com.jams.relicforge.core.leaf.Leaves.roman(pg.number()),
                c.words("leaf.relicforge.path." + pg.path().id())), sx, y, sw, pg.path().ink);
        y += 12;
        if (pg.echo() != null) {
            c.scaled("leaf.relicforge.page_echo", sx, y, 0.75f, GOOD, c.words("leaf.relicforge.echo." + pg.echo().id()));
            y += 9;
            y += c.paragraph("leaf.relicforge.echo." + pg.echo().id() + ".desc", sx, y, sw, MUTED, 0.75f) + 4;
        }
        c.scaled("leaf.relicforge.page_paragon", sx, y, 0.75f, MUTED, pg.paragon());
        y += 9;
        c.scaled("ledger.relicforge.titles.day", sx, y, 0.75f, MUTED, pg.day());
    }

    /** A press on the fresh page's side: an Echo picked, or the turn button (twice: the first press only arms it). */
    private Action pressTurn(int x, int y) {
        com.jams.relicforge.core.leaf.LeafPage l = data.leaves();
        if (!l.canTurn() || x < SIDE_X) return null;
        int sw = SIDE_W - 4;
        List<String> offers = l.offers();
        if (lastEchoTop >= 0 && y >= lastEchoTop && y < lastEchoTop + offers.size() * 10) {
            int i = (y - lastEchoTop) / 10;
            if (i != leafEcho) leafArmed = false;
            leafEcho = i;
            return null;
        }
        boolean ready = offers.isEmpty() || (leafEcho >= 0 && leafEcho < offers.size());
        if (!ready || !in(x, y, SIDE_X + 2, BUTTON_Y, sw, 14)) return null;
        if (!leafArmed) {
            leafArmed = true;
            return null;
        }
        leafArmed = false;
        com.jams.relicforge.core.leaf.Path[] paths = com.jams.relicforge.core.leaf.Path.values();
        String path = paths[Math.min(selected, paths.length - 1)].id();
        String echo = offers.isEmpty() ? "" : offers.get(leafEcho);
        leafEcho = -1;
        return new Action(Action.Kind.TURN, path + "|" + echo, 0);
    }

    /** Where draw last put the first risk row (it follows the description, whose height the canvas measured). */
    private int lastRiskTop;

    public List<Modifier> risks() {
        return new ArrayList<>(mods);
    }
}
