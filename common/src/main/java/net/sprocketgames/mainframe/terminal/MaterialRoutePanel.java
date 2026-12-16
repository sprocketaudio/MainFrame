package net.sprocketgames.mainframe.terminal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.client.AttachmentBacking;
import net.sprocketgames.mainframe.client.FamilySignatureIcon;
import net.sprocketgames.mainframe.hardware.MaterialRouteView;
import net.sprocketgames.mainframe.hardware.MaterialRouteView.Route;
import net.sprocketgames.mainframe.hardware.MaterialRouteView.Setup;
import net.sprocketgames.mainframe.hardware.ManufacturingSlotColors;
import net.sprocketgames.mainframe.hardware.RouteRequirements;
import net.sprocketgames.mainframe.manufacturing.MaterialRouteSync;
import net.sprocketgames.mainframe.manufacturing.MaterialRouteText;

final class MaterialRoutePanel {
    private static final int HEADER=16, SLOT=21, ROW=SLOT+4;
    private static final int SIDE=8, GRID_TOP=54, FOOT=8, VERTICAL_GUTTER=8, HORIZONTAL_GUTTER=7;
    private static final int FAMILY_ICON=12, FAMILY_ICON_SPACE=FAMILY_ICON+3;
    private static final int SETUP_PADDING=4, REQUIREMENT_GAP=5, REQUIREMENT_PITCH=20;
    private static final int SETUP_BACKGROUND=0xff253539;
    private static final List<List<String>> PROGRESSION=List.of(
            List.of(),List.of("resonance_controller","thermal_regulator"),
            List.of("compression_unit","thermal_regulator"),List.of("resonance_controller"),
            List.of("compression_unit","field_modulator"),
            List.of("dimensional_transposer","resonance_controller","thermal_regulator"),
            List.of("compression_unit","dimensional_transposer","field_modulator"));
    private static final Comparator<Setup> ORDER=Comparator.comparingInt((Setup setup)->switch(setup.calibration()){
        case "none" -> 0;
        case "nether" -> 1;
        case "end" -> 2;
        default -> 3;
    }).thenComparingInt(setup->{
        int rank=PROGRESSION.indexOf(setup.attachments());
        return rank<0?PROGRESSION.size():rank;
    }).thenComparing(setup->String.join(",",setup.attachments()));

    private MaterialRouteView view;
    private List<MaterialRouteView.Family> columns=List.of();
    private List<Group> groups=List.of();
    private int xScroll,yScroll,maxX,maxY;
    private int[] columnStarts={0};
    private int setupWidth,attachmentColumns;
    private String selected="";
    private boolean revealSelection;
    private String query="";
    private List<String> matches=List.of();
    private int matchIndex;
    private StationScreenBase.Track horizontal,vertical;
    private record Group(Setup setup,List<List<Route>> cells,List<RouteRequirements.Item> requirements,int offset,int height) {}

    void reveal(String material){
        if(!material.isEmpty()){
            query="";
            matches=List.of();
            selected=material;
            revealSelection=true;
        }
    }

    String query(){return query;}

    void search(String value){
        if(query.equals(value))return;
        query=value;
        refreshMatches(false);
    }

    private void refreshMatches(boolean retainSelection){
        String term=query.strip().toLowerCase(Locale.ROOT);
        matches=term.isEmpty()?List.of():groups.stream().flatMap(group->group.cells().stream())
                .flatMap(List::stream).filter(route->!route.mystery() && MaterialRouteText.name(route).getString()
                        .toLowerCase(Locale.ROOT).contains(term)).map(Route::id).distinct().toList();
        matchIndex=retainSelection?Math.max(0,matches.indexOf(selected)):0;
        focusMatch();
    }

    void nextMatch(){
        if(matches.isEmpty())return;
        matchIndex=(matchIndex+1)%matches.size();
        focusMatch();
    }

    private void focusMatch(){
        selected=matches.isEmpty()?"":matches.get(matchIndex);
        revealSelection=!selected.isEmpty();
    }

    StationScreenBase.Track track(boolean across){return across?horizontal:vertical;}

    void offset(boolean across,int offset){
        if(across)xScroll=offset;else yScroll=offset;
    }

    void scroll(int x,int y){
        xScroll=Math.clamp(xScroll+x,0,maxX);
        yScroll=Math.clamp(yScroll+y,0,maxY);
    }

    private void layout(MaterialRouteView next,Font font){
        if(view==next)return;
        var used=next.routes().stream().map(Route::family).collect(java.util.stream.Collectors.toSet());
        columns=next.families().stream().filter(family->used.contains(family.id())).toList();
        attachmentColumns=Math.max(3,next.routes().stream().mapToInt(route->route.setup().attachments().size()).max().orElse(0));
        boolean calibration=next.routes().stream().anyMatch(route->!route.setup().calibration().equals("none"));
        setupWidth=2*SETUP_PADDING+AttachmentBacking.width(attachmentColumns)
                +(calibration?REQUIREMENT_GAP+REQUIREMENT_PITCH-1:0);
        if(!selected.isEmpty())revealSelection=true;
        view=next;
        var index=new java.util.TreeMap<Setup,LinkedHashMap<String,List<Route>>>(ORDER);
        for(var route:view.routes())index.computeIfAbsent(route.setup(),setup->new LinkedHashMap<>())
                .computeIfAbsent(route.family(),family->new ArrayList<>()).add(route);
        var built=new ArrayList<Group>();
        int y=0;
        for(var entry:index.entrySet()){
            var cells=columns.stream().map(family->entry.getValue().getOrDefault(family.id(),List.of())).toList();
            var setup=entry.getKey();
            var requirements=RouteRequirements.items(setup);
            built.add(new Group(setup,cells,requirements,y,ROW));
            y+=ROW;
        }
        groups=List.copyOf(built);
        columnStarts=new int[columns.size()+1];
        for(int col=0;col<columns.size();col++){
            int maxIcons=0;
            for(var group:groups)maxIcons=Math.max(maxIcons,group.cells().get(col).size());
            var family=columns.get(col);
            int heading=font.width(family.name())+8;
            if(!FamilySignatureIcon.sprite(family.id()).isEmpty())heading+=FAMILY_ICON_SPACE;
            columnStarts[col+1]=columnStarts[col]+Math.max(heading,6+maxIcons*SLOT);
        }
        if(!query.isEmpty())refreshMatches(true);
    }

    private int gridWidth(){return setupWidth+columnStarts[columnStarts.length-1];}
    private int gridHeight(){return groups.size()*ROW;}

    int preferredWidth(Font font,int availableHeight){
        layout(MaterialRouteSync.view(),font);
        if(groups.isEmpty())return 360;
        return gridWidth()+2*SIDE+(gridHeight()+GRID_TOP+FOOT>availableHeight?VERTICAL_GUTTER:0);
    }

    int preferredHeight(Font font,int availableWidth){
        layout(MaterialRouteSync.view(),font);
        return gridHeight()+GRID_TOP+FOOT+(gridWidth()+2*SIDE>availableWidth?HORIZONTAL_GUTTER:0);
    }

    void paint(StationScreenBase.Paint p,Font font,DesktopPalette theme,int x0,int y0,int width,int height,int mx,int my){
        tooltipUnderPointer=List.of();
        horizontal=vertical=null;
        layout(MaterialRouteSync.view(),font);
        int left=x0+SIDE, top=y0+GRID_TOP;
        int right=x0+width-SIDE, bottom=y0+height-FOOT;
        boolean needsVertical=gridHeight()>bottom-top;
        if(gridWidth()>right-left-(needsVertical?VERTICAL_GUTTER:0))bottom-=HORIZONTAL_GUTTER;
        if(gridHeight()>bottom-top)right-=VERTICAL_GUTTER;
        int grid=left+setupWidth;
        if(right<=grid || bottom<=top)return;
        if(groups.isEmpty()){
            p.text(MaterialRouteText.text("empty").getString(),left,top,DesktopPalette.MUTED);
            return;
        }
        maxX=Math.max(0,columnStarts[columnStarts.length-1]-(right-grid));
        maxY=Math.max(0,gridHeight()-(bottom-top));
        if(revealSelection)reveal(right-grid,bottom-top);
        scroll(0,0);
        int hoverX=mx>=grid && mx<right && my>=top-HEADER && my<bottom?mx-grid+xScroll:-1;
        int hoverY=my>=top && my<bottom?my-top+yScroll:-1;
        List<Component> tooltip=List.of();
        p.rect(left,top-HEADER,setupWidth-1,HEADER-1,DesktopPalette.CONTROL);
        int headingY=top-HEADER+(HEADER-font.lineHeight)/2;
        p.text(MaterialRouteText.text("setup").getString(),left+4,headingY,DesktopPalette.TEXT);
        p.clip(grid,top-HEADER,right-grid,HEADER);
        for(int col=0;col<columns.size();col++){
            int x=grid+columnStarts[col]-xScroll;
            int column=columnStarts[col+1]-columnStarts[col];
            if(x+column<=grid || x>=right)continue;
            var family=columns.get(col);
            p.rect(x,top-HEADER,column-1,HEADER-1,hoverX>=columnStarts[col] && hoverX<columnStarts[col+1]?theme.title:DesktopPalette.CONTROL);
            String icon=FamilySignatureIcon.sprite(family.id());
            int iconSpace=icon.isEmpty()?0:FAMILY_ICON_SPACE;
            int headingX=x+(column-font.width(family.name())-iconSpace)/2;
            if(!icon.isEmpty())p.sprite(icon,headingX,top-HEADER+(HEADER-FAMILY_ICON)/2,FAMILY_ICON,FAMILY_ICON);
            p.text(family.name(),headingX+iconSpace,headingY,DesktopPalette.TEXT);
        }
        p.unclip();
        p.clip(left,top,right-left,bottom-top);
        for(var group:groups){
            int y=top+group.offset()-yScroll;
            if(y+group.height()<=top || y>=bottom)continue;
            boolean hovered=hoverY>=group.offset() && hoverY<group.offset()+group.height() && mx>=left && mx<grid;
            p.rect(left,y,setupWidth-1,group.height()-1,hovered?theme.title:SETUP_BACKGROUND);
            int backingWidth=AttachmentBacking.width(attachmentColumns);
            var backing=new AttachmentBacking(left+SETUP_PADDING,y+(group.height()-AttachmentBacking.HEIGHT)/2,attachmentColumns);
            backing.draw((x1,y1,x2,y2,colour)->p.rect(x1,y1,x2-x1,y2-y1,colour));
            var setup=group.setup();
            if(setup.attachments().isEmpty()){
                String label=MaterialRouteText.text("setup_na").getString();
                p.text(label,backing.x()+(backingWidth-font.width(label))/2,
                        backing.y()+(AttachmentBacking.HEIGHT-font.lineHeight)/2,DesktopPalette.MUTED);
            }
            int count=setup.attachments().size();
            for(int i=0;i<count;i++){
                String item="mainframe:"+setup.attachments().get(i);
                var icon=DesktopResource.lookup("item",item);
                if(icon!=null)p.resource(icon,backing.itemX(i,count),backing.itemY());
            }
            int requirementX=backing.x()+backingWidth+REQUIREMENT_GAP;
            var requirements=group.requirements();
            int iconY=y+(group.height()-16)/2;
            for(int i=0;i<requirements.size();i++){
                var requirement=requirements.get(i);
                var icon=DesktopResource.lookup("item",requirement.id());
                int iconX=requirementX+REQUIREMENT_PITCH*i;
                p.rect(iconX-1,iconY-1,18,18,ManufacturingSlotColors.CALIBRATION);
                p.rect(iconX,iconY,16,16,DesktopPalette.FIELD);
                if(icon!=null)p.resource(icon,iconX,iconY);
            }
            if(hovered)tooltip=MaterialRouteText.setup(setup,theme.accent & 0xffffff);
        }
        p.unclip();
        p.clip(grid,top,right-grid,bottom-top);
        for(var group:groups){
            int y=top+group.offset()-yScroll;
            if(y+group.height()<=top || y>=bottom)continue;
            for(int col=0;col<group.cells().size();col++){
                int x=grid+columnStarts[col]-xScroll;
                int column=columnStarts[col+1]-columnStarts[col];
                if(x+column<=grid || x>=right)continue;
                p.rect(x,y,column-1,group.height()-1,DesktopPalette.FIELD);
                var entries=group.cells().get(col);
                for(int i=0;i<entries.size();i++){
                    var route=entries.get(i);
                    int sx=x+3+i*SLOT,sy=y+2;
                    if(sx+SLOT<=grid || sx>=right)continue;
                    boolean hot=mx>=grid && mx<right && my>=top && my<bottom
                            && mx>=sx && mx<sx+SLOT && my>=sy && my<sy+SLOT;
                    boolean focus=!route.mystery() && selected.equals(route.id());
                    var icon=route.mystery()?null:DesktopResource.lookup("item",route.output());
                    if(hot || focus){
                        int edge=focus?DesktopPalette.AMBER.accent:theme.title;
                        p.rect(sx,sy,SLOT,1,edge);
                        p.rect(sx,sy+SLOT-1,SLOT,1,edge);
                        p.rect(sx,sy+1,1,SLOT-2,edge);
                        p.rect(sx+SLOT-1,sy+1,1,SLOT-2,edge);
                    }
                    if(icon!=null)p.signature(icon,sx+1,sy+1,19);
                    if(route.mystery()){
                        net.sprocketgames.mainframe.client.MysteryIcon.draw((a,b,r,d,colour)->p.rect(a,b,r-a,d-b,colour),
                                sx+3,sy+3,theme.accent);
                    }else if(!route.unlocked()){
                        p.layer();
                        lock(p,sx+15,sy+13);
                    }
                    if(hot)tooltip=MaterialRouteText.tooltip(route,Component.literal(columns.get(col).name()),theme.accent & 0xffffff);
                }
            }
        }
        p.unclip();
        if(maxX>0){
            horizontal=new StationScreenBase.Track(grid,bottom+2,right-grid,right-grid,maxX,xScroll,true);
            horizontal.draw(p,theme.title);
        }
        if(maxY>0){
            vertical=new StationScreenBase.Track(right+2,top,bottom-top,bottom-top,maxY,yScroll,false);
            vertical.draw(p,theme.title);
        }
        tooltipUnderPointer=tooltip;
    }

    private List<Component> tooltipUnderPointer=List.of();
    List<Component> tooltip(){return tooltipUnderPointer;}
    static void lock(DesktopTable.Surface p,int x,int y){
        p.rect(x,y+2,5,5,0xff28241f);
        p.rect(x,y+3,5,3,0xffdeb471);
        p.rect(x+1,y,3,1,0xffdeb471);
        p.rect(x+1,y+1,1,2,0xffdeb471);
        p.rect(x+3,y+1,1,2,0xffdeb471);
        p.rect(x+2,y+4,1,1,0xff59411f);
    }

    private void reveal(int horizontalSpace,int verticalSpace){
        revealSelection=false;
        for(var group:groups)for(int col=0;col<group.cells().size();col++){
            var entries=group.cells().get(col);
            for(int index=0;index<entries.size();index++)if(selected.equals(entries.get(index).id())){
                int x=columnStarts[col]+3+index*SLOT;
                int y=group.offset()+2;
                xScroll=Math.clamp(xScroll,x+Math.min(SLOT,horizontalSpace)-horizontalSpace,x);
                yScroll=Math.clamp(yScroll,y+Math.min(SLOT,verticalSpace)-verticalSpace,y);
                return;
            }
        }
    }
}
