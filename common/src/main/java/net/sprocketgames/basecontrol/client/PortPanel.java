package net.sprocketgames.basecontrol.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.sprocketgames.basecontrol.core.PortLimits.Family;
import net.sprocketgames.basecontrol.runtime.PortMenuData;
import net.sprocketgames.basecontrol.runtime.PortMenuData.Field;

public final class PortPanel {
    @FunctionalInterface public interface DrawLabel { void draw(Component label,int x,int y); }
    private final PortMenuData data;
    private final IntConsumer send;
    private final Consumer<Button> register;
    private final int left,top,width;
    private final List<Button> controls = new ArrayList<>();
    private final Button[] families = new Button[Family.values().length];
    private final java.util.function.IntFunction<String> chemicalName;
    private Button toggle, useHeld, allowAll;
    private Family family = Family.ITEM;
    private boolean opened;

    public PortPanel(PortMenuData data, int left,int top,int width, Consumer<Button> register,IntConsumer send) {
        this(data,left,top,width,register,send,i -> "");
    }
    public PortPanel(PortMenuData data, int left,int top,int width, Consumer<Button> register,IntConsumer send,
                     java.util.function.IntFunction<String> chemicalName) {
        this.chemicalName=chemicalName;
        this.data=data; this.left=left; this.top=top; this.width=width; this.register=register; this.send=send;
        toggle = make(width-70,3,63,16,"settings",() -> opened=!opened);
        for (var f : Family.values()) families[f.ordinal()] = make(8+69*f.ordinal(),28,66,18,f.name().toLowerCase(java.util.Locale.ROOT),() -> family=f);
        useHeld=make(8,64,114,17,"held",() -> action(0));
        allowAll=make(width-268,142,76,17,"any",() -> action(1));
        make(150,84,23,17,"-",() -> action(2)); make(176,84,23,17,"+",() -> action(3));
        make(150,104,23,17,"-",() -> action(4)); make(176,104,23,17,"+",() -> action(5));
        make(width-189,142,76,17,"reset",() -> action(6));
        make(width-113,142,105,17,"release",() -> send.accept(PortMenuData.RELEASE));
        update();
    }
    private Component text(String part,Object... args) { return Component.translatable("gui.basecontrol.port."+part,args); }
    private Button make(int x,int y,int w,int h,String label,Runnable click) {
        var title=label.equals("+") || label.equals("-") ? Component.literal(label) : text(label);
        if(label.equals("reset"))title=title.copy().withStyle(style->style.withColor(ActionTone.DELETE.text));
        else if(label.equals("release") || label.equals("any"))title=title.copy().withStyle(style->style.withColor(ActionTone.REMOVE.text));
        Button button=Button.builder(title,b -> click.run()).bounds(left+x,top+y,w,h).build();
        register.accept(button); controls.add(button);
        return button;
    }
    private void action(int id) { send.accept(PortMenuData.button(family,id)); }
    public boolean open() { return opened && data.available(); }
    public void update() {
        if (!data.available()) opened=false;
        for (var control : controls) control.visible = open();
        families[Family.CHEMICAL.ordinal()].visible=open() && data.chemicals();
        if (!data.chemicals() && family==Family.CHEMICAL) family=Family.ITEM;
        toggle.visible=data.available();
        toggle.setMessage(text(open() ? "back" : "settings"));
        for (var f : Family.values()) families[f.ordinal()].active=f!=family;
        useHeld.active = allowAll.active = family!=Family.ENERGY;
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
        draw.draw(text("filter",filterText),9,50);
        draw.draw(text("rate",amount(Field.RATE)),9,88);
        draw.draw(text("batch",amount(Field.BATCH)),9,108);
        int flow=data.number(family,Field.FLOW);
        draw.draw(flow<0 ? text("delivered",data.number(family,Field.DELIVERED))
                : text("flow",flow,data.number(family,Field.DELIVERED)),9,126);
    }
    private Component amount(Field key) {
        int n=data.number(family,key);
        return n==0 ? text("unlimited") : Component.literal(Integer.toString(n));
    }
}
