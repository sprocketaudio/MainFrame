package net.sprocketgames.mainframe.terminal;

import net.sprocketgames.mainframe.terminal.StationScreenBase.Bounds;

/** Main furnace window geometry, shared by painting, scrolling and inventory hit testing. */
record FurnaceLayout(int width,int height,int divider,int inventoryX,int inventoryY,int tableTop) {
    static final int CELL=18;
    private static final int GRID_HEIGHT=4*CELL+3;
    static final int GRID_WIDTH=9*CELL;
    static final int MIN_HEIGHT=240;

    static FurnaceLayout fit(int width,int height,int guidanceHeight){
        return fit(width,height,guidanceHeight,54);
    }
    static FurnaceLayout fit(int width,int height,int guidanceHeight,int tableTop){
        boolean compact=height<218;
        int gap=compact?3:5;
        int reserve=GRID_HEIGHT+(compact?15:22);
        int maximum=height-tableTop-DesktopTable.HEADER-(compact?18:20)-(compact?24:26)-gap-2;
        int reserved=Math.clamp(guidanceHeight+14,reserve,Math.max(reserve,maximum));
        return new FurnaceLayout(width,height,height-reserved,(width-GRID_WIDTH)/2,height-GRID_HEIGHT-(compact?4:8),tableTop);
    }
    private boolean compact(){return height<218;}
    Bounds attachmentPanel(int index,int panelCount){
        boolean right=index%2==0;
        int left=right?inventoryX+GRID_WIDTH+8:8;
        int end=right?width-8:inventoryX-8;
        int count=right?(panelCount+1)/2:panelCount/2;
        int share=Math.max(CELL,(end-left)/count);
        return new Bounds(left+(index/2)*share,inventoryY,share,3*CELL);
    }
    Bounds supplySlot(int index){
        var panel=inventoryX==8?new Bounds(178,inventoryY,width-186,54):attachmentPanel(1,2);
        return new Bounds(panel.x()+(panel.w()-8*CELL)/2+(index%8)*CELL,
                panel.y()+(panel.h()-2*CELL)/2+(index/8)*CELL,CELL,CELL);
    }
    int rowHeight(){return compact()?18:20;}
    int intakeHeight(){return compact()?24:26;}
    int intakeTop(){return divider-intakeHeight()-(compact()?3:5);}
    static float guidanceScale(int windowWidth){return windowWidth<345?.85f:1f;}
    int guidanceWidth(){return Math.max(0,inventoryX-19);}
    int settingsWidth(int preferred){return Math.min(preferred,Math.max(1,width-inventoryX-GRID_WIDTH-15));}
    Bounds intake(int inputCenter){
        // Horizontal table scrolling must leave room for the intake label and placement hint.
        int center=Math.clamp(inputCenter,100,width-100);
        return new Bounds(center-CELL/2,intakeTop()+(intakeHeight()-CELL)/2,CELL,CELL);
    }
    Bounds slot(int index){
        int column=index%9;
        int y=index<9?inventoryY+3*CELL+3:inventoryY+(index/9-1)*CELL;
        return new Bounds(inventoryX+column*CELL,y,CELL,CELL);
    }
    int target(double x,double y){
        for(int i=0;i<36;i++)if(slot(i).contains(x,y))return i+1;
        return -1;
    }
}
