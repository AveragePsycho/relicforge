package com.jams.relicforge.network;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;

public final class ModNetwork {
    private ModNetwork() {}

    private static final String PROTOCOL = "154"; // far figure light probe: FarProbePacket; crowd wound continuity: 8 kept blows, merged blows carry DEEP; crowd wounds: HordeWire wounds byte (Broken mask, kept blows with the seed), LOST_HALF; R1 far figures by kind: FarCrowdPacket cells carry the cell stamp; crowd gore R5: HordeEventPacket HIT carries style, family and Broken; R1 far figures on the street: FarCrowdPacket carries the horde epoch and nav band; horde restart: HordePacket carries the horde's epoch; horde W4 proxies and elites: HordePacket without the tint, the bloomed_proxy entity; horde agents fight: HordeEventPacket, HordeWire lost byte; horde benchmark: BenchPacket, BenchPacket.Result; horde melee: HordeStrikePacket; Bloom far crowds: FarCrowdPacket; horde swapping by sight: HordePacket tint, Bloomed horde id; Bloom moves: BloomCloudPacket; Bloom infection: BloomStatePacket; the shared struggle: StrugglePacket, StrugglePressPacket; horde brief B: HordePacket; gore precise aiming: AimLimbPacket; gore cut in two: BisectPacket; gore impact pass: GoreHitPacket; Assemblies step 6: GunInputPacket DRIVE; Assemblies step 4: GunInputPacket, ShotFxPacket; Assemblies step 3: AssemblyViewPacket, AssemblyActionPacket; gore: LimbStatePacket; recipe viewer: ReagentKnownPacket; rf775: WorkshopSurveyPacket; rf766: CastFxPacket; rf750 forging rework: ForgeActionPacket, BenchOpenPacket, Stage CAST and SOUL; audit 2026-11-04: SkyGlyphsPacket carries the House clock offset; Floor Plan: BoardPacket rooms and corridors; final review: SealPanelPacket stamps, Evidence stamp; strange side: QuietFloorPacket; rf675: SealPanelPacket keys; secrets carriers: SkyGlyphsPacket, Facsimile badge data; secrets steps 6-9: SealPanelPacket, SealEntryPacket, SkyBreachPacket, EchoPacket, IncidentGlyphsPacket; Inkstones: MarginOpenPacket carries the stones carried, MarginActionPacket SOCKET; Ascendancies: MarginOpenPacket carries the run's Ascendancy, MarginActionPacket TAKE; seasons: SeasonPacket; New Leaf Margin: MarginOpenPacket, MarginActionPacket, MarginKeysPacket; Pain: JuicePacket PAIN; sundries: SundryKnownPacket, KitUsePacket, CoreContentsPacket carries the Kit; Nether/End step 8: ChoicePromptPacket, ChoiceAnswerPacket; New Leaf: StatsPacket carries pages and Path; polish P10: CompanionPacket; grand writs: GrandLostPacket; cornerstones 42-49: FatePacket; live panels: PanelWatchPacket; cornerstones 32-40: BarrierPacket; Transcendent: RiftPacket, TranscendStarsPacket; rf519: ApotheosisBeamPacket; rf516: StageOpenPacket carries the twist; E3: SkyStrainPacket; mid-game spine: SpinePacket; Crews: CrewSyncPacket, CrewActionPacket, CrewStatusPacket, InspectPacket, CREW_COMBO and CREW_REVIVE cues; rf481: SatchelRevealPacket; doors out of the Backrooms ask first: LeavePromptPacket, LeaveAnswerPacket; the guardians: InsideFxPacket cue id as a varint; the rings rolled from the world seed: InsidePacket carries it; the inside's Lodestone visuals: InsideFxPacket; ring three: InkPacket (struck out, pinned); ring two: InsidePacket carries the ring, spoke lift and clock; inside the Archivist: InsidePacket carries the fever; rf459 Transmutation: TRANSMUTE VFX kind; Looking-Glass: GlassPacket; the Exosuit: ExoPacket; rf444 puppetry: PuppetStringsPacket; inside the Archivist: InsidePacket; rf442: JuicePacket; the Return reworked: the Fingers in ReturnPacket, AscendPacket USE, motes and shoulder seats; Archivist Act 3 lined up with the sky: ReturnPacket carries the arm and freed arms; Archivist Act 3: ReturnPacket, AscendPacket; Archivist Act 2: BeyondPacket; the Archivist finale's writing: WritingOpenPacket, WritingSubmitPacket; Archivist Act 1: FightPacket; rf418: ArchivistPacket; emblems step 3: AttunementOpenPacket, AttunementResultPacket; rf398: ResearchPacket; the Sub-space Pocket: OpenPocketPacket, PocketContentsPacket, PocketActionPacket, PickerOpenPacket, PickerConfirmPacket, PocketToastPacket; emblems: CoreStatePacket per seat, SelectSlotPacket seat + whole; rf386: WaymarkPacket carries home; rf355: WorksFxPacket target and count; runeworks step 5: WorksOverlayPacket; runeworks step 3: WorksFluidPacket; runeworks: TransitPacket, WorksFxPacket, works roles in InscriptionSyncPacket; rf315: BossTellPacket; rf314: BlightStrikePacket second point, RING and LINE kinds; annex step 5: AnnexPacket carries the key risks; rf276: AnnexPacket carries the Purge and Collapse; rf270: InvokeSigilPacket; annex step 3: AnnexPacket; rf258: PressStatePacket, STATUS and HEX stack rows, longer stack names; rf252: FormDevicePacket; rf238: ResourcesPacket; rf228: LedgerOpenPacket, LedgerActionPacket, LedgerHudPacket; rf226: RevivePacket; rf225: RevealPacket, ScryPacket, ImagesPacket; rf223: GuisePacket; rf219: BlightWritingPacket; rf217: BlightHushPacket; blight part 3 step 5: BLUEPRINT and HELIX strike kinds; blight part 3 step 2: the Hegemon entity; blight part 2 step 2: BlightStrikePacket size, BlightFormPacket warden; rf191: inscription runes, practice runs; blight step 5: BlightFormPacket (amalgams, Hive Lords); blight attacks: BlightStrikePacket; blight step 3: BlightAlertPacket; blight step 1: BlightPacket; rf149: armour and flesh awling (BodyRunePacket); rf135: RideJumpPacket says when jump comes up; rf128: twin VFX; rf127: undoing, behemoth, possession, siege, slip VFX and RideJumpPacket; rf126: blight, second sky, doppelganger, familiar VFX and the doppelganger entity; rf125: unbound, pantheon, singularity, fault line, tide, perfect parry VFX; rf124: unleash, calamity and set-piece VFX, usurp; rf123: martial arts (ArtPacket, ART_* VFX kinds); rf122: metamorph shapes; rf119: brand and vow rows on the stack display; rf113: alchemy lab stages; rf90: carved faces; rf91: domain VFX kinds; rf92: arrays firing (ArrayFxPacket); rf94: turrets; rf96: verdant VFX kinds; rf97: chains, telekinesis, null zones, duels; rf98: flight; rf99: kinesis VFX kinds; rf100: flares, vanish; rf101: survey; rf102: machine arrays; rf105: grapple chain length from the client; rf107: waymark thread; rf109: survey pin colours; rf112: world shaper

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            RelicForge.id("main"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    public static void register() {
        int id = 0;
        CHANNEL.messageBuilder(SelectSlotPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SelectSlotPacket::encode).decoder(SelectSlotPacket::decode)
                .consumerMainThread(SelectSlotPacket::handle).add();
        CHANNEL.messageBuilder(CastPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(CastPacket::encode).decoder(CastPacket::decode)
                .consumerMainThread(CastPacket::handle).add();
        CHANNEL.messageBuilder(UnequipPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(UnequipPacket::encode).decoder(UnequipPacket::decode)
                .consumerMainThread(UnequipPacket::handle).add();
        CHANNEL.messageBuilder(CoreContentsPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(CoreContentsPacket::encode).decoder(CoreContentsPacket::decode)
                .consumerMainThread(CoreContentsPacket::handle).add();
        CHANNEL.messageBuilder(CoreStatePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(CoreStatePacket::encode).decoder(CoreStatePacket::decode)
                .consumerMainThread(CoreStatePacket::handle).add();
        CHANNEL.messageBuilder(VfxPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(VfxPacket::encode).decoder(VfxPacket::decode)
                .consumerMainThread(VfxPacket::handle).add();
        CHANNEL.messageBuilder(InfusionPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(InfusionPacket::encode).decoder(InfusionPacket::decode)
                .consumerMainThread(InfusionPacket::handle).add();
        CHANNEL.messageBuilder(OpenCorePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(OpenCorePacket::encode).decoder(OpenCorePacket::decode)
                .consumerMainThread(OpenCorePacket::handle).add();
        CHANNEL.messageBuilder(AxisSyncPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(AxisSyncPacket::encode).decoder(AxisSyncPacket::decode)
                .consumerNetworkThread(AxisSyncPacket::handle).add();
        CHANNEL.messageBuilder(BearerPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BearerPacket::encode).decoder(BearerPacket::decode)
                .consumerMainThread(BearerPacket::handle).add();
        CHANNEL.messageBuilder(BoonPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(BoonPacket::encode).decoder(BoonPacket::decode)
                .consumerMainThread(BoonPacket::handle).add();
        CHANNEL.messageBuilder(MutePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(MutePacket::encode).decoder(MutePacket::decode)
                .consumerMainThread(MutePacket::handle).add();
        CHANNEL.messageBuilder(StatsPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StatsPacket::encode).decoder(StatsPacket::decode)
                .consumerMainThread(StatsPacket::handle).add();
        CHANNEL.messageBuilder(SpendPointPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SpendPointPacket::encode).decoder(SpendPointPacket::decode)
                .consumerMainThread(SpendPointPacket::handle).add();
        // The forge workshop (protocol 9).
        CHANNEL.messageBuilder(StageOpenPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StageOpenPacket::encode).decoder(StageOpenPacket::decode)
                .consumerMainThread(StageOpenPacket::handle).add();
        CHANNEL.messageBuilder(StageResultPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(StageResultPacket::encode).decoder(StageResultPacket::decode)
                .consumerMainThread(StageResultPacket::handle).add();
        CHANNEL.messageBuilder(AttunementOpenPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(AttunementOpenPacket::encode).decoder(AttunementOpenPacket::decode)
                .consumerMainThread(AttunementOpenPacket::handle).add();
        CHANNEL.messageBuilder(AttunementResultPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(AttunementResultPacket::encode).decoder(AttunementResultPacket::decode)
                .consumerMainThread(AttunementResultPacket::handle).add();
        CHANNEL.messageBuilder(LabOpenPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(LabOpenPacket::encode).decoder(LabOpenPacket::decode)
                .consumerMainThread(LabOpenPacket::handle).add();
        CHANNEL.messageBuilder(LabResultPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(LabResultPacket::encode).decoder(LabResultPacket::decode)
                .consumerMainThread(LabResultPacket::handle).add();
        CHANNEL.messageBuilder(ForgeFxPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ForgeFxPacket::encode).decoder(ForgeFxPacket::decode)
                .consumerMainThread(ForgeFxPacket::handle).add();
        // Relic panels (rf83, protocol 15; took the place of the ossuary's own packet).
        CHANNEL.messageBuilder(PanelActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(PanelActionPacket::encode).decoder(PanelActionPacket::decode)
                .consumerMainThread(PanelActionPacket::handle).add();
        // The stack display (rf71, protocol 14).
        CHANNEL.messageBuilder(StackSyncPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StackSyncPacket::encode).decoder(StackSyncPacket::decode)
                .consumerMainThread(StackSyncPacket::handle).add();
        CHANNEL.messageBuilder(OpenPanelPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(OpenPanelPacket::encode).decoder(OpenPanelPacket::decode)
                .consumerMainThread(OpenPanelPacket::handle).add();
        CHANNEL.messageBuilder(PanelPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PanelPacket::encode).decoder(PanelPacket::decode)
                .consumerMainThread(PanelPacket::handle).add();
        // Support powers: barrier shells and buff tablets (rf86, protocol 16).
        CHANNEL.messageBuilder(SupportPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SupportPacket::encode).decoder(SupportPacket::decode)
                .consumerMainThread(SupportPacket::handle).add();
        // Intangible forms (rf87, protocol 17).
        CHANNEL.messageBuilder(FormPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(FormPacket::encode).decoder(FormPacket::decode)
                .consumerMainThread(FormPacket::handle).add();
        CHANNEL.messageBuilder(FormFxPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(FormFxPacket::encode).decoder(FormFxPacket::decode)
                .consumerMainThread(FormFxPacket::handle).add();
        // Shrink and Grow (rf88).
        CHANNEL.messageBuilder(ScalePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ScalePacket::encode).decoder(ScalePacket::decode)
                .consumerMainThread(ScalePacket::handle).add();
        // Carved faces (rf90, protocol 19).
        CHANNEL.messageBuilder(InscriptionSyncPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(InscriptionSyncPacket::encode).decoder(InscriptionSyncPacket::decode)
                .consumerMainThread(InscriptionSyncPacket::handle).add();
        // Arrays firing (rf92, protocol 21).
        CHANNEL.messageBuilder(ArrayFxPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ArrayFxPacket::encode).decoder(ArrayFxPacket::decode)
                .consumerMainThread(ArrayFxPacket::handle).add();
        // Turrets (rf94, protocol 22).
        CHANNEL.messageBuilder(TurretPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(TurretPacket::encode).decoder(TurretPacket::decode)
                .consumerMainThread(TurretPacket::handle).add();
        // Chains and telekinesis (rf97, protocol 23).
        CHANNEL.messageBuilder(ChainPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ChainPacket::encode).decoder(ChainPacket::decode)
                .consumerMainThread(ChainPacket::handle).add();
        CHANNEL.messageBuilder(ChainWrenchPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ChainWrenchPacket::encode).decoder(ChainWrenchPacket::decode)
                .consumerMainThread(ChainWrenchPacket::handle).add();
        CHANNEL.messageBuilder(TelekinesisPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(TelekinesisPacket::encode).decoder(TelekinesisPacket::decode)
                .consumerMainThread(TelekinesisPacket::handle).add();
        // True Flight (rf98, protocol 25; BoonPacket also gained FLIGHT_START, FLIGHT_STOP and BEAT).
        CHANNEL.messageBuilder(FlightPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(FlightPacket::encode).decoder(FlightPacket::decode)
                .consumerMainThread(FlightPacket::handle).add();
        // Light (rf100, protocol 27).
        CHANNEL.messageBuilder(FlarePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(FlarePacket::encode).decoder(FlarePacket::decode)
                .consumerMainThread(FlarePacket::handle).add();
        // Invisibility (rf100).
        CHANNEL.messageBuilder(VanishPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(VanishPacket::encode).decoder(VanishPacket::decode)
                .consumerMainThread(VanishPacket::handle).add();
        // Navigation (rf101, protocol 28).
        CHANNEL.messageBuilder(SurveyPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SurveyPacket::encode).decoder(SurveyPacket::decode)
                .consumerMainThread(SurveyPacket::handle).add();
        CHANNEL.messageBuilder(WaymarkPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(WaymarkPacket::encode).decoder(WaymarkPacket::decode)
                .consumerMainThread(WaymarkPacket::handle).add();
        // The waymark's thread (rf107, protocol 31).
        CHANNEL.messageBuilder(ClewPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClewPacket::encode).decoder(ClewPacket::decode)
                .consumerMainThread(ClewPacket::handle).add();
        // Machine arrays (rf102, protocol 29).
        CHANNEL.messageBuilder(MachineFxPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(MachineFxPacket::encode).decoder(MachineFxPacket::decode)
                .consumerMainThread(MachineFxPacket::handle).add();
        // Metamorph (rf122, protocol 36).
        CHANNEL.messageBuilder(ShapePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ShapePacket::encode).decoder(ShapePacket::decode)
                .consumerMainThread(ShapePacket::handle).add();
        CHANNEL.messageBuilder(ShapeFxPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ShapeFxPacket::encode).decoder(ShapeFxPacket::decode)
                .consumerMainThread(ShapeFxPacket::handle).add();
        CHANNEL.messageBuilder(ShapeSelectPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ShapeSelectPacket::encode).decoder(ShapeSelectPacket::decode)
                .consumerMainThread(ShapeSelectPacket::handle).add();
        // Martial arts (the martial set, rf123, protocol 37): poses and weapon trails.
        CHANNEL.messageBuilder(ArtPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ArtPacket::encode).decoder(ArtPacket::decode)
                .consumerMainThread(ArtPacket::handle).add();
        // Calamities (rf124, protocol 38).
        CHANNEL.messageBuilder(UnleashPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(UnleashPacket::encode).decoder(UnleashPacket::decode)
                .consumerMainThread(UnleashPacket::handle).add();
        // Riding what you possess, or a Behemoth (rf127, protocol 41).
        CHANNEL.messageBuilder(RideJumpPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(RideJumpPacket::encode).decoder(RideJumpPacket::decode)
                .consumerMainThread(RideJumpPacket::handle).add();
        // Armour and flesh awling: scars in flesh, and body arrays firing.
        CHANNEL.messageBuilder(BodyRunePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BodyRunePacket::encode).decoder(BodyRunePacket::decode)
                .consumerMainThread(BodyRunePacket::handle).add();
        // The Blight (step 1, protocol 45): a creature's blight, for its look.
        CHANNEL.messageBuilder(BlightPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BlightPacket::encode).decoder(BlightPacket::decode)
                .consumerMainThread(BlightPacket::handle).add();
        CHANNEL.messageBuilder(BlightHushPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BlightHushPacket::encode).decoder(BlightHushPacket::decode)
                .consumerMainThread(BlightHushPacket::handle).add();
        CHANNEL.messageBuilder(BlightWritingPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BlightWritingPacket::encode).decoder(BlightWritingPacket::decode)
                .consumerMainThread(BlightWritingPacket::handle).add();
        CHANNEL.messageBuilder(BlightAlertPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BlightAlertPacket::encode).decoder(BlightAlertPacket::decode)
                .consumerMainThread(BlightAlertPacket::handle).add();
        CHANNEL.messageBuilder(BlightStrikePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BlightStrikePacket::encode).decoder(BlightStrikePacket::decode)
                .consumerMainThread(BlightStrikePacket::handle).add();
        CHANNEL.messageBuilder(BlightFormPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BlightFormPacket::encode).decoder(BlightFormPacket::decode)
                .consumerMainThread(BlightFormPacket::handle).add();
        // Shapes (rf223).
        CHANNEL.messageBuilder(GuisePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(GuisePacket::encode).decoder(GuisePacket::decode)
                .consumerMainThread(GuisePacket::handle).add();
        // Senses and illusions (rf225).
        CHANNEL.messageBuilder(RevealPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(RevealPacket::encode).decoder(RevealPacket::decode)
                .consumerMainThread(RevealPacket::handle).add();
        CHANNEL.messageBuilder(ScryPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ScryPacket::encode).decoder(ScryPacket::decode)
                .consumerMainThread(ScryPacket::handle).add();
        CHANNEL.messageBuilder(ImagesPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ImagesPacket::encode).decoder(ImagesPacket::decode)
                .consumerMainThread(ImagesPacket::handle).add();
        // Revival (rf226).
        CHANNEL.messageBuilder(RevivePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(RevivePacket::encode).decoder(RevivePacket::decode)
                .consumerMainThread(RevivePacket::handle).add();
        CHANNEL.messageBuilder(LedgerOpenPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(LedgerOpenPacket::encode).decoder(LedgerOpenPacket::decode)
                .consumerMainThread(LedgerOpenPacket::handle).add();
        CHANNEL.messageBuilder(LedgerHudPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(LedgerHudPacket::encode).decoder(LedgerHudPacket::decode)
                .consumerMainThread(LedgerHudPacket::handle).add();
        CHANNEL.messageBuilder(LedgerActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(LedgerActionPacket::encode).decoder(LedgerActionPacket::decode)
                .consumerMainThread(LedgerActionPacket::handle).add();
        CHANNEL.messageBuilder(ResourcesPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ResourcesPacket::encode).decoder(ResourcesPacket::decode)
                .consumerMainThread(ResourcesPacket::handle).add();
        // rf252: traps written as data, drawn as their own models on the ground.
        CHANNEL.messageBuilder(FormDevicePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(FormDevicePacket::encode).decoder(FormDevicePacket::decode)
                .consumerMainThread(FormDevicePacket::handle).add();
        // rf258: where the player's presses stand, for the core HUD.
        CHANNEL.messageBuilder(PressStatePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PressStatePacket::encode).decoder(PressStatePacket::decode)
                .consumerMainThread(PressStatePacket::handle).add();
        // The Annex, step 3: the region's Attention for the HUD ring.
        CHANNEL.messageBuilder(AnnexPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(AnnexPacket::encode).decoder(AnnexPacket::decode)
                .consumerMainThread(AnnexPacket::handle).add();
        // rf276: the Cataclysm reaching out of the Collapse's fog.
        CHANNEL.messageBuilder(AnnexReachPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(AnnexReachPacket::encode).decoder(AnnexReachPacket::decode)
                .consumerMainThread(AnnexReachPacket::handle).add();
        // rf270: the Invoke Sigil key.
        CHANNEL.messageBuilder(InvokeSigilPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(InvokeSigilPacket::encode).decoder(InvokeSigilPacket::decode)
                .consumerMainThread(InvokeSigilPacket::handle).add();
        // polish package 11: Department Head tells drawn on the client
        CHANNEL.messageBuilder(BossTellPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BossTellPacket::encode).decoder(BossTellPacket::decode)
                .consumerMainThread(BossTellPacket::handle).add();
        // rf333: the dome's wall, for the sky to paint where it stands
        CHANNEL.messageBuilder(DomePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(DomePacket::encode).decoder(DomePacket::decode)
                .consumerMainThread(DomePacket::handle).add();
        // Runeworks (protocol 68): items sliding along channels, modules at work.
        CHANNEL.messageBuilder(TransitPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(TransitPacket::encode).decoder(TransitPacket::decode)
                .consumerMainThread(TransitPacket::handle).add();
        CHANNEL.messageBuilder(WorksFxPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(WorksFxPacket::encode).decoder(WorksFxPacket::decode)
                .consumerMainThread(WorksFxPacket::handle).add();
        CHANNEL.messageBuilder(WorksOverlayPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(WorksOverlayPacket::encode).decoder(WorksOverlayPacket::decode)
                .consumerMainThread(WorksOverlayPacket::handle).add();
        CHANNEL.messageBuilder(WorksFluidPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(WorksFluidPacket::encode).decoder(WorksFluidPacket::decode)
                .consumerMainThread(WorksFluidPacket::handle).add();
        // The Sub-space Pocket (protocol 73).
        CHANNEL.messageBuilder(OpenPocketPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(OpenPocketPacket::encode).decoder(OpenPocketPacket::decode)
                .consumerMainThread(OpenPocketPacket::handle).add();
        CHANNEL.messageBuilder(PocketContentsPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PocketContentsPacket::encode).decoder(PocketContentsPacket::decode)
                .consumerMainThread(PocketContentsPacket::handle).add();
        CHANNEL.messageBuilder(PocketActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(PocketActionPacket::encode).decoder(PocketActionPacket::decode)
                .consumerMainThread(PocketActionPacket::handle).add();
        CHANNEL.messageBuilder(PickerOpenPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PickerOpenPacket::encode).decoder(PickerOpenPacket::decode)
                .consumerMainThread(PickerOpenPacket::handle).add();
        CHANNEL.messageBuilder(PickerConfirmPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(PickerConfirmPacket::encode).decoder(PickerConfirmPacket::decode)
                .consumerMainThread(PickerConfirmPacket::handle).add();
        CHANNEL.messageBuilder(PocketToastPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PocketToastPacket::encode).decoder(PocketToastPacket::decode)
                .consumerMainThread(PocketToastPacket::handle).add();
        // Research (rf398).
        CHANNEL.messageBuilder(ResearchPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ResearchPacket::encode).decoder(ResearchPacket::decode)
                .consumerMainThread(ResearchPacket::handle).add();
        // The Archivist finale (rf418).
        CHANNEL.messageBuilder(ArchivistPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ArchivistPacket::encode).decoder(ArchivistPacket::decode)
                .consumerMainThread(ArchivistPacket::handle).add();
        CHANNEL.messageBuilder(com.jams.relicforge.archivist.fight.FightPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.jams.relicforge.archivist.fight.FightPacket::encode).decoder(com.jams.relicforge.archivist.fight.FightPacket::decode)
                .consumerMainThread(com.jams.relicforge.archivist.fight.FightPacket::handle).add();
        // The Archivist finale's rewards: writing a relic with Original Ink, an artifact with Vellum.
        CHANNEL.messageBuilder(com.jams.relicforge.archivist.writing.WritingOpenPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.jams.relicforge.archivist.writing.WritingOpenPacket::encode).decoder(com.jams.relicforge.archivist.writing.WritingOpenPacket::decode)
                .consumerMainThread(com.jams.relicforge.archivist.writing.WritingOpenPacket::handle).add();
        CHANNEL.messageBuilder(com.jams.relicforge.archivist.writing.WritingSubmitPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(com.jams.relicforge.archivist.writing.WritingSubmitPacket::encode).decoder(com.jams.relicforge.archivist.writing.WritingSubmitPacket::decode)
                .consumerMainThread(com.jams.relicforge.archivist.writing.WritingSubmitPacket::handle).add();
        // The dark between (Archivist Act 2).
        CHANNEL.messageBuilder(com.jams.relicforge.archivist.beyond.BeyondPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.jams.relicforge.archivist.beyond.BeyondPacket::encode).decoder(com.jams.relicforge.archivist.beyond.BeyondPacket::decode)
                .consumerMainThread(com.jams.relicforge.archivist.beyond.BeyondPacket::handle).add();
        // The set pieces and Ascension (Archivist Act 3).
        CHANNEL.messageBuilder(com.jams.relicforge.archivist.setpieces.ReturnPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.jams.relicforge.archivist.setpieces.ReturnPacket::encode).decoder(com.jams.relicforge.archivist.setpieces.ReturnPacket::decode)
                .consumerMainThread(com.jams.relicforge.archivist.setpieces.ReturnPacket::handle).add();
        CHANNEL.messageBuilder(com.jams.relicforge.archivist.setpieces.AscendPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(com.jams.relicforge.archivist.setpieces.AscendPacket::encode).decoder(com.jams.relicforge.archivist.setpieces.AscendPacket::decode)
                .consumerMainThread(com.jams.relicforge.archivist.setpieces.AscendPacket::handle).add();
        // rf442, the juice pass: feedback for one player (hit confirms, refusals, charge, banners, pickups).
        CHANNEL.messageBuilder(JuicePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(JuicePacket::encode).decoder(JuicePacket::decode)
                .consumerMainThread(JuicePacket::handle).add();
        // Inside the Archivist: ring one.
        CHANNEL.messageBuilder(com.jams.relicforge.archivist.inside.InsidePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.jams.relicforge.archivist.inside.InsidePacket::encode).decoder(com.jams.relicforge.archivist.inside.InsidePacket::decode)
                .consumerMainThread(com.jams.relicforge.archivist.inside.InsidePacket::handle).add();
        // Cornerstone puppetry: the strings from a puppeteer's fingers to their puppets.
        CHANNEL.messageBuilder(PuppetStringsPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PuppetStringsPacket::encode).decoder(PuppetStringsPacket::decode)
                .consumerMainThread(PuppetStringsPacket::handle).add();
        // The Exosuit (a cornerstone rite): who wears one and what's fitted, for everyone near.
        CHANNEL.messageBuilder(com.jams.relicforge.exo.ExoPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.jams.relicforge.exo.ExoPacket::encode).decoder(com.jams.relicforge.exo.ExoPacket::decode)
                .consumerMainThread(com.jams.relicforge.exo.ExoPacket::handle).add();
        // The Looking-Glass cornerstone: who's in the glass, and who's half in it.
        CHANNEL.messageBuilder(com.jams.relicforge.glass.GlassPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.jams.relicforge.glass.GlassPacket::encode).decoder(com.jams.relicforge.glass.GlassPacket::decode)
                .consumerMainThread(com.jams.relicforge.glass.GlassPacket::handle).add();
        // Inside the Archivist, ring three: a Redactor's strike-out and a Quill's pin on one player.
        CHANNEL.messageBuilder(com.jams.relicforge.archivist.inside.cells.InkPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.jams.relicforge.archivist.inside.cells.InkPacket::encode).decoder(com.jams.relicforge.archivist.inside.cells.InkPacket::decode)
                .consumerMainThread(com.jams.relicforge.archivist.inside.cells.InkPacket::handle).add();
        // Inside the Archivist: a visual cue, drawn with Lodestone (archivist.inside.InsideCues).
        CHANNEL.messageBuilder(com.jams.relicforge.archivist.inside.InsideFxPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.jams.relicforge.archivist.inside.InsideFxPacket::encode).decoder(com.jams.relicforge.archivist.inside.InsideFxPacket::decode)
                .consumerMainThread(com.jams.relicforge.archivist.inside.InsideFxPacket::handle).add();
        // rf473: the Backrooms' Overtime shift, for the hum, the fog and the rest.
        CHANNEL.messageBuilder(OvertimePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(OvertimePacket::encode).decoder(OvertimePacket::decode)
                .consumerMainThread(OvertimePacket::handle).add();
        // Doors out of the Backrooms ask Leave / Stay; the way out runs only on Leave.
        CHANNEL.messageBuilder(LeavePromptPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(LeavePromptPacket::encode).decoder(LeavePromptPacket::decode)
                .consumerMainThread(LeavePromptPacket::handle).add();
        CHANNEL.messageBuilder(LeaveAnswerPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(LeaveAnswerPacket::encode).decoder(LeaveAnswerPacket::decode)
                .consumerMainThread(LeaveAnswerPacket::handle).add();
        // rf481: a Research Satchel's contents dealt out as cards.
        CHANNEL.messageBuilder(SatchelRevealPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SatchelRevealPacket::encode).decoder(SatchelRevealPacket::decode)
                .consumerMainThread(SatchelRevealPacket::handle).add();
        // rf486: a forging stage's minigame closed without a result (leaving counts).
        CHANNEL.messageBuilder(StageLeavePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(StageLeavePacket::encode).decoder(StageLeavePacket::decode)
                .consumerMainThread(StageLeavePacket::handle).add();
        // rf750 (forging rework): the Casting Table's load and the Pattern Bench.
        CHANNEL.messageBuilder(ForgeActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ForgeActionPacket::encode).decoder(ForgeActionPacket::decode)
                .consumerMainThread(ForgeActionPacket::handle).add();
        CHANNEL.messageBuilder(BenchOpenPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BenchOpenPacket::encode).decoder(BenchOpenPacket::decode)
                .consumerMainThread(BenchOpenPacket::handle).add();
        CHANNEL.messageBuilder(AssemblyViewPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(AssemblyViewPacket::encode).decoder(AssemblyViewPacket::decode)
                .consumerMainThread(AssemblyViewPacket::handle).add();
        CHANNEL.messageBuilder(AssemblyActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(AssemblyActionPacket::encode).decoder(AssemblyActionPacket::decode)
                .consumerMainThread(AssemblyActionPacket::handle).add();
        // rf487: an alchemy lab stage's game closed without a result (leaving counts there too).
        CHANNEL.messageBuilder(LabLeavePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(LabLeavePacket::encode).decoder(LabLeavePacket::decode)
                .consumerMainThread(LabLeavePacket::handle).add();
        // rf494: the Mute key over a stack in a menu.
        CHANNEL.messageBuilder(QuietPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(QuietPacket::encode).decoder(QuietPacket::decode)
                .consumerMainThread(QuietPacket::handle).add();
        // rf490: the named alloys a player has made, for their Smith's Guide.
        CHANNEL.messageBuilder(AlloyBookPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(AlloyBookPacket::encode).decoder(AlloyBookPacket::decode)
                .consumerMainThread(AlloyBookPacket::handle).add();
        // Backrooms PvP: who on your level is in their arrival grace, and who is Noticed.
        CHANNEL.messageBuilder(PvpLookPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PvpLookPacket::encode).decoder(PvpLookPacket::decode)
                .consumerMainThread(PvpLookPacket::handle).add();
        // Crews (the party system).
        CHANNEL.messageBuilder(CrewSyncPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(CrewSyncPacket::encode).decoder(CrewSyncPacket::decode)
                .consumerMainThread(CrewSyncPacket::handle).add();
        CHANNEL.messageBuilder(CrewActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(CrewActionPacket::encode).decoder(CrewActionPacket::decode)
                .consumerMainThread(CrewActionPacket::handle).add();
        CHANNEL.messageBuilder(CrewStatusPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(CrewStatusPacket::encode).decoder(CrewStatusPacket::decode)
                .consumerMainThread(CrewStatusPacket::handle).add();
        CHANNEL.messageBuilder(InspectPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(InspectPacket::encode).decoder(InspectPacket::decode)
                .consumerMainThread(InspectPacket::handle).add();
        CHANNEL.messageBuilder(SpinePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SpinePacket::encode).decoder(SpinePacket::decode)
                .consumerMainThread(SpinePacket::handle).add();
        CHANNEL.messageBuilder(SkyStrainPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SkyStrainPacket::encode).decoder(SkyStrainPacket::decode)
                .consumerMainThread(SkyStrainPacket::handle).add();
        CHANNEL.messageBuilder(ApotheosisBeamPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ApotheosisBeamPacket::encode).decoder(ApotheosisBeamPacket::decode)
                .consumerMainThread(ApotheosisBeamPacket::handle).add();
        CHANNEL.messageBuilder(RiftPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(RiftPacket::encode).decoder(RiftPacket::decode)
                .consumerMainThread(RiftPacket::handle).add();
        CHANNEL.messageBuilder(TranscendStarsPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(TranscendStarsPacket::encode).decoder(TranscendStarsPacket::decode)
                .consumerMainThread(TranscendStarsPacket::handle).add();
        CHANNEL.messageBuilder(com.jams.relicforge.barrier.BarrierPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.jams.relicforge.barrier.BarrierPacket::encode).decoder(com.jams.relicforge.barrier.BarrierPacket::decode)
                .consumerMainThread(com.jams.relicforge.barrier.BarrierPacket::handle).add();
        CHANNEL.messageBuilder(com.jams.relicforge.fate.FatePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT) // the Fateweaver's threads
                .encoder(com.jams.relicforge.fate.FatePacket::encode).decoder(com.jams.relicforge.fate.FatePacket::decode)
                .consumerMainThread(com.jams.relicforge.fate.FatePacket::handle).add();
        // Live panels: the client says when a panel is on screen, so the server keeps it current.
        CHANNEL.messageBuilder(PanelWatchPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(PanelWatchPacket::encode).decoder(PanelWatchPacket::decode)
                .consumerMainThread(PanelWatchPacket::handle).add();
        CHANNEL.messageBuilder(GrandLostPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(GrandLostPacket::encode).decoder(GrandLostPacket::decode)
                .consumerMainThread(GrandLostPacket::handle).add();
        // Polish P10: the cornerstones' companions near a player, so each wears its own look.
        CHANNEL.messageBuilder(CompanionPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(CompanionPacket::encode).decoder(CompanionPacket::decode)
                .consumerMainThread(CompanionPacket::handle).add();
        // The Interstice (Nether/End step 4): the web's seed, for the far web, ripples and sway.
        CHANNEL.messageBuilder(com.jams.relicforge.interstice.IntersticePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.jams.relicforge.interstice.IntersticePacket::encode).decoder(com.jams.relicforge.interstice.IntersticePacket::decode)
                .consumerMainThread(com.jams.relicforge.interstice.IntersticePacket::handle).add();
        // Step 5: traffic, a pulse along a room's Strand for each trip.
        CHANNEL.messageBuilder(com.jams.relicforge.interstice.Traffic.Pulse.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(com.jams.relicforge.interstice.Traffic.Pulse::encode).decoder(com.jams.relicforge.interstice.Traffic.Pulse::decode)
                .consumerMainThread(com.jams.relicforge.interstice.Traffic.Pulse::handle).add();
        // Step 8: a boss evolution's pick, on a choice screen.
        CHANNEL.messageBuilder(ChoicePromptPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ChoicePromptPacket::encode).decoder(ChoicePromptPacket::decode)
                .consumerMainThread(ChoicePromptPacket::handle).add();
        CHANNEL.messageBuilder(ChoiceAnswerPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ChoiceAnswerPacket::encode).decoder(ChoiceAnswerPacket::decode)
                .consumerMainThread(ChoiceAnswerPacket::handle).add();
        // Sundries: the kinds seen used (tooltips), and a use from the Kit's fan.
        CHANNEL.messageBuilder(SundryKnownPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SundryKnownPacket::encode).decoder(SundryKnownPacket::decode)
                .consumerMainThread(SundryKnownPacket::handle).add();
        CHANNEL.messageBuilder(KitUsePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(KitUsePacket::encode).decoder(KitUsePacket::decode)
                .consumerMainThread(KitUsePacket::handle).add();
        // New Leaf: the Margin's screen and what its quill did.
        CHANNEL.messageBuilder(MarginOpenPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(MarginOpenPacket::encode).decoder(MarginOpenPacket::decode)
                .consumerMainThread(MarginOpenPacket::handle).add();
        CHANNEL.messageBuilder(MarginActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(MarginActionPacket::encode).decoder(MarginActionPacket::decode)
                .consumerMainThread(MarginActionPacket::handle).add();
        CHANNEL.messageBuilder(MarginKeysPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(MarginKeysPacket::encode).decoder(MarginKeysPacket::decode)
                .consumerMainThread(MarginKeysPacket::handle).add();
        // Seasons: the season and this player's wipes, for the Smith's Guide's read pages.
        CHANNEL.messageBuilder(SeasonPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SeasonPacket::encode).decoder(SeasonPacket::decode)
                .consumerMainThread(SeasonPacket::handle).add();
        // The Backrooms shifting in sight (backrooms.VisibleShifts): the warning's dust, then the blocks on the move.
        CHANNEL.messageBuilder(ShiftPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ShiftPacket::encode).decoder(ShiftPacket::decode)
                .consumerMainThread(ShiftPacket::handle).add();
        // Secrets step 3: the Casebook's cards; an Incident Board's cork, and what's done at it.
        CHANNEL.messageBuilder(CasebookPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(CasebookPacket::encode).decoder(CasebookPacket::decode)
                .consumerMainThread(CasebookPacket::handle).add();
        CHANNEL.messageBuilder(BoardPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BoardPacket::encode).decoder(BoardPacket::decode)
                .consumerMainThread(BoardPacket::handle).add();
        CHANNEL.messageBuilder(BoardActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(BoardActionPacket::encode).decoder(BoardActionPacket::decode)
                .consumerMainThread(BoardActionPacket::handle).add();
        // Secrets step 5: a service lift's dial, and the floor it was turned to.
        CHANNEL.messageBuilder(LiftDialPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(LiftDialPacket::encode).decoder(LiftDialPacket::decode)
                .consumerMainThread(LiftDialPacket::handle).add();
        CHANNEL.messageBuilder(LiftRidePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(LiftRidePacket::encode).decoder(LiftRidePacket::decode)
                .consumerMainThread(LiftRidePacket::handle).add();
        CHANNEL.messageBuilder(QuietFloorPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(QuietFloorPacket::encode).decoder(QuietFloorPacket::decode)
                .consumerMainThread(QuietFloorPacket::handle).add();
        // Secrets step 6: a seal site's panel, and the line keyed in on it.
        CHANNEL.messageBuilder(SealPanelPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SealPanelPacket::encode).decoder(SealPanelPacket::decode)
                .consumerMainThread(SealPanelPacket::handle).add();
        CHANNEL.messageBuilder(SealEntryPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SealEntryPacket::encode).decoder(SealEntryPacket::decode)
                .consumerMainThread(SealEntryPacket::handle).add();
        // Secrets step 7: the Hive cell failing and the tear, for the sky screens.
        CHANNEL.messageBuilder(SkyBreachPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SkyBreachPacket::encode).decoder(SkyBreachPacket::decode)
                .consumerMainThread(SkyBreachPacket::handle).add();
        // Secrets step 9: an Echo replayed where a seal was opened.
        CHANNEL.messageBuilder(EchoPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(EchoPacket::encode).decoder(EchoPacket::decode)
                .consumerMainThread(EchoPacket::handle).add();
        CHANNEL.messageBuilder(IncidentGlyphsPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(IncidentGlyphsPacket::encode).decoder(IncidentGlyphsPacket::decode)
                .consumerMainThread(IncidentGlyphsPacket::handle).add();
        CHANNEL.messageBuilder(SkyGlyphsPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SkyGlyphsPacket::encode).decoder(SkyGlyphsPacket::decode)
                .consumerMainThread(SkyGlyphsPacket::handle).add();
        // rf766: a kiln's melt and pour, seen in the world.
        CHANNEL.messageBuilder(CastFxPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(CastFxPacket::encode).decoder(CastFxPacket::decode)
                .consumerMainThread(CastFxPacket::handle).add();
        CHANNEL.messageBuilder(WorkshopSurveyPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(WorkshopSurveyPacket::encode).decoder(WorkshopSurveyPacket::decode)
                .consumerMainThread(WorkshopSurveyPacket::handle).add();
        CHANNEL.messageBuilder(ReagentKnownPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ReagentKnownPacket::encode).decoder(ReagentKnownPacket::decode)
                .consumerMainThread(ReagentKnownPacket::handle).add();
        // Gore: a creature's limbs.
        CHANNEL.messageBuilder(LimbStatePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(LimbStatePacket::encode).decoder(LimbStatePacket::decode)
                .consumerMainThread(LimbStatePacket::handle).add();
        CHANNEL.messageBuilder(GoreHitPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(GoreHitPacket::encode).decoder(GoreHitPacket::decode)
                .consumerMainThread(GoreHitPacket::handle).add();
        // Assemblies step 4: a held gun's controls, and its shots.
        CHANNEL.messageBuilder(GunInputPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(GunInputPacket::encode).decoder(GunInputPacket::decode)
                .consumerMainThread(GunInputPacket::handle).add();
        CHANNEL.messageBuilder(ShotFxPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ShotFxPacket::encode).decoder(ShotFxPacket::decode)
                .consumerMainThread(ShotFxPacket::handle).add();
        CHANNEL.messageBuilder(BisectPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BisectPacket::encode).decoder(BisectPacket::decode)
                .consumerMainThread(BisectPacket::handle).add();
        CHANNEL.messageBuilder(AimLimbPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(AimLimbPacket::encode).decoder(AimLimbPacket::decode)
                .consumerMainThread(AimLimbPacket::handle).add();
        CHANNEL.messageBuilder(HordePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(HordePacket::encode).decoder(HordePacket::decode)
                .consumerMainThread(HordePacket::handle).add();
        CHANNEL.messageBuilder(StrugglePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StrugglePacket::encode).decoder(StrugglePacket::decode)
                .consumerMainThread(StrugglePacket::handle).add();
        CHANNEL.messageBuilder(StrugglePressPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(StrugglePressPacket::encode).decoder(StrugglePressPacket::decode)
                .consumerMainThread(StrugglePressPacket::handle).add();
        CHANNEL.messageBuilder(BloomStatePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BloomStatePacket::encode).decoder(BloomStatePacket::decode)
                .consumerMainThread(BloomStatePacket::handle).add();
        CHANNEL.messageBuilder(BloomCloudPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BloomCloudPacket::encode).decoder(BloomCloudPacket::decode)
                .consumerMainThread(BloomCloudPacket::handle).add();
        CHANNEL.messageBuilder(FarCrowdPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(FarCrowdPacket::encode).decoder(FarCrowdPacket::decode)
                .consumerMainThread(FarCrowdPacket::handle).add();
        CHANNEL.messageBuilder(FarProbePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(FarProbePacket::encode).decoder(FarProbePacket::decode)
                .consumerMainThread(FarProbePacket::handle).add();
        CHANNEL.messageBuilder(HordeStrikePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(HordeStrikePacket::encode).decoder(HordeStrikePacket::decode)
                .consumerMainThread(HordeStrikePacket::handle).add();
        CHANNEL.messageBuilder(BenchPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BenchPacket::encode).decoder(BenchPacket::decode)
                .consumerMainThread(BenchPacket::handle).add();
        CHANNEL.messageBuilder(BenchPacket.Result.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(BenchPacket.Result::encode).decoder(BenchPacket.Result::decode)
                .consumerMainThread(BenchPacket.Result::handle).add();
        CHANNEL.messageBuilder(HordeEventPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(HordeEventPacket::encode).decoder(HordeEventPacket::decode)
                .consumerMainThread(HordeEventPacket::handle).add();
    }

    public static void sendContents(ServerPlayer player, SpatialCore core) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int i = 0; i < SpatialCore.SLOTS; i++) stacks.add(core.getSlot(i));
        for (int i = 0; i < SpatialCore.TRINKETS; i++) stacks.add(core.getTrinket(i));
        for (int i = 0; i < SpatialCore.KIT; i++) stacks.add(core.getKit(i));
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new CoreContentsPacket(stacks));
    }

    public static void sendState(ServerPlayer player, SpatialCore core) {
        int[] cooldowns = new int[SpatialCore.SEATS];
        for (int i = 0; i < SpatialCore.SEATS; i++) cooldowns[i] = core.cooldown(i);
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new CoreStatePacket(
                (float) core.pool(ResourceKind.MANA).current(),
                (float) core.pool(ResourceKind.STAMINA).current(),
                core.selected(), cooldowns, core.toggledMask(), core.channeling(), core.mutedMask(), core.silentMask(),
                com.jams.relicforge.fight.Charring.seat(player)));
    }
}
