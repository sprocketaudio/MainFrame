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
            if(BasicConsole.fitWidth(screenWidth)>screenWidth-8 || BasicConsole.fitWidth(screenWidth)>372)
                throw new AssertionError("Console wider than the GUI");
        var selection=new BasicComputerSync.Selection(5,true,otherSensor);
        var telemetry=new PeripheralConfig.View(java.util.UUID.randomUUID(),new BlockPos(4,120,-27),true,true,
                "Workshop Sensor","block.minecraft.cobblestone",true,-1,List.of(input.ordinal()),
                input.ordinal(),true,2,20,List.of(),"");
        var bytes=io.netty.buffer.Unpooled.buffer();
        try{
            var buffer=new RegistryFriendlyByteBuf(bytes,RegistryAccess.EMPTY);
            var numbers=new BasicComputerSync.Numbers(5,499,100,7,true);
            BasicComputerSync.Numbers.CODEC.encode(buffer,numbers);
            if(!BasicComputerSync.Numbers.CODEC.decode(buffer).equals(numbers))
                throw new AssertionError("Signal strength must survive transport");
            BasicComputerSync.Selection.CODEC.encode(buffer,selection);
            PeripheralConfig.View.CODEC.encode(buffer,telemetry);
            if(!BasicComputerSync.Selection.CODEC.decode(buffer).equals(selection)
                    || !PeripheralConfig.View.CODEC.decode(buffer).equals(telemetry) || buffer.isReadable())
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
}
