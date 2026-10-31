package com.jams.relicforge.secret;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.secret.DeepRules;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SecretWeb;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The carriers pass (rf653): a recipe's digits mean nothing to a player on their own (they name materials and reagents
 * by an order nobody knows), so a carrier that shows one also shows the thing itself, small, under its glyph. Per glyph,
 * an item id or "".
 */
final class CarrierItems {
    private CarrierItems() {}

    static String[] of(MinecraftServer server, SecretWeb w, SecretWeb.Clue c) {
        SecretWeb.Fact f = w.facts.get(c.fact());
        int[] line = f.line();
        String[] out = new String[line.length];
        Arrays.fill(out, "");
        if (f.kind() == FactKind.ALLOY_WORD) {
            List<String> ids = new ArrayList<>();
            List<String> items = new ArrayList<>();
            for (var m : RelicContent.artifacts().materials()) ids.add(m.id());
            List<String> pair = DeepRules.picks(new int[] {line[0], line[1]}, ids);
            for (String id : pair)
                for (var m : RelicContent.artifacts().materials()) if (m.id().equals(id)) items.add(m.repair());
            for (int i = 0; i < items.size() && i < 2; i++) out[i] = items.get(i) == null ? "" : items.get(i);
        } else if (f.kind() == FactKind.BREW_ORDER) {
            List<String> ids = new ArrayList<>();
            for (var r : RelicContent.reagents().all()) ids.add(r.id());
            List<String> order = DeepRules.picks(new int[] {line[0], line[1], line[2]}, ids);
            for (int i = 0; i < order.size() && i < 3; i++)
                for (var r : RelicContent.reagents().all()) if (r.id().equals(order.get(i))) out[i] = r.item();
        }
        return out;
    }
}
