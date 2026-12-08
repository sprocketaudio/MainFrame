package net.sprocketgames.mainframe.terminal;

import java.util.UUID;
import net.sprocketgames.mainframe.core.ComputingResources;
import net.sprocketgames.mainframe.core.HistoryLog;
import net.sprocketgames.mainframe.core.SignaturePlatter;
import net.sprocketgames.mainframe.core.StarterRule;
import net.sprocketgames.mainframe.core.StorageUsage;
import net.sprocketgames.mainframe.core.StorageUsage.Assignment;
import net.sprocketgames.mainframe.core.WorkloadScheduler.MemoryBudget;
import net.sprocketgames.mainframe.core.WorkloadScheduler.Service;
import net.sprocketgames.mainframe.hardware.HardwareDiagnosis.Severity;
import net.sprocketgames.mainframe.hardware.display.GraphicsNode.Reading;

public final class HardwareOverviewCheck {
    public static void main(String[] args) {
        storage();
        memory();
        graphics();
        equipmentSummaries();
        System.out.println("Hardware overview checks passed");
    }

    private static void storage() {
        var signatures = new SignaturePlatter();
        expect(signatures.add("minecraft:coal",9),"record mining signature");
        var mining = summary(Assignment.MINING,signatures.used(),1);
        expect(mining.complete() && mining.capacityMb()==1024 && mining.usedMb()==9
                && HardwareAssemblies.storageRatio(mining).equals("9 MB / 1 GB"),"mining-only live storage summary");
        expect(mining.allocation(Assignment.REPORTING).capacityMb()==0,"empty reporting assignment");
        expect(signatures.take("minecraft:coal"),"synthesis consumes signature");
        expect(summary(Assignment.MINING,signatures.used(),1).usedMb()==0,"synthesis frees space");

        var log = new HistoryLog();
        var channel = new HistoryLog.Channel(UUID.randomUUID(),StarterRule.Input.PLAYER_NEARBY,"");
        expect(log.configure(channel,40),"schedule recording");
        log.record(channel,StarterRule.Reading.of(5,10),10,1024);
        var reporting = summary(Assignment.REPORTING,log.count(),1);
        expect(reporting.usedMb()==1 && reporting.allocation(Assignment.MINING).capacityMb()==0,"recording-only usage");
        var mixed = new StorageUsage.Builder();
        mixed.add(Assignment.REPORTING,log.count());
        mixed.add(Assignment.MINING,SignaturePlatter.CAPACITY);
        var both = mixed.finish(2);
        expect(both.complete() && both.usedMb()==1025 && both.capacityMb()==2048,"two drives reconcile");
        expect(both.allocation(Assignment.MINING).usedMb()==both.allocation(Assignment.MINING).capacityMb(),"full assignment");
        expect(!mixed.finish(3).complete() && mixed.finish(3).usedMb()==1025
                && mixed.finish(3).capacityMb()==3072,"incomplete readings preserve known installed capacity");
        var unavailable = new StorageUsage.Builder().finish(1);
        expect(!unavailable.complete() && unavailable.accessible()==0 && unavailable.capacityMb()==1024,"unavailable differs from empty");
        expect(new StorageUsage.Builder().finish(0).complete(),"no installed drive");
        expect(!new StorageUsage.Builder().finish(0,false).complete(),"unreadable drive differs from no installation");
        for(var assignment : Assignment.values()){
            expect(Assignment.byId(assignment.id())==assignment,"manager assignment identifiers");
            expect(summary(assignment,0,1).allocation(assignment).platters()==1,"empty platter reassigns without usage");
        }
    }

    private static StorageUsage summary(Assignment assignment,int used,int installed) {
        var builder = new StorageUsage.Builder();
        builder.add(assignment,used);
        return builder.finish(installed);
    }

    private static void memory() {
        var budget = new MemoryBudget(4096);
        expect(budget.reserve(Service.SYSTEM,ComputingResources.OS_MB) && budget.remaining()==3968,"idle OS reservation");
        int automation = ComputingResources.automationMb(7);
        expect(budget.reserve(Service.AUTOMATION,automation),"reserve automation");
        expect(budget.reserve(Service.RECORDING,ComputingResources.LOGGER_MB+ComputingResources.SENSOR_MB),"first logger plus shared pool");
        expect(budget.reserve(Service.RECORDING,0),"second channel shares the first sensor");
        expect(budget.reserve(Service.RECORDING,ComputingResources.SENSOR_MB),"second physical sensor");
        expect(budget.reserve(Service.DASHBOARD,ComputingResources.dashboardMb(4)),"dashboard reservation");
        expect(budget.reserve(Service.HISTORY,ComputingResources.queryMb(64)),"temporary query");
        expect(!budget.reserve(Service.MANUFACTURING,4096),"denied work reserves nothing");
        var allocation = budget.allocations();
        expect(allocation.get(Service.RECORDING)==24,"shared logging allocated once");
        expect(allocation.get(Service.MANUFACTURING)==0,"denied allocation is zero");
        expect(allocation.values().stream().mapToInt(Integer::intValue).sum()==4096-budget.remaining(),"all reservations reconcile");
        var idleAgain = new MemoryBudget(4096);
        idleAgain.reserve(Service.SYSTEM,ComputingResources.OS_MB);
        expect(idleAgain.remaining()==3968 && !idleAgain.allocations().containsKey(Service.HISTORY),"released query leaves no reservation");
    }

    private static void graphics() {
        var normal = card(32,32,false,false);
        var hot = card(16,1,true,false);
        var stopped = card(16,0,true,true);
        var limited = card(16,0,false,false);
        expect(normal.throttling()==0 && HardwareAlerts.graphicsThermal(normal)==Severity.NORMAL,"normal card");
        expect(hot.rated()==16 && hot.effective()==1 && hot.throttling()==94
                && HardwareAlerts.graphicsThermal(hot)==Severity.WARNING,"individual hot card");
        expect(stopped.throttling()==100 && HardwareAlerts.graphicsThermal(stopped)==Severity.ERROR,"thermal protection");
        expect(limited.throttling()==0 && HardwareAlerts.graphicsThermal(limited)==Severity.NORMAL,"zero effective capacity without heat");
        expect(normal.rated()+hot.rated()==48 && normal.effective()+hot.effective()==33,"mixed card ratings");
        expect(hot.circuits()==1 && hot.flow()==8 && hot.inlet()<hot.outlet(),"liquid cooling diagnostics");
        var wire = new com.google.gson.Gson();
        expect(wire.fromJson(wire.toJson(hot),Reading.class).equals(hot),"graphics snapshot round trip");
    }

    private static void equipmentSummaries(){
        var lines=new java.util.ArrayList<net.minecraft.network.chat.Component>();
        var online=net.minecraft.ChatFormatting.GREEN.getColor();
        var offline=net.minecraft.ChatFormatting.GRAY.getColor();

        net.sprocketgames.mainframe.hardware.HardwareReadout.describeJade(new int[]{3,1,4,128,4},lines::add);
        expect(lines.size()==2 && lines.getFirst().getStyle().getColor().getValue()==online,
                "network summary starts with green operational status");

        lines.clear();
        var card=new int[18];
        card[5]=16;
        card[6]=512;
        net.sprocketgames.mainframe.hardware.HardwareReadout.describeGraphicsJade(card,lines::add);
        expect(lines.size()==2 && lines.getFirst().getStyle().getColor().getValue()==offline,
                "offline graphics keeps installed VRAM and omits unmeasured GPU work and temperature");

        lines.clear();
        net.sprocketgames.mainframe.hardware.HardwareReadout.describeJade(new int[]{2,0},lines::add);
        expect(lines.size()==1 && lines.getFirst().getStyle().getColor().getValue()==offline,
                "offline drive omits unverified storage utilisation");
    }

    private static Reading card(int rated,int effective,boolean thermal,boolean trip) {
        return new Reading("Graphics Card",0,0,0,3,1,2,rated/16,1,rated,512,effective,0,256,true,trip,
                70,100,1,1,8,3,2,20,25,thermal);
    }

    private static void expect(boolean condition,String message) {
        if(!condition)throw new AssertionError(message);
    }
}
