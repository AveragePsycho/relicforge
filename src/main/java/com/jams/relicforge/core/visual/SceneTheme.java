package com.jams.relicforge.core.visual;

/**
 * The theme of a {@link PowerCue#SCENE} cue: a {@link SceneVerb}, a {@link SceneLook} and a strength 0-15 packed into
 * one int ({@code verb + 16 * look + 1024 * strength}). Visuals packs a cue's theme into a float with the cue, so the
 * largest theme must stay under 65,000 (it is 16,383).
 */
public final class SceneTheme {
    private SceneTheme() {}

    /** Strength 0 means the verb's own default amount. */
    public static final int STRENGTHS = 16, LARGEST = SceneVerb.MAX - 1 + SceneVerb.MAX * (SceneLook.MAX - 1)
            + SceneVerb.MAX * SceneLook.MAX * (STRENGTHS - 1);

    public static int encode(SceneVerb verb, SceneLook look, int strength) {
        int s = Math.max(0, Math.min(STRENGTHS - 1, strength));
        return verb.ordinal() + SceneVerb.MAX * look.ordinal() + SceneVerb.MAX * SceneLook.MAX * s;
    }

    public static SceneVerb verb(int theme) {
        return SceneVerb.of(theme % SceneVerb.MAX);
    }

    public static SceneLook look(int theme) {
        return SceneLook.of((theme / SceneVerb.MAX) % SceneLook.MAX);
    }

    public static int strength(int theme) {
        return (theme / (SceneVerb.MAX * SceneLook.MAX)) % STRENGTHS;
    }

    /** How many times the verb's default count a strength asks for: 0 (and 4) the default, 1 a quarter, 15 nearly four times. */
    public static float amount(int strength) {
        return strength <= 0 ? 1f : strength / 4f;
    }

    /** RGB distance between two colours, for keeping looks apart. */
    public static double distance(int a, int b) {
        int dr = ((a >> 16) & 255) - ((b >> 16) & 255), dg = ((a >> 8) & 255) - ((b >> 8) & 255), db = (a & 255) - (b & 255);
        return Math.sqrt(dr * dr + dg * dg + db * db);
    }
}
