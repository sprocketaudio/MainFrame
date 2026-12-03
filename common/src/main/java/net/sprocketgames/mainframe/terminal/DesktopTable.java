package net.sprocketgames.mainframe.terminal;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;

/** Fixed header, scrollable rows and a single geometry for painting and pointer input. */
public final class DesktopTable<T> {
    public interface Surface {
        void rect(int x,int y,int w,int h,int color);
        void text(String value,int x,int y,int color);
        void sprite(String id,int x,int y,int width,int height);
        void clip(int x,int y,int w,int h);
        void unclip();
    }

    public static final int HEADER=16, ROW=15;
    public record Column(String key,String title,int minimum,boolean numeric){}
    public record Row<T>(T target,List<String> cells,int indent,String arrow,int statusColor,String tip,DesktopResource icon){
        public Row(T target,List<String> cells,int indent,String arrow,int statusColor,String tip){
            this(target,cells,indent,arrow,statusColor,tip,null);
        }
    }
    private record Cell(String text,int offset){}
    private final List<Column> columns;
    private final List<Row<T>> rows;
    private final List<List<Cell>> lines=new ArrayList<>();
    private final int[] starts;
    final int width,totalWidth,visibleRows;

    public DesktopTable(Font font,int width,int height,List<Column> columns,List<Row<T>> rows){
        this(font,width,height,columns,rows,"");
    }

    DesktopTable(Font font,int width,int height,List<Column> columns,List<Row<T>> rows,String fitColumn){
        this.width=width;
        this.columns=List.copyOf(columns);
        this.rows=List.copyOf(rows);
        starts=new int[columns.size()+1];
        int[] widths=new int[columns.size()];
        int required=0,fitIndex=-1;
        for(int i=0;i<columns.size();i++){
            var column=columns.get(i);
            widths[i]=Math.max(column.minimum,font.width(column.title)+10);
            required+=widths[i];
            if(column.key.equals(fitColumn))fitIndex=i;
        }
        int extra=Math.max(0,width-required);
        if(fitIndex>=0 && extra>0){
            int preferred=widths[fitIndex];
            for(var row:rows){
                int padding=8+(fitIndex==0?row.indent:0);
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
        visibleRows=Math.max(1,(height-HEADER-(totalWidth>width?10:0))/ROW);
        lines.add(measure(font,columns.stream().map(Column::title).toList(),0));
        for(var row:rows)lines.add(measure(font,row.cells,row.indent));
    }
    private List<Cell> measure(Font font,List<String> values,int indent){
        var cells=new ArrayList<Cell>(values.size());
        for(int i=0;i<values.size();i++){
            String text=values.get(i);
            int left=i==0?indent+4:4;
            int room=starts[i+1]-starts[i]-left-4;
            if(font.width(text)>room)text=font.plainSubstrByWidth(text,Math.max(0,room-font.width("…")))+"…";
            cells.add(new Cell(text,columns.get(i).numeric?starts[i+1]-4-font.width(text):starts[i]+left));
        }
        return cells;
    }
    public int visibleRows(){return visibleRows;}
    public int verticalMax(){return Math.max(0,rows.size()-visibleRows);}
    int horizontalMax(){return totalWidth-width;}
    String header(int x,int y,int pan){
        if(x<0 || x>=width || y<0 || y>=HEADER)return null;
        for(int i=0;i<columns.size();i++)if(x+pan<starts[i+1])return columns.get(i).key;
        return null;
    }
    public Row<T> row(int x,int y,int first){
        if(x<0 || x>=width || y<HEADER)return null;
        int i=(y-HEADER)/ROW;
        return i<visibleRows && first+i<rows.size()?rows.get(first+i):null;
    }
    void paint(StationScreenBase.Paint p,int x,int y,int first,int pan,int accent){
        paint(p,x,y,first,pan,accent,null,1);
    }
    public void paint(Surface p,int x,int y,int first,int pan,int accent,Object selected,int statusColumn){
        p.clip(x,y,width,HEADER+visibleRows*ROW);
        p.rect(x,y,width,HEADER,DesktopPalette.CONTROL);
        p.rect(x,y+HEADER-1,width,1,accent);
        draw(p,x-pan,y+4,lines.getFirst(),DesktopPalette.TEXT,-1);
        for(int i=0;i<visibleRows && first+i<rows.size();i++){
            int ry=y+HEADER+i*ROW;
            var row=rows.get(first+i);
            if(row.indent<=10 || row.icon!=null)p.rect(x,ry,width,ROW,0xff2a3c40);
            if(selected!=null && selected.equals(row.target))p.rect(x,ry,width,ROW,DesktopPalette.CONTROL);
            if(selected!=null && selected.equals(row.target))p.rect(x,ry,2,ROW,accent);
            p.rect(x,ry+ROW-1,width,1,0xff3b4a4d);
            if(row.icon!=null && p instanceof StationScreenBase.Paint desktop){
                desktop.canvas(x-pan+4,ry+2,.625f);
                desktop.resource(row.icon,0,0);
                desktop.endCanvas();
            }
            if(!row.arrow.isEmpty())p.sprite(row.arrow,x-pan+3,ry+4,7,7);
            draw(p,x-pan,ry+3,lines.get(first+i+1),row.statusColor,statusColumn);
        }
        p.unclip();
    }
    private static void draw(Surface p,int x,int y,List<Cell> cells,int statusColor,int statusColumn){
        for(int i=0;i<cells.size();i++){
            var c=cells.get(i);
            p.text(c.text,x+c.offset,y,i==statusColumn?statusColor:DesktopPalette.TEXT);
        }
    }
}
