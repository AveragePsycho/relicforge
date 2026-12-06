package com.jams.relicforge.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Plan 08 part 1: the house rules every screen follows, checked as text over {@code client/**}{@code /*Screen.java}.
 *
 * <ul>
 *   <li>No hex colour literal ({@code 0x} and 6 or 8 hex digits): Instrument screens take colours from {@code ForgeKit},
 *       Document screens from named constants in their art class.</li>
 *   <li>No vanilla button ({@code Button.builder}).</li>
 *   <li>{@code isPauseScreen()} is overridden (to false) in the screen or a Relicforge screen it extends; container
 *       screens are already false.</li>
 *   <li>The class comment says which family the screen belongs to: "Instrument" or "Document".</li>
 *   <li>Presses sound through {@code UiSounds}, in the screen or a Relicforge screen it extends.</li>
 * </ul>
 *
 * {@link #ALLOWED} lists files that still break a rule; it may only shrink. A listed file that now keeps the rule fails
 * the test too, so it gets taken off.
 */
class ScreenRulesTest {
    private static final Path ROOT = Path.of("src/main/java/com/jams/relicforge/client");

    enum Rule { HEX, VANILLA_BUTTON, PAUSES, FAMILY, SOUND }

    /** Files (relative to client/) still breaking a rule. Shrink only. */
    private static final Map<Rule, Set<String>> ALLOWED = Map.of(
            Rule.HEX, Set.of(
                    "CoreScreen.java", "KitFanScreen.java", "RadialMenuScreen.java", "advancement/BinderScreen.java",
                    "alchemy/AthanorScreen.java", "alchemy/LabScreen.java", "alchemy/SealScreen.java",
                    "archivist/writing/WritingScreen.java", "blight/LedgerScreen.java", "crew/CrewScreen.java",
                    "crew/InspectScreen.java", "panel/PanelScreen.java", "pocket/PickerScreen.java",
                    "pocket/PocketScreen.java", "secret/CasebookScreen.java", "secret/IncidentBoardScreen.java",
                    "secret/LiftDialScreen.java", "secret/SealPanelScreen.java", "shape/ShapeWheelScreen.java",
                    "workshop/AnvilScreen.java", "workshop/AttunementScreen.java", "workshop/CastScreen.java",
                    "workshop/FacetScreen.java", "workshop/HeatScreen.java", "workshop/InscriptionScreen.java",
                    "workshop/MinigameScreen.java", "workshop/PatternBenchScreen.java", "workshop/ResonanceScreen.java",
                    "workshop/SoulScreen.java", "workshop/WireScreen.java", "workshop/WorkshopScreen.java"),
            Rule.VANILLA_BUTTON, Set.of(),
            Rule.PAUSES, Set.of(
                    "advancement/BinderScreen.java"),
            Rule.FAMILY, Set.of(
                    "CharacterScreen.java", "ChoiceScreen.java", "CoreScreen.java", "KitFanScreen.java",
                    "RadialMenuScreen.java", "advancement/BinderScreen.java", "alchemy/AthanorScreen.java",
                    "alchemy/DistilScreen.java", "alchemy/GrindScreen.java", "alchemy/LabScreen.java",
                    "alchemy/SealScreen.java", "alchemy/SteepScreen.java", "archivist/writing/WritingScreen.java",
                    "backrooms/LeaveScreen.java", "blight/LedgerScreen.java", "crew/CrewScreen.java",
                    "crew/InspectScreen.java", "guide/GuideScreen.java", "leaf/MarginScreen.java",
                    "panel/PanelScreen.java", "pocket/PickerScreen.java", "pocket/PocketScreen.java",
                    "rune/WritLeafScreen.java", "secret/CasebookScreen.java", "secret/IncidentBoardScreen.java",
                    "secret/LiftDialScreen.java", "secret/SealPanelScreen.java", "shape/ShapeWheelScreen.java",
                    "workshop/AnvilScreen.java", "workshop/AttunementScreen.java", "workshop/BalanceScreen.java",
                    "workshop/CastScreen.java", "workshop/FacetScreen.java", "workshop/GrindScreen.java",
                    "workshop/HeatScreen.java", "workshop/InscriptionScreen.java", "workshop/LatheScreen.java",
                    "workshop/MinigameScreen.java", "workshop/PatternBenchScreen.java", "workshop/PlanishScreen.java",
                    "workshop/QuenchScreen.java", "workshop/ResonanceScreen.java", "workshop/ShapeScreen.java",
                    "workshop/SoulScreen.java", "workshop/StitchScreen.java", "workshop/WireScreen.java",
                    "workshop/WorkshopScreen.java"),
            Rule.SOUND, Set.of(
                    "CharacterScreen.java", "ChoiceScreen.java", "advancement/BinderScreen.java",
                    "alchemy/AthanorScreen.java", "alchemy/DistilScreen.java", "alchemy/GrindScreen.java",
                    "alchemy/LabScreen.java", "alchemy/SealScreen.java", "alchemy/SteepScreen.java",
                    "archivist/writing/WritingScreen.java", "backrooms/LeaveScreen.java", "blight/LedgerScreen.java",
                    "crew/CrewScreen.java", "crew/InspectScreen.java", "guide/GuideScreen.java", "leaf/MarginScreen.java",
                    "panel/PanelScreen.java", "pocket/PickerScreen.java", "pocket/PocketScreen.java",
                    "rune/WritLeafScreen.java", "secret/CasebookScreen.java", "secret/IncidentBoardScreen.java",
                    "secret/LiftDialScreen.java", "secret/SealPanelScreen.java", "workshop/AnvilScreen.java",
                    "workshop/AttunementScreen.java", "workshop/BalanceScreen.java", "workshop/CastScreen.java",
                    "workshop/FacetScreen.java", "workshop/GrindScreen.java", "workshop/HeatScreen.java",
                    "workshop/InscriptionScreen.java", "workshop/LatheScreen.java", "workshop/MinigameScreen.java",
                    "workshop/PatternBenchScreen.java", "workshop/PlanishScreen.java", "workshop/QuenchScreen.java",
                    "workshop/ResonanceScreen.java", "workshop/ShapeScreen.java", "workshop/SoulScreen.java",
                    "workshop/StitchScreen.java", "workshop/WireScreen.java", "workshop/WorkshopScreen.java"));

    private static final Pattern HEX = Pattern.compile("\\b0[xX][0-9A-Fa-f]{6}(?:[0-9A-Fa-f]{2})?\\b");
    private static final Pattern EXTENDS = Pattern.compile("\\bclass\\s+\\w+(?:<[^>]*>)?\\s+extends\\s+([\\w.]+)");

    record Screen(String rel, String pkg, String name, String text, String code, String parent) {}

    /** Source without comments or string literals, so a hex in a comment or a word in a string never counts. */
    static String code(String s) {
        StringBuilder out = new StringBuilder(s.length());
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '/' && i + 1 < n && s.charAt(i + 1) == '/') {
                while (i < n && s.charAt(i) != '\n') i++;
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
                int end = s.indexOf("*/", i + 2);
                i = end < 0 ? n : end + 2;
            } else if (c == '"' || c == '\'') {
                char q = c;
                out.append(q).append(q);
                i++;
                while (i < n && s.charAt(i) != q) i += s.charAt(i) == '\\' ? 2 : 1;
                i++;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    static List<Screen> screens() throws IOException {
        List<Screen> out = new ArrayList<>();
        try (Stream<Path> files = Files.walk(ROOT)) {
            for (Path p : files.filter(f -> f.getFileName().toString().endsWith("Screen.java")).sorted().toList()) {
                String text = Files.readString(p);
                String code = code(text);
                Matcher m = EXTENDS.matcher(code);
                String parent = m.find() ? m.group(1) : "";
                String rel = ROOT.relativize(p).toString().replace('\\', '/');
                String pkg = rel.contains("/") ? rel.substring(0, rel.lastIndexOf('/')) : "";
                String name = p.getFileName().toString().replace(".java", "");
                out.add(new Screen(rel, pkg, name, text, code, parent));
            }
        }
        return out;
    }

    /** The Relicforge screen a screen extends (same package first), or null for a vanilla one. */
    static Screen parent(Screen s, List<Screen> all) {
        String simple = s.parent().substring(s.parent().lastIndexOf('.') + 1);
        Screen best = null;
        for (Screen o : all) {
            if (!o.name().equals(simple)) continue;
            if (s.parent().contains(".") && !s.parent().replace('.', '/').endsWith(o.rel().replace(".java", ""))) continue;
            if (best == null || o.pkg().equals(s.pkg())) best = o;
        }
        return best;
    }

    /** Whether the screen or a Relicforge screen up its line has {@code needle} in its code. */
    static boolean inLine(Screen s, List<Screen> all, Pattern needle) {
        for (Screen at = s; at != null; at = parent(at, all)) if (needle.matcher(at.code()).find()) return true;
        return false;
    }

    static String top(Screen s, List<Screen> all) {
        Screen at = s;
        while (parent(at, all) != null) at = parent(at, all);
        return at.parent();
    }

    static boolean breaks(Rule rule, Screen s, List<Screen> all) {
        return switch (rule) {
            case HEX -> HEX.matcher(s.code()).find();
            case VANILLA_BUTTON -> s.code().contains("Button.builder");
            case PAUSES -> !inLine(s, all, Pattern.compile("boolean\\s+isPauseScreen\\s*\\(")) && !top(s, all).endsWith("AbstractContainerScreen");
            case FAMILY -> !Pattern.compile("\\b(Instrument|Document) family\\b").matcher(s.text()).find();
            case SOUND -> !inLine(s, all, Pattern.compile("\\bUiSounds\\."));
        };
    }

    @Test
    void everyScreenKeepsTheHouseRules() throws IOException {
        List<Screen> all = screens();
        assertTrue(all.size() > 40, "found only " + all.size() + " screens");
        List<String> problems = new ArrayList<>();
        Map<Rule, List<String>> seen = new HashMap<>();
        for (Rule rule : Rule.values()) {
            for (Screen s : all) {
                boolean bad = breaks(rule, s, all);
                boolean listed = ALLOWED.get(rule).contains(s.rel());
                if (bad && !listed) problems.add(rule + " broken in " + s.rel());
                if (!bad && listed) problems.add(rule + " now kept in " + s.rel() + ": take it off ALLOWED");
                if (listed) seen.computeIfAbsent(rule, r -> new ArrayList<>()).add(s.rel());
            }
            for (String a : ALLOWED.get(rule))
                if (!seen.getOrDefault(rule, List.of()).contains(a)) problems.add(rule + " lists a missing file " + a);
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void theScannerSeesWhatItShould() {
        assertTrue(HEX.matcher(code("int c = 0xFF241A12;")).find());
        assertTrue(HEX.matcher(code("g.fill(0, 0, 1, 1, 0x40FFFFFF);")).find());
        assertTrue(!HEX.matcher(code("// 0xFF241A12 in a comment")).find());
        assertTrue(!HEX.matcher(code("int a = 0xFF; long s = 0x1F;")).find());
        assertTrue(!HEX.matcher(code("String s = \"0xFF241A12\";")).find());
    }
}
