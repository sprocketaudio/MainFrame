package net.sprocketgames.mainframe.manufacturing;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.sprocketgames.mainframe.hardware.ModelShapes;

/** Visual geometry only. A null result leaves Minecraft's normal highlight in place. */
final class SelectionOutline {
    private SelectionOutline() {}

    static VoxelShape detail(BlockState state) {
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!id.getNamespace().equals("mainframe")) return null;
        return switch (id.getPath()) {
            case "industrial_press" -> FabricationShapes.pressFrame(state.getValue(BlockStateProperties.HORIZONTAL_FACING));
            case "laser_fabricator" -> FabricationShapes.shape(MachineKind.LASER, state.getValue(BlockStateProperties.HORIZONTAL_FACING));
            case "mineral_extractor" -> ModelShapes.stationaryOutline(state);
            case "antenna_element", "quantum_antenna", "ram", "dense_ram", "graphics_capacity", "cooling_fin",
                    "thermoelectric_cell", "thermoelectric_controller", "thermoelectric_output",
                    "resource_interface", "induction_furnace", "material_synthesiser", "bio_synthesiser",
                    "device_dock", "software_expansion_bay", "terminal" -> ModelShapes.of(state);
            default -> null;
        };
    }
}
