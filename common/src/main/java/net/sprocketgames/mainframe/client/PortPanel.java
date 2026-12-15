package net.sprocketgames.mainframe.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.sprocketgames.mainframe.core.PortLimits.Family;
import net.sprocketgames.mainframe.runtime.PortMenuData;
import net.sprocketgames.mainframe.runtime.PortMenuData.Field;

public final class PortPanel {
    @FunctionalInterface public interface DrawLabel { void draw(Component label,int x,int y); }
    private static final int FILTER_Y=26,NUMERIC_RATE_Y=52,NUMERIC_BATCH_Y=72,ACTIVITY_Y=98,ACTIONS_Y=118;
    private final PortMenuData data;
    private final IntConsumer send;
    private final Consumer<Button> register;
    private final int left,top,width;
    private final List<Button> controls = new ArrayList<>();
    private final Button[] families = new Button[Family.values().length];
    private final java.util.function.IntFunction<String> chemicalName;
    private final Button useHeld, allowAll, release;
    private final List<Button> steppers = new ArrayList<>();
    private EditBox search;
    private java.util.function.BiConsumer<Integer,String> selectFilter;
    private List<net.sprocketgames.mainframe.terminal.DesktopResource> results=List.of();
    private int resultOffset;
    private boolean picking;
    private Consumer<String> readingSelection;
    private boolean hideRelease;
    private boolean windowStyle;
    private int readingPickerTop;
    private Family family = Family.ITEM;
    private boolean opened;
    private List<LimitInput> numeric = List.of();
    private record LimitInput(Field field,EditBox box,Button apply) {}

    public PortPanel(PortMenuData data, int left,int top,int width, Consumer<Button> register,IntConsumer send,
                     java.util.function.IntFunction<String> chemicalName) {
        this.chemicalName=chemicalName;
        this.data=data; this.left=left; this.top=top; this.width=width; this.register=register; this.send=send;
        int tabWidth=(width-9)/families.length;
        for (var f : Family.values()) families[f.ordinal()] = make(f.ordinal()*(tabWidth+3),0,tabWidth,18,f.name().toLowerCase(java.util.Locale.ROOT),() -> select(f));
        useHeld=make(0,37,114,17,"held",() -> {if(search==null)action(0);else openPicker();});
        allowAll=make(118,37,width-118,17,"any",() -> action(1));
        steppers.add(make(width-46,59,21,17,"-",() -> action(2))); steppers.add(make(width-21,59,21,17,"+",() -> action(3)));
        steppers.add(make(width-46,79,21,17,"-",() -> action(4))); steppers.add(make(width-21,79,21,17,"+",() -> action(5)));
        make(0,118,82,17,"reset",() -> action(6));
        release=make(width-105,118,105,17,"release",() -> send.accept(PortMenuData.RELEASE));
        update(false);
    }
    void useWindowStyle(int readingPickerTop){
        windowStyle=true;
        this.readingPickerTop=readingPickerTop;
    }
    void enableNumericLimits(Font font,Consumer<EditBox> fields,java.util.function.BiConsumer<Integer,String> sendLimit) {
        var entries=new ArrayList<LimitInput>();
        int applyWidth=font.width(Component.translatable("mainframe.station.apply"))+10;
        int inputX=Math.min(105,width/3),applyX=width-50-applyWidth;
        if(applyX-inputX<29)return;
        for(var field:List.of(Field.RATE,Field.BATCH)){
            int y=numericY(field);
            var caption=text(field==Field.RATE?"rate_label":"batch_label");
            var box=new EditBox(font,left+inputX+(windowStyle?4:0),top+y+(windowStyle?4:1),
                    applyX-inputX-(windowStyle?11:3),windowStyle?9:15,caption);
            if(windowStyle)box.setBordered(false);
            box.setMaxLength(7);
            box.setFilter(value->value.chars().allMatch(ch->ch>='0' && ch<='9'));
            box.setVisible(false);
            fields.accept(box);
            int operation=field==Field.RATE?3:5;
            var apply=Button.builder(Component.translatable("mainframe.station.apply"),button->{
                sendLimit.accept(PortMenuData.button(family,operation),box.getValue());
                box.setFocused(false);
            }).bounds(left+applyX,top+y,applyWidth,17).build();
            apply.visible=false;
            register.accept(apply);
            entries.add(new LimitInput(field,box,apply));
        }
        numeric=List.copyOf(entries);
    }
    void enableResourceSelection(Font font,Consumer<EditBox> fields,java.util.function.BiConsumer<Integer,String> sendFilter){
        selectFilter=sendFilter;
        search=new EditBox(font,left+(windowStyle?8:4),top+(windowStyle?27:23),
                width-(windowStyle?16:8),windowStyle?9:16,text("search"));
        if(windowStyle)search.setBordered(false);
        search.setMaxLength(64);
        search.setVisible(false);
        search.setResponder(query->updateResults());
        fields.accept(search);
        int clearWidth=Math.min(width/3,Math.max(42,font.width(text("clear"))+12));
        useHeld.setY(top+FILTER_Y);
        useHeld.setWidth(width-clearWidth-4);
        allowAll.setX(left+width-clearWidth);
        allowAll.setY(top+FILTER_Y);
        allowAll.setWidth(clearWidth);
        allowAll.setMessage(text("clear"));
        release.setTooltip(net.minecraft.client.gui.components.Tooltip.create(text("confirm_release")));
        controls.get(controls.size()-2).setTooltip(net.minecraft.client.gui.components.Tooltip.create(text("confirm_reset")));
    }
    private net.sprocketgames.mainframe.core.StarterRule.Input filterInput(){
        return switch(family){
            case FLUID->net.sprocketgames.mainframe.core.StarterRule.Input.STORED_FLUID;
            case CHEMICAL->net.sprocketgames.mainframe.core.StarterRule.Input.MEKANISM_CHEMICAL;
            default->net.sprocketgames.mainframe.core.StarterRule.Input.ITEM_COUNT;
        };
    }
    private void openPicker(){
        picking=true;
        search.setY(pickerTop()+(windowStyle?27:23));
        search.setValue("");
        updateResults();
        search.setVisible(true);
    }
    void chooseReading(net.sprocketgames.mainframe.core.StarterRule.Input input,Consumer<String> action){
        family=input.chemical()?Family.CHEMICAL:input.fluid()?Family.FLUID:Family.ITEM;
        readingSelection=action;
        openPicker();
    }
    private void updateResults(){
        String query=search.getValue().toLowerCase(java.util.Locale.ROOT).strip();
        String type=family.name().toLowerCase(java.util.Locale.ROOT);
        results=net.sprocketgames.mainframe.terminal.StationPlatform.resources(filterInput()).stream()
                .filter(id->!id.toString().equals("minecraft:air") && !id.toString().equals("minecraft:empty")
                        && !id.toString().startsWith("minecraft:flowing_") && !id.toString().equals("mekanism:empty"))
                .map(id->net.sprocketgames.mainframe.terminal.DesktopResource.lookup(type,id.toString()))
                .filter(r->r!=null && (r.name().toLowerCase(java.util.Locale.ROOT).contains(query) || r.id().contains(query)))
                .sorted(java.util.Comparator.comparing(net.sprocketgames.mainframe.terminal.DesktopResource::name))
                .toList();
        resultOffset=0;
    }
    boolean closePicker(){
        if(!picking)return false;
        picking=false;
        search.setVisible(false);
        search.setFocused(false);
        results=List.of();
        readingSelection=null;
        return true;
    }
    boolean scroll(double amount){
        if(!picking)return false;
        resultOffset=Math.clamp(resultOffset+(amount>0?-1:1),0,Math.max(0,results.size()-5));
        return true;
    }
    boolean click(double x,double y){
        if(!picking)return false;
        int pickerTop=pickerTop();
        if(x>=left+4 && x<left+width-4 && y>=pickerTop+23 && y<pickerTop+39)return false;
        int row=(int)(y-pickerTop-41)/16;
        if(x>=left && x<left+width && y>=pickerTop+41 && row<5 && resultOffset+row<results.size()){
            String id=results.get(resultOffset+row).id();
            if(readingSelection==null)selectFilter.accept(PortMenuData.button(family,0),id);
            else readingSelection.accept(id);
        }
        closePicker();
        return true;
    }
    void paintPicker(BasicConsole.Surface surface,Font font,int mx,int my){
        if(!picking)return;
        int top=pickerTop();
        surface.rect(left,top+20,width,104,ScreenFrame.LINE);
        surface.rect(left+1,top+21,width-2,102,ScreenFrame.FIELD);
        if(windowStyle && surface instanceof BasicConsole.ChromeSurface chrome)
            ScreenFrame.windowField(chrome,search,left+4,top+23,width-8,16);
        else surface.field(search);
        for(int i=0;i<5 && i+resultOffset<results.size();i++){
            var resource=results.get(i+resultOffset);
            int y=top+41+i*16;
            if(mx>=left && mx<left+width && my>=y && my<y+16)surface.rect(left+1,y,width-2,16,ScreenFrame.TITLE);
            surface.text(BasicConsole.fit(font,resource.name(),width-28),left+24,y+4,ScreenFrame.TEXT);
            surface.resource(resource,left+4,y);
        }
        if(results.isEmpty())surface.text(text("no_resources").getString(),left+5,top+46,ScreenFrame.MUTED);
    }
    private int pickerTop(){return windowStyle && readingSelection!=null?readingPickerTop:top;}
    private Component text(String part,Object... args) { return Component.translatable("gui.mainframe.port."+part,args); }
    private Button make(int x,int y,int w,int h,String label,Runnable click) {
        var title=label.equals("+") || label.equals("-") ? Component.literal(label) : text(label);
        if(label.equals("reset"))title=title.copy().withStyle(style->style.withColor(ActionTone.DELETE.text));
        else if(label.equals("release") || label.equals("any"))title=title.copy().withStyle(style->style.withColor(ActionTone.REMOVE.text));
        Button button=Button.builder(title,b -> click.run()).bounds(left+x,top+y,w,h).build();
        register.accept(button); controls.add(button);
        return button;
    }
    private void select(Family next) {
        family=next;
        for(var entry:numeric)entry.box().setFocused(false);
    }
    private void action(int id) { send.accept(PortMenuData.button(family,id)); }
    public boolean open() { return opened; }
    private int limitOffset(){return search!=null && family==Family.ENERGY?-29:0;}
    private static int numericY(Field field){return field==Field.RATE?NUMERIC_RATE_Y:NUMERIC_BATCH_Y;}
    void hideRelease(){hideRelease=true;}
    public void update(boolean visible) {
        opened=visible && data.available();
        for (var control : controls) control.visible = open();
        if(!numeric.isEmpty())for(var stepper:steppers)stepper.visible=false;
        if(hideRelease)release.visible=false;
        families[Family.CHEMICAL.ordinal()].visible=open() && data.chemicals();
        if (!data.chemicals() && family==Family.CHEMICAL && readingSelection==null) family=Family.ITEM;
        for (var f : Family.values()) families[f.ordinal()].active=f!=family;
        useHeld.active = allowAll.active = family!=Family.ENERGY;
        if(search!=null){
            useHeld.visible=allowAll.visible=open() && family!=Family.ENERGY;
            allowAll.active=data.number(family,Field.FILTER)>=0;
        }
        int offset=limitOffset();
        for(int i=0;i<steppers.size();i++)steppers.get(i).setY(top+59+20*(i/2)+offset);
        controls.get(controls.size()-2).setY(top+ACTIONS_Y+offset);
        release.setY(top+ACTIONS_Y+offset);
        for(var entry:numeric){
            var box=entry.box();
            int y=top+numericY(entry.field())+offset;
            box.setY(y+(windowStyle?4:1));
            entry.apply().setY(y);
            box.setVisible(open());
            entry.apply().visible=open();
            String current=Integer.toString(data.number(family,entry.field()));
            if(!open())box.setFocused(false);
            if(!box.isFocused() && !current.equals(box.getValue()))box.setValue(current);
            entry.apply().active=!box.getValue().isEmpty() && !current.equals(box.getValue())
                    && Integer.parseInt(box.getValue())<=net.sprocketgames.mainframe.core.PortLimits.MAX_LIMIT;
        }
        useHeld.setMessage(search!=null?filterName():text(family==Family.FLUID?"held_fluid":family==Family.CHEMICAL?"held_chemical":"held"));
    }
    public void labels(DrawLabel draw) {
        labels(draw,draw);
    }
    private Component filterName(){
        int filter=data.number(family,Field.FILTER);
        if (filter>=0 && family!=Family.ENERGY) {
            String name = family==Family.CHEMICAL ? chemicalName.apply(filter)
                    : family==Family.ITEM ? BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(filter)).toString()
                    : BuiltInRegistries.FLUID.getKey(BuiltInRegistries.FLUID.byId(filter)).toString();
            var resource=net.sprocketgames.mainframe.terminal.DesktopResource.lookup(family.name().toLowerCase(java.util.Locale.ROOT),name);
            return resource==null?Component.translatable("gui.mainframe.unavailable"):Component.literal(resource.name());
        }
        if(search==null || family==Family.ENERGY)return text("all");
        return text("any_"+family.name().toLowerCase(java.util.Locale.ROOT));
    }
    void labels(DrawLabel draw,DrawLabel activity) {
        if(search==null && family!=Family.ENERGY)draw.draw(text("filter",filterName()),0,23);
        int offset=limitOffset();
        draw.draw(numeric.isEmpty()?text("rate",amount(Field.RATE)):text("rate_label"),0,(numeric.isEmpty()?64:NUMERIC_RATE_Y+5)+offset);
        draw.draw(numeric.isEmpty()?text("batch",amount(Field.BATCH)):text("batch_label"),0,(numeric.isEmpty()?84:NUMERIC_BATCH_Y+5)+offset);
        int flow=data.number(family,Field.FLOW);
        int delivered=data.number(family,Field.DELIVERED),batch=data.number(family,Field.BATCH);
        if(search==null)draw.draw(flow<0 ? text("delivered",delivered):text("flow",flow,delivered),0,103);
        else {
            var unit=text(family.name().toLowerCase(java.util.Locale.ROOT)+"_unit");
            var batchState=batch==0?text("continuous"):text(delivered>=batch?"batch_complete":"batch_progress",delivered,batch,unit);
            activity.draw(text("activity",Math.max(flow,0),unit,batchState),0,ACTIVITY_Y+offset);
        }
    }
    void paint(ScreenFrame.Surface surface,net.minecraft.client.gui.Font font,int mouseX,int mouseY) {
        paint(surface,font,mouseX,mouseY,false);
    }
    void paint(ScreenFrame.Surface surface,net.minecraft.client.gui.Font font,int mouseX,int mouseY,boolean pressed) {
        if(open() && search!=null && surface instanceof BasicConsole.Surface panel){
            if(!picking && useHeld.isMouseOver(mouseX,mouseY) && font.width(useHeld.getMessage())>useHeld.getWidth()-8)
                panel.tooltip(useHeld.getMessage(),mouseX,mouseY);
            String unit=text(family.name().toLowerCase(java.util.Locale.ROOT)+"_unit").getString();
            int batch=data.number(family,Field.BATCH),delivered=data.number(family,Field.DELIVERED);
            int offset=limitOffset();
            surface.text(unit+"/t",left+width-47,top+NUMERIC_RATE_Y+5+offset,ScreenFrame.MUTED);
            surface.text(unit,left+width-47,top+NUMERIC_BATCH_Y+5+offset,ScreenFrame.MUTED);
            if(batch>0){
                surface.rect(left,top+ACTIVITY_Y+11+offset,width,3,ScreenFrame.FIELD);
                surface.rect(left,top+ACTIVITY_Y+11+offset,(int)(width*Math.min((double)delivered/batch,1)),3,ScreenFrame.ACCENT);
            }
            for(var action:List.of(controls.get(controls.size()-2),release))
                if(action.visible && action.isMouseOver(mouseX,mouseY))
                    panel.tooltip(text(action==release?"confirm_release":"confirm_reset"),mouseX,mouseY);
        }
        for(var control:controls)if(control.visible){
            var tone=control==allowAll || control==controls.getLast()?ActionTone.REMOVE:
                    control==controls.get(controls.size()-2)?ActionTone.DELETE:null;
            if(windowStyle && surface instanceof BasicConsole.ChromeSurface chrome)
                ScreenFrame.windowButton(chrome,font,control,mouseX,mouseY,tone,false,false,pressed);
            else ScreenFrame.button(surface,font,control,mouseX,mouseY,tone,false,false);
        }
        if(open() && surface instanceof BasicConsole.Surface panel)for(var entry:numeric){
            var box=entry.box();
            if(windowStyle && surface instanceof BasicConsole.ChromeSurface chrome){
                ScreenFrame.windowField(chrome,box,box.getX()-4,box.getY()-4,box.getWidth()+8,17);
                ScreenFrame.windowButton(chrome,font,entry.apply(),mouseX,mouseY,null,false,false,pressed);
            }else{
                panel.field(box);
                ScreenFrame.button(surface,font,entry.apply(),mouseX,mouseY,null,false,false);
            }
        }
    }
    private Component amount(Field key) {
        int n=data.number(family,key);
        return n==0 ? text("unlimited") : Component.literal(Integer.toString(n));
    }
}
