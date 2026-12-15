package com.jams.relicforge.client.bloom;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bloom.BloomSites;
import com.jams.relicforge.bloom.dress.BloomBlocks;
import com.jams.relicforge.bloom.dress.BloomSounds;
import com.jams.relicforge.bloom.dress.GrowthBlock;
import com.jams.relicforge.city.CityBiomes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * City ambience (outbreak thread G, G6 A). In an outbreak city a loop plays where the player stands: the street by day
 * (overgrown or ashen) or by night (the crowd is out), and indoors a bed chosen by the growth round about, since growth
 * is what says what a building is and how deep the Bloom has it: gill tiers the metro and sewers, sacs a hospital, vent
 * stalks industry, puffballs a military base, else a home, shop or office by the tier of its growth (Turned, Rooted,
 * Fruiting). Indoors it takes the place of the vanilla cave ambience. Music is left alone. Loops crossfade over a couple
 * of seconds when the place changes.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class BloomAmbience {
    private BloomAmbience() {}

    static final int EVERY = 20;
    static final int REACH = 8;
    static final float VOLUME = 0.6f;

    private static Loop current;
    private static String currentName;
    /** Growth seen in this dimension (the streets of a city the Bloom never took stay plain). */
    private static boolean seenGrowth;
    private static Level seenIn;
    /** Indoors in a city: vanilla cave ambience is held back. */
    private static boolean inside;

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            stopAll();
            return;
        }
        if (p.tickCount % EVERY != 0) return;
        if (seenIn != mc.level) {
            seenIn = mc.level;
            seenGrowth = false;
        }
        String want = choose(mc.level, p);
        if (want == null ? currentName == null : want.equals(currentName)) return;
        if (current != null) current.fadeOut();
        current = null;
        currentName = want;
        if (want == null) return;
        SoundEvent ev = BloomSounds.get("ambient." + want);
        if (ev == null) return;
        current = new Loop(ev);
        mc.getSoundManager().play(current);
    }

    /** Which loop fits where the player stands, or null outside a city. */
    static String choose(Level level, LocalPlayer p) {
        BlockPos at = p.blockPosition();
        BlockPos top = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, at);
        boolean city = CityBiomes.city(level, at) || CityBiomes.city(level, top);
        inside = false;
        if (!city) return null;
        boolean covered = !level.canSeeSky(BlockPos.containing(p.getEyePosition()));
        Seen s = scan(level, at);
        if (s.any) seenGrowth = true;
        if (!covered) {
            long time = level.getDayTime() % 24000L;
            boolean night = time > 13000 && time < 23000;
            if (night && seenGrowth) return "street_night";
            return level.getBiome(at).is(BloomSites.ASHEN) || level.getBiome(top).is(BloomSites.ASHEN) ? "street_day_ashen" : "street_day";
        }
        inside = true;
        if (s.gills || (at.getY() < level.getSeaLevel() - 6 && top.getY() - at.getY() > 10)) return "underground";
        if (s.sac) return "hospital";
        if (s.stalk) return "industrial";
        if (s.puffball) return "military";
        return switch (s.tier) {
            case 3 -> "indoor_fruiting";
            case 2 -> "indoor_rooted";
            default -> "indoor_turned";
        };
    }

    static final class Seen {
        boolean any, gills, sac, stalk, puffball;
        int tier;
    }

    /** What growth there is within {@link #REACH} blocks (sections without any skipped from their palettes). */
    static Seen scan(Level level, BlockPos at) {
        Seen s = new Seen();
        for (int sx = SectionPos.blockToSectionCoord(at.getX() - REACH); sx <= SectionPos.blockToSectionCoord(at.getX() + REACH); sx++)
            for (int sz = SectionPos.blockToSectionCoord(at.getZ() - REACH); sz <= SectionPos.blockToSectionCoord(at.getZ() + REACH); sz++) {
                if (!level.hasChunk(sx, sz)) continue;
                LevelChunk c = level.getChunk(sx, sz);
                for (int sy = SectionPos.blockToSectionCoord(at.getY() - REACH); sy <= SectionPos.blockToSectionCoord(at.getY() + REACH); sy++) {
                    int idx = c.getSectionIndexFromSectionY(sy);
                    if (idx < 0 || idx >= c.getSectionsCount()) continue;
                    LevelChunkSection sec = c.getSection(idx);
                    if (sec.hasOnlyAir() || !sec.maybeHas(BloomBlocks::isGrowth)) continue;
                    int x0 = Math.max(sx << 4, at.getX() - REACH), x1 = Math.min((sx << 4) + 15, at.getX() + REACH);
                    int y0 = Math.max(sy << 4, at.getY() - REACH), y1 = Math.min((sy << 4) + 15, at.getY() + REACH);
                    int z0 = Math.max(sz << 4, at.getZ() - REACH), z1 = Math.min((sz << 4) + 15, at.getZ() + REACH);
                    for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
                        BlockState b = sec.getBlockState(x & 15, y & 15, z & 15);
                        if (!BloomBlocks.isGrowth(b)) continue;
                        s.any = true;
                        if (b.is(BloomBlocks.GILLS.get())) s.gills = true;
                        else if (b.is(BloomBlocks.SAC.get())) s.sac = true;
                        else if (b.is(BloomBlocks.STALK.get())) s.stalk = true;
                        else if (b.is(BloomBlocks.PUFFBALL.get())) s.puffball = true;
                        if (b.hasProperty(GrowthBlock.TIER)) s.tier = Math.max(s.tier, b.getValue(GrowthBlock.TIER));
                    }
                }
            }
        return s;
    }

    static void stopAll() {
        if (current != null) current.fadeOut();
        current = null;
        currentName = null;
        inside = false;
    }

    /** G6 A: inside an infected building the city's own bed replaces the cave ambience. */
    @SubscribeEvent
    public static void onPlaySound(PlaySoundEvent e) {
        SoundInstance s = e.getSound();
        if (s == null || !inside || current == null) return;
        String path = s.getLocation().getPath();
        if (s.getLocation().getNamespace().equals("minecraft") && path.startsWith("ambient.cave")) e.setSound(null);
    }

    /** A looping bed that fades in, and out when it's let go. */
    static final class Loop extends AbstractTickableSoundInstance {
        private boolean leaving;
        private float level;

        Loop(SoundEvent ev) {
            super(ev, SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
            looping = true;
            delay = 0;
            relative = true;
            attenuation = SoundInstance.Attenuation.NONE;
            volume = 0.001f;
        }

        void fadeOut() {
            leaving = true;
        }

        @Override
        public void tick() {
            level += leaving ? -0.025f : 0.025f;   // two seconds either way
            if (leaving && level <= 0) {
                stop();
                return;
            }
            level = Math.min(1, Math.max(0, level));
            volume = Math.max(0.001f, level * VOLUME);
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }
}
