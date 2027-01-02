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
import net.sprocketgames.mainframe.runtime.WiredNetwork;

/** One chat entry per physical inspection. Secondary labels leave measured values easy to find. */
public final class HardwareReadout {
    private final MutableComponent text;
    private final java.util.List<Component> lines=new java.util.ArrayList<>();
    private double fraction=-1;
    BlockPos faultPosition;
    double fraction(){return fraction;}

    public HardwareReadout(Component title) {
        text = Component.empty().append(title.copy().withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
    }

    public void line(Component line) { lines.add(line.copy()); text.append("\n").append(line); }

    /** Immutable inspection lines retain their translatable content and severity styling. */
    public java.util.List<Component> lines(){return java.util.List.copyOf(lines);}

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
        return new HardwareReadout(location.title(fallback));
    }
    public void send(ServerPlayer player) {
        player.sendSystemMessage(text);
    }

    static boolean supports(Part part){
        return part==Part.DRIVE_CONTROLLER || part==Part.NETWORK_CONTROLLER ||
                part==Part.COMMUNICATIONS_ARRAY || part==Part.GRAPHICS_CONTROLLER;
    }

    static HardwareReadout snapshot(ServerLevel world, BlockPos pos, ServerPlayer player, Part part) {
        var actor = player.getUUID();
        if (!AccessPolicy.allowed(world, pos, actor)) return null;
        var entity = world.getBlockEntity(pos);
        if (entity instanceof DriveEntity drive && !drive.allows(actor)
                || entity instanceof CpuEntity node && !AccessPolicy.canUse(node.ownerId(), actor)) return null;
        var report = new HardwareReadout(world.getBlockState(pos).getBlock().getName());
        if (entity instanceof GraphicsNode graphics) {
            var data = graphics.inspect(actor);
            if (data.length == 0 && !graphics.canInspect(actor)) return null;
            if (data.length == 0) report.line(status("mainframe.readout.pending", ChatFormatting.YELLOW));
            else {
                if(data.length==20)report.line(status(data[11]!=0?"mainframe.diagnostics.overheated":
                        data[7]!=0?"mainframe.jade.online":"mainframe.gpu.offline",
                        data[11]!=0?ChatFormatting.RED:data[7]!=0?ChatFormatting.GREEN:ChatFormatting.GRAY));
                if(data.length==4){
                    var reason=HardwareSurvey.Status.values()[data[0]];
                    report.fault(world,actor,new HardwareSurvey.Fault(reason,new HardwareSurvey.Pos(data[1],data[2],data[3])));
                }else GraphicsNode.describe(data,report::line);
            }
        } else {
            var point = new HardwareSurvey.Pos(pos.getX(), pos.getY(), pos.getZ());
            if (part == Part.COMMUNICATIONS_ARRAY && !CpuLifecycle.mayInspectModule(world, point,
                    HardwareSurvey.Category.COMMUNICATIONS, actor)) return null;
            var host = CpuLifecycle.peripheralHost(world, point, part, actor);
            if (host == null) {
                var fault=peripheralFault(world,point,part,actor);
                if(fault!=null)report.fault(world,actor,fault);
                else report.line(status("mainframe.readout.unattached", ChatFormatting.YELLOW));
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
                boolean online=online(host);
                var network=online && part==Part.NETWORK_CONTROLLER?AdvancedNetwork.inspectController(host,pos,actor):null;
                report.line(network!=null && network.status()!=WiredNetwork.Status.READY?networkFault(network.status()):operational(online));
                switch (part) {
                    case DRIVE_CONTROLLER -> {
                        int platters = result.drives().get(point);
                        long capacity = (long) platters * RecordingPool.PER_PLATTER * ComputingResources.RECORD_MB;
                        report.line(detail("mainframe.readout.platters", platters, ComputingResources.memory(capacity)));
                        var storage=StorageSnapshot.read(host,actor,true).drives().get(point);
                        if(storage!=null && storage.complete()){
                            report.line(storageSummary(storage.usedMb(),storage.capacityMb()));
                            if(storage.capacityMb()>0)report.fraction=storage.usedMb()/(double)storage.capacityMb();
                            for(var type:net.sprocketgames.mainframe.core.StorageUsage.Assignment.values()){
                                var allocation=storage.allocation(type);
                                report.line(detail("mainframe.diagnostics.partition",
                                        Component.translatable("mainframe.station.production."+type.label()),
                                        ComputingResources.memory(allocation.usedMb()),ComputingResources.memory(allocation.capacityMb())));
                            }
                        }
                    }
                    case NETWORK_CONTROLLER -> {
                        report.line(detail("mainframe.readout.addresses", HardwareSurvey.ADDRESSES_PER_CONTROLLER));
                        if(network!=null && network.localDevices()>=0)
                            report.line(detail("mainframe.diagnostics.network_devices",network.localDevices()));
                        if(network!=null && network.used()>=0){
                            report.line(addressSummary(network.used(),network.capacity()));
                            report.line(detail("mainframe.diagnostics.free_addresses",Math.max(0,network.capacity()-network.used())));
                            if(network.waiting()>0)report.line(status("mainframe.diagnostics.address_wait",ChatFormatting.YELLOW,network.waiting()));
                        }else if(result.networkControllers().size()>1)
                            report.line(detail("mainframe.diagnostics.shared_addresses"));
                    }
                    case COMMUNICATIONS_ARRAY -> {
                        int elements = result.communications().get(point);
                        boolean quantum=quantum(result,point);
                        report.line(detail("mainframe.diagnostics.antenna_elements",elements));
                        report.line(detail("mainframe.diagnostics.range",AdvancedNetwork.tabletRange(elements)));
                        report.line(detail("mainframe.diagnostics.quantum",
                                Component.translatable(quantum?"mainframe.diagnostics.installed":"mainframe.diagnostics.not_installed")));
                        report.line(crossDimensional(quantum && online));
                    }
                    default -> throw new IllegalStateException(part.name());
                }
            }
        }
        return report;
    }

    private static HardwareSurvey.Fault peripheralFault(ServerLevel world,HardwareSurvey.Pos point,Part part,java.util.UUID actor){
        var category=switch(part){
            case NETWORK_CONTROLLER -> HardwareSurvey.Category.NETWORKING;
            case DRIVE_CONTROLLER -> HardwareSurvey.Category.STORAGE;
            case COMMUNICATIONS_ARRAY -> HardwareSurvey.Category.COMMUNICATIONS;
            default -> throw new IllegalArgumentException(part.name());
        };
        return CpuLifecycle.peripheralFault(world,point,category,actor);
    }

    private void fault(ServerLevel world,java.util.UUID actor,HardwareSurvey.Fault fault){
        var reason=fault.reason();
        line(HardwareDiagnosis.text(reason).copy().withStyle(reason.operationalLimitation()?ChatFormatting.YELLOW:ChatFormatting.RED));
        if(reason.hasFaultSite() && fault.position()!=null){
            var pos=InspectionLocation.block(fault.position());
            if(world.hasChunkAt(pos) && AccessPolicy.allowed(world,pos,actor))faultPosition=pos;
        }
    }

    private static boolean quantum(HardwareSurvey.Result result,HardwareSurvey.Pos point){
        var bounds=result.inspection().assemblyBounds().getOrDefault(point,java.util.List.of());
        return result.quantumAntennas().stream().anyMatch(antenna->bounds.stream().anyMatch(box->
                antenna.x()>=box.min().x() && antenna.x()<=box.max().x()
                && antenna.y()>=box.min().y() && antenna.y()<=box.max().y()
                && antenna.z()>=box.min().z() && antenna.z()<=box.max().z()));
    }

    private static boolean online(CpuEntity cpu){
        return cpu.formation()!=null && net.sprocketgames.mainframe.hardware.power.PowerSystem.displayStatus(cpu).online();
    }

    private static Component operational(boolean online){
        return status(online?"mainframe.jade.online":"mainframe.diagnostics.offline",
                online?ChatFormatting.GREEN:ChatFormatting.GRAY);
    }

    private static Component networkFault(WiredNetwork.Status status){
        return HardwareReadout.status("mainframe.diagnostics.network_fault",ChatFormatting.YELLOW,
                Component.translatable("mainframe.diagnostics.network."+status.name().toLowerCase(java.util.Locale.ROOT)));
    }

    private static Component storageSummary(long used,long capacity){
        return detail("mainframe.diagnostics.storage",ComputingResources.memory(used),ComputingResources.memory(capacity));
    }

    private static Component addressSummary(int used,int capacity){
        return detail("mainframe.diagnostics.addresses",used,capacity);
    }

    private static Component crossDimensional(boolean available){
        return detail("mainframe.diagnostics.cross_dimension",
                Component.translatable(available?"mainframe.diagnostics.available":"mainframe.diagnostics.unavailable"));
    }

    public static int[] jade(ServerLevel world,BlockPos pos,java.util.UUID actor){
        if(!world.hasChunkAt(pos) || !AccessPolicy.allowed(world,pos,actor))return new int[0];
        var state=world.getBlockState(pos);
        var part=HardwareBlocks.part(state);
        var entity=world.getBlockEntity(pos);
        if(HardwareBlocks.isControl(state.getBlock()) && entity instanceof CpuEntity cpu){
            if(HardwareBlocks.advanced(state.getBlock()))return new int[0];
            var result=CpuLifecycle.report(cpu,actor);
            if(result==null)return new int[0];
            var power=net.sprocketgames.mainframe.hardware.power.PowerSystem.displayStatus(cpu);
            return new int[]{0,online(cpu)?1:0,result.status().ordinal(),power.workDone(),power.workLimit(),
                    (int)Math.round(power.temperature()*10),
                    net.sprocketgames.mainframe.hardware.power.PowerSystem.stopReason(cpu)==
                    net.sprocketgames.mainframe.hardware.power.PowerSystem.StopReason.THERMAL?1:0};
        }
        if(!supports(part) || part==Part.GRAPHICS_CONTROLLER)return new int[0];
        if(entity instanceof DriveEntity drive && !drive.allows(actor)
                || entity instanceof CpuEntity cpu && !AccessPolicy.canUse(cpu.ownerId(),actor))return new int[0];
        var point=new HardwareSurvey.Pos(pos.getX(),pos.getY(),pos.getZ());
        if(part==Part.COMMUNICATIONS_ARRAY && !CpuLifecycle.mayInspectModule(world,point,
                HardwareSurvey.Category.COMMUNICATIONS,actor))return new int[0];
        var host=CpuLifecycle.peripheralHost(world,point,part,actor);
        if(host==null){
            var fault=peripheralFault(world,point,part,actor);
            return fault==null?new int[]{1}:new int[]{1,fault.reason().ordinal()};
        }
        var result=CpuLifecycle.report(host,actor);
        if(result==null)return new int[0];
        int live=online(host)?1:0;
        return switch(part){
            case DRIVE_CONTROLLER -> {
                var storage=StorageSnapshot.read(host,actor,true).drives().get(point);
                yield storage!=null && storage.complete()?new int[]{2,live,(int)storage.usedMb(),(int)storage.capacityMb()}:new int[]{2,live};
            }
            case NETWORK_CONTROLLER -> {
                var network=live==1?AdvancedNetwork.inspectController(host,pos,actor):null;
                if(network==null)yield new int[]{3,live,-1,HardwareSurvey.ADDRESSES_PER_CONTROLLER};
                if(network.status()!=WiredNetwork.Status.READY)yield new int[]{5,network.status().ordinal()};
                yield new int[]{3,live,network.used(),network.used()>=0?network.capacity():HardwareSurvey.ADDRESSES_PER_CONTROLLER,
                        network.localDevices()};
            }
            case COMMUNICATIONS_ARRAY -> new int[]{4,live,AdvancedNetwork.tabletRange(result.communications().get(point)),live==1 && quantum(result,point)?1:0};
            default -> new int[0];
        };
    }

    public static void platter(int[] disk,java.util.function.Consumer<Component> line){
        if(disk.length!=2)return;
        line.accept(Component.translatable(switch(disk[0]){
            case 1 -> "mainframe.station.production.mining_partition";
            case 2 -> "mainframe.jade.bio";
            default -> "mainframe.station.production.reporting";
        }));
        line.accept(storageSummary(disk[1],net.sprocketgames.mainframe.core.SignaturePlatter.CAPACITY));
    }

    public static void transfers(long items,long fluid,long energy,java.util.function.Consumer<Component> line){
        if(items>0)line.accept(Component.translatable(items==1?"mainframe.jade.item":"mainframe.jade.items",items));
        if(fluid>0)line.accept(Component.translatable("mainframe.jade.fluid",fluid));
        if(energy>0)line.accept(Component.translatable("mainframe.jade.energy",energy));
    }

    public static void sensor(long[] sample,java.util.function.Consumer<Component> line){
        if(sample.length==2)line.accept(Component.translatable("mainframe.jade.sample",
                Component.translatable("gui.mainframe.input."+sample[0]),sample[1]));
    }

    public static void describeGraphicsJade(int[] values,java.util.function.Consumer<Component> line){
        if(values.length==4){
            if(values[0]>=0 && values[0]<HardwareSurvey.Status.values().length)
                line.accept(HardwareDiagnosis.jade(HardwareSurvey.Status.values()[values[0]])
                        .copy().withStyle(ChatFormatting.RED));
            return;
        }
        if(values.length!=20)return;
        if(values[11]!=0)line.accept(HardwareReadout.status("mainframe.diagnostics.overheated",ChatFormatting.RED));
        else if(values[7]==0)line.accept(HardwareReadout.status("mainframe.gpu.offline",ChatFormatting.GRAY));
        else line.accept(HardwareReadout.status("mainframe.jade.online",ChatFormatting.GREEN));
        if(values[7]!=0 && values[8]>0)line.accept(Component.translatable("mainframe.jade.gpu_summary",ComputingResources.gpu(values[9]),ComputingResources.gpu(values[8])));
        line.accept(Component.translatable("mainframe.jade.reserved",ComputingResources.memory(values[17]),ComputingResources.memory(values[6])));
        if(values[3]+values[18]>0 && (values[7]!=0 || values[11]!=0))
            line.accept(Component.translatable("mainframe.jade.temperature",String.format(java.util.Locale.ROOT,"%.1f",values[10]/10d)));
    }

    public static void describeJade(int[] data,java.util.function.Consumer<Component> line){
        if(data.length==0)return;
        if(data[0]==1){
            if(data.length==2 && data[1]>=0 && data[1]<HardwareSurvey.Status.values().length){
                var reason=HardwareSurvey.Status.values()[data[1]];
                line.accept(HardwareDiagnosis.jade(reason).copy()
                        .withStyle(reason.operationalLimitation()?ChatFormatting.YELLOW:ChatFormatting.RED));
            }else line.accept(status("mainframe.readout.unattached",ChatFormatting.YELLOW));
            return;
        }
        if(data.length<2)return;
        if(data[0]==5 && data[1]>=0 && data[1]<WiredNetwork.Status.values().length){
            line.accept(networkFault(WiredNetwork.Status.values()[data[1]]));
            return;
        }
        boolean live=data[1]==1;
        if(data[0]==0 && data.length==7){
            if(!live && data[2]!=HardwareSurvey.Status.FORMED.ordinal()){
                if(data[2]>=0 && data[2]<HardwareSurvey.Status.values().length){
                    var reason=HardwareSurvey.Status.values()[data[2]];
                    line.accept(HardwareDiagnosis.jade(reason).withStyle(reason.operationalLimitation()?ChatFormatting.YELLOW:ChatFormatting.RED));
                }
                return;
            }
            line.accept(data[6]!=0?status("mainframe.diagnostics.overheated",ChatFormatting.RED):operational(live));
            if(live)line.accept(detail("mainframe.diagnostics.cpu",data[3],data[4]));
            if(live || data[6]!=0)line.accept(detail("mainframe.jade.temperature",String.format(java.util.Locale.ROOT,"%.1f",data[5]/10d)));
            return;
        }
        line.accept(operational(live));
        if(data.length<4)return;
        switch(data[0]){
            case 2 -> line.accept(storageSummary(data[2],data[3]));
            case 3 -> {
                line.accept(data[2]<0?detail("mainframe.readout.addresses",data[3]):detail("mainframe.jade.addresses",data[2],data[3]));
                if(data.length==5 && data[2]<0)line.accept(detail("mainframe.diagnostics.network_devices",data[4]));
            }
            case 4 -> {
                line.accept(detail("mainframe.diagnostics.range",data[2]));
                if(live)line.accept(status("mainframe.jade.dimension."+(data[3]!=0),data[3]!=0?ChatFormatting.GREEN:ChatFormatting.GRAY));
            }
        }
    }
}
