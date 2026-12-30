package net.sprocketgames.mainframe.hardware;

import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.runtime.LoadedWorld;

/** Zero is standalone. Formed states encode one plus the six matching neighbours in this assembly. */
public final class HardwarePanels {
    public static final IntegerProperty JOINS = IntegerProperty.create("joins", 0, 64);
    public static final IntegerProperty FAMILY = IntegerProperty.create("family", 0, 4);
    public static final int CPU=1, GRAPHICS=2, POWER=3, ADVANCED_POWER=4;
    private record Site(ServerLevel world, BlockPos pos) {}
    private record Surface(Object owner, Part material, int joins, int family) {}
    private static final Map<Site, Surface> surfaces = new HashMap<>();
    private static final LinkedHashSet<Site> dirty = new LinkedHashSet<>();
    private final Map<Site, Surface> owned = new HashMap<>();

    public static class Framed extends Block {
        public Framed(Properties properties) {
            super(properties.noOcclusion());
            registerDefaultState(defaultBlockState().setValue(JOINS, 0));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(JOINS);
        }
    }

    public static boolean cabinetFrame(Part part) {
        return part != null && (part.battery() || part.powerInput()
                || part == Part.HARDWARE_CASING || part == Part.HARDWARE_INSPECTION_CASING);
    }

    private static boolean packageFrame(Part part) {
        return part == Part.PROCESSOR || part == Part.PARALLEL_UNIT
                || part == Part.GRAPHICS_OUTPUT || part == Part.GRAPHICS_PROCESSOR || part == Part.MATRIX_PROCESSOR
                || part == Part.GRAPHICS_CONTROLLER;
    }

    public static final class Panel extends Block {
        @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return HardwareBlocks.part(state) == Part.GRAPHICS_CAPACITY ? ModelShapes.of(state) : super.getCollisionShape(state, level, pos, context);
        }
        public Panel(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(JOINS, 0).setValue(FAMILY,0));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(JOINS,FAMILY);
        }
    }

    public static final class InspectionWindow extends net.minecraft.world.level.block.TransparentBlock {
        public InspectionWindow(Properties properties) {
            super(properties.noOcclusion());
            registerDefaultState(defaultBlockState().setValue(JOINS, 0).setValue(FAMILY, 0));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(JOINS, FAMILY);
        }
    }

    public void form(ServerLevel world, Map<Pos, Part> parts, int family) {
        clear();
        boolean power = family == POWER || family == ADVANCED_POWER;
        for (var entry : parts.entrySet()) {
            Part kind = entry.getValue();
            if (kind != Part.HARDWARE_CASING && kind != Part.HARDWARE_INSPECTION_CASING && !kind.battery() && kind != Part.GRAPHICS_CAPACITY && !packageFrame(kind)) continue;
            Pos p = entry.getKey();
            int mask = 0;
            for (int side = 0; side < 6; side++) {
                Part neighbor = parts.get(p.relative(side));
                if (neighbor == kind || power && cabinetFrame(kind) && cabinetFrame(neighbor)
                        && (kind.battery() || neighbor.battery() || neighbor.powerInput())
                        || packageFrame(kind) && packageFrame(neighbor)) mask |= 1 << side;
            }
            Site site = new Site(world, new BlockPos(p.x(), p.y(), p.z()));
            Surface surface = new Surface(this, kind, mask + 1, family);
            owned.put(site, surface);
            surfaces.put(site, surface);
            dirty.add(site);
        }
    }

    /** The station survey already knows which faces belong to each validated assembly. */
    public void thermal(ServerLevel world,Map<BlockPos,Integer> masks){
        clear();
        masks.forEach((pos,mask)->{
            var site=new Site(world,pos);
            var surface=new Surface(this,Part.OTHER,mask+1,0);
            owned.put(site,surface);
            surfaces.put(site,surface);
            dirty.add(site);
        });
    }

    public void clear() {
        for (var entry : owned.entrySet()) if (surfaces.remove(entry.getKey(), entry.getValue())) dirty.add(entry.getKey());
        owned.clear();
    }
    public static void loaded(ServerLevel world, BlockPos pos) { dirty.add(new Site(world, pos.immutable())); }
    public static void stateChanged(ServerLevel world, BlockPos pos, BlockState old, BlockState state) {
        if (old.getBlock()!=state.getBlock() || !state.hasProperty(JOINS)) return;
        boolean familyChanged=state.hasProperty(FAMILY) && !state.getValue(FAMILY).equals(old.getValue(FAMILY));
        if (!familyChanged && state.getValue(JOINS).equals(old.getValue(JOINS))) return;
        Site site=new Site(world,pos.immutable());
        Surface surface=surfaces.get(site);
        if (state.getValue(JOINS)!=(surface==null?0:surface.joins)
                || state.hasProperty(FAMILY) && state.getValue(FAMILY)!=(surface==null?0:surface.family)) dirty.add(site);
    }

    static void stopped() { surfaces.clear(); dirty.clear(); }
    static void refresh() {
        for (int i=0; i<256 && !dirty.isEmpty(); i++) {
            Site site = dirty.removeFirst();
            if (!LoadedWorld.loaded(site.world, site.pos)) continue;
            BlockState state = site.world.getBlockState(site.pos);
            if (!state.hasProperty(JOINS)) continue;
            Surface surface = surfaces.get(site);
            int mask = surface != null && surface.material == HardwareBlocks.part(state) ? surface.joins : 0;
            BlockState next=state.setValue(JOINS,mask);
            if (state.hasProperty(FAMILY)) next=next.setValue(FAMILY, mask==0 ? 0 : surface.family);
            if (next!=state) site.world.setBlock(site.pos,next,Block.UPDATE_CLIENTS);
        }
    }
}
