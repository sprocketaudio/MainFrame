package net.sprocketgames.mainframe.client;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.core.BlockPos;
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
    public static final int WIDTH=440, HEIGHT=235;
    public enum Page { STATUS, DEVICES, AUTOMATION, HELP }
    private static final String[] SECTIONS={"intro","smelting","power","connecting","first_rule","upgrade"};
    private static final int[] PARAGRAPHS={1,4,2,4,8,2};
    private static final int CONTENT_TOP=44;
    public record State(int input,int comparison,int threshold,int margin,
                        boolean enabled,int reading,int status,int charge) {}
    public record NumberEdit(int threshold,int margin,int strength,boolean enable) {}
    public interface Surface extends ScreenFrame.Surface {
        void clip(int x,int y,int w,int h);
        void unclip();
        void item(String id,int x,int y);
        default void resource(net.sprocketgames.mainframe.terminal.DesktopResource resource,int x,int y){item(resource.id(),x,y);}
        void field(EditBox field);
        void smallText(FormattedCharSequence value,int x,int y,int colour);
        default void overlay(Runnable paint){paint.run();}
        void tooltip(Component message,int x,int y);
    }
    public interface ChromeSurface extends Surface, net.sprocketgames.mainframe.terminal.DesktopChrome.Surface {}
    private record Line(FormattedCharSequence value,int x,int y,int colour) {}
    private record Icon(String item,int y) {}
    private record CellHint(Component label,int x,int y,int width) {}
    record EditorLayout(int sensor,int reading,int condition,int threshold,int margin,
                        int live,int divider,int then,int actuator,int action,int strength,int falseMode,int footer) {
        static EditorLayout fit(int height){
            int spacing=height>=225?20:Math.clamp((height-100)/6,15,18);
            int sensor=46,reading=sensor+spacing;
            int live=reading+18,condition=reading+spacing+13,margin=condition+2*spacing;
            int divider=margin+24,then=divider+10;
            int actuator=then+13;
            return new EditorLayout(sensor,reading,condition,condition+spacing,margin,
                    live,divider,then,actuator,actuator+spacing,actuator+2*spacing,actuator+3*spacing,height-23);
        }
    }
    public static int fitWidth(int width){return Math.min(WIDTH,width-8);}
    public static int fitHeight(int height){return Math.min(HEIGHT,height-8);}
    private record Bar(int y,int fill) {}

    private final Font font;
    private final int left,top,width,height,contentX,contentWidth,labelWidth;
    private final EditorLayout editorLayout;
    private final Button[] rule=new Button[14];
    private final int[] ruleY=new int[rule.length];
    private static final int ACTION=10, STRENGTH_DOWN=11, STRENGTH_UP=12, FALSE_MODE=13;
    private final EnumMap<Page,Button> navigation=new EnumMap<>(Page.class);
    private final EnumMap<Page,Integer> scroll=new EnumMap<>(Page.class);
    private final List<Button> buttons=new ArrayList<>();
    private final List<Line> lines=new ArrayList<>();
    private final List<Icon> icons=new ArrayList<>();
    private final List<CellHint> cellHints=new ArrayList<>();
    private final List<Bar> bars=new ArrayList<>();
    private final PortPanel port;
    private final Button connecting,firstRule,portNavigation,closeButton;
    private final EditBox threshold,margin,strength;
    private final Consumer<NumberEdit> numbers;
    private final IntConsumer action;
    private final Consumer<BasicComputerSync.Selection> selection;
    private ConsoleDropdown<?> dropdown;
    private int dropdownControl=-1;
    private Page page;
    private State state;
    private BasicComputerSync.Snapshot snapshot;
    private int cursor,maxScroll,pendingSection=-1;
    private int oldThreshold=-1,oldMargin=-1,oldStrength=-1;
    private boolean editor,editorRequested,restoring,portRequested;
    private String pendingThreshold,pendingMargin,pendingStrength;

    public BasicConsole(Font font,int left,int top,int width,int height,boolean showHelp,PortMenuData portData,
                        Consumer<Button> register,Consumer<EditBox> registerField,IntConsumer action,
                        Consumer<NumberEdit> numbers,Consumer<BasicComputerSync.Selection> selection,Runnable close,IntFunction<String> chemicalName){
        page=showHelp?Page.HELP:Page.STATUS;
        this.font=font;this.left=left;this.top=top;this.width=width;this.height=height;
        this.action=action;this.numbers=numbers;this.selection=selection;
        contentX=left+94;contentWidth=width-104;
        for(Page choice:Page.values()){
            int y=top+32+22*choice.ordinal();
            if(choice==Page.HELP){
                navigation.put(choice, titleButton(register,35,label(choice),()->select(choice)));
                continue;
            }
            navigation.put(choice,button(register,left+8,y,72,label(choice),()->select(choice)));
        }
        closeButton=titleButton(register,18,ui("close"),close);
        editorLayout=EditorLayout.fit(height);
        labelWidth=Math.min((contentWidth-7)*3/5,Math.max(67,List.of(ui("margin"),ui("threshold"),ui("condition"),
                key("actuator"),ui("action"),ui("signal_strength"),ui("false_condition")).stream()
                .mapToInt(font::width).max().orElse(0)+8));
        int fieldX=contentX+labelWidth,fieldWidth=contentWidth-labelWidth-8;
        rule[0]=control(register,0,fieldX,editorLayout.sensor,fieldWidth,"sensor");
        rule[2]=control(register,2,fieldX,editorLayout.reading,fieldWidth,"reading");
        rule[3]=control(register,3,fieldX,editorLayout.condition,fieldWidth,"comparison");
        rule[1]=control(register,1,fieldX,editorLayout.actuator,fieldWidth,"actuator");
        rule[4]=control(register,4,fieldX,editorLayout.threshold,16,"threshold");
        rule[5]=control(register,5,fieldX+fieldWidth-16,editorLayout.threshold,16,"threshold");
        rule[7]=control(register,7,fieldX,editorLayout.margin,16,"margin");
        rule[8]=control(register,8,fieldX+fieldWidth-16,editorLayout.margin,16,"margin");
        int enableWidth=Math.max(font.width(ui("enable")),font.width(ui("disable")))+14;
        rule[6]=control(register,6,contentX+contentWidth-enableWidth,editorLayout.footer,enableWidth,null);
        int diskWidth=font.width(key("save_rule"))+12;
        int helpWidth=font.width(ui("automation_help_button"))+14;
        rule[9]=control(register,9,contentX+contentWidth-helpWidth-4-diskWidth,25,diskWidth,null);
        rule[ACTION]=control(register,ACTION,fieldX,editorLayout.action,fieldWidth,null);
        rule[STRENGTH_DOWN]=control(register,STRENGTH_DOWN,fieldX,editorLayout.strength,16,null);
        rule[STRENGTH_UP]=control(register,STRENGTH_UP,fieldX+fieldWidth-16,editorLayout.strength,16,null);
        rule[FALSE_MODE]=control(register,FALSE_MODE,fieldX,editorLayout.falseMode,fieldWidth,null);
        strength=field(registerField,fieldX+19,top+editorLayout.strength,fieldWidth-38,"signal_strength");
        threshold=field(registerField,fieldX+19,top+editorLayout.threshold,fieldWidth-38,"threshold");
        margin=field(registerField,fieldX+19,top+editorLayout.margin,fieldWidth-38,"margin");
        port=new PortPanel(portData,contentX,top+50,contentWidth,register,action,chemicalName);
        int portWidth=font.width(ui("resource_interface"))+12;
        portNavigation=button(register,contentX+contentWidth-portWidth,25+top,portWidth,ui("resource_interface"),
                ()->portRequested=!portRequested);
        connecting=button(register,contentX,top+height-23,contentWidth,ui("help.connecting"),()->openHelp(3));
        firstRule=button(register,contentX,top+height-23,contentWidth,ui("first_rule_button"),()->editorRequested=true);
    }
    public Page page(){return page;}
    private void select(Page choice){
        if(page!=choice){editorRequested=false;portRequested=false;}
        closeDropdown();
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
    private Button titleButton(Consumer<Button> register,int offset,Component label,Runnable click){
        var button=Button.builder(label,b->click.run()).bounds(left+width-offset,top+4,14,12).build();
        buttons.add(button);register.accept(button);return button;
    }
    private Button button(Consumer<Button> register,int x,int y,int width,Component label,Runnable click){
        var b=Button.builder(label,ignored->click.run()).bounds(x,y,width,16).build();
        register.accept(b);buttons.add(b);return b;
    }
    private Button control(Consumer<Button> register,int id,int x,int y,int width,String hint){
        ruleY[id]=y;
        var b=button(register,x,top+y,width,switch(id){
            case 4,7,STRENGTH_DOWN -> Component.literal("-");
            case 5,8,STRENGTH_UP -> Component.literal("+");
            case 9 -> key("save_rule");
            default -> Component.empty();
        },()->control(id));
        if(hint!=null)b.setTooltip(Tooltip.create(ui("tip."+hint)));
        b.visible=false;
        return b;
    }
    private EditBox field(Consumer<EditBox> register,int x,int y,int width,String name){
        var box=new EditBox(font,x+4,y+4,Math.max(10,width-8),8,ui(name));
        box.setBordered(false);
        box.setMaxLength(32);
        box.setVisible(false);
        box.setResponder(value->{if(!restoring){pendingThreshold=null;pendingMargin=null;pendingStrength=null;}});
        register.accept(box);
        return box;
    }
    static Integer strength(String text){
        Integer value=numeric(text);
        return value!=null && value<=15?value:null;
    }
    private int savedStrength(){return snapshot==null?15:snapshot.strength();}
    private boolean dirty(){
        return state!=null && (!threshold.getValue().equals(Integer.toString(state.threshold))
                || !margin.getValue().equals(Integer.toString(state.margin))
                || !strength.getValue().equals(Integer.toString(savedStrength())));
    }
    public boolean enter(){
        if(!editor || !(threshold.isFocused() || margin.isFocused() || strength.isFocused()))return false;
        submit(false);return true;
    }
    private void submit(boolean enable){
        Integer t=numeric(threshold.getValue()),m=numeric(margin.getValue());
        Integer power=strength(strength.getValue());
        if(t==null || m==null || power==null)return;
        pendingThreshold=threshold.getValue();pendingMargin=margin.getValue();pendingStrength=strength.getValue();
        numbers.accept(new NumberEdit(t,m,power,enable));
    }
    private void control(int id){
        if(state==null)return;
        if(id==0 || id==1){openDevices(id);return;}
        if(id==2 || id==3){openCondition(id);return;}
        if(id==ACTION || id==FALSE_MODE){openOutput(id);return;}
        if(id==STRENGTH_DOWN || id==STRENGTH_UP){
            Integer value=strength(strength.getValue());
            if(value!=null){
                strength.setValue(Integer.toString(Math.clamp(value+(id==STRENGTH_DOWN?-1:1),0,15)));
                submit(false);
            }
            return;
        }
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
    private List<BasicComputerSync.Device> choices(boolean sensor){
        return snapshot==null?List.of():snapshot.devices().stream().filter(d->sensor?d.sensor():d.output())
                .sorted(java.util.Comparator.comparing(d->deviceLabel(d).getString(),String.CASE_INSENSITIVE_ORDER)).toList();
    }
    private static Component deviceLabel(BasicComputerSync.Device device){
        return device.name().isBlank()?Component.translatable(device.block()):Component.literal(device.name());
    }
    private Component deviceTip(BasicComputerSync.Device device){
        var pos=BlockPos.of(device.position());
        return ui("device_location",deviceLabel(device),pos.getX(),pos.getY(),pos.getZ());
    }
    private BasicComputerSync.Device current(boolean sensor){
        if(snapshot==null)return null;
        var selected=sensor?snapshot.sensor():snapshot.actuator();
        return selected==null?null:snapshot.devices().stream().filter(d->d.id().equals(selected)).findFirst().orElse(null);
    }
    private void openDevices(int id){
        if(dropdownControl==id){closeDropdown();return;}
        boolean sensor=id==0;
        var choices=choices(sensor);
        if(choices.isEmpty())return;
        var selected=current(sensor);
        if(selected!=null && !choices.contains(selected))selected=null;
        dropdownControl=id;
        dropdown=new ConsoleDropdown<>(rule[id],bodyTop(),bodyBottom(),choices,selected,
                BasicConsole::deviceLabel,this::deviceTip,picked->{
                    if(snapshot!=null)selection.accept(new BasicComputerSync.Selection(snapshot.menu(),sensor,picked.id()));
                    closeDropdown();
                });
    }
    private void openCondition(int id){
        if(dropdownControl==id){closeDropdown();return;}
        boolean reading=id==2;
        var options=reading?(snapshot==null?List.<Integer>of():snapshot.readings()):List.of(0,1);
        if(options.isEmpty())return;
        dropdownControl=id;
        dropdown=new ConsoleDropdown<>(rule[id],bodyTop(),bodyBottom(),options,
                reading?state.input:state.comparison,
                choice->key((reading?"input.":"comparison.")+choice),choice->null,choice->{
                    if(reading){if(choice!=state.input)action.accept(StarterController.READING_BUTTON+choice);}
                    else if(choice!=state.comparison)action.accept(3);
                    closeDropdown();
                });
    }
    private static Component actionLabel(StarterController.Action action){
        return ui("action."+action.name().toLowerCase(Locale.ROOT));
    }
    private static Component falseLabel(boolean keep){return ui(keep?"keep_state":"turn_off");}
    private void openOutput(int id){
        if(dropdownControl==id){closeDropdown();return;}
        if(snapshot==null)return;
        dropdownControl=id;
        if(id==ACTION){
            dropdown=new ConsoleDropdown<>(rule[id],bodyTop(),bodyBottom(),List.of(StarterController.Action.values()),
                    StarterController.Action.EMIT_REDSTONE,BasicConsole::actionLabel,choice->null,choice->closeDropdown());
        }else{
            dropdown=new ConsoleDropdown<>(rule[id],bodyTop(),bodyBottom(),List.of(false,true),snapshot.keepState(),
                    BasicConsole::falseLabel,choice->null,keep->{
                        if(keep!=snapshot.keepState())action.accept(keep?StarterController.KEEP_STATE_BUTTON:StarterController.TURN_OFF_BUTTON);
                        closeDropdown();
                    });
        }
    }
    private void closeDropdown(){dropdown=null;dropdownControl=-1;}
    public boolean dropdownKey(int key){
        if(dropdown==null)return false;
        if(key==256){closeDropdown();return true;}
        return dropdown.key(key);
    }
    public boolean click(double x,double y){
        if(dropdown!=null){
            if(dropdown.contains(x,y)){dropdown.click(x,y);return true;}
            if(rule[dropdownControl].isMouseOver(x,y)){closeDropdown();return true;}
            closeDropdown();
        }
        return scrollTo(x,y);
    }

    private void syncFields(State value){
        restoring=true;
        if(oldThreshold<0 || oldThreshold!=value.threshold && (!threshold.isFocused()
                || threshold.getValue().equals(Integer.toString(oldThreshold)) || threshold.getValue().equals(pendingThreshold)))
            threshold.setValue(Integer.toString(value.threshold));
        if(oldMargin<0 || oldMargin!=value.margin && (!margin.isFocused()
                || margin.getValue().equals(Integer.toString(oldMargin)) || margin.getValue().equals(pendingMargin)))
            margin.setValue(Integer.toString(value.margin));
        int power=savedStrength();
        if(oldStrength<0 || oldStrength!=power && (!strength.isFocused()
                || strength.getValue().equals(Integer.toString(oldStrength)) || strength.getValue().equals(pendingStrength)))
            strength.setValue(Integer.toString(power));
        oldStrength=power;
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
        if(strength(strength.getValue())==null)return "invalid_strength";
        return null;
    }
    private void update(State s,boolean disk,boolean writable){
        syncFields(s);
        editor=page==Page.AUTOMATION && showEditor(snapshot!=null && snapshot.configured(),editorRequested);
        for(var control:rule)control.visible=editor;
        rule[ACTION].setMessage(actionLabel(StarterController.Action.EMIT_REDSTONE));
        rule[FALSE_MODE].setMessage(falseLabel(snapshot!=null && snapshot.keepState()));
        placeEditorControls();
        if(!editor)closeDropdown();
        for(int i=0;i<2;i++){
            boolean sensor=i==0;
            var selected=current(sensor);
            rule[i].active=!choices(sensor).isEmpty();
            rule[i].setMessage(selected!=null?deviceLabel(selected):snapshot!=null
                    && (sensor?snapshot.sensor():snapshot.actuator())!=null?key("unavailable"):key("choose"));
        }
        rule[2].active=snapshot!=null && !snapshot.readings().isEmpty();
        rule[2].setMessage(key("input."+s.input));rule[3].setMessage(key("comparison."+s.comparison));
        rule[6].active=s.enabled || blocked(s)==null;
        rule[6].setMessage(ui(s.enabled?"disable":"enable"));
        rule[9].visible=editor && disk;rule[9].active=writable;
        firstRule.visible=page==Page.AUTOMATION && !editor;
        firstRule.active=canConfigure(choices(true).size(),choices(false).size());
        port.update(page==Page.DEVICES && portRequested);
        portNavigation.visible=page==Page.DEVICES && (port.open() || snapshot!=null && snapshot.portAvailable());
        portNavigation.active=port.open() || snapshot!=null && snapshot.portAvailable();
        portNavigation.setMessage(port.open()?Component.translatable("mainframe.station.back"):ui("resource_interface"));
        connecting.visible=page==Page.DEVICES && !port.open();
    }
    private void placeEditorControls(){
        int offset=scroll.getOrDefault(Page.AUTOMATION,0);
        for(int i=0;i<rule.length;i++){
            if(i==6 || i==9)continue;
            var button=rule[i];
            button.setY(top+ruleY[i]-offset);
            button.visible=editor && editorRowVisible(button.getY());
        }
        placeField(threshold,editorLayout.threshold-offset);
        placeField(margin,editorLayout.margin-offset);
        placeField(strength,editorLayout.strength-offset);
    }
    private boolean editorRowVisible(int y){return y>=bodyTop() && y+16<=bodyBottom();}
    private void placeField(EditBox field,int y){
        field.setY(top+y+4);
        boolean visible=editor && editorRowVisible(top+y);
        field.setVisible(visible);
        if(!visible)field.setFocused(false);
    }
    private void setScroll(int position){
        scroll.put(page,Math.clamp(position,0,maxScroll));
        if(editor){
            closeDropdown();
            placeEditorControls();
        }
    }
    public boolean scroll(double x,double y,double amount){
        if(dropdown!=null && dropdown.contains(x,y))return dropdown.scroll(amount);
        if(amount==0 || maxScroll<=0 || x<contentX || x>=left+width || y<bodyTop() || y>=bodyBottom())return false;
        setScroll(scroll.getOrDefault(page,0)-(int)Math.copySign(18,amount));
        return true;
    }
    public boolean scrollTo(double x,double y){
        int start=bodyTop(),end=bodyBottom();
        if(maxScroll<=0 || x<left+width-11 || x>left+width-3 || y<start || y>=end)return false;
        setScroll((int)((y-start)*maxScroll/(end-start)));
        return true;
    }
    private int bodyTop(){return editor?top+32:top+(page==Page.STATUS || page==Page.DEVICES && !portNavigation.visible?30:CONTENT_TOP);}
    private int bodyBottom(){return editor?top+editorLayout.footer-5:top+height-(connecting.visible || firstRule.visible?28:7);}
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
    static String fit(Font font,String label,int width){
        return font.width(label)<=width?label:font.plainSubstrByWidth(label,Math.max(0,width-font.width("…")))+"…";
    }
    private void cell(Component value,int x,int width,int colour){
        String label=value.getString();
        if(font.width(label)>width)cellHints.add(new CellHint(value,x,cursor,width));
        lines.add(new Line(Component.literal(fit(font,label,width)).getVisualOrderText(),x,cursor,colour));
    }
    private void devices(){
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
        var online=Component.translatable("mainframe.hardware.ui.assembly.connected");
        var offline=Component.translatable("mainframe.hardware.ui.assembly.unavailable");
        int statusWidth=Math.min(contentWidth/3,Math.max(font.width(online),font.width(offline))+4);
        int status=contentWidth-7-statusWidth;
        int preferredDetails=font.width(ui("table_details"));
        for(var device:snapshot.devices()){
            if(device.jobs()>=0)preferredDetails=Math.max(preferredDetails,font.width(ui(device.jobs()==1?"device_job":"device_jobs",device.jobs())));
            else if(device.input()>=0)preferredDetails=Math.max(preferredDetails,font.width(key("input."+device.input())));
            if(!device.attachment().isEmpty())preferredDetails=Math.max(preferredDetails,font.width(Component.translatable(device.attachment())));
        }
        int details=status-Math.min(Math.max(0,status*55/100),preferredDetails+17);
        cell(ui("table_device_count",snapshot.devices().size()),0,details-5,ScreenFrame.ACCENT);
        cell(ui("table_details"),details,status-details-5,ScreenFrame.ACCENT);
        cell(ui("table_status"),status,statusWidth,ScreenFrame.ACCENT);
        cursor+=15;
        for(var d:snapshot.devices()){
            icons.add(new Icon(d.type(),cursor+2));
            cursor+=3;
            cell(deviceLabel(d),19,details-23,ScreenFrame.TEXT);
            cell(d.online()?online:offline,status,statusWidth,d.online()?ScreenFrame.ACCENT:ScreenFrame.MUTED);
            int detailWidth=status-details-5;
            if(d.jobs()>=0)cell(ui(d.jobs()==1?"device_job":"device_jobs",d.jobs()),details,detailWidth,ScreenFrame.TEXT);
            else if(d.input()>=0)cell(key("input."+d.input()),details,detailWidth,ScreenFrame.TEXT);
            if(!d.attachment().isEmpty()){
                if(d.input()>=0 || d.jobs()>=0)cursor+=11;
                cell(Component.translatable(d.attachment()),details,detailWidth,
                        d.input()>=0?ScreenFrame.MUTED:ScreenFrame.TEXT);
                if(d.input()>=0 || d.jobs()>=0)cursor-=11;
            }
            cursor+=22;
        }
        if(snapshot.portAvailable())paragraph(ui("interface_hint"));
    }
    private static String rate(int total){
        return net.sprocketgames.mainframe.core.NumberText.compact(java.math.BigDecimal.valueOf(total*5L,2));
    }
    private void pair(Component first,Component second){
        int half=(contentWidth-7)/2;
        int y=cursor;
        add(first,0,half-5,ScreenFrame.TEXT,0);
        int firstEnd=cursor;
        cursor=y;
        add(second,half,half-4,ScreenFrame.TEXT,0);
        cursor=Math.max(cursor,firstEnd)+1;
    }
    private void bar(int amount,int capacity){
        bars.add(new Bar(cursor,Math.clamp(amount,0,capacity)*(contentWidth-7)/capacity));
        cursor+=8;
    }
    private void status(State s){
        var format=NumberFormat.getIntegerInstance(Locale.UK);
        var usage=snapshot==null?null:snapshot.usage();
        var unavailable=key("unavailable");
        heading(ui("power_section"));
        add(ui("reserve",format.format(s.charge),format.format(StarterPower.CAPACITY)),0,contentWidth,ScreenFrame.TEXT,0);
        bar(s.charge,StarterPower.CAPACITY);
        pair(usage==null?unavailable:ui("incoming",rate(usage.received())),
                usage==null?unavailable:ui("consumption",rate(usage.consumed())));
        cursor+=font.lineHeight;
        heading(ui("processing"));
        int total=usage==null?0:usage.smelting()+usage.automation();
        var capacity=ui("work_capacity",format.format(net.sprocketgames.mainframe.core.ProcessingCapacity.workPerSecond(total/20.0)),
                format.format(net.sprocketgames.mainframe.core.ProcessingCapacity.workPerSecond(
                        usage!=null && usage.powered()?StarterPower.MANUFACTURING_MIPS:0)));
        int capacityWidth=font.width(capacity);
        int capacityX=Math.max(0,contentWidth-7-capacityWidth);
        int processingY=cursor;
        add(usage==null?unavailable:ui("utilisation",rate(total),StarterPower.MANUFACTURING_MIPS),0,Math.max(1,capacityX-5),ScreenFrame.TEXT,0);
        if(usage!=null){
            lines.add(new Line(capacity.getVisualOrderText(),capacityX,processingY,ScreenFrame.MUTED));
            cellHints.add(new CellHint(Component.translatable("mainframe.processing.capacity_tip"),capacityX,processingY,capacityWidth));
        }
        bar(total,20*StarterPower.MANUFACTURING_MIPS);
        pair(usage==null?unavailable:ui("smelting_work",rate(usage.smelting())),
                usage==null?unavailable:ui("automation_work",rate(usage.automation())));
        cursor+=font.lineHeight;
        heading(ui("equipment_rules"));
        pair(ui("furnace_count",snapshot==null?unavailable:snapshot.furnaces()),
                ui("active_jobs",snapshot==null?unavailable:snapshot.jobs()));
        pair(ui("rule_count",snapshot==null?unavailable:snapshot.configured()?1:0),
                snapshot==null?unavailable:ui(!snapshot.configured()?"not_configured":s.enabled?"enabled_status":"disabled_status"));
    }
    private void emptyAutomation(State s){
        paragraph(ui("automation_empty"));
        paragraph(ui("automation_connect"));
        int bodyHeight=bodyBottom()-top-CONTENT_TOP;
        cursor=Math.max(cursor,bodyHeight-2*(font.lineHeight+2));
        add(ui("sensor_count",choices(true).size()),0,contentWidth,ScreenFrame.TEXT,0);
        add(ui("actuator_count",choices(false).size()),0,contentWidth,ScreenFrame.TEXT,0);
    }
    static String unit(int input){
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
        var l=editorLayout;
        int viewport=bodyBottom()-bodyTop();
        maxScroll=Math.max(0,top+l.falseMode+18-bodyBottom());
        int offset=Math.clamp(scroll.getOrDefault(page,0),0,maxScroll);
        scroll.put(page,offset);
        placeEditorControls();
        int yOrigin=top-offset;
        surface.clip(contentX,bodyTop(),contentWidth,viewport);
        int headingY=yOrigin+l.sensor-font.lineHeight-4;
        text(surface,ui("when"),contentX,headingY,contentWidth,ScreenFrame.ACCENT);
        for(int i=0;i<5;i++){
            var label=switch(i){
                case 0->key("sensor");case 1->ui("table_reading");case 2->ui("condition");
                case 3->ui("threshold");default->ui("margin");
            };
            int y=rule[switch(i){case 0->0;case 1->2;case 2->3;case 3->4;default->7;}].getY()+4;
            text(surface,label,contentX,y,labelWidth-5,ScreenFrame.MUTED);
            if(i==4 && my>=bodyTop() && my<bodyBottom() && dropdown==null && mx>=contentX && mx<contentX+labelWidth-4 && my>=y-2 && my<y+11)
                surface.tooltip(ui("tip.margin"),mx,my);
        }
        text(surface,ui("then"),contentX,yOrigin+l.then,contentWidth,ScreenFrame.ACCENT);
        text(surface,key("actuator"),contentX,yOrigin+l.actuator+4,labelWidth-5,ScreenFrame.MUTED);
        text(surface,ui("action"),contentX,yOrigin+l.action+4,labelWidth-5,ScreenFrame.MUTED);
        text(surface,ui("signal_strength"),contentX,yOrigin+l.strength+4,labelWidth-5,ScreenFrame.MUTED);
        var falseCondition=ui("false_condition");
        text(surface,falseCondition,contentX,yOrigin+l.falseMode+4,labelWidth-5,ScreenFrame.MUTED);
        surface.rect(contentX,yOrigin+l.divider,contentWidth-8,1,ScreenFrame.LINE);
        String unit=unit(s.input);
        String amount=Input.values()[s.input].format(s.reading)+(unit.isEmpty()?"":" "+unit);
        var reading=s.reading<0?key("unavailable"):Component.literal(amount);
        int readingX=rule[2].getX();
        var value=ui("reading",reading);
        String caption=fit(font,value.getString(),(int)(rule[2].getWidth()/.8f));
        surface.smallText(Component.literal(caption).getVisualOrderText(),readingX,yOrigin+l.live,ScreenFrame.ACCENT);
        surface.unclip();
        paintScrollbar(surface,bodyTop(),viewport,offset);
        if(dropdown==null && font.width(falseCondition)>labelWidth-5 && editorRowVisible(yOrigin+l.falseMode)
                && mx>=contentX && mx<contentX+labelWidth && my>=yOrigin+l.falseMode && my<yOrigin+l.falseMode+16)
            surface.tooltip(falseCondition,mx,my);
        if(my>=bodyTop() && my<bodyBottom() && dropdown==null && mx>=readingX && mx<readingX+rule[2].getWidth() && my>=yOrigin+l.live && my<yOrigin+l.live+9)
            surface.tooltip(ui("tip.live"),mx,my);
        String problem=s.enabled?null:blocked(s);
        Component output=ui(!s.enabled?"output_disabled":snapshot!=null && snapshot.outputOn()?"output_on":"output_off");
        int available=rule[6].getX()-contentX-5;
        text(surface,output,contentX,top+l.footer+4,available,problem==null?ScreenFrame.ACCENT:ScreenFrame.MUTED);
        if(dropdown==null && (problem!=null || font.width(output)>available) && mx>=contentX && mx<contentX+available
                && my>=top+l.footer && my<top+l.footer+16)surface.tooltip(problem==null?output:ui(problem),mx,my);
    }
    private void paintScrollbar(Surface surface,int start,int height,int offset){
        if(maxScroll<=0)return;
        int thumb=Math.min(height,Math.max(12,height*height/(height+maxScroll)));
        int x=left+width-8;
        surface.rect(x,start,4,height,ScreenFrame.FIELD);
        surface.rect(x,start+(height-thumb)*offset/maxScroll,4,thumb,ScreenFrame.ACCENT);
    }
    public void render(ChromeSurface surface,Component title,State state,BasicComputerSync.Snapshot snapshot,
                       boolean hasFloppy,boolean writableFloppy,int mouseX,int mouseY){
        this.state=state;this.snapshot=snapshot;
        update(state,hasFloppy,writableFloppy);
        net.sprocketgames.mainframe.terminal.DesktopChrome.window(surface,left,top,width,height,ScreenFrame.PANEL,ScreenFrame.TITLE,ScreenFrame.ACCENT);
        surface.item("mainframe:basic_computer",left+5,top+2);
        text(surface,title,left+24,top+6,width-63,ScreenFrame.TEXT);
        surface.rect(left+86,top+28,1,height-36,ScreenFrame.LINE);
        if(port.open() || !editor && page!=Page.STATUS && page!=Page.DEVICES)
            text(surface,port.open()?ui("resource_interface"):label(page),contentX,top+30,
                    portNavigation.visible?portNavigation.getX()-contentX-4:contentWidth,ScreenFrame.ACCENT);
        lines.clear();icons.clear();bars.clear();cellHints.clear();cursor=0;maxScroll=0;
        if(port.open())port.labels((label,x,y)->text(surface,label,contentX+x,top+50+y,contentWidth-x,ScreenFrame.TEXT));
        else if(editor)automation(surface,state,mouseX,mouseY);
        else{
            switch(page){
                case HELP -> help();
                case DEVICES -> devices();
                case STATUS -> status(state);
                case AUTOMATION -> emptyAutomation(state);
            }
            int start=bodyTop(),height=bodyBottom()-start;
            maxScroll=Math.max(0,cursor-height);
            int offset=Math.clamp(scroll.getOrDefault(page,0),0,maxScroll);
            scroll.put(page,offset);
            surface.clip(contentX,start,contentWidth,height);
            for(var bar:bars){
                surface.rect(contentX,start+bar.y-offset,contentWidth-7,4,ScreenFrame.FIELD);
                if(bar.fill>0)surface.rect(contentX,start+bar.y-offset,bar.fill,4,ScreenFrame.ACCENT);
            }
            for(var line:lines)surface.text(line.value,contentX+line.x,start+line.y-offset,line.colour);
            for(var icon:icons)surface.item(icon.item,contentX,start+icon.y-offset);
            surface.unclip();
            if(mouseY>=start && mouseY<start+height)
                for(var tip:cellHints){
                    int x=contentX+tip.x,y=start+tip.y-offset;
                    if(mouseX>=x && mouseX<x+tip.width && mouseY>=y && mouseY<y+font.lineHeight){
                        surface.tooltip(tip.label,mouseX,mouseY);
                        break;
                    }
                }
            paintScrollbar(surface,start,height,offset);
        }
        int footer=top+height-31;
        text(surface,ui(state.charge>0?"powered":"no_power"),left+8,footer,72,state.charge>0?ScreenFrame.ACCENT:0xffefbc73);
        text(surface,ui("charge_percent",state.charge*100/StarterPower.CAPACITY),left+8,footer+15,72,ScreenFrame.MUTED);
        for(var b:buttons)if(b.visible){
            boolean hovered=b.isMouseOver(mouseX,mouseY);
            boolean pressed=hovered && net.minecraft.client.Minecraft.getInstance().mouseHandler.isLeftPressed();
            if(b==closeButton || b==navigation.get(Page.HELP)){
                net.sprocketgames.mainframe.terminal.DesktopChrome.iconButton(surface,b==closeButton?"close":"help_button",b.getX(),b.getY(),b.getWidth(),b.getHeight(),hovered||b.isFocused(),pressed,0xff34474a,ScreenFrame.TITLE);
                continue;
            }
            if(navigation.containsValue(b)){
                net.sprocketgames.mainframe.terminal.DesktopChrome.surface(surface,pressed || b==navigation.get(page)?"inset":"raised",b.getX(),b.getY(),b.getWidth(),b.getHeight(),hovered?ScreenFrame.TITLE:0xff34474a);
                text(surface,b.getMessage(),b.getX()+(b.getWidth()-font.width(b.getMessage()))/2,b.getY()+4,b.getWidth(),ScreenFrame.TEXT);
                continue;
            }
            boolean select=b==rule[0] || b==rule[1] || b==rule[2] || b==rule[3] || b==rule[ACTION] || b==rule[FALSE_MODE];
            ScreenFrame.button(surface,font,b,mouseX,mouseY,null,b==navigation.get(page),select,0,select?11:0);
            if(select)surface.text("▼",b.getX()+b.getWidth()-12,b.getY()+4,b.active?ScreenFrame.TEXT:ScreenFrame.MUTED);
        }
        if(editor){
            for(var box:List.of(threshold,margin,strength)){
                if(!editorRowVisible(box.getY()-4))continue;
                int x=box.getX()-4,y=box.getY()-4,w=box.getWidth()+8;
                surface.rect(x,y,w,16,box.isFocused()?ScreenFrame.ACCENT:ScreenFrame.LINE);
                surface.rect(x+1,y+1,w-2,14,ScreenFrame.FIELD);
                surface.field(box);
            }
            String[] hints={"sensor","actuator","reading","comparison","threshold","threshold",null,"margin","margin"};
            if(dropdown==null){
                for(int i=0;i<hints.length;i++)if(hints[i]!=null && rule[i].isMouseOver(mouseX,mouseY)){
                    var choice=i<2?current(i==0):null;
                    surface.tooltip(choice==null?ui("tip."+hints[i]):deviceTip(choice),mouseX,mouseY);
                }
                for(var box:List.of(threshold,margin,strength)){
                if(!editorRowVisible(box.getY()-4))continue;
                    int fieldY=box.getY()-4;
                    if(mouseX>=box.getX()-4 && mouseX<box.getX()+box.getWidth()+4 && mouseY>=fieldY && mouseY<fieldY+16)
                        surface.tooltip(ui(box==strength?"tip.signal_strength":box==margin?"tip.margin":"tip.threshold"),mouseX,mouseY);
                }
            }else surface.overlay(()->dropdown.paint(surface,font,mouseX,mouseY));
        }
        port.paint(surface,font,mouseX,mouseY);
    }
    private void text(ScreenFrame.Surface surface,Component message,int x,int y,int available,int colour){
        String value=message.getString();
        if(font.width(value)>available)value=font.plainSubstrByWidth(value,Math.max(0,available-font.width("…")))+"…";
        surface.text(value,x,y,colour);
    }
}
