package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneDef;
import com.jams.relicforge.core.rune.Stroke;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The words of writs (design automation/inscriptions/writs-design.md), from data packs. Pure.
 * <pre>
 * relicforge/writ/&lt;module&gt;.json       { "deed": ["struck", "pressure"], "takes": "intake", "gives": "outflow" }
 * relicforge/writ/&lt;grand work&gt;.json   { "crown": [5 words], "folios": [[6 words], ...], "countersign": [3 words] }
 * relicforge/writ_mark/&lt;id&gt;.json      { "shape": "wdwqw", "mark": "matter", "of": "crude" }
 * </pre>
 * A module's deed is two words (any rune but a module's own); what it takes and gives default by what it handles
 * (Intake and Outflow for items, Trough for fluids alone, Not for neither). Marks are the writ's own runes, never cut
 * in an array: one per frame tier ({@code matter}), per element ({@code element}) and per rank ({@code rank}). A word
 * is read by its shape, against the runes first and the marks after, so no mark may share a rune's shape.
 * <p>The writ language's own glyphs (design automation/writ-language) are data too:
 * <pre>
 * relicforge/glyph/&lt;id&gt;.json         { "shape": "wqq", "op": "left", "tier": "crude" }
 *                                     { "shape": "edwd", "op": "mark", "of": "ore", "tier": "tempered" }
 *                                     { "shape": "wwa", "op": "num", "arg": 2, "tier": "tempered" }
 * </pre>
 * A glyph's shape may not be a rune's or a mark's. The rest of the language is runes a module already has: its own
 * rune is the seal, its two deed words its deeds, Intake and Outflow are Take and Give, the element marks are marks.
 * <p>A grand work's writ ({@link GrandWrits}) is a crown folio (its matter mark, then five words) and one more folio of
 * six words per other wall; a work whose core is no relic has its countersign (three beads in the crown's girdle) here.
 */
public final class WritBook {
    public static final String FOLDER = "writ/", MARKS = "writ_mark/", GLYPHS = "glyph/";
    /** The tiers' names, as matter marks name them. */
    public static final List<String> TIERS = List.of("crude", "tempered", "resonant");
    /** What a chamber cuts when there's nothing for it (no focus, nothing taken in). */
    public static final String NONE = "not";

    /** One module's words: its deed, what it takes in, what it gives out. */
    public record Entry(List<String> deed, String takes, String gives) {
        public Entry {
            deed = List.copyOf(deed);
        }
    }

    /** A grand work's words: its crown's five (after the matter mark), each other folio's six, its countersign (null for a relic core's). */
    public record Grand(List<String> crown, List<List<String>> folios, List<String> countersign) {
        public Grand {
            crown = List.copyOf(crown);
            List<List<String>> f = new ArrayList<>();
            for (List<String> l : folios) f.add(List.copyOf(l));
            folios = List.copyOf(f);
            countersign = countersign == null ? null : List.copyOf(countersign);
        }
    }

    /** A mark: its shape, what kind (matter, element, rank), and what of. */
    public record Mark(String id, String shape, String mark, String of) {}

    /** One of the writ language's own glyphs, as the data gives it. */
    public record GlyphDef(String id, String shape, Glyph.Op op, int arg, String of, int tier) {}

    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final Map<String, Grand> grands = new LinkedHashMap<>();
    private final Map<String, Mark> marks = new LinkedHashMap<>();
    private final Map<String, Mark> byShape = new LinkedHashMap<>();
    private final Map<String, GlyphDef> glyphs = new LinkedHashMap<>();
    private final Map<String, GlyphDef> glyphByShape = new LinkedHashMap<>();

    public static final WritBook EMPTY = new WritBook();

    public record Result(WritBook book, List<String> errors) {}

    public static Result load(List<PoolLoader.RawFile> files) {
        WritBook b = new WritBook();
        List<String> errors = new ArrayList<>();
        for (PoolLoader.RawFile f : files) {
            boolean entry = f.path().startsWith(FOLDER), mark = f.path().startsWith(MARKS), glyph = f.path().startsWith(GLYPHS);
            if (!(entry || mark || glyph) || !f.path().endsWith(".json")) continue;
            String name = f.path().substring((entry ? FOLDER : mark ? MARKS : GLYPHS).length(), f.path().length() - 5);
            if (name.contains("/")) continue;
            try {
                Map<String, Object> m = Json.parseObject(f.text());
                if (glyph) {
                    String shape = Stroke.canonical(String.valueOf(m.get("shape")));
                    Glyph.Op op = Glyph.Op.valueOf(String.valueOf(m.get("op")).toUpperCase(java.util.Locale.ROOT));
                    if (op == Glyph.Op.SEAL || op == Glyph.Op.TAKE || op == Glyph.Op.GIVE || op == Glyph.Op.DEED || op == Glyph.Op.WORD) {
                        throw new IllegalArgumentException(op + " is a module's own rune, not a glyph");
                    }
                    int tier = TIERS.indexOf(String.valueOf(m.getOrDefault("tier", "crude")));
                    if (tier < 0) tier = "grand".equals(m.get("tier")) ? Glyph.GRAND : 0;
                    int arg = m.get("arg") instanceof Number n ? n.intValue() : 0;
                    String of = m.get("of") == null ? null : String.valueOf(m.get("of"));
                    if (op == Glyph.Op.MARK && !Glyph.KINDS.contains(of) && !Glyph.SOURCES.contains(of)) throw new IllegalArgumentException("a glyph mark names a kind of item or what a Tally counts");
                    if (op == Glyph.Op.NUM && (arg < 1 || arg > 6)) throw new IllegalArgumentException("a numeral is 1 to 6");
                    GlyphDef old = b.glyphByShape.get(shape);
                    if (old != null && !old.id().equals(name)) throw new IllegalArgumentException("shape taken by " + old.id());
                    GlyphDef g = new GlyphDef(name, shape, op, arg, of, tier);
                    b.glyphs.put(name, g);
                    b.glyphByShape.put(shape, g);
                    continue;
                }
                if (entry) {
                    ModuleKind kind = ModuleKind.byId(name);
                    if (kind == null) throw new IllegalArgumentException("no module " + name);
                    if (kind.grand()) {
                        List<String> crown = words(m.get("crown"));
                        if (crown.size() != 5) throw new IllegalArgumentException("a crown is five words");
                        List<List<String>> folios = new ArrayList<>();
                        if (m.get("folios") instanceof List<?> l) for (Object o : l) folios.add(words(o));
                        for (List<String> fo : folios) if (fo.size() != 6) throw new IllegalArgumentException("a folio is six words");
                        List<String> cs = m.containsKey("countersign") ? words(m.get("countersign")) : null;
                        if (cs != null && cs.size() != 3) throw new IllegalArgumentException("a countersign is three words");
                        b.grands.put(name, new Grand(crown, folios, cs));
                        continue;
                    }
                    List<String> deed = new ArrayList<>();
                    if (m.get("deed") instanceof List<?> l) for (Object o : l) deed.add(String.valueOf(o));
                    if (deed.size() != 2) throw new IllegalArgumentException("a deed is two words");
                    b.entries.put(name, new Entry(deed, str(m, "takes"), str(m, "gives")));
                } else {
                    String shape = Stroke.canonical(String.valueOf(m.get("shape")));
                    String kind = String.valueOf(m.get("mark"));
                    if (!List.of("matter", "element", "rank").contains(kind)) throw new IllegalArgumentException("unknown mark " + kind);
                    Mark mk = new Mark(name, shape, kind, String.valueOf(m.get("of")));
                    Mark old = b.byShape.get(shape);
                    if (old != null && !old.id().equals(name)) throw new IllegalArgumentException("shape taken by " + old.id());
                    b.marks.put(name, mk);
                    b.byShape.put(shape, mk);
                }
            } catch (RuntimeException e) {
                errors.add(f.namespace() + ":" + f.path() + ": " + e.getMessage());
            }
        }
        for (GlyphDef g : b.glyphs.values()) {
            if (b.byShape.containsKey(g.shape())) errors.add("glyph " + g.id() + ": shape taken by mark " + b.byShape.get(g.shape()).id());
        }
        return new Result(b, errors);
    }

    private static List<String> words(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object w : l) out.add(String.valueOf(w));
        return out;
    }

    /** A grand work's words, or null when the packs give none. */
    public Grand grand(ModuleKind kind) {
        return grands.get(kind.id);
    }

    /** Every word any writ's chamber names (deeds, crowns, folios), in a fixed order. */
    public List<String> chamberWords() {
        java.util.TreeSet<String> out = new java.util.TreeSet<>();
        for (Entry e : entries.values()) out.addAll(e.deed());
        for (Grand g : grands.values()) {
            out.addAll(g.crown());
            for (List<String> f : g.folios()) out.addAll(f);
        }
        return List.copyOf(out);
    }

    private static String str(Map<String, Object> m, String key) {
        Object o = m.get(key);
        return o == null ? null : String.valueOf(o);
    }

    /** The word a stroke reads as (a rune's id or a mark's), or null. */
    public String word(Stroke s, RuneBook runes) {
        if (s.problem() != null) return null;
        RuneDef r = runes.read(s);
        if (r != null) return r.id();
        Mark m = byShape.get(s.canonical());
        return m == null ? null : m.id();
    }

    /**
     * What a cell's stroke says in {@code kind}'s writ, or null when it's no glyph (a scratch): the module's own rune is its
     * seal, its deed words its deeds, what it takes and gives are Take and Give, then the language's glyphs, then the
     * element marks.
     */
    public Glyph glyph(Stroke s, ModuleKind kind, RuneBook runes) {
        if (s == null || s.problem() != null) return null;
        String shape = s.canonical();
        RuneDef seal = Writs.seal(kind, runes);
        if (seal != null && Stroke.canonical(seal.shape()).equals(shape)) return new Glyph(Glyph.Op.SEAL, 0, null, Glyph.CRUDE, seal.id());
        Entry e = entry(kind);
        for (int i = 0; i < e.deed().size(); i++) {
            RuneDef d = runes.get(e.deed().get(i));
            if (d != null && Stroke.canonical(d.shape()).equals(shape)) return new Glyph(Glyph.Op.DEED, i, null, Glyph.CRUDE, d.id());
        }
        for (String[] io : new String[][] {{e.takes(), "TAKE"}, {e.gives(), "GIVE"}}) {
            RuneDef d = io[0] == null ? null : runes.get(io[0]);
            if (d != null && Stroke.canonical(d.shape()).equals(shape)) return new Glyph(Glyph.Op.valueOf(io[1]), 0, null, Glyph.CRUDE, d.id());
        }
        GlyphDef g = glyphByShape.get(shape);
        if (g != null) return new Glyph(g.op(), g.arg(), g.of(), g.tier(), g.id());
        // An Is cut mirrored: a Corrosive writ reads it as "is not" (arg 1), any other as a plain Is.
        GlyphDef mirrored = glyphByShape.get(com.jams.relicforge.core.rune.Stroke.canonical(mirror(shape)));
        if (mirrored != null && mirrored.op() == Glyph.Op.IS && byShape.get(shape) == null) return new Glyph(Glyph.Op.IS, 1, null, mirrored.tier(), mirrored.id());
        if (kind.grand()) {
            // A grand work's writ speaks words: its own, its matter, its countersign (any rune or mark, read by being stepped on).
            String w = word(s, runes);
            if (w != null) return new Glyph(Glyph.Op.WORD, 0, null, Glyph.CRUDE, w);
        }
        Mark m = byShape.get(shape);
        if (m != null && m.mark().equals("element")) return new Glyph(Glyph.Op.MARK, 0, m.of(), Glyph.RESONANT, m.id());
        return null;
    }

    /** A shape drawn as in a mirror: every left turn a right. */
    static String mirror(String shape) {
        StringBuilder b = new StringBuilder(shape.length());
        for (char c : shape.toCharArray()) b.append(switch (c) {
            case 'q' -> 'e';
            case 'e' -> 'q';
            case 'a' -> 'd';
            case 'd' -> 'a';
            default -> c;
        });
        return b.toString();
    }

    /** The language's own glyphs, by id. */
    public Map<String, GlyphDef> glyphs() {
        return Collections.unmodifiableMap(glyphs);
    }

    /** A word's shape (to draw it), or null. */
    public String shape(String word, RuneBook runes) {
        Mark m = marks.get(word);
        if (m != null) return m.shape();
        GlyphDef g = glyphs.get(word);
        if (g != null) return g.shape();
        RuneDef r = runes.get(word);
        return r == null ? null : r.shape();
    }

    public Map<String, Mark> marks() {
        return Collections.unmodifiableMap(marks);
    }

    /** The mark of {@code kind} of {@code of} (matter of "tempered", element of "fire"), or null. */
    public String mark(String kind, String of) {
        for (Mark m : marks.values()) if (m.mark().equals(kind) && m.of().equals(of)) return m.id();
        return null;
    }

    public boolean element(String word) {
        Mark m = marks.get(word);
        return m != null && m.mark().equals("element");
    }

    /** A module's words, falling back to what it handles for what it takes and gives. */
    public Entry entry(ModuleKind kind) {
        Entry e = entries.get(kind.id);
        String io = kind.handlesItems ? null : kind.handlesFluids ? "trough" : NONE;
        String takes = e != null && e.takes() != null ? e.takes() : io != null ? io : "intake";
        String gives = e != null && e.gives() != null ? e.gives() : io != null ? io : "outflow";
        return new Entry(e == null ? List.of() : e.deed(), takes, gives);
    }

    public boolean has(ModuleKind kind) {
        return entries.containsKey(kind.id) || grands.containsKey(kind.id);
    }

    public int size() {
        return entries.size() + grands.size() + marks.size() + glyphs.size();
    }
}
