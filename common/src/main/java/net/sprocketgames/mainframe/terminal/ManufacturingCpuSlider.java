package net.sprocketgames.mainframe.terminal;

import java.math.BigDecimal;
import java.util.UUID;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** Slider and numeric input edit one draft. Apply sends the value to the peripheral. */
final class ManufacturingCpuSlider {
    private Button button;
    private EditBox edit;
    private ProductionView.MachineDetail detail;
    private UUID dragging;

    void bind(Button button,EditBox edit,ProductionView.MachineDetail detail){
        this.button=button;this.edit=edit;this.detail=detail;
    }
    void unbind(){button=null;edit=null;detail=null;}
    boolean owns(Button widget){return button==widget;}
    static int percent(String text){
        try{int value=Integer.parseInt(text);return value>=1 && value<=100?value:0;}
        catch(NumberFormatException invalid){return 0;}
    }
    boolean begin(double x,double y){
        if(button==null || !button.visible || !button.isMouseOver(x,y))return false;
        dragging=detail.machine().id();return drag(x);
    }
    boolean drag(double x){
        if(dragging==null)return false;
        if(button==null || !dragging.equals(detail.machine().id())){end();return false;}
        int travel=Math.max(1,button.getWidth()-10);
        int value=1+(int)Math.round(99*Math.clamp((x-button.getX()-5)/travel,0,1));
        edit.setValue(Integer.toString(value));return true;
    }
    boolean end(){boolean active=dragging!=null;dragging=null;return active;}
    void paint(StationScreenBase.Paint p,Font font,int accent,boolean hover){
        int x=button.getX(),y=button.getY(),w=button.getWidth();
        int value=percent(edit.getValue());
        int track=y+11;
        p.rect(x,track,w,3,DesktopPalette.FIELD);
        if(value==0)return;
        int thumb=(w-10)*(value-1)/99;
        p.rect(x,track,thumb+5,3,accent);
        p.rect(x+thumb+2,track-2,6,7,hover?DesktopPalette.TEXT:accent);
        String label=value+"%";
        if(detail.effectiveCpu()>=0){
            String mips=net.sprocketgames.mainframe.core.NumberText.compact(BigDecimal.valueOf((long)detail.effectiveCpu()*value,2));
            label=Component.translatable("mainframe.station.production.cpu_equivalent",label,mips).getString();
        }
        p.text(font.plainSubstrByWidth(label,w),x,y+1,DesktopPalette.TEXT);
    }
}
