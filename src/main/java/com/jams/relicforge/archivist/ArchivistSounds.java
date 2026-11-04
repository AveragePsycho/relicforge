package com.jams.relicforge.archivist;

import com.jams.relicforge.RelicForge;
import net.minecraft.sounds.SoundEvent;

/**
 * Polish P6: the Archivist finale's own sounds ({@code archivist.<cue>}, tools/gen_archivist_sounds.py), in place of the
 * vanilla ones the fight borrowed, so its subtitles stop naming the Warden and the Ravager. Paper, ink, bindings and
 * seals, to match its whispering voice. Each constant stands where one vanilla sound stood (named beside it).
 */
public final class ArchivistSounds {
    private ArchivistSounds() {}

    /** Was the Warden's heartbeat: the Witness body's heart. */
    public static final SoundEvent HEARTBEAT = of("heartbeat");
    /** Was a book's page turning: the page storm. */
    public static final SoundEvent PAGES = of("pages");
    /** Was a generic explosion: an ink-charged blast. */
    public static final SoundEvent BURST = of("burst");
    /** Was a beacon activating: a seal waking. */
    public static final SoundEvent SEAL_WAKE = of("seal_wake");
    /** Was a beacon's power select: a glyph inked into a seal. */
    public static final SoundEvent SEAL_MARK = of("seal_mark");
    /** Was a book put down: a heavy tome. */
    public static final SoundEvent TOME = of("tome");
    /** Was the Warden's attack impact: the Archivist's blow landing. */
    public static final SoundEvent STRIKE = of("strike");
    /** Was an anvil landing: a binding press. */
    public static final SoundEvent PRESS = of("press");
    /** Was the Ravager's roar. */
    public static final SoundEvent ROAR = of("roar");
    /** Was a beacon deactivating: a seal going to sleep. */
    public static final SoundEvent SEAL_SLEEP = of("seal_sleep");
    /** Was the Warden's tendril clicks: a quill scratching. */
    public static final SoundEvent QUILL = of("quill");
    /** Was the Warden's sonic charge: drawing breath. */
    public static final SoundEvent INHALE = of("inhale");
    /** Was the Warden's roar. */
    public static final SoundEvent BELLOW = of("bellow");
    /** Was the Warden hurt. */
    public static final SoundEvent RECOIL = of("recoil");
    /** Was a shield blocking: a blow turned on a binding. */
    public static final SoundEvent WARD = of("ward");
    /** Was a slime squishing: wet ink. */
    public static final SoundEvent INK = of("ink");

    private static SoundEvent of(String cue) {
        return SoundEvent.createVariableRangeEvent(RelicForge.id("archivist." + cue));
    }
}
