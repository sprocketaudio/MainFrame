package net.sprocketgames.mainframe.client;

import java.util.List;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.sprocketgames.mainframe.runtime.BasicComputerSync;
import net.sprocketgames.mainframe.runtime.PeripheralConfig;

/** Checks navigation, direct numeric edits, and client subscriber registration. */
public final class BasicConsoleTest {
    public static void main(String[] args) throws ReflectiveOperationException {
        if(!List.of(BasicConsole.Page.values()).equals(List.of(BasicConsole.Page.STATUS,BasicConsole.Page.DEVICES,
                BasicConsole.Page.AUTOMATION,BasicConsole.Page.HELP)))throw new AssertionError("Navigation order");
        var player=new net.minecraft.nbt.CompoundTag();
        var computer=java.util.UUID.randomUUID();
        if(!BasicComputerSync.needsHelp(player,computer))throw new AssertionError("First visit should show Help");
        BasicComputerSync.markHelpSeen(player,computer);
        if(BasicComputerSync.needsHelp(player.copy(),computer)
                || !BasicComputerSync.needsHelp(player,java.util.UUID.randomUUID())
                || !BasicComputerSync.needsHelp(new net.minecraft.nbt.CompoundTag(),computer))
            throw new AssertionError("Help visit must persist per player and computer");
        if(BasicConsole.showEditor(false,false) || !BasicConsole.showEditor(false,true)
                || !BasicConsole.showEditor(true,false) || BasicConsole.canConfigure(1,0)
                || BasicConsole.canConfigure(0,1) || !BasicConsole.canConfigure(1,1))
            throw new AssertionError("Editor availability");
        if(BasicConsole.numeric("")!=null || BasicConsole.numeric("32768")!=null || BasicConsole.numeric("-1")!=null
                || BasicConsole.numeric("32767")!=32767 || BasicConsole.numeric("0")!=0)throw new AssertionError("Input validation");
        var rule=new net.sprocketgames.mainframe.runtime.StarterController();
        var input=net.sprocketgames.mainframe.core.StarterRule.Input.PLAYER_NEARBY;
        var sensor=java.util.UUID.randomUUID();
        var output=java.util.UUID.randomUUID();
        rule.sensor=sensor;rule.actuator=output;
        if(rule.editNumbers(499,100,true,List.of(sensor),List.of(),java.util.Set.of(input)))throw new AssertionError("Missing output accepted");
        if(!rule.editNumbers(499,100,true,List.of(sensor),List.of(output),java.util.Set.of(input))
                || !rule.enabled || rule.settings.threshold()!=499 || rule.settings.hysteresis()!=100)
            throw new AssertionError("Edit and enable must be atomic");
        if(rule.signal(net.sprocketgames.mainframe.core.StarterRule.Result.ON)!=15 || rule.keepState
                || BasicConsole.strength("16")!=null || BasicConsole.strength("0")!=0)
            throw new AssertionError("Legacy output defaults and valid signal range");
        if(!rule.editNumbers(499,100,7,false,List.of(sensor),List.of(output),java.util.Set.of(input)) || !rule.enabled)
            throw new AssertionError("Strength-only edit must preserve enabled state");
        if(!rule.edit(net.sprocketgames.mainframe.runtime.StarterController.KEEP_STATE_BUTTON,List.of(sensor),List.of(output),java.util.Set.of(input)))
            throw new AssertionError("Keep state was rejected");
        rule.delivered(rule.signal(net.sprocketgames.mainframe.core.StarterRule.Result.ON));
        if(rule.signal(net.sprocketgames.mainframe.core.StarterRule.Result.OFF)!=7
                || rule.signal(net.sprocketgames.mainframe.core.StarterRule.Result.UNAVAILABLE)!=0)
            throw new AssertionError("Hold must preserve the last strength only for valid false readings");
        rule.releaseSignal();
        if(rule.signal(net.sprocketgames.mainframe.core.StarterRule.Result.OFF)!=0)
            throw new AssertionError("Releasing the output clears the latch");
        var otherSensor=java.util.UUID.randomUUID();
        if(rule.select(true,otherSensor,List.of(sensor)) || !rule.enabled || !rule.sensor.equals(sensor))
            throw new AssertionError("Unreachable device selection changed the rule");
        if(!rule.select(true,otherSensor,List.of(otherSensor,sensor)) || rule.enabled
                || !rule.sensor.equals(otherSensor) || !rule.actuator.equals(output))
            throw new AssertionError("Device selection should target the requested UUID");
        var name=new net.sprocketgames.mainframe.runtime.DeviceName();
        name.restore(2,"",false);
        if(!name.rename(" Workshop Sensor ",()->{}) || name.number()!=2 || !name.custom().equals("Workshop Sensor"))
            throw new AssertionError("Peripheral naming");
        var saved=new net.sprocketgames.mainframe.runtime.DeviceName();
        saved.restore(name.number(),name.custom(),name.customised());
        if(!saved.custom().equals(name.custom()) || !saved.customised() || !rule.sensor.equals(otherSensor)
                || saved.rename("Bad\nName",()->{}))
            throw new AssertionError("Renaming must preserve identity and validate the saved label");
        var reading=net.sprocketgames.mainframe.core.StarterRule.Input.REDSTONE_INPUT;
        int select=net.sprocketgames.mainframe.runtime.StarterController.READING_BUTTON+reading.ordinal();
        if(rule.edit(select,List.of(otherSensor),List.of(output),java.util.Set.of(input))
                || !rule.edit(select,List.of(otherSensor),List.of(output),java.util.Set.of(input,reading))
                || rule.settings.input()!=reading)
            throw new AssertionError("The reading dropdown must use supported readings only");
        for(int screenHeight:new int[]{220,240,270,480}){
            int height=BasicConsole.fitHeight(screenHeight);
            var layout=BasicConsole.EditorLayout.fit(height);
            if(height>screenHeight-8 || layout.threshold()+16>layout.margin() || layout.reading()+16>layout.live() || layout.margin()+16>layout.divider()
                    || layout.live()+8>layout.condition() || layout.falseMode()+16<=layout.footer() || layout.actuator()+16>layout.action() || layout.action()+16>layout.strength() || layout.strength()+16>layout.falseMode() || layout.footer()+16>height)
                throw new AssertionError("Automation controls overlap at GUI height "+screenHeight);
        }
        for(int screenWidth:new int[]{320,360,420,640})
            if(BasicConsole.fitWidth(screenWidth)>screenWidth-8 || BasicConsole.fitWidth(screenWidth)>BasicConsole.WIDTH)
                throw new AssertionError("Console wider than the GUI");
        proximity();
        var selection=new BasicComputerSync.Selection(5,true,otherSensor);
        var telemetry=new PeripheralConfig.View(java.util.UUID.randomUUID(),new BlockPos(4,120,-27),true,true,
                "Workshop Sensor","block.minecraft.cobblestone",true,-1,List.of(input.ordinal()),
                input.ordinal(),true,2,20,List.of(),"",18,"Resource Interface 1");
        var inspection=new net.sprocketgames.mainframe.terminal.StationView.Inspection(otherSensor,"sensor",
                "mainframe:sensor","block.mainframe.sensor","up",false,List.of(),List.of(),-1,null,"",List.of(),
                input,"",2,true,0,telemetry.range());
        var json=new com.google.gson.Gson();
        var os=json.fromJson(json.toJson(inspection),net.sprocketgames.mainframe.terminal.StationView.Inspection.class);
        if(os.detectionRange()!=telemetry.range())throw new AssertionError("Both settings views must carry the same detection range");
        var bytes=io.netty.buffer.Unpooled.buffer();
        try{
            var buffer=new RegistryFriendlyByteBuf(bytes,RegistryAccess.EMPTY);
            var numbers=new BasicComputerSync.Numbers(5,499,100,7,true);
            BasicComputerSync.Numbers.CODEC.encode(buffer,numbers);
            if(!BasicComputerSync.Numbers.CODEC.decode(buffer).equals(numbers))
                throw new AssertionError("Signal strength must survive transport");
            BasicComputerSync.Selection.CODEC.encode(buffer,selection);
            PeripheralConfig.View.CODEC.encode(buffer,telemetry);
            var rangeRequest=new PeripheralConfig.Request(telemetry.session(),PeripheralConfig.Operation.RANGE,32,"");
            PeripheralConfig.Request.CODEC.encode(buffer,rangeRequest);
            if(!BasicComputerSync.Selection.CODEC.decode(buffer).equals(selection)
                    || !PeripheralConfig.View.CODEC.decode(buffer).equals(telemetry)
                    || !PeripheralConfig.Request.CODEC.decode(buffer).equals(rangeRequest) || buffer.isReadable())
                throw new AssertionError("Peripheral readings and selection identity must survive transport");
        }finally{bytes.release();}
        String hardware="net.sprocketgames.mainframe.hardware.";
        var guide=Class.forName(hardware+"BoardGuide",false,BasicConsoleTest.class.getClassLoader());
        if(guide.isAnnotationPresent(EventBusSubscriber.class)) throw new AssertionError("Guide declares an event subscriber");
        var tooltips=Class.forName(hardware+"InventoryTooltips",false,BasicConsoleTest.class.getClassLoader());
        if(!tooltips.isAnnotationPresent(EventBusSubscriber.class)) throw new AssertionError("Tooltips are not subscribed");
        BusBuilder.builder().build().register(tooltips);
        System.out.println("PASS Basic Computer navigation, numeric editing, editor availability and client subscriber registration");
    }
    private static void proximity() {
        var range = new net.sprocketgames.mainframe.core.PlayerDetectionRange();
        var sensor = new BlockPos(4,120,-27);
        if(range.blocks()!=6 || !net.sprocketgames.mainframe.runtime.PeripheralSettings.detectionBox(sensor,range.blocks())
                .equals(new net.minecraft.world.phys.AABB(sensor).inflate(6)))
            throw new AssertionError("Legacy detection must use the original six-block box");
        var settings = new net.sprocketgames.mainframe.core.StarterRule.Settings(
                net.sprocketgames.mainframe.core.StarterRule.Input.PLAYER_NEARBY,
                net.sprocketgames.mainframe.core.StarterRule.Comparison.AT_LEAST,1,0);
        for(int distance:new int[]{1,18,32}){
            if(!range.set(distance))throw new AssertionError("Rejected detection range "+distance);
            var restored=new net.sprocketgames.mainframe.core.PlayerDetectionRange();
            restored.restore(range.blocks());
            var box=net.sprocketgames.mainframe.runtime.PeripheralSettings.detectionBox(sensor,restored.blocks());
            if(restored.blocks()!=distance || box.minX!=sensor.getX()-distance || box.maxX!=sensor.getX()+1+distance
                    || box.minY!=sensor.getY()-distance || box.maxY!=sensor.getY()+1+distance
                    || box.minZ!=sensor.getZ()-distance || box.maxZ!=sensor.getZ()+1+distance)
                throw new AssertionError("Range, persistence or directional bounds");
            var reading=net.sprocketgames.mainframe.core.StarterRule.Reading.of(
                    box.contains(sensor.getX()+0.5,sensor.getY()+12.5,sensor.getZ()+0.5)?1:0,10);
            var result=net.sprocketgames.mainframe.core.StarterRule.evaluate(settings,reading,10,20,false);
            if((result==net.sprocketgames.mainframe.core.StarterRule.Result.ON)!=(distance>=18))
                throw new AssertionError("Configured reading did not affect the automation condition");
        }
        if(range.set(0) || range.set(33) || range.blocks()!=32)throw new AssertionError("Out-of-range edits must fail");
        range.restore(0);
        if(range.blocks()!=6)throw new AssertionError("Absent or invalid tag must restore the legacy range");
        if(!net.sprocketgames.mainframe.runtime.PeripheralSettings.updateRange(null,null,10).equals("device_inaccessible"))
            throw new AssertionError("Non-sensor endpoints cannot accept range changes");
    }
}
