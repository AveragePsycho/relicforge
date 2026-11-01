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
    /** The carriers pass: a stencil lamp's hour (0 dawn .. 3 midnight), -1 for none. */
    int hour = -1;
    /** The carriers pass: what a glyph stands for, drawn under it ("" for nothing): a recipe's materials or reagents. */
    String[] items = new String[0];
    /** rf667, client: a bell's BELL stencilled on the floor beside it (-1 none). */
    public int label = -1;

    public ClueBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CLUE.get(), pos, state);
    }

    public int[] glyphs() {
        return glyphs;
    }

    public int hour() {
        return hour;
    }

    public String[] items() {
        return items;
    }

    /** Where a lamp throws its line: the floor two blocks out in front of it (the top of that floor block). */
    public static Vec3 throwAt(BlockPos pos, net.minecraft.core.Direction facing) {
        BlockPos f = pos.relative(facing, 2);
        return new Vec3(f.getX() + 0.5, pos.getY() - 1 + 0.02, f.getZ() + 0.5);
    }

    /** A flap board clatters (shuffles its flaps and settles back) every so often: ticks between, how long. */
    public static final int FLAP_EVERY = 400, FLAP_FOR = 14;

    public static boolean flapping(BlockPos pos, long time) {
        return Math.floorMod(time + (pos.asLong() * 31), FLAP_EVERY) < FLAP_FOR;
    }

    /** Reading distance for a notice, hearing distance for a bell. */
    static final double READ = 6, HEAR = 16;
    /** Ticks between a bell's patterns, while someone is about; between strikes. */
    static final int RING_EVERY = 1200, STRIKE = 8;

    public static void serverTick(Level level, BlockPos pos, BlockState state, ClueBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || be.clue < 0) return;
        if (!(state.getBlock() instanceof ClueBlock b)) return;
        long now = level.getGameTime();
        if (b.bell) {
            be.ring(sl, pos, now);
            return;
        }
        if (b.look == ClueBlock.Look.FLAPS && Math.floorMod(now + pos.asLong() * 31, FLAP_EVERY) == 0
                && sl.getNearestPlayer(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 16, false) != null)
            sl.playSound(null, pos, SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.5f, 1.6f);
        if (now % 20 != (pos.asLong() & 0xF)) return;
        if (b.look == ClueBlock.Look.LAMP) {
            be.lamp(sl, pos, state);
            return;
        }
        Vec3 c = Vec3.atCenterOf(pos);
        if (b.look == ClueBlock.Look.STONE) c = c.add(Vec3.atLowerCornerOf(state.getValue(ClueBlock.FACING).getNormal()).scale(0.5));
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

    /** A lamp lights at its hour and goes dark after; lit, whoever looks at its line on the floor has read it. */
    void lamp(ServerLevel sl, BlockPos pos, BlockState state) {
        boolean lit = hour < 0 || com.jams.relicforge.core.secret.SealRules.timeOfDay(sl.getDayTime()) == hour;
        if (state.getValue(StencilLampBlock.LIT) != lit) sl.setBlock(pos, state.setValue(StencilLampBlock.LIT, lit), net.minecraft.world.level.block.Block.UPDATE_ALL);
        if (!lit) return;
        Vec3 c = throwAt(pos, state.getValue(ClueBlock.FACING));
        for (ServerPlayer p : sl.players()) {
            if (p.isSpectator() || p.distanceToSqr(c) > READ * READ) continue;
            if (p.getLookAngle().dot(c.subtract(p.getEyePosition()).normalize()) < 0.93) continue;
            witness(p);
        }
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

    void dress(int hour, String[] items) {
        this.hour = hour;
        this.items = items;
        setChanged();
    }

    static net.minecraft.nbt.ListTag strings(String[] a) {
        net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
        for (String x : a) l.add(net.minecraft.nbt.StringTag.valueOf(x));
        return l;
    }

    static String[] strings(CompoundTag tag) {
        net.minecraft.nbt.ListTag l = tag.getList("Items", net.minecraft.nbt.Tag.TAG_STRING);
        String[] out = new String[l.size()];
        for (int i = 0; i < out.length; i++) out[i] = l.getString(i);
        return out;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("Clue", clue);
        tag.putInt("Roll", roll);
        tag.putIntArray("Glyphs", glyphs);
        tag.putLong("NextRing", nextRing);
        tag.putBoolean("Loud", loud);
        tag.putInt("Hour", hour);
        tag.put("Items", strings(items));
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        clue = tag.contains("Clue") ? tag.getInt("Clue") : -1;
        roll = tag.getInt("Roll");
        glyphs = tag.getIntArray("Glyphs");
        nextRing = tag.getLong("NextRing");
        loud = tag.getBoolean("Loud");
        hour = tag.contains("Hour") ? tag.getInt("Hour") : -1;
        items = strings(tag);
        label = tag.contains("Label") ? tag.getInt("Label") : -1;
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag t = new CompoundTag();
        t.putIntArray("Glyphs", glyphs);
        t.putInt("Hour", hour);
        t.put("Items", strings(items));
        // rf667: a house bell has its word stencilled by it, written in the world's script as it is now.
        if (getBlockState().getBlock() instanceof ClueBlock b && b.isBell() && level instanceof net.minecraft.server.level.ServerLevel sl)
            t.putInt("Label", WorldSecrets.web(sl.getServer()).script.glyph(com.jams.relicforge.core.secret.Word.BELL));
        return t;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
