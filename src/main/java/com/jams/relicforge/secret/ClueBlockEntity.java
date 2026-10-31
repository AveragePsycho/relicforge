package com.jams.relicforge.secret;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * A clue carrier's state: which clue, under which secret, and its glyphs as written (-1 where scratched off), sent to
 * the client to draw. A notice is read by looking straight at it from close by; a bell is heard by whoever is near when
 * it rings its pattern (one strike per glyph shown, a breath where one is missing).
 */
public class ClueBlockEntity extends BlockEntity {
    int clue = -1, roll;
    int[] glyphs = new int[0];
    /** A bell: game time it next rings, and where in its pattern it is (-1 not ringing). */
    long nextRing;
    int ringing = -1;
    /** Step 8: made louder by housekeeping or a stalled server (its whole line; a bell rings oftener). */
    boolean loud;

    public ClueBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CLUE.get(), pos, state);
    }

    public int[] glyphs() {
        return glyphs;
    }

    /** Reading distance for a notice, hearing distance for a bell. */
    static final double READ = 6, HEAR = 16;
    /** Ticks between a bell's patterns, while someone is about; between strikes. */
    static final int RING_EVERY = 1200, STRIKE = 8;

    public static void serverTick(Level level, BlockPos pos, BlockState state, ClueBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || be.clue < 0) return;
        boolean bell = state.getBlock() instanceof ClueBlock b && b.bell;
        long now = level.getGameTime();
        if (bell) {
            be.ring(sl, pos, now);
            return;
        }
        if (now % 20 != (pos.asLong() & 0xF)) return;
        Vec3 c = Vec3.atCenterOf(pos);
        for (ServerPlayer p : sl.players()) {
            if (p.isSpectator() || p.distanceToSqr(c) > READ * READ) continue;
            if (p.getLookAngle().dot(c.subtract(p.getEyePosition()).normalize()) < 0.95) continue;
            be.witness(p);
        }
    }

    /** A bell rings its pattern every so often while someone is near; everyone near hears it whole. */
    void ring(ServerLevel sl, BlockPos pos, long now) {
        if (ringing < 0) {
            if (now < nextRing || now % 20 != 0) return;
            if (sl.getNearestPlayer(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 24, false) == null) return;
            ringing = 0;
            int every = loud ? RING_EVERY / com.jams.relicforge.core.secret.Reactions.LOUD_RING : RING_EVERY;
            nextRing = now + every + sl.getRandom().nextInt(400);
            setChanged();
        }
        if ((now % STRIKE) != 0) return;
        if (ringing >= glyphs.length) {
            ringing = -1;
            Vec3 c = Vec3.atCenterOf(pos);
            for (ServerPlayer p : sl.players()) if (!p.isSpectator() && p.distanceToSqr(c) <= HEAR * HEAR) witness(p);
            return;
        }
        if (glyphs[ringing] >= 0) {
            // Pitch from the glyph: a pattern you can learn by ear.
            float pitch = 0.6f + (glyphs[ringing] % 8) * 0.1f;
            sl.playSound(null, pos, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 1.2f, pitch);
        }
        ringing++;
    }

    void witness(ServerPlayer p) {
        if (roll != WorldSecrets.of(p.server).roll()) return;   // an old season's clue: a keepsake now
        Casebook.witnessClue(p, clue, glyphs);
    }

    void set(int clue, int roll, int[] glyphs, boolean loud) {
        this.clue = clue;
        this.roll = roll;
        this.glyphs = glyphs;
        this.loud = loud;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("Clue", clue);
        tag.putInt("Roll", roll);
        tag.putIntArray("Glyphs", glyphs);
        tag.putLong("NextRing", nextRing);
        tag.putBoolean("Loud", loud);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        clue = tag.contains("Clue") ? tag.getInt("Clue") : -1;
        roll = tag.getInt("Roll");
        glyphs = tag.getIntArray("Glyphs");
        nextRing = tag.getLong("NextRing");
        loud = tag.getBoolean("Loud");
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag t = new CompoundTag();
        t.putIntArray("Glyphs", glyphs);
        return t;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
