package net.sprocketgames.mainframe;

import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class Geology {
    private static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, "mainframe");
    private static final DeferredRegister<PlacementModifierType<?>> PLACEMENTS =
            DeferredRegister.create(Registries.PLACEMENT_MODIFIER_TYPE, "mainframe");
    static final Supplier<PlacementModifierType<NullQuartzSpacing>> NULL_QUARTZ_SPACING =
            PLACEMENTS.register("null_quartz_spacing", () -> () -> NullQuartzSpacing.CODEC);
    private static Block palestone, silverspar, cinderstone, cinderglass;

    private Geology() {}

    public static void register(IEventBus bus, BiConsumer<String,Function<Block.Properties,Block>> blocks,
                                DeferredRegister.Items items, NullQuartzGeode.ClusterFactory crystals) {
        blocks.accept("palestone", p -> palestone = new Block(p.strength(1.5f,6).requiresCorrectToolForDrops()));
        blocks.accept("silverspar_deposit", p -> silverspar = new Block(p.strength(3,6).requiresCorrectToolForDrops()));
        blocks.accept("cinderstone", p -> cinderstone = new Block(p.strength(1.5f,6).requiresCorrectToolForDrops()));
        blocks.accept("cinderglass_deposit", p -> cinderglass = new Block(p.strength(3,6).requiresCorrectToolForDrops()));
        blocks.accept("deepslate_amethyst_ore", p -> new Block(p.strength(4.5f,3).requiresCorrectToolForDrops().sound(net.minecraft.world.level.block.SoundType.DEEPSLATE)));
        blocks.accept("prismarine_ore", p -> new Block(p.strength(3,3).requiresCorrectToolForDrops().sound(net.minecraft.world.level.block.SoundType.STONE)));
        blocks.accept("prismarine_crystal_ore", p -> new Block(p.strength(3,3).requiresCorrectToolForDrops().sound(net.minecraft.world.level.block.SoundType.STONE)));
        blocks.accept("glowstone_ore", p -> new Block(p.strength(3,3).requiresCorrectToolForDrops().sound(net.minecraft.world.level.block.SoundType.STONE)));
        blocks.accept("null_quartz_ore", p -> new Block(p.strength(4.5f,3).requiresCorrectToolForDrops().sound(net.minecraft.world.level.block.SoundType.AMETHYST)));
        NullQuartzGeode.register(blocks,crystals);
        for (var name : new String[]{"mineral_flux","silverspar","cinderglass","null_quartz"})
            items.registerSimpleItem(name);
        items.registerItem("cinder_salts", CinderSaltsItem::new);
        FEATURES.register("palestone_formation", () -> new Formation(false));
        FEATURES.register("palestone_outcrop", CaveOutcrop::new);
        FEATURES.register("cinderstone_formation", () -> new Formation(true));
        FEATURES.register("null_quartz_geode", NullQuartzGeode::new);
        FEATURES.register(bus);
        PLACEMENTS.register(bus);
    }

    private static final class CaveOutcrop extends Feature<NoneFeatureConfiguration> {

        CaveOutcrop() {
            super(NoneFeatureConfiguration.CODEC);
        }

        @Override
        public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
            var level = context.level();
            var random = context.random();
            var origin = context.origin();

            BlockPos center = null;

            for (int i = 0; i < 40; i++) {
                var candidate = origin.offset(
                    random.nextInt(11) - 5,
                    random.nextInt(9) - 4,
                    random.nextInt(11) - 5
                );

                if (!exposedRock(level, candidate)) continue;

                if (level.getHeight(
                        Heightmap.Types.OCEAN_FLOOR_WG,
                        candidate.getX(),
                        candidate.getZ()
                    ) < candidate.getY() + 10) continue;

                center = candidate;
                break;
            }

            if (center == null) return false;

            int placed = 0;

            for (int x = -2; x <= 2; x++) {
            for (int y = -1; y <= 1; y++) {
                    for (int z = -2; z <= 2; z++) {
                        if (x*x + y*y*2 + z*z > 4) continue;

                        var pos = center.offset(x, y, z);

                        if (exposedRock(level, pos)
                            && level.setBlock(
                                pos, palestone.defaultBlockState(), 2
                            )) {
                            placed++;
                        }
                    }
                }
            }

            return placed > 0;
        }

        private boolean exposedRock(
            net.minecraft.world.level.WorldGenLevel level,
            BlockPos pos
        ) {
            if (!level.ensureCanWrite(pos)) return false;

            var state = level.getBlockState(pos);

            if (!state.is(BlockTags.STONE_ORE_REPLACEABLES)
                && !state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)) {
                return false;
            }

            for (var side : Direction.values()) {
                if (level.getBlockState(pos.relative(side)).isAir()) {
                    return true;
                }
            }

            return false;
        }
    }

    private static final class Formation extends Feature<NoneFeatureConfiguration> {
        private final boolean nether;

        Formation(boolean nether) {
            super(NoneFeatureConfiguration.CODEC);
            this.nether=nether;
        }

        @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
            var level=context.level();
            var random=context.random();
            var origin=context.origin();
            var center=origin;
            if (nether) {
                center=null;
                for (int i=0;i<20;i++) {
                    var candidate=origin.offset(random.nextInt(11)-5,random.nextInt(5)-2,random.nextInt(11)-5);
                    if (!level.ensureCanWrite(candidate) || !replaceable(level.getBlockState(candidate))) continue;
                    for (var side:Direction.Plane.HORIZONTAL) {
                        var shore=candidate.relative(side);
                        if (level.getFluidState(shore).is(FluidTags.LAVA)
                                && level.getFluidState(shore.relative(side)).is(FluidTags.LAVA)
                                && level.getFluidState(shore.above()).isEmpty()) {
                            center=candidate;
                            break;
                        }
                    }
                    if (center!=null) break;
                }
                if (center==null) return false;
            } else {
                center = null;

                    for (int i = 0; i < 5; i++) {
                        var candidate = i == 0 ? origin : origin.offset(
                        random.nextInt(11) - 5,
                        0,
                        random.nextInt(11) - 5
                    );

                    if (!level.ensureCanWrite(candidate)) continue;
                    if (!replaceable(level.getBlockState(candidate))) continue;

                    if (level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG,
                            candidate.getX(), candidate.getZ())
                            < candidate.getY() + 10) continue;

                    center = candidate;
                    break;
                }

                if (center == null) return false;
            }

            var host=(nether?cinderstone:palestone).defaultBlockState();
            var rare=(nether?cinderglass:silverspar).defaultBlockState();
            int rx = nether ? 6+random.nextInt(3) : 3+random.nextInt(2);
            int ry = nether ? 3 : 2;
            int rz = nether ? 5+random.nextInt(4) : 3+random.nextInt(2);
            var embedded=new java.util.ArrayList<BlockPos>();
            int placed=0;
            for (int x=-rx;x<=rx;x++) for (int y=-ry;y<=ry;y++) for (int z=-rz;z<=rz;z++) {
                double distance=x*x/(double)(rx*rx)+y*y/(double)(ry*ry)+z*z/(double)(rz*rz);
                if (distance > .85 + random.nextDouble()*.25) continue;
                var pos=center.offset(x,y,z);
                if (!level.ensureCanWrite(pos) || !replaceable(level.getBlockState(pos))) continue;
                if (level.setBlock(pos,host,2)) {
                    placed++;
                    if (distance<.72) embedded.add(pos);
                }
            }
            int budget = nether ? Math.min(3,placed/65) : Math.min(6,placed/16);
            for (int i=0;i<(nether?18:48) && budget>0 && !embedded.isEmpty();i++) {
                var pos=embedded.remove(random.nextInt(embedded.size()));
                boolean enclosed=true;
                for (var side:Direction.values()) if (!level.getBlockState(pos.relative(side)).is(host.getBlock())) {
                    enclosed=false;
                    break;
                }
                if (enclosed && level.setBlock(pos,rare,2)) budget--;
            }
            return placed>0;
        }

        private boolean replaceable(BlockState state) {
            return nether ? state.is(Blocks.NETHERRACK) || state.is(Blocks.BASALT) || state.is(Blocks.BLACKSTONE)
                    : state.is(BlockTags.STONE_ORE_REPLACEABLES) || state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES);
        }
    }
}
