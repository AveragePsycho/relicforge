package com.jams.relicforge.core.gore;

/**
 * The client's Gore setting (Jams 2026-12-10: Full by default). FULL: every wound look, spray and stain. REDUCED:
 * missing limbs and a small puff, no lingering drips. OFF: limbs still go missing (it is how the fight reads) but no
 * fluid is drawn at all.
 */
public enum GoreSetting { OFF, REDUCED, FULL }
