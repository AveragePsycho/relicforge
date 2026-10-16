package com.jams.relicforge.research;

import com.jams.relicforge.core.research.Qualifier;
import com.jams.relicforge.core.research.Writeup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Research (rf398): a write-up in words: "Slew a Hive Lord: at half a heart, unarmoured". */
public final class Writeups {
    private Writeups() {}

    public static MutableComponent of(String encoded) {
        Writeup w = Writeup.decode(encoded);
        return w == null ? Component.empty() : of(w);
    }

    public static MutableComponent of(Writeup w) {
        // rf401: an advancement deed's subject is the lang key of its words.
        Object subject = w.subject().startsWith("research.relicforge.deed.") ? Component.translatable(w.subject()) : w.subject();
        MutableComponent c = Component.translatable(w.verb().langKey(), subject);
        if (w.qualifiers().isEmpty()) return c;
        c.append(Component.translatable("research.relicforge.q.lead"));
        for (int i = 0; i < w.qualifiers().size(); i++) {
            Qualifier q = Qualifier.byId(w.qualifiers().get(i));
            if (q == null) continue;
            if (i > 0) c.append(Component.translatable("research.relicforge.q.sep"));
            c.append(Component.translatable(q.langKey()));
        }
        return c;
    }

    /** "the Overworld", "the Pool Rooms": a dimension id in words (its lang key, else its path tidied). */
    public static Component place(String dim) {
        if (dim == null || dim.isEmpty()) return Component.empty();
        net.minecraft.resources.ResourceLocation rl = net.minecraft.resources.ResourceLocation.tryParse(dim);
        if (rl == null) return Component.literal(dim);
        String path = rl.getPath().replace('_', ' ');
        String fallback = Character.toUpperCase(path.charAt(0)) + path.substring(1);
        return Component.translatableWithFallback("research.relicforge.place." + rl.getNamespace() + "." + rl.getPath(), fallback);
    }
}
