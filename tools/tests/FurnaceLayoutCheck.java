package net.sprocketgames.mainframe.terminal;

public final class FurnaceLayoutCheck {
    public static void main(String[] args){
        for(int width:new int[]{320,440,528,720})for(int height:new int[]{FurnaceLayout.MIN_HEIGHT,260,306,400}){
            var layout=FurnaceLayout.fit(width,height,65);
            var recipeLayout=FurnaceLayout.fit(width,height,65,45);
            if(recipeLayout.tableTop()>=layout.tableTop() || recipeLayout.inventoryY()!=layout.inventoryY()
                    || recipeLayout.divider()-recipeLayout.tableTop()<DesktopTable.HEADER+recipeLayout.rowHeight())
                throw new AssertionError("Recipe header must free table space without moving the inventory");
            var right=layout.attachmentPanel(0,1);
            var left=layout.attachmentPanel(1,2);
            if(layout.inventoryX()!=(width-FurnaceLayout.GRID_WIDTH)/2 ||
                    right.x()<=layout.inventoryX()+FurnaceLayout.GRID_WIDTH ||
                    left.x()+left.w()>=layout.inventoryX() ||
                    right.y()!=layout.inventoryY() || right.h()!=3*FurnaceLayout.CELL ||
                    right.y()+right.h()>height-25 ||
                    layout.intakeTop()-layout.tableTop()<DesktopTable.HEADER+layout.rowHeight()+2)
                throw new AssertionError("Invalid manufacturing layout at "+width+" x "+height);
        }
        System.out.println("Manufacturing inventory and attachment layout checks passed");
    }
}
