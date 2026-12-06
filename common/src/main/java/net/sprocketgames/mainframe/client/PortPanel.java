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
    private final PortMenuData data;
    private final IntConsumer send;
    private final Consumer<Button> register;
    private final int left,top,width;
    private final List<Button> controls = new ArrayList<>();
    private final Button[] families = new Button[Family.values().length];
    private final java.util.function.IntFunction<String> chemicalName;
    private final Button useHeld, allowAll, release;
    private boolean hideRelease;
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
        useHeld=make(0,37,114,17,"held",() -> action(0));
        allowAll=make(118,37,width-118,17,"any",() -> action(1));
        make(width-46,59,21,17,"-",() -> action(2)); make(width-21,59,21,17,"+",() -> action(3));
        make(width-46,79,21,17,"-",() -> action(4)); make(width-21,79,21,17,"+",() -> action(5));
        make(0,118,82,17,"reset",() -> action(6));
        release=make(width-105,118,105,17,"release",() -> send.accept(PortMenuData.RELEASE));
        update(false);
    }
    void enableNumericLimits(Font font,Consumer<EditBox> fields,java.util.function.BiConsumer<Integer,String> sendLimit) {
        var entries=new ArrayList<LimitInput>();
        int applyWidth=font.width(Component.translatable("mainframe.station.apply"))+10;
        int inputX=Math.min(105,width/3),applyX=width-50-applyWidth;
        if(applyX-inputX<29)return;
        for(var field:List.of(Field.RATE,Field.BATCH)){
            int y=field==Field.RATE?59:79;
            var caption=text(field==Field.RATE?"rate_label":"batch_label");
            var box=new EditBox(font,left+inputX,top+y+1,applyX-inputX-3,15,caption);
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
    void hideRelease(){hideRelease=true;}
    public void update(boolean visible) {
        opened=visible && data.available();
        for (var control : controls) control.visible = open();
        if(hideRelease)release.visible=false;
        families[Family.CHEMICAL.ordinal()].visible=open() && data.chemicals();
        if (!data.chemicals() && family==Family.CHEMICAL) family=Family.ITEM;
        for (var f : Family.values()) families[f.ordinal()].active=f!=family;
        useHeld.active = allowAll.active = family!=Family.ENERGY;
        for(var entry:numeric){
            var box=entry.box();
            box.setVisible(open());
            entry.apply().visible=open();
            String current=Integer.toString(data.number(family,entry.field()));
            if(!open())box.setFocused(false);
            if(!box.isFocused() && !current.equals(box.getValue()))box.setValue(current);
            entry.apply().active=!box.getValue().isEmpty() && !current.equals(box.getValue())
                    && Integer.parseInt(box.getValue())<=net.sprocketgames.mainframe.core.PortLimits.MAX_LIMIT;
        }
        useHeld.setMessage(text(family==Family.FLUID?"held_fluid":family==Family.CHEMICAL?"held_chemical":"held"));
    }
    public void labels(DrawLabel draw) {
        int filter=data.number(family,Field.FILTER);
        Component filterText = text("all");
        if (filter>=0 && family!=Family.ENERGY) {
            String name = family==Family.CHEMICAL ? chemicalName.apply(filter)
                    : family==Family.ITEM ? BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(filter)).toString()
                    : BuiltInRegistries.FLUID.getKey(BuiltInRegistries.FLUID.byId(filter)).toString();
            filterText=Component.literal(name);
        }
        draw.draw(text("filter",filterText),0,23);
        draw.draw(numeric.isEmpty()?text("rate",amount(Field.RATE)):text("rate_label"),0,64);
        draw.draw(numeric.isEmpty()?text("batch",amount(Field.BATCH)):text("batch_label"),0,84);
        int flow=data.number(family,Field.FLOW);
        draw.draw(flow<0 ? text("delivered",data.number(family,Field.DELIVERED))
                : text("flow",flow,data.number(family,Field.DELIVERED)),0,103);
    }
    void paint(ScreenFrame.Surface surface,net.minecraft.client.gui.Font font,int mouseX,int mouseY) {
        for(var control:controls)if(control.visible){
            var tone=control==allowAll || control==controls.getLast()?ActionTone.REMOVE:
                    control==controls.get(controls.size()-2)?ActionTone.DELETE:null;
            ScreenFrame.button(surface,font,control,mouseX,mouseY,tone,false,false);
        }
        if(open() && surface instanceof BasicConsole.Surface panel)for(var entry:numeric){
            panel.field(entry.box());
            ScreenFrame.button(surface,font,entry.apply(),mouseX,mouseY,null,false,false);
        }
    }
    private Component amount(Field key) {
        int n=data.number(family,key);
        return n==0 ? text("unlimited") : Component.literal(Integer.toString(n));
    }
}
