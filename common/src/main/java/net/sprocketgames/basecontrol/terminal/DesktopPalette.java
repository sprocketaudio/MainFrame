package net.sprocketgames.basecontrol.terminal;

enum DesktopPalette {
    TEAL(0xff234247,0xff365d60,0xff8bcbbb),
    AMBER(0xff433830,0xff755439,0xffe4b579),
    INDIGO(0xff30364c,0xff505a82,0xffb6c3ec);

    final int background, title, accent;
    DesktopPalette(int background,int title,int accent){
        this.background=background; this.title=title; this.accent=accent;
    }
    static final int PANEL=0xff223136, FIELD=0xff172428, CONTROL=0xff34474a,
            TEXT=0xffecf0e6, MUTED=0xffa0b1ae, TRACK=0xff17262b;
    static DesktopPalette named(String name){
        for(var palette:values())if(palette.name().equals(name))return palette;
        return TEAL;
    }
}
