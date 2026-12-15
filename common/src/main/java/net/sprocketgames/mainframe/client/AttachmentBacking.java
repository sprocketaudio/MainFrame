package net.sprocketgames.mainframe.client;

/** Compact attachment strip in the Material Catalogue. */
public record AttachmentBacking(int x,int y,int columns) {
    public static final int ITEM=16, HEIGHT=20;
    private static final int STEP=18;

    @FunctionalInterface
    public interface Fill {
        void fill(int left,int top,int right,int bottom,int colour);
    }

    public static int width(int columns){return columns*STEP+2;}

    public int itemX(int index,int count){
        return x+(width(columns)-(count*STEP-2))/2+index*STEP;
    }

    public int itemY(){return y+(HEIGHT-ITEM)/2;}

    public void draw(Fill fill){
        int right=x+width(columns),bottom=y+HEIGHT;
        fill.fill(x,y,right,bottom,0xff4d6e6e);
        fill.fill(x+1,y+1,right-1,bottom-1,0xff334f52);
        fill.fill(x,y,x+2,y+1,0xff8abbb1);
        fill.fill(right-2,y,right,y+1,0xff8abbb1);
        fill.fill(x,bottom-1,x+2,bottom,0xff8abbb1);
        fill.fill(right-2,bottom-1,right,bottom,0xff8abbb1);
    }
}
