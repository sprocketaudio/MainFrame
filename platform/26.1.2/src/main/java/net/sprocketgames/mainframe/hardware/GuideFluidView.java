package net.sprocketgames.mainframe.hardware;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;

/** Read-only neighbourhood for vanilla fluid tessellation. */
final class GuideFluidView implements BlockAndTintGetter {
    private final Map<BlockPos,BlockState> states;
    private final int height;
    private final Biome tintBiome;

    GuideFluidView(Map<BlockPos,BlockState> states,int height){
        this.states=states;
        this.height=height;
        var client=Minecraft.getInstance();
        tintBiome=client.level==null || client.player==null ? null : client.level.getBiome(client.player.blockPosition()).value();
    }

    public BlockState getBlockState(BlockPos pos){return states.getOrDefault(pos,Blocks.AIR.defaultBlockState());}
    public net.minecraft.world.level.material.FluidState getFluidState(BlockPos pos){return getBlockState(pos).getFluidState();}
    public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos pos){return null;}
    public int getHeight(){return height;}
    public int getMinY(){return 0;}
    public int getBlockTint(BlockPos pos,ColorResolver resolver){
        return tintBiome==null?0x3f76e4:resolver.getColor(tintBiome,pos.getX(),pos.getZ());
    }
    public int getBrightness(LightLayer layer,BlockPos pos){return 15;}
    public int getRawBrightness(BlockPos pos,int darkness){return 15;}
    public LevelLightEngine getLightEngine(){return BlockAndTintGetter.EMPTY.getLightEngine();}
    public net.minecraft.world.level.CardinalLighting cardinalLighting(){return net.minecraft.world.level.CardinalLighting.DEFAULT;}
}
