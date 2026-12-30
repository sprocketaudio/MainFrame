package net.sprocketgames.mainframe.hardware;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.sprocketgames.mainframe.runtime.WiredNetwork.Node;

public final class NetworkHardware {
    private static final Map<Block,Node> BLOCKS=new LinkedHashMap<>();
    private NetworkHardware() {}
    private static class PeripheralHousing extends CpuControlBlock {
        PeripheralHousing(Properties props){super(props.noOcclusion());}
        @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block,net.minecraft.world.level.block.state.BlockState> builder){
            builder.add(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
        }
        @Override public net.minecraft.world.level.block.state.BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context){
            return defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,context.getHorizontalDirection().getOpposite());
        }
        @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(net.minecraft.world.level.block.state.BlockState state,net.minecraft.world.level.BlockGetter level,
                net.minecraft.core.BlockPos pos,net.minecraft.world.phys.shapes.CollisionContext context){
            return ModelShapes.outline(state);
        }
        @Override protected net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(net.minecraft.world.level.block.state.BlockState state,net.minecraft.world.level.BlockGetter level,
                net.minecraft.core.BlockPos pos,net.minecraft.world.phys.shapes.CollisionContext context){
            return ModelShapes.of(state);
        }
    }
    static class BayHousing extends PeripheralHousing implements MachineMenu {
        BayHousing(Properties props){super(props);}
        @Override public void openMachineMenu(net.minecraft.world.level.block.state.BlockState state,
                net.minecraft.server.level.ServerLevel server,net.minecraft.core.BlockPos pos,net.minecraft.server.level.ServerPlayer actor){
            net.sprocketgames.mainframe.software.SoftwareBay.open(server,pos,actor);
        }
    }
    static void register(BiConsumer<String,Function<BlockBehaviour.Properties,Block>> registrar) {
        register(registrar,"simulation_network_port",Node.MACHINE);
        register(registrar,"recall_pad",Node.MACHINE);
        register(registrar,"device_dock",Node.MACHINE);
        register(registrar,"software_expansion_bay",Node.MACHINE);
        register(registrar,"group_hub",Node.HUB);
        register(registrar,"wireless_access_point",Node.EMPTY);
        register(registrar,"network_router",Node.ROUTER);
        register(registrar,"wireless_bridge",Node.BRIDGE);
        register(registrar,"quantum_bridge",Node.EMPTY);
    }
    private static void register(BiConsumer<String,Function<BlockBehaviour.Properties,Block>> registrar,String id, Node node) {
        registrar.accept(id,properties->{
            var block=switch (node) {
                case BRIDGE, ROUTER -> CpuPlatform.socketHousing(properties);
                case HUB -> new net.sprocketgames.mainframe.hardware.wiring.BroadcastHubBlock(properties,CpuPlatform::create);
                default -> switch(id){
                    case "recall_pad" -> new RecallPad(properties);
                    case "device_dock" -> new PeripheralHousing(properties);
                    case "software_expansion_bay" -> CpuPlatform.bayHousing(properties);
                    default -> new CpuControlBlock(properties);
                };
            };
            BLOCKS.put(block,node);
            return block;
        });
    }
    static java.util.Collection<Block> entityBlocks(){ return BLOCKS.keySet(); }
    public static Node kind(Block block){return BLOCKS.getOrDefault(block,Node.EMPTY);}
    public static boolean retired(String id){return id.equals("wireless_access_point") || id.equals("quantum_bridge");}
}
