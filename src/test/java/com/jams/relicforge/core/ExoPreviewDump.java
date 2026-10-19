package com.jams.relicforge.core;

import com.jams.relicforge.core.exo.ExoMesh;
import com.jams.relicforge.core.exo.ExoModule;
import com.jams.relicforge.core.exo.ExoSlot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Prints the Exosuit's boxes for a few suits as JSON, for tools/exo_preview.py:
 * {@code java -cp <classes> com.jams.relicforge.core.ExoPreviewDump > suits.json}.
 */
public final class ExoPreviewDump {
    private ExoPreviewDump() {}

    private static int[] suit(Object... slotModule) {
        int[] out = new int[ExoSlot.values().length];
        Arrays.fill(out, -1);
        for (int i = 0; i < slotModule.length; i += 2) out[((ExoSlot) slotModule[i]).ordinal()] = ((ExoModule) slotModule[i + 1]).ordinal();
        return out;
    }

    public static void main(String[] args) {
        List<String> suits = new ArrayList<>();
        suits.add(json("Bare frame", suit()));
        suits.add(json("Rare: plates, servos, shield", suit(ExoSlot.CHEST, ExoModule.PLATING, ExoSlot.LEGS, ExoModule.SERVOS,
                ExoSlot.ARMS, ExoModule.SHIELD)));
        suits.add(json("Fabled: beam, blades, thrusters, launcher", suit(ExoSlot.CHEST, ExoModule.BEAM, ExoSlot.LEGS, ExoModule.SERVOS,
                ExoSlot.ARMS, ExoModule.BLADE, ExoSlot.BACK, ExoModule.THRUSTERS, ExoSlot.SHOULDER_R, ExoModule.LAUNCHER)));
        suits.add(json("Mythic: full rig", suit(ExoSlot.CHEST, ExoModule.BEAM, ExoSlot.LEGS, ExoModule.PLATING, ExoSlot.ARMS, ExoModule.PLATING,
                ExoSlot.BACK, ExoModule.THRUSTERS, ExoSlot.SHOULDER_R, ExoModule.LAUNCHER, ExoSlot.SHOULDER_L, ExoModule.DRONE)));
        suits.add(json("Heat sinks and drone", suit(ExoSlot.CHEST, ExoModule.HEAT_SINK, ExoSlot.BACK, ExoModule.HEAT_SINK,
                ExoSlot.ARMS, ExoModule.BLADE, ExoSlot.LEGS, ExoModule.SERVOS, ExoSlot.SHOULDER_R, ExoModule.DRONE,
                ExoSlot.SHOULDER_L, ExoModule.LAUNCHER)));
        StringBuilder colours = new StringBuilder();
        for (ExoModule m : ExoModule.values()) colours.append(colours.length() == 0 ? "" : ",").append(m.colour);
        System.out.println("{\"modules\":[" + colours + "],\"suits\":[" + String.join(",\n", suits) + "]}");
    }

    private static String json(String name, int[] slots) {
        StringBuilder sb = new StringBuilder("{\"name\":\"" + name + "\",\"boxes\":[");
        boolean first = true;
        for (ExoMesh.Box b : ExoMesh.boxes(slots)) {
            if (!first) sb.append(',');
            first = false;
            sb.append(String.format(Locale.ROOT, "[\"%s\",%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,\"%s\",%d]", b.part(), b.x0(), b.y0(), b.z0(),
                    b.x1(), b.y1(), b.z1(), b.tone(), b.module()));
        }
        return sb.append("]}").toString();
    }
}
