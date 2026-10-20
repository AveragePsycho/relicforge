package com.jams.relicforge.archivist.inside.guardian;

import com.jams.relicforge.archivist.inside.InsideCues;

/**
 * The Scrivener's own visual cues, server side (ids from {@link InsideCues#SCRIVENER_CUES}, twenty of them), sent through
 * {@link InsideCues#near}/{@link InsideCues#to} and drawn by client.archivist.inside.ScrivenerVfx.
 */
public final class ScrivenerCues {
    private ScrivenerCues() {}

    static final int BASE = InsideCues.SCRIVENER_CUES;
}
