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
                List.of(new Board.CrucibleFact(41, ow, -2300, 40, 600, 140, true, false, false, false, false)));
        List<Board.Offer> offers = Board.near(Board.offers(facts), ow, 0, 0, 40);
        Map<String, String> names = new HashMap<>();
        for (Board.Offer o : offers) {
            names.put(o.key(), switch (o.type()) {
                case HIVE -> o.target() == 11 ? "The Umber Hive" : "The Verdigris Hive";
                case HOLD -> o.target() == 21 ? "Hold of the Ashen Hive" : "Hold of the Choir Hive";
                case SPIRE -> "The Spire of Three";
                case CRUCIBLE -> "Crucible under the Ashen Throne";
            });
        }
        List<Contract> contracts = new ArrayList<>();
        for (Board.Offer o : offers) {
            if (o.kind() == QuestKind.CUT) contracts.add(new Contract(o, 0, 1, 0));
            if (o.kind() == QuestKind.SEVER) contracts.add(new Contract(o, Modifier.bits(EnumSet.of(Modifier.ONE_LIFE)), 2, 0));
        }
        List<LedgerView.Unmade> unmade = List.of(new LedgerView.Unmade("Hegemon of Eleven Lances", 214, "Strider", "Jams, Mira", 41),
                new LedgerView.Unmade("The Ninefold Orrery", 160, "Orrery", "Jams", 33));
        LedgerView.Data d = new LedgerView.Data(180, offers, contracts, contracts.isEmpty() ? null : contracts.get(0).offer().key(), names,
                unmade, ow, 0, 0, "=at the village of Westmere");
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
    }
}
