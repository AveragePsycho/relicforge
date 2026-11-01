package com.jams.relicforge.secret;

import com.jams.relicforge.core.secret.Script;
import com.jams.relicforge.core.secret.Signage;
import com.jams.relicforge.core.secret.Word;
import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A House Sign's content (rf667): its kind, the words it writes in the House Script, and what it pairs them with (a
 * printed number or name, an arrow, a pictogram). It keeps words; the glyphs go to clients written from the world's
 * script as it is when sent (a season turn rewrites them).
 */
public class HouseSignBlockEntity extends BlockEntity {
    public Signage.Kind kind = Signage.Kind.WORD;
    /** Word ordinals. */
    public int[] words = new int[0];
    /** The printed text (a number, a level's name), or "". */
    public String text = "";
    /** ARROW: 0 left, 1 right, 2 up, 3 down (as the viewer sees it). PLACARD: the verb's ordinal. */
    public int arg;
    /** PLACARD: crossed out. */
    public boolean crossed;
    /** Client: the glyphs to draw. */
    public int[] glyphs = new int[0];

    public HouseSignBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HOUSE_SIGN.get(), pos, state);
    }

    public HouseSignBlockEntity set(Signage.Kind kind, Word[] words, String text, int arg, boolean crossed) {
        this.kind = kind;
        this.words = new int[words.length];
        for (int i = 0; i < words.length; i++) this.words[i] = words[i].ordinal();
        this.text = text == null ? "" : text;
        this.arg = arg;
        this.crossed = crossed;
        setChanged();
        return this;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("Kind", kind.name());
        tag.putIntArray("Words", words);
        tag.putString("Text", text);
        tag.putInt("Arg", arg);
        tag.putBoolean("Crossed", crossed);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        try {
            kind = Signage.Kind.valueOf(tag.getString("Kind"));
        } catch (IllegalArgumentException e) {
            kind = Signage.Kind.WORD;
        }
        words = tag.getIntArray("Words");
        text = tag.getString("Text");
        arg = tag.getInt("Arg");
        crossed = tag.getBoolean("Crossed");
        if (tag.contains("Glyphs")) glyphs = tag.getIntArray("Glyphs");
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = saveWithoutMetadata();
        tag.remove("Words");   // the client gets glyphs, never the words they stand for
        if (level instanceof ServerLevel sl) {
            Script script = WorldSecrets.web(sl.getServer()).script;
            int[] g = new int[words.length];
            for (int i = 0; i < words.length; i++)   // a word, or (the Sampler's lines) a bare glyph past FactKind.RAW
                g[i] = com.jams.relicforge.core.secret.FactKind.raw(words[i]) ? words[i] - com.jams.relicforge.core.secret.FactKind.RAW
                        : script.glyph(Word.values()[Math.floorMod(words[i], Word.values().length)]);
            tag.putIntArray("Glyphs", g);
        }
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
