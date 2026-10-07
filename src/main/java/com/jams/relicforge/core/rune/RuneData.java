package com.jams.relicforge.core.rune;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.data.PoolLoader;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runes from datapacks, {@code relicforge/rune/<id>.json} (rf85; see {@link RuneDef}). Pure, like the
 * rite loader: the Minecraft side hands over the files (the same ones synced to clients) and installs
 * the book. Runes from other namespaces are ids "namespace:name".
 */
public final class RuneData {
    private RuneData() {}

    public static final String FOLDER = "rune/";

    public record Result(RuneBook book, List<String> errors) {}

    public static Result load(List<PoolLoader.RawFile> files) {
        Map<String, Map<String, Object>> entries = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        for (PoolLoader.RawFile f : files) {
            if (!f.path().startsWith(FOLDER) || !f.path().endsWith(".json")) continue;
            String name = f.path().substring(FOLDER.length(), f.path().length() - 5);
            if (name.contains("/")) continue;
            String id = f.namespace().equals("relicforge") ? name : f.namespace() + ":" + name;
            try {
                entries.remove(id);   // a later pack's entry goes last
                entries.put(id, Json.parseObject(f.text()));
            } catch (RuntimeException e) {
                errors.add(f.namespace() + ":" + f.path() + ": " + e.getMessage());
            }
        }
        RuneBook book = RuneBook.of(entries, errors::add);
        return new Result(book, errors);
    }
}
