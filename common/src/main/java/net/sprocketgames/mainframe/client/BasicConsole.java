package net.sprocketgames.mainframe.client;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.sprocketgames.mainframe.core.StarterPower;
import net.sprocketgames.mainframe.core.StarterRule.Input;
import net.sprocketgames.mainframe.runtime.BasicComputerSync;
import net.sprocketgames.mainframe.runtime.PortMenuData;
import net.sprocketgames.mainframe.runtime.StarterController;

public final class BasicConsole {
    public static final int WIDTH=310, HEIGHT=204;
    public enum Page { STATUS, DEVICES, AUTOMATION, HELP }
    private static final String[] SECTIONS={"intro","smelting","power","connecting","first_rule","upgrade"};
    private static final int[] PARAGRAPHS={1,4,2,4,6,2};
    private static final WeakHashMap<Object,HashSet<UUID>> VISITS=new WeakHashMap<>();
    private static final int CONTENT_TOP=44;
    public record State(Component sensor,Component actuator,boolean hasSensor,boolean hasActuator,
                        int sensors,int actuators,int input,int comparison,int threshold,int margin,
                        boolean enabled,int reading,int status,int charge) {}
    public record NumberEdit(int threshold,int margin,boolean enable) {}
    public interface Surface extends ScreenFrame.Surface {
        void clip(int x,int y,int w,int h);
        void unclip();
        void item(String id,int x,int y);
        void field(EditBox field);
        void tooltip(Component message,int x,int y);
    }
    private record Line(FormattedCharSequence value,int x,int y,int colour) {}
    private record Icon(String item,int y) {}

    private final Font font;
    private final int left,top,width,height,contentX,contentWidth;
    private final Button[] rule=new Button[10];
    private final EnumMap<Page,Button> navigation=new EnumMap<>(Page.class);
    private final EnumMap<Page,Integer> scroll=new EnumMap<>(Page.class);
    private final List<Button> buttons=new ArrayList<>();
    private final List<Line> lines=new ArrayList<>();
    private final List<Icon> icons=new ArrayList<>();
    private final PortPanel port;
    private final Button connecting,firstRule,automationHelp;
    private final EditBox threshold,margin;
    private final Consumer<NumberEdit> numbers;
    private final IntConsumer action;
    private Page page=Page.HELP;
    private State state;
    private BasicComputerSync.Snapshot snapshot;
    private UUID computer;
    private int cursor,maxScroll,pendingSection=-1,barY=-1,barFill;
    private int oldThreshold=-1,oldMargin=-1;
    private boolean editor,editorRequested,restoring;
    private String pendingThreshold,pendingMargin;

    public BasicConsole(Font font,int left,int top,int width,int height,PortMenuData portData,
                        Consumer<Button> register,Consumer<EditBox> registerField,IntConsumer action,
                        Consumer<NumberEdit> numbers,Runnable close,IntFunction<String> chemicalName){
        this.font=font;this.left=left;this.top=top;this.width=width;this.height=height;
        this.action=action;this.numbers=numbers;
        contentX=left+94;contentWidth=width-104;
        for(Page choice:Page.values()){
            int y=choice==Page.HELP?top+height-23:top+32+22*choice.ordinal();
            navigation.put(choice,button(register,left+8,y,72,label(choice),()->select(choice)));
        }
        button(register,left+width-55,top+3,49,ui("close"),close);
        int half=(contentWidth-6)/2;
        rule[0]=control(register,0,contentX,49,half,"sensor");
        rule[1]=control(register,1,contentX+half+6,49,contentWidth-half-6,"actuator");
        rule[2]=control(register,2,contentX,67,contentWidth,"reading");
        rule[3]=control(register,3,contentX,91,half,"comparison");
        rule[4]=control(register,4,contentX+half+6,91,16,"threshold");
        rule[5]=control(register,5,contentX+contentWidth-16,91,16,"threshold");
        rule[7]=control(register,7,contentX+half+6,112,16,"margin");
        rule[8]=control(register,8,contentX+contentWidth-16,112,16,"margin");
        rule[6]=control(register,6,contentX+contentWidth-76,151,76,null);
        rule[9]=control(register,9,contentX,151,76,null);
        threshold=field(registerField,contentX+half+24,top+91,contentWidth-half-42,"threshold");
        margin=field(registerField,contentX+half+24,top+112,contentWidth-half-42,"margin");
        port=new PortPanel(portData,contentX,top+50,contentWidth,register,action,chemicalName);
        connecting=button(register,contentX,top+height-23,contentWidth,ui("help.connecting"),()->openHelp(3));
        firstRule=button(register,contentX,top+height-23,contentWidth,ui("first_rule_button"),()->editorRequested=true);
        automationHelp=button(register,left+width-107,top+25,97,ui("automation_help_button"),()->openHelp(4));
    }
    public Page page(){return page;}
    static Page openingPage(Object session,UUID id){
        return VISITS.computeIfAbsent(session,key->new HashSet<>()).add(id)?Page.HELP:Page.STATUS;
    }
    private void select(Page choice){
        if(page!=choice)editorRequested=false;
        page=choice;maxScroll=0;pendingSection=-1;
    }
    private void openHelp(int section){select(Page.HELP);pendingSection=section;}
    private static Component key(String key){return Component.translatable("gui.mainframe."+key);}
    private static Component ui(String key,Object... args){return Component.translatable("gui.mainframe.console."+key,args);}
    private static Component label(Page page){return ui(page.name().toLowerCase(Locale.ROOT));}
    static Integer numeric(String text){
        try{
            int value=Integer.parseInt(text);
            return value>=0 && value<=StarterController.MAX_CONTROL_VALUE?value:null;
        }catch(NumberFormatException ex){return null;}
    }
    static boolean showEditor(boolean configured,boolean requested){return configured || requested;}
    static boolean canConfigure(int sensors,int outputs){return sensors>0 && outputs>0;}
    private Button button(Consumer<Button> register,int x,int y,int width,Component label,Runnable click){
        var b=Button.builder(label,ignored->click.run()).bounds(x,y,width,16).build();
        register.accept(b);buttons.add(b);return b;
    }
    private Button control(Consumer<Button> register,int id,int x,int y,int width,String hint){
        var b=button(register,x,top+y,width,switch(id){
            case 4,7 -> Component.literal("-");
            case 5,8 -> Component.literal("+");
            case 9 -> key("save_rule");
            default -> Component.empty();
        },()->control(id));
        if(hint!=null)b.setTooltip(Tooltip.create(ui("tip."+hint)));
        b.visible=false;
        return b;
    }
    private EditBox field(Consumer<EditBox> register,int x,int y,int width,String name){
        var box=new EditBox(font,x,y,Math.max(18,width),16,ui(name));
        box.setMaxLength(32);
        box.setTooltip(Tooltip.create(ui("tip."+name)));
        box.setVisible(false);
        box.setResponder(value->{if(!restoring){pendingThreshold=null;pendingMargin=null;}});
        register.accept(box);
        return box;
    }
    private boolean dirty(){
        return state!=null && (!threshold.getValue().equals(Integer.toString(state.threshold))
                || !margin.getValue().equals(Integer.toString(state.margin)));
    }
    public boolean enter(){
        if(!editor || !(threshold.isFocused() || margin.isFocused()))return false;
        submit(false);return true;
    }
    private void submit(boolean enable){
        Integer t=numeric(threshold.getValue()),m=numeric(margin.getValue());
        if(t==null || m==null)return;
        pendingThreshold=threshold.getValue();pendingMargin=margin.getValue();
        numbers.accept(new NumberEdit(t,m,enable));
    }
    private void control(int id){
        if(state==null)return;
        if(id==6 && !state.enabled && dirty()){submit(true);return;}
        if(id==4 || id==5 || id==7 || id==8){
            var box=id<=5?threshold:margin;
            Integer value=numeric(box.getValue());
            if(value==null)return;
            if(dirty()){
                box.setValue(Integer.toString(Math.clamp(value+(id==4 || id==7?-1:1),0,StarterController.MAX_CONTROL_VALUE)));
                submit(false);
                return;
            }
        }
        action.accept(id);
    }
    private void syncFields(State value){
        restoring=true;
        if(oldThreshold<0 || oldThreshold!=value.threshold && (!threshold.isFocused()
                || threshold.getValue().equals(Integer.toString(oldThreshold)) || threshold.getValue().equals(pendingThreshold)))
            threshold.setValue(Integer.toString(value.threshold));
        if(oldMargin<0 || oldMargin!=value.margin && (!margin.isFocused()
                || margin.getValue().equals(Integer.toString(oldMargin)) || margin.getValue().equals(pendingMargin)))
            margin.setValue(Integer.toString(value.margin));
        oldThreshold=value.threshold;oldMargin=value.margin;restoring=false;
    }
    private String blocked(State s){
        if(snapshot==null)return "checking";
        String problem=switch(snapshot.blockReason()){
            case 1 -> "missing_sensor";
            case 2 -> "missing_output";
            case 3 -> "unavailable_sensor";
            case 4 -> "unavailable_output";
            case 5 -> "wiring_fault";
            case 6 -> "access_denied";
            case 7 -> "unsupported_reading";
            case 8 -> "needs_power";
            default -> null;
        };
        if(problem!=null)return problem;
        if(numeric(threshold.getValue())==null)return "invalid_threshold";
        if(numeric(margin.getValue())==null)return "invalid_margin";
        return null;
    }
    private void update(State s,boolean disk,boolean writable){
        syncFields(s);
        editor=page==Page.AUTOMATION && showEditor(snapshot!=null && snapshot.configured(),editorRequested);
        for(var control:rule)control.visible=editor;
        threshold.setVisible(editor);margin.setVisible(editor);
        if(!editor){threshold.setFocused(false);margin.setFocused(false);}
        rule[0].active=s.sensors>0;rule[1].active=s.actuators>0;
        rule[0].setMessage(s.sensor);rule[1].setMessage(s.actuator);
        rule[2].setMessage(key("input."+s.input));rule[3].setMessage(key("comparison."+s.comparison));
        rule[6].active=s.enabled || blocked(s)==null;
        rule[6].setMessage(ui(s.enabled?"disable":"enable"));
        rule[9].visible=editor && disk;rule[9].active=writable;
        firstRule.visible=page==Page.AUTOMATION && !editor;
        firstRule.active=canConfigure(s.sensors,s.actuators);
        automationHelp.visible=editor;
        port.update(page==Page.DEVICES);
        connecting.visible=page==Page.DEVICES && !port.open();
    }
    public boolean scroll(double x,double y,double amount){
        if(amount==0 || maxScroll<=0 || x<contentX || x>=left+width || y<top+CONTENT_TOP || y>=bodyBottom())return false;
        scroll.put(page,Math.clamp(scroll.getOrDefault(page,0)-(int)Math.copySign(22,amount),0,maxScroll));
        return true;
    }
    public boolean scrollTo(double x,double y){
        int start=top+CONTENT_TOP,end=bodyBottom();
        if(maxScroll<=0 || x<left+width-11 || x>left+width-3 || y<start || y>=end)return false;
        scroll.put(page,Math.clamp((int)((y-start)*maxScroll/(end-start)),0,maxScroll));
        return true;
    }
    private int bodyBottom(){return top+height-(connecting.visible || firstRule.visible?28:7);}
    private void add(Component value,int x,int width,int colour,int gap){
        for(var line:font.split(value,Math.max(1,width))){
            lines.add(new Line(line,x,cursor,colour));cursor+=font.lineHeight+2;
        }
        cursor+=gap;
    }
    private void paragraph(Component value){add(value,0,contentWidth-7,ScreenFrame.TEXT,4);}
    private void heading(Component value){add(value,0,contentWidth-7,ScreenFrame.ACCENT,3);}
    private void help(){
        for(int i=0;i<SECTIONS.length;i++){
            if(i>0)cursor+=Math.max(0,font.lineHeight+2-4);
            if(pendingSection==i)scroll.put(Page.HELP,cursor);
            heading(ui("help."+SECTIONS[i]));
            if(SECTIONS[i].equals("power")){
                paragraph(ui("help.power.1"));
                for(int n=1;n<=3;n++)paragraph(ui("help.generation."+n));
                paragraph(ui("help.power.2"));
            }else for(int n=1;n<=PARAGRAPHS[i];n++)paragraph(ui("help."+SECTIONS[i]+"."+n));
        }
        pendingSection=-1;
    }
    private void devices(){
        heading(ui("connected_devices"));
        if(snapshot==null || snapshot.checking()){paragraph(ui("checking"));return;}
        if(snapshot.devices().isEmpty()){
            paragraph(switch(snapshot.blockReason()){
                case 5 -> key("status.4");
                case 6 -> key("status.5");
                case 8 -> key("status.6");
                default -> ui("no_devices");
            });
            return;
        }
        for(var d:snapshot.devices()){
            int top=cursor;
            icons.add(new Icon(d.type(),top));
            int width=contentWidth-28;
            add(d.name().isBlank()?Component.translatable(d.block()):Component.literal(d.name()),20,width,ScreenFrame.TEXT,0);
            if(d.input()>=0)add(ui("device_reading",key("input."+d.input())),20,width,ScreenFrame.MUTED,0);
            if(!d.attachment().isEmpty())add(ui("device_attachment",Component.translatable(d.attachment())),20,width,ScreenFrame.MUTED,0);
            if(d.jobs()>=0)add(ui("device_jobs",d.jobs()),20,width,ScreenFrame.MUTED,0);
            add(Component.translatable(d.online()?"mainframe.hardware.ui.assembly.connected":"mainframe.hardware.ui.assembly.unavailable"),
                    20,width,d.online()?ScreenFrame.ACCENT:ScreenFrame.MUTED,0);
            cursor=Math.max(top+16,cursor)+5;
        }
        if(snapshot.portAvailable())paragraph(ui("interface_hint"));
    }
    private void status(State s){
        var format=NumberFormat.getIntegerInstance(Locale.UK);
        heading(ui("power_section"));
        add(ui("reserve",format.format(s.charge),format.format(StarterPower.CAPACITY)),0,contentWidth,ScreenFrame.TEXT,1);
        barY=cursor;barFill=s.charge*(contentWidth-7)/StarterPower.CAPACITY;
        cursor+=9;
        paragraph(ui("recharge"));
        heading(ui("smelting_section"));
        add(ui("capacity",StarterPower.MANUFACTURING_MIPS),0,contentWidth,ScreenFrame.TEXT,0);
        add(ui("furnace_count",snapshot==null?key("unavailable"):snapshot.furnaces()),0,contentWidth,ScreenFrame.TEXT,0);
        add(ui("active_jobs",snapshot==null?key("unavailable"):snapshot.jobs()),0,contentWidth,ScreenFrame.TEXT,4);
        heading(ui("automation"));
        add(ui("one_rule"),0,contentWidth,ScreenFrame.TEXT,0);
        add(ui("rule_status",snapshot==null?key("unavailable"):ui(!snapshot.configured()?"not_configured":s.enabled?"enabled_status":"disabled_status")),
                0,contentWidth,ScreenFrame.TEXT,0);
        if(s.status>=3 && s.enabled)add(key("status."+s.status),0,contentWidth,ScreenFrame.MUTED,0);
    }
    private void emptyAutomation(State s){
        paragraph(ui("automation_empty"));
        paragraph(ui("automation_connect"));
        int bodyHeight=bodyBottom()-top-CONTENT_TOP;
        cursor=Math.max(cursor,bodyHeight-2*(font.lineHeight+2));
        add(ui("sensor_count",s.sensors),0,contentWidth,ScreenFrame.TEXT,0);
        add(ui("actuator_count",s.actuators),0,contentWidth,ScreenFrame.TEXT,0);
    }
    private static String unit(int input){
        return switch(Input.values()[input]){
            case STORED_FE,FE_CAPACITY,ENERGY_FLOW,CPU_BACKUP_DRAW -> "FE";
            case STORED_FLUID,FLUID_CAPACITY,FLUID_FLOW,MEKANISM_CHEMICAL,MEKANISM_CHEMICAL_FLOW,CHEMICAL_CAPACITY,COOLANT_VOLUME -> "mB";
            case CPU_SUPPLY -> "FE/t";
            case COOLANT_CIRCULATION -> "mB/t";
            case COOLANT_HEAT -> "mHU/t";
            case CREATE_RPM -> "RPM";
            case CPU_TEMPERATURE -> "°C";
            case CPU_WORK -> "MIPS";
            case CPU_FREE_RULES -> "GB";
            case CPU_FREE_STORAGE -> "MB";
            case MEKANISM_JOULES -> "J";
            default -> "";
        };
    }
    private void automation(Surface surface,State s,int mx,int my){
        int half=(contentWidth-6)/2;
        text(surface,key("sensor"),contentX,top+40,half,ScreenFrame.MUTED);
        text(surface,key("actuator"),contentX+half+6,top+40,half,ScreenFrame.MUTED);
        text(surface,ui("threshold"),contentX+half+6,top+83,half,ScreenFrame.MUTED);
        text(surface,ui("margin"),contentX,top+116,half,ScreenFrame.MUTED);
        String unit=unit(s.input);
        String amount=Input.values()[s.input].format(s.reading)+(unit.isEmpty()?"":" "+unit);
        var reading=s.reading<0?key("unavailable"):Component.literal(amount);
        text(surface,ui("reading",reading),contentX,top+134,contentWidth,ScreenFrame.MUTED);
        if(mx>=contentX && mx<contentX+contentWidth && my>=top+132 && my<top+145)
            surface.tooltip(ui("tip.live"),mx,my);
        String problem=s.enabled?null:blocked(s);
        if(problem!=null){
            int y=top+168;
            for(var line:font.split(problem.equals("unsupported_reading")?key("status.3"):ui(problem),contentWidth)){
                if(y+font.lineHeight>top+height-5)break;
                surface.text(line,contentX,y,ScreenFrame.TEXT);y+=font.lineHeight;
            }
        }else if(s.enabled)text(surface,key("status."+s.status),contentX,top+169,contentWidth,ScreenFrame.MUTED);
    }
    public void render(Surface surface,Component title,State state,BasicComputerSync.Snapshot snapshot,Object session,
                       boolean hasFloppy,boolean writableFloppy,int mouseX,int mouseY){
        if(snapshot!=null && !snapshot.computer().equals(computer)){
            computer=snapshot.computer();page=openingPage(session,computer);
            editorRequested=false;
        }
        this.state=state;this.snapshot=snapshot;
        update(state,hasFloppy,writableFloppy);
        surface.rect(left,top,width,height,ScreenFrame.LINE);
        surface.rect(left+1,top+1,width-2,height-2,ScreenFrame.PANEL);
        surface.rect(left+1,top+1,width-2,20,ScreenFrame.TITLE);
        surface.rect(left+1,top+21,width-2,1,ScreenFrame.ACCENT);
        text(surface,title,left+8,top+7,width-70,ScreenFrame.TEXT);
        surface.rect(left+86,top+28,1,height-36,ScreenFrame.LINE);
        text(surface,port.open()?ui("resource_interface"):label(page),contentX,top+30,contentWidth,ScreenFrame.ACCENT);
        lines.clear();icons.clear();cursor=0;maxScroll=0;barY=-1;
        if(port.open())port.labels((label,x,y)->text(surface,label,contentX+x,top+50+y,contentWidth-x,ScreenFrame.TEXT));
        else if(editor)automation(surface,state,mouseX,mouseY);
        else{
            switch(page){
                case HELP -> help();
                case DEVICES -> devices();
                case STATUS -> status(state);
                case AUTOMATION -> emptyAutomation(state);
            }
            int start=top+CONTENT_TOP,height=bodyBottom()-start;
            maxScroll=Math.max(0,cursor-height);
            int offset=Math.clamp(scroll.getOrDefault(page,0),0,maxScroll);
            scroll.put(page,offset);
            surface.clip(contentX,start,contentWidth,height);
            if(barY>=0){
                surface.rect(contentX,start+barY-offset,contentWidth-7,4,ScreenFrame.FIELD);
                if(barFill>0)surface.rect(contentX,start+barY-offset,barFill,4,ScreenFrame.ACCENT);
            }
            for(var line:lines)surface.text(line.value,contentX+line.x,start+line.y-offset,line.colour);
            for(var icon:icons)surface.item(icon.item,contentX,start+icon.y-offset);
            surface.unclip();
            if(maxScroll>0){
                int thumb=Math.max(12,height*height/cursor);
                int x=left+width-8;
                surface.rect(x,start,4,height,ScreenFrame.FIELD);
                surface.rect(x,start+(height-thumb)*offset/maxScroll,4,thumb,ScreenFrame.ACCENT);
            }
        }
        int footer=top+height-47;
        text(surface,ui(state.charge>0?"powered":"no_power"),left+8,footer,72,state.charge>0?ScreenFrame.ACCENT:0xffefbc73);
        text(surface,ui("charge_percent",state.charge*100/StarterPower.CAPACITY),left+8,footer+15,72,ScreenFrame.MUTED);
        for(var b:buttons)if(b.visible)ScreenFrame.button(surface,font,b,mouseX,mouseY,null,b==navigation.get(page),false);
        if(editor){
            surface.field(threshold);surface.field(margin);
            String[] hints={"sensor","actuator","reading","comparison","threshold","threshold",null,"margin","margin"};
            for(int i=0;i<hints.length;i++)if(hints[i]!=null && rule[i].isMouseOver(mouseX,mouseY))
                surface.tooltip(ui("tip."+hints[i]),mouseX,mouseY);
        }
        port.paint(surface,font,mouseX,mouseY);
    }
    private void text(ScreenFrame.Surface surface,Component message,int x,int y,int available,int colour){
        String value=message.getString();
        if(font.width(value)>available)value=font.plainSubstrByWidth(value,Math.max(0,available-font.width("…")))+"…";
        surface.text(value,x,y,colour);
    }
}
