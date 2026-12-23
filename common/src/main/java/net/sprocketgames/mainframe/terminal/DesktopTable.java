package net.sprocketgames.mainframe.terminal;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;

/** Fixed header, scrollable rows and a single geometry for painting and pointer input. */
public final class DesktopTable<T> {
    public interface Surface extends DesktopChrome.Surface {
        void rect(int x,int y,int w,int h,int color);
        void text(String value,int x,int y,int color);
        void sprite(String id,int x,int y,int width,int height);
        void clip(int x,int y,int w,int h);
        void unclip();
    }

    public static final int HEADER=16, ROW=15;
    public record Column(String key,String title,int minimum,boolean numeric){}
    public record CellSprite(int column,String id){
        static final int SIZE=12, SPACE=15;
    }
    public record Row<T>(T target,List<String> cells,int indent,String arrow,int statusColor,String tip,DesktopResource icon,
                         boolean signature,int progressColumn,ProductionProgress progress,boolean dimmed,CellSprite sprite){
        public Row(T target,List<String> cells,int indent,String arrow,int statusColor,String tip,DesktopResource icon,
                   boolean signature,int progressColumn,ProductionProgress progress,boolean dimmed){
            this(target,cells,indent,arrow,statusColor,tip,icon,signature,progressColumn,progress,dimmed,null);
        }
        public Row(T target,List<String> cells,int indent,String arrow,int statusColor,String tip,DesktopResource icon,
                   boolean signature,int progressColumn,ProductionProgress progress){
            this(target,cells,indent,arrow,statusColor,tip,icon,signature,progressColumn,progress,false);
        }
        public Row(T target,List<String> cells,int indent,String arrow,int statusColor,String tip,DesktopResource icon){
            this(target,cells,indent,arrow,statusColor,tip,icon,false,-1,null);
        }
        public Row(T target,List<String> cells,int indent,String arrow,int statusColor,String tip){
            this(target,cells,indent,arrow,statusColor,tip,null);
        }
    }
    private record Cell(String text,int offset){}
    private final List<Column> columns;
    private final List<Row<T>> rows;
    private final List<List<Cell>> lines=new ArrayList<>();
    private static final Cell EDITED_CELL=new Cell("",0);
    private final int[] starts;
    private final int rowStart,rowCount;
    final int width,totalWidth,visibleRows,rowHeight;

    public DesktopTable(Font font,int width,int height,List<Column> columns,List<Row<T>> rows){
        this(font,width,height,columns,rows,"");
    }

    DesktopTable(Font font,int width,int height,List<Column> columns,List<Row<T>> rows,String fitColumn){
        this(font,width,height,columns,rows,fitColumn,0,rows.size(),Integer.MAX_VALUE);
    }
    DesktopTable(Font font,int width,int height,List<Column> columns,List<Row<T>> rows,String fitColumn,int rowStart,int rowCount,int rowLimit){
        this(font,width,height,columns,rows,fitColumn,rowStart,rowCount,rowLimit,ROW);
    }
    DesktopTable(Font font,int width,int height,List<Column> columns,List<Row<T>> rows,String fitColumn,int rowStart,int rowCount,int rowLimit,int rowHeight){
        this(font,width,height,columns,rows,fitColumn,rowStart,rowCount,rowLimit,rowHeight,0);
    }
    DesktopTable(Font font,int width,int height,List<Column> columns,List<Row<T>> rows,String fitColumn,int rowStart,int rowCount,int rowLimit,int rowHeight,int scrollbarSpace){

        this(font,width,height,columns,rows,fitColumn,rowStart,rowCount,rowLimit,rowHeight,scrollbarSpace,false);
    }

    DesktopTable(Font font,int width,int height,List<Column> columns,List<Row<T>> rows,String fitColumn,int rowStart,
                 int rowCount,int rowLimit,int rowHeight,int scrollbarSpace,boolean fitColumns){
        this.rowHeight=rowHeight;
        this.columns=List.copyOf(columns);
        this.rows=List.copyOf(rows);
        this.rowStart=rowStart;
        this.rowCount=rowCount;
        starts=new int[columns.size()+1];
        int[] widths=new int[columns.size()];
        int required=0,fitIndex=-1;
        for(int i=0;i<columns.size();i++){
            var column=columns.get(i);
            widths[i]=Math.max(column.minimum,font.width(column.title)+10);
            required+=widths[i];
            if(column.key.equals(fitColumn))fitIndex=i;
        }
        int fullWidthRows=Math.clamp((height-HEADER-(!fitColumns && required>width?10:0))/rowHeight,fitColumns?0:1,rowLimit);
        if(rowCount>fullWidthRows)width-=scrollbarSpace;
        this.width=width;
        if(fitColumns && required>width){
            int minimum=columns.stream().mapToInt(Column::minimum).sum();
            int used=0,baseUsed=0,preferredPadding=0;
            for(int i=0;i<widths.length;i++){
                int base=columns.get(i).minimum;
                baseUsed+=base;
                preferredPadding+=widths[i]-base;
                int end=minimum>width?baseUsed*width/minimum:
                        baseUsed+preferredPadding*(width-minimum)/Math.max(1,required-minimum);
                widths[i]=end-used;
                used=end;
            }
            required=used;
        }
        int extra=Math.max(0,width-required);
        if(fitIndex>=0 && extra>0){
            int preferred=widths[fitIndex];
            for(var row:rows){
                int padding=8+(fitIndex==0?row.indent:0)+spriteSpace(row.sprite,fitIndex);
                preferred=Math.max(preferred,font.width(row.cells.get(fitIndex))+padding);
            }
            int growth=Math.min(extra,preferred-widths[fitIndex]);
            widths[fitIndex]+=growth;
            extra-=growth;
        }
        for(int i=0;i<columns.size();i++){
            starts[i+1]=starts[i]+widths[i]+(i==0?extra:0);
        }
        totalWidth=starts[columns.size()];
        visibleRows=Math.clamp((height-HEADER-(totalWidth>width?10:0))/rowHeight,fitColumns?0:1,rowLimit);
        lines.add(measure(font,columns.stream().map(Column::title).toList(),0,null));
        for(var row:rows)lines.add(measure(font,row.cells,row.indent,row.sprite));
    }
    private static int spriteSpace(CellSprite sprite,int column){
        return sprite!=null && sprite.column==column?CellSprite.SPACE:0;
    }
    private List<Cell> measure(Font font,List<String> values,int indent,CellSprite sprite){
        var cells=new ArrayList<Cell>(values.size());
        for(int i=0;i<values.size();i++){
            String text=values.get(i);
            int left=(i==0?indent+4:4)+spriteSpace(sprite,i);
            int room=starts[i+1]-starts[i]-left-4;
            if(font.width(text)>room)text=font.plainSubstrByWidth(text,Math.max(0,room-font.width("…")))+"…";
            cells.add(new Cell(text,columns.get(i).numeric?starts[i+1]-4-font.width(text):starts[i]+left));
        }
        return cells;
    }
    public int visibleRows(){return visibleRows;}
    public int verticalMax(){return Math.max(0,rowCount-visibleRows);}
    int horizontalMax(){return totalWidth-width;}
    int columnStart(int index){return starts[index];}
    int columnCenter(String key){
        for(int i=0;i<columns.size();i++)if(columns.get(i).key.equals(key))return (starts[i]+starts[i+1])/2;
        return -1;
    }
    record ColumnSpan(int x,int w) {}
    ColumnSpan columnBounds(String key,int pan){
        for(int i=0;i<columns.size();i++)if(columns.get(i).key.equals(key)){
            int x=starts[i]-pan;
            int right=starts[i+1]-pan;
            return x>=0 && right<=width?new ColumnSpan(x,right-x):null;
        }
        return null;
    }
    String column(int x,int pan){
        int index=columnIndex(x,pan);
        return index<0?null:columns.get(index).key;
    }
    private int columnIndex(int x,int pan){
        if(x<0 || x>=width)return -1;
        for(int i=0;i<columns.size();i++)if(x+pan<starts[i+1])return i;
        return -1;
    }
    String header(int x,int y,int pan){return y<0 || y>=HEADER?null:column(x,pan);}
    void hideEditedCellText(int rowIndex,String key){
        int local=rowIndex-rowStart;
        if(local<0 || local>=rows.size())return;
        for(int column=0;column<columns.size();column++){
            if(columns.get(column).key.equals(key)){
                lines.get(local+1).set(column,EDITED_CELL);
                return;
            }
        }
    }
    String truncated(int x,int y,int first,int pan){
        int index=columnIndex(x,pan);
        if(index<0)return null;
        if(y>=0 && y<HEADER){
            String full=columns.get(index).title;
            return full.equals(lines.getFirst().get(index).text)?null:full;
        }
        var row=row(x,y,first);
        if(row==null)return null;
        int rowIndex=first+(y-HEADER)/rowHeight-rowStart;
        String full=row.cells.get(index);
        var cell=lines.get(rowIndex+1).get(index);
        return cell==EDITED_CELL || full.equals(cell.text)?null:full;
    }
    public Row<T> row(int x,int y,int first){
        if(x<0 || x>=width || y<HEADER)return null;
        int i=(y-HEADER)/rowHeight;
        int local=first+i-rowStart;
        return i<visibleRows && local>=0 && local<rows.size()?rows.get(local):null;
    }
    boolean contentHovered(Font font,int x,int y,int first,int pan){
        return contentHovered(font,x,y,first,pan,Integer.MAX_VALUE);
    }
    boolean contentHovered(Font font,int x,int y,int first,int pan,int maxTextWidth){
        var row=row(x,y,first);
        int column=columnIndex(x,pan);
        if(row==null || column<0)return false;
        int rowIndex=first+(y-HEADER)/rowHeight-rowStart;
        int rowY=(y-HEADER)%rowHeight-(rowHeight-ROW)/2;
        int contentX=x+pan;
        if(spriteSpace(row.sprite,column)>0 && contentX>=starts[column]+4 && contentX<starts[column]+4+CellSprite.SIZE
                && rowY>=1 && rowY<1+CellSprite.SIZE)return true;
        if(column==0 && row.icon!=null){
            int size=row.signature?12:10;
            int iconY=row.signature?1:2;
            if(contentX>=4 && contentX<4+size && rowY>=iconY && rowY<iconY+size)return true;
        }
        if(row.progress!=null && row.progress.available() && column==row.progressColumn)
            return contentX>=starts[column]+5 && contentX<starts[column+1]-5 && rowY>=5 && rowY<10;
        var cell=lines.get(rowIndex+1).get(column);
        return cell!=EDITED_CELL && contentX>=cell.offset && contentX<cell.offset+Math.min(maxTextWidth,font.width(cell.text))
                && rowY>=3 && rowY<3+font.lineHeight;
    }
    void paint(StationScreenBase.Paint p,int x,int y,int first,int pan,int accent){
        paint(p,x,y,first,pan,accent,null,1);
    }
    static void paintHeader(Surface p,int x,int y,int width,int accent){
        p.rect(x,y,width,HEADER,DesktopPalette.CONTROL);
        p.rect(x,y+HEADER-1,width,1,accent);
    }
    static void paintRow(Surface p,int x,int y,int width,int height,boolean filled,boolean selected,int accent){
        if(filled || selected)p.rect(x,y,width,height,selected?DesktopPalette.CONTROL:0xff2a3c40);
        if(selected)p.rect(x,y,2,height,accent);
        p.rect(x,y+height-1,width,1,0xff3b4a4d);
    }
    public void paint(Surface p,int x,int y,int first,int pan,int accent,Object selected,int statusColumn){
        p.clip(x,y,width,HEADER+visibleRows*rowHeight);
        paintHeader(p,x,y,width,accent);
        draw(p,x-pan,y+4,lines.getFirst(),DesktopPalette.TEXT,DesktopPalette.TEXT,-1,-1);
        long now=System.nanoTime();
        for(int i=0;i<visibleRows && first+i<rowCount;i++){
            int ry=y+HEADER+i*rowHeight;
            int center=(rowHeight-ROW)/2;
            int local=first+i-rowStart;
            if(local<0 || local>=rows.size())continue;
            var row=rows.get(local);
            paintRow(p,x,ry,width,rowHeight,row.indent<=10 || row.icon!=null,selected!=null && selected.equals(row.target),accent);
            if(row.icon!=null && p instanceof StationScreenBase.Paint desktop){
                if(row.signature)desktop.signature(row.icon,x-pan+4,ry+center+1,12);
                else{
                    desktop.canvas(x-pan+4,ry+center+2,.625f);
                    desktop.resource(row.icon,0,0);
                    desktop.endCanvas();
                }
                if(row.dimmed){
                    desktop.layer();
                    p.rect(x-pan+4,ry+center+2,10,10,0x902a3c40);
                }
            }
            if(row.sprite!=null)p.sprite(row.sprite.id,x-pan+starts[row.sprite.column]+4,ry+center+1,CellSprite.SIZE,CellSprite.SIZE);
            boolean meter=row.progress!=null && row.progress.available();
            if(meter){
                int c=row.progressColumn;
                StationScreenBase.paintProgress(p,x-pan+starts[c]+5,ry+center+5,starts[c+1]-starts[c]-10,5,row.progress.fraction(now),accent);
            }
            if(row.arrow.equals("material_lock")){
                if(p instanceof StationScreenBase.Paint desktop)desktop.layer();
                MaterialRoutePanel.lock(p,x-pan+12,ry+center+7);
            }
            else if(!row.arrow.isEmpty())p.sprite(row.arrow,x-pan+3,ry+center+4,7,7);
            int text=row.dimmed?DesktopPalette.MUTED:DesktopPalette.TEXT;
            draw(p,x-pan,ry+center+3,lines.get(local+1),text,row.dimmed?text:row.statusColor,statusColumn,meter?row.progressColumn:-1);
        }
        p.unclip();
    }
    private void draw(Surface p,int x,int y,List<Cell> cells,int textColor,int statusColor,int statusColumn,int meterColumn){
        for(int i=0;i<cells.size();i++){
            if(i==meterColumn)continue;
            var c=cells.get(i);
            if(c!=EDITED_CELL)p.text(c.text,x+c.offset,y,i==statusColumn?statusColor:textColor);
        }
    }
}
