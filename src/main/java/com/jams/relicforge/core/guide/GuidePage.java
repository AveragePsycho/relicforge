package com.jams.relicforge.core.guide;

import java.util.function.Supplier;

/**
 * One page: a picture and a caption of a line or three under it.
 *
 * @param visual  makes the page's picture (a new one each time the page opens)
 * @param caption the lang key of the caption
 */
public record GuidePage(Supplier<Visual> visual, String caption) {
    public static GuidePage of(Supplier<Visual> visual, String caption) {
        return new GuidePage(visual, caption);
    }
}
