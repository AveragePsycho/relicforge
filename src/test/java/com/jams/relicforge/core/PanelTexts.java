package com.jams.relicforge.core;

import com.jams.relicforge.core.ui.panel.Widget;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Walks a panel page: every widget's own texts have lang lines (vanilla names aside), and the ids that act are collected. */
public final class PanelTexts {
    private PanelTexts() {}

    private static final List<String> VANILLA = List.of("item.", "effect.", "enchantment.", "biome.", "entity.", "block.", "attribute.");

    public static void walk(Widget w, Set<String> ids) {
        if (!w.id().isEmpty()) ids.add(w.id());
        for (Object v : w.props().values()) texts(v);
        for (Widget c : w.children()) walk(c, ids);
    }

    private static void texts(Object v) {
        if (v instanceof Map<?, ?> m) {
            if (m.get("k") instanceof String k && VANILLA.stream().noneMatch(k::startsWith)) {
                assertTrue(TestLang.has(k), "missing lang key " + k);
            }
            for (Object o : m.values()) texts(o);
        } else if (v instanceof List<?> l) {
            for (Object o : l) texts(o);
        }
    }
}
