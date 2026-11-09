import com.jams.relicforge.core.guide.demo.BuildDemo;
import com.jams.relicforge.core.guide.demo.Schematic;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Writes every Ponder scene's schematic (assets/relicforge/ponder/<id>.nbt) and its Ponder lang lines (to
 * build/ponder_lang.json, which run.sh merges into en_us.json) from core.guide.demo.BuildDemo. Run tools/ponder_demos/run.sh.
 */
public class PonderDemos {
    public static void main(String[] args) throws Exception {
        Path assets = Path.of("src/main/resources/assets/relicforge");
        Map<String, String> lang = new Gson().fromJson(Files.readString(assets.resolve("lang/en_us.json")), new TypeToken<Map<String, String>>() {}.getType());
        Map<String, String> out = new LinkedHashMap<>();
        Path dir = assets.resolve("ponder");
        Files.createDirectories(dir);
        for (BuildDemo d : BuildDemo.scenes()) {
            Files.write(dir.resolve(d.id() + ".nbt"), Schematic.of(d));
            out.putAll(d.ponderLang(k -> {
                String v = lang.get(k);
                if (v == null) throw new IllegalStateException("no lang key " + k + " (scene " + d.id() + ")");
                return v;
            }));
        }
        Files.createDirectories(Path.of("build"));
        Gson g = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
        Files.writeString(Path.of("build/ponder_lang.json"), g.toJson(out));
        System.out.println(BuildDemo.scenes().size() + " scenes, " + out.size() + " lang lines");
    }
}
