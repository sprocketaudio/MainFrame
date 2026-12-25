package net.sprocketgames.mainframe.terminal;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.client.DiagnosticIcon;
import net.sprocketgames.mainframe.hardware.HardwareDiagnosis.Severity;

final class StationDropdown<T> {
    record StatusLabel(String name,String status,int color,Severity severity){
        StatusLabel(String name,String status,int color){this(name,status,color,Severity.NORMAL);}
        String suffix(){return status.isEmpty()?"":" · "+status;}
        String full(){return name+suffix();}
        String prefix(Font font,int width){
            int room=width-font.width(suffix());
            if(font.width(name)<=room)return name;
            return font.plainSubstrByWidth(name,Math.max(0,room-font.width("…")))+"…";
        }
    }
    Function<T,StatusLabel> statusLabel;
    boolean showFullOption;
    java.util.function.Predicate<T> checked;
    private final int rowHeight;
    private final boolean compactIcons;
    private final Function<T,DesktopResource> resource;
    private final List<DesktopResource> visibleResources=new ArrayList<>();
    private int desktopWidth,desktopHeight;
    private static final int INSET = 3;
    private static final int LABEL_PADDING = 7 + 5;
    private static final int RESOURCE_PADDING = 25 + 4;
    private final List<T> options;
    private final Function<T, String> label;
    private final List<Button> rows = new ArrayList<>();
    private final T selected;
    private int x,y,width,height,first,visibleRows,cursor;
    private boolean dragging,keyboardChoice;
    private int lastMouseX=Integer.MIN_VALUE,lastMouseY=Integer.MIN_VALUE;
    private double dragDelta;
    private int dragFirst;
    private Font font;
    private Consumer<T> select;

    StationDropdown(List<T> options, T selected, Function<T, String> label, int first) {
        this(options,selected,label,first,null);
    }
    StationDropdown(List<T> options,T selected,Function<T,String> label,int first,Function<T,DesktopResource> resource){
        this(options,selected,label,first,resource,false);
    }
    StationDropdown(List<T> options,T selected,Function<T,String> label,int first,Function<T,DesktopResource> resource,boolean compactIcons){
        this.compactIcons=compactIcons;
        this.resource=resource;
        rowHeight=resource==null?16:compactIcons?20:25;
        this.options = options;
        this.selected = selected;
        this.label = label;
        this.first = first; this.cursor=first;
    }

    List<Button> rows() { return rows; }
    int first() { return first; }

    void layout(Button anchor,int above,int desktopWidth,int desktopHeight,Font font,boolean searchable,Consumer<T> select) {
        this.font=font;this.select=select;this.desktopWidth=desktopWidth;this.desktopHeight=desktopHeight;
        // Large catalogues already scroll. Measure the visible labels when painting each row.
        int textWidth = searchable || options.size()>128 ? Math.min(226,desktopWidth-20)
                : options.stream().mapToInt(option -> font.width(label.apply(option))).max().orElse(0);
        int below = anchor.getY() + anchor.getHeight() + 2;
        int spaceBelow = desktopHeight - below;
        int spaceAbove = above - 2;
        boolean down = spaceBelow >= options.size() * rowHeight + 2 * INSET || spaceBelow > spaceAbove;
        int available = down ? spaceBelow : spaceAbove;
        visibleRows = Math.min(options.size(), Math.max(1, (available - 2 * INSET) / rowHeight));
        int scrollbar = visibleRows < options.size() ? 7 : 0;
        int padding = checked != null ? 18 : resource != null ? RESOURCE_PADDING : LABEL_PADDING;
        int margins = 2 * INSET + scrollbar;
        width = Math.min(desktopWidth - 4, Math.max(anchor.getWidth(), textWidth + padding + margins));
        x = Math.clamp(anchor.getX(), 2, desktopWidth - width - 2);
        first = Math.clamp(first, 0, options.size() - visibleRows);
        height = visibleRows * rowHeight + 2 * INSET;
        y = down ? below : Math.max(0, spaceAbove - height);
        rows.clear();
        for (int i=0;i<visibleRows;i++) {
            int index=i;
            T option=options.get(first+i);
            var text = Component.literal(label.apply(option));
            rows.add(Button.builder(text, button -> select.accept(options.get(first+index)))
                    .bounds(x + INSET, y + INSET + rows.size() * rowHeight, width - margins, rowHeight)
                    .build());
        }
        updateResources();
    }
    private void updateResources(){
        visibleResources.clear();
        if(resource!=null)for(int i=0;i<rows.size();i++)visibleResources.add(resource.apply(options.get(first+i)));
    }

    boolean contains(double px, double py) {
        return px >= x && px < x + width && py >= y && py < y + height;
    }

    boolean scroll(double vertical) {
        int next = Math.clamp(first - (int)Math.signum(vertical), 0, options.size() - visibleRows);
        if (next == first) return false;
        position(next);
        cursor=Math.clamp(cursor,first,first+visibleRows-1);
        return true;
    }

    private void position(int value){
        first=Math.clamp(value,0,options.size()-visibleRows);
        for(int i=0;i<rows.size();i++)rows.get(i).setMessage(Component.literal(label.apply(options.get(first+i))));
        updateResources();
    }
    private int thumb(){return Math.max(7,visibleRows*rowHeight*visibleRows/options.size());}
    boolean startDrag(double px,double py){
        if(visibleRows>=options.size() || !contains(px,py) || px<x+width-8)return false;
        int travel=visibleRows*rowHeight-thumb(),start=travel*first/(options.size()-visibleRows);
        double off=py-y-INSET;
        if(off<start || off>=start+thumb())position(first+(off<start?-visibleRows:visibleRows));
        dragging=true;dragFirst=first;dragDelta=0;return true;
    }
    boolean dragging(){return dragging;}
    boolean drag(double dy){
        dragDelta+=dy;
        position(dragFirst+(int)Math.round(dragDelta*(options.size()-visibleRows)/Math.max(1,visibleRows*rowHeight-thumb())));
        return true;
    }
    boolean endDrag(){boolean was=dragging;dragging=false;return was;}
    void key(int key){
        keyboardChoice=true;
        if(key==257 || key==32){if(!rows.isEmpty() && rows.getFirst().active)select.accept(options.get(Math.clamp(cursor,0,options.size()-1)));return;}
        cursor=Math.clamp(switch(key){case 264->cursor+1;case 265->cursor-1;case 268->0;case 269->options.size()-1;
            case 267->cursor+visibleRows;default->cursor-visibleRows;},0,options.size()-1);
        if(cursor<first)position(cursor);else if(cursor>=first+visibleRows)position(cursor-visibleRows+1);
    }
    void paint(StationScreenBase.Paint paint, int mouseX, int mouseY,DesktopPalette theme) {
        if(mouseX!=lastMouseX || mouseY!=lastMouseY)keyboardChoice=false;
        lastMouseX=mouseX;lastMouseY=mouseY;
        paint.rect(x + 2, y + 2, width, height, 0x880c181b);
        paint.rect(x, y, width, height, theme.accent);
        paint.rect(x + 1, y + 1, width - 2, height - 2, 0xff192c30);
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            boolean current = Objects.equals(selected, options.get(first + i));
            if (keyboardChoice ? cursor==first+i : row.isMouseOver(mouseX,mouseY))
                paint.rect(row.getX(), row.getY(), row.getWidth(), rowHeight, theme.title);
            if (current) paint.rect(row.getX() + 1, row.getY() + 4, 2, 8, theme.accent);
            var r=resource==null?null:visibleResources.get(i);
            if(checked!=null)DesktopCheckbox.paint(paint,font,row.getX()+3,row.getY()+3,row.getWidth()-4,label.apply(options.get(first+i)),checked.test(options.get(first+i)),true,row.isMouseOver(mouseX,mouseY));
            else if(statusLabel!=null){
                var label=statusLabel.apply(options.get(first+i));
                int iconSpace=label.severity()==Severity.NORMAL?0:DiagnosticIcon.WIDTH+3;
                String prefix=label.prefix(font,row.getWidth()-LABEL_PADDING-iconSpace);
                paint.text(prefix,row.getX()+7,row.getY()+4,DesktopPalette.TEXT);
                paint.text(label.suffix(),row.getX()+7+font.width(prefix),row.getY()+4,label.color());
                DiagnosticIcon.paint(paint,row.getX()+row.getWidth()-5-DiagnosticIcon.WIDTH,
                        row.getY()+(rowHeight-DiagnosticIcon.HEIGHT)/2,label.severity());
            }
            else if(compactIcons){
                if(first+i==2)paint.rect(row.getX(),row.getY(),row.getWidth(),1,DesktopPalette.TRACK);
                if(r!=null)paint.resource(r,row.getX()+5,row.getY()+2);
                paint.text(row.getMessage().getString(),row.getX()+(r==null?7:25),row.getY()+6,DesktopPalette.TEXT);
            }
            else if(r==null)paint.text(font.plainSubstrByWidth(row.getMessage().getString(),row.getWidth()-LABEL_PADDING),row.getX()+7,row.getY()+4,0xffe8efde);
            else{
                paint.resource(r,row.getX()+5,row.getY()+4);
                int available=row.getWidth()-RESOURCE_PADDING;
                paint.text(font.plainSubstrByWidth(label.apply(options.get(first+i)).equals(r.id())?r.name():label.apply(options.get(first+i)),available),row.getX()+25,row.getY()+2,DesktopPalette.TEXT);
                paint.text(font.plainSubstrByWidth(r.caption(),available),row.getX()+25,row.getY()+13,DesktopPalette.MUTED);
            }
        }
        if (visibleRows < options.size()) {
            int trackHeight = visibleRows * rowHeight;
            int thumbHeight = thumb();
            int offset = (trackHeight - thumbHeight) * first / (options.size() - visibleRows);
            paint.rect(x+width-8,y+INSET,6,trackHeight,DesktopPalette.TRACK);
            paint.rect(x+width-8,y+INSET+offset,6,thumbHeight,theme.accent);
        }
        for(int i=0;i<rows.size();i++){
            var row=rows.get(i);
            if(!(keyboardChoice?cursor==first+i:row.isMouseOver(mouseX,mouseY)))continue;
            var r=resource==null?null:visibleResources.get(i);
            String label=row.getMessage().getString();
            if(compactIcons)break;
            boolean clipped=r==null?font.width(label)>row.getWidth()-LABEL_PADDING:
                    Math.max(font.width(label.equals(r.id())?r.name():label),font.width(r.caption()))>row.getWidth()-RESOURCE_PADDING;
            if(clipped){
                String tip=r==null?label:r.label();
                if(showFullOption && r!=null)tip=(label.equals(r.id())?r.name():label)+"\n"+r.caption();
                StationScreenBase.tooltip(paint,font,tip,keyboardChoice?row.getX():mouseX,
                        keyboardChoice?row.getY():mouseY,desktopWidth,desktopHeight);
            }
            break;
        }
    }
}
