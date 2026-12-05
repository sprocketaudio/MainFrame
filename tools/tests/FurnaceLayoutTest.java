package net.sprocketgames.mainframe.terminal;

public final class FurnaceLayoutTest {
    private static void check(boolean condition,String text){
        if(!condition)throw new AssertionError(text);
    }

    public static void main(String[] args) {
        for(int width:new int[]{300,316,356,456,528,768}){
            for(int height:new int[]{196,214,235,306,430}){
                var layout=FurnaceLayout.fit(width,height,width<345?100:65);
                for(int count:new int[]{0,1,4,64,256}){
                    int rows=Math.min(count,(layout.intakeTop()-layout.tableTop()-DesktopTable.HEADER-2)/layout.rowHeight());
                    if(count>0)check(rows>0,"at least one production row must fit at "+width+" x "+height);
                    check(layout.tableTop()+DesktopTable.HEADER+rows*layout.rowHeight()<layout.intakeTop(),
                            "configured rows overlap intake");
                }
                var intake=layout.intake(width/2+42);
                check(intake.x()+intake.w()/2==width/2+42 && intake.y()+intake.h()<=layout.divider(),
                        "intake aligns with the input column and stays above the inventory");
                check(layout.slot(9).x()+FurnaceLayout.GRID_WIDTH/2==width/2,"inventory must be centred");
                check(width-8-layout.settingsWidth(80)>=layout.slot(17).x()+layout.slot(17).w()+7,
                        "Settings must stay to the right of the hotbar and inventory");
                for(int i=0;i<36;i++){
                    var slot=layout.slot(i);
                    check(slot.y()>layout.divider() && slot.y()+slot.h()<height,"inventory overlaps the table or footer");
                    check(layout.target(slot.x()+1,slot.y()+1)==i+1,"inventory hit testing uses rendered slot positions");
                }
                check(layout.slot(0).y()-layout.slot(27).y()==FurnaceLayout.CELL+3,"hotbar gap");
            }
        }
        System.out.println("PASS furnace fixed columns, intake row and inventory hit regions at narrow and wide GUI sizes");
    }
}
