package net.sprocketgames.basecontrol.runtime;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.sprocketgames.basecontrol.core.HistoryLog;

/** Server limits on saved content. The hard bounds also protect persistence and packet decoders. */
public record ControlRoomLimits(int dashboards,int charts,int widgets,int series,int logs,int canvasWidth,int canvasHeight,int playlist) {
    public static final int LIBRARY_MAX=256, WIDGET_MAX=128, SERIES_MAX=32, CANVAS_MAX=8192;
    public static final int PLAYLIST_MAX=128, BOARD_BYTES=30_000, LIBRARY_BYTES=8_388_608;
    public static final ControlRoomLimits DEFAULT=new ControlRoomLimits(128,128,96,16,512,4096,3072,64);

    static final class Settings {
        private final ModConfigSpec.IntValue dashboards,charts,widgets,series,logs,width,height,playlist;

        Settings(ModConfigSpec.Builder builder){
            builder.comment("Safety limits for saved content per computer. Lowering a limit does not delete existing content.")
                    .push("controlRoom");
            dashboards=builder.defineInRange("savedDashboards",DEFAULT.dashboards,1,LIBRARY_MAX);
            charts=builder.defineInRange("savedCharts",DEFAULT.charts,1,LIBRARY_MAX);
            widgets=builder.defineInRange("widgetsPerDashboard",DEFAULT.widgets,1,WIDGET_MAX);
            series=builder.defineInRange("seriesPerChart",DEFAULT.series,1,SERIES_MAX);
            logs=builder.defineInRange("loggingEntries",DEFAULT.logs,1,HistoryLog.MAX_CHANNELS);
            width=builder.defineInRange("dashboardWidth",DEFAULT.canvasWidth,120,CANVAS_MAX);
            height=builder.defineInRange("dashboardHeight",DEFAULT.canvasHeight,64,CANVAS_MAX);
            playlist=builder.defineInRange("displayPlaylistEntries",DEFAULT.playlist,1,PLAYLIST_MAX);
            builder.pop();
        }

        ControlRoomLimits read(){
            return new ControlRoomLimits(dashboards.get(),charts.get(),widgets.get(),series.get(),logs.get(),width.get(),height.get(),playlist.get());
        }
    }
}
