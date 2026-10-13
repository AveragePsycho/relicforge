package com.jams.relicforge.client;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Key names in lang text follow the player's own bindings (rf313). Text that only the client ever
 * shows (guide pages, tooltips) writes a key as {@code {key.relicforge.unleash}} (any key mapping's
 * id, vanilla ones too, like {@code {key.sneak}}) and is drawn through {@link #fill}; text the server
 * sends passes {@code Component.keybind(...)} as a {@code %s} argument instead.
 *
 * <p>Common code only (chat components), so items may call it from their tooltip methods; key
 * names resolve on the client, where those run.
 */
public final class KeyText {
    private KeyText() {}

    private static final Pattern TOKEN = Pattern.compile("\\{(key\\.[a-z0-9_.]+)\\}");

    /** {@code text} with every {@code {key.*}} token replaced by that key's bound name. */
    public static String fill(String text) {
        if (text.indexOf("{key.") < 0) return text;
        Matcher m = TOKEN.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) m.appendReplacement(out, Matcher.quoteReplacement(Component.keybind(m.group(1)).getString()));
        m.appendTail(out);
        return out.toString();
    }

    /** A translated line with its key tokens filled; the plain translatable when it has none. */
    public static MutableComponent translatable(String key, Object... args) {
        MutableComponent c = Component.translatable(key, args);
        String s = c.getString();
        return s.indexOf("{key.") < 0 ? c : Component.literal(fill(s));
    }
}
