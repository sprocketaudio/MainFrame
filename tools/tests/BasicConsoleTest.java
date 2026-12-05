package net.sprocketgames.mainframe.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.Button;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.fml.common.EventBusSubscriber;
import net.sprocketgames.mainframe.runtime.PortMenuData;

/** Checks navigation, direct numeric edits, and client subscriber registration. */
public final class BasicConsoleTest {
    public static void main(String[] args) throws ReflectiveOperationException {
        if(!List.of(BasicConsole.Page.values()).equals(List.of(BasicConsole.Page.STATUS,BasicConsole.Page.DEVICES,
                BasicConsole.Page.AUTOMATION,BasicConsole.Page.HELP)))throw new AssertionError("Navigation order");
        var session=new Object();
        var computer=java.util.UUID.randomUUID();
        if(BasicConsole.openingPage(session,computer)!=BasicConsole.Page.HELP
                || BasicConsole.openingPage(session,computer)!=BasicConsole.Page.STATUS
                || BasicConsole.openingPage(session,java.util.UUID.randomUUID())!=BasicConsole.Page.HELP
                || BasicConsole.openingPage(new Object(),computer)!=BasicConsole.Page.HELP)
            throw new AssertionError("First visit to each computer per connection");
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
        String hardware="net.sprocketgames.mainframe.hardware.";
        var guide=Class.forName(hardware+"BoardGuide",false,BasicConsoleTest.class.getClassLoader());
        if(guide.isAnnotationPresent(EventBusSubscriber.class)) throw new AssertionError("Guide declares an event subscriber");
        var tooltips=Class.forName(hardware+"InventoryTooltips",false,BasicConsoleTest.class.getClassLoader());
        if(!tooltips.isAnnotationPresent(EventBusSubscriber.class)) throw new AssertionError("Tooltips are not subscribed");
        BusBuilder.builder().build().register(tooltips);
        System.out.println("PASS Basic Computer navigation, numeric editing, editor availability and client subscriber registration");
    }
}
