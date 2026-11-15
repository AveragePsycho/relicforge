package com.jams.relicforge.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jams.relicforge.core.ui.SettingsArt;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraftforge.common.ForgeConfigSpec;
import org.junit.jupiter.api.Test;

/** Plan 08: every client option reaches the settings screen, on a tab, with its words written. */
class SettingsListTest {
    private static List<ForgeConfigSpec.ConfigValue<?>> declared() throws Exception {
        List<ForgeConfigSpec.ConfigValue<?>> out = new ArrayList<>();
        for (Field f : ClientConfig.class.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) || !ForgeConfigSpec.ConfigValue.class.isAssignableFrom(f.getType())) continue;
            f.setAccessible(true);
            out.add((ForgeConfigSpec.ConfigValue<?>) f.get(null));
        }
        return out;
    }

    @Test
    void everyOptionInTheConfigIsOnTheScreenOnce() throws Exception {
        Set<String> listed = new HashSet<>();
        for (ClientConfig.Option o : ClientConfig.OPTIONS) assertTrue(listed.add(o.name()), "listed twice: " + o.name());
        List<ForgeConfigSpec.ConfigValue<?>> values = declared();
        assertFalse(values.isEmpty());
        for (ForgeConfigSpec.ConfigValue<?> v : values) {
            String name = v.getPath().get(v.getPath().size() - 1);
            assertTrue(listed.contains(name), name + " is in ClientConfig but missing from ClientConfig.OPTIONS");
        }
        assertEquals(values.size(), ClientConfig.OPTIONS.size(), "OPTIONS lists something ClientConfig does not declare");
    }

    @Test
    void everyTabHasOptions() {
        for (SettingsArt.Tab t : SettingsArt.Tab.values()) assertFalse(ClientConfig.options(t).isEmpty(), t + " is empty");
    }

    @Test
    void slidersHaveARangeAndTheirDefaultsSitOnAStep() {
        for (ClientConfig.Option o : ClientConfig.OPTIONS) {
            SettingsArt.Row r = o.row(0);
            if (r.kind() != SettingsArt.Kind.SLIDER) continue;
            assertTrue(r.max() > r.min(), o.name());
            assertTrue(o.step() > 0 && o.step() <= r.max() - r.min(), o.name() + " step");
            assertEquals(r.fallback(), SettingsArt.snap(r, r.fallback()), 1e-9, o.name() + "'s default is between steps");
            assertEquals(r.max(), SettingsArt.snap(r, r.max()), o.step() / 2 + 1e-9, o.name() + "'s top is out of reach");
        }
    }

    @Test
    void everyOptionHasALabelATooltipAndItsChoicesWritten() throws Exception {
        String lang = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        for (ClientConfig.Option o : ClientConfig.OPTIONS) {
            assertEquals("relicforge.configgui.client." + o.name(), o.label());
            assertTrue(lang.contains("\"" + o.label() + "\""), "no label: " + o.label());
            assertTrue(lang.contains("\"" + o.label() + SettingsArt.TOOLTIP + "\""), "no tooltip: " + o.label());
            for (String c : o.choiceKeys()) assertTrue(lang.contains("\"" + c + "\""), "no choice: " + c);
        }
    }
}
