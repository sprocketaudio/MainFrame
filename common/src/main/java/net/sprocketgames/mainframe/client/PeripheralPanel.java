package net.sprocketgames.mainframe.client;

import net.sprocketgames.mainframe.terminal.DesktopChrome;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.core.ProgramBook;
import net.sprocketgames.mainframe.core.PlayerDetectionRange;
import net.sprocketgames.mainframe.runtime.PeripheralSettings;
import net.sprocketgames.mainframe.core.StarterRule.Input;
import net.sprocketgames.mainframe.runtime.PeripheralConfig;
import net.sprocketgames.mainframe.runtime.PeripheralConfig.Operation;
import net.sprocketgames.mainframe.runtime.PortMenuData;

public final class PeripheralPanel {
    private final Font font;
    private final int left,top,width,height;
    private final int transferTop,controlX;
    private final boolean standalone;
    private final Consumer<PeripheralConfig.Request> send;
    private final Button close,rename,reading,monitor,poll,range,portButton,help,readingResource,clearReadingResource;
    private final EditBox name;
    private Consumer<EditBox> focusName;
    private final PortMenuData portData=new PortMenuData();
    private final PortPanel port;
    private static final int WARNING=0xffffc774;


    private String pendingName,notice="";
    private PeripheralConfig.View view;
    private ConsoleDropdown<Integer> dropdown;

    public PeripheralPanel(Font font,int screenWidth,int screenHeight,PeripheralConfig.View initial,
                           Consumer<Button> buttons,Consumer<EditBox> fields,Consumer<EditBox> focusName,Consumer<PeripheralConfig.Request> send,
                           Runnable closeAction,Runnable helpAction,IntFunction<String> chemicalName){
        this(font,(screenWidth-Math.min(280,screenWidth-8))/2,(screenHeight-windowHeight(screenHeight,initial))/2,
                Math.min(280,screenWidth-8),windowHeight(screenHeight,initial),initial,buttons,fields,send,closeAction,helpAction,chemicalName,true);
        this.focusName=focusName;
    }
    private static int windowHeight(int screenHeight,PeripheralConfig.View view){
        return Math.min(screenHeight-8,view.resourceInterface()?234:view.sensor() && hasMonitor(view)?193:view.sensor()?174:139);
    }
    public PeripheralPanel(Font font,int x,int y,int panelWidth,int panelHeight,PeripheralConfig.View initial,
                           Consumer<Button> buttons,Consumer<EditBox> fields,Consumer<PeripheralConfig.Request> send,
                           Runnable closeAction,Runnable helpAction,IntFunction<String> chemicalName){
        this(font,x,y,panelWidth,panelHeight,initial,buttons,fields,send,closeAction,helpAction,chemicalName,false);
    }
    private PeripheralPanel(Font font,int x,int y,int panelWidth,int panelHeight,PeripheralConfig.View initial,
                            Consumer<Button> buttons,Consumer<EditBox> fields,Consumer<PeripheralConfig.Request> send,
                            Runnable closeAction,Runnable helpAction,IntFunction<String> chemicalName,boolean standalone){
        this.font=font;this.send=send;
        this.standalone=standalone;
        width=panelWidth;height=panelHeight;
        left=x;top=y;
        transferTop=standalone?93:92;
        controlX=standalone?Math.min(113,width/2):113;
        close=titleButton(buttons,DesktopChrome.CLOSE_FROM_RIGHT,Component.translatable("gui.mainframe.peripheral.close"),closeAction);
        help=titleButton(buttons,DesktopChrome.HELP_FROM_RIGHT,Component.translatable("mainframe.station.help"),helpAction);
        name=new EditBox(font,left+24,top+6,width-83,10,tr("name"));
        name.setBordered(false);name.setMaxLength(48);name.setVisible(false);
        if(standalone)fields.accept(name);
        rename=standalone?titleButton(buttons,52,tr("rename"),this::rename):null;
        reading=button(buttons,controlX,103,width-controlX-8,Component.empty(),()->openSelection(false));
        monitor=button(buttons,controlX,158,width-controlX-8,Component.empty(),this::openMonitor);
        poll=button(buttons,controlX,139,width-controlX-8,Component.empty(),()->openSelection(true));
        range=button(buttons,controlX,157,width-controlX-8,Component.empty(),()->dropdown=new ConsoleDropdown<>(
                rangeButton(),top+22,top+height-4,PlayerDetectionRange.OPTIONS,view.range(),
                PeripheralSettings::rangeText,value->null,value->{dropdown=null;request(Operation.RANGE,value,"");}));
        int portWidth=Math.min(width/2,font.width(ui("resource_interface"))+14);
        portButton=button(buttons,width-8-portWidth,88,portWidth,ui("resource_interface"),
                ()->request(Operation.OPEN_PORT,0,""));
        port=new PortPanel(portData,left+8,top+transferTop,width-16,buttons,id->request(Operation.PORT,id,""),chemicalName);
        if(standalone)port.useWindowStyle(top+38);
        port.enableNumericLimits(font,fields,(id,value)->request(Operation.PORT,id,value));
        port.enableResourceSelection(font,fields,(id,value)->request(Operation.PORT,id,value));
        readingResource=button(buttons,controlX,177,width-controlX-65,Component.translatable("gui.mainframe.port.choose"),()->{
            if(view.input()>=0)port.chooseReading(Input.values()[view.input()],id->request(Operation.READING_RESOURCE,0,id));
        });
        clearReadingResource=button(buttons,width-61,177,53,Component.translatable("gui.mainframe.port.clear"),
                ()->request(Operation.READING_RESOURCE,0,""));
        receive(initial);
    }

    // A live sample must not call EditBox.setValue and move the caret. Only
    // replace an untouched name or a submitted draft when its server name changes.
    static boolean refreshName(String previous,String incoming,String draft,String submitted){
        return !incoming.equals(previous) && !incoming.equals(draft)
                && (previous==null || draft.equals(previous) || draft.equals(submitted));
    }

    public void receive(PeripheralConfig.View data){
        if(data.notice().equals("device_inaccessible") && data.name().isEmpty())return;
        String previous=view==null?null:view.name();
        if(refreshName(previous,data.name(),name.getValue(),pendingName))name.setValue(data.name());
        view=data;
        if(view.nativeTarget()){dropdown=null;port.closePicker();}
        if(!data.name().equals(previous) || !data.notice().isEmpty())pendingName=null;
        if(!data.notice().isEmpty())notice=data.notice();
        portData.set(0,0);
        if(data.port().size()==portData.getCount())
            for(int i=0;i<portData.getCount();i++)portData.set(i,data.port().get(i));


    }

    private Button rangeButton(){return range;}
    private void rename(){
        if(!name.visible){
            name.setValue(view.name());
            name.setVisible(true);
            focusName.accept(name);
            name.moveCursorTo(name.getValue().length(),false);
            name.setHighlightPos(0);
            rename.setMessage(tr("apply"));
            return;
        }
        String value=name.getValue().strip();
        if(!ProgramBook.validDeviceName(value))return;
        endRename();
        if(!value.equals(view.name())){
            pendingName=value;
            request(Operation.RENAME,0,value);
        }
    }

    private void endRename(){
        name.setVisible(false);
        focusName.accept(null);
        rename.setMessage(tr("rename"));
    }

    public void request(Operation operation,int value,String text){
        if(operation!=Operation.REFRESH)notice="";
        send.accept(new PeripheralConfig.Request(view.session(),operation,value,text));
    }

    private Button titleButton(Consumer<Button> register,int fromRight,Component title,Runnable action){
        var button=Button.builder(title,b->action.run()).bounds(left+width-fromRight,top+DesktopChrome.TITLE_CONTROL_Y,
                DesktopChrome.TITLE_CONTROL_WIDTH,DesktopChrome.TITLE_CONTROL_HEIGHT).build();
        register.accept(button);
        return button;
    }
    private Button button(Consumer<Button> register,int x,int y,int w,Component title,Runnable action){
        var button=Button.builder(title,b->action.run()).bounds(left+x,top+y,w,16).build();
        register.accept(button);
        return button;
    }
    private static Component ui(String key,Object... args){return Component.translatable("gui.mainframe.peripheral."+key,args);}
    private static Component tr(String key,Object... args){return Component.translatable("mainframe.station."+key,args);}
    private static Component input(int input){return Component.translatable("gui.mainframe.input."+input);}
    private static Component interval(int ticks){return ui("interval",net.sprocketgames.mainframe.core.NumberText.compact(java.math.BigDecimal.valueOf(ticks*5L,2)));}

    private static boolean hasMonitor(PeripheralConfig.View view){
        return view.monitor()>=0 || view.inputs().stream().anyMatch(i->Input.values()[i].automaticFault()!=null);
    }
    private static Component monitorLabel(int option){return option<0?ui("monitor_off"):input(option);}
    private void openMonitor(){
        var choices=new java.util.ArrayList<Integer>();
        choices.add(-1);
        for(int i:view.inputs())if(Input.values()[i].automaticFault()!=null)choices.add(i);
        dropdown=new ConsoleDropdown<>(monitor,top+22,top+height-4,choices,view.monitor(),PeripheralPanel::monitorLabel,
                option->null,value->{dropdown=null;request(Operation.MONITOR,value,"");});
    }
    private void openSelection(boolean polling){
        var choices=polling?ProgramBook.POLL_INTERVALS:view.inputs();
        if(choices.isEmpty())return;
        dropdown=new ConsoleDropdown<>(polling?poll:reading,top+22,top+height-4,choices,
                polling?view.poll():view.input(),polling?PeripheralPanel::interval:PeripheralPanel::input,
                option->null,value->{
                    dropdown=null;
                    request(polling?Operation.POLL:Operation.READING,value,"");
                });
    }

    public boolean click(double x,double y){
        if(port.click(x,y))return true;
        if(standalone && dropdown==null && rename.isMouseOver(x,y)){rename();return true;}
        if(dropdown==null)return false;
        if(dropdown.contains(x,y)){dropdown.click(x,y);return true;}
        dropdown=null;
        return false;
    }
    public boolean scroll(double amount){return port.scroll(amount) || dropdown!=null && dropdown.scroll(amount);}
    public boolean key(int key){
        if(key==256 && port.closePicker())return true;
        if(dropdown!=null){
            if(key==256){dropdown=null;return true;}
            if(dropdown.key(key))return true;
        }
        if(name.visible && key==256){endRename();return true;}
        if((key==257 || key==335) && name.visible && name.isFocused()){rename();return true;}
        return false;
    }

    public void paint(BasicConsole.ChromeSurface surface,int mx,int my,boolean pressed){
        paint(surface,mx,my,pressed,true);
    }
    public void paint(BasicConsole.ChromeSurface surface,int mx,int my,boolean pressed,boolean chrome){
        String block=view.resourceInterface()?"resource_interface":view.sensor()?"sensor":"actuator";
        var type=Component.translatable("block.mainframe."+block);
        if(chrome){
            DesktopChrome.window(surface,left,top,width,height,ScreenFrame.PANEL,ScreenFrame.TITLE,ScreenFrame.ACCENT);
            surface.item("mainframe:"+block,left+4,top+3);
            if(name.visible)ScreenFrame.windowField(surface,name,left+20,top+2,name.getWidth()+8,16);
            else text(surface,view.name().isBlank()?type:Component.literal(view.name()),24,6,width-80,ScreenFrame.TEXT,mx,my);
        }
        reading.visible=view.sensor() && view.input()>=0;
        monitor.visible=!view.nativeTarget() && view.sensor() && hasMonitor(view);
        poll.visible=!view.nativeTarget() && view.sensor() && view.poll()>0;
        range.visible=view.sensor() && view.range()>0 && view.input()==Input.PLAYER_NEARBY.ordinal();
        readingResource.visible=reading.visible && Input.values()[view.input()].selectable();
        clearReadingResource.visible=readingResource.visible;
        clearReadingResource.active=!view.readingResource().isEmpty();
        portButton.visible=!view.resourceInterface() && !view.portName().isEmpty();
        int sensorGap=portButton.visible && view.sensor()?4:0;
        reading.setY(top+(standalone?97:103+sensorGap));
        poll.setY(top+(standalone?128:139+sensorGap));
        range.setY(top+(standalone?(poll.visible?146:128):157+sensorGap));
        monitor.setY(top+(standalone?165:177+sensorGap));
        readingResource.setY(top+(standalone?(poll.visible?146:128):(monitor.visible?157:177)+sensorGap));
        clearReadingResource.setY(readingResource.getY());
        if(standalone)portButton.setY(top+(view.sensor()?64:114));
        port.update(view.resourceInterface());
        {
            int nameY=standalone?(view.resourceInterface()?39:47):42;
            text(surface,type,8,nameY+4,width-16,ScreenFrame.ACCENT,mx,my);
            if(view.sensor() || view.resourceInterface()){
                Component warning=view.sensor() && !view.linked()?ui("unlinked"):null;
                if(!notice.isEmpty())warning=warning==null?tr(notice):warning.copy().append(" \u00b7 ").append(tr(notice));
                if(warning!=null)rightText(surface,warning,nameY-11,width-16,mx,my);
            }
            var unavailable=Component.translatable("gui.mainframe.unavailable");
            var attached=view.attached().isEmpty()?unavailable:Component.translatable(view.attached());
            int attachedRoom=standalone && view.sensor() && portButton.visible?portButton.getX()-left-12:width-16;
            text(surface,ui("attached",attached),8,nameY+23+(standalone?0:3),attachedRoom,ScreenFrame.TEXT,mx,my);
            if(!view.sensor() && !view.resourceInterface()){
                var status=ui("connection",ui(view.linked()?"linked":"unlinked"));
                boolean warning=standalone && (!view.linked() || !notice.isEmpty());
                text(surface,standalone && !notice.isEmpty()?tr(notice):status,8,standalone?26:82,width-16,
                        warning?WARNING:view.linked()?ScreenFrame.ACCENT:ScreenFrame.MUTED,mx,my);
            }
            if(portButton.visible && (!standalone || !view.sensor()))
                text(surface,Component.literal(view.portName()),8,standalone?118:92,portButton.getX()-left-12,ScreenFrame.MUTED,mx,my);
            if(portButton.visible && standalone && view.sensor() && portButton.isMouseOver(mx,my))
                surface.tooltip(Component.literal(view.portName()),mx,my);
            if(view.resourceInterface()){
                if(standalone)section(surface,ui("transfer_limits"),81,mx,my);
                if(port.open())port.labels((label,x,y)->text(surface,label,x+8,y+transferTop,width-16-x,ScreenFrame.TEXT,mx,my),
                        (rate,x,y)->transferActivity(surface,rate,y+transferTop,mx,my));
                port.paint(surface,font,mx,my,pressed);
            }
            if(view.nativeTarget()){
                int y=standalone?92:108;
                text(surface,ui("native"),8,y,width-16,ScreenFrame.ACCENT,mx,my);
                text(surface,ui("native_source"),8,y+16,width-16,ScreenFrame.TEXT,mx,my);
                text(surface,ui("native_router"),8,y+29,width-16,ScreenFrame.MUTED,mx,my);
            }else if(view.sensor()){
                if(standalone)section(surface,tr("table.readings"),83,mx,my);
                if(reading.visible){
                    text(surface,ui("reading"),8,reading.getY()-top+4,controlX-12,ScreenFrame.MUTED,mx,my);
                    reading.setMessage(input(view.input()));
                    if (dropdown == null && reading.isMouseOver(mx, my)) {
                        surface.tooltip(ui("reading_tip"), mx, my);
                    }
                }
                var value=unavailable;
                if(view.available() && view.input()>=0){
                    String units=net.sprocketgames.mainframe.core.NumberText.unit(BasicConsole.unit(view.input()),view.reading());
                    value=Component.literal(Input.values()[view.input()].format(view.reading())+(units.isEmpty()?"":" "+units));
                }
                text(surface,ui("current_reading",value),8,standalone?116:124+sensorGap,width-16,ScreenFrame.ACCENT,mx,my);
                if(monitor.visible){
                    text(surface,ui("monitor"),8,monitor.getY()-top+4,controlX-12,ScreenFrame.MUTED,mx,my);
                    monitor.setMessage(monitorLabel(view.monitor()));
                    if(dropdown==null && monitor.isMouseOver(mx,my))surface.tooltip(ui("monitor_tip"),mx,my);
                }
                if(poll.visible){
                    text(surface,tr("poll_interval_label"),8,poll.getY()-top+4,controlX-12,ScreenFrame.MUTED,mx,my);
                    poll.setMessage(interval(view.poll()));
                    if(dropdown==null && poll.isMouseOver(mx,my))
                        surface.tooltip(ui("poll_tip"),mx,my);
                }
                if(range.visible){
                    text(surface,Component.translatable(PeripheralSettings.RANGE_LABEL),8,range.getY()-top+4,controlX-12,ScreenFrame.MUTED,mx,my);
                    range.setMessage(PeripheralSettings.rangeText(view.range()));
                    if(dropdown==null && mx>=left+8 && mx<left+width-8 && my>=range.getY() && my<range.getY()+16)
                        surface.tooltip(Component.translatable(PeripheralSettings.RANGE_TOOLTIP),mx,my);
                }
                if(readingResource.visible){
                    var input=Input.values()[view.input()];
                    var resource=net.sprocketgames.mainframe.terminal.DesktopResource.lookup(
                            input.chemical()?"chemical":input.fluid()?"fluid":"item",view.readingResource());
                    if(resource!=null)surface.resource(resource,left+8,readingResource.getY());
                    text(surface,resource==null?Component.translatable("gui.mainframe.port.all"):Component.literal(resource.name()),
                            resource==null?8:28,readingResource.getY()-top+4,controlX-(resource==null?12:32),ScreenFrame.MUTED,mx,my);
                }
            }else if(!view.resourceInterface()){
                var output=view.signal()<0?unavailable:view.portName().isEmpty()?ui("signal_strength",view.signal())
                        :ui(view.signal()>0?"transfer_open":"transfer_closed");
                boolean thermal=view.attached().equals("block.mainframe.combustion_controller")
                        || view.attached().equals("block.mainframe.thermoelectric_controller");
                var control=ui("control",ui(thermal?"thermal_control":view.portName().isEmpty()?"redstone_control":"transfer_control"));
                if(thermal && view.signal()>=0)output=ui(view.signal()>0?"pause_asserted":"pause_released");
                if(standalone)section(surface,control,85,mx,my);
                else text(surface,control,8,110,width-16,ScreenFrame.ACCENT,mx,my);
                text(surface,ui("current_control",output),8,standalone?101:128,width-16,ScreenFrame.TEXT,mx,my);
            }
        }
        if(chrome)for(var button:List.of(close,help,rename)){
            DesktopChrome.iconButton(surface,button==close?"close":button==help?"help_button":name.visible?"batch_confirm":"rename",
                    button.getX(),button.getY(),button.getWidth(),button.getHeight(),
                    button.isMouseOver(mx,my)||button.isFocused(),pressed && button.isMouseOver(mx,my),0xff34474a,ScreenFrame.TITLE);
        }
        if(chrome && rename.isMouseOver(mx,my))surface.tooltip(rename.getMessage(),mx,my);
        for(var button:List.of(reading,monitor,poll,range,portButton,readingResource,clearReadingResource))if(button.visible){
            boolean select=button==monitor || button==reading || button==poll || button==range;
            if(standalone)ScreenFrame.windowButton(surface,font,button,mx,my,null,false,select,pressed);
            else ScreenFrame.button(surface,font,button,mx,my,null,false,select,0,select?11:0);
            if(select)surface.text("▼",button.getX()+button.getWidth()-12,button.getY()+4,ScreenFrame.TEXT);
        }
        if(!standalone && !view.sensor() && !view.resourceInterface() && !notice.isEmpty())
            text(surface,tr(notice),8,height-13,width-16,0xffefbc73,mx,my);
        port.paintPicker(surface,font,mx,my);
        if(dropdown!=null)dropdown.paint(surface,font,mx,my);
    }

    private void section(BasicConsole.ChromeSurface surface,Component title,int y,int mx,int my){
        text(surface,title,8,y,width-16,ScreenFrame.ACCENT,mx,my);
        surface.rect(left+8,top+y+10,width-16,1,ScreenFrame.LINE);
    }

    private void transferActivity(BasicConsole.Surface surface,Component rate,int y,int mx,int my){
        int available=width-16;
        String warningKey=!view.linked()?"status_disconnected":view.signal()==0?"status_blocked":"";
        if(!warningKey.isEmpty()){
            var warning=Component.translatable("gui.mainframe.port."+warningKey);
            int warningWidth=Math.min(font.width(warning),available/2);
            rightText(surface,warning,y,warningWidth,mx,my);
            available-=warningWidth+8;
        }
        text(surface,rate,8,y,available,ScreenFrame.TEXT,mx,my);
    }

    private void rightText(BasicConsole.Surface surface,Component label,int y,int available,int mx,int my){
        if(available<=0)return;
        int textWidth=font.width(BasicConsole.fit(font,label.getString(),available));
        text(surface,label,width-8-textWidth,y,available,WARNING,mx,my);
    }

    private void text(BasicConsole.Surface surface,Component text,int x,int y,int available,int colour,int mx,int my){
        String label=text.getString();
        surface.text(BasicConsole.fit(font,label,available),left+x,top+y,colour);
        if(dropdown==null && font.width(label)>available && mx>=left+x && mx<left+x+available
                && my>=top+y && my<top+y+font.lineHeight)surface.tooltip(text,mx,my);
    }
}
