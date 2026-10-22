package com.jams.relicforge.core.archivist.writing;

import com.jams.relicforge.core.archivist.writing.WritingSheet.Line;
import com.jams.relicforge.core.archivist.writing.WritingSheet.Topic;
import com.jams.relicforge.core.artifact.Alloying;
import com.jams.relicforge.core.artifact.ArtifactAffix;
import com.jams.relicforge.core.artifact.ArtifactBase;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.core.artifact.ArtifactNames;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.artifact.StatLine;
import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.jams.relicforge.core.archivist.writing.RelicWriting.clamp;
import static com.jams.relicforge.core.archivist.writing.RelicWriting.keep;
import static com.jams.relicforge.core.archivist.writing.RelicWriting.put;

/**
 * Writing an artifact with Vellum (the Archivist finale, section 8): rank, kind, base, material, element, quality, every
 * affix and every roll, as the forge could have made it ({@link com.jams.relicforge.core.artifact.ArtifactGenerator} with
 * the forge's "anything goes" source). An elemental material takes one of its own elements; any other may take one too,
 * as a quench infuses it. Affixes fill the slots the rank and quality give (one per rank, one more from Masterwork), never
 * a flaw, never twice. Every roll may go to 1, the top of its line's range, not past it.
 *
 * <p>rf489 (Jams 11B): an alloy too. Up to two more materials ({@code alloy:0}, {@code alloy:1}), any but the base metal,
 * and the units of each ({@code units:base}, {@code units:0}...) under the Hearth's rules: 4 to 8 units, the base metal at
 * least three and strictly the most. Each melts clean, so the right shares make the named alloy. A utility piece stays one
 * material.
 */
public final class ArtifactWriting {
    public static final String RANK = "rank", KIND = "kind", BASE = "base", MATERIAL = "material", ELEMENT = "element",
            QUALITY = "quality", AFFIX = "affix", ROLL = "roll", NAME = "name", ALLOY = "alloy", UNITS = "units";

    private final ArtifactPool pool;

    public ArtifactWriting(ArtifactPool pool) {
        this.pool = pool;
    }

    private record Parts(Rarity rarity, ArtifactKind kind, ArtifactBase base, ArtifactMaterial material, String element, Quality quality,
                         List<ArtifactGenome.Affix> affixes, List<Double> baseRolls, List<Double> materialRolls, String name,
                         Map<String, Integer> clutch, Map<String, List<Double>> alloyRolls) {}

    private record Resolved(WritingSheet sheet, Parts parts) {}

    public WritingSheet resolve(WritingDraft d) {
        return read(d).sheet;
    }

    /** The artifact a finished draft writes, or empty if it isn't finished or anything in it doesn't fit. */
    public Optional<ArtifactGenome> write(WritingDraft d) {
        Resolved r = read(d);
        if (!r.sheet.complete() || !r.sheet.draft().values().equals(d.values()) || r.parts == null) return Optional.empty();
        return Optional.of(build(d.seed(), r.parts));
    }

    /** The artifact as the draft stands, once it has a base and a material (the screen's preview). */
    public Optional<ArtifactGenome> preview(WritingDraft d) {
        Resolved r = read(d);
        return r.parts == null ? Optional.empty() : Optional.of(build(d.seed(), r.parts));
    }

    public String defaultName(WritingDraft d) {
        Resolved r = read(d);
        return r.parts == null ? "" : generatedName(d.seed(), r.parts);
    }

    private Resolved read(WritingDraft d) {
        Map<String, String> out = new LinkedHashMap<>();
        List<Line> lines = new ArrayList<>();
        List<String> ranks = new ArrayList<>();
        for (Rarity r : Rarity.values()) ranks.add(r.id());
        String rankId = keep(d.get(RANK), ranks);
        lines.add(Line.choice(RANK, Topic.RANK, 0, ranks, rankId, true));
        put(out, RANK, rankId);
        if (rankId.isEmpty()) return new Resolved(WritingSheet.of(d.kind(), d.seed(), out, lines), null);
        Rarity rarity = Rarity.byId(rankId);

        List<String> kinds = new ArrayList<>();
        for (ArtifactKind k : ArtifactKind.values()) if (!bases(k, rarity).isEmpty() && !materials(k, rarity).isEmpty()) kinds.add(k.id());
        String kindId = keep(d.get(KIND), kinds);
        lines.add(Line.choice(KIND, Topic.KIND, 0, kinds, kindId, true));
        put(out, KIND, kindId);
        if (kindId.isEmpty()) return new Resolved(WritingSheet.of(d.kind(), d.seed(), out, lines), null);
        ArtifactKind kind = kind(kindId);

        List<String> bases = new ArrayList<>();
        for (ArtifactBase b : bases(kind, rarity)) bases.add(b.id());
        String baseId = keep(d.get(BASE), bases);
        lines.add(Line.choice(BASE, Topic.BASE, 0, bases, baseId, true));
        put(out, BASE, baseId);
        List<String> materials = new ArrayList<>();
        for (ArtifactMaterial m : materials(kind, rarity)) materials.add(m.id());
        String materialId = keep(d.get(MATERIAL), materials);
        lines.add(Line.choice(MATERIAL, Topic.MATERIAL, 0, materials, materialId, true));
        put(out, MATERIAL, materialId);
        ArtifactBase base = baseId.isEmpty() ? null : pool.base(baseId).orElse(null);
        ArtifactMaterial material = materialId.isEmpty() ? null : pool.material(materialId).orElse(null);

        // rf489: the alloy, under the Hearth's rules (Alloying): up to two more materials, then the units of each.
        Map<String, Integer> clutch = new LinkedHashMap<>();
        List<ArtifactMaterial> minors = new ArrayList<>();
        if (material != null && !kind.utility()) {
            for (int i = 0; i < Alloying.MAX_MATERIALS - 1; i++) {
                List<String> options = new ArrayList<>();
                for (ArtifactMaterial m : pool.materials()) {
                    if (m.weight() <= 0 || m.id().equals(materialId) || minors.contains(m) || m.categories().equals(java.util.Set.of(
                            com.jams.relicforge.core.artifact.ArtifactCategory.UTILITY))) continue;
                    options.add(m.id());
                }
                String pick = keep(d.get(ALLOY + ":" + i), options);
                lines.add(Line.choice(ALLOY + ":" + i, Topic.ALLOY, i, options, pick, false));
                put(out, ALLOY + ":" + i, pick);
                if (pick.isEmpty()) break;
                minors.add(pool.material(pick).orElseThrow());
            }
            if (!minors.isEmpty()) {
                int most = Alloying.MAX_UNITS - minors.size();
                int baseUnits = (int) Math.round(clamp(d.number(UNITS + ":base", Alloying.BASE_MIN + 1), Alloying.BASE_MIN, most));
                lines.add(Line.number(UNITS + ":base", Topic.UNITS, 0, Alloying.BASE_MIN, most, baseUnits, materialId));
                out.put(UNITS + ":base", WritingDraft.format(baseUnits));
                clutch.put(materialId, baseUnits);
                int left = Alloying.MAX_UNITS - baseUnits;
                for (int i = 0; i < minors.size(); i++) {
                    int cap = Math.max(1, Math.min(baseUnits - 1, left - (minors.size() - 1 - i)));
                    int units = (int) Math.round(clamp(d.number(UNITS + ":" + i, 1), 1, cap));
                    lines.add(Line.number(UNITS + ":" + i, Topic.UNITS, i + 1, 1, cap, units, minors.get(i).id()));
                    out.put(UNITS + ":" + i, WritingDraft.format(units));
                    clutch.put(minors.get(i).id(), units);
                    left -= units;
                }
            }
        }

        String element = "";
        if (material != null) {
            boolean own = material.elemental();
            List<String> elements = own && !material.elements().contains("*") ? material.elements() : ElementBook.all();
            element = keep(d.get(ELEMENT), elements);
            lines.add(Line.choice(ELEMENT, Topic.ELEMENT, 0, elements, element, own));
            put(out, ELEMENT, element);
        }

        List<String> qualities = new ArrayList<>();
        for (Quality q : Quality.values()) qualities.add(q.id());
        String qualityId = keep(d.get(QUALITY), qualities);
        lines.add(Line.choice(QUALITY, Topic.QUALITY, 0, qualities, qualityId, true));
        put(out, QUALITY, qualityId);
        Quality quality = qualityId.isEmpty() ? Quality.PLAIN : Quality.byId(qualityId);

        // Affixes, a slot each: what fits the piece and it doesn't carry yet. An elemental one takes the piece's element,
        // or names its own ("id@element") when the piece has none.
        int slots = rarity.ordinal() + 1 + quality.bonusAffixes();
        List<String> wanted = new ArrayList<>();
        for (int i = 0; i < slots; i++) if (!d.get(AFFIX + ":" + i).isEmpty()) wanted.add(d.get(AFFIX + ":" + i));
        List<ArtifactGenome.Affix> affixes = new ArrayList<>();
        List<String> taken = new ArrayList<>();
        int w = 0;
        for (int i = 0; i < slots; i++) {
            List<String> options = new ArrayList<>();
            for (ArtifactAffix a : pool.affixes()) {
                if (a.flaw() || a.weight() <= 0 || !a.fits(kind, rarity) || taken.contains(a.id())) continue;
                if (a.elemental() && element.isEmpty()) {
                    for (String e : ElementBook.all()) options.add(a.id() + "@" + e);
                } else {
                    options.add(a.id());
                }
            }
            if (options.isEmpty()) break;
            String pick = "";
            while (w < wanted.size() && pick.isEmpty()) {
                String c = wanted.get(w++);
                if (options.contains(c)) pick = c;
            }
            lines.add(Line.choice(AFFIX + ":" + i, Topic.AFFIX, i, options, pick, true));
            put(out, AFFIX + ":" + i, pick);
            if (pick.isEmpty()) continue;
            String id = affixId(pick);
            ArtifactAffix a = pool.affix(id).orElseThrow();
            taken.add(id);
            String e = !a.elemental() ? "" : pick.contains("@") ? pick.substring(pick.indexOf('@') + 1) : element;
            affixes.add(new ArtifactGenome.Affix(id, e, rolls(d, AFFIX + ":" + affixes.size(), a.stats(), e, out, lines, Topic.AFFIX)));
        }

        List<Double> baseRolls = base == null ? List.of() : rolls(d, BASE, base.implicits(), element, out, lines, Topic.BASE);
        List<Double> materialRolls = material == null ? List.of() : rolls(d, MATERIAL, material.leanings(), element, out, lines, Topic.MATERIAL);
        Map<String, List<Double>> alloyRolls = new LinkedHashMap<>();
        for (int i = 0; i < minors.size(); i++) {
            alloyRolls.put(minors.get(i).id(), rolls(d, ALLOY + ":" + i, minors.get(i).leanings(), element, out, lines, Topic.MATERIAL));
        }

        String name = RelicWriting.cleanName(d.get(NAME));
        lines.add(new Line(NAME, Topic.NAME, 0, WritingSheet.Form.TEXT, List.of(), name, false, true, 0, RelicWriting.NAME_LENGTH, ""));
        put(out, NAME, name);

        Parts parts = base == null || material == null ? null
                : new Parts(rarity, kind, base, material, element, quality, affixes, baseRolls, materialRolls, name, clutch, alloyRolls);
        // Rolls come after the choices they belong to on screen; keep the lines in the order they're read.
        return new Resolved(WritingSheet.of(d.kind(), d.seed(), out, order(lines)), parts);
    }

    /** One roll line per stat, "roll:{owner}:{i}", 0 to 1 (1 unless written lower); its detail is "{stat}|{owner topic}". */
    private static List<Double> rolls(WritingDraft d, String owner, List<StatLine> stats, String element, Map<String, String> out,
                                      List<Line> lines, Topic topic) {
        List<Double> rolls = new ArrayList<>();
        for (int i = 0; i < stats.size(); i++) {
            String key = ROLL + ":" + owner + ":" + i;
            double v = Math.round(clamp(d.number(key, 1), 0, 1) * 1000) / 1000.0;
            rolls.add(v);
            out.put(key, WritingDraft.format(v));
            lines.add(Line.number(key, Topic.ROLL, i, 0, 1, v, stats.get(i).resolve(element) + "|" + topic.name().toLowerCase(java.util.Locale.ROOT)));
        }
        return rolls;
    }

    /** The rolls sit after every choice, base and material first, then each affix's, so the choices read as one block. */
    private static List<Line> order(List<Line> lines) {
        List<Line> choices = new ArrayList<>(), rolls = new ArrayList<>();
        Line name = null;
        for (Line l : lines) {
            if (l.topic() == Topic.ROLL) rolls.add(l);
            else if (l.topic() == Topic.NAME) name = l;
            else choices.add(l);
        }
        rolls.sort(java.util.Comparator.comparingInt(l -> l.id().startsWith(ROLL + ":" + AFFIX) ? 3 : l.id().startsWith(ROLL + ":" + ALLOY) ? 2
                : l.id().startsWith(ROLL + ":" + MATERIAL) ? 1 : 0));
        List<Line> outLines = new ArrayList<>(choices);
        outLines.addAll(rolls);
        if (name != null) outLines.add(name);
        return outLines;
    }

    public static String affixId(String value) {
        int at = value.indexOf('@');
        return at < 0 ? value : value.substring(0, at);
    }

    private ArtifactGenome build(long seed, Parts p) {
        String name = p.name.isBlank() ? generatedName(seed, p) : p.name.strip();
        return new ArtifactGenome(seed, p.rarity, p.quality, p.kind, p.base.id(), p.material.id(), p.element, p.baseRolls, p.materialRolls,
                p.affixes, name, List.of(), alloy(seed, p));
    }

    /** rf489: the written alloy, each minor melted clean, with its rolls as written. */
    private ArtifactGenome.Alloy alloy(long seed, Parts p) {
        if (p.clutch.size() < 2) return ArtifactGenome.Alloy.NONE;
        ArtifactGenome.Alloy a = Alloying.alloy(pool, seed, p.clutch, Map.of(), p.element);
        List<ArtifactGenome.Part> parts = new ArrayList<>();
        for (ArtifactGenome.Part part : a.parts()) {
            parts.add(new ArtifactGenome.Part(part.material(), part.share(), part.element(), p.alloyRolls.getOrDefault(part.material(), part.rolls()),
                    part.melt()));
        }
        return new ArtifactGenome.Alloy(a.named(), parts);
    }

    private String generatedName(long seed, Parts p) {
        return ArtifactNames.name(new SeededRandom(seed).fork("name"), p.base, p.material, p.element, p.affixes, pool,
                p.clutch.size() < 2 ? null : Alloying.named(pool, p.clutch));
    }

    private static ArtifactKind kind(String id) {
        for (ArtifactKind k : ArtifactKind.values()) if (k.id().equals(id)) return k;
        throw new IllegalArgumentException(id);
    }

    private List<ArtifactBase> bases(ArtifactKind k, Rarity r) {
        return pool.bases(k).stream().filter(b -> b.weight() > 0 && r.atLeast(b.minRarity())).toList();
    }

    private List<ArtifactMaterial> materials(ArtifactKind k, Rarity r) {
        return pool.materials().stream().filter(m -> m.weight() > 0 && m.fits(k) && r.atLeast(m.minRarity())).toList();
    }
}
