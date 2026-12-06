package net.sprocketgames.mainframe.hardware.power;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.core.PowerAssembly;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.hardware.HardwarePanels;
import net.sprocketgames.mainframe.runtime.LoadedWorld;

/** Physical assemblies can form and accept FE before there is a working motherboard. */
public final class SupplyNetwork {
    private record Chunk(ServerLevel world, int x, int z) {}
    private record At(ServerLevel world, BlockPos pos) {}
    private static final Map<Chunk, Set<Group>> watching = new HashMap<>();
    private static final Set<At> changedPorts = new HashSet<>();
    private static final LinkedHashSet<At> dirty = new LinkedHashSet<>();

    static final class Group {
        final HardwarePanels panels = new HardwarePanels();
        final PowerAssembly shape;
        final PowerNode controller;
        final List<PowerNode> batteries;
        final List<PowerNode> inputs;
        final Set<BlockPos> observed = new HashSet<>();
        final Set<Chunk> chunks = new HashSet<>();
        final ServerLevel world;
        final PowerNode start;
        private boolean invalidated;

        Group(ServerLevel world, PowerNode start) {
            this.world = world;
            this.start = start;
            var p = start.getBlockPos();
            shape = PowerAssembly.inspect(new Pos(p.getX(), p.getY(), p.getZ()), point -> {
                var pos = block(point);
                observed.add(pos);
                return LoadedWorld.loaded(world, pos) ? HardwareBlocks.part(world.getBlockState(pos)) : Part.INACCESSIBLE;
            }, point -> previous(world,point));
            controller = node(world, shape.controller());
            var ports = new ArrayList<PowerNode>();
            for (var point : shape.inputs()) {
                PowerNode port = node(world, point);
                if (port != null) ports.add(port);
            }
            inputs = List.copyOf(ports);
            var banks = new ArrayList<PowerNode>();
            for (var point : shape.batteries()) {
                PowerNode bank = node(world, point);
                if (bank != null) banks.add(bank);
            }
            batteries = List.copyOf(banks);
            for (BlockPos pos : observed) {
                var chunk = new Chunk(world, pos.getX() >> 4, pos.getZ() >> 4);
                if (chunks.add(chunk)) watching.computeIfAbsent(chunk, k -> new HashSet<>()).add(this);
            }
            if (formed()) {
                controller.remember(shape);
                if (invalidated) return;
                var materials = new HashMap<Pos,Part>();
                for (var point : shape.members()) materials.put(point, HardwareBlocks.part(world.getBlockState(block(point))));
                panels.form(world, materials, controller.role() == Part.ADVANCED_POWER_CONTROLLER
                        ? HardwarePanels.ADVANCED_POWER : HardwarePanels.POWER);
            }
            if (invalidated) {
                panels.clear();
                return;
            }
            start.group = this;
            if (shape.members().contains(new Pos(p.getX(),p.getY(),p.getZ()))) {
                if (controller != null) controller.group = this;
                for (var bank : batteries) bank.group = this;
                for (var input : inputs) {
                    input.group = this;
                    portChanged(world,input.getBlockPos());
                }
            }
        }

        boolean formed() { return !invalidated && shape.formed() && controller != null && batteries.size() == shape.batteries().size() && inputs.size() == shape.inputs().size(); }

        int storage(boolean maximum) {
            int total = maximum ? controller.capacity() : controller.stored();
            for (PowerNode bank : batteries) total += maximum ? bank.capacity() : bank.stored();
            return total;
        }

        boolean permits(UUID actor) {
            if (!formed() || !controller.permits(actor)) return false;
            for (var bank : batteries) if (!bank.permits(actor)) return false;
            for (var input : inputs) if (!input.permits(actor)) return false;
            for (var face : Direction.values()) {
                if ((shape.poles() & (1 << face.ordinal())) != 0
                        && !net.sprocketgames.mainframe.runtime.AccessPolicy.allowed(world, controller.getBlockPos().relative(face), actor)) return false;
            }
            return true;
        }

        void invalidate() {
            if (invalidated) return;
            invalidated = true;
            for (var chunk : chunks) {
                var groups = watching.get(chunk);
                groups.remove(this);
                if (groups.isEmpty()) watching.remove(chunk);
            }
            release(start);
            if (controller != null) {
                release(controller);
                for (var face : Direction.values()) queue(world, controller.getBlockPos().relative(face));
            }
            for (var bank : batteries) release(bank);
            for (var input : inputs) {
                release(input);
                portChanged(world,input.getBlockPos());
            }
            panels.clear();
        }
        private void release(PowerNode node) {
            if (node.group == this) node.group = null;
            queue(world, node.getBlockPos());
        }
    }

    private SupplyNetwork() {}
    private static BlockPos block(Pos p) { return new BlockPos(p.x(), p.y(), p.z()); }
    private static PowerNode node(ServerLevel world, Pos p) {
        return p != null && LoadedWorld.blockEntity(world, block(p)) instanceof PowerNode n ? n : null;
    }
    public static PowerAssembly.Bounds previous(ServerLevel world, Pos pos) {
        var core = node(world,pos);
        return core == null ? null : core.cabinet;
    }
    static Group group(PowerNode node) {
        return node.group != null ? node.group : new Group((ServerLevel) node.getLevel(), node);
    }
    static void queue(ServerLevel world, BlockPos pos) { dirty.add(new At(world, pos.immutable())); }

    private static void portChanged(ServerLevel world, BlockPos pos) {
        var at = new At(world,pos.immutable());
        changedPorts.add(at);
        dirty.add(at);
    }

    public static void changed(ServerLevel world, BlockPos pos, BlockState old, BlockState state) {
        if (old.getBlock() == state.getBlock() || !part(old) && !part(state)) return;
        var groups = watching.get(new Chunk(world, pos.getX() >> 4, pos.getZ() >> 4));
        if (groups != null) for (var group : List.copyOf(groups))
            if (group.observed.contains(pos)) group.invalidate();
        queue(world, pos);
        for (var side : Direction.values()) queue(world, pos.relative(side));
    }
    private static boolean part(BlockState state) {
        return PowerAssembly.material(HardwareBlocks.part(state)) || HardwareBlocks.part(state).cpu() || net.sprocketgames.mainframe.core.GraphicsCard.electronic(HardwareBlocks.part(state));
    }
    private static void chunks(ChunkEvent event) {
        if (!(event.getLevel() instanceof ServerLevel world)) return;
        var chunk = event.getChunk().getPos();
        var groups = watching.get(new Chunk(world, chunk.getMinBlockX() >> 4, chunk.getMinBlockZ() >> 4));
        if (groups != null) for (var group : List.copyOf(groups)) group.invalidate();
    }
    static void install() {
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load e) -> chunks(e));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload e) -> chunks(e));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { watching.clear(); dirty.clear(); changedPorts.clear(); });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            for (int i = 0; i < 96 && !dirty.isEmpty(); i++) {
                var at = dirty.removeFirst();
                refresh(at.world, at.pos);
                if (changedPorts.remove(at) && LoadedWorld.loaded(at.world,at.pos)) at.world.invalidateCapabilities(at.pos);
            }
        });
    }
    private static void refresh(ServerLevel world, BlockPos p) {
        if (!LoadedWorld.loaded(world, p)) return;
        var state = world.getBlockState(p);
        var next = state;
        if (state.getBlock() instanceof SupplyBlock && LoadedWorld.blockEntity(world, p) instanceof PowerNode node) {
            var g = group(node);
            next = state.setValue(BlockStateProperties.LIT, g.formed() && node.stored() > 0);
            if (node.role().powerInput()) {
                int sockets = node.exposedFaces(g);
                boolean charged = g.formed() && (g.controller.stored() > 0 || g.batteries.stream().anyMatch(bank -> bank.stored() > 0));
                next = next.setValue(BlockStateProperties.LIT, charged);
                for (var entry : SupplyBlock.Input.FACES.entrySet()) {
                    Direction side = entry.getKey();
                    var face = SupplyBlock.Input.Face.SOCKET;
                    if (sockets != 0 && (sockets & (1 << side.ordinal())) == 0) {
                        // Every inward neighbour of a formed, filled cuboid is an owned member.
                        Part adjacent = HardwareBlocks.part(world.getBlockState(p.relative(side)));
                        face = HardwarePanels.cabinetFrame(adjacent) ? SupplyBlock.Input.Face.JOINED : SupplyBlock.Input.Face.CLOSED;
                    }
                    next = next.setValue(entry.getValue(), face);
                }
            }
            if (node.role().powerController()) for (var side : Direction.values()) {
                var pole = p.relative(side);
                if (LoadedWorld.loaded(world, pole) && world.getBlockState(pole).getBlock() instanceof SupplyBlock.Connector) queue(world, pole);
            }
        } else if (state.getBlock() instanceof SupplyBlock.Connector) {
            int polarity = 0;
            for (var side : Direction.values()) {
                if (LoadedWorld.blockEntity(world, p.relative(side)) instanceof PowerNode core
                        && core.role().powerController() && group(core).formed()
                        && (group(core).shape.poles() & 1 << side.getOpposite().ordinal()) != 0) {
                    polarity = side.getAxisDirection() == Direction.AxisDirection.NEGATIVE ? 2 : 1;
                    break;
                }
            }
            next = state.setValue(SupplyBlock.Connector.POLE, polarity);
        }
        if (next != state) world.setBlock(p, next, Block.UPDATE_CLIENTS);
    }
}
