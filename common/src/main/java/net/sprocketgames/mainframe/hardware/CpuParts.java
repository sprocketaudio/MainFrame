package net.sprocketgames.mainframe.hardware;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;
import net.sprocketgames.mainframe.runtime.LoadedWorld;

final class CpuParts {
    private CpuParts() {}
    static class Compute extends HardwarePanels.Framed {
        Compute(Properties props) { super(props); registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT,false)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { super.createBlockStateDefinition(b); b.add(BlockStateProperties.LIT); }
    }

    static final class Port extends Block {
        Port(Properties props) { super(props); registerDefaultState(defaultBlockState().setValue(BlockStateProperties.FACING,Direction.NORTH)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(BlockStateProperties.FACING); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            var face=FloorPlacement.facing(ctx);
            return defaultBlockState().setValue(BlockStateProperties.FACING,face);
        }
    }

    static final class Ram extends ConnectedPart {
        static final BooleanProperty ALONG_X = BooleanProperty.create("along_x");
        static final BooleanProperty START = BooleanProperty.create("start");
        static final BooleanProperty END = BooleanProperty.create("end");
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return ModelShapes.outline(state);
        }
        @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return ModelShapes.of(state);
        }
        Ram(Properties props) {
            super(props);
            registerDefaultState(defaultBlockState().setValue(ALONG_X,false).setValue(START,true).setValue(END,true));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(ALONG_X,START,END); }
        @Override protected BlockState initial(BlockPlaceContext ctx) {
            boolean alongX=ctx.getHorizontalDirection().getAxis()==Direction.Axis.X;
            if(ctx.getLevel() instanceof net.minecraft.server.level.ServerLevel world
                    && ctx.getPlayer() instanceof net.minecraft.server.level.ServerPlayer player){
                alongX=placementAxis(world,player,ctx.getClickedPos(),alongX);
            }
            return defaultBlockState().setValue(ALONG_X,alongX);
        }
        @Override protected BlockState connect(BlockState s, Direction face, BlockState n, BlockGetter l, BlockPos pos) {
            var axis=s.getValue(ALONG_X)?Direction.Axis.X:Direction.Axis.Z;
            if(face.getAxis()!=axis)return s;
            boolean joined=n.is(this) && n.getValue(ALONG_X)==s.getValue(ALONG_X);
            return s.setValue(face.getAxisDirection()==Direction.AxisDirection.NEGATIVE?START:END,!joined);
        }
        @Override public void setPlacedBy(net.minecraft.world.level.Level level,BlockPos pos,BlockState state,
                                          net.minecraft.world.entity.LivingEntity placer,net.minecraft.world.item.ItemStack stack) {
            if(!(level instanceof net.minecraft.server.level.ServerLevel world)
                    || !(placer instanceof net.minecraft.server.level.ServerPlayer player))return;
            boolean alongX=state.getValue(ALONG_X);
            for(var face:Direction.Plane.HORIZONTAL){
                if((face.getAxis()==Direction.Axis.X)!=alongX)continue;
                var adjacent=pos.relative(face);
                if(!net.sprocketgames.mainframe.runtime.LoadedWorld.loaded(world,adjacent))continue;
                var neighbor=world.getBlockState(adjacent);
                if(neighbor.is(this) && neighbor.getValue(ALONG_X)!=alongX && canRotate(world,player,adjacent,neighbor))
                    align(world,adjacent,alongX);
            }
        }
        private boolean placementAxis(net.minecraft.server.level.ServerLevel world,net.minecraft.server.level.ServerPlayer player,
                                      BlockPos pos,boolean preferred){
            boolean alongX=preferred;
            int best=0;
            for(var face:Direction.Plane.HORIZONTAL){
                boolean candidate=face.getAxis()==Direction.Axis.X;
                var adjacent=pos.relative(face);
                if(!net.sprocketgames.mainframe.runtime.LoadedWorld.loaded(world,adjacent))continue;
                var neighbor=world.getBlockState(adjacent);
                if(!neighbor.is(this))continue;
                int score=neighbor.getValue(ALONG_X)==candidate?4:canRotate(world,player,adjacent,neighbor)?2:0;
                if(candidate==preferred && score>0)score++;
                if(score>best){best=score;alongX=candidate;}
            }
            return alongX;
        }
        private boolean canRotate(net.minecraft.server.level.ServerLevel world,net.minecraft.server.level.ServerPlayer player,
                                  BlockPos pos,BlockState state){
            if(!net.sprocketgames.mainframe.runtime.AccessPolicy.mayBuild(player,world,pos))return false;
            boolean alongX=state.getValue(ALONG_X);
            var direction=alongX?Direction.EAST:Direction.SOUTH;
            for(var side:new Direction[]{direction,direction.getOpposite()}){
                var adjacent=pos.relative(side);
                if(!net.sprocketgames.mainframe.runtime.LoadedWorld.loaded(world,adjacent))return false;
                var neighbor=world.getBlockState(adjacent);
                if(neighbor.is(this) && neighbor.getValue(ALONG_X)==alongX)return false;
            }
            return true;
        }
        private void align(net.minecraft.server.level.ServerLevel world,BlockPos pos,boolean alongX){
            var state=world.getBlockState(pos).setValue(ALONG_X,alongX).setValue(START,true).setValue(END,true);
            for(var face:Direction.Plane.HORIZONTAL){
                var adjacent=pos.relative(face);
                if(net.sprocketgames.mainframe.runtime.LoadedWorld.loaded(world,adjacent))
                    state=connect(state,face,world.getBlockState(adjacent),world,adjacent);
            }
            world.setBlock(pos,state,Block.UPDATE_ALL);
        }
    }

    abstract static class Pipe extends ConnectedPart {
        // Modes 0-2 retain the original saved physical side values. In modes 3 and 5 each
        // side records hydraulic direction: 0 idle, 1 into the hub, 2 out of it.
        static final int DIRECTIONAL=3,STEAM_FLOW=5;
        // Reserved in every display mode so fluid updates never erase the saved joint.
        static final int CLOSED=3;
        static final IntegerProperty WATER=IntegerProperty.create("water",0,STEAM_FLOW);
        static final IntegerProperty[] SIDES=java.util.Arrays.stream(Direction.values())
                .map(d->IntegerProperty.create(d.getSerializedName(),0,CLOSED)).toArray(IntegerProperty[]::new);
        Pipe(Properties props) {
            super(props.dynamicShape());
            var state=defaultBlockState().setValue(WATER,0);
            for(var side:SIDES)state=state.setValue(side,0);
            registerDefaultState(state);
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(SIDES).add(WATER); }
        @Override protected BlockState connect(BlockState state, Direction face, BlockState neighbor, BlockGetter level, BlockPos adjacent) {
            if (directional(state)){
                if(!neighbor.is(this) && HardwareBlocks.pipeClosed(state,face))
                    return state.setValue(SIDES[face.ordinal()],0);
                return state;
            }
            return physicalSide(state,face,neighbor,level,adjacent);
        }
        private BlockState physicalSide(BlockState state, Direction face, BlockState neighbor, BlockGetter level, BlockPos adjacent) {
            if(neighbor.is(this) && (HardwareBlocks.pipeClosed(state,face) || HardwareBlocks.pipeClosed(neighbor,face.getOpposite())))
                return state.setValue(SIDES[face.ordinal()],CLOSED);
            boolean connected=neighbor.is(this) || net.sprocketgames.mainframe.hardware.power.ReservoirBlock.circulationFace(neighbor,face.getOpposite())
                    || net.sprocketgames.mainframe.hardware.power.ThermalStationBlock.fluidFace(neighbor,face.getOpposite())
                    || net.sprocketgames.mainframe.hardware.power.ThermalStationBlock.fluidFace(neighbor,face) || neighbor.getBlock() instanceof Port &&
                    neighbor.getValue(BlockStateProperties.FACING).getAxis()==face.getAxis();
            int mode=connected?1:neighbor.isFaceSturdy(level,adjacent,face.getOpposite())?2:0;
            return state.setValue(SIDES[face.ordinal()],mode);
        }
        static boolean directional(BlockState state) {
            return state.getBlock() instanceof Pipe && (state.getValue(WATER)==DIRECTIONAL || state.getValue(WATER)==STEAM_FLOW);
        }
        static BlockState housing(BlockGetter world,BlockPos pos,BlockState state) {
            var pipe=(Pipe)state.getBlock();
            var shape=state.setValue(WATER,0);
            for(var face:FACES){
                var adjacent=pos.relative(face);
                if(HardwareBlocks.pipeClosed(state,face))continue;
                // Never request a chunk from a shape query, including while the server drains lighting tasks.
                BlockGetter source=world instanceof net.minecraft.server.level.ServerLevel server
                        ? LoadedWorld.chunk(server,adjacent) : world;
                if(source==null)shape=shape.setValue(SIDES[face.ordinal()],0);
                else shape=pipe.physicalSide(shape,face,source.getBlockState(adjacent),world,adjacent);
            }
            return shape;
        }
        static BlockState water(BlockGetter world,BlockPos pos,BlockState state,int mode,int inward,int outward) {
            if(mode!=DIRECTIONAL && mode!=STEAM_FLOW)return (directional(state)?housing(world,pos,state):state).setValue(WATER,mode);
            var next=state.setValue(WATER,mode);
            for(var face:FACES){
                int bit=1<<face.ordinal();
                if(HardwareBlocks.pipeClosed(state,face))continue;
                next=next.setValue(SIDES[face.ordinal()],(outward&bit)!=0?2:(inward&bit)!=0?1:0);
            }
            return next;
        }
        private static final Direction[] FACES = Direction.values();
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            if(directional(state))state=housing(level,pos,state);
            return ModelShapes.of(state);
        }
    }
}
