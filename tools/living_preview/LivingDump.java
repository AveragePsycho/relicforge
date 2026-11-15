import com.jams.relicforge.core.living.LivingSpec;
import com.jams.relicforge.core.living.LivingSpecs;
import com.jams.relicforge.core.living.PartSpec;
import com.jams.relicforge.core.living.PartState;

/**
 * Plan 01: prints a living block's part values tick by tick from the real core.living rules, for tools/living_preview.py.
 * Args: block id path, ticks, then events: "kick:T" or "kick:T:G" (a beat at tick T, G times as hard; negative the other
 * way), "beats:A-B/N" (a beat every N ticks from A to B; a part that swings to a random side alternates), "stop:T" (a
 * moment that ends a run at tick T), "wet:A-B" (water touches it from A to B).
 * Output: a line "# model axis motion px py pz" per part, then one line a tick, "t v0 run0 v1 run1 ...".
 */
public final class LivingDump {
    public static void main(String[] args) {
        LivingSpec spec = LivingSpecs.of(args[0]);
        int ticks = Integer.parseInt(args[1]);
        for (PartSpec p : spec.parts())
            System.out.println("# " + p.model() + " " + p.axis() + " " + p.motion() + " " + p.px() + " " + p.py() + " " + p.pz());
        PartState[] st = spec.states(PartState.seed(0, 64, 0));
        int beat = 0;
        for (int t = 0; t < ticks; t++) {
            for (int i = 2; i < args.length; i++) {
                String[] ev = args[i].split(":");
                if (ev[0].equals("kick") && Integer.parseInt(ev[1]) == t) {
                    double g = ev.length > 2 ? Double.parseDouble(ev[2]) : 1;
                    for (PartState s : st) s.kick(g);
                }
                if (ev[0].equals("stop") && Integer.parseInt(ev[1]) == t) for (PartState s : st) s.release();
                if (ev[0].equals("beats")) {
                    String[] r = ev[1].split("/");
                    String[] ab = r[0].split("-");
                    int a = Integer.parseInt(ab[0]), b = Integer.parseInt(ab[1]), n = Integer.parseInt(r[1]);
                    if (t >= a && t <= b && (t - a) % n == 0) {
                        beat++;
                        for (PartState s : st) s.kick(s.spec().randomSide() && beat % 2 == 0 ? -1 : 1);
                    }
                }
                if (ev[0].equals("wet")) {
                    String[] ab = ev[1].split("-");
                    boolean on = t >= Integer.parseInt(ab[0]) && t <= Integer.parseInt(ab[1]);
                    for (PartState s : st) s.idle(on);
                }
            }
            for (PartState s : st) s.tick();
            StringBuilder line = new StringBuilder().append(t);
            for (PartState s : st) line.append(' ').append(s.value(1)).append(' ').append(s.run());
            System.out.println(line);
        }
    }
}
