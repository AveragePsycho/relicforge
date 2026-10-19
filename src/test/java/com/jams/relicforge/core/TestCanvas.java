package com.jams.relicforge.core;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Icon;

import java.util.ArrayList;
import java.util.List;

/** A canvas that draws nothing and remembers every text key it was asked to draw (6 px a character). */
public final class TestCanvas implements Canvas {
    public final List<String> keys = new ArrayList<>();

    public void fill(int x0, int y0, int x1, int y1, int argb) {}

    public int text(String key, int x, int y, int argb, Object... args) {
        keys.add(key);
        return width(key, args);
    }

    public int width(String key, Object... args) {
        return key.length() * 6;
    }

    public void scaled(String key, float x, float y, float scale, int argb, Object... args) {
        keys.add(key);
    }

    public int paragraph(String key, int x, int y, int w, int argb) {
        keys.add(key);
        return 30;
    }

    public void icon(Icon icon, int x, int y, float scale) {}

    public void tip(int x, int y, int w, int h, String key, Object... args) {}
}
