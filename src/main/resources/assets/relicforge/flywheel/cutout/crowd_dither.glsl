// Horde rework R4: the crowd's cutout. The Facsimile atlas is fully clear or fully opaque, so the colour's alpha here is
// the instance's (CrowdFrame.maskAlpha) on opaque texels and 0 on clear ones:
//   above 0.97        drawn whole;
//   0.5 .. 0.95       "in" mask: keep the pixels whose 4x4 Bayer value is below (a - 0.5) / 0.45;
//   0.06 .. 0.46      "out" mask: keep the pixels whose Bayer value is at or above (a - 0.06) / 0.4;
//   below 0.04        a clear texel (or nothing left): dropped.
// The two tiers of a body changing detail get the "in" and "out" masks of one threshold: together they cover every pixel
// once, the old tier's share shrinking as the new one's grows. Same matrix as CrowdFrame.BAYER.
bool flw_discardPredicate(vec4 color) {
    float a = color.a;
    if (a < 0.04) {
        return true;
    }
    if (a > 0.97) {
        return false;
    }
    ivec2 p = ivec2(gl_FragCoord.xy) & 3;
    int i = p.y * 4 + p.x;
    float bayer;
    if (i < 8) {
        bayer = i < 4 ? (i < 2 ? (i == 0 ? 0.0 : 8.0) : (i == 2 ? 2.0 : 10.0))
                      : (i < 6 ? (i == 4 ? 12.0 : 4.0) : (i == 6 ? 14.0 : 6.0));
    } else {
        bayer = i < 12 ? (i < 10 ? (i == 8 ? 3.0 : 11.0) : (i == 10 ? 1.0 : 9.0))
                       : (i < 14 ? (i == 12 ? 15.0 : 7.0) : (i == 14 ? 13.0 : 5.0));
    }
    float d = (bayer + 0.5) / 16.0;
    if (a >= 0.48) {
        return d >= (a - 0.5) / 0.45;
    }
    return d < (a - 0.06) / 0.4;
}
