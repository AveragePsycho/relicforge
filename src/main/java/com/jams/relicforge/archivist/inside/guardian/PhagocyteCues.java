package com.jams.relicforge.archivist.inside.guardian;

import com.jams.relicforge.archivist.inside.InsideCues;

/**
 * The Phagocyte's own visual cues, server side (ids from {@link InsideCues#PHAGOCYTE_CUES}, twenty of them), sent through
 * {@link InsideCues#near}/{@link InsideCues#to} and drawn by client.archivist.inside.PhagocyteVfx.
 */
public final class PhagocyteCues {
    private PhagocyteCues() {}

    static final int BASE = InsideCues.PHAGOCYTE_CUES;
}
