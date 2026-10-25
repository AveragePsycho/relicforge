package com.jams.relicforge.research;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.artifact.ArtifactLoadout;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.research.Conduct;
import com.jams.relicforge.core.research.Title;
import com.jams.relicforge.core.research.TitleProfile;
import com.jams.relicforge.core.research.TitleTheme;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Research (rf398): worn titles as artifact pieces ("title0".."title2") in the wearer's {@link ArtifactLoadout}, so their
 * boons and quirks run like any piece's. A title whose conduct isn't kept goes in without its boon (the loadout is worked out again every second,
 * so a conduct kept or broken shows within one). Server side from the
 * player's dossier; client side (the local player's tooltips and numbers) from what the server last sent.
 */
public final class TitleLoadout {
    private TitleLoadout() {}

    public static List<ArtifactLoadout.Piece> pieces(Player p) {
        List<Title> worn = p instanceof ServerPlayer sp ? Research.wearing(sp)
                : p.level().isClientSide ? net.minecraftforge.fml.DistExecutor.<List<Title>>unsafeCallWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                        () -> () -> com.jams.relicforge.client.research.ClientResearch.worn(p)) : List.of();
        if (worn.isEmpty()) return List.of();
        Conduct.State state = state(p);
        List<ArtifactLoadout.Piece> out = new ArrayList<>();
        for (int i = 0; i < worn.size(); i++) {
            Title t = worn.get(i);
            TitleTheme theme = RelicContent.titles().get(t.theme());
            ArtifactProfile profile = TitleProfile.of(t, theme, awake(theme, state));
            if (profile != null) out.add(new ArtifactLoadout.Piece(profile, "title" + i));
        }
        return out;
    }

    /** Whether a theme's boon is awake for someone in this state (always, for a theme with no conduct). */
    public static boolean awake(TitleTheme theme, Conduct.State state) {
        if (theme == null || theme.conduct().isEmpty()) return true;
        Conduct c = Conduct.byId(theme.conduct());
        return c == null || c.kept(state);
    }

    public static Conduct.State state(Player p) {
        return new Conduct.State(ResearchEvents.armourPieces(p), p.getMainHandItem().isEmpty(), ResearchEvents.relicsSlotted(p),
                p.getHealth() / Math.max(1, p.getMaxHealth()));
    }
}
