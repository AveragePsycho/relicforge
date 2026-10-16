package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.rune.Program;

import java.util.List;

/**
 * What part of a works a carved face is (Runeworks): a module's keystone, a port (Intake or Outflow), a
 * groove (Channel, Conduit or Trough), or none (an ordinary array). An array is a works face when its action is one
 * of the works runes; the compiler (core.rune.ArrayCompiler) keeps that rune alone among its actions. Works
 * faces need no trigger and no charge of their own: any trigger they carry only gates them.
 */
public final class Works {
    private Works() {}

    public enum Role {
        /** The keystone of a module ({@link ModuleKind}). */
        MODULE,
        /** Takes items in, into the module or container it's carved on. */
        INTAKE,
        /** Sends out what's in the module or container it's carved on: into the container in front, or along channels. */
        OUTFLOW,
        /** An item groove. */
        CHANNEL,
        /** A Mana groove. */
        CONDUIT,
        /** A fluid groove. */
        TROUGH,
        /** Pulls dropped items in from the world round it (rf354): into the module or container it's carved on, else along channels. */
        GATHER;

        /** Takes the Who runes a port does (Filter, Appraise, Cull): every port, a Gather among them. */
        public boolean sorts() {
            return port();
        }

        public boolean port() {
            return this == INTAKE || this == OUTFLOW || this == GATHER;
        }

        public boolean groove() {
            return this == CHANNEL || this == CONDUIT || this == TROUGH;
        }

        /** As a byte for clients (0 is none). */
        public byte code() {
            return (byte) (ordinal() + 1);
        }

        public static Role byCode(int code) {
            return code < 1 || code > values().length ? null : values()[code - 1];
        }
    }

    /** The works runes (WHAT types). */
    public static final List<String> PORTS = List.of("intake", "outflow", "gather"), GROOVES = List.of("channel", "conduit", "trough");
    /** The twists a port takes: split (an Outflow's items go round its intakes in turn) and overflow (last resort). */
    public static final List<String> PORT_HOW = List.of("split", "overflow");
    /** Triggers a works face can be gated by (the rest need a creature or a blow). */
    public static final List<String> GATES = List.of("powered", "stocked", "measure", "signal", "pulse", "and", "not");

    /** Modules a carver may have formed at once, by awl rank. */
    public static final int[] MODULES = {4, 8, 12, 16, 24};
    /** Anchors a carver may run at once, by the rank of the awl it was carved with (rf391): none below Rare, 2 at Mythic. */
    public static final int[] ANCHORS = {0, 0, 1, 1, 2};

    /** Anchors an awl of {@code rank} allows, under the server's own cap. */
    public static int anchors(int rank, int serverMax) {
        return Math.max(0, Math.min(serverMax, ANCHORS[Math.max(0, Math.min(ANCHORS.length - 1, rank))]));
    }

    /** Ports a module takes, by its tier (Crude, Tempered, Resonant): a Crude module has one in and one out. */
    public static final int[] PORTS_BY_TIER = {2, 4, 6};

    public static boolean isWorksRune(String whatType) {
        return ModuleKind.byId(whatType) != null || PORTS.contains(whatType) || GROOVES.contains(whatType);
    }

    /** The role of a compiled array, or null for an ordinary one. */
    public static Role role(Program p) {
        if (p == null || p.actions().size() != 1) return null;
        return role(p.actions().get(0).type());
    }

    public static Role role(String whatType) {
        if (ModuleKind.byId(whatType) != null) return Role.MODULE;
        return switch (whatType) {
            case "intake" -> Role.INTAKE;
            case "outflow" -> Role.OUTFLOW;
            case "channel" -> Role.CHANNEL;
            case "conduit" -> Role.CONDUIT;
            case "trough" -> Role.TROUGH;
            case "gather" -> Role.GATHER;
            default -> null;
        };
    }

    /** The module a keystone makes, or null. */
    public static ModuleKind module(Program p) {
        return role(p) == Role.MODULE ? ModuleKind.byId(p.actions().get(0).type()) : null;
    }

    /** Whether a port's items go round its destinations in turn (Split). */
    public static boolean split(Program p) {
        return p.actions().get(0).num("split", 0) > 0;
    }

    /** Whether a port is a last resort (Overflow): an Intake filled only when the rest can't take it. */
    public static boolean overflow(Program p) {
        return p.actions().get(0).num("overflow", 0) > 0;
    }

    /** The Who runes a port takes: Filter (items like those framed), Appraise (gear that hits its mark), Cull (gear that misses it). */
    public static final List<String> PORT_WHO = List.of("filter", "appraise", "cull");

    /** Whether a port passes only gear that hits (Appraise) or misses (Cull) the mark framed on its block. */
    public static boolean appraised(Program p) {
        return p.filters().contains("appraise") || p.filters().contains("cull");
    }

    public static boolean culled(Program p) {
        return p.filters().contains("cull");
    }

    /** Whether a port only passes items matching the item frames on its block (Who Filter). */
    public static boolean filtered(Program p) {
        return p.filters().contains("filter");
    }
}
