package net.sprocketgames.mainframe;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AmethystBlock;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BuddingAmethystBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.sprocketgames.mainframe.NullQuartzShape.Cell;
import net.sprocketgames.mainframe.NullQuartzShape.Layer;

public final class NullQuartzGeode extends Feature<NoneFeatureConfiguration> {
    private static final Direction[] FACES=Direction.values();
    private static final Direction[] SIDES={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
    private static final int SITE_PROBES=16;
    private static final int MIN_COVER=2, MAX_COVER=8;
    private static final Block[] STAGES=new Block[4];
    private static final int MATURE_STAGE=STAGES.length-1;
    private static Block lining, budding;

    @FunctionalInterface
    public interface ClusterFactory {
        Block create(float height,float width,Block.Properties properties);
    }

    NullQuartzGeode(){super(NoneFeatureConfiguration.CODEC);}

    static void register(BiConsumer<String,Function<Block.Properties,Block>> blocks, ClusterFactory crystals){
        blocks.accept("null_quartz_block",p->lining=new AmethystBlock(quartz(p)));
        blocks.accept("budding_null_quartz",p->budding=new Budding(quartz(p).randomTicks().pushReaction(PushReaction.DESTROY)));
        registerStage(blocks,crystals,"small_null_quartz_bud",0,4,6,2,SoundType.SMALL_AMETHYST_BUD);
        registerStage(blocks,crystals,"medium_null_quartz_bud",1,6,8,3,SoundType.MEDIUM_AMETHYST_BUD);
        registerStage(blocks,crystals,"large_null_quartz_bud",2,8,8,4,SoundType.LARGE_AMETHYST_BUD);
        registerStage(blocks,crystals,"null_quartz_cluster",MATURE_STAGE,10,10,6,SoundType.AMETHYST_CLUSTER);
    }

    private static Block.Properties quartz(Block.Properties p){
        return p.mapColor(MapColor.COLOR_PURPLE).strength(1.5f).sound(SoundType.AMETHYST).requiresCorrectToolForDrops();
    }

    private static void registerStage(BiConsumer<String,Function<Block.Properties,Block>> blocks,ClusterFactory crystals,
                                      String name,int stage,float height,float width,int light,SoundType sound){
        blocks.accept(name,p->STAGES[stage]=crystals.create(height,width,p.mapColor(MapColor.COLOR_PURPLE).strength(1.5f)
                .forceSolidOn().noOcclusion().sound(sound).lightLevel(state->light).pushReaction(PushReaction.DESTROY)));
    }

    private static BlockState crystal(int stage,Direction facing,boolean waterlogged){
        return STAGES[stage].defaultBlockState().setValue(AmethystClusterBlock.FACING,facing)
                .setValue(AmethystClusterBlock.WATERLOGGED,waterlogged);
    }

    public static final class Budding extends AmethystBlock {
        public static final MapCodec<Budding> CODEC=simpleCodec(Budding::new);

        public Budding(Properties properties){super(properties);}

        @Override public MapCodec<Budding> codec(){return CODEC;}

        @Override protected void randomTick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random){
            if(random.nextInt(BuddingAmethystBlock.GROWTH_CHANCE)!=0)return;
            var facing=FACES[random.nextInt(FACES.length)];
            var target=pos.relative(facing);
            if(!level.hasChunkAt(target))return;
            var current=level.getBlockState(target);
            boolean water=current.getFluidState().getType()==Fluids.WATER;
            if(BuddingAmethystBlock.canClusterGrowAtState(current)){
                level.setBlockAndUpdate(target,crystal(0,facing,water));
                return;
            }
            for(int stage=0;stage<STAGES.length-1;stage++){
                if(current.is(STAGES[stage]) && current.getValue(AmethystClusterBlock.FACING)==facing){
                    level.setBlockAndUpdate(target,crystal(stage+1,facing,water));
                    return;
                }
            }
        }
    }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context){
        var random=context.random();
        boolean open=random.nextInt(4)!=0;
        var origin=context.origin();
        var level=context.level();
        int chunkX=origin.getX() & ~15, chunkZ=origin.getZ() & ~15;
        for(int attempt=0;attempt<SITE_PROBES;attempt++){
            // Keep the complete replacement volume in the chunk being generated.
            int radius=NullQuartzShape.MIN_RADIUS+random.nextInt(NullQuartzShape.MAX_RADIUS-NullQuartzShape.MIN_RADIUS+1);
            int x=chunkX+radius+random.nextInt(16-2*radius), z=chunkZ+radius+random.nextInt(16-2*radius);
            int surface=level.getHeight(Heightmap.Types.WORLD_SURFACE_WG,x,z);
            int first=random.nextInt(SIDES.length);
            var highest=new BlockPos(x,surface-1-radius-MIN_COVER,z);
            if(level.isOutsideBuildHeight(highest.below(radius+1)))continue;
            for(int i=0;i<SIDES.length;i++){
                var face=SIDES[(first+i)%SIDES.length];
                // Reject overhangs as well as flat ground before inspecting the shell.
                var rim=highest.relative(face,radius+1);
                if(!level.hasChunkAt(rim))continue;
                int edge=level.getHeight(Heightmap.Types.WORLD_SURFACE_WG,rim.getX(),rim.getZ());
                int lowest=Math.max(edge,surface-1-radius-MAX_COVER);
                for(int y=highest.getY();y>=lowest;y--){
                    var center=new BlockPos(x,y,z);
                    if(level.isOutsideBuildHeight(center.below(radius+1)))break;
                    if(!level.getBlockState(center.relative(face,radius-1)).isAir()
                            || !level.getBlockState(center.below(radius+1)).is(Blocks.END_STONE)
                            || !level.getBlockState(center.above(radius+1)).is(Blocks.END_STONE)
                            || !level.getBlockState(center.above(radius+MIN_COVER)).is(Blocks.END_STONE)
                            || !level.getBlockState(center).is(Blocks.END_STONE)
                            || !openAir(level,center.relative(face,radius+1),face))continue;
                    var shape=NullQuartzShape.sphere(radius);
                    var projection=inspectHost(level,center,shape,radius);
                    if(projection==null)continue;
                    var fracture=open?NullQuartzShape.fracture(radius,face.getStepX(),face.getStepY(),face.getStepZ(),
                            random.nextDouble()*.44-.22,12+random.nextInt(22)):Set.<Cell>of();
                    if(open && !opensFromOutside(level,center,radius,face,projection,fracture))continue;
                    if(generate(level,random,center,radius,shape,fracture))return true;
                }
            }
        }
        return false;
    }

    private static boolean openAir(WorldGenLevel level,BlockPos first,Direction outward){
        for(int step=0;step<4;step++){
            var pos=first.relative(outward,step);
            if(!level.hasChunkAt(pos) || !level.getBlockState(pos).isAir())return false;
        }
        return true;
    }

    private static Set<Cell> inspectHost(WorldGenLevel level,BlockPos center,List<Cell> shape,int radius){
        var exposed=new HashSet<Cell>();
        for(var cell:shape){
            var pos=at(center,cell);
            if(level.isOutsideBuildHeight(pos) || !level.ensureCanWrite(pos))return null;
            var rock=level.getBlockState(pos);
            if(!rock.is(Blocks.END_STONE)){
                boolean centralColumn=cell.x()==0 && cell.z()==0;
                boolean crown=cell.y()>=radius-1 && Math.abs(cell.x())+Math.abs(cell.z())<=1;
                if(!rock.isAir() || centralColumn || crown)return null;
                exposed.add(cell);
                if(exposed.size()*5>shape.size()*2)return null;
            }
        }
        return exposed.size()*10>=shape.size()?exposed:null;
    }

    private static boolean opensFromOutside(WorldGenLevel level,BlockPos center,int radius,Direction outward,
                                            Set<Cell> projection,Set<Cell> fracture){
        for(var cell:fracture){
            if(cell.layer()!=Layer.OUTER || !projection.contains(cell))continue;
            int x=cell.x()+outward.getStepX(), y=cell.y()+outward.getStepY(), z=cell.z()+outward.getStepZ();
            if(x*x+y*y+z*z>radius*radius && openAir(level,center.offset(x,y,z),outward))return true;
        }
        return false;
    }

    private record Seed(BlockPos root,BlockPos tip,Direction facing) {}
    private record Crystal(Seed site,int stage) {}

    private static boolean generate(WorldGenLevel level,RandomSource random,BlockPos center,int radius,
                                    List<Cell> shape,Set<Cell> fracture){
        var liningPositions=new ArrayList<BlockPos>();
        var cavity=new HashSet<BlockPos>();
        for(var cell:shape){
            if(fracture.contains(cell))continue;
            if(cell.layer()==Layer.CAVITY)cavity.add(at(center,cell));
            if(cell.layer()==Layer.LINING)liningPositions.add(at(center,cell));
        }
        var sites=new ArrayList<Seed>();
        for(var pos:liningPositions)for(var face:FACES){
            var tip=pos.relative(face);
            if(cavity.contains(tip))sites.add(new Seed(pos,tip,face));
        }
        var crystals=new ArrayList<Crystal>();
        if(!addCrystal(sites,crystals,random,MATURE_STAGE,face->face==Direction.DOWN))return false;
        int wallClusters=radius>=6?3:2;
        for(int i=0;i<wallClusters;i++){
            if(!addCrystal(sites,crystals,random,MATURE_STAGE,face->face.getAxis().isHorizontal()))return false;
        }
        for(int stage=0;stage<MATURE_STAGE;stage++){
            if(!addCrystal(sites,crystals,random,stage,face->true))return false;
        }

        var roots=new HashSet<BlockPos>();
        var tips=new HashSet<BlockPos>();
        for(var crystal:crystals){
            roots.add(crystal.site().root());
            tips.add(crystal.site().tip());
        }
        for(var site:sites){
            if(random.nextInt(5)==0 && roots.add(site.root()) && random.nextInt(3)==0 && tips.add(site.tip())){
                crystals.add(new Crystal(site,random.nextInt(MATURE_STAGE)));
            }
        }

        for(var cell:shape){
            var pos=at(center,cell);
            var block=fracture.contains(cell)?Blocks.AIR:switch(cell.layer()){
                case OUTER -> Blocks.OBSIDIAN;
                case LINING -> roots.contains(pos)?budding:lining;
                case CAVITY -> Blocks.AIR;
            };
            level.setBlock(pos,block.defaultBlockState(),Block.UPDATE_CLIENTS);
        }
        for(var placement:crystals){
            var site=placement.site();
            level.setBlock(site.tip(),crystal(placement.stage(),site.facing(),false),Block.UPDATE_CLIENTS);
        }
        return true;
    }

    private static boolean addCrystal(List<Seed> sites,List<Crystal> crystals,RandomSource random,int stage,
                                      Predicate<Direction> surface){
        var eligible=sites.stream().filter(site->surface.test(site.facing())).toList();
        if(eligible.isEmpty())return false;
        var selected=eligible.get(random.nextInt(eligible.size()));
        crystals.add(new Crystal(selected,stage));
        sites.removeIf(site->site.root().equals(selected.root()) || site.tip().equals(selected.tip()));
        return true;
    }

    private static BlockPos at(BlockPos center,Cell cell){return center.offset(cell.x(),cell.y(),cell.z());}
}
