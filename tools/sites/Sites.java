import com.jams.relicforge.core.guide.demo.Schematic;
import com.jams.relicforge.core.site.SitePlans;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Writes the overworld sites' structure templates (data/relicforge/structures/sites/<name>.nbt) from core.site.SitePlans.
 * Run tools/sites/run.sh from the repo root; SitePlanTest fails until the files match the plans.
 */
public class Sites {
    public static void main(String[] args) throws Exception {
        Path dir = Path.of("src/main/resources/data/relicforge/structures/sites");
        Files.createDirectories(dir);
        for (int v = 0; v < SitePlans.SMITHY_VARIANTS; v++) {
            var plan = SitePlans.smithy(v);
            Files.write(dir.resolve(SitePlans.smithyName(v) + ".nbt"), Schematic.of(plan));
            System.out.println(SitePlans.smithyName(v) + ": " + plan.blocks().size() + " blocks");
        }
    }
}
