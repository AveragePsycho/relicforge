package snownee.jade.api;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

public interface Accessor<T extends HitResult> {
    Level getLevel();

    Player getPlayer();

    T getHitResult();

    boolean showDetails();

    /** What the server sent for this target (rf557: Relicforge's mob level line). */
    net.minecraft.nbt.CompoundTag getServerData();
}
