package net.sprocketgames.basecontrol.client;

/** Colours for actions that remove a setting or delete saved work. */
public enum ActionTone {
    REMOVE(0xff694b2e,0xff896337,0xffca83),
    DELETE(0xff713b38,0xff995048,0xffa39b);

    public final int normal,hover,text;
    ActionTone(int normal,int hover,int text){this.normal=normal;this.hover=hover;this.text=text;}
}
