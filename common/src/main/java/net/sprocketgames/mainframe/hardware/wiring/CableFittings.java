package net.sprocketgames.mainframe.hardware.wiring;

import java.util.*;
import net.sprocketgames.mainframe.hardware.ConnectedPart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.*;

/** Passive mounts. Tray neighbours extend the channel, installed routes open the end panels. */
public final class CableFittings {
    private CableFittings(){}
    static final int CAP=0, LINK=1, OPEN=2, SUPPORT=3;
    static final class Clip extends WallFixture implements net.minecraft.world.level.block.EntityBlock {
        static final IntegerProperty COUNT=IntegerProperty.create("clips",1,ClipGrid.MAX);
        static final IntegerProperty LAST=IntegerProperty.create("site",0,ClipGrid.SITES-1);
        Clip(Properties properties){
            super(properties.noOcclusion().dynamicShape().strength(.35f));
            registerDefaultState(defaultBlockState().setValue(COUNT,1).setValue(LAST,5));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
            builder.add(BlockStateProperties.FACING,COUNT,LAST);
        }
        @Override public NativeClips newBlockEntity(BlockPos pos,BlockState state){return new NativeClips(pos,state);}
        @Override public void setPlacedBy(net.minecraft.world.level.Level level,BlockPos pos,BlockState state,
                net.minecraft.world.entity.LivingEntity owner,net.minecraft.world.item.ItemStack item){
            super.setPlacedBy(level,pos,state,owner,item);
            if(level.getBlockEntity(pos) instanceof NativeClips clips)
                clips.change(clips.sites | 1<<state.getValue(LAST));
        }
        @Override protected void tick(BlockState state,ServerLevel world,BlockPos pos,RandomSource random){
            if(world.getBlockEntity(pos) instanceof NativeClips clips)clips.refresh(world,false);
        }
        @Override protected boolean canBeReplaced(BlockState state,BlockPlaceContext context){
            return context.getItemInHand().is(asItem()) && state.getValue(BlockStateProperties.FACING)==context.getClickedFace();
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context){
            var pos=context.getClickedPos();
            var face=context.getClickedFace();
            var support=pos.relative(face.getOpposite());
            if(!context.getLevel().hasChunkAt(support) || !ClipGrid.supported(context.getLevel(),support))return null;
            var existing=context.getLevel().getBlockState(pos);
            boolean adding=existing.getBlock()==this;
            int mask=adding?ClipGrid.mask(context.getLevel(),pos,existing):0;
            int site=ClipGrid.nearest(pos,context.getClickLocation(),face,ClipGrid.MASK);
            if(Integer.bitCount(mask)>=ClipGrid.MAX || (mask & 1<<site)!=0)return null;
            var state=defaultBlockState().setValue(BlockStateProperties.FACING,face);
            return state.setValue(LAST,site).setValue(COUNT,Integer.bitCount(mask)+1);
        }
        @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
            return shape(state,ClipGrid.mask(level,pos,state));
        }
        static VoxelShape shape(BlockState state,int mask){
            var result=Shapes.empty();
            for(int i=0;i<ClipGrid.SITES;i++)if((mask & 1<<i)!=0)
                result=Shapes.or(result,Shapes.create(ClipGrid.bounds(BlockPos.ZERO,state.getValue(BlockStateProperties.FACING),i)));
            return result;
        }
    }

    public static final class Tray extends ConnectedPart {
        private static final Map<Direction,IntegerProperty> SIDE=new EnumMap<>(Direction.class);
        static {for(var face:Direction.values())SIDE.put(face,IntegerProperty.create(face.getSerializedName(),CAP,SUPPORT));}
        private static final VoxelShape[] SHAPES=new VoxelShape[64];
        Tray(Properties properties){super(properties);}

        @Override protected BlockState connect(BlockState state,Direction face,BlockState other,BlockGetter level,BlockPos adjacent){
            return panel(state,face,other,level,adjacent,state.getValue(SIDE.get(face))==OPEN);
        }

        private static BlockState panel(BlockState state,Direction face,BlockState other,BlockGetter level,BlockPos adjacent,boolean wired){
            int side=other.getBlock()==state.getBlock()?LINK:wired?OPEN:
                    other.isFaceSturdy(level,adjacent,face.getOpposite())?SUPPORT:CAP;
            return state.setValue(SIDE.get(face),side);
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
            SIDE.values().forEach(property->builder.add(property));
        }
        @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
            int mask=0;
            for(var face:Direction.values())if(state.getValue(SIDE.get(face))==LINK)mask|=1<<face.ordinal();
            return shape(mask);
        }
        static VoxelShape shape(int mask){
            if(SHAPES[mask]!=null)return SHAPES[mask];
            var result=box(3,4,3,13,12,13);
            for(var d:Direction.values())if((mask & 1<<d.ordinal())!=0){
                result=Shapes.or(result,box(d==Direction.WEST?0:3,d==Direction.DOWN?0:4,d==Direction.NORTH?0:3,
                        d==Direction.EAST?16:13,d==Direction.UP?16:12,d==Direction.SOUTH?16:13));
            }
            return SHAPES[mask]=result;
        }
        @Override protected void tick(BlockState state,ServerLevel world,BlockPos pos,RandomSource random){
            updatePanels(world,pos,state);
        }
        static void updatePanels(ServerLevel world,BlockPos pos,BlockState state){
            int openings=0;
            for(var lead:NativeWireData.at(world).leadsAt(pos))
                if(lead.path()!=null)openings|=lead.path().openings.getOrDefault(pos,0);
            var next=state;
            boolean open=false;
            for(var face:Direction.values()){
                var neighbour=pos.relative(face);
                if(!CableTerrain.loaded(world,neighbour)){
                    open=true;
                    continue;
                }
                next=panel(next,face,world.getBlockState(neighbour),world,neighbour,(openings & 1<<face.ordinal())!=0);
                open|=next.getValue(SIDE.get(face))==OPEN;
            }
            if(next!=state)world.setBlock(pos,next,Block.UPDATE_CLIENTS);
            // An endpoint can be disconnected while this chunk is unloaded.
            if(open)world.scheduleTick(pos,state.getBlock(),60);
        }
    }

    static void refresh(ServerLevel world,BlockPos pos){
        if(CableTerrain.loaded(world,pos) && world.getBlockState(pos).getBlock() instanceof Tray tray)
            world.scheduleTick(pos,tray,1);
    }
    static void changed(ServerLevel world,BlockPos pos,BlockState old,BlockState state,WireMap data){
        if(old==state)return;
        if(old.getBlock() instanceof Tray || state.getBlock() instanceof Tray){
            refresh(world,pos);
            for(var face:Direction.values())refresh(world,pos.relative(face));
        }
        if(old.getBlock() instanceof Tray || old.getBlock() instanceof Clip){
            for(var lead:List.copyOf(data.leadsAt(pos))){
                if(lead.path()==null)continue;
                var code=lead.path().guides.get(pos);
                if(code!=null && !ClipGrid.mounted(world,pos,state,code))Wiring.detach(world,pos,lead);
            }
        }
    }
}
