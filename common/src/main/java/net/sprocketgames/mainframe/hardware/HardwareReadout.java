package net.sprocketgames.mainframe.hardware;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.sprocketgames.mainframe.core.ComputingResources;
import net.sprocketgames.mainframe.core.HardwareSurvey;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.core.RecordingPool;
import net.sprocketgames.mainframe.hardware.display.GraphicsNode;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;

/** One chat entry per physical inspection. Secondary labels leave measured values easy to find. */
public final class HardwareReadout {
    private final MutableComponent text;
    private Component locate;

    public HardwareReadout(Component title) {
        text = Component.empty().append(title.copy().withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
    }

    public void line(Component line) { text.append("\n").append(line); }

    public static MutableComponent detail(String key, Object... values) {
        Object[] styled = new Object[values.length];
        for (int i = 0; i < values.length; i++) {
            var value = values[i] instanceof Component label ? label.copy() : Component.literal(String.valueOf(values[i]));
            styled[i] = value.withStyle(ChatFormatting.WHITE);
        }
        return Component.translatable(key, styled).withStyle(ChatFormatting.GRAY);
    }

    public static MutableComponent status(String key, ChatFormatting colour, Object... values) {
        return Component.translatable(key, values).withStyle(colour);
    }

    public static HardwareReadout at(ServerLevel world,BlockPos pos,ServerPlayer player,Component fallback) {
        var location=InspectionLocation.resolve(world,pos,player.getUUID());
        if(location==null || !location.visible(world,player.getUUID()))return new HardwareReadout(fallback);
        var report=new HardwareReadout(location.title(fallback));
        report.locate=location.link(world,pos);
        return report;
    }
    public void send(ServerPlayer player) {
        if(locate!=null)line(locate);
        player.sendSystemMessage(text);
    }

    static boolean supports(Part part){
        return part==Part.DRIVE_CONTROLLER || part==Part.NETWORK_CONTROLLER ||
                part==Part.COMMUNICATIONS_ARRAY || part==Part.GRAPHICS_CONTROLLER;
    }

    static void inspect(ServerLevel world, BlockPos pos, ServerPlayer player, Part part) {
        var actor = player.getUUID();
        if (!AccessPolicy.allowed(world, pos, actor)) return;
        var entity = world.getBlockEntity(pos);
        if (entity instanceof DriveEntity drive && !drive.allows(actor)
                || entity instanceof CpuEntity node && !AccessPolicy.teammate(node.ownerId(), actor)) return;
        var report = at(world,pos,player,world.getBlockState(pos).getBlock().getName());
        if (entity instanceof GraphicsNode graphics) {
            if (!graphics.permitted(actor)) return;
            var data = graphics.inspect(actor);
            if (data.length == 0) report.line(status("mainframe.readout.pending", ChatFormatting.YELLOW));
            else if(data.length==4)report.line(HardwareDiagnosis.text(HardwareSurvey.Status.values()[data[0]]).copy().withStyle(ChatFormatting.RED));
            else GraphicsNode.describe(data, report::line);
        } else {
            var point = new HardwareSurvey.Pos(pos.getX(), pos.getY(), pos.getZ());
            var host = CpuLifecycle.peripheralHost(world, point, part, actor);
            if (host == null) {
                report.line(status("mainframe.readout.unattached", ChatFormatting.YELLOW));
                switch (part) {
                    case DRIVE_CONTROLLER -> report.line(detail("mainframe.readout.platter_rating",
                            ComputingResources.memory((long) RecordingPool.PER_PLATTER * ComputingResources.RECORD_MB)));
                    case NETWORK_CONTROLLER -> report.line(detail("mainframe.readout.addresses", HardwareSurvey.ADDRESSES_PER_CONTROLLER));
                    case COMMUNICATIONS_ARRAY -> report.line(detail("mainframe.readout.element_rating", HardwareSurvey.BLOCKS_PER_ANTENNA));
                    default -> throw new IllegalStateException(part.name());
                }
                report.line(detail("mainframe.readout.connector"));
            } else {
                var result = CpuLifecycle.report(host, actor);
                report.line(status("mainframe.readout.detected", ChatFormatting.GREEN));
                switch (part) {
                    case DRIVE_CONTROLLER -> {
                        int platters = result.drives().get(point);
                        long capacity = (long) platters * RecordingPool.PER_PLATTER * ComputingResources.RECORD_MB;
                        report.line(detail("mainframe.readout.platters", platters, ComputingResources.memory(capacity)));
                    }
                    case NETWORK_CONTROLLER -> {
                        report.line(detail("mainframe.readout.addresses", HardwareSurvey.ADDRESSES_PER_CONTROLLER));
                        if (host.formation() != null)
                            report.line(detail("mainframe.readout.address_book", host.addressBook().size(), AdvancedNetwork.addressCapacity(host)));
                    }
                    case COMMUNICATIONS_ARRAY -> {
                        int elements = result.communications().get(point);
                        report.line(detail("mainframe.readout.antenna", elements, AdvancedNetwork.tabletRange(elements)));
                        if (result.quantumCommunications()) report.line(detail("mainframe.readout.quantum"));
                    }
                    default -> throw new IllegalStateException(part.name());
                }
            }
        }
        report.send(player);
    }
}
