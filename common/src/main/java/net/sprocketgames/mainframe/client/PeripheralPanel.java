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
    private final Consumer<PeripheralConfig.Request> send;
    private final Button close,rename,reading,poll,range,portButton,help,readingResource,clearReadingResource;
    private final EditBox name;
    private final PortMenuData portData=new PortMenuData();
    private final PortPanel port;


    private String pendingName,notice="";
    private PeripheralConfig.View view;
    private ConsoleDropdown<Integer> dropdown;

    public PeripheralPanel(Font font,int screenWidth,int screenHeight,PeripheralConfig.View initial,
                           Consumer<Button> buttons,Consumer<EditBox> fields,Consumer<PeripheralConfig.Request> send,
                           Runnable closeAction,Runnable helpAction,IntFunction<String> chemicalName){
        this(font,(screenWidth-Math.min(334,screenWidth-12))/2,(screenHeight-Math.min(255,screenHeight-12))/2,
                Math.min(334,screenWidth-12),Math.min(255,screenHeight-12),initial,buttons,fields,send,closeAction,helpAction,chemicalName);
    }
    public PeripheralPanel(Font font,int x,int y,int panelWidth,int panelHeight,PeripheralConfig.View initial,
                           Consumer<Button> buttons,Consumer<EditBox> fields,Consumer<PeripheralConfig.Request> send,
                           Runnable closeAction,Runnable helpAction,IntFunction<String> chemicalName){
        this.font=font;this.send=send;
        width=panelWidth;height=panelHeight;
        left=x;top=y;
        close=titleButton(buttons,DesktopChrome.CLOSE_FROM_RIGHT,Component.translatable("gui.mainframe.peripheral.close"),closeAction);
        help=titleButton(buttons,DesktopChrome.HELP_FROM_RIGHT,Component.translatable("mainframe.station.help"),helpAction);
        int renameWidth=font.width(tr("rename"))+15;
        name=new EditBox(font,left+12,top+47,width-30-renameWidth,10,tr("name"));
        name.setBordered(false);name.setMaxLength(48);
        fields.accept(name);
        rename=button(buttons,width-8-renameWidth,42,renameWidth,tr("rename"),this::rename);
        reading=button(buttons,113,103,width-121,Component.empty(),()->openSelection(false));
        poll=button(buttons,113,139,width-121,Component.empty(),()->openSelection(true));
        range=button(buttons,113,157,width-121,Component.empty(),()->dropdown=new ConsoleDropdown<>(
                rangeButton(),top+22,top+height-4,PlayerDetectionRange.OPTIONS,view.range(),
                PeripheralSettings::rangeText,value->null,value->{dropdown=null;request(Operation.RANGE,value,"");}));
        int portWidth=Math.min(width/2,font.width(ui("resource_interface"))+14);
        portButton=button(buttons,width-8-portWidth,88,portWidth,ui("resource_interface"),
                ()->request(Operation.OPEN_PORT,0,""));
        port=new PortPanel(portData,left+8,top+92,width-16,buttons,id->request(Operation.PORT,id,""),chemicalName);
        port.enableNumericLimits(font,fields,(id,value)->request(Operation.PORT,id,value));
        port.enableResourceSelection(font,fields,(id,value)->request(Operation.PORT,id,value));
        readingResource=button(buttons,113,177,width-178,Component.translatable("gui.mainframe.port.choose"),()->{
            if(view.input()>=0)port.chooseReading(Input.values()[view.input()],id->request(Operation.READING_RESOURCE,0,id));
        });
        clearReadingResource=button(buttons,width-61,177,53,Component.translatable("gui.mainframe.port.clear"),
                ()->request(Operation.READING_RESOURCE,0,""));
        receive(initial);
    }

    public void receive(PeripheralConfig.View data){
        if(data.notice().equals("device_inaccessible") && data.name().isEmpty())return;
        if(view==null || name.getValue().equals(view.name()) || name.getValue().equals(pendingName))name.setValue(data.name());
        view=data;
        if(pendingName!=null)pendingName=null;
        if(!data.notice().isEmpty())notice=data.notice();
        portData.set(0,0);
        if(data.port().size()==portData.getCount())
            for(int i=0;i<portData.getCount();i++)portData.set(i,data.port().get(i));


    }

    private Button rangeButton(){return range;}
    private void rename(){
        if(!rename.active)return;
        pendingName=name.getValue();
        request(Operation.RENAME,0,pendingName);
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
        if((key==257 || key==335) && name.isFocused() && rename.active){rename();return true;}
        return false;
    }

    public void paint(BasicConsole.ChromeSurface surface,int mx,int my,boolean pressed){
        paint(surface,mx,my,pressed,true);
    }
    public void paint(BasicConsole.ChromeSurface surface,int mx,int my,boolean pressed,boolean chrome){
        if(chrome){
        surface.rect(left,top,width,height,ScreenFrame.LINE);
        surface.rect(left+1,top+1,width-2,height-2,ScreenFrame.PANEL);
        surface.rect(left+1,top+1,width-2,20,ScreenFrame.TITLE);
        surface.rect(left+1,top+21,width-2,1,ScreenFrame.ACCENT);
        String block=view.resourceInterface()?"resource_interface":view.sensor()?"sensor":"actuator";
        surface.item("mainframe:"+block,left+5,top+3);
        text(surface,Component.translatable("block.mainframe."+block),25,7,width-69,ScreenFrame.TEXT,mx,my);
        }
        name.setVisible(true);
        rename.visible=true;
        rename.active=!name.getValue().equals(view.name()) && ProgramBook.validDeviceName(name.getValue());
        reading.visible=view.sensor() && view.input()>=0;
        poll.visible=view.sensor() && view.poll()>0;
        range.visible=view.sensor() && view.range()>0 && view.input()==Input.PLAYER_NEARBY.ordinal();
        readingResource.visible=reading.visible && Input.values()[view.input()].selectable();
        clearReadingResource.visible=readingResource.visible;
        clearReadingResource.active=!view.readingResource().isEmpty();
        portButton.visible=!view.resourceInterface() && !view.portName().isEmpty();
        int sensorGap=portButton.visible && view.sensor()?4:0;
        reading.setY(top+103+sensorGap);
        poll.setY(top+139+sensorGap);
        range.setY(top+157+sensorGap);
        readingResource.setY(top+177+sensorGap);
        clearReadingResource.setY(readingResource.getY());
        port.update(view.resourceInterface());
        {
            text(surface,tr("name"),8,31,width-16,ScreenFrame.ACCENT,mx,my);
            surface.rect(left+8,top+42,name.getWidth()+8,16,name.isFocused()?ScreenFrame.ACCENT:ScreenFrame.LINE);
            surface.rect(left+9,top+43,name.getWidth()+6,14,ScreenFrame.FIELD);
            surface.field(name);
            var unavailable=Component.translatable("gui.mainframe.unavailable");
            var attached=view.attached().isEmpty()?unavailable:Component.translatable(view.attached());
            text(surface,ui("attached",attached),8,68,width-16,ScreenFrame.TEXT,mx,my);
            if(!view.resourceInterface())text(surface,ui("connection",ui(view.linked()?"linked":"unlinked")),8,82,width-16,
                    view.linked()?ScreenFrame.ACCENT:ScreenFrame.MUTED,mx,my);
            if(portButton.visible)text(surface,Component.literal(view.portName()),8,92,portButton.getX()-left-12,ScreenFrame.MUTED,mx,my);
            if(view.resourceInterface()){
                text(surface,Component.translatable("gui.mainframe.port."+(view.linked()?(view.signal()>0?"status_open":"status_waiting"):"status_disconnected")),
                        8,82,width-16,ScreenFrame.ACCENT,mx,my);
                port.labels((label,x,y)->text(surface,label,x+8,y+92,width-16-x,ScreenFrame.TEXT,mx,my));
                port.paint(surface,font,mx,my);
            }
            if(view.sensor()){
                if(reading.visible){
                    text(surface,ui("reading"),8,107+sensorGap,101,ScreenFrame.MUTED,mx,my);
                    reading.setMessage(input(view.input()));
                    if (dropdown == null && reading.isMouseOver(mx, my)) {
                        surface.tooltip(ui("reading_tip"), mx, my);
                    }
                }
                var value=unavailable;
                if(view.available() && view.input()>=0){
                    String units=BasicConsole.unit(view.input());
                    value=Component.literal(Input.values()[view.input()].format(view.reading())+(units.isEmpty()?"":" "+units));
                }
                text(surface,ui("current_reading",value),8,124+sensorGap,width-16,ScreenFrame.ACCENT,mx,my);
                if(poll.visible){
                    text(surface,tr("poll_interval_label"),8,143+sensorGap,101,ScreenFrame.MUTED,mx,my);
                    poll.setMessage(interval(view.poll()));
                    if(dropdown==null && poll.isMouseOver(mx,my))
                        surface.tooltip(ui("poll_tip"),mx,my);
                }
                if(range.visible){
                    text(surface,Component.translatable(PeripheralSettings.RANGE_LABEL),8,161+sensorGap,101,ScreenFrame.MUTED,mx,my);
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
                            resource==null?8:28,181+sensorGap,resource==null?101:81,ScreenFrame.MUTED,mx,my);
                }
            }else if(!view.resourceInterface()){
                var output=view.signal()<0?unavailable:view.portName().isEmpty()?ui("signal_strength",view.signal())
                        :ui(view.signal()>0?"transfer_open":"transfer_closed");
                text(surface,ui("control",ui(view.portName().isEmpty()?"redstone_control":"transfer_control")),8,110,width-16,ScreenFrame.ACCENT,mx,my);
                text(surface,ui("current_control",output),8,128,width-16,ScreenFrame.TEXT,mx,my);
            }
        }
        if(chrome)for(var button:List.of(close,help)){
            DesktopChrome.iconButton(surface,button==close?"close":"help_button",
                    button.getX(),button.getY(),button.getWidth(),button.getHeight(),
                    button.isMouseOver(mx,my)||button.isFocused(),pressed && button.isMouseOver(mx,my),0xff34474a,ScreenFrame.TITLE);
        }
        for(var button:List.of(rename,reading,poll,range,portButton,readingResource,clearReadingResource))if(button.visible){
            boolean select=button==reading || button==poll || button==range;
            ScreenFrame.button(surface,font,button,mx,my,null,false,select,0,select?11:0);
            if(select)surface.text("▼",button.getX()+button.getWidth()-12,button.getY()+4,ScreenFrame.TEXT);
        }
        if(!notice.isEmpty())text(surface,tr(notice),8,height-13,width-16,0xffefbc73,mx,my);
        port.paintPicker(surface,font,mx,my);
        if(dropdown!=null)dropdown.paint(surface,font,mx,my);
    }

    private void text(BasicConsole.Surface surface,Component text,int x,int y,int available,int colour,int mx,int my){
        String label=text.getString();
        surface.text(BasicConsole.fit(font,label,available),left+x,top+y,colour);
        if(dropdown==null && font.width(label)>available && mx>=left+x && mx<left+x+available
                && my>=top+y && my<top+y+font.lineHeight)surface.tooltip(text,mx,my);
    }
}
