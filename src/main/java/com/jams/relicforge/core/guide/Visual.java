package com.jams.relicforge.core.guide;

/**
 * The picture at the top of a guide page: a diagram, a recipe or a little demonstration that
 * plays itself. A fresh one is made each time its page opens; {@link #tick} runs twenty times a
 * second while it's open, and {@link #draw} every frame, inside the box it's given
 * ({@link GuideBook#VISUAL_W} by {@link GuideBook#VISUAL_H}).
 */
public interface Visual {
    default void tick() {}

    void draw(Canvas c, int x, int y, int w, int h, float partial);

    /** A left click at (x, y) from the picture's top-left; returns whether the picture took it (the writ pickers). */
    default boolean click(int x, int y) {
        return false;
    }
}
