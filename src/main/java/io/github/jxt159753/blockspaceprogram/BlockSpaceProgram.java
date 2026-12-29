package io.github.jxt159753.blockspaceprogram;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyDraft;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyMenu;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyTableBlock;
import io.github.jxt159753.blockspaceprogram.assembly.FlightTerminalBlock;
import io.github.jxt159753.blockspaceprogram.assembly.FlightTerminalBlockEntity;
import io.github.jxt159753.blockspaceprogram.assembly.FlightTerminalMenu;
import io.github.jxt159753.blockspaceprogram.assembly.GroundPowerPortBlock;
import io.github.jxt159753.blockspaceprogram.assembly.GroundPowerPortBlockEntity;
import io.github.jxt159753.blockspaceprogram.assembly.LandingTargetBlock;
import io.github.jxt159753.blockspaceprogram.assembly.LaunchPadBlock;
import io.github.jxt159753.blockspaceprogram.assembly.PartItem;
import io.github.jxt159753.blockspaceprogram.assembly.PlacedPartEntity;
import io.github.jxt159753.blockspaceprogram.assembly.RocketFuel;
import io.github.jxt159753.blockspaceprogram.assembly.SableCollisionCellBlock;
import io.github.jxt159753.blockspaceprogram.assembly.ShellDebris;
import io.github.jxt159753.blockspaceprogram.assembly.ShipAssemblerItem;
import io.github.jxt159753.blockspaceprogram.assembly.ShipBlueprintItem;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightInput;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightModeSelect;
import io.github.jxt159753.blockspaceprogram.assembly.ShipServerConfig;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings;
import io.github.jxt159753.blockspaceprogram.assembly.StorageTankBlock;
import io.github.jxt159753.blockspaceprogram.assembly.StorageTankBlockEntity;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import io.github.jxt159753.blockspaceprogram.client.ShaderPackTint;
import io.github.jxt159753.blockspaceprogram.collision.CollisionCellBlock;
import io.github.jxt159753.blockspaceprogram.compat.ae2.AE2Power;
import io.github.jxt159753.blockspaceprogram.compat.computercraft.FlightPeripheral;
import io.github.jxt159753.blockspaceprogram.compat.distanthorizons.DistantHorizonsAscent;
import io.github.jxt159753.blockspaceprogram.compat.exotic_worlds.ExoticWorldsCompat;
import io.github.jxt159753.blockspaceprogram.compat.ftbteams.FtbTeamsFacilityOwnerResolver;
import io.github.jxt159753.blockspaceprogram.compat.iris.IrisCloudHeight;
import io.github.jxt159753.blockspaceprogram.compat.iris.IrisCompat;
import io.github.jxt159753.blockspaceprogram.facility.FacilityCommands;
import io.github.jxt159753.blockspaceprogram.facility.FacilityLevels;
import io.github.jxt159753.blockspaceprogram.facility.FacilityOwnerResolver;
import io.github.jxt159753.blockspaceprogram.orbit.BenchmarkNetworking;
import io.github.jxt159753.blockspaceprogram.orbit.EvaEquipmentItem;
import io.github.jxt159753.blockspaceprogram.orbit.JetpackItem;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalNetworking;
import io.github.jxt159753.blockspaceprogram.part.BatteryBlock;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import io.github.jxt159753.blockspaceprogram.part.CombustionChamberBlock;
import io.github.jxt159753.blockspaceprogram.part.CommandSeatBlock;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock;
import io.github.jxt159753.blockspaceprogram.part.FairingBaseBlock;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock;
import io.github.jxt159753.blockspaceprogram.part.GridFinBlock;
import io.github.jxt159753.blockspaceprogram.part.HiddenHullRecovery;
import io.github.jxt159753.blockspaceprogram.part.IrisHatch;
import io.github.jxt159753.blockspaceprogram.part.JointBlock;
import io.github.jxt159753.blockspaceprogram.part.JointPerformance;
import io.github.jxt159753.blockspaceprogram.part.LandingLegBlock;
import io.github.jxt159753.blockspaceprogram.part.ModularEngines;
import io.github.jxt159753.blockspaceprogram.part.HeatShieldBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyleNetworking;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles;
import io.github.jxt159753.blockspaceprogram.part.NozzleSegmentBlock;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartBlockItem;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock;
import io.github.jxt159753.blockspaceprogram.part.PartGridFin;
import io.github.jxt159753.blockspaceprogram.part.PartLandingLeg;
import io.github.jxt159753.blockspaceprogram.part.PartParachute;
import io.github.jxt159753.blockspaceprogram.part.PartRcsThruster;
import io.github.jxt159753.blockspaceprogram.part.PartSolarPanel;
import io.github.jxt159753.blockspaceprogram.part.PartTemplate;
import io.github.jxt159753.blockspaceprogram.part.PartTemplateRecipe;
import io.github.jxt159753.blockspaceprogram.part.PartTooltips;
import io.github.jxt159753.blockspaceprogram.part.RadioisotopeGeneratorBlock;
import io.github.jxt159753.blockspaceprogram.part.RcsQuadBlock;
import io.github.jxt159753.blockspaceprogram.part.SeparatorTankBlock;
import io.github.jxt159753.blockspaceprogram.part.SlideRailBlock;
import io.github.jxt159753.blockspaceprogram.part.SolarPanelBlock;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import io.github.jxt159753.blockspaceprogram.sky.SkyNetworking;
import io.github.jxt159753.blockspaceprogram.sky.SurfaceColor;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.SoundActions;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.fluids.capability.wrappers.FluidBucketWrapper;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.datamaps.AdvancedDataMapType;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

@Mod(BlockSpaceProgram.MOD_ID)
public final class BlockSpaceProgram {
    public static final String MOD_ID = "blockspaceprogram";
    public static final TagKey<Block> HULL_BOUNDARY = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "hull_boundary"));
    public static final ResourceKey<Level> ORBITAL_SPACE = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "orbital_space"));
    public static final ResourceKey<DamageType> VACUUM = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "vacuum"));
    public static final DataMapType<Biome, SurfaceColor> SURFACE_COLOR = AdvancedDataMapType
            .builder(ResourceLocation.fromNamespaceAndPath(MOD_ID, "surface_color"), Registries.BIOME, SurfaceColor.CODEC)
            .merger((registry, first, firstValue, second, secondValue) ->
                    SurfaceColor.merge(firstValue, first.right().isPresent(), secondValue, second.right().isPresent()))
            .synced(SurfaceColor.CODEC, false)
            .build();

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    private static final DeferredRegister<ArmorMaterial> ARMOR_MATERIALS = DeferredRegister.create(Registries.ARMOR_MATERIAL, MOD_ID);
    private static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> RECIPES = DeferredRegister.create(Registries.RECIPE_SERIALIZER, MOD_ID);
    private static final DeferredRegister<ParticleType<?>> CLIENT_PARTICLES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, MOD_ID);
    private static final DeferredRegister<FluidType> FLUID_TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.FLUID_TYPES, MOD_ID);
    private static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(Registries.FLUID, MOD_ID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, MOD_ID);
    private static FacilityLevels facilities;
    private static BooleanSupplier irisShaderPackInUse = () -> false;
    private static BooleanSupplier irisShadowPass = () -> false;
    private static WorldWrapping worldWrapping = WorldWrapping.NONE;

    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> EXPLOSION_FLASH =
            CLIENT_PARTICLES.register("explosion_flash", () -> new SimpleParticleType(false));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> EXPLOSION_SMOKE =
            CLIENT_PARTICLES.register("explosion_smoke", () -> new SimpleParticleType(false));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> EXPLOSION_DEBRIS =
            CLIENT_PARTICLES.register("explosion_debris", () -> new SimpleParticleType(false));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> EXHAUST_DUST =
            CLIENT_PARTICLES.register("exhaust_dust", () -> new SimpleParticleType(false));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> EXHAUST_STEAM =
            CLIENT_PARTICLES.register("exhaust_steam", () -> new SimpleParticleType(false));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> EXHAUST_TRAIL =
            CLIENT_PARTICLES.register("exhaust_trail", () -> new SimpleParticleType(false));

    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_ENGINE_CHEMICAL = registerShipSound("engine.chemical");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_ENGINE_ELECTRIC = registerShipSound("engine.electric");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_ENGINE_IGNITE = registerShipSound("engine.ignite");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_RCS = registerShipSound("rcs");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_REENTRY = registerShipSound("reentry");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_STAGE_SEPARATE = registerShipSound("stage_separate", 32);
    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_PARACHUTE_OPEN = registerShipSound("parachute_open", 24);
    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_JOINT_MOTOR = registerShipSound("joint.motor");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_JOINT_STOP = registerShipSound("joint.stop", 24);
    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_DOCK = registerShipSound("dock", 24);
    public static final DeferredHolder<SoundEvent, SoundEvent> SOLAR_PANEL_DEPLOY = registerShipSound("solar_panel.deploy", 24);
    public static final DeferredHolder<SoundEvent, SoundEvent> SOLAR_PANEL_RETRACT = registerShipSound("solar_panel.retract", 24);
    public static final DeferredHolder<SoundEvent, SoundEvent> SOLAR_PANEL_BREAK = registerShipSound("solar_panel.break", 24);
    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_EXPLOSION = registerShipSound("explosion");

    public static final DeferredBlock<CommandSeatBlock> COMMAND_SEAT = BLOCKS.registerBlock(
            "command_seat", CommandSeatBlock::new, BlockBehaviour.Properties.of().strength(2.0F).sound(SoundType.METAL));
    public static final DeferredBlock<Block> PROBE_CORE = BLOCKS.registerSimpleBlock(
            "probe_core", BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops());
    public static final DeferredBlock<BatteryBlock> BATTERY = BLOCKS.registerBlock("battery", BatteryBlock::new,
            BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops());
    public static final DeferredBlock<SolarPanelBlock> SOLAR_PANEL = BLOCKS.registerBlock("solar_panel", SolarPanelBlock::new,
            BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredBlock<RadioisotopeGeneratorBlock> RADIOISOTOPE_GENERATOR = BLOCKS.registerBlock(
            "radioisotope_generator", RadioisotopeGeneratorBlock::new,
            BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredBlock<AssemblyTableBlock> ASSEMBLY_TABLE = BLOCKS.registerBlock(
            "assembly_table", AssemblyTableBlock::new, BlockBehaviour.Properties.of().strength(2.5F));
    public static final DeferredBlock<LaunchPadBlock> LAUNCH_PAD = BLOCKS.registerBlock(
            "launch_pad", LaunchPadBlock::new, BlockBehaviour.Properties.of().strength(3.0F));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LaunchPadBlock.Inlet>> LAUNCH_PAD_ENTITY =
            BLOCK_ENTITIES.register("launch_pad",
                    () -> BlockEntityType.Builder.of(LaunchPadBlock.Inlet::new, LAUNCH_PAD.get()).build(null));
    public static final DeferredBlock<LandingTargetBlock> LANDING_TARGET = BLOCKS.registerBlock(
            "landing_target", LandingTargetBlock::new, BlockBehaviour.Properties.of().strength(3.0F)
                    .sound(SoundType.METAL).requiresCorrectToolForDrops());
    public static final DeferredBlock<FlightTerminalBlock> FLIGHT_TERMINAL = BLOCKS.registerBlock(
            "flight_terminal", FlightTerminalBlock::new, BlockBehaviour.Properties.of().strength(2.5F));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FlightTerminalBlockEntity>> FLIGHT_TERMINAL_ENTITY =
            BLOCK_ENTITIES.register("flight_terminal",
                    () -> BlockEntityType.Builder.of(FlightTerminalBlockEntity::new, FLIGHT_TERMINAL.get()).build(null));
    public static final DeferredBlock<PartConnectorBlock> SEPARATION_INTERFACE = registerConnector("separation_interface", PartConnector.Kind.SEPARATION);
    public static final DeferredHolder<SoundEvent, SoundEvent> IRIS_OPEN =
            SOUNDS.register("block.iris_hatch.open", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> IRIS_CLOSE =
            SOUNDS.register("block.iris_hatch.close", SoundEvent::createVariableRangeEvent);
    public static final DeferredBlock<JointBlock> BEARING = BLOCKS.registerBlock("bearing", JointBlock::new,
            BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops());
    public static final DeferredBlock<JointBlock.Hinge> HINGE = BLOCKS.registerBlock("hinge", JointBlock.Hinge::new,
            BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops());
    public static final DeferredBlock<JointBlock.Strut> TELESCOPIC_STRUT = BLOCKS.registerBlock(
            "telescopic_strut", JointBlock.Strut::new,
            BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops());
    public static final DeferredBlock<SlideRailBlock> SLIDE_RAIL = BLOCKS.registerBlock("slide_rail", SlideRailBlock::new,
            BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops());
    public static final DeferredBlock<JointBlock.Carriage> RAIL_CARRIAGE = BLOCKS.registerBlock(
            "rail_carriage", JointBlock.Carriage::new,
            BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops());
    public static final DeferredBlock<FairingBaseBlock> FAIRING_BASE = BLOCKS.registerBlock("fairing_base",
            FairingBaseBlock::new, BlockBehaviour.Properties.of().strength(2.0F));
    public static final DeferredBlock<DockingInterfaceBlock> DOCKING_INTERFACE = BLOCKS.registerBlock(
            "docking_interface", DockingInterfaceBlock::new, BlockBehaviour.Properties.of().strength(2.0F));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<IrisHatch>> IRIS_HATCH_ENTITY =
            BLOCK_ENTITIES.register("iris_hatch",
                    () -> BlockEntityType.Builder.of(IrisHatch::new, DOCKING_INTERFACE.get()).build(null));
    public static final DeferredBlock<CombustionChamberBlock> COMBUSTION_CHAMBER = BLOCKS.registerBlock(
            "combustion_chamber", CombustionChamberBlock::new, BlockBehaviour.Properties.of().strength(3.0F).noOcclusion());
    public static final DeferredBlock<NozzleSegmentBlock> NOZZLE_SEGMENT = BLOCKS.registerBlock(
            "nozzle_segment", NozzleSegmentBlock::new, BlockBehaviour.Properties.of().strength(2.5F).noOcclusion());
    public static final DeferredBlock<Block> PARACHUTE = BLOCKS.registerBlock(
            "parachute", Block::new, BlockBehaviour.Properties.of().strength(2.0F).noOcclusion());
    public static final DeferredBlock<GridFinBlock> GRID_FIN = BLOCKS.registerBlock(
            "grid_fin", GridFinBlock::new,
            BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredBlock<LandingLegBlock> LANDING_LEG = BLOCKS.registerBlock(
            "landing_leg", LandingLegBlock::new,
            BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredBlock<LandingLegBlock> HEAVY_LANDING_LEG = BLOCKS.registerBlock(
            "heavy_landing_leg", LandingLegBlock::new,
            BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredBlock<RcsQuadBlock> RCS_QUAD = BLOCKS.registerBlock(
            "rcs_quad", RcsQuadBlock::new,
            BlockBehaviour.Properties.of().strength(3.0F, 6.0F).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredBlock<HeatShieldBlock> HEAT_SHIELD = BLOCKS.registerBlock(
            "heat_shield", HeatShieldBlock::new, BlockBehaviour.Properties.of().strength(3.0F, 6.0F)
                    .requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredBlock<FuelTankBlock> FUEL_TANK = BLOCKS.registerBlock(
            "fuel_tank", FuelTankBlock::new,
            BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops());
    public static final DeferredBlock<NoseConeBlock> NOSE_CONE = BLOCKS.registerBlock(
            "nose_cone", NoseConeBlock::new, BlockBehaviour.Properties.of().strength(2.0F, 6.0F)
                    .sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredBlock<SeparatorTankBlock> SEPARATOR_TANK = BLOCKS.registerBlock(
            "separator_tank", SeparatorTankBlock::new,
            BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops());
    public static final DeferredBlock<Block> TITANIUM_ORE = BLOCKS.registerSimpleBlock(
            "titanium_ore", BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_ORE));
    public static final DeferredBlock<Block> DEEPSLATE_TITANIUM_ORE = BLOCKS.registerSimpleBlock(
            "deepslate_titanium_ore", BlockBehaviour.Properties.ofFullCopy(Blocks.DEEPSLATE_IRON_ORE));
    public static final DeferredItem<Item> RAW_TITANIUM = registerMaterial("raw_titanium");
    public static final DeferredItem<Item> TITANIUM_INGOT = registerMaterial("titanium_ingot");
    public static final DeferredHolder<FluidType, FluidType> FUEL_TYPE = FLUID_TYPES.register("fuel", () -> new FluidType(
            FluidType.Properties.create().descriptionId("fluid.blockspaceprogram.fuel").canExtinguish(true)
                    .sound(SoundActions.BUCKET_FILL, SoundEvents.BUCKET_FILL)
                    .sound(SoundActions.BUCKET_EMPTY, SoundEvents.BUCKET_EMPTY)));
    public static final DeferredHolder<Fluid, BaseFlowingFluid.Source> FUEL =
            FLUIDS.register("fuel", () -> new BaseFlowingFluid.Source(fuelProperties()));
    public static final DeferredHolder<Fluid, BaseFlowingFluid.Flowing> FLOWING_FUEL =
            FLUIDS.register("flowing_fuel", () -> new BaseFlowingFluid.Flowing(fuelProperties()));
    public static final DeferredBlock<LiquidBlock> FUEL_BLOCK = BLOCKS.registerBlock("fuel",
            properties -> new LiquidBlock(FUEL.get(), properties), BlockBehaviour.Properties.of().replaceable()
                    .noCollission().strength(100.0F).pushReaction(PushReaction.DESTROY).noLootTable().liquid());
    public static final DeferredItem<BucketItem> FUEL_BUCKET = ITEMS.registerItem("fuel_bucket",
            properties -> new BucketItem(FUEL.get(), properties) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                    PartTooltips.appendDescription(tooltip, "fuel_bucket", 1);
                }
            }, new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1));
    public static final DeferredBlock<GroundPowerPortBlock> GROUND_POWER_PORT = BLOCKS.registerBlock("ground_power_port",
            GroundPowerPortBlock::new, BlockBehaviour.Properties.of().strength(2, 6).sound(SoundType.METAL).noOcclusion());
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<GroundPowerPortBlockEntity>> GROUND_POWER_PORT_ENTITY =
            BLOCK_ENTITIES.register("ground_power_port",
                    () -> BlockEntityType.Builder.of(GroundPowerPortBlockEntity::new, GROUND_POWER_PORT.get()).build(null));
    public static final DeferredBlock<StorageTankBlock> STORAGE_TANK = BLOCKS.registerBlock("storage_tank",
            StorageTankBlock::new, BlockBehaviour.Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL)
                    .requiresCorrectToolForDrops().noOcclusion().pushReaction(PushReaction.BLOCK));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StorageTankBlockEntity>> STORAGE_TANK_ENTITY =
            BLOCK_ENTITIES.register("storage_tank",
                    () -> BlockEntityType.Builder.of(StorageTankBlockEntity::new, STORAGE_TANK.get()).build(null));
    public static final DeferredBlock<CollisionCellBlock> SHIP_COLLISION_CELL = BLOCKS.registerBlock(
            "ship_collision_cell", properties -> ModList.get().isLoaded("sable")
                    ? SableCollisionCellBlock.create(properties) : new CollisionCellBlock(properties),
            BlockBehaviour.Properties.of().strength(-1.0F, 3_600_000.0F).noOcclusion().noLootTable());
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Double>> JETPACK_CHARGE =
            COMPONENTS.registerComponentType("jetpack_charge", builder -> builder.persistent(com.mojang.serialization.Codec.DOUBLE)
                    .networkSynchronized(ByteBufCodecs.DOUBLE));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> SPACESUIT_OXYGEN =
            COMPONENTS.registerComponentType("spacesuit_oxygen", builder -> builder.persistent(com.mojang.serialization.Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT));
    private static final Holder<SoundEvent> EVA_EQUIP =
            SOUNDS.register("item.eva.equip", SoundEvent::createVariableRangeEvent);
    // The standalone pack already has a model on the player's back and needs no armor layer.
    private static final Holder<ArmorMaterial> PACK_MATERIAL = ARMOR_MATERIALS.register("jetpack", () -> evaMaterial(List.of()));
    private static final Holder<ArmorMaterial> SUIT_MATERIAL = ARMOR_MATERIALS.register("spacesuit",
            id -> evaMaterial(List.of(new ArmorMaterial.Layer(id))));
    public static final DeferredItem<JetpackItem> JETPACK = registerJetpack("jetpack", PACK_MATERIAL);
    public static final DeferredItem<EvaEquipmentItem> SPACESUIT_HELMET =
            ITEMS.registerItem("spacesuit_helmet", properties -> new EvaEquipmentItem(SUIT_MATERIAL, ArmorItem.Type.HELMET, properties));
    public static final DeferredItem<JetpackItem> SPACESUIT_CHESTPLATE = registerJetpack("spacesuit_chestplate", SUIT_MATERIAL);
    public static final DeferredItem<EvaEquipmentItem> SPACESUIT_LEGGINGS =
            ITEMS.registerItem("spacesuit_leggings", properties -> new EvaEquipmentItem(SUIT_MATERIAL, ArmorItem.Type.LEGGINGS, properties));
    public static final DeferredItem<EvaEquipmentItem> SPACESUIT_BOOTS =
            ITEMS.registerItem("spacesuit_boots", properties -> new EvaEquipmentItem(SUIT_MATERIAL, ArmorItem.Type.BOOTS, properties));
    public static final List<DeferredItem<? extends EvaEquipmentItem>> SPACESUIT =
            List.of(SPACESUIT_HELMET, SPACESUIT_CHESTPLATE, SPACESUIT_LEGGINGS, SPACESUIT_BOOTS);
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Byte>> EVA_STATUS =
            ATTACHMENTS.register("eva_status", () -> AttachmentType.builder(() -> (byte) 0).sync(ByteBufCodecs.BYTE).build());
    public static final DeferredHolder<SoundEvent, SoundEvent> JETPACK_LOOP =
            SOUNDS.register("item.jetpack.loop", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> JETPACK_FLAME =
            CLIENT_PARTICLES.register("jetpack_flame", () -> new SimpleParticleType(false));
    public static final DeferredItem<PartItem> PART = ITEMS.registerItem(
            "part", PartItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<ShipBlueprintItem> SHIP_BLUEPRINT = ITEMS.registerItem(
            "ship_blueprint", ShipBlueprintItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> SHIP_ASSEMBLER = ITEMS.registerItem(
            "ship_assembler", ShipAssemblerItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ShipWrenchSettings>> SHIP_WRENCH_SETTINGS =
            COMPONENTS.registerComponentType("ship_wrench_settings", builder -> builder.persistent(ShipWrenchSettings.CODEC));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Part>> PART_DATA =
            COMPONENTS.registerComponentType("part_data", builder -> builder.persistent(Part.CODEC)
                    .networkSynchronized(Part.STREAM_CODEC));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ShipDesign>> SHIP_DESIGN =
            COMPONENTS.registerComponentType("ship_design", builder -> builder.persistent(ShipDesign.CODEC)
                    .networkSynchronized(ShipDesign.BLUEPRINT_STREAM_CODEC));
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<AssemblyDraft>> ASSEMBLY_DRAFT =
            ATTACHMENTS.register("assembly_draft", AssemblyDraft::attachmentType);
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ShipDesign>> FLIGHT_LAYOUT =
            COMPONENTS.registerComponentType("flight_layout", builder -> builder.persistent(ShipDesign.FLIGHT_CODEC)
                    .networkSynchronized(ShipDesign.FLIGHT_STREAM_CODEC));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ShipDesign>> BENCHMARK_LAYOUT =
            COMPONENTS.registerComponentType("benchmark_layout",
                    builder -> builder.networkSynchronized(ShipDesign.BENCHMARK_STREAM_CODEC));
    public static final DeferredHolder<EntityType<?>, EntityType<PlacedPartEntity>> PLACED_PART = ENTITIES.register(
            "placed_part", id -> EntityType.Builder.of(PlacedPartEntity::new, MobCategory.MISC)
                    .sized(1.0F, 1.0F).clientTrackingRange(10).build(id.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<AssembledShipEntity>> ASSEMBLED_SHIP = ENTITIES.register(
            "assembled_ship", id -> EntityType.Builder.of(AssembledShipEntity::new, MobCategory.MISC)
                    .sized(1.0F, 1.0F).clientTrackingRange(13).build(id.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<ShellDebris>> SHELL_DEBRIS = ENTITIES.register(
            "shell_debris", id -> EntityType.Builder.of(ShellDebris::new, MobCategory.MISC)
                    .sized(1.0F, 1.0F).clientTrackingRange(16).updateInterval(1).noSave().noSummon().build(id.toString()));
    public static final DeferredHolder<MenuType<?>, MenuType<AssemblyMenu>> ASSEMBLY_MENU = MENUS.register(
            "assembly", () -> IMenuTypeExtension.create(AssemblyMenu::tableClient));
    public static final DeferredHolder<MenuType<?>, MenuType<AssemblyMenu>> WORLD_ASSEMBLY_MENU = MENUS.register(
            "world_assembly", () -> IMenuTypeExtension.create(AssemblyMenu::worldClient));
    public static final DeferredHolder<MenuType<?>, MenuType<AssemblyMenu>> HULL_PREVIEW_MENU = MENUS.register(
            "hull_preview", () -> IMenuTypeExtension.create(AssemblyMenu::hullClient));
    public static final DeferredHolder<MenuType<?>, MenuType<FlightTerminalMenu>> FLIGHT_TERMINAL_MENU = MENUS.register(
            "flight_terminal", () -> IMenuTypeExtension.create(FlightTerminalMenu::new));
    public static final DeferredHolder<RecipeSerializer<?>, PartTemplateRecipe.Serializer> PART_TEMPLATE_RECIPE =
            RECIPES.register("part_template", PartTemplateRecipe.Serializer::new);

    static {
        registerPartBlockItem(COMMAND_SEAT, 2);
        registerPartBlockItem(PROBE_CORE, 4);
        registerPartBlockItem(BATTERY, 2);
        registerPartBlockItem(SOLAR_PANEL, 2);
        registerPartBlockItem(DOCKING_INTERFACE, 5);
        registerPartBlockItem(BEARING, 2);
        registerPartBlockItem(HINGE, 2);
        registerPartBlockItem(TELESCOPIC_STRUT, 2);
        registerPartBlockItem(SLIDE_RAIL, 2);
        registerPartBlockItem(RAIL_CARRIAGE, 2);
        registerPartBlockItem(RADIOISOTOPE_GENERATOR, 2);
        registerPartBlockItem(ASSEMBLY_TABLE, 2);
        registerPartBlockItem(LAUNCH_PAD, 4);
        registerPartBlockItem(LANDING_TARGET, 2);
        registerPartBlockItem(FLIGHT_TERMINAL, 2);
        registerPartBlockItem(COMBUSTION_CHAMBER, 2);
        registerPartBlockItem(NOZZLE_SEGMENT, 2);
        registerPartBlockItem(PARACHUTE, 2);
        registerPartBlockItem(GRID_FIN, 2);
        registerPartBlockItem(LANDING_LEG, 3);
        registerPartBlockItem(HEAVY_LANDING_LEG, 3);
        registerPartBlockItem(RCS_QUAD, 2);
        registerPartBlockItem(FAIRING_BASE, 3);
        registerPartBlockItem(HEAT_SHIELD, 2);
        registerPartBlockItem(FUEL_TANK, 2);
        registerPartBlockItem(NOSE_CONE, 2);
        registerPartBlockItem(SEPARATOR_TANK, 2);
        registerPartBlockItem(GROUND_POWER_PORT, 3);
        registerPartBlockItem(STORAGE_TANK, 3);
        registerPartBlockItem(TITANIUM_ORE, 2);
        registerPartBlockItem(DEEPSLATE_TITANIUM_ORE, 2);
        CREATIVE_TABS.register("main", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.blockspaceprogram.main"))
                .icon(() -> new ItemStack(LAUNCH_PAD.get()))
                .displayItems((parameters, output) -> {
                    output.accept(COMMAND_SEAT);
                    output.accept(PROBE_CORE);
                    output.accept(BATTERY);
                    output.accept(JETPACK);
                    SPACESUIT.forEach(output::accept);
                    output.accept(SOLAR_PANEL);
                    output.accept(RADIOISOTOPE_GENERATOR);
                    output.accept(SEPARATION_INTERFACE);
                    output.accept(BEARING);
                    output.accept(HINGE);
                    output.accept(TELESCOPIC_STRUT);
                    output.accept(SLIDE_RAIL);
                    output.accept(RAIL_CARRIAGE);
                    output.accept(DOCKING_INTERFACE);
                    output.accept(COMBUSTION_CHAMBER);
                    output.accept(NOZZLE_SEGMENT);
                    output.accept(PARACHUTE);
                    output.accept(GRID_FIN);
                    output.accept(LANDING_LEG);
                    output.accept(HEAVY_LANDING_LEG);
                    output.accept(RCS_QUAD);
                    output.accept(FAIRING_BASE);
                    output.accept(HEAT_SHIELD);
                    output.accept(FUEL_TANK);
                    output.accept(NOSE_CONE);
                    output.accept(SEPARATOR_TANK);
                    output.accept(GROUND_POWER_PORT);
                    output.accept(STORAGE_TANK);
                    output.accept(FUEL_BUCKET);
                    output.acceptAll(PartTemplate.builtInStacks(parameters.holders()));
                    output.accept(ASSEMBLY_TABLE);
                    output.accept(SHIP_BLUEPRINT);
                    output.accept(SHIP_ASSEMBLER);
                    output.accept(LAUNCH_PAD);
                    output.accept(LANDING_TARGET);
                    output.accept(FLIGHT_TERMINAL);
                    output.accept(TITANIUM_ORE);
                    output.accept(DEEPSLATE_TITANIUM_ORE);
                    output.accept(RAW_TITANIUM);
                    output.accept(TITANIUM_INGOT);
                })
                .build());
    }

    public BlockSpaceProgram(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, ShipServerConfig.SPEC);
        facilities = new FacilityLevels(ShipServerConfig.FACILITY, ModList.get().isLoaded("ftbteams")
                ? new FtbTeamsFacilityOwnerResolver() : FacilityOwnerResolver::personal);
        NeoForge.EVENT_BUS.addListener(FacilityCommands::register);
        NeoForge.EVENT_BUS.addListener(PartTemplate::register);
        NeoForge.EVENT_BUS.addListener(ShellMaterial::register);
        NeoForge.EVENT_BUS.addListener(NoseConeStyles::register);
        NeoForge.EVENT_BUS.addListener(NoseConeStyleNetworking::sync);
        NeoForge.EVENT_BUS.addListener(HiddenHullRecovery::chunkLoaded);
        modBus.addListener(NoseConeStyleNetworking::register);
        NeoForge.EVENT_BUS.addListener(AssemblyNetworking::syncTankMaterial);
        NeoForge.EVENT_BUS.addListener(AssemblyNetworking::syncDockingLimits);
        BLOCKS.register(modBus);
        ARMOR_MATERIALS.register(modBus);
        ITEMS.register(modBus);
        CREATIVE_TABS.register(modBus);
        ENTITIES.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        MENUS.register(modBus);
        RECIPES.register(modBus);
        // Keep locally spawned effects out of the dedicated server's registry snapshot.
        if (FMLEnvironment.dist.isClient()) {
            CLIENT_PARTICLES.register(modBus);
        }
        COMPONENTS.register(modBus);
        ATTACHMENTS.register(modBus);
        SOUNDS.register(modBus);
        FLUID_TYPES.register(modBus);
        FLUIDS.register(modBus);
        modBus.addListener((RegisterCapabilitiesEvent event) -> {
            event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, LAUNCH_PAD_ENTITY.get(), (pad, side) -> pad);
            event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, STORAGE_TANK_ENTITY.get(), (tank, side) -> tank.fluidHandler());
            event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, GROUND_POWER_PORT_ENTITY.get(), (port, side) -> port);
            event.registerItem(Capabilities.EnergyStorage.ITEM, (stack, context) -> JetpackItem.energy(stack),
                    JETPACK.get(), SPACESUIT_CHESTPLATE.get());
            event.registerItem(Capabilities.FluidHandler.ITEM, (stack, context) -> new FluidBucketWrapper(stack), FUEL_BUCKET.get());
        });
        modBus.addListener(BlockPartProperties::register);
        modBus.addListener(ModularEngines::register);
        modBus.addListener(PartGridFin::register);
        modBus.addListener(PartLandingLeg::register);
        modBus.addListener(PartSolarPanel::register);
        modBus.addListener(JointPerformance::register);
        modBus.addListener(PartParachute::register);
        modBus.addListener(PartRcsThruster::register);
        modBus.addListener(RocketFuel::register);
        modBus.addListener((RegisterDataMapTypesEvent event) -> event.register(SURFACE_COLOR));
        modBus.addListener(AssemblyNetworking::register);
        modBus.addListener(ShipFlightInput::register);
        modBus.addListener(ShipFlightModeSelect::register);
        modBus.addListener(BenchmarkNetworking::register);
        OrbitalNetworking.register(modBus);
        AssembledShipEntity.registerFlight();
        if (ModList.get().isLoaded("ae2")) {
            AE2Power.register(modBus);
        }
        if (ModList.get().isLoaded("computercraft")) {
            FlightPeripheral.register(modBus);
        }
        if (FMLEnvironment.dist.isClient() && ModList.get().isLoaded("iris")) {
            irisShaderPackInUse = IrisCompat::isShaderPackInUse;
            irisShadowPass = IrisCompat::isRenderingShadowPass;
            ShaderPackTint.setPackLookup(IrisCompat::currentPack);
            IrisCloudHeight.install();
        }
        if (FMLEnvironment.dist.isClient() && ModList.get().isLoaded("distanthorizons")) {
            PlanetSkyClient.setDistantTerrain(DistantHorizonsAscent.install(modBus));
        }
        if (ModList.get().isLoaded("exotic_worlds")) {
            worldWrapping = ExoticWorldsCompat.register();
        }
        SkyNetworking.register(modBus);
        LogUtils.getLogger().info("BlockSpaceProgram loaded");
    }

    public static FacilityLevels facilities() {
        return facilities;
    }

    /** DimensionDataStorage creates a fresh object for both a missing file and a failed read. */
    public abstract static class GuardedSavedData extends SavedData {
        private boolean canReplaceFile;

        protected final void loaded() {
            canReplaceFile = true;
        }

        @Override
        public final void save(File file, HolderLookup.Provider registries) {
            if (!isDirty()) return;
            // Check the actual dimension's file, and only on the first write of a fresh object.
            if (!canReplaceFile && !Files.notExists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                LogUtils.getLogger().error("Preserving unreadable saved data at {}. Changes will not be persisted.", file);
                setDirty(false);
                return;
            }
            super.save(file, registries);
            canReplaceFile = true;
        }
    }

    public static int maxHullBlocks() {
        return ShipServerConfig.MAX_HULL_BLOCKS.get();
    }

    public static boolean isIrisShaderPackInUse() {
        return irisShaderPackInUse.getAsBoolean();
    }

    public static boolean isIrisShadowPass() {
        return irisShadowPass.getAsBoolean();
    }

    public static WorldWrapping worldWrapping() {
        return worldWrapping;
    }

    private static BaseFlowingFluid.Properties fuelProperties() {
        return new BaseFlowingFluid.Properties(FUEL_TYPE, FUEL, FLOWING_FUEL)
                .bucket(FUEL_BUCKET).block(FUEL_BLOCK).slopeFindDistance(4).levelDecreasePerBlock(1)
                .tickRate(5).explosionResistance(100.0F);
    }

    private static DeferredHolder<SoundEvent, SoundEvent> registerShipSound(String path) {
        return SOUNDS.register("ship." + path, SoundEvent::createVariableRangeEvent);
    }

    private static DeferredHolder<SoundEvent, SoundEvent> registerShipSound(String path, float range) {
        return SOUNDS.register("ship." + path, id -> SoundEvent.createFixedRangeEvent(id, range));
    }

    private static DeferredBlock<PartConnectorBlock> registerConnector(String name, PartConnector.Kind kind) {
        var block = BLOCKS.registerBlock(name, properties -> new PartConnectorBlock(properties, kind),
                BlockBehaviour.Properties.of().strength(2.0F));
        registerPartBlockItem(block, 2);
        return block;
    }

    private static ArmorMaterial evaMaterial(List<ArmorMaterial.Layer> layers) {
        return new ArmorMaterial(Map.of(), 0, EVA_EQUIP, () -> Ingredient.EMPTY, layers, 0, 0);
    }

    private static DeferredItem<JetpackItem> registerJetpack(String name, Holder<ArmorMaterial> material) {
        return ITEMS.registerItem(name, properties -> ModList.get().isLoaded("ae2")
                ? AE2Power.jetpack(material, properties) : new JetpackItem(material, properties));
    }

    private static DeferredItem<Item> registerMaterial(String name) {
        return ITEMS.registerItem(name, properties -> new Item(properties) {
            @Override
            public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                PartTooltips.appendDescription(tooltip, name, 1);
            }
        });
    }

    private static void registerPartBlockItem(DeferredBlock<? extends Block> block, int usageLines) {
        ITEMS.registerItem(block.getId().getPath(), properties -> new PartBlockItem(block.get(), properties, usageLines));
    }
}
