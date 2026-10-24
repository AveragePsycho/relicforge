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
 * relicforge/writ_mark/&lt;id&gt;.json      { "shape": "wdwqw", "mark": "matter", "of": "crude" }
 * </pre>
 * A module's deed is two words (any rune but a module's own); what it takes and gives default by what it handles
 * (Intake and Outflow for items, Trough for fluids alone, Not for neither). Marks are the writ's own runes, never cut
 * in an array: one per frame tier ({@code matter}), per element ({@code element}) and per rank ({@code rank}). A word
 * is read by its shape, against the runes first and the marks after, so no mark may share a rune's shape.
 */
public final class WritBook {
    public static final String FOLDER = "writ/", MARKS = "writ_mark/";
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

    /** A mark: its shape, what kind (matter, element, rank), and what of. */
    public record Mark(String id, String shape, String mark, String of) {}

    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final Map<String, Mark> marks = new LinkedHashMap<>();
    private final Map<String, Mark> byShape = new LinkedHashMap<>();

    public static final WritBook EMPTY = new WritBook();

    public record Result(WritBook book, List<String> errors) {}

    public static Result load(List<PoolLoader.RawFile> files) {
        WritBook b = new WritBook();
        List<String> errors = new ArrayList<>();
        for (PoolLoader.RawFile f : files) {
            boolean entry = f.path().startsWith(FOLDER), mark = f.path().startsWith(MARKS);
            if (!(entry || mark) || !f.path().endsWith(".json")) continue;
            String name = f.path().substring((entry ? FOLDER : MARKS).length(), f.path().length() - 5);
            if (name.contains("/")) continue;
            try {
                Map<String, Object> m = Json.parseObject(f.text());
                if (entry) {
                    if (ModuleKind.byId(name) == null) throw new IllegalArgumentException("no module " + name);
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
        return new Result(b, errors);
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

    /** A word's shape (to draw it), or null. */
    public String shape(String word, RuneBook runes) {
        Mark m = marks.get(word);
        if (m != null) return m.shape();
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
        return entries.containsKey(kind.id);
    }

    public int size() {
        return entries.size() + marks.size();
    }
}
