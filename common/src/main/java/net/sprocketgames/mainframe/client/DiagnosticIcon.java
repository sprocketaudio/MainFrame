package net.sprocketgames.mainframe.client;

import net.sprocketgames.mainframe.hardware.HardwareDiagnosis.Severity;
import net.sprocketgames.mainframe.terminal.DesktopTable;

public final class DiagnosticIcon {
    public static final int WIDTH=11, HEIGHT=9;

    private DiagnosticIcon(){}

    public static void paint(DesktopTable.Surface surface,int x,int y,Severity severity){
        if(severity!=Severity.NORMAL)
            surface.sprite(severity==Severity.ERROR?"diagnostic_error":"diagnostic_warning",x,y,WIDTH,HEIGHT);
    }
}
