package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.Rot;
import com.jams.relicforge.core.random.Seeds;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The rot of each creature kind's own skin, made once per skin and stage (core.blight.Rot paints it): a texture drawn
 * over the skin, and a white seam mask drawn emissive in the hive's colour. A skin that isn't a plain resource (a
 * downloaded player skin, a texture another mod builds at runtime) gets no rot; the rest of the look still applies.
 */
public final class BlightTextures {
    private BlightTextures() {}

    public record Pair(ResourceLocation rot, ResourceLocation seams) {}

    private static final Pair NONE = new Pair(null, null);
    private static final Map<String, Pair> CACHE = new HashMap<>();

    /** The rot for {@code skin} at {@code stage}, or null if this skin can't be read. */
    public static Pair get(ResourceLocation skin, int stage) {
        String key = skin + "#" + stage;
        Pair p = CACHE.get(key);
        if (p == null) {
            p = make(skin, stage);
            CACHE.put(key, p);
        }
        return p == NONE ? null : p;
    }

    private static Pair make(ResourceLocation skin, int stage) {
        Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(skin);
        if (res.isEmpty()) return NONE;
        try (InputStream in = res.get().open(); NativeImage img = NativeImage.read(in)) {
            int w = img.getWidth(), h = img.getHeight();
            int[] argb = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) argb[y * w + x] = toArgb(img.getPixelRGBA(x, y));
            Rot.Layers l = Rot.paint(argb, w, h, stage, Seeds.ofString(skin.toString()));
            return new Pair(upload("blight_rot", l.rot(), w, h), upload("blight_seams", l.seams(), w, h));
        } catch (Exception ex) {
            RelicForge.LOGGER.debug("No blight rot for {}: {}", skin, ex.toString());
            return NONE;
        }
    }

    private static ResourceLocation upload(String name, int[] argb, int w, int h) {
        NativeImage out = new NativeImage(w, h, false);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) out.setPixelRGBA(x, y, toAbgr(argb[y * w + x]));
        return Minecraft.getInstance().getTextureManager().register(name, new DynamicTexture(out));
    }

    /** NativeImage keeps pixels as ABGR. */
    static int toArgb(int abgr) {
        return (abgr & 0xFF00FF00) | ((abgr & 0xFF) << 16) | ((abgr >> 16) & 0xFF);
    }

    static int toAbgr(int argb) {
        return (argb & 0xFF00FF00) | ((argb & 0xFF) << 16) | ((argb >> 16) & 0xFF);
    }

    /** After a resource reload: skins may have changed. (The old textures stay registered; there are few.) */
    public static void clear() {
        CACHE.clear();
    }
}
