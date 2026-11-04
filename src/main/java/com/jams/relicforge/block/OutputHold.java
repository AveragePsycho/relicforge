package com.jams.relicforge.block;

import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.core.juice.JuiceRules;
import com.jams.relicforge.rune.WorksAllies;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Who started the work in a forge's or lab's output slot. For a minute after the start only they, their Crew-mates and
 * their team may lift it out, so a passer-by on a shared server can't walk off with someone else's workpiece. Anyone
 * else gets the refusal thunk and nothing in hand.
 */
public final class OutputHold {
    /** How long the starter keeps the output to themselves, in ticks. */
    public static final long HOLD_TICKS = 1200;

    @Nullable private UUID owner;
    private long until;
    private long thunked;

    public void start(ServerPlayer player) {
        owner = player.getUUID();
        until = player.level().getGameTime() + HOLD_TICKS;
    }

    public void clear() {
        owner = null;
    }

    /** Whether {@code player} may take the output now; refuses (thunk, no chat) when not. Clients always may. */
    public boolean mayTake(Player player) {
        if (!(player instanceof ServerPlayer sp) || owner == null) return true;
        if (sp.level().getGameTime() >= until || WorksAllies.admits(sp.server, owner, sp)) return true;
        long now = sp.level().getGameTime();
        if (now - thunked >= 10) Juice.refused(sp, -1, JuiceRules.Refusal.OTHER);
        thunked = now;
        return false;
    }

    public void save(CompoundTag tag) {
        if (owner == null) return;
        tag.putUUID("OutputOwner", owner);
        tag.putLong("OutputUntil", until);
    }

    public void load(CompoundTag tag) {
        owner = tag.hasUUID("OutputOwner") ? tag.getUUID("OutputOwner") : null;
        until = tag.getLong("OutputUntil");
    }
}
