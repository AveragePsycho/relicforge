package com.jams.relicforge.archivist.inside.guardian;

import com.jams.relicforge.archivist.inside.InsideCues;

/**
 * The Curator's own visual cues, server side (ids from {@link InsideCues#CURATOR_CUES}, twenty of them), sent through
 * {@link InsideCues#near}/{@link InsideCues#to} and drawn by client.archivist.inside.CuratorVfx.
 */
public final class CuratorCues {
    private CuratorCues() {}

    static final int BASE = InsideCues.CURATOR_CUES;
}
