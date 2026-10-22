import com.jams.relicforge.core.blight.ledger.*;

import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import javax.imageio.ImageIO;

/**
 * rf228: the Ledger's book, drawn offline with made-up contracts, one PNG per tab (board.png, contracts.png,
 * unmade.png). Run by render.sh, which compiles it with the guide preview's canvas.
 */
public class LedgerPreview {
    public static void main(String[] a) throws Exception {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        while (m.find()) GuidePreview.LANG.put(m.group(1), m.group(2).replace("\\\"", "\""));
        String out = a[0];
        new File(out).mkdirs();
        String ow = "minecraft:overworld";
        Board.Facts facts = new Board.Facts(
                List.of(new Board.HiveFact(11, ow, 140, 70, -60, 34), new Board.HiveFact(12, ow, -620, 64, 300, 72)),
                List.of(new Board.HoldFact(21, ow, 420, 60, 210, 88, 3, 1, 7, false, false, false, -1),
                        new Board.HoldFact(22, ow, -900, 55, -1200, 160, 4, 4, 9, true, true, false, -1)),
                List.of(new Board.SpireFact(31, ow, 1500, 80, 900, 190, 4, 1, false, false, false)),
                List.of(new Board.CrucibleFact(41, ow, -2300, 40, 600, 140, true, false, false, false, false)),
                List.of(new Board.CaptiveFact(51, ow, 90, 40, 30, 34)), List.of(new Board.GraveFact(61, ow, 430, 30, 200, 96)),
                List.of(new Board.VillageFact(71, ow, 160, 68, -40, 34)));
        // rf234: the day's errands, a wild rune trap and a structure beside the Blight's contracts.
        List<Board.Offer> all = new ArrayList<>(Board.offers(facts));
        all.addAll(Errands.daily(5, 42));
        all.add(Errands.trap(ow, 60, 30, -110, 25));
        all.add(Errands.delve("minecraft:stronghold", ow, -780, 30, 1020));
        List<Board.Offer> offers = Board.near(all, ow, 0, 0, 60);
        Map<String, String> names = new HashMap<>();
        for (Board.Offer o : offers) {
            names.put(o.key(), switch (o.type()) {
                case HIVE -> o.target() == 11 ? "The Umber Hive" : "The Verdigris Hive";
                case HOLD -> o.target() == 21 ? "Hold of the Ashen Hive" : "Hold of the Choir Hive";
                case SPIRE -> "The Spire of Three";
                case CRUCIBLE -> "Crucible under the Ashen Throne";
                case CAPTIVE -> "Jams's wolf";
                case GRAVE -> "Mira's things";
                case VILLAGE -> "A village the Hive has found";
                case ERRAND, TRAP, STRUCTURE -> Errands.name(o);
            });
        }
        List<Contract> contracts = new ArrayList<>();
        for (Board.Offer o : offers) {
            if (o.kind() == QuestKind.CUT) contracts.add(new Contract(o, 0, 1, 0));
            if (o.kind() == QuestKind.SEVER) contracts.add(new Contract(o, Modifier.bits(EnumSet.of(Modifier.ONE_LIFE)), 2, 0));
            if (o.kind() == QuestKind.CHART) contracts.add(new Contract(o, 0, 3, 0));
        }
        List<LedgerView.Unmade> unmade = List.of(new LedgerView.Unmade("Hegemon of Eleven Lances", 214, "Strider", "Jams, Mira", 41),
                new LedgerView.Unmade("The Ninefold Orrery", 160, "Orrery", "Jams", 33));
        LedgerView.Data d = new LedgerView.Data(180, offers, contracts, contracts.isEmpty() ? null : contracts.get(0).offer().key(), names,
                unmade, ow, 0, 0, "=at the village of Westmere").withBadges(List.of(   // rf292: the row of Department Heads' badges
                new LedgerView.Badge("the Archivist of Stack 7", 0xB8A443, 58), new LedgerView.Badge("the Night Manager of Room 41", 0x8E1F36, 52),
                new LedgerView.Badge("the Lifeguard of Lane 3", 0x4FD6C4, 47), new LedgerView.Badge("the Foreman of Line 66", 0xB5412C, 45),
                new LedgerView.Badge("the Attendant of Bay 12", 0xF08A24, 40), new LedgerView.Badge("the Custodian of Floor 19", 0xE8D44D, 38),
                new LedgerView.Badge("the Custodian of Floor 4", 0xE8D44D, 31)));
        LedgerView v = new LedgerView(d);
        int S = 2;
        String[][] shots = {{"board", "BOARD", "2"}, {"contracts", "CONTRACTS", "0"}, {"unmade", "UNMADE", "0"}};
        for (String[] s : shots) {
            v.tab(LedgerView.Tab.valueOf(s[1]));
            v.select(Integer.parseInt(s[2]));
            GuidePreview.Img c = new GuidePreview.Img(LedgerView.W + 2, LedgerView.H + 2, S);
            c.fill(0, 0, LedgerView.W + 2, LedgerView.H + 2, 0xFF101014);
            v.draw(c, 1, 1, -100, -100, 0);
            // A pretend click on the first risk, to show it ticked on the board.
            ImageIO.write(c.img, "png", new File(out, s[0] + ".png"));
        }
        // Annex step 5: the Annex page, as a legend sees it, and as anyone else does.
        List<LedgerView.AnnexRecord> annex = List.of(
                new LedgerView.AnnexRecord(7, com.jams.relicforge.core.blight.annex.KeyRisk.bits(EnumSet.of(com.jams.relicforge.core.blight.annex.KeyRisk.SWIFT,
                        com.jams.relicforge.core.blight.annex.KeyRisk.SECOND_MIND)), "Jams, Mira, Oskar", 88),
                new LedgerView.AnnexRecord(5, 0, "Jams", 61),
                new LedgerView.AnnexRecord(2, com.jams.relicforge.core.blight.annex.KeyRisk.bits(EnumSet.of(com.jams.relicforge.core.blight.annex.KeyRisk.LIGHTLESS)), "Mira", 40));
        for (int renown : new int[]{3200, 180}) {
            LedgerView av = new LedgerView(new LedgerView.Data(renown, offers, contracts, null, names, unmade, ow, 0, 0, "", annex,
                    new LedgerView.AnnexRecord(23, 0, "Jams, Mira", 92)));
            av.tab(LedgerView.Tab.ANNEX);
            av.select(0);
            GuidePreview.Img ac = new GuidePreview.Img(LedgerView.W + 2, LedgerView.H + 2, S);
            ac.fill(0, 0, LedgerView.W + 2, LedgerView.H + 2, 0xFF101014);
            av.draw(ac, 1, 1, -100, -100, 0);
            ImageIO.write(ac.img, "png", new File(out, renown > 1000 ? "annex.png" : "annex_sealed.png"));
        }
        // rf232: the Bargainer's book: only the big contracts, at his price.
        LedgerView b = new LedgerView(new LedgerView.Data(180, Board.big(offers), contracts, null, names, unmade, ow, 0, 0, LedgerView.BARGAINER));
        b.tab(LedgerView.Tab.BOARD);
        b.select(0);
        GuidePreview.Img c = new GuidePreview.Img(LedgerView.W + 2, LedgerView.H + 2, S);
        c.fill(0, 0, LedgerView.W + 2, LedgerView.H + 2, 0xFF101014);
        b.draw(c, 1, 1, -100, -100, 0);
        ImageIO.write(c.img, "png", new File(out, "bargainer.png"));
        // rf231: the new contracts on the board.
        String[] picks = {"rescue", "hold_line", "hunt"};
        for (String k : picks) {
            for (int i = 0; i < offers.size(); i++) {
                if (!offers.get(i).kind().key().equals(k)) continue;
                v.tab(LedgerView.Tab.BOARD);
                v.select(i);
                GuidePreview.Img q = new GuidePreview.Img(LedgerView.W + 2, LedgerView.H + 2, S);
                q.fill(0, 0, LedgerView.W + 2, LedgerView.H + 2, 0xFF101014);
                v.draw(q, 1, 1, -100, -100, 0);
                ImageIO.write(q.img, "png", new File(out, k + ".png"));
                break;
            }
        }
    
        // rf234: errands on the board, filtered.
        v.filter(LedgerView.Filter.ERRANDS);
        for (String k : new String[]{"commission", "requisition", "chart", "disarm", "delve", "brew"}) {
            List<Board.Offer> shown = v.offers();
            for (int i = 0; i < shown.size(); i++) {
                if (!shown.get(i).kind().key().equals(k)) continue;
                v.tab(LedgerView.Tab.BOARD);
                v.select(i);
                GuidePreview.Img q = new GuidePreview.Img(LedgerView.W + 2, LedgerView.H + 2, S);
                q.fill(0, 0, LedgerView.W + 2, LedgerView.H + 2, 0xFF101014);
                v.draw(q, 1, 1, -100, -100, 0);
                ImageIO.write(q.img, "png", new File(out, "errand_" + k + ".png"));
                break;
            }
        }
            // rf398: the Research and Titles pages, with the words the client would put in.
        com.jams.relicforge.core.research.Grade G = null;
        List<com.jams.relicforge.core.research.Finding> fs = List.of(
                new com.jams.relicforge.core.research.Finding(com.jams.relicforge.core.research.Verb.SLAY, "a Ravager", List.of("unarmoured", "half_heart"),
                        com.jams.relicforge.core.research.Grade.BREAKTHROUGH, 236, 140, 44, ow, true, "the Bare Answer to Ravagers"),
                new com.jams.relicforge.core.research.Finding(com.jams.relicforge.core.research.Verb.FALL, "41", List.of(),
                        com.jams.relicforge.core.research.Grade.FINDING, 38, 38, 43, ow, false, ""),
                new com.jams.relicforge.core.research.Finding(com.jams.relicforge.core.research.Verb.ESCAPE, "the Backrooms", List.of("solo"),
                        com.jams.relicforge.core.research.Grade.DISCOVERY, 92, 60, 40, "relicforge:backrooms", false, ""),
                new com.jams.relicforge.core.research.Finding(com.jams.relicforge.core.research.Verb.SLAY, "a Witch", List.of("on_fire"),
                        com.jams.relicforge.core.research.Grade.NOTE, 12, 12, 39, ow, false, ""));
        List<com.jams.relicforge.core.research.Title> ts = List.of(
                new com.jams.relicforge.core.research.Title("t1", "unarmoured", "the Bare Answer to Ravagers", 0, List.of(0, 2),
                        com.jams.relicforge.core.relic.Rarity.FABLED, true, "slay|minecraft:ravager|half_heart,unarmoured", "", 44),
                new com.jams.relicforge.core.research.Title("t2", "heights", "Who Fell Upward", 1, List.of(1),
                        com.jams.relicforge.core.relic.Rarity.UNCOMMON, false, "fall|fall|", "", 30));
        Map<String, String> words = new HashMap<>(Map.of("f0", "Slew a Ravager, unarmoured, on half a heart", "f1", "Fell 41 blocks and lived",
                "f2", "Wandered 12000 blocks from spawn, deep underground, far from home", "f3", "Slew a Zombie Villager, bare-handed, in one blow, in a thunderstorm", "p0", "the Overworld", "p2", "the Backrooms",
                "t:t1", "Slew a Ravager, unarmoured, on half a heart", "c:t1", "Wear no armour", "t:t2", "Fell 41 blocks and lived"));
        Map<String, List<com.jams.relicforge.core.research.ResearchPage.Line>> lines = Map.of("t1", List.of(
                new com.jams.relicforge.core.research.ResearchPage.Line("+3 Vitality", true),
                new com.jams.relicforge.core.research.ResearchPage.Line("+6% Move Speed", true),
                new com.jams.relicforge.core.research.ResearchPage.Line("Iron golems take you for a stray and follow you about.", false),
                new com.jams.relicforge.core.research.ResearchPage.Line("Your first FIRST quirk: armorers sell to you dearly.", false)),
                "t2", List.of(new com.jams.relicforge.core.research.ResearchPage.Line("-30% fall damage", true),
                        new com.jams.relicforge.core.research.ResearchPage.Line("Pigs follow you when you're up high.", false)));
        for (boolean awake : new boolean[]{true, false}) {
            com.jams.relicforge.core.research.ResearchPage rp = new com.jams.relicforge.core.research.ResearchPage(54, 140, 80,
                    List.of("fire", "dark", "giants"), fs, ts, List.of("t1", "t2"), 2, List.of(0L, 9000L), Map.of("t1", awake, "t2", true),
                    List.of(new com.jams.relicforge.core.research.ResearchPage.FirstNote("First Bare Answer to Ravagers", "Jams", 44),
                            new com.jams.relicforge.core.research.ResearchPage.FirstNote("First of the Long Fall", "Mira", 21)), words, lines);
            LedgerView rv = new LedgerView(d.withResearch(rp));
            String[][] rs = awake ? new String[][]{{"research", "RESEARCH"}, {"titles", "TITLES"}, {"firsts", "TITLES"}} : new String[][]{{"titles_asleep", "TITLES"}};
            for (String[] s : rs) {
                rv.tab(LedgerView.Tab.valueOf(s[1]));
                if (s[0].equals("firsts")) rv.titleFilter(LedgerView.TitleFilter.FIRSTS);
                rv.select(0);
                GuidePreview.Img q = new GuidePreview.Img(LedgerView.W + 2, LedgerView.H + 2, S);
                q.fill(0, 0, LedgerView.W + 2, LedgerView.H + 2, 0xFF101014);
                rv.draw(q, 1, 1, -100, -100, 0);
                ImageIO.write(q.img, "png", new File(out, s[0] + ".png"));
            }
            if (awake) {
                // A long line slides along its row, and back.
                rv.tab(LedgerView.Tab.RESEARCH);
                rv.select(2);
                for (int t = 0; t < 70; t++) rv.tick();
                GuidePreview.Img q = new GuidePreview.Img(LedgerView.W + 2, LedgerView.H + 2, S);
                q.fill(0, 0, LedgerView.W + 2, LedgerView.H + 2, 0xFF101014);
                rv.draw(q, 1, 1, -100, -100, 0);
                ImageIO.write(q.img, "png", new File(out, "research_slid.png"));
            }
        }
        LedgerView ev = new LedgerView(d);
        for (String t : new String[]{"RESEARCH", "TITLES"}) {
            ev.tab(LedgerView.Tab.valueOf(t));
            GuidePreview.Img q = new GuidePreview.Img(LedgerView.W + 2, LedgerView.H + 2, S);
            q.fill(0, 0, LedgerView.W + 2, LedgerView.H + 2, 0xFF101014);
            ev.draw(q, 1, 1, -100, -100, 0);
            ImageIO.write(q.img, "png", new File(out, t.toLowerCase() + "_empty.png"));
        }
    }
}
