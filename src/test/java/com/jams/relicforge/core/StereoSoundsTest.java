package com.jams.relicforge.core;

import com.jams.relicforge.core.sound.StereoSounds;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** rf477: stereo samples in the world fade like mono ones, and the mod's own samples stay mono. */
class StereoSoundsTest {

    @Test
    void fadesLikeMinecraftsLinearFalloff() {
        assertEquals(1f, StereoSounds.gain(0, 1f, 16), 1e-6);
        assertEquals(0.5f, StereoSounds.gain(8, 1f, 16), 1e-6);
        assertEquals(0f, StereoSounds.gain(16, 1f, 16), 1e-6);
        assertEquals(0f, StereoSounds.gain(400, 1f, 16), 1e-6);
        // louder than 1 carries further, quieter than 1 still carries 16 blocks
        assertEquals(0.5f, StereoSounds.gain(24, 3f, 16), 1e-6);
        assertEquals(0.5f, StereoSounds.gain(8, 0.2f, 16), 1e-6);
    }

    @Test
    void windIsStereo() {
        assertTrue(StereoSounds.isStereo("minecraft:item/elytra/elytra_loop"));
        assertFalse(StereoSounds.isStereo("minecraft:mob/phantom/flap1"));
    }

    /** A stereo sample of our own would be heard at full volume at any distance, so only music may be stereo. */
    @Test
    void ownSamplesAreMono() throws IOException {
        Path root = Path.of("src/main/resources/assets/relicforge/sounds");
        List<String> stereo = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path p : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".ogg"))::iterator) {
                if (root.relativize(p).startsWith("music")) continue;
                if (channels(p) != 1) stereo.add(root.relativize(p).toString());
            }
        }
        assertTrue(stereo.isEmpty(), "stereo samples outside music/: " + stereo);
    }

    /** The channel count from the Vorbis identification header ("\1vorbis", version, channels). */
    private static int channels(Path ogg) throws IOException {
        byte[] head;
        try (InputStream in = Files.newInputStream(ogg)) {
            head = in.readNBytes(256);
        }
        for (int i = 0; i + 11 < head.length; i++) {
            if (head[i] == 1 && head[i + 1] == 'v' && head[i + 2] == 'o' && head[i + 3] == 'r' && head[i + 4] == 'b'
                    && head[i + 5] == 'i' && head[i + 6] == 's') return head[i + 11];
        }
        fail(ogg + " has no Vorbis header");
        return 0;
    }
}
