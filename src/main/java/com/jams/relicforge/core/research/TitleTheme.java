package com.jams.relicforge.core.research;

import com.jams.relicforge.core.artifact.ArtifactAffix;
import com.jams.relicforge.core.artifact.ArtifactJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.data.PoolLoader;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Research (rf398): a family of titles, from {@code relicforge/title/<id>.json}. A Finding that earns a title rolls one
 * theme whose {@code match} tags its deed carries (a theme with {@code "any": true} answers anything, at its weight),
 * then one name, one boon and one quirk from it (two quirks for a server First).
 * <pre>
 * {
 *   "match": ["unarmoured"], "verbs": ["slay"], "weight": 10, "conduct": "unarmoured",
 *   "names": ["the Unarmoured", "Bare Bane of {subject}"],
 *   "boons":  [ an artifact affix: {"kind": "stat", "stats": [...]}, {"kind": "gear", "rules": [...]} ... ],
 *   "quirks": [ an artifact affix too, plus "oddity": {"type": "attitude", ...}, and "text": a lang key for what it does ],
 *   "marks":  [ {"mark": "dealt", "of": "vs:undead", "min": 0.06, "max": 0.1}, ... ]   (rf402, {@link TitleMark})
 * }
 * </pre>
 * Boons and quirks are written in the artifact effect language (stat lines, relic modifiers, rules). A quirk may be only an
 * oddity ({@link Oddity}), what the language can't say.
 *
 * @param marks   rf402: the title-only multipliers it can carry ({@link TitleMark})
 * @param conduct "" for none, else what the boon needs kept to stay awake ({@link Conduct})
 */
public record TitleTheme(String id, Set<String> match, Set<Verb> verbs, boolean any, int weight, String conduct, List<String> names,
                         List<ArtifactAffix> boons, List<Quirk> quirks, List<TitleMark> marks) {
    public TitleTheme {
        marks = List.copyOf(marks);
        match = Set.copyOf(match);
        verbs = Set.copyOf(verbs);
        names = List.copyOf(names);
        boons = List.copyOf(boons);
        quirks = List.copyOf(quirks);
        conduct = conduct == null ? "" : conduct;
    }

    /** A quirk: its effect (an affix, maybe empty), an oddity (or null) and the lang key describing it ("" for none). */
    public record Quirk(ArtifactAffix affix, Oddity oddity, String text) {}

    public static final String FOLDER = "title/";

    /** How well a deed's tags fit: 0 for not at all. */
    public int fit(Set<String> tags, Verb verb) {
        if (!verbs.isEmpty() && !verbs.contains(verb)) return 0;
        int n = 0;
        for (String t : match) if (tags.contains(t)) n++;
        return n > 0 ? n : any ? 1 : 0;
    }

    public record Result(Map<String, TitleTheme> themes, List<String> errors) {}

    public static Result load(List<PoolLoader.RawFile> files) {
        Map<String, TitleTheme> out = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        for (PoolLoader.RawFile f : files) {
            if (!f.path().startsWith(FOLDER) || !f.path().endsWith(".json")) continue;
            String name = f.path().substring(FOLDER.length(), f.path().length() - 5);
            if (name.contains("/")) continue;
            String id = f.namespace().equals("relicforge") ? name : f.namespace() + ":" + name;
            try {
                Map<String, Object> m = Json.parseObject(f.text());
                out.remove(id);
                if (!Boolean.TRUE.equals(m.get("disabled"))) out.put(id, read(id, m));
            } catch (RuntimeException e) {
                errors.add(f.namespace() + ":" + f.path() + ": " + e.getMessage());
            }
        }
        return new Result(out, errors);
    }

    @SuppressWarnings("unchecked")
    public static TitleTheme read(String id, Map<String, Object> m) {
        Set<String> match = new LinkedHashSet<>(strings(m.get("match")));
        Set<Verb> verbs = new LinkedHashSet<>();
        for (String v : strings(m.get("verbs"))) {
            Verb verb = Verb.byId(v);
            if (verb == null) throw new IllegalArgumentException("unknown verb \"" + v + "\"");
            verbs.add(verb);
        }
        boolean any = Boolean.TRUE.equals(m.get("any"));
        if (match.isEmpty() && !any) throw new IllegalArgumentException("a theme needs \"match\" tags or \"any\": true");
        String conduct = m.get("conduct") instanceof String s ? s : "";
        if (!conduct.isEmpty() && Conduct.byId(conduct) == null) throw new IllegalArgumentException("unknown conduct \"" + conduct + "\"");
        List<String> names = strings(m.get("names"));
        if (names.isEmpty()) throw new IllegalArgumentException("no \"names\"");
        List<ArtifactAffix> boons = new ArrayList<>();
        int i = 0;
        for (Object o : list(m.get("boons"))) boons.add(ArtifactJson.affix(id + "/boon" + i++, (Map<String, Object>) o));
        List<Quirk> quirks = new ArrayList<>();
        i = 0;
        for (Object o : list(m.get("quirks"))) {
            Map<String, Object> q = (Map<String, Object>) o;
            Map<String, Object> affix = new LinkedHashMap<>(q);
            affix.remove("oddity");
            affix.remove("text");
            if (!affix.containsKey("kind")) affix.put("kind", "gear");
            Oddity odd = q.get("oddity") instanceof Map<?, ?> om ? Oddity.read((Map<String, Object>) om) : null;
            quirks.add(new Quirk(ArtifactJson.affix(id + "/quirk" + i++, affix), odd, q.get("text") instanceof String s ? s : ""));
        }
        if (boons.isEmpty() || quirks.isEmpty()) throw new IllegalArgumentException("a theme needs at least one boon and one quirk");
        List<TitleMark> marks = new ArrayList<>();
        for (Object o : list(m.get("marks"))) marks.add(TitleMark.read((Map<String, Object>) o));
        int weight = m.get("weight") instanceof Number n ? n.intValue() : 10;
        return new TitleTheme(id, match, verbs, any, weight, conduct, names, boons, quirks, marks);
    }

    private static List<?> list(Object v) {
        return v instanceof List<?> l ? l : List.of();
    }

    private static List<String> strings(Object v) {
        List<String> out = new ArrayList<>();
        if (v instanceof String s) out.add(s);
        else for (Object o : list(v)) if (o instanceof String s) out.add(s);
        return out;
    }
}
