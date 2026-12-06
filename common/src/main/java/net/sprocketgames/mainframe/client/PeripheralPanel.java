package net.sprocketgames.mainframe.client;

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
    private final Button close,rename,reading,poll,range,portButton,back,portRename,portMode;
    private final EditBox name, portName;
    private final PortMenuData portData=new PortMenuData();
    private final PortPanel port;
    private boolean portOpen, namingPort;
    private String pendingPortName;
    private String pendingName,notice="";
    private PeripheralConfig.View view;
    private ConsoleDropdown<Integer> dropdown;

    public PeripheralPanel(Font font,int screenWidth,int screenHeight,PeripheralConfig.View initial,
                           Consumer<Button> buttons,Consumer<EditBox> fields,Consumer<PeripheralConfig.Request> send,
                           Runnable closeAction,IntFunction<String> chemicalName){
        this.font=font;this.send=send;
        width=Math.min(282,screenWidth-12);
        height=Math.min(202,screenHeight-12);
        left=(screenWidth-width)/2;top=(screenHeight-height)/2;
        close=button(buttons,width-47,3,41,ui("close"),closeAction);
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
        portButton=button(buttons,width-8-portWidth,79,portWidth,ui("resource_interface"),()->{
            portOpen=true;namingPort=!portData.available();
        });
        back=button(buttons,8,27,58,tr("back"),()->portOpen=false);
        port=new PortPanel(portData,left+8,top+44,width-16,buttons,id->request(Operation.PORT,id,""),chemicalName);
        port.enableNumericLimits(font,fields,(id,value)->request(Operation.PORT,id,value));
        portName=new EditBox(font,left+12,top+63,width-30-renameWidth,10,tr("connected_interface_name"));
        portName.setBordered(false);portName.setMaxLength(48);portName.setVisible(false);
        fields.accept(portName);
        portRename=button(buttons,width-8-renameWidth,58,renameWidth,tr("rename"),()->{
            pendingPortName=portName.getValue();request(Operation.PORT_RENAME,0,pendingPortName);
        });
        portMode=button(buttons,width-129,27,121,Component.empty(),()->namingPort=!namingPort);
        receive(initial);
    }

    public void receive(PeripheralConfig.View data){
        if(data.notice().equals("device_inaccessible") && data.name().isEmpty())return;
        if(view==null || name.getValue().equals(view.name()) || name.getValue().equals(pendingName))name.setValue(data.name());
        if(view==null || !portName.isFocused() || portName.getValue().equals(view.portName())
                || portName.getValue().equals(pendingPortName))portName.setValue(data.portName());
        pendingPortName=null;
        view=data;
        if(pendingName!=null)pendingName=null;
        if(!data.notice().isEmpty())notice=data.notice();
        portData.set(0,0);
        if(data.port().size()==portData.getCount())
            for(int i=0;i<portData.getCount();i++)portData.set(i,data.port().get(i));
        if(!portData.available())namingPort=true;
        if(!portData.available() && data.portName().isEmpty())portOpen=false;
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
        if(dropdown==null)return false;
        if(dropdown.contains(x,y)){dropdown.click(x,y);return true;}
        dropdown=null;
        return false;
    }
    public boolean scroll(double amount){return dropdown!=null && dropdown.scroll(amount);}
    public boolean key(int key){
        if(dropdown!=null){
            if(key==256){dropdown=null;return true;}
            if(dropdown.key(key))return true;
        }
        if((key==257 || key==335) && name.isFocused() && rename.active){rename();return true;}
        if((key==257 || key==335) && portName.isFocused() && portRename.active && portRename.visible){
            pendingPortName=portName.getValue();request(Operation.PORT_RENAME,0,pendingPortName);return true;
        }
        return false;
    }

    public void paint(BasicConsole.Surface surface,int mx,int my){
        surface.rect(left,top,width,height,ScreenFrame.LINE);
        surface.rect(left+1,top+1,width-2,height-2,ScreenFrame.PANEL);
        surface.rect(left+1,top+1,width-2,20,ScreenFrame.TITLE);
        surface.rect(left+1,top+21,width-2,1,ScreenFrame.ACCENT);
        text(surface,Component.translatable(view.sensor()?"block.mainframe.sensor":"block.mainframe.actuator"),
                8,7,width-59,ScreenFrame.TEXT,mx,my);
        name.setVisible(!portOpen);
        if(portOpen)name.setFocused(false);
        rename.visible=!portOpen;
        rename.active=!name.getValue().equals(view.name()) && ProgramBook.validDeviceName(name.getValue());
        reading.visible=!portOpen && view.sensor() && view.input()>=0;
        poll.visible=!portOpen && view.sensor() && view.poll()>0;
        range.visible=!portOpen && view.sensor() && view.range()>0
                && view.input()!=Input.REDSTONE_INPUT.ordinal();
        portButton.visible=!portOpen && (portData.available() || !view.portName().isEmpty());
        back.visible=portOpen;
        portMode.visible=portOpen && portData.available() && !view.portName().isEmpty();
        portMode.setMessage(namingPort?ui("transfer_limits"):tr("connected_interface_name"));
        portRename.visible=portOpen && namingPort && !view.portName().isEmpty();
        portRename.active=portRename.visible && !portName.getValue().equals(view.portName())
                && ProgramBook.validDeviceName(portName.getValue());
        portName.setVisible(portRename.visible);
        if(!portRename.visible)portName.setFocused(false);
        port.update(portOpen && !namingPort);
        if(portOpen && namingPort){
            text(surface,tr("connected_interface_name"),8,47,width-16,ScreenFrame.ACCENT,mx,my);
            surface.rect(left+8,top+58,portName.getWidth()+8,16,portName.isFocused()?ScreenFrame.ACCENT:ScreenFrame.LINE);
            surface.rect(left+9,top+59,portName.getWidth()+6,14,ScreenFrame.FIELD);
            surface.field(portName);
        }else if(portOpen){
            port.labels((label,x,y)->text(surface,label,x+8,y+44,width-16-x,ScreenFrame.TEXT,mx,my));
            port.paint(surface,font,mx,my);
        }else{
            text(surface,tr("name"),8,31,width-16,ScreenFrame.ACCENT,mx,my);
            surface.rect(left+8,top+42,name.getWidth()+8,16,name.isFocused()?ScreenFrame.ACCENT:ScreenFrame.LINE);
            surface.rect(left+9,top+43,name.getWidth()+6,14,ScreenFrame.FIELD);
            surface.field(name);
            var unavailable=Component.translatable("gui.mainframe.unavailable");
            var attached=view.attached().isEmpty()?unavailable:Component.translatable(view.attached());
            text(surface,ui("attached",attached),8,68,width-16,ScreenFrame.TEXT,mx,my);
            text(surface,ui("connection",ui(view.linked()?"linked":"unlinked")),8,84,
                    portButton.visible?portButton.getX()-left-13:width-16,
                    view.linked()?ScreenFrame.ACCENT:ScreenFrame.MUTED,mx,my);
            surface.rect(left+8,top+99,width-16,1,ScreenFrame.LINE);
            if(view.sensor()){
                if(reading.visible){
                    text(surface,ui("reading"),8,107,101,ScreenFrame.MUTED,mx,my);
                    reading.setMessage(input(view.input()));
                }
                var value=unavailable;
                if(view.available() && view.input()>=0){
                    String units=BasicConsole.unit(view.input());
                    value=Component.literal(Input.values()[view.input()].format(view.reading())+(units.isEmpty()?"":" "+units));
                }
                text(surface,ui("current_reading",value),8,124,width-16,ScreenFrame.ACCENT,mx,my);
                if(poll.visible){
                    text(surface,tr("poll_interval_label"),8,143,101,ScreenFrame.MUTED,mx,my);
                    poll.setMessage(interval(view.poll()));
                }
                if(range.visible){
                    text(surface,Component.translatable(PeripheralSettings.RANGE_LABEL),8,161,101,ScreenFrame.MUTED,mx,my);
                    range.setMessage(PeripheralSettings.rangeText(view.range()));
                    if(dropdown==null && mx>=left+8 && mx<left+width-8 && my>=range.getY() && my<range.getY()+16)
                        surface.tooltip(Component.translatable(PeripheralSettings.RANGE_TOOLTIP),mx,my);
                }
            }else{
                var output=view.signal()<0?unavailable:Component.translatable("gui.mainframe.status."+(view.signal()>0?1:2));
                text(surface,output,8,110,width-16,ScreenFrame.ACCENT,mx,my);
            }
        }
        for(var button:List.of(close,rename,reading,poll,range,portButton,back,portMode,portRename))if(button.visible){
            boolean select=button==reading || button==poll || button==range;
            ScreenFrame.button(surface,font,button,mx,my,null,false,select,0,select?11:0);
            if(select)surface.text("▼",button.getX()+button.getWidth()-12,button.getY()+4,ScreenFrame.TEXT);
        }
        if(!notice.isEmpty())text(surface,tr(notice),8,height-13,width-16,0xffefbc73,mx,my);
        if(dropdown!=null)dropdown.paint(surface,font,mx,my);
    }

    private void text(BasicConsole.Surface surface,Component text,int x,int y,int available,int colour,int mx,int my){
        String label=text.getString();
        surface.text(BasicConsole.fit(font,label,available),left+x,top+y,colour);
        if(dropdown==null && font.width(label)>available && mx>=left+x && mx<left+x+available
                && my>=top+y && my<top+y+font.lineHeight)surface.tooltip(text,mx,my);
    }
}
