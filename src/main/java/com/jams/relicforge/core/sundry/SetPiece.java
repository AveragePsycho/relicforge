package com.jams.relicforge.core.sundry;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.role.Roles;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A set-piece sundry (S12 A): hand-made, like a cornerstone, beside the rolled ones. Its relic parts are fixed and still
 * scale with its rank; a few have a runtime of their own (the Pocket Bridge unrolling, the Shelter's hut).
 *
 * <p>Files: {@code data/<namespace>/relicforge/sundry/<id>.json}
 * <pre>{"chassis": "packet", "delivery": "bolt", "payloads": ["bulwark_wall"], "elements": ["earth"], "min_rarity": "common",
 *  "weight": 3, "origin": "", "runtime": "", "uses": 0}</pre>
 * {@code origin} names a Backrooms level for that level's shelf stock ("lobby", "hotel"); "" for anywhere.
 * {@code runtime} is "" (the relic does it all), "bridge", "shelter" or "exit_sign". {@code uses} (0 for the rank's) fixes the count:
 * the Stitched Doll's 1.
 */
public record SetPiece(String id, Chassis chassis, String delivery, String form, List<String> payloads, List<String> motifs,
                       List<String> modifiers, List<String> elements, List<String> roles, String trigger, String boon,
                       Rarity minRarity, int weight, String origin, String runtime, int uses) {
    public static final String FOLDER = "sundry/";
    public static final String BRIDGE = "bridge", SHELTER = "shelter", EXIT_SIGN = "exit_sign";

    public SetPiece {
        payloads = List.copyOf(payloads);
        motifs = List.copyOf(motifs);
        modifiers = List.copyOf(modifiers);
        elements = List.copyOf(elements);
        roles = roles.isEmpty() ? Roles.DEFAULT : List.copyOf(roles);
        form = form == null ? "" : form;
        trigger = trigger == null ? "" : trigger;
        boon = boon == null ? "" : boon;
        origin = origin == null ? "" : origin;
        runtime = runtime == null ? "" : runtime;
    }

    public boolean anywhere() {
        return origin.isEmpty();
    }

    public record Result(Map<String, SetPiece> pieces, List<String> errors) {}

    public static Result load(List<PoolLoader.RawFile> files) {
        Map<String, SetPiece> out = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        for (PoolLoader.RawFile f : files) {
            if (!f.path().startsWith(FOLDER) || !f.path().endsWith(".json")) continue;
            String name = f.path().substring(FOLDER.length(), f.path().length() - 5);
            String id = f.namespace().equals("relicforge") ? name : f.namespace() + ":" + name;
            try {
                Map<String, Object> j = Json.parseObject(f.text());
                if (Boolean.TRUE.equals(j.get("disabled"))) {
                    out.remove(id);
                    continue;
                }
                Chassis c = Chassis.byId(str(j, "chassis"));
                if (c == null) throw new IllegalArgumentException("unknown chassis " + j.get("chassis"));
                Rarity min = Rarity.COMMON;
                for (Rarity r : Rarity.values()) if (r.id().equals(str(j, "min_rarity"))) min = r;
                out.put(id, new SetPiece(id, c, str(j, "delivery"), str(j, "form"), list(j, "payloads"), list(j, "motifs"),
                        list(j, "modifiers"), list(j, "elements"), list(j, "roles"), str(j, "trigger"), str(j, "boon"), min,
                        j.get("weight") instanceof Number n ? Math.max(1, n.intValue()) : 1, str(j, "origin"), str(j, "runtime"),
                        j.get("uses") instanceof Number u ? Math.max(0, u.intValue()) : 0));
            } catch (RuntimeException e) {
                errors.add(f.namespace() + ":" + f.path() + ": " + e.getMessage());
            }
        }
        return new Result(out, errors);
    }

    private static String str(Map<String, Object> j, String key) {
        return j.get(key) instanceof String s ? s : "";
    }

    private static List<String> list(Map<String, Object> j, String key) {
        List<String> out = new ArrayList<>();
        if (j.get(key) instanceof List<?> l) for (Object o : l) if (o instanceof String s) out.add(s);
        return out;
    }
}
