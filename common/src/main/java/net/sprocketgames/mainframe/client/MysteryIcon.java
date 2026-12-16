package net.sprocketgames.mainframe.client;

public final class MysteryIcon {
    private MysteryIcon(){}
    @FunctionalInterface public interface Fill {void rect(int left,int top,int right,int bottom,int colour);}
    public static void draw(Fill fill,int x,int y,int colour){
        fill.rect(x+5,y+1,x+11,y+3,colour);
        fill.rect(x+3,y+3,x+5,y+6,colour);
        fill.rect(x+11,y+3,x+13,y+7,colour);
        fill.rect(x+9,y+7,x+11,y+9,colour);
        fill.rect(x+7,y+9,x+9,y+11,colour);
        fill.rect(x+7,y+13,x+9,y+15,colour);
    }
}
