package com.jams.relicforge.core;

import com.jams.relicforge.dome.BandPaint;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** rf335: the painted band above the wall: a sky in paint, with clouds and the concrete showing through. */
class DomeBandPaintTest {
    static float brightness(int c) {
        return (((c >> 16) & 255) + ((c >> 8) & 255) + (c & 255)) / 765f;
    }

    @Test
    void paintedSkyWithCloudsAndBareConcrete() {
        int clouds = 0, bare = 0, blue = 0;
        for (int y = 0; y < BandPaint.H; y += 2) {
            for (int x = 0; x < BandPaint.W; x += 2) {
                int c = BandPaint.texel(x, y);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (r > 225 && g > 225) clouds++;
                else if (b > r + 20) blue++;
                else if (Math.abs(r - b) < 12 && Math.abs(r - g) < 12) bare++;
            }
        }
        int all = BandPaint.W * BandPaint.H / 4;
        assertTrue(blue > all / 2, "mostly painted sky: " + blue + " of " + all);
        assertTrue(clouds > all / 100, "some clouds: " + clouds);
        assertTrue(bare > all / 200 && bare < all / 4, "some concrete showing: " + bare);
    }

    @Test
    void darkerCorniceUnderTheVaultAndPaleSkyLowDown() {
        float cornice = 0, low = 0;
        int corniceRow = (int) (BandPaint.H * 60 / BandPaint.HEIGHT);
        for (int x = 0; x < BandPaint.W; x++) {
            cornice += brightness(BandPaint.texel(x, corniceRow));
            low += brightness(BandPaint.texel(x, BandPaint.H - 60));
        }
        assertTrue(cornice / BandPaint.W < 0.25f, "the cornice is dark");
        assertTrue(low / BandPaint.W > 0.6f, "low down the paint is the pale of the horizon");
    }
}
