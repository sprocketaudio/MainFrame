package net.sprocketgames.mainframe.watch;

final class ModuleArt {
    private ModuleArt(){}
    private static final String[] BLINK={
            "............",
            "...X...X....",
            "..XXX.XXX...",
            "...XXX.XXX..",
            "XX..XXX.XXX.",
            "XX...XXX.XXX",
            "XX...XXX.XXX",
            "XX..XXX.XXX.",
            "...XXX.XXX..",
            "..XXX.XXX...",
            "...X...X....",
            "............"};
    private static final String[] RECALL={
            "....XXXX....",
            "...XXXXXX...",
            "..XXX..XXX..",
            ".XXX....XXX.",
            "XXX......XXX",
            "XXXXXXXXXXXX",
            "X.X......X.X",
            "..X......X..",
            "..X..XX..X..",
            "..X..XX..X..",
            "..X..XX..X..",
            "..XXXXXXXX.."};
    private static final String[] DISCHARGE={
            "......XXXX..",
            ".....XXXX...",
            "....XXXX....",
            "....XXXX....",
            "...XXXXXXXX.",
            "..XXXXXXXX..",
            ".XXXXXXXX...",
            "....XXXX....",
            "....XX......",
            "...XX.......",
            "...X........",
            "..X........."};
    private static final String[] RECOVERY={
            "....XXXX....",
            "....XXXX....",
            "....XXXX....",
            "....XXXX....",
            "XXXXXXXXXXXX",
            "XXXXX..XXXXX",
            "XXXXX..XXXXX",
            "XXXXXXXXXXXX",
            "....XXXX....",
            "....XXXX....",
            "....XXXX....",
            "....XXXX...."};
    private static final String[] TEMPORAL_ACCELERATION={
            "...XXXXXX...",
            "............",
            "....XXXX....",
            "...X....X...",
            "..X..X...X..",
            ".X...X....X.",
            ".X...X....X.",
            ".X...XXXX.X.",
            ".X........X.",
            "..X......X..",
            "...X....X...",
            "....XXXX...."};
    private static final String[] EXTENDED_REACH={
            "......XXXXXX",
            "......X....X",
            "......X..X.X",
            "......X.X..X",
            "......XX...X",
            "......XXXXXX",
            ".XX..X......",
            ".XX.X.......",
            ".XXX........",
            ".XX.........",
            ".XXXXX......",
            ".XXXXX......"};
    static String[] icon(Ability ability){
        return switch(ability){
            case BLINK->BLINK;
            case RECALL->RECALL;
            case DISCHARGE->DISCHARGE;
            case RECOVERY->RECOVERY;
            case TEMPORAL_ACCELERATION->TEMPORAL_ACCELERATION;
            case EXTENDED_REACH->EXTENDED_REACH;
        };
    }
    static int tint(Ability ability){
        return switch(ability){
            case BLINK->0xff94dbff;
            case RECALL->0xffc8adff;
            case DISCHARGE->0xffffb361;
            case RECOVERY->0xff94eeac;
            case TEMPORAL_ACCELERATION->0xffffe98b;
            case EXTENDED_REACH->0xff87e8d7;
        };
    }
}
