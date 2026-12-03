package net.sprocketgames.mainframe.terminal;

import static net.sprocketgames.mainframe.core.ComputingResources.memory;
import static net.sprocketgames.mainframe.core.ComputingResources.gpu;
import net.sprocketgames.mainframe.hardware.display.DisplayProfile;
import net.sprocketgames.mainframe.hardware.display.DisplayProfile.Configuration;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Scheme;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Alignment;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.DisplayOption;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Colours;
import static net.sprocketgames.mainframe.hardware.ControlRoomLibrary.DisplayOption.*;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Board;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Widget;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Kind;
import net.sprocketgames.mainframe.client.DashboardPainter;
import net.sprocketgames.mainframe.client.ActionTone;

import java.util.ArrayList;
import net.minecraft.client.gui.components.AbstractWidget;
import java.util.List;
import java.util.UUID;
import net.sprocketgames.mainframe.core.HistoryLog.Channel;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Chart;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Series;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Axis;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.PlotStyle;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongConsumer;
import net.sprocketgames.mainframe.core.TransferProfile;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.core.HardwareSurvey;
import net.sprocketgames.mainframe.core.LogicProgram;
import net.sprocketgames.mainframe.core.ProgramBook;
import net.sprocketgames.mainframe.core.StarterRule;
import static net.sprocketgames.mainframe.terminal.StationPacket.Action;

abstract class StationScreenBase extends Screen {
    private static final com.google.gson.Gson BOARD_JSON=new com.google.gson.Gson();
    enum App { PROGRAMS, DEVICES, MONITOR, HARDWARE, ANALYTICS, EDIT, PORT, SETTINGS, HELP, DISPLAYS, PROCESSES }
    interface Paint extends DesktopTable.Surface {
        void rect(int x,int y,int w,int h,int color);
        void text(String value,int x,int y,int color);
        default void progress(int x,int y,int width,int height,long value,long capacity,int color){
            rect(x,y,width,height,DesktopPalette.FIELD);
            if(value>0 && capacity>0){
                int fill=Math.clamp(Math.round((double)value/capacity*width),1,width);
                rect(x,y,fill,height,color);
            }
        }
        void resource(DesktopResource resource,int x,int y);
        void sprite(String id,int x,int y,int width,int height);
        void nodeText(net.minecraft.util.FormattedCharSequence line,int x,int y,int color);
        default void canvas(int x,int y,float scale){transform(x,y,scale,scale);}
        void transform(int x,int y,float sx,float sy);
        void endCanvas();
        void head(int x,int y,int size);
        void icon(App app,int x,int y,int size);
        void layer();
        void clip(int x,int y,int w,int h);
        void unclip();
        void widget(AbstractWidget widget,boolean interactive);
    }
    private StationView view;
    private App app = App.PROGRAMS;
    private LogicProgram draft;
    private int chosen = -1, age;
    private boolean dirty;
    private String localError="";
    private App localErrorApp,noticeApp;
    private void showValidation(App source,String key){
        localErrorApp=source;
        localError=tr(key);
    }
    private App noticeOwner(String notice){
        return switch(notice){
            case "board_conflict","dashboard_limit","dashboard_size" -> App.MONITOR;
            case "chart_conflict","chart_limit","invalid_chart","logging_limit","archive_busy" -> App.ANALYTICS;
            case "display_changed" -> App.DISPLAYS;
            case "active_port" -> App.PORT;
            case "device_inaccessible" -> App.DEVICES;
            default -> focused;
        };
    }
    private final DesktopNotifications notifications=new DesktopNotifications();
    private String locatingDeviceName="";
    private long panelRequestDeadline;
    private void notifyDesktop(App source,DesktopNotifications.Type type,String message){
        notifications.post(source,type,label(source),message,clockMillis());
    }
    private static boolean toastNotice(String notice){
        return switch(notice){
            case "located_device","locate_unavailable","exported","imported","enabled_edit","deleted","display_saved",
                    "display_locate_unavailable","located_display" -> true;
            default -> false;
        };
    }
    private void desktopFeedback(StationView incoming){
        var info=DesktopNotifications.Type.INFORMATION;
        switch(incoming.notice()){
            case "located_device" -> notifyDesktop(App.DEVICES,info,tr("located_device",locatingDeviceName.isBlank()?tr("device_title"):locatingDeviceName));
            case "locate_unavailable" -> notifyDesktop(App.DEVICES,DesktopNotifications.Type.WARNING,tr("locate_unavailable"));
            case "exported","imported" -> notifyDesktop(App.PROGRAMS,info,tr(incoming.notice()));
            case "enabled_edit","deleted" -> notifyDesktop(App.EDIT,info,tr(incoming.notice()));
            case "display_saved" -> notifyDesktop(App.DISPLAYS,info,tr("display_saved"));
            case "display_locate_unavailable" -> notifyDesktop(App.DISPLAYS,DesktopNotifications.Type.WARNING,tr("display_locate_unavailable"));
        }
    }
    private void displayFeedback(String notice){
        if(savingPanel && switch(notice){case "display_saved","display_changed","invalid"->true;default->false;}){
            savingPanel=false;
            panelError=notice.equals("display_saved")?"":tr("display_changed");
            if(notice.equals("display_saved")){
                panelDraft=null;
                panelNameText=null;
            }
        }
        if(locatingPanel && notice.equals("located_display")){
            locatingPanel=false;
            StationClient.suspend(this);
            closeDesktop();
        }else if(notice.equals("display_locate_unavailable")){
            locatingPanel=false;
        }
    }
    boolean canResumeDisplay(StationView incoming){
        return view.worldId().equals(incoming.worldId()) && view.computerId().equals(incoming.computerId())
                && java.util.Objects.equals(view.localDisplay(),incoming.localDisplay()) && incoming.localSensor()==null;
    }
    void resumeDisplay(StationView incoming){
        view=incoming;
        showLauncher(false);openDropdown=null;directoryRequested=false;confirmation=null;
        if(focused!=App.DISPLAYS){
            order.remove(App.DISPLAYS);order.add(App.DISPLAYS);focused=App.DISPLAYS;
        }
        requestDisplayPreview();
        if(windows.containsKey(App.EDIT) || windows.containsKey(App.PORT)){
            workspaceRestoring=true;
            send(Action.RESTORE,draft==null?null:draft.id(),0,portDevice==null?"":portDevice.toString(),new byte[0]);
        }
    }
    private boolean statusChanged;
    private Button enableControl;
    private final java.util.Map<Button,ActionTone> actionTones=new java.util.IdentityHashMap<>();
    private final java.util.Map<Button,String> buttonIcons=new java.util.IdentityHashMap<>();
    private void markDirty() {
        localError="";
        statusChanged=true;
        dirty=true;
        if(enableControl!=null) enableControl.setMessage(Component.literal(tr("save_enable")));
    }
    private UUID device;
    private String deviceRole="";
    private UUID portDevice;
    private int portFamily;
    private net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Chart chartDraft;
    private boolean awaitingChart,axisRight,axisInvalid,rangeEditor,periodStats;
    private String rangeStart="",rangeEnd="";
    private String axisLow="",axisHigh="",axisThreshold="",axisLabel="";
    private int chartMouseX,chartMouseY,detailLine;
    private UUID inspectedChart;
    private List<net.sprocketgames.mainframe.core.HistoryLog.Point> exactPoints=List.of();
    private int exactSeries;
    private DesktopColourPicker colourPicker;
    private final java.util.Map<Button,Boolean> checks=new java.util.IdentityHashMap<>();
    private final java.util.Map<Button,Integer> swatches=new java.util.IdentityHashMap<>();
    private Board boardDraft,boardDraftBase;
    private Board comparedDraft,comparedSnapshot;
    private boolean draftMatchesSnapshot;
    private boolean hasDraftReadings(){
        if(comparedDraft!=boardDraft || comparedSnapshot!=view.dashboard()){
            comparedDraft=boardDraft;comparedSnapshot=view.dashboard();
            draftMatchesSnapshot=boardDraft!=null && boardDraft.sameReadings(comparedSnapshot);
        }
        return draftMatchesSnapshot;
    }
    private int selectedWidget=-1;
    private Button widgetPropertiesTab;
    private boolean movingCanvas, emptyCanvasClick, selectedWidgetClick;
    private boolean resizingWidget,draggingWidget,canvasWidth,canvasHeight;
    private int originalWidth,originalHeight;
    private float dragScale;
    private double widgetDx,widgetDy;
    private Widget originalWidget;
    private String widgetNumberError="";
    private boolean widgetTab,propertiesCollapsed;
    private static final int DIVIDER_HEIGHT=7;
    private boolean draggingPropertiesDivider;
    private double dividerHeightOnDrag;
    private final java.util.Map<String,String> invalidBoardFields=new java.util.HashMap<>();
    private static final int GRID=8;
    private static final List<Kind> WIDGET_KINDS=List.of(Kind.TEXT,Kind.VALUE,Kind.BAR,Kind.GAUGE,Kind.STATUS,Kind.ICON,Kind.CHART,Kind.TOGGLE,Kind.PULSE,Kind.INDICATOR);
    private String widgetLow="",widgetHigh="",widgetAmber="",widgetRed="";
    private int settingsFor=-1;
    private boolean awaitingBoard;
    private boolean retentionOpen;
    private String analyticPage="logging",analyticsSearch="";
    private boolean chart(){return analyticPage.equals("charts");}
    private void changePage(String page){
        if(!analyticPage.equals(page)){
            sourceMode=null;chartDraft=null;awaitingChart=false;propertiesSeries=0;rangeEditor=false;periodStats=false;
            retentionOpen=false;analyticsPan=0;localError="";filterAt=-1;
        }
        analyticPage=page;windows.get(App.ANALYTICS).offset=0;request(Action.REFRESH);rebuildWidgets();
    }
    private boolean editingOff;
    private int sidebarOffset,sidebarMax;
    private static int editorSidebarLeft(int width){return Math.max(100,width-145);}
    private int sidebarLeft(){return editorSidebarLeft(w);}
    private int inspectorEnd(){return h-58;}
    private int editorFooterTop(){return h-38;}
    private final java.util.Map<DropdownKey,String> queries=new java.util.HashMap<>();
    private final java.util.Map<Button,DesktopResource> resourceControls=new java.util.IdentityHashMap<>();
    private static net.minecraft.locale.Language resourceLanguage;
    private void identify(Button button,DesktopResource resource){
        if(button!=null && resource!=null)resourceControls.put(button,resource);
    }
    private void resourcePicker(int x,int y,int width,String key,StarterRule.Input input,String selected,
                                String defaultLabel,boolean allowAll,Consumer<String> choose) {
        var identity=new DropdownKey(app,key);
        String query=queries.getOrDefault(identity,"");
        var box=field(x,y,width,tr("search_resource"),query);
        numberBoxes.put(new NumberKey(draft==null?null:draft.id(),chosen,app.name()+key,false),box);
        box.setHint(Component.literal(tr("search_resource")).withStyle(style->style.withColor(0x829194)));
        boolean open=identity.equals(openDropdown) && app==focused && !launcher;
        if(app==focused && !launcher){
            if(resourceLanguage!=net.minecraft.locale.Language.getInstance()){
                resourceLanguage=net.minecraft.locale.Language.getInstance();CATALOGS.clear();
            }
            var families=CATALOGS.computeIfAbsent(minecraft.getConnection(),unused->new java.util.HashMap<>());
            String family=input.chemical()?"chemical":input.fluid()?"fluid":"item";
            visibleCatalog=families.computeIfAbsent(family,unused->new ResourceSearch.Catalog(StationPlatform.resources(input).iterator(),id->NativeResources.resolve(family,id).name()));
            if(open){
                searchBox=box;
                search.request(visibleCatalog,query,allowAll);
            }
        }
        box.setResponder(text->{
            if(text.equals(queries.getOrDefault(identity,"")))return;
            queries.put(identity,text);openDropdown=identity;dropdownFirst=0;
            setFocused(box);rebuildWidgets();
        });
        Function<String,DesktopResource> resource=id->DesktopResource.lookup(DesktopResource.family(input),id);
        String title=selected.isEmpty()?defaultLabel:resource.apply(selected).label();
        if(open && search.options().isEmpty()){
            String hint=tr(search.ready()?"no_matches":"searching");
            dropdown(x,y+18,width,key,List.of(""),"",unused->hint,unused->{},title);
            if(dropdownMenu!=null)dropdownMenu.rows().forEach(row->row.active=false);
        }else{
            dropdown(x,y+18,width,key,open?search.options():List.of(selected),selected,
                    id->id.isEmpty()?defaultLabel:id,id->{queries.remove(identity);choose.accept(id);},title,resource);
        }
    }
    private static final java.util.Map<Object,java.util.Map<String,ResourceSearch.Catalog>> CATALOGS=new java.util.WeakHashMap<>();
    private ResourceSearch.Catalog visibleCatalog;
    private final ResourceSearch search=new ResourceSearch();
    private EditBox searchBox;
    private EditBox field;
    private EditBox folder;
    private int left, top, w, h;
    private long draftRevision;
    private record Confirmation(UUID automation,int nodeId,String title,String subject,ActionTone tone,String verb,Runnable action) {
        Confirmation(UUID automation,int nodeId){this(automation,nodeId,null,null,nodeId>=0?ActionTone.REMOVE:ActionTone.DELETE,nodeId>=0?"remove_node":"delete",null);}
        boolean removesNode(){return nodeId>=0;}
    }
    private Confirmation confirmation;
    private final List<AbstractWidget> dialogButtons=new ArrayList<>();
    private int dialogX,dialogY,dialogWidth;
    private enum TimeUnit { SECONDS, TICKS }
    private TimeUnit timeUnit = TimeUnit.SECONDS;
    private record DropdownKey(App app, String control) {}
    private DropdownKey openDropdown;
    private StationDropdown<?> dropdownMenu;
    private int dropdownFirst;
    private record NumberKey(UUID program,int node,String label,boolean seconds) {}
    private final java.util.Map<NumberKey,EditBox> numberBoxes = new java.util.HashMap<>();
    private final java.util.Map<EditBox,String> invalidFields = new java.util.LinkedHashMap<>();
    private int inputLink = -1;
    private int panX, panY;
    private double zoom = 1;
    private int draggedNode = -1;
    private boolean panning, movingWindow, launcher, openingEditor;
    private static final int BAR=23, TRAY=67;
    private final List<App> order=new ArrayList<>();
    private record Label(int x,int y,String text,int color) {
        Label(int x,int y,String text){this(x,y,text,0xffe8efde);}
    }
    private static final class Window {
        float boardZoom=1;
        int boardPanX,boardPanY;
        int canvasShare=570; // Thousandths of the editor height available to the two panes.
        int x,y,width,height,offset,preferredW,preferredH,listMax,listRows,listTop;
        int normalW,normalH,savedX,savedY,savedW,savedH;
        boolean maximized;
        boolean hidden,pixelScroll;
        int scrollHeight,footerInset;
        String footerMessage="";
        List<net.minecraft.util.FormattedCharSequence> footerLines=List.of();
        final List<Badge> badges=new ArrayList<>();
        final List<ResourceIcon> resources=new ArrayList<>();
        final List<DiagramNode> diagram=new ArrayList<>();
        EditBox field,folder;
        Button helpControl;
        UUID renameTarget;
        String renameDraft;
        final List<AbstractWidget> widgets=new ArrayList<>();
        final List<Button> selectors=new ArrayList<>();
        final List<Label> labels=new ArrayList<>();
        final List<Integer> dividers=new ArrayList<>();
        DesktopTable<?> directoryTable;
        Object tableSelection;
        int tableY, tablePan;
        String tableSort="";
        boolean tableDescending;
        boolean contains(double px,double py){return px>=x && py>=y && px<x+width && py<y+height;}
    }
    private final java.util.EnumMap<App,Window> windows=new java.util.EnumMap<>(App.class);
    private final List<AbstractWidget> desktop=new ArrayList<>();
    private final java.util.EnumMap<App,AbstractWidget> taskButtons=new java.util.EnumMap<>(App.class);
    private List<AbstractWidget> building;
    private App focused;
    private DesktopPositions positions;
    private boolean workspaceDirty,resizing,pressed,workspaceRestoring;
    private int saveAfter;
    private double scrollDistance,resizeX,resizeY;
    private Track dragTrack;
    private long loginStarted;
    private boolean loginComplete;
    private String draftNameText;
    private final java.util.Set<Button> rows=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private final java.util.Set<Button> selectedRows=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private final java.util.Map<NumberKey,String> rawNumbers=new java.util.HashMap<>();
    private static final int LOGIN_MS=780;
    String personalAccent(){return positions.chrome.name();}
    boolean loginActive(){return loggingIn() || workspaceRestoring;}
    private boolean loggingIn(){return !loginComplete && clockMillis()-loginStarted<LOGIN_MS;}
    abstract long worldTime();
    private static long clockMillis(){return System.nanoTime()/1_000_000L;}
    private boolean animationsEnabled(){return minecraft.options.screenEffectScale().get()>0;}
    static double easeOut(double progress){return 1-Math.pow(1-progress,3); }

    StationScreenBase(StationView view) {
        super(Component.translatable("block.mainframe.terminal"));
        this.view = view;
        loadDraft();
    }
    UUID session() { return view.session(); }
    private static String tr(String key,Object... args) { return Component.translatable("mainframe.station."+key,args).getString(); }
    private void loadDraft() {
        draft = ProgramBook.decode(view.selectedProgram(),false).programs().stream().findFirst().orElse(null);
        draftRevision = view.revision();
    }
    void refresh(StationView incoming) {
        boolean resumeDashboard=false;
        if(awaitingBoard && incoming.notice().isEmpty() && incoming.dashboard()!=null && boardDraft!=null
                && incoming.dashboard().id().equals(boardDraft.id()) && incoming.dashboard().revision()>boardDraft.revision()){
            boardDraft=null;boardDraftBase=null;awaitingBoard=false;resumeDashboard=true;
        }else if(List.of("board_conflict","dashboard_limit","dashboard_size","invalid").contains(incoming.notice()))awaitingBoard=false;
        if(awaitingChart && incoming.plot()!=null && incoming.plot().chart()!=null && chartDraft!=null &&
                incoming.plot().chart().id().equals(chartDraft.id()) && incoming.plot().chart().revision()>chartDraft.revision()){
            chartDraft=null;sourceMode=null;awaitingChart=false;localError="";resumeDashboard=true;
        }else if(List.of("chart_conflict","chart_limit","invalid_chart").contains(incoming.notice()))awaitingChart=false;
        hardwareSampleAge=age;
        if(incoming.plot()==null || incoming.plot().chart()==null || !incoming.plot().chart().id().equals(inspectedChart) || incoming.plot().inspected()<0 || incoming.plot().inspected()>=incoming.plot().chart().series().size() || incoming.diskSize()==0){
            exactPoints=List.of();inspectedChart=null;
        }
        if(incoming.plot()!=null && incoming.plot().chart()!=null && incoming.plot().inspected()>=0){
            inspectedChart=incoming.plot().chart().id();exactSeries=incoming.plot().inspected();exactPoints=incoming.plot().details();detailLine=Math.min(detailLine,Math.max(0,exactPoints.size()-1));
        }
        if(!incoming.notice().equals(view.notice()))noticeApp=noticeOwner(incoming.notice());
        view=incoming;
        displayFeedback(incoming.notice());
        desktopFeedback(incoming);
        if(incoming.notice().equals("located_display"))return;
        if(resumeDashboard)request(Action.REFRESH);
        if(incoming.notice().equals("deleted")){
            dirty=false;confirmation=null;chosen=-1;inputLink=-1;
            remove(App.EDIT);
        }
        if(!dirty || incoming.notice().equals("enabled_edit")){
            loadDraft();dirty=false;rawNumbers.clear();draftNameText=null;
        }
        if(draft==null && windows.containsKey(App.EDIT))remove(App.EDIT);
        if(chosen>=0 && draft!=null && selected()==null){chosen=-1;inputLink=-1;}
        if(workspaceRestoring){
            workspaceRestoring=false;
            if(view.policies().isEmpty() && windows.containsKey(App.PORT))remove(App.PORT);
        }
        if(openingEditor){
            openingEditor=false;
            if(draft!=null && incoming.notice().isEmpty()){chosen=-1;inputLink=-1;confirmation=null;tab(App.EDIT);return;}
        }
        if(confirmation!=null && confirmation.action()==null && (draft==null || !confirmation.automation().equals(draft.id()) ||
                confirmation.removesNode() && (selected()==null || confirmation.nodeId()!=chosen)))confirmation=null;
        if(minecraft!=null)rebuildWidgets();
    }
    abstract void transmit(StationPacket.Edit edit);
    private net.sprocketgames.mainframe.runtime.ControlRoomLimits limits(){
        return view.controlRoomLimits()==null?net.sprocketgames.mainframe.runtime.ControlRoomLimits.DEFAULT:view.controlRoomLimits();
    }
    private void send(Action action, UUID target, int page, String label, byte[] data) {
        transmit(new StationPacket.Edit(view.session(),action == Action.SAVE_ENABLE || action == Action.SAVE || action == Action.DELETE ? draftRevision : view.revision(), action,
                target == null ? StationPacket.EMPTY : target,page,label,data,(visible(App.MONITOR) && boardDraft==null?1:0) | (visible(App.DISPLAYS)?64:0) | (visible(App.MONITOR) && boardDraft!=null?128:0) | (visible(App.ANALYTICS)?16|(chart()?(sourceMode==null?2:512):analyticPage.equals("logging") && selectedLog!=null && sourceMode==null?1024:0):0) | (visible(App.PROCESSES)?32:0) | (visible(App.HARDWARE)?4:0) | (visible(App.DEVICES) && detailTab.equals("readings")?8:0)));
    }
    private void request(Action action) {
        String query=action==Action.REFRESH && visible(App.PROCESSES)?processQuery().encode():"";
        byte[] data=new byte[0];
        if(action==Action.REFRESH && !awaitingBoard && visible(App.MONITOR) && boardDraft!=null && !hasDraftReadings()){
            var preview=BOARD_JSON.toJson(boardDraft).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            if(preview.length<=net.sprocketgames.mainframe.runtime.ControlRoomLimits.BOARD_BYTES)data=preview;
        }
        send(action,null,0,query,data);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() {
        leaveDisplay(()->leaveAutomation(()->leaveControlRoomApp(App.MONITOR,()->leaveControlRoomApp(App.ANALYTICS,this::closeDesktop))));
    }
    private void closeDesktop(){
        persistWorkspace();
        StationClient.closed(session()); request(Action.CLOSE); super.onClose();
    }
    @Override public void removed(){
        persistWorkspace();
        movingWindow=false;resizing=false;dragTrack=null;panning=false;draggedNode=-1;
        super.removed();
    }
    private void changedLayout(){workspaceDirty=true;saveAfter=age+8;}
    private void persistWorkspace(){
        if(view.localDisplay()!=null || view.localSensor()!=null){workspaceDirty=false;return;}
        if(positions==null || !workspaceDirty)return;
        for(var entry:windows.entrySet())storeWindow(entry.getKey(),entry.getValue());
        positions.set("order",order.stream().map(Enum::name).collect(java.util.stream.Collectors.joining(",")));
        if(!workspaceRestoring)positions.set("program",windows.containsKey(App.EDIT) && draft!=null?draft.id():null);
        positions.set("node",chosen);
        positions.set("panX",panX);positions.set("panY",panY);
        positions.set("zoom",(int)Math.round(zoom*100));
        positions.set("device",device);positions.set("deviceRole",deviceRole);
        positions.set("port",windows.containsKey(App.PORT)?portDevice:null);
        positions.flush(); workspaceDirty=false;
    }
    private void storeWindow(App item,Window win){
        String key=item.name()+".";
        positions.set(key+"x",win.x);positions.set(key+"y",win.y);
        positions.set(key+"w",win.normalW);positions.set(key+"h",win.normalH);
        positions.set(key+"boardZoom",Math.round(win.boardZoom*100));positions.set(key+"boardPanX",win.boardPanX);positions.set(key+"boardPanY",win.boardPanY);
        if(item==App.MONITOR || item==App.ANALYTICS)positions.set(key+"canvasShare",win.canvasShare);
        positions.set(key+"hidden",win.hidden?1:0);positions.set(key+"offset",win.offset);
    }
    private static int defaultCanvasShare(App item){return item==App.ANALYTICS?720:570;}
    private Window initialWindow(App item){
        int cascade=order.size()%5;
        String key=item.name()+".";
        var win=new Window();
        if(item==App.MONITOR || item==App.ANALYTICS)win.canvasShare=Math.clamp(positions.coordinate(key+"canvasShare",defaultCanvasShare(item)),0,1000);
        win.boardZoom=Math.clamp(positions.coordinate(key+"boardZoom",100),50,500)/100.0f;
        win.boardPanX=positions.coordinate(key+"boardPanX",0);win.boardPanY=positions.coordinate(key+"boardPanY",0);
        win.x=positions.coordinate(key+"x",Math.max(4,width/12)+cascade*15);
        win.y=positions.coordinate(key+"y",8+cascade*13);
        win.normalW=positions.coordinate(key+"w",0);win.normalH=positions.coordinate(key+"h",0);
        return win;
    }
    private void restoreWorkspace(){
        device=positions.id("device");deviceRole=positions.read("deviceRole");
        portDevice=positions.id("port");
        var program=positions.id("program");
        var savedOrder=List.of(positions.read("order").split(","));
        for(String key:savedOrder){
            App item;
            if(key.equals("DASHBOARD") && !savedOrder.contains("MONITOR"))item=App.MONITOR;
            else try{item=App.valueOf(key);}catch(IllegalArgumentException e){continue;}
            if(windows.containsKey(item)
                    || item==App.EDIT && program==null || item==App.PORT && portDevice==null)continue;
            var win=initialWindow(item);
            win.hidden=positions.coordinate(key+".hidden",0)==1;
            win.offset=Math.clamp(positions.coordinate(key+".offset",0),0,256);
            windows.put(item,win);order.add(item);
        }
        focusFront();
        chosen=positions.coordinate("node",-1);panX=Math.clamp(positions.coordinate("panX",0),-4096,4096);
        panY=Math.clamp(positions.coordinate("panY",0),-4096,4096);
        zoom=Math.clamp(positions.coordinate("zoom",100),45,180)/100.0;
        if(windows.containsKey(App.EDIT) || windows.containsKey(App.PORT)){
            workspaceRestoring=true;
            send(Action.RESTORE,program,0,portDevice==null?"":portDevice.toString(),new byte[0]);
        }
    }
    @Override public void tick() {
        ++age;
        if((savingPanel || locatingPanel) && clockMillis()>=panelRequestDeadline){
            savingPanel=false;locatingPanel=false;
            notifyDesktop(App.DISPLAYS,DesktopNotifications.Type.WARNING,tr("display_no_response"));
            rebuildWidgets();
        }
        if(displayPreviewRequest>=0 && age>=displayPreviewRequest && selectedPanel!=null && visible(App.DISPLAYS)){
            displayPreviewRequest=-1;sendDisplayPreview();return;
        }
        if(launcher && startMenu.advance(System.nanoTime()))rebuildWidgets();
        if(processQueryChanged && visible(App.PROCESSES)){
            processQueryChanged=false;
            request(Action.REFRESH);
        }
        if(age==filterAt){
            filterAt=-1;
            if(visible(App.ANALYTICS)){
                if(analyticPage.equals("storage") || sourceMode!=null && sourceMode!=SourceMode.LOG){storagePaged=false;send(Action.ARCHIVE_FIRST,null,0,archiveSearch,new byte[0]);}
                else send(Action.LOG_LIST,null,0,analyticsSearch,new byte[0]);
            }
            rebuildWidgets();
        }
        if(age-hardwareSampleAge==101 && visible(App.HARDWARE))rebuildWidgets();
        if(statusChanged){
            statusChanged=false;
            if(focused!=null && !statusText(focused).equals(windows.get(focused).footerMessage))rebuildWidgets();
        }
        if(searchBox!=null){
            if(search.advance())rebuildWidgets();
        }else if(visibleCatalog!=null && visibleCatalog.advance()!=null){
            visibleCatalog=null;
        }
        if(workspaceRestoring && age%40==0){
            if(age>=200){onClose();return;}
            send(Action.RESTORE,positions.id("program"),0,portDevice==null?"":portDevice.toString(),new byte[0]);
            return;
        }
        if(workspaceDirty && age>=saveAfter && !movingWindow && !resizing && dragTrack==null)persistWorkspace();
        if(focused!=App.DEVICES && directoryRequested){send(Action.DIRECTORY,null,-1,"",new byte[0]);directoryRequested=false;}
        else if(focused==App.DEVICES && !deviceDetail && (!directoryRequested || directoryPending && age>=queryAt)){requestDirectory(0);}
        else if(age%20==0 && focused==App.DEVICES && deviceDetail){inspectDevice();}
        else if(age%10==0 && focused==App.DEVICES && view.directoryPending()){request(Action.REFRESH);}
        else if(age%20==0 && visible(App.MONITOR))request(Action.REFRESH);
        else if (age % 40 == 0 && (visible(App.DEVICES) || visible(App.HARDWARE) || visible(App.PROCESSES) || visible(App.ANALYTICS) || visible(App.DISPLAYS)
                || visible(App.EDIT) && !dirty && draft!=null && draft.enabled())) request(Action.REFRESH);
        else if (age % 100 == 0) request(Action.REFRESH);
    }
    private Button tint(Button button,ActionTone tone){
        if(button!=null && tone!=null)actionTones.put(button,tone);
        return button;
    }
    private Button rightAction(ActionTone tone,int y,String label,Runnable click){
        int width=font.width(label)+16;
        return button(tone,w-7-width,y,width,label,click);
    }
    private Button button(ActionTone tone,int x,int y,int width,String text,Runnable click){
        return tint(button(x,y,width,text,click),tone);
    }
    private Button button(int x,int y,int width,String text,Runnable click) {
        if (width < 8) return null;
        var widget=Button.builder(Component.literal(text),b -> click.run())
                .bounds(left+x,top+y,width,16).build();
        building.add(widget);
        return widget;
    }
    private <T> Button dropdown(int x,int y,int width,String control,List<T> options,T selected,String fallback,
                              Function<T,String> label,Consumer<T> select) {
        return dropdown(x,y,width,control,options,selected,label,select,selected==null?fallback:label.apply(selected));
    }
    private <T> Button dropdown(int x,int y,int width,String control,List<T> options,T selected,
                              Function<T,String> label,Consumer<T> select,String title) {
        return dropdown(x,y,width,control,options,selected,label,select,title,null);
    }
    private <T> Button dropdown(int x,int y,int width,String control,List<T> options,T selected,
                              Function<T,String> label,Consumer<T> select,String title,Function<T,DesktopResource> resource){
        var key=new DropdownKey(app,control);
        var anchor=button(x,y,width,title,()->{
            openDropdown=key;
            dropdownFirst=selected==null?0:Math.max(0,options.indexOf(selected));
            rebuildWidgets();
        });
        if(anchor==null)return null;
        if(resource!=null && selected!=null)identify(anchor,resource.apply(selected));
        windows.get(app).selectors.add(anchor);
        anchor.active=!options.isEmpty();
        if(anchor.active && key.equals(openDropdown) && app==focused && !launcher){
            var menu=new StationDropdown<>(options,selected,label,dropdownFirst,resource);
            int originalY=anchor.getY();
            if(app==App.EDIT && anchor.getX()>=left+sidebarLeft() && y>=45 && !control.equals("priority")) anchor.setY(originalY-sidebarOffset);
            int above=anchor.getY();
            if(searchBox!=null)above-=18;
            menu.layout(anchor,above,this.width,height-BAR,font,searchBox!=null,option->{
                openDropdown=null;
                select.accept(option);
                rebuildWidgets();
            });
            anchor.setY(originalY);
            dropdownMenu=menu;
        }
        return anchor;
    }
    protected boolean closeDropdown() {
        if(openDropdown==null)return false;
        openDropdown=null;
        rebuildWidgets();
        return true;
    }
    private String label(App item){return tr(item.name().toLowerCase(java.util.Locale.ROOT));}
    protected boolean blocksTyping(){return loginActive() || confirmation!=null || dropdownMenu!=null && searchBox==null || launcher;}
    protected boolean desktopKey(int key,boolean shift){
        if(loggingIn() || workspaceRestoring)return key!=256;
        if(colourPicker!=null){if(key==256){colourPicker.cancel.run();return true;}return false;}
        if(confirmation!=null && key==256){cancelRemoval();return true;}
        if(dropdownMenu!=null){
            if(key==256)return closeDropdown();
            if(key==258)key=shift?265:264;
            if(searchBox!=null && (key==32 || key==268 || key==269 || key==263 || key==262))return false;
            if(key==264 || key==265 || key==268 || key==269 || key==267 || key==266 || key==257 || key==32){
                dropdownMenu.key(key); dropdownFirst=dropdownMenu==null?0:dropdownMenu.first();return true;
            }
        }
        if(key==256 && launcher){
            if(startMenu.folder()!=null)openFolder(null);
            else{showLauncher(false);rebuildWidgets();}
            return true;
        }
        return false;
    }
    private boolean visible(App item){return windows.containsKey(item) && !windows.get(item).hidden;}
    private void focusFront(){
        focused=null;
        for(var item:order)if(visible(item))focused=item;
    }
    private void remove(App item){
        var old=windows.remove(item);
        if(old==null)return;
        if(positions!=null)storeWindow(item,old);
        order.remove(item);focusFront();changedLayout();
    }
    private record Bounds(int x,int y,int w,int h){
        static Bounds of(Window win){return new Bounds(win.x,win.y,win.width,win.height);}
        Bounds inset(){int dx=Math.max(2,w/40),dy=Math.max(2,h/40);return new Bounds(x+dx,y+dy,w-2*dx,h-2*dy);}
        boolean contains(double px,double py){return px>=x && px<x+w && py>=y && py<y+h;}
    }
    private record Transition(Bounds from,Bounds to,long start,int duration,boolean leaving){
        double progress(long now){return Math.clamp((now-start)/(duration*1000000.0),0,1);}
        Bounds at(long now){
            double t=easeOut(progress(now));
            return new Bounds(blend(from.x,to.x,t),blend(from.y,to.y,t),blend(from.w,to.w,t),blend(from.h,to.h,t));
        }
        static int blend(int a,int b,double t){return a+(int)Math.round((b-a)*t);}
    }
    private final java.util.EnumMap<App,Transition> transitions=new java.util.EnumMap<>(App.class);
    private Bounds taskAnchor(App item){
        var button=taskButtons.get(item);return button==null?new Bounds(46,height-BAR+3,24,15):
                new Bounds(button.getX(),button.getY(),button.getWidth(),button.getHeight());
    }
    private void animate(App item,Bounds from,Bounds to,int duration,boolean leaving){
        if(!animationsEnabled())return;
        long now=System.nanoTime();var prior=transitions.get(item);
        if(prior!=null && prior.progress(now)<1)from=prior.at(now);
        transitions.put(item,new Transition(from,to,now,duration,leaving));
    }
    private void maximise(App item){
        var win=windows.get(item);var from=Bounds.of(win);
        if(win.maximized){
            win.x=win.savedX;win.y=win.savedY;win.normalW=win.savedW;win.normalH=win.savedH;
        }else{
            win.savedX=win.x;win.savedY=win.y;win.savedW=win.normalW;win.savedH=win.normalH;
        }
        win.maximized=!win.maximized;changedLayout();rebuildWidgets();animate(item,from,Bounds.of(win),150,false);
    }
    private long menuStarted;
    private double menuFrom;
    private final DesktopStartMenu startMenu=new DesktopStartMenu();
    private void openFolder(DesktopStartMenu.Folder folder){
        if(startMenu.folder()==folder)return;
        startMenu.select(folder,System.nanoTime());rebuildWidgets();
    }
    @Override public void mouseMoved(double x,double y){
        super.mouseMoved(x,y);
        if(launcher){
            long now=System.nanoTime();
            startMenu.hover(x,y,now,menuFraction(now));
        }
    }
    private double menuFraction(long now){
        double target=launcher?1:0;
        double time=Math.clamp((now-menuStarted)/(launcher?150_000_000.0:120_000_000.0),0,1);
        return target+(menuFrom-target)*Math.pow(1-time,3);
    }
    private void showLauncher(boolean open){
        if(open==launcher)return;
        long now=System.nanoTime();menuFrom=menuFraction(now);menuStarted=now;launcher=open;
        if(open)startMenu.reset();
    }
    private void tab(App next){
        var win=windows.get(next);
        boolean opening=win==null,restoring=win!=null && win.hidden;
        if(win==null){
            win=initialWindow(next);
            windows.put(next,win);
        }
        win.hidden=false;revealTask=next;
        order.remove(next);order.add(next);focused=next;
        showLauncher(false);changedLayout();rebuildWidgets();
        if(opening || restoring){var end=Bounds.of(win);animate(next,restoring?taskAnchor(next):end.inset(),end,restoring?200:150,false);}
        if(next==App.PROCESSES || next==App.HARDWARE || next==App.MONITOR || next==App.DISPLAYS || next==App.ANALYTICS)request(Action.REFRESH);
    }
    private void minimize(App item){
        animate(item,Bounds.of(windows.get(item)),taskAnchor(item),200,true);
        windows.get(item).hidden=true;openDropdown=null;revealTask=item;focusFront();changedLayout();rebuildWidgets();if(item==App.PROCESSES || item==App.MONITOR || item==App.ANALYTICS || item==App.DISPLAYS)request(Action.REFRESH);
    }
    private void closeWindow(App item){
        if(item==App.DISPLAYS){leaveDisplay(()->{
            selectedPanel=null;closeApp(item);
        });return;}
        if(item==App.EDIT){
            leaveAutomation(()->{chosen=-1;inputLink=-1;loadDraft();closeApp(item);});
            return;
        }
        if(item==App.MONITOR || item==App.ANALYTICS){leaveControlRoomApp(item,()->closeApp(item));return;}
        closeApp(item);
    }
    private void leaveAutomation(Runnable leave){
        if(!dirty || draft==null){leave.run();return;}
        confirm(ActionTone.DELETE,"discard_yes",tr("discard"),draft.name(),()->{
            dirty=false;rawNumbers.clear();draftNameText=null;leave.run();
        });
    }
    private void leaveControlRoomApp(App item,Runnable leave){
        boolean monitor=item==App.MONITOR;
        Runnable clear=()->{
            if(monitor){
                boardDraft=null;boardDraftBase=null;awaitingBoard=false;resetBoardEditor();
            }else{
                chartDraft=null;awaitingChart=false;sourceMode=null;addingToInspector=false;
                axisInvalid=false;rangeEditor=false;periodStats=false;localError="";
            }
            leave.run();
        };
        var savedChart=view.plot()==null?null:view.plot().chart();
        boolean changed=monitor?boardDraft!=null && (!boardDraft.equals(boardDraftBase) || !invalidBoardFields.isEmpty()):
                chartDraft!=null && (!chartDraft.equals(savedChart) || axisInvalid);
        if(!changed){clear.run();return;}
        String name=monitor?boardDraft.name():chartDraft.name();
        confirm(ActionTone.DELETE,"discard_yes",tr("discard"),name.isBlank()?label(item):name,clear);
    }
    private void closeApp(App item){
        var from=Bounds.of(windows.get(item));animate(item,from,from.inset(),100,true);
        remove(item);rebuildWidgets();if(item==App.PROCESSES || item==App.MONITOR || item==App.ANALYTICS || item==App.DISPLAYS)request(Action.REFRESH);
    }
    private void context(App item){
        var win=windows.get(item);
        app=item;left=win.x;top=win.y;w=win.width;h=win.height-win.footerInset;
        field=win.field;folder=win.folder;
    }
    @Override public void setFocused(GuiEventListener next){
        // A button can close its own window during Minecraft's mouse dispatch.
        super.setFocused(next==null || children().contains(next)?next:null);
    }
    @Override protected void rebuildWidgets(){
        var win=windows.get(focused);
        var current=getFocused();
        boolean editingColour=colourPicker!=null && current!=null && current==colourPicker.input;
        boolean wasSearching=current!=null && current==searchBox;
        boolean editing=win!=null && current!=null && (current==win.field || current==win.folder);
        boolean editingFolder=editing && current==win.folder;
        var numberKey=numberBoxes.entrySet().stream().filter(entry->entry.getValue()==current)
                .map(java.util.Map.Entry::getKey).findFirst().orElse(null);
        var previous=editing || editingColour || numberKey!=null?(EditBox)current:null;
        int cursor=previous==null?0:previous.getCursorPosition();
        int anchor=previous instanceof DesktopField box?box.anchor:cursor;
        int priorInset=win==null?0:win.footerInset;
        super.rebuildWidgets();
        if(previous!=null && win==windows.get(focused) && win!=null && !launcher && !win.hidden && (dropdownMenu==null || searchBox!=null)){
            var box=editingColour && colourPicker!=null?colourPicker.input:numberKey==null?(editingFolder?win.folder:win.field):numberBoxes.get(numberKey);
            if(focused==App.MONITOR && numberKey!=null && box!=null && win.footerInset>priorInset && !children().contains(box)){
                int overflow=box.getY()+box.getHeight()-(win.y+win.listTop+win.scrollHeight);
                if(overflow>0 && win.offset<win.listMax){
                    win.offset=Math.min(win.listMax,win.offset+overflow+2);
                    super.rebuildWidgets();
                    box=numberBoxes.get(numberKey);
                }
            }
            if(box!=null && children().contains(box)){
                if(numberKey!=null && !wasSearching && !box.getValue().equals(previous.getValue()))box.setValue(previous.getValue());
                setFocused(box);
                box.moveCursorTo(Math.min(cursor,box.getValue().length()),false);
                box.setHighlightPos(Math.min(anchor,box.getValue().length()));
            }
        }
    }
    @Override protected void init(){
        measuredDraft=null;
        if(positions==null){
            positions=new DesktopPositions(minecraft.gameDirectory.toPath(),minecraft.player==null?minecraft.getUser().getProfileId():minecraft.player.getUUID(),view.worldId(),view.computerId());
            loginStarted=clockMillis();
            processMask=positions.coordinate("processColumns",7)&63;
            if(view.localSensor()!=null){
                device=view.localSensor();deviceRole="sensor";deviceDetail=true;detailTab="settings";
                windows.put(App.DEVICES,initialWindow(App.DEVICES));order.add(App.DEVICES);focused=App.DEVICES;
            }else if(view.localDisplay()==null)restoreWorkspace();
            else{selectedPanel=view.localDisplay();var win=initialWindow(App.DISPLAYS);windows.put(App.DISPLAYS,win);order.add(App.DISPLAYS);focused=App.DISPLAYS;}

        }
        checks.clear();actionTones.clear();buttonIcons.clear();swatches.clear();rows.clear();selectedRows.clear();resourceControls.clear();dialogButtons.clear();
        desktop.clear();
        taskButtons.clear();
        dropdownMenu=null;searchBox=null;visibleCatalog=null;
        numberBoxes.clear();
        invalidFields.clear();
        for(var item:order){
            var win=windows.get(item);
            int preferredWidth=switch(item){
                case SETTINGS -> settingsWidth(); case HARDWARE -> 470; case PROCESSES -> 462; case DISPLAYS -> 458; case MONITOR -> 465;
                case PORT -> 300; case ANALYTICS -> 472; case PROGRAMS -> 325; case DEVICES -> view.localSensor()!=null?255:390;case HELP -> 390; case EDIT -> 460;
            };
            int preferredHeight=switch(item){
                case SETTINGS -> settingsHeight(win.normalW>0?win.normalW:preferredWidth); case HARDWARE -> 288; case PROCESSES -> 242;
                case MONITOR -> 285; case DISPLAYS -> 286;
                case PROGRAMS -> 202;
                case DEVICES -> view.localSensor()!=null?160:232;case HELP -> 232;
                case PORT -> 225; case ANALYTICS -> 278; case EDIT -> 264;
            };
            win.preferredW=preferredWidth;win.preferredH=preferredHeight;
            win.width=win.maximized?width-4:Math.min(width-4,Math.max(minWidth(item),win.normalW>0?win.normalW:preferredWidth));
            win.footerMessage=statusText(item);
            int statusWidth=item==App.EDIT?editorSidebarLeft(win.width)-13:win.width-24;
            win.footerLines=win.footerMessage.isEmpty()?List.of():font.split(Component.literal(win.footerMessage),Math.max(1,statusWidth));
            // The editor and paged lists already leave a one-line status gutter.
            int gutter=switch(item){case EDIT,PROGRAMS,ANALYTICS->16;default->0;};
            int footerHeight=win.footerLines.isEmpty()?0:win.footerLines.size()*(font.lineHeight+2)+6;
            win.footerInset=Math.max(0,footerHeight-gutter);
            win.height=win.maximized?height-BAR-3:Math.min(height-BAR-3,Math.max(minHeight(item)+win.footerInset,win.normalH>0?win.normalH:preferredHeight+win.footerInset));
            win.listMax=0;
            win.x=Math.clamp(win.x,2,Math.max(2,width-win.width-2));
            win.y=Math.clamp(win.y,1,Math.max(1,height-BAR-win.height));
            if(win.hidden)continue;
            String priorText=win.field==null?null:win.field.getValue();
            boolean editing=win.field!=null && win.field.isFocused();
            boolean editingFolder=win.folder!=null && win.folder.isFocused();
            win.widgets.clear();win.selectors.clear();win.labels.clear();win.dividers.clear();win.directoryTable=null;win.tableSelection=null;win.badges.clear();win.resources.clear();win.diagram.clear();win.pixelScroll=false;building=win.widgets;context(item);
            field=null;folder=null;
            String articleId=contextHelpArticle(item);
            win.helpControl=articleId!=null && net.minecraft.locale.Language.getInstance().has("mainframe.help."+articleId)
                    ?button(w-69,4,14,"?",()->showArticle(articleId)):null;
            if(win.helpControl!=null){
                win.helpControl.setHeight(12);
                win.helpControl.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("mainframe.help.node_link")));
            }
            button(w-52,4,14,win.maximized?"❐":"□",()->maximise(item)).setHeight(12);
            button(w-35,4,14,"−",()->minimize(item)).setHeight(12);
            button(w-18,4,14,"×",()->closeWindow(item)).setHeight(12);
            buildContents();
            if(field!=null && priorText!=null && item==App.PROGRAMS)
                field.setValue(priorText);
            win.field=field;win.folder=folder;
            if(item==App.DEVICES && field==null){win.renameTarget=null;win.renameDraft=null;}
            if(item==focused && !launcher && dropdownMenu==null && confirmation==null && colourPicker==null){
                win.widgets.forEach(this::addWidget);
                if(editing && field!=null)setFocused(field);
                if(editingFolder && folder!=null)setFocused(folder);
            }
        }
        building=desktop;left=0;top=0;
        var start=button(2,height-BAR+3,43,tr("start"),()->{showLauncher(!launcher);rebuildWidgets();});
        buildTaskbar();
        if(launcher){
            App restricted=view.localSensor()!=null?App.DEVICES:view.localDisplay()!=null?App.DISPLAYS:null;
            startMenu.layout(start.getX(),width,height-BAR,font,restricted,this::label,desktop::add,this::openFolder,this::tab);
        }
        if(colourPicker!=null){
            var winPicker=windows.get(focused);
            colourPicker.layout(font,Math.clamp(winPicker.x+(winPicker.width-DesktopColourPicker.WIDTH)/2,0,Math.max(0,width-DesktopColourPicker.WIDTH)),
                    Math.clamp(winPicker.y+(winPicker.height-DesktopColourPicker.HEIGHT)/2,0,Math.max(0,height-BAR-DesktopColourPicker.HEIGHT)));
            colourPicker.controls.forEach(this::addWidget);
        }else if(confirmation!=null){
            buildRemovalDialog();
        }else if(dropdownMenu!=null){
            if(searchBox!=null){addWidget(searchBox);setFocused(searchBox);}
            dropdownMenu.rows().forEach(this::addWidget);
        }else {
            openDropdown=null;search.close();
            desktop.forEach(this::addWidget);
        }
        if(focused!=null)context(focused);
        else {app=null;field=null;folder=null;}
    }
    private int taskFirst,taskLast,lastDesktopWidth;
    private App revealTask;
    private Track taskTrack;
    private boolean draggingTasks;
    private int firstTaskOnDrag;
    private double taskDragDistance;
    private int taskWidth(App item){return Math.max(42,font.width(label(item))+14);}
    private void scrollTasks(int delta){
        int next=Math.clamp(taskFirst+delta,0,Math.max(0,windows.size()-1));
        if(next!=taskFirst){taskFirst=next;rebuildWidgets();}
    }
    private void buildTaskbar(){
        if(width!=lastDesktopWidth){revealTask=focused;lastDesktopWidth=width;}
        var tasks=java.util.Arrays.stream(App.values()).filter(windows::containsKey).toList();
        int y=height-BAR+3,x=48,end=width-TRAY-3;
        int total=tasks.stream().mapToInt(item->taskWidth(item)+2).sum();
        boolean overflow=total>end-x;
        if(overflow){x+=16;end-=16;}
        int trackX=x,trackWidth=end-x;
        int lastStart=tasks.size(),remaining=end-x;
        while(lastStart>0 && taskWidth(tasks.get(lastStart-1))+2<=remaining){
            remaining-=taskWidth(tasks.get(--lastStart))+2;
        }
        taskFirst=overflow?Math.clamp(taskFirst,0,Math.min(lastStart,Math.max(0,tasks.size()-1))):0;
        if(overflow && revealTask!=null){
            int index=tasks.indexOf(revealTask);
            if(index>=0){
                taskFirst=Math.min(index,taskFirst);
                int used=0;
                for(int i=taskFirst;i<=index;i++)used+=taskWidth(tasks.get(i))+2;
                while(used>end-x && taskFirst<index)used-=taskWidth(tasks.get(taskFirst++))+2;
            }
        }
        revealTask=null;
        if(overflow)button(48,y,14,"‹",()->scrollTasks(-1)).active=taskFirst>0;
        taskLast=taskFirst;
        while(taskLast<tasks.size()){
            App item=tasks.get(taskLast);
            int tw=taskWidth(item);
            if(x+tw>end)break;
            var tab=button(x,y,tw,label(item),()->tab(item));
            if(overflow)tab.setHeight(14);
            taskButtons.put(item,tab);
            x+=tw+2;taskLast++;
        }
        taskTrack=null;
        if(overflow){
            button(width-TRAY-17,y,14,"›",()->scrollTasks(1)).active=taskLast<tasks.size();
            taskTrack=new Track(trackX,height-5,trackWidth,tasks.size()-lastStart,lastStart,taskFirst,true);
        }
    }
    private enum HardwarePage {
        CPU(DesktopReference.CPU_HARDWARE,"processor","parallel_unit"), RAM("input.cpu_free_rules","ram","dense_ram"),
        POWER("input.cpu_supply","power_controller","advanced_power_controller","power_input","hardware_connector","backup_battery","advanced_backup_battery"),
        STORAGE("app.analytics","drive_controller","drive_platter"),
        GRAPHICS("hardware.graphics","graphics_controller","graphics_capacity"),
        NETWORKING("input.cpu_free_addresses","network_controller"),
        COMMUNICATIONS("tablet","communications_array","antenna_element","quantum_antenna"),
        COOLING("input.cpu_temperature","cooling_fin","coolant_pipe");
        final String key,article;
        final List<String> parts;
        HardwarePage(String article,String... parts){
            this.key=name().toLowerCase(java.util.Locale.ROOT);this.article=article;this.parts=List.of(parts);
        }
        String title(){return hw(key);}
    }
    private static String hw(String key,Object... args){return Component.translatable("mainframe.hardware.ui."+key,args).getString();}
    private HardwarePage hardwarePage=HardwarePage.CPU;
    private int hardwareFirst,hardwareSampleAge;
    private record Gauge(long value,long capacity,int color){}
    private record Meter(int x,int y,int width,Gauge gauge){}
    private record Figure(int x,int y,String text,float scale,int color){}
    private record HardwareRow(String summary,Gauge gauge,boolean missing,String heatIcon){}
    private final List<Integer> hardwareDividers=new ArrayList<>();
    private final List<Meter> hardwareMeters=new ArrayList<>();
    private final List<Figure> hardwareFigures=new ArrayList<>();
    private final java.util.Map<Button,HardwareRow> hardwareRows=new java.util.IdentityHashMap<>();
    private static final int SIDEBAR_LEFT=6, SIDEBAR_TOP=23, SIDEBAR_BOTTOM=10;
    private static final int SIDEBAR_INSET=4, SIDEBAR_ROW_GAP=2, SIDEBAR_ROW_MIN=24;
    private static final int SIDEBAR_FILL=0xff26363a, SIDEBAR_EDGE=0xff526568;
    private record HardwareSidebar(int right,int bottom,int rows){
        int contentTop(){return SIDEBAR_TOP+SIDEBAR_INSET;}
        int contentHeight(){return bottom-SIDEBAR_INSET-contentTop();}
        int rowTop(int index){return contentTop()+index*(contentHeight()+SIDEBAR_ROW_GAP)/rows;}
        int rowHeight(int index){return rowTop(index+1)-rowTop(index)-SIDEBAR_ROW_GAP;}
        int trackX(){return right-SIDEBAR_INSET-7;}
        int rowRight(){return scrolls()?trackX()-3:right-SIDEBAR_INSET;}
        int detailsX(){return right+12;}
        boolean scrolls(){return rows<HardwarePage.values().length;}
    }
    private static HardwareSidebar hardwareSidebar(int width,int height){
        if(width<282)return null;
        int right=Math.clamp(width/3,105,152)-2;
        int bottom=height-SIDEBAR_BOTTOM;
        int contentHeight=bottom-SIDEBAR_TOP-2*SIDEBAR_INSET;
        int rows=Math.clamp((contentHeight+SIDEBAR_ROW_GAP)/(SIDEBAR_ROW_MIN+SIDEBAR_ROW_GAP),1,HardwarePage.values().length);
        return new HardwareSidebar(right,bottom,rows);
    }
    private Track hardwareTrack(){
        if(app!=App.HARDWARE)return null;
        var sidebar=hardwareSidebar(w,h);
        return sidebar==null || !sidebar.scrolls()?null:new Track(left+sidebar.trackX(),top+sidebar.contentTop(),sidebar.contentHeight(),
                sidebar.rows,HardwarePage.values().length-sidebar.rows,hardwareFirst,false,null,true);
    }
    private void chooseHardware(HardwarePage page){
        hardwarePage=page;windows.get(App.HARDWARE).offset=0;rebuildWidgets();
    }
    private String hardwareSummary(HardwarePage page,HardwareDetails d){
        if(d==null)return tr("unavailable");
        return switch(page){
            case CPU -> hw("work_short",number(view.work()),number(view.capacity()));
            case RAM -> d.banks()==0?hw("missing"):hw("slots_short",memory(d.usedMemoryMb()),memory(view.memoryMb()));
            case POWER -> hw("rate",number(d.supplied()));
            case STORAGE -> d.drives()==0?hw("missing"):view.diskSize()==0?tr("unavailable"):hw("readings_short",memory(view.stored()),memory(view.diskSize()));
            case GRAPHICS -> !d.displays().ready()?tr("unavailable"):hw("display_row",number(d.displays().assigned()),number(d.displayCapacity()));
            case NETWORKING -> d.networkControllers()==0?hw("missing"):hw("address_row",number(d.addresses()),number(d.effectiveAddresses()));
            case COMMUNICATIONS -> d.arrays()==0?hw("missing"):hw("range",number(d.range()));
            case COOLING -> d.fins()+d.coolantPorts()==0?hw("passive"):hw("temperature",number(Math.round(view.temperature())));
        };
    }
    private int hwText(int x,int y,String text,int color){
        var win=windows.get(app);
        for(var line:font.getSplitter().splitLines(text,Math.max(32,w-x-18),net.minecraft.network.chat.Style.EMPTY)){
            win.labels.add(new Label(x,y,line.getString(),color));y+=font.lineHeight+2;
        }
        return y+3;
    }
    private static String number(long value){return String.format(java.util.Locale.ROOT,"%,d",value);}
    private static String ratio(Gauge g){return hw("ratio",number(g.value),number(g.capacity));}
    private Gauge usage(long value,long capacity,boolean fault){
        int color=fault?RED:capacity>0 && value*5>=capacity*4?AMBER:positions.chrome.accent;
        return capacity>0?new Gauge(value,capacity,color):null;
    }
    private Gauge usage(HardwarePage page,HardwareDetails d){
        return switch(page){
            case CPU -> usage(view.work(),view.capacity(),view.waitingForWork()>0);
            case RAM -> usage(d.usedMemoryMb(),view.memoryMb(),d.ramPaused()>0);
            case POWER -> usage(d.supplied(),d.delivery(),false);
            case STORAGE -> usage(view.stored(),view.diskSize(),false);
            case GRAPHICS -> d.displays().ready()?usage(d.displays().assigned(),d.displayCapacity(),d.displays().waiting()>0):null;
            case NETWORKING -> usage(d.addresses(),d.effectiveAddresses(),view.waiting()>0);
            default -> null;
        };
    }
    private int figure(int x,int y,String value,int width,float scale,int color){
        if(font.width(value)*scale>width)scale=1;
        if(font.width(value)>width)return hwText(x,y,value,color);
        int height=(int)Math.ceil(font.lineHeight*scale);
        if(y>=bodyStart && y+height<=h-9)hardwareFigures.add(new Figure(x,y,value,scale,color));
        return y+height;
    }
    private int gauge(int x,int y,String caption,String value,Gauge gauge){
        return gauge(x,y,caption,value,gauge,DesktopPalette.TEXT);
    }
    private int gauge(int x,int y,String caption,String value,Gauge gauge,int valueColor){
        int width=w-x-18;
        float scale=1.5f;
        int valueWidth=(int)Math.ceil(font.width(value)*scale);
        if(font.width(caption)+valueWidth+8<=width){
            windows.get(app).labels.add(new Label(x,y+3,caption,DesktopPalette.MUTED));
            y=figure(x+width-valueWidth,y,value,valueWidth,scale,valueColor);
        }else{
            y=hwText(x,y,caption,DesktopPalette.MUTED);
            y=figure(x,y,value,width,scale,valueColor);
        }
        if(y+2>=bodyStart && y+7<=h-9)hardwareMeters.add(new Meter(x,y+2,width,gauge));
        return y+13;
    }
    private int stats(int x,int y,String... pairs){
        int width=w-x-18,half=(width-10)/2;
        for(int i=0;i<pairs.length;){
            int columns=2;
            if(i+3>=pairs.length || font.width(pairs[i])>half || font.width(pairs[i+2])>half
                    || font.width(pairs[i+1])>half || font.width(pairs[i+3])>half)columns=1;
            int bottom=y;
            for(int j=0;j<columns;j++,i+=2){
                int at=x+j*(half+10);
                windows.get(app).labels.add(new Label(at,y,pairs[i],DesktopPalette.MUTED));
                bottom=Math.max(bottom,figure(at,y+11,pairs[i+1],columns==2?half:width,1.5f,DesktopPalette.TEXT));
            }
            y=bottom+6;
        }
        return y;
    }
    private int hardwareSection(int y){
        y+=3;
        if(y>=bodyStart && y<h-9)hardwareDividers.add(y);
        return y+7;
    }
    private int heatGauge(int x,int y){
        double heat=view.temperature();
        thermalBadge(x,y,heat);y+=14;
        if(heat<0)return y;
        int limit=net.sprocketgames.mainframe.hardware.power.PowerSystem.THROTTLE_START;
        int color=heat>limit?RED:heat>=limit*9/10?AMBER:positions.chrome.accent;
        if(y>=bodyStart && y+5<=h-9)hardwareMeters.add(new Meter(x,y,w-x-18,new Gauge(Math.round(heat),limit,color)));
        return hwText(x,y+8,hw("heat_limit",limit),DesktopPalette.MUTED);
    }
    private static final int PROCESS_X=7,PROCESS_Y=79;
    private final java.util.Map<String,Integer> processPages=new java.util.LinkedHashMap<>();
    private ProcessReport.Filter processFilter=ProcessReport.Filter.ALL;
    private String processSort="name";
    private boolean processDescending,processSorted;
    private int processMask=7,processPan,processMenuX;
    private final DropdownKey processMenu=new DropdownKey(App.PROCESSES,"columns");
    private record ProcessTarget(StationView.ProcessRow row,int page){}
    private DesktopTable<ProcessTarget> processTable;
    private StationView.ProcessRow lastProcessClick;
    private long processClickAt;
    private record SummaryMeter(String label,String value,int amount,int cap){}
    private List<SummaryMeter> processMeters=List.of();
    private static final int[] PROCESS_WIDTHS={99,88,49,40,60,60,59,65};
    private String processTitle(String key){return tr("process."+key.toLowerCase(java.util.Locale.ROOT));}
    private boolean processQueryChanged;
    private ProcessReport.Query processQuery(){
        return new ProcessReport.Query(processSort,processDescending,processFilter,(processMask&8)!=0,processPages);
    }
    private void queryProcesses(){
        processQueryChanged=true;
        rebuildWidgets();
    }
    private boolean processColumn(int i){return i<2 || (processMask & (1<<(i-2)))!=0;}
    private String processName(StationView.ProcessRow r){
        String service=tr("service."+r.service().toLowerCase(java.util.Locale.ROOT));
        if(!r.detail())return service;
        if(r.source()!=null)return seriesName(r.source(),r.job());
        if(r.service().equals("DISPLAYS") && r.target()==null){
            String terminal=Component.translatable("block.mainframe.terminal").getString();
            return r.job().isEmpty()?terminal:tr("process.device_at",terminal,r.job());
        }
        if(r.service().equals("DISPLAYS") && r.job().isBlank())
            return tr("process.device_at",Component.translatable("block.mainframe.display_panel"),
                    net.minecraft.core.BlockPos.of(r.target().getLeastSignificantBits()).toShortString());
        return r.job().isEmpty()?service:r.job();
    }
    private String processStatus(String state){
        return switch(state){case "IDLE","RUNNING","DISABLED"->processTitle(state);default->processTitle("waiting");};
    }
    private static final java.text.DecimalFormat PROCESS_RATE=new java.text.DecimalFormat("#,##0.#",java.text.DecimalFormatSymbols.getInstance(java.util.Locale.ROOT));
    private static final java.text.DecimalFormat PROCESS_POWER=new java.text.DecimalFormat("#,##0.##",java.text.DecimalFormatSymbols.getInstance(java.util.Locale.ROOT));
    private static String processRate(double value){
        if(value>0 && value<0.1)return "<0.1";
        return PROCESS_RATE.format(value);
    }
    private String processValue(String key,StationView.ProcessRow r){
        return switch(key){
            case "name"->r.expandable()?tr("process.group_count",processName(r),number(r.entries())):processName(r);
            case "status"->processStatus(r.state());
            case "cpu"->r.units()<0 || view.capacity()==0?"·":processRate(r.units()*100/view.capacity())+"%";
            case "power"->r.fe()<0?"·":PROCESS_POWER.format(r.fe());
            case "ram"->memory(r.ramMb());
            case "storage"->r.readings()<0?"·":memory(r.readings());
            case "graphics"->r.displays()<0?"·":number(r.displays());
            default->r.deviceRefs()<0?"·":number(r.deviceRefs());
        };
    }
    private DesktopTable.Row<ProcessTarget> processLine(StationView.ProcessRow r,List<DesktopTable.Column> cols,int page){
        var values=new ArrayList<String>();
        for(var col:cols)values.add(page==0?processValue(col.key(),r):values.isEmpty()?tr(page<0?"previous_page":"next_page"):"");
        String arrow=!r.expandable() || page!=0?"":processPages.containsKey(r.service())?"table_open":"table_closed";
        int severity=ProcessReport.severity(r.state());
        int color=severity==5?RED:severity==4?AMBER:severity==3?positions.chrome.accent:DesktopPalette.MUTED;
        String tip=severity>=4?tr("wait."+r.state().toLowerCase(java.util.Locale.ROOT)):processName(r);
        return new DesktopTable.Row<>(new ProcessTarget(r,page),values,r.detail() || page!=0?18:10,arrow,color,tip);
    }
    private void processes(){
        var win=windows.get(app);
        int used=view.work(),cap=view.capacity();
        var hw=view.hardware();
        processMeters=List.of(new SummaryMeter(processTitle("cpu"),cap<=0?"·":processRate(100.0*used/cap)+"%",used,cap),
                new SummaryMeter(processTitle("ram"),memory(view.usedMemoryMb())+" / "+memory(view.memoryMb()),view.usedMemoryMb(),view.memoryMb()),
                new SummaryMeter(processTitle("power"),hw==null?"·":hw("rate",number(hw.supplied())),hw==null?0:hw.supplied(),hw==null?0:hw.delivery()));
        int x=PROCESS_X;
        for(var filter:ProcessReport.Filter.values()){
            String name=processTitle("filter_"+filter.name());
            int width=font.width(name)+16;
            row(x,59,width,name,processFilter==filter,()->{
                if(processFilter==filter)return;
                processFilter=filter;win.offset=0;processPages.replaceAll((key,page)->0);queryProcesses();
            });x+=width+3;
        }
        var columns=new ArrayList<DesktopTable.Column>();
        for(int i=0;i<ProcessReport.COLUMNS.size();i++)if(processColumn(i)){
            String key=ProcessReport.COLUMNS.get(i);
            String title=processTitle(key)+(processSorted && processSort.equals(key)?(processDescending?" ↓":" ↑"):"");
            columns.add(new DesktopTable.Column(key,title,PROCESS_WIDTHS[i],i>=2));
        }
        var parents=new ArrayList<StationView.ProcessRow>();
        var children=new java.util.HashMap<String,List<StationView.ProcessRow>>();
        for(var r:view.processes()){
            if(r.detail())children.computeIfAbsent(r.service(),unused->new ArrayList<>()).add(r);
            else parents.add(r);
        }
        java.util.Comparator<StationView.ProcessRow> compare=processSort.equals("name")?java.util.Comparator.comparing(this::processName,String.CASE_INSENSITIVE_ORDER):ProcessReport.comparator(processSort);
        if(processSorted)parents.sort(processDescending?compare.reversed():compare);
        var rows=new ArrayList<DesktopTable.Row<ProcessTarget>>();
        for(var group:parents){
            rows.add(processLine(group,columns,0));
            if(!group.expandable() || !processPages.containsKey(group.service()))continue;
            int page=Math.min(processPages.get(group.service()),Math.max(0,(group.entries()-1)/ProcessReport.PAGE));
            processPages.put(group.service(),page);
            if(page>0)rows.add(processLine(group,columns,-1));
            for(var r:children.getOrDefault(group.service(),List.of()))rows.add(processLine(r,columns,0));
            if((page+1)*ProcessReport.PAGE<group.entries())rows.add(processLine(group,columns,1));
        }
        if(rows.isEmpty()){
            var cells=new ArrayList<String>();
            for(var col:columns)cells.add(cells.isEmpty()?processTitle(view.processes().isEmpty() && processFilter==ProcessReport.Filter.ALL?"sampling":"empty"):"");
            rows.add(new DesktopTable.Row<>(null,cells,2,"",DesktopPalette.MUTED,""));
        }
        processTable=new DesktopTable<>(font,w-22,h-PROCESS_Y-9,columns,rows);
        processPan=Math.clamp(processPan,0,processTable.horizontalMax());
        win.listMax=processTable.verticalMax();win.offset=Math.clamp(win.offset,0,win.listMax);
        win.listTop=PROCESS_Y+DesktopTable.HEADER;win.listRows=processTable.visibleRows;
        if(processMenu.equals(openDropdown) && app==focused && !launcher){
            var options=ProcessReport.COLUMNS.subList(2,ProcessReport.COLUMNS.size());
            var anchor=Button.builder(Component.empty(),b->{}).bounds(left+processMenuX,top+PROCESS_Y,72,DesktopTable.HEADER).build();
            var menu=new StationDropdown<>(options,null,this::processTitle,dropdownFirst);
            menu.checked=key->processColumn(ProcessReport.COLUMNS.indexOf(key));
            menu.layout(anchor,anchor.getY(),width,height-BAR,font,false,key->{
                processMask^=1<<(ProcessReport.COLUMNS.indexOf(key)-2);
                positions.set("processColumns",processMask);changedLayout();openDropdown=null;
                if(processSort.equals(key)){processSort="name";processDescending=false;queryProcesses();}
                else if(key.equals("storage"))queryProcesses();
                else rebuildWidgets();
            });
            dropdownMenu=menu;
        }
    }
    private void paintProcesses(Paint p){
        int width=(w-18)/3,x=left+PROCESS_X;
        for(var meter:processMeters){
            p.text(meter.label,x,top+23,DesktopPalette.MUTED);
            p.canvas(x,top+35,1.25f);p.text(meter.value,0,0,DesktopPalette.TEXT);p.endCanvas();
            p.progress(x,top+50,width-8,3,meter.amount,meter.cap,positions.chrome.accent);
            x+=width;
        }
        processTable.paint(p,left+PROCESS_X,top+PROCESS_Y,windows.get(app).offset,processPan,positions.chrome.accent);
    }
    private Track processTrack(){
        var win=windows.get(app);
        if(win.directoryTable!=null && win.directoryTable.horizontalMax()>0)
            return new Track(left+8,top+win.tableY+DesktopTable.HEADER+win.directoryTable.visibleRows*DesktopTable.ROW+1,
                    win.directoryTable.width,win.directoryTable.width,win.directoryTable.horizontalMax(),win.tablePan,true);
        if(app==App.ANALYTICS && analyticsTable!=null && analyticsTable.horizontalMax()>0)
            return new Track(left+7,top+analyticsTableEnd-8,analyticsTable.width,analyticsTable.width,analyticsTable.horizontalMax(),analyticsPan,true);
        if(app==App.DISPLAYS && displayTable!=null && displayTable.horizontalMax()>0)
            return new Track(left+8,top+DISPLAY_TABLE_Y+DesktopTable.HEADER+displayTable.visibleRows*DesktopTable.ROW+2,
                    displayTable.width,displayTable.width,displayTable.horizontalMax(),displayPan,true);
        if(app!=App.PROCESSES || processTable==null || processTable.horizontalMax()==0)return null;
        return new Track(left+PROCESS_X,top+h-14,processTable.width,processTable.width,processTable.horizontalMax(),processPan,true);
    }
    private boolean processTip(Paint p,int mx,int my){
        int x=mx-left-PROCESS_X,y=my-top-PROCESS_Y;
        String header=processTable.header(x,y,processPan);
        if(header!=null){
            tooltip(p,font,processTitle("tip_"+header),mx,my,width,height);return true;
        }
        var line=processTable.row(x,y,windows.get(focused).offset);
        if(line==null || line.target()==null || line.target().page()!=0 || line.tip().isEmpty())return false;
        if(ProcessReport.severity(line.target().row().state())<4 && !line.target().row().detail())return false;
        tooltip(p,font,line.tip(),mx,my,width,height);return true;
    }
    private boolean processClick(int x,int y,int button){
        var win=windows.get(App.PROCESSES);
        String key=processTable.header(x-PROCESS_X,y-PROCESS_Y,processPan);
        if(key!=null){
            lastProcessClick=null;
            if(button==1){processMenuX=Math.min(x,w-78);openDropdown=processMenu;dropdownFirst=0;rebuildWidgets();}
            if(button==0){
                processDescending=processSorted && key.equals(processSort)?!processDescending:ProcessReport.COLUMNS.indexOf(key)>=2;
                processSort=key;processSorted=true;win.offset=0;processPages.replaceAll((k,v)->0);
                if(processPages.isEmpty())rebuildWidgets();else queryProcesses();
            }
            return true;
        }
        var line=processTable.row(x-PROCESS_X,y-PROCESS_Y,win.offset);
        if(button!=0 || line==null || line.target()==null)return false;
        var target=line.target();var r=target.row();
        if(!r.detail()){
            if(!r.expandable())return true;
            if(target.page()!=0)processPages.computeIfPresent(r.service(),(k,v)->Math.max(0,v+target.page()));
            else if(processPages.remove(r.service())==null)processPages.put(r.service(),0);
            lastProcessClick=null;queryProcesses();return true;
        }
        long now=clockMillis();
        boolean twice=lastProcessClick!=null && r.service().equals(lastProcessClick.service())
                && java.util.Objects.equals(r.target(),lastProcessClick.target()) && java.util.Objects.equals(r.source(),lastProcessClick.source())
                && r.job().equals(lastProcessClick.job()) && now-processClickAt<350;
        lastProcessClick=twice?null:r;processClickAt=now;
        if(twice)openProcess(r);
        return true;
    }
    private void openProcess(StationView.ProcessRow r){
        if(r.target()==null)return;
        switch(r.service()){
            case "AUTOMATION"->{openAutomation(r.target(),"");}
            case "DASHBOARD"->{tab(App.MONITOR);send(Action.BOARD_SELECT,r.target(),0,"",new byte[0]);}
            case "DISPLAYS"->{tab(App.DISPLAYS);selectDisplay(r.target().getLeastSignificantBits());}
            case "RECORDING","HISTORY"->{if(r.source()!=null){tab(App.ANALYTICS);if(r.service().equals("HISTORY"))storageSelection=r.source();else selectedLog=r.source();changePage(r.service().equals("HISTORY")?"storage":"logging");selectArchive(r.source());}}
            case "POLLING"->{device=r.target();deviceRole="sensor";deviceDetail=true;detailTab="readings";previewInput=r.source().input();previewResource=r.source().resource();tab(App.DEVICES);inspectDevice();}
        }
    }

    private void hardware(){
        HardwareDetails d=age-hardwareSampleAge<=100?view.hardware():null;
        var sidebar=hardwareSidebar(w,h);
        int start=24;
        hardwareDividers.clear();hardwareMeters.clear();hardwareFigures.clear();hardwareRows.clear();
        if(sidebar==null){
            dropdown(8,23,w-16,"hardware.category",List.of(HardwarePage.values()),hardwarePage,"",HardwarePage::title,this::chooseHardware);
            start=44;
        }else{
            var pages=HardwarePage.values();
            int slots=sidebar.rows;
            hardwareFirst=Math.clamp(hardwareFirst,0,pages.length-slots);
            int rowX=SIDEBAR_LEFT+SIDEBAR_INSET;
            for(int i=0;i<slots;i++){
                var page=pages[i+hardwareFirst];
                var b=row(rowX,sidebar.rowTop(i),sidebar.rowRight()-rowX,page.title(),page==hardwarePage,()->chooseHardware(page));
                b.setHeight(sidebar.rowHeight(i));identify(b,DesktopResource.lookup("item","mainframe:"+page.parts.getFirst()));
                String shortValue=hardwareSummary(page,d);
                if(page==HardwarePage.STORAGE && d!=null && view.diskSize()>0 && font.width(shortValue)>b.getWidth()-26)
                    shortValue=hw("ratio",memory(view.stored()),memory(view.diskSize()));
                int threshold=net.sprocketgames.mainframe.hardware.power.PowerSystem.THROTTLE_START;
                String heat=d!=null && (page==HardwarePage.CPU || page==HardwarePage.COOLING) && view.temperature()>=threshold*9/10
                        ?(view.temperature()>threshold?"heat_hot":"heat_warm"):null;
                hardwareRows.put(b,new HardwareRow(shortValue,d==null?null:usage(page,d),d!=null && shortValue.equals(hw("missing")),heat));
            }
        }
        int x=sidebar==null?8:sidebar.detailsX(),y=beginBody(start);
        y=hwText(x,y,hardwarePage.title(),positions.chrome.accent);
        y+=3;
        if(d==null){endBody(hwText(x,y,hw("unavailable"),DesktopPalette.MUTED),h-9);return;}
        String summary=hardwareSummary(hardwarePage,d);
        int color=DesktopPalette.TEXT;
        var meter=usage(hardwarePage,d);
        boolean missing=summary.equals(hw("missing"));
        if(missing)y=hwText(x,y,summary,DesktopPalette.MUTED);
        switch(hardwarePage){
            case CPU -> {
                if(meter!=null)y=gauge(x,y,hw("cpu_work_label"),hw("units_tick",ratio(meter)),meter);
                y=heatGauge(x,y+2);
                y=stats(x,hardwareSection(y),hw("normal"),hw("units_tick",number(d.normalBudget())),hw("queued"),number(view.waitingForWork()),
                        hw("processors"),number(d.processors()),hw("parallel"),number(d.parallel()));
            }
            case RAM -> {
                if(meter!=null)y=gauge(x,y,hw("automation_slots"),memory(d.usedMemoryMb())+" / "+memory(view.memoryMb()),meter);
                if(d.ramPaused()>0)y=hwText(x,y,hw("ram_paused",number(d.ramPaused())),AMBER);
                y=stats(x,hardwareSection(y),hw("configured_jobs"),number(d.configured()),hw("running_jobs"),number(d.running()),
                        hw("paused_jobs"),number(d.paused()),hw("limited_jobs"),number(d.limited()));
                y=stats(x,y,hw("active_automations"),number(d.admittedGraphs()),hw("active_recordings"),number(d.admittedLogs()));
                if(!missing)y=stats(x,hardwareSection(y),hw("banks_label"),number(d.banks()),hw("total_memory"),memory(view.memoryMb()));
            }
            case POWER -> {
                if(meter!=null)y=gauge(x,y,hw("supply"),hw("rate",ratio(meter)),meter);
                y+=3;
                var reserve=d.reserve();
                if(!reserve.complete())y=hwText(x,y,hw("reserve_unknown"),DesktopPalette.MUTED);
                else if(reserve.count()==0)y=hwText(x,y,hw("no_backup"),DesktopPalette.MUTED);
                else {
                    boolean low=reserve.stored()*5<=reserve.capacity();
                    boolean discharging=d.backupUsed()>0;
                    int warning=discharging?RED:AMBER;
                    var battery=new Gauge(reserve.stored(),reserve.capacity(),low?warning:positions.chrome.accent);
                    int percent=(int)Math.round(100.0*reserve.stored()/Math.max(1,reserve.capacity()));
                    y=gauge(x,y,hw("battery"),percent+"%",battery,low?warning:DesktopPalette.TEXT);
                    y=hwText(x,y,hw("fe",ratio(battery)),DesktopPalette.MUTED);
                    if(low && discharging)y=hwText(x,y,hw("reserve_low"),RED);
                }
                y=stats(x,hardwareSection(y),hw("power_controllers"),number(d.controllers()),hw("idle"),hw("rate",d.idle()));
                if(reserve.complete() && reserve.count()>0)y=stats(x,y,hw("charging"),hw("rate",reserve.charged()),hw("discharging"),hw("rate",d.backupUsed()));
            }
            case STORAGE -> {
                if(!missing){
                    if(meter!=null){
                        y=gauge(x,y,hw("readings"),memory(view.stored())+" / "+memory(view.diskSize()),meter);
                        if(meter.value>=meter.capacity)y=hwText(x,y,hw("retention"),AMBER);
                    }else y=hwText(x,y,hw("storage_unknown"),DesktopPalette.MUTED);
                    y=stats(x,hardwareSection(y),hw("controllers"),number(d.drives()),hw("platter_count"),number(d.platterCount()),
                            hw("recording_count"),meter!=null?number(view.recordingChannels()):tr("unavailable"));
                    if(meter!=null){
                        button(x,y,w-x-18,label(App.ANALYTICS),()->tab(App.ANALYTICS));y+=20;
                    }
                }
            }
            case GRAPHICS -> {
                if(meter!=null)y=gauge(x,y,hw("display_slots"),ratio(meter),meter);
                if(!d.displays().ready())y=hwText(x,y,hw("display_unknown"),DesktopPalette.MUTED);
                y=stats(x,hardwareSection(y),hw("controllers"),number(d.gpus()),hw("waiting_displays"),
                        d.displays().ready()?number(d.displays().waiting()):tr("unavailable"));
                if(d.cards()!=null)for(var card:d.cards()){
                    y=hwText(x,hardwareSection(y),hw("card_at",card.x(),card.y(),card.z()),positions.chrome.accent);
                    y=hwText(x,y,Component.translatable("mainframe.gpu.shape",card.width(),card.height(),card.depth(),card.processors(),card.memory()).getString(),color);
                    y=hwText(x,y,Component.translatable("mainframe.gpu.rated",gpu(card.rated()),memory(card.vram())).getString(),color);
                    if(card.processors()>0){
                        y=hwText(x,y,Component.translatable("mainframe.gpu.work",gpu(card.used()),gpu(card.effective()),card.used()).getString(),color);
                        y=hwText(x,y,hw("gpu_thermal",String.format(java.util.Locale.ROOT,"%.1f",card.average()),String.format(java.util.Locale.ROOT,"%.1f",card.hottest()),
                                card.trip()?hw("gpu_trip"):hw("gpu_throttle",100-Math.round(100f*card.effective()/card.rated()))),color);
                        y=hwText(x,y,hw("gpu_cooling",String.format(java.util.Locale.ROOT,"%.1f",card.passive()),
                                String.format(java.util.Locale.ROOT,"%.1f",card.active()),card.flow()),color);
                    }
                }
            }
            case NETWORKING -> {
                if(meter!=null)y=gauge(x,y,hw("address_slots"),ratio(meter),meter);
                String slots=hw("ratio",number(d.networkControllers()),number(HardwareSurvey.networkControllerSlots(d.networkLimit())));
                y=stats(x,hardwareSection(y),hw("network_controllers"),slots,hw("waiting_devices"),number(view.waiting()));
            }
            case COMMUNICATIONS -> {
                if(!missing)y=stats(x,y,hw("arrays_label"),number(d.arrays()),hw("tablet_range"),hw("range",d.range()),
                        hw("remote_access"),hw(d.quantum()?"any_dimension":"local_dimension"));
            }
            case COOLING -> {
                y=heatGauge(x,y);
                if(d.fins()+d.coolantPorts()==0)y=hwText(x,y,hw("passive"),color);
                else y=stats(x,hardwareSection(y),hw("fins"),number(d.fins()),hw("coolers_label"),number(d.coolantPorts()),hw("coolant"),hw("mb_tick",d.waterUsed()));
            }
        }
        y=hardwareSection(y);
        y=hwText(x,y,hw("upgrades"),positions.chrome.accent);
        boolean expandWithRouter=hardwarePage==HardwarePage.NETWORKING && d.effectiveAddresses()>=d.networkLimit();
        boolean cpuThrottled=hardwarePage==HardwarePage.CPU
                && view.temperature()>net.sprocketgames.mainframe.hardware.power.PowerSystem.THROTTLE_START;
        String advice=switch(hardwarePage){
            case CPU -> hw(cpuThrottled?"cpu.cooling_advice":"cpu.advice");
            case NETWORKING -> expandWithRouter?hw("network_limit_advice"):hw("networking.advice");
            case RAM -> d.banks()>=8?hw("ram_limit_advice"):hw("ram.advice");
            case POWER -> d.controllers()>=HardwareSurvey.MAX_POWER_CONTROLLERS?hw("power_limit_advice"):hw("power.advice");
            case COOLING -> {
                yield d.fins()>=HardwareSurvey.MAX_COOLING_FINS?hw("fin_limit_advice"):hw("cooling.advice");
            }
            case COMMUNICATIONS -> d.range()>=HardwareSurvey.MAX_ANTENNAS_PER_ARRAY*HardwareSurvey.BLOCKS_PER_ANTENNA?hw("antenna_limit_advice"):hw("communications.advice");
            default -> hw(hardwarePage.key+".advice");
        };
        y=hwText(x,y,advice,color);
        int partX=x;
        List<String> upgradeParts=cpuThrottled?HardwarePage.COOLING.parts:expandWithRouter?List.of("network_router"):hardwarePage.parts;
        for(String part:upgradeParts){
            var icon=DesktopResource.lookup("item","mainframe:"+part);
            if(icon==null)continue;
            String name=Component.translatable("block.mainframe."+part).getString();
            int partWidth=20+font.width(name);
            if(partX>x && partX+partWidth>w-18){partX=x;y+=20;}
            windows.get(app).resources.add(new ResourceIcon(partX,y,icon));
            if(partWidth>w-x-18){
                y=hwText(partX+20,y+3,name,color);partX=x;
            }else{
                windows.get(app).labels.add(new Label(partX+19,y+4,name,color));
                partX+=partWidth+8;
            }
        }
        if(partX>x)y+=20;
        endBody(y,h-9);
    }
    private void buildContents(){
        switch (app) {
            case PROGRAMS -> programs();
            case EDIT -> editor();
            case DEVICES -> devices();
            case HELP -> help();
            case ANALYTICS -> analytics();
            case MONITOR -> monitor();
            case DISPLAYS -> displays();
            case HARDWARE -> hardware();
            case PROCESSES -> processes();
            case SETTINGS -> settingsApp();
            case PORT -> port();
        }
    }
    private EditBox field(int x,int y,int width,String value) {
        return field(x,y,width,tr("name"),value);
    }
    private EditBox field(int x,int y,int width,String label,String value) {
        var box = new DesktopField(font,left+x+4,top+y+4,Math.max(4,width-8),10,Component.literal(label));
        box.setBordered(false);
        box.setMaxLength(48); box.setValue(value); building.add(box); return box;
    }
    private static int minWidth(App item){
        return switch(item){
            case EDIT->310; case ANALYTICS->318;case PROGRAMS,DEVICES,PORT->270; case HELP,MONITOR,DISPLAYS->230; case HARDWARE,SETTINGS,PROCESSES->210;
        };
    }
    private int minHeight(App item){
        return switch(item){
            case EDIT->204; case HARDWARE->146; case PROCESSES->153; case SETTINGS->settingsHeight(windows.get(item).width); case ANALYTICS->212;
            case HELP,DEVICES,PROGRAMS->140;case MONITOR->180;case DISPLAYS->156;case PORT->152;
        };
    }
    private String paletteName(DesktopPalette palette){return tr(palette.name().toLowerCase(java.util.Locale.ROOT));}
    private int settingsLabelWidth(){
        return Math.max(font.width(tr("background")),Math.max(font.width(tr("preset")),font.width(tr("chrome"))));
    }
    private int settingsWidth(){
        int valueWidth=java.util.Arrays.stream(DesktopPalette.values()).mapToInt(palette->font.width(paletteName(palette))).max().orElse(80);
        return 8+settingsLabelWidth()+9+valueWidth+20+8;
    }
    private int settingsHeight(int requestedWidth){
        return Math.min(width-4,requestedWidth)<settingsWidth()?172:136;
    }
    private void settingsApp(){
        var choices=List.of(DesktopPalette.values());
        var win=windows.get(App.SETTINGS);
        int y=40,split=settingsLabelWidth()+17;
        propertyLabel(8,25,tr("appearance"));
        win.dividers.add(36);
        boolean stacked=w<settingsWidth();
        for(String setting:List.of("preset","background","chrome")){
            win.labels.add(new Label(8,stacked?y:y+4,tr(setting)));
            if(stacked)y+=12;
            var current=switch(setting){case "background"->positions.background;case "chrome"->positions.chrome;
                default->positions.background==positions.chrome?positions.chrome:null;};
            int x=stacked?8:split;
            dropdown(x,y,w-x-8,setting,choices,current,tr("mixed"),this::paletteName,palette->{
                if(!setting.equals("chrome"))positions.background=palette;
                if(!setting.equals("background"))positions.chrome=palette;
                changedLayout();
            });
            y+=23;
        }
        rightAction(ActionTone.REMOVE,h-21,tr("reset_layout"),()->confirm(ActionTone.REMOVE,"reset_layout",
                tr("reset_layout_confirm"),tr("settings"),this::resetDesktopLayout));
    }
    private void resetDesktopLayout(){
            for(var item:order){
                var window=windows.get(item);
                int index=order.indexOf(item)%5;
                window.normalW=0;window.normalH=0;window.maximized=false;window.x=width/12+index*15;window.y=8+index*13;window.offset=0;
                window.canvasShare=defaultCanvasShare(item);
            }
            for(var item:App.values())if(!windows.containsKey(item))
                for(String key:List.of("x","y","w","h","offset","canvasShare"))positions.set(item.name()+"."+key,null);
        changedLayout();rebuildWidgets();
    }
    private void programs() {
        int footer=h-23;
        int newWidth=font.width(tr("new"))+16;
        int createX=w-8-newWidth;
        var folders=new ArrayList<String>();
        folders.add("");folders.addAll(view.folders());
        int folderWidth=Math.max(70,Math.min(116,font.width(tr("folders"))+25));
        dropdown(8,23,folderWidth,"folders",folders,view.folder(),"",
                choice->choice.isEmpty()?tr("folders"):choice,choice->{resetScroll();send(Action.FOLDER,null,0,choice,new byte[0]);});
        int nameX=12+folderWidth;
        field=field(nameX,23,createX-nameX-4,"");
        field.setHint(Component.literal(tr("new_automation_name")).withStyle(style->style.withColor(0x829194)));
        button(createX,23,newWidth,tr("new"),()->openAutomation(null,field.getValue()));
        int tableY=45;
        var win=windows.get(app);
        java.util.Comparator<StationView.Entry> sort=switch(win.tableSort){
            case "folder"->java.util.Comparator.comparing(StationView.Entry::folder,String.CASE_INSENSITIVE_ORDER);
            case "status"->java.util.Comparator.comparing(StationView.Entry::enabled);
            default->java.util.Comparator.comparing(StationView.Entry::name,String.CASE_INSENSITIVE_ORDER);
        };
        var rows=new ArrayList<DesktopTable.Row<StationView.Entry>>();
        for(var entry:sortedPage(view.programs(),win,sort.thenComparing(StationView.Entry::name))){
            String status=tr(entry.enabled()?"automation_enabled":"automation_disabled");
            rows.add(new DesktopTable.Row<>(entry,List.of(entry.name(),entry.folder().isBlank()?"·":entry.folder(),status),0,"",
                    entry.enabled()?positions.chrome.accent:DesktopPalette.MUTED,entry.name()+" · "+status));
        }
        buildDirectoryTable(tableY,footer,List.of("automation","folder","status"),List.of(95,65,62),rows);
        if(draft!=null && windows.containsKey(App.EDIT))win.tableSelection=view.programs().stream().filter(entry->entry.id().equals(draft.id())).findFirst().orElse(null);
        if(rows.isEmpty())paragraph(tableY+23,tr("no_automations"));
        int current=view.programPage(),pages=view.programPages();
        pageControls(footer,current,pages,tr("program_page",current+1,pages),page->send(Action.PROGRAMS,null,page,"",new byte[0]));
        buttonIcons.put(button(w-56,footer,22,tr("export"),()->request(Action.EXPORT)),"disk_save");
        buttonIcons.put(button(w-30,footer,22,tr("import"),()->request(Action.IMPORT)),"disk_load");
    }
    private void openAutomation(UUID id,String name){
        if(id!=null && draft!=null && draft.id().equals(id) && windows.containsKey(App.EDIT)){tab(App.EDIT);return;}
        Runnable open=()->{
            if(localErrorApp==App.EDIT)localError="";
            dirty=false;rawNumbers.clear();draftNameText=null;sidebarOffset=0;
            openingEditor=true;
            send(id==null?Action.NEW:Action.SELECT,id,0,name,new byte[0]);
        };
        leaveAutomation(open);
    }
    private void pageControls(int y,int current,int pages,String summary,java.util.function.IntConsumer go){
        button(8,y,21,"‹",()->{resetScroll();go.accept(current-1);}).active=current>0;
        button(32,y,21,"›",()->{resetScroll();go.accept(current+1);}).active=current+1<pages;
        propertyLabel(59,y+4,summary);
    }
    private static <T> List<T> sortedPage(List<T> source,Window win,java.util.Comparator<T> sort){
        return win.tableSort.isEmpty()?source:source.stream().sorted(win.tableDescending?sort.reversed():sort).toList();
    }
    private <T> void buildDirectoryTable(int y,int footer,List<String> keys,List<Integer> widths,List<DesktopTable.Row<T>> rows){
        var win=windows.get(app);
        var columns=new ArrayList<DesktopTable.Column>(keys.size());
        for(int i=0;i<keys.size();i++){
            var key=keys.get(i);
            String name=tr("library."+key);
            if(key.equals(win.tableSort))name+=win.tableDescending?" ↓":" ↑";
            columns.add(new DesktopTable.Column(key,name,widths.get(i),false));
        }
        int tableWidth=w-(app==App.PROGRAMS?16:23);
        var table=new DesktopTable<>(font,tableWidth,Math.max(DesktopTable.HEADER+DesktopTable.ROW,footer-y-5),columns,rows);
        win.directoryTable=table;win.tableY=y;win.tablePan=Math.clamp(win.tablePan,0,table.horizontalMax());
        win.listTop=y+DesktopTable.HEADER;win.listRows=table.visibleRows;
        win.listMax=table.verticalMax();win.offset=Math.clamp(win.offset,0,win.listMax);
    }
    private boolean directoryClick(int x,int y){
        var win=windows.get(app);
        var table=win.directoryTable;
        if(table==null)return false;
        var column=table.header(x-8,y-win.tableY,win.tablePan);
        if(column!=null){
            win.tableDescending=column.equals(win.tableSort) && !win.tableDescending;
            win.tableSort=column;win.offset=0;rebuildWidgets();return true;
        }
        var row=table.row(x-8,y-win.tableY,win.offset);
        if(row==null)return false;
        if(row.target() instanceof StationView.Entry entry)openAutomation(entry.id(),"");
        else if(row.target() instanceof StationView.Device d){
            device=d.id();deviceRole=d.role();deviceDetail=true;detailTab="details";resetScroll();
            previewInput=d.inputs().isEmpty()?null:d.inputs().getFirst();
            previewResource="";inspectDevice();rebuildWidgets();
        }
        return true;
    }
    private DesktopResource equipment(StationView.Device d){
        if(d==null)return null;
        String id=d.block().isEmpty()?(d.group()?"mainframe:group_hub":"mainframe:"+d.role()):d.block();
        return DesktopResource.lookup("block",id);
    }
    private String name(StationView.Device d) {
        String label=d.name().isEmpty() ? tr(d.role())+" "+d.address() : d.name();
        return d.routed()?tr("routed_name",label):label;
    }
    private String archiveSearch="";
    private int eraseAge,filterAt=-1;
    private enum SourceMode { LOG, NEW_CHART, ADD_SERIES }
    private SourceMode sourceMode;
    private Channel selectedLog,storageSelection,pickedSource;
    private boolean addingToInspector,chartCollapsed,manualAxis,referenceLine;
    private String chartTab="chart_tab";
    private int sourceInterval=20;
    private int propertiesSeries,analyticsPan,analyticsTableY,analyticsTableEnd;
    private String loggingSort="sensor",storageSort="sensor";
    private boolean logsDescending,storageDescending,statsDescending;
    private String statsSort="measurement";
    private DesktopTable<Channel> analyticsTable;
    private List<String> legendLabels=List.of();
    private net.sprocketgames.mainframe.client.ChartPainter.Probe hoveredReadings;
    private net.sprocketgames.mainframe.client.ChartPainter.Probe formattedProbe;
    private String hoverText="";
    private TooltipLayout chartTip;
    private int tipAreaWidth,tipAreaHeight;
    private record DatasetRow(Channel key,String sensor,String measurement,int interval,int count,String state,long first,long last){}
    private void analytics(){
        analyticsTable=null;hoveredReadings=null;
        int x=7;
        for(String page:List.of("logging","charts","storage")){
            String title=tr("analytics."+page);
            int width=font.width(title)+20;
            row(x,23,width,title,analyticPage.equals(page),()->changePage(page));
            x+=width+2;
        }
        if(view.archive()==null)return;
        if(sourceMode!=null){sourceForm();return;}
        if(chart()){charts();return;}
        boolean storage=analyticPage.equals("storage");
        int y=45;
        if(storage){
            propertyLabel(8,y,tr("disk_summary",memory(view.stored()),memory(view.diskSize())));
            y+=19;
            int free=Math.max(0,view.diskSize()-view.stored());
            String remaining=tr("free_readings",number(free));
            if(view.diskSize()>0){
                if(free==0)remaining=hw("retention");
                else remaining+="  ·  "+(view.archive().fillTicks()>0?tr("fill_estimate",rangeDuration(view.archive().fillTicks())):tr("no_estimate"));
            }
            propertyLabel(8,y,fit(remaining,w-16));y+=14;
        }
        if(!storage)button(7,y,85,tr("new_recording"),()->openSource(SourceMode.LOG,null));
        int searchX=storage?7:95;
        var search=field(searchX,y,Math.min(166,w-searchX-8),tr("search"),storage?archiveSearch:analyticsSearch);
        search.setHint(Component.literal(tr(storage?"search_datasets":"search_logs")));
        search.setResponder(v->{if(storage)archiveSearch=v;else analyticsSearch=v;filterAt=age+3;});field=search;
        y+=21;
        Channel selected=storage?storageSelection:selectedLog;
        boolean selectedHere=selected!=null && selected.equals(activeChannel()) &&
                (storage?view.archive().datasets().stream().anyMatch(d->d.key().equals(selected)):
                view.recordings().stream().anyMatch(r->r.device().equals(selected.device()) && r.input()==selected.input() && r.resource().equals(selected.resource())));
        int bottom=h-24;
        if(selectedHere){
            int size=storage?view.archive().datasets().size():view.recordings().size();
            int controls=storage?21:40+(retentionOpen?20:0);
            bottom=Math.min(bottom,y+DesktopTable.HEADER+size*DesktopTable.ROW+15+controls);
            if(storage){
                int clearX=w-7-font.width(tr("clear_data"))-16;
                int scopeWidth=Math.min(143,w/2);
                boolean separate=(view.archive().more() || storagePaged) && clearX-scopeWidth-4<142;
                int scopeY=separate?h-41:h-21;
                bottom=Math.min(bottom,scopeY-3);
                dropdown(separate?w-7-scopeWidth:clearX-4-scopeWidth,scopeY,scopeWidth,"clear_age",List.of(0,1,2),eraseAge,"",i->tr("clear_age."+i),i->{eraseAge=i;rebuildWidgets();});
                rightAction(ActionTone.DELETE,h-21,tr("clear_data"),()->{
                    int option=eraseAge;confirm(ActionTone.DELETE,"clear_data",tr("clear_age."+option),seriesName(selected,""),()->send(Action.ARCHIVE_CLEAR,selected.device(),option*64+selected.input().ordinal(),selected.resource(),new byte[0]));
                });
            }else if(view.interval()>0){
                bottom-=16;
                String current=view.liveAvailable()?view.property().format(view.live()):tr("unavailable");
                propertyLabel(8,bottom+4,fit(tr("recording_live",current,duration(view.archive().effective())),w-23));
                if(retentionOpen){
                    bottom-=20;
                    var limit=view.archive().retention();int cw=Math.min(147,(w-24)/2);
                    dropdown(8,bottom,cw,"max_count",List.of(0,64,256,1024,4096),limit.count(),"",v->v==0?tr("all_readings"):tr("keep_readings",v),
                            v->send(Action.LOG_RETENTION,selected.device(),v,Long.toString(limit.age()),new byte[0]));
                    dropdown(12+cw,bottom,cw,"max_age",List.of(0L,24000L,168000L,720000L),limit.age(),"",v->v==0?tr("all_days"):tr("keep_days",v/24000),
                            v->send(Action.LOG_RETENTION,selected.device(),limit.count(),Long.toString(v),new byte[0]));
                }
                bottom-=20;int cw=Math.min(90,(w-24)/3);
                dropdown(8,bottom,cw,"record_interval",intervals(),view.interval(),"",ticks->duration(ticks),ticks->send(Action.HISTORY_RECORD,selected.device(),ticks,"",new byte[0]));
                button(11+cw,bottom,cw,tr(view.archive().paused()?"resume":"pause"),()->send(Action.LOG_PAUSE,selected.device(),view.archive().paused()?0:1,"",new byte[0]));
                button(14+2*cw,bottom,cw,tr("retention_short"),()->{retentionOpen=!retentionOpen;rebuildWidgets();});
                rightAction(ActionTone.REMOVE,h-21,tr("remove"),()->confirm(ActionTone.REMOVE,"remove",tr("stop_logging"),seriesName(selected,""),()->send(Action.HISTORY_RECORD,selected.device(),0,"",new byte[0])));
            }
        }
        var rows=new ArrayList<DatasetRow>();
        if(storage)for(var d:view.archive().datasets()){
            var k=d.key();rows.add(new DatasetRow(k,sensorName(k,d.name()),measurementName(k),d.interval(),d.span().count(),"",d.span().first(),d.span().last()));
        }else for(var r:view.recordings()){
            var k=new Channel(r.device(),r.input(),r.resource());
            String state=r.paused()?tr("paused"):view.diskSize()==0?tr("needs_drive"):switch(r.status()){
                case "NONE","TURN"->tr("recording_active");
                case "UNAVAILABLE"->tr("unavailable");
                default->tr("wait."+r.status().toLowerCase(java.util.Locale.ROOT));
            };
            rows.add(new DatasetRow(k,sensorName(k,r.name()),measurementName(k),r.ticks(),r.readings(),state,0,0));
        }
        String sort=storage?storageSort:loggingSort;boolean descending=storage?storageDescending:logsDescending;
        java.util.Comparator<DatasetRow> order=switch(sort){
            case "measurement"->java.util.Comparator.comparing(DatasetRow::measurement,String.CASE_INSENSITIVE_ORDER);
            case "interval"->java.util.Comparator.comparingInt(DatasetRow::interval);
            case "readings"->java.util.Comparator.comparingInt(DatasetRow::count);
            case "first"->java.util.Comparator.comparingLong(DatasetRow::first);
            case "last"->java.util.Comparator.comparingLong(DatasetRow::last);
            case "status"->java.util.Comparator.comparing(DatasetRow::state);
            default->java.util.Comparator.comparing(DatasetRow::sensor,String.CASE_INSENSITIVE_ORDER);
        };
        rows.sort(descending?order.reversed():order);
        var columns=new ArrayList<DesktopTable.Column>();
        for(String key:storage?List.of("sensor","measurement","readings","first","last"):List.of("sensor","measurement","interval","readings","status")){
            String title=tr("table."+key)+(sort.equals(key)?descending?" ↓":" ↑":"");
            int minimum=switch(key){case "sensor"->70;case "measurement"->103;case "first","last"->89;case "status"->85;default->52;};
            columns.add(new DesktopTable.Column(key,title,minimum,key.equals("readings") || key.equals("interval")));
        }
        var lines=new ArrayList<DesktopTable.Row<Channel>>();
        for(var r:rows){
            var cells=storage?List.of(r.sensor,r.measurement,number(r.count),elapsedLabel(r.first),elapsedLabel(r.last)):
                    List.of(r.sensor,r.measurement,duration(r.interval),number(r.count),r.state);
            lines.add(new DesktopTable.Row<>(r.key,cells,0,"",r.state.equals(tr("recording_active"))?positions.chrome.accent:
                    r.state.equals(tr("paused"))?DesktopPalette.MUTED:AMBER,String.join(" · ",cells)));
        }
        setAnalyticsTable(y,bottom-2,columns,lines);
        if(lines.isEmpty())propertyLabel(9,y+22,fit(tr(view.diskSize()==0?"install_storage":!(storage?archiveSearch:analyticsSearch).isEmpty()?"no_matching_logs":storage?"no_history":"no_recordings"),w-24));
        if(storage && (view.archive().more() || storagePaged)){
            button(8,h-21,64,tr("first_page"),()->{storagePaged=false;send(Action.ARCHIVE_FIRST,null,0,archiveSearch,new byte[0]);});
            button(75,h-21,64,tr("next_page"),()->{storagePaged=true;request(Action.ARCHIVE_NEXT);}).active=view.archive().more();
        }else if(!storage && view.loggingPages()>1)logPage(8,h-21);
    }
    private void setAnalyticsTable(int y,int bottom,List<DesktopTable.Column> columns,List<DesktopTable.Row<Channel>> lines){
        analyticsTableY=y;analyticsTableEnd=bottom;
        analyticsTable=new DesktopTable<>(font,w-23,analyticsTableEnd-y,columns,lines,"measurement");
        analyticsPan=Math.clamp(analyticsPan,0,analyticsTable.horizontalMax());
        var win=windows.get(app);
        win.listMax=analyticsTable.verticalMax();win.offset=Math.clamp(win.offset,0,win.listMax);
        win.listTop=y+DesktopTable.HEADER;win.listRows=analyticsTable.visibleRows;
    }
    private boolean storagePaged;
    private void logPage(int x,int y){
        button(x,y,67,tr("previous_page"),()->send(Action.LOG_LIST,null,view.loggingPage()-1,analyticsSearch,new byte[0])).active=view.loggingPage()>0;
        button(x+70,y,60,tr("next_page"),()->send(Action.LOG_LIST,null,view.loggingPage()+1,analyticsSearch,new byte[0])).active=view.loggingPage()+1<view.loggingPages();
    }
    private List<Integer> intervals(){
        var times=new ArrayList<>(List.of(20,100,400,1200,6000,24000));
        if(view.interval()>0 && !times.contains(view.interval()))times.add(view.interval());
        return times;
    }
    private Channel activeChannel(){return view.channel()==null || view.property()==null?null:new Channel(view.channel(),view.property(),view.resource());}
    private String sensorName(Channel key,String stored){
        if(!stored.isBlank())return stored;
        if(view.archive()!=null)for(var d:view.archive().datasets())if(d.key().equals(key) && !d.name().isBlank())return d.name();
        return view.devices().stream().filter(d->d.id().equals(key.device())).findFirst().map(this::name).orElse(tr("saved_sensor"));
    }
    private String measurementName(Channel key){
        return inputLabel(key.input())+(key.resource().isEmpty()?"":" · "+DesktopResource.lookup(DesktopResource.family(key.input()),key.resource()).name());
    }
    private boolean analyticsClick(int x,int y){
        if(analyticsTable==null)return false;
        String column=analyticsTable.header(x-7,y-analyticsTableY,analyticsPan);
        boolean storage=analyticPage.equals("storage");
        if(column!=null){
            if(chart() && periodStats){statsDescending=column.equals(statsSort) && !statsDescending;statsSort=column;}
            else if(storage){storageDescending=column.equals(storageSort) && !storageDescending;storageSort=column;}
            else{logsDescending=column.equals(loggingSort) && !logsDescending;loggingSort=column;}
            resetScroll();rebuildWidgets();return true;
        }
        var line=analyticsTable.row(x-7,y-analyticsTableY,windows.get(app).offset);
        if(line==null || chart())return false;
        if(storage)storageSelection=line.target();else selectedLog=line.target();
        retentionOpen=false;selectArchive(line.target());return true;
    }
    private void openSource(SourceMode mode,Chart chart){
        addingToInspector=mode==SourceMode.ADD_SERIES && chartDraft!=null;
        if(!addingToInspector)axisInvalid=false;
        sourceMode=mode;pickedSource=null;sourceInterval=20;localError="";resetScroll();
        chartDraft=mode==SourceMode.NEW_CHART?new Chart(UUID.randomUUID(),0,tr("untitled_chart"),PlotStyle.LINE,List.of(),1200,Axis.AUTO,Axis.AUTO):chart;
        rebuildWidgets();
        if(mode==SourceMode.LOG)request(Action.REFRESH);
        else{storagePaged=false;archiveSearch="";send(Action.ARCHIVE_FIRST,null,0,"",new byte[0]);}
    }
    private void chooseSource(Channel channel){
        pickedSource=channel;localError="";
        send(sourceMode==SourceMode.LOG?Action.HISTORY_SELECT:Action.ARCHIVE_SELECT,channel.device(),channel.input().ordinal(),channel.resource(),new byte[0]);
        rebuildWidgets();
    }
    private void cancelSource(){
        sourceMode=null;if(!addingToInspector)chartDraft=null;addingToInspector=false;awaitingChart=false;localError="";resetScroll();request(Action.REFRESH);rebuildWidgets();
    }
    private void sourceForm(){
        int y=beginBody(45),width=Math.min(360,w-30),half=(width-5)/2;
        propertyLabel(8,y+4,tr(switch(sourceMode){case LOG->"new_recording";case NEW_CHART->"new_chart";case ADD_SERIES->"add_series";}));
        y+=21;
        var sensors=new java.util.LinkedHashMap<UUID,String>();
        boolean logging=sourceMode==SourceMode.LOG;
        var channels=new java.util.LinkedHashSet<Channel>();
        if(logging){
            for(var device:view.devices())if(!device.inputs().isEmpty()){
                sensors.put(device.id(),name(device));
                for(var input:device.inputs())channels.add(new Channel(device.id(),input,""));
            }
            if(pickedSource!=null && sensors.containsKey(pickedSource.device()))channels.add(pickedSource);
        }else{
            for(var dataset:view.archive().datasets()){
                var key=dataset.key();
                sensors.putIfAbsent(key.device(),sensorName(key,dataset.name()));
                channels.add(key);
            }
        }
        var selected=pickedSource!=null && sensors.containsKey(pickedSource.device())?pickedSource.device():null;
        var choices=channels.stream().filter(key->key.device().equals(selected)).toList();
        var choice=pickedSource!=null && choices.contains(pickedSource)?pickedSource:null;
        var connected=view.devices().stream().filter(d->d.id().equals(selected)).findFirst().orElse(null);
        propertyLabel(8,y,tr("table.sensor"));propertyLabel(13+half,y,tr("table.measurement"));y+=11;
        dropdown(8,y,half,"channel",List.copyOf(sensors.keySet()),selected,tr("choose_sensor"),sensors::get,
                id->channels.stream().filter(key->key.device().equals(id)).findFirst().ifPresent(this::chooseSource));
        dropdown(13+half,y,half,"measurement",choices,choice,tr("choose_measurement"),this::measurementName,this::chooseSource);y+=21;
        if(logging && connected!=null && choice!=null && connected.inputs().contains(choice.input()) && choice.input().selectable()){
            resourcePicker(8,y,width,"analytics_resource",pickedSource.input(),pickedSource.resource(),tr("any_resource"),true,
                    id->chooseSource(new Channel(selected,pickedSource.input(),id)));y+=40;
        }
        if(logging && view.devicePages()>1){
            button(8,y,76,tr("previous_page"),()->send(Action.DEVICES,null,view.devicePage()-1,"",new byte[0])).active=view.devicePage()>0;
            button(86,y,76,tr("next_page"),()->send(Action.DEVICES,null,view.devicePage()+1,"",new byte[0])).active=view.devicePage()+1<view.devicePages();y+=21;
        }
        if(sourceMode!=SourceMode.LOG && (storagePaged || view.archive().more() || !archiveSearch.isEmpty())){
            var query=field(8,y,half,tr("search"),archiveSearch);query.setHint(Component.literal(tr("search_datasets")));
            query.setResponder(value->{archiveSearch=value;filterAt=age+3;});field=query;
            button(13+half,y,56,tr("first_page"),()->{storagePaged=false;send(Action.ARCHIVE_FIRST,null,0,archiveSearch,new byte[0]);});
            button(72+half,y,64,tr("next_page"),()->{storagePaged=true;request(Action.ARCHIVE_NEXT);}).active=view.archive().more();y+=21;
        }
        boolean ready=choice!=null && choice.equals(activeChannel());
        if(view.diskSize()==0)y=paragraph(y,tr("install_storage"));
        else if(sensors.isEmpty())y=paragraph(y,tr(logging?"connect_log_sensor":archiveSearch.isBlank()?"no_chart_sources":"no_matching_logs"));
        else if(ready && logging){
            boolean running=view.interval()>0,paused=running && view.archive().paused();
            propertyLabel(8,y,tr(running?(paused?"recording_paused":"recording_every"):"not_recorded",duration(view.interval())));y+=14;
            if(running && !paused){
                button(8,y,108,tr("view_schedule"),()->{selectedLog=pickedSource;sourceMode=null;resetScroll();rebuildWidgets();});y+=21;
            }else if(connected!=null && connected.inputs().contains(pickedSource.input()) && (!running || paused)){
                if(!running){
                    propertyLabel(125,y+4,tr("table.interval"));
                    dropdown(132+font.width(tr("table.interval")),y,72,"record_interval",intervals(),sourceInterval,"",v->duration(v),v->{sourceInterval=v;rebuildWidgets();});
                }
                button(8,y,112,tr(paused?"resume":"start_recording"),()->{
                    send(paused?Action.LOG_PAUSE:Action.HISTORY_RECORD,pickedSource.device(),paused?0:sourceInterval,"",new byte[0]);
                    selectedLog=pickedSource;sourceMode=null;resetScroll();rebuildWidgets();
                });y+=21;
            }
        }
        if(sourceMode!=SourceMode.LOG){
            button(8,y,100,tr(sourceMode==SourceMode.NEW_CHART?"create_chart":"add_series"),this::commitSource)
                    .active=ready && view.diskSize()>0 && (view.interval()>0 || view.archive().selectedStored()) && !awaitingChart;
        }
        button(sourceMode==SourceMode.LOG?8:112,y,55,tr("cancel"),this::cancelSource);y+=22;
        endBody(y,h-16);
    }
    private void commitSource(){
        var chart=chartDraft;var key=pickedSource;
        if(awaitingChart || key==null || chart==null || !key.equals(activeChannel()))return;
        var lines=new ArrayList<>(chart.series());
        if(lines.stream().anyMatch(line->line.key().equals(key))){showValidation(App.ANALYTICS,"already_plotted");return;}
        if(lines.size()>=limits().series()){showValidation(App.ANALYTICS,"chart_limit");return;}
        String units=net.sprocketgames.mainframe.hardware.ControlRoomLibrary.units(key);
        var match=lines.stream().filter(line->net.sprocketgames.mainframe.hardware.ControlRoomLibrary.units(line.key()).equals(units)).findFirst();
        boolean right=match.map(Series::right).orElseGet(()->lines.stream().anyMatch(line->!line.right()));
        if(match.isEmpty() && right && lines.stream().anyMatch(Series::right)){showValidation(App.ANALYTICS,"invalid_chart");return;}
        lines.add(new Series(key,right,DesktopColourPicker.seriesColour(lines.size())));
        var updated=new Chart(chart.id(),chart.revision(),sourceMode==SourceMode.NEW_CHART?fitName(measurementName(key)):chart.name(),
                chart.style(),lines,chart.ticks(),chart.left(),chart.right());
        if(addingToInspector){chartDraft=updated;propertiesSeries=lines.size()-1;sourceMode=null;addingToInspector=false;resetScroll();request(Action.REFRESH);rebuildWidgets();}
        else saveChart(updated);
    }
    private void saveChart(Chart chart){
        if(awaitingChart || axisInvalid){rebuildWidgets();return;}
        awaitingChart=true;localError="";
        send(Action.CHART_SAVE,chart.id(),0,"",BOARD_JSON.toJson(chart).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    private int chartToolsY(){return w<375?64:43;}
    private int chartGraphY(){return chartDraft!=null?60:chartToolsY()+36;}
    private int chartGraphEnd(){return chartDraft!=null?chartGraphY()+chartPreviewHeight():h-(exactPoints.isEmpty()?42:62);}
    private String rangeDuration(long ticks){
        if(timeUnit==TimeUnit.TICKS)return tr("ticks",ticks);
        long seconds=Math.max(1,Math.round(ticks/20.0));
        if(seconds%3600==0)return tr("range_hours",seconds/3600);
        if(seconds%60==0)return tr("range_minutes",seconds/60);
        return tr("short_seconds",seconds);
    }
    private String legendLabel(int index,Series line){
        return index<legendLabels.size()?legendLabels.get(index):measurementName(line.key());
    }
    private void charts(){
        var plot=view.plot();if(plot==null)return;
        var chart=chartDraft==null?plot.chart():chartDraft;
        if(chartDraft!=null){legendLabels=chart.series().stream().map(l->measurementName(l.key())).toList();chartInspector(chart);return;}
        if(rangeEditor && chart!=null){customRangeForm();return;}
        var saved=plot.chart();
        legendLabels=saved==null?List.of():saved.series().stream().map(l->measurementName(l.key())).toList();
        int tools=chartToolsY();
        var current=plot.charts().stream().filter(k->chart!=null && k.id().equals(chart.id())).findFirst().orElse(null);
        int pick=Math.min(160,tools==43?w-232:w-95);
        dropdown(7,43,pick,"saved_charts",plot.charts(),current,tr("choose_chart"),k->k.name(),k->{
            chartDraft=null;rangeEditor=false;periodStats=false;resetScroll();send(Action.CHART_SELECT,k.id(),0,"",new byte[0]);
        });
        button(10+pick,43,64,tr("new_chart"),()->openSource(SourceMode.NEW_CHART,null));
        if(chart==null){propertyLabel(8,72,tr("empty_charts"));return;}
        int actionX=tools==43?77+pick:7;
        button(actionX,tools,70,tr("add_series"),()->openSource(SourceMode.ADD_SERIES,chart));
        button(actionX+73,tools,74,tr("properties"),()->{
            chartDraft=chart;propertiesSeries=0;chartTab="chart_tab";axisRight=false;readAxis();
            rangeEditor=false;periodStats=false;resetScroll();rebuildWidgets();
        });
        if(!periodStats && chart.series().size()>4)dropdown(7,chartGraphY()-18,Math.min(228,w-15),"legend",chart.series(),null,tr("series_total",chart.series().size()),l->seriesName(l.key(),"")+" · "+tr(l.right()?"right_axis":"left_axis"),l->{propertiesSeries=chart.series().indexOf(l);chartDraft=chart;chartTab="series_label";axisRight=l.right();readAxis();resetScroll();rebuildWidgets();});
        if(periodStats){chartStatistics(chart,plot);return;}
        if(!exactPoints.isEmpty()){
            var observation=exactPoints.get(Math.min(detailLine,exactPoints.size()-1));
            String text=elapsedLabel(observation.available()?observation.observed():observation.tick())+"  "+
                    (observation.available()?chart.series().get(Math.min(exactSeries,chart.series().size()-1)).key().input().format(observation.value()):tr("unavailable"));
            button(8,h-43,w-47,text,()->{detailLine=(detailLine+1)%exactPoints.size();rebuildWidgets();});
            button(w-36,h-43,28,"×",()->{exactPoints=List.of();send(Action.CHART_DETAILS,chart.id(),-1,"",new byte[0]);rebuildWidgets();});
        }
        long span=Math.max(20,plot.to()-plot.from());int y=h-22;
        dropdown(7,y,92,"time_range",List.of(200,1200,6000,24000,168000,0,-1,-2),null,tr("time_span",rangeDuration(span)),
                v->v>0?rangeDuration(v):tr(v==0?"custom_range":v==-1?"zoom_in":"zoom_out"),v->{
            if(v==0){rangeStart=elapsedInput(plot.from());rangeEnd=elapsedInput(plot.to());rangeEditor=true;resetScroll();rebuildWidgets();}
            else range(plot.to(),v>0?v:v==-1?Math.max(20,span/2):Math.min(24000000,span*2));
        });
        button(105,y,44,tr("earlier"),()->range(Math.max(1,plot.to()-span/2),span));
        button(151,y,40,tr("later"),()->range(plot.to()+span/2,span));
        button(197,y,34,tr("follow"),()->range(-1,chart.ticks()));
        button(w-75,y,68,tr("statistics"),()->{periodStats=true;analyticsPan=0;resetScroll();rebuildWidgets();});
    }
    private int chartBudget(){return Math.max(12,h-chartGraphY()-63);}
    private int chartPreviewHeight(){
        int room=chartBudget();
        return chartCollapsed?room:clampCanvasHeight(Math.round(room*windows.get(app).canvasShare/1000f),room);
    }
    private void chartInspector(Chart chart){
        int tabs=chartGraphEnd()+13+DIVIDER_HEIGHT,x=7;
        for(String key:List.of("chart_tab","series_label","axes_tab")){
            String label=tr(key);int width=font.width(label)+14;
            row(x,tabs,width,label,chartTab.equals(key),()->{if(!axisInvalid){chartTab=key;resetScroll();rebuildWidgets();}});x+=width+2;
        }
        String toggle=tr(chartCollapsed?"show_properties":"hide_properties");int tw=font.width(toggle)+12;
        button(w-7-tw,tabs,tw,toggle,()->{chartCollapsed=!chartCollapsed;resetScroll();rebuildWidgets();});
        if(!chartCollapsed){
            int y=beginBody(tabs+20);
            y=switch(chartTab){
                case "series_label"->seriesInspector(chart,y);
                case "axes_tab"->axesInspector(y);
                default->chartSettings(chart,y);
            };
            boolean seriesTab=chartTab.equals("series_label");
            endBody(y,seriesTab?h-46:h-26);
            if(seriesTab){
                String add=tr("add_series");
                button(7,h-42,font.width(add)+16,add,()->openSource(SourceMode.ADD_SERIES,chart));
                rightAction(ActionTone.REMOVE,h-42,tr("remove_line"),()->{
                    var lines=new ArrayList<>(chartDraft.series());
                    lines.remove(propertiesSeries);
                    editChart(chartDraft.name(),chartDraft.style(),lines,chartDraft.ticks());rebuildWidgets();
                }).active=!chart.series().isEmpty();
            }
        }
        int foot=h-21;
        int save=font.width(tr("save"))+16,cancel=font.width(tr("cancel"))+16,del=font.width(tr("delete_chart_action"))+16;
        button(w-7-save,foot,save,tr("save"),()->saveChart(chartDraft)).active=!awaitingChart && !chart.series().isEmpty();
        button(w-10-save-cancel,foot,cancel,tr("cancel"),()->{chartDraft=null;axisInvalid=false;localError="";resetScroll();rebuildWidgets();});
        button(ActionTone.DELETE,w-13-save-cancel-del,foot,del,tr("delete_chart_action"),()->confirm(ActionTone.DELETE,"delete_chart_action",tr("delete_chart"),chart.name(),()->{
            chartDraft=null;send(Action.CHART_DELETE,chart.id(),0,Long.toString(chart.revision()),new byte[0]);})).active=chart.revision()>0;
        button(7,foot,font.width(tr("duplicate_chart"))+16,tr("duplicate_chart"),()->{
            chartDraft=new Chart(UUID.randomUUID(),0,fitName(chart.name()+" 2"),chart.style(),chart.series(),chart.ticks(),chart.left(),chart.right());rebuildWidgets();
        }).active=chart.revision()>0 && !axisInvalid;
    }
    private int chartSettings(Chart chart,int y){
        int col=(w-32)/2,right=12+col;
        int lx=8+font.width(tr("plot_style"))+8,rx=right+font.width(tr("default_range"))+8;
        propertyLabel(8,y+4,tr("name"));var box=field(lx,y,Math.min(210,w-lx-24),tr("name"),chart.name());
        box.setResponder(name->{if(!name.isBlank())editChart(name,chartDraft.style(),chartDraft.series(),chartDraft.ticks());});field=box;y+=21;
        propertyLabel(8,y+4,tr("plot_style"));propertyLabel(right,y+4,tr("default_range"));
        dropdown(lx,y,Math.min(132,right-lx-8),"plot_style",List.of(PlotStyle.values()),chart.style(),"",k->tr("plot."+k.name().toLowerCase(java.util.Locale.ROOT)),k->{editChart(chartDraft.name(),k,chartDraft.series(),chartDraft.ticks());rebuildWidgets();});
        dropdown(rx,y,Math.min(132,w-rx-17),"plot_range",List.of(200,1200,6000,24000,168000),chart.ticks(),"",v->rangeDuration(v),v->{editChart(chartDraft.name(),chartDraft.style(),chartDraft.series(),v);rebuildWidgets();});
        return y+21;
    }
    private int seriesInspector(Chart chart,int y){
        int ax=w-94;
        propertyLabel(32,y,tr("source_measurement"));propertyLabel(ax,y,tr("axis"));y+=12;
        propertiesSeries=Math.clamp(propertiesSeries,0,Math.max(0,chart.series().size()-1));
        for(int i=0;i<chart.series().size();i++){
            int index=i;var line=chart.series().get(i);
            if(y>=bodyStart && y+16<=h-46){
                swatch(8,y,tr("line_colour"),line.color(),false,colour->setChartLine(index,line.right(),colour));
                row(40,y,ax-44,fit(seriesName(line.key(),""),ax-55),i==propertiesSeries,()->{propertiesSeries=index;rebuildWidgets();});
                dropdown(ax,y,w-12-ax,"series_axis_"+index,List.of(false,true),line.right(),"",
                        v->tr(v?"right_axis":"left_axis"),v->{propertiesSeries=index;setChartLine(index,v,line.color());});
            }
            y+=17;
        }
        return y;
    }
    private void setChartLine(int index,boolean right,int colour){
        var lines=new ArrayList<>(chartDraft.series());var line=lines.get(index);
        if(lines.stream().anyMatch(other->!other.key().equals(line.key()) && other.right()==right &&
                !net.sprocketgames.mainframe.hardware.ControlRoomLibrary.units(other.key()).equals(net.sprocketgames.mainframe.hardware.ControlRoomLibrary.units(line.key())))){
            showValidation(App.ANALYTICS,"invalid_chart");rebuildWidgets();return;
        }
        lines.set(index,new Series(line.key(),right,colour));editChart(chartDraft.name(),chartDraft.style(),lines,chartDraft.ticks());
        localError="";rebuildWidgets();
    }
    private int axesInspector(int y){
        int right=12+(w-32)/2;
        propertyLabel(8,y+4,tr("edit_axis"));
        dropdown(16+font.width(tr("edit_axis")),y,90,"axis_side",List.of(false,true),axisRight,"",v->tr(v?"right_axis":"left_axis"),v->{if(!axisInvalid){axisRight=v;readAxis();rebuildWidgets();}});
        check(right,y,Math.min(145,w-right-12),tr("auto_scale"),!manualAxis,()->{
            manualAxis=!manualAxis;if(manualAxis && axisLow.isBlank()){axisLow="0";axisHigh="100";}applyAxis();rebuildWidgets();});y+=20;
        if(manualAxis){
            axisField(8,y,Math.min(135,right-14),"axis_low",axisLow,v->{axisLow=v;applyAxis();});
            axisField(right,y,Math.min(135,w-right-20),"axis_high",axisHigh,v->{axisHigh=v;applyAxis();});y+=21;
        }
        check(8,y,134,tr("reference_line"),referenceLine,()->{
            referenceLine=!referenceLine;if(referenceLine && axisThreshold.isBlank())axisThreshold="0";applyAxis();rebuildWidgets();});y+=20;
        if(referenceLine){
            axisField(8,y,Math.min(150,right-14),"axis_reference",axisThreshold,v->{axisThreshold=v;applyAxis();});
            axisField(right,y,Math.min(210,w-right-20),"reference_name",axisLabel,v->{axisLabel=v;applyAxis();});y+=21;
        }
        return y;
    }
    private static String averageValue(StarterRule.Input input,double average){
        var format=java.text.NumberFormat.getNumberInstance(java.util.Locale.ROOT);format.setMaximumFractionDigits(2);
        return format.format(average/(input.percentage()?100:1))+(input.percentage()?"%":"");
    }
    private record PeriodSummary(Channel key,String label,long count,long min,long max,double average){}
    private void chartStatistics(Chart chart,StationView.Plot plot){
        int y=chartToolsY()+22;
        button(7,y,48,tr("back"),()->{periodStats=false;analyticsPan=0;resetScroll();rebuildWidgets();});
        propertyLabel(61,y+4,fit(tr("chart_period",elapsedLabel(plot.from()),elapsedLabel(plot.to())),w-73));y+=21;
        var totals=new ArrayList<PeriodSummary>();
        for(int i=0;i<chart.series().size();i++){
            var line=chart.series().get(i);
            long count=0,minimum=Long.MAX_VALUE,maximum=Long.MIN_VALUE;double sum=0;
            if(i<plot.series().size())for(var bucket:plot.series().get(i)){
                if(bucket.count()==0)continue;
                minimum=Math.min(minimum,bucket.min());maximum=Math.max(maximum,bucket.max());
                count+=bucket.count();sum+=bucket.mean()*bucket.count();
            }
            totals.add(new PeriodSummary(line.key(),measurementName(line.key()),count,minimum,maximum,count==0?0:sum/count));
        }
        java.util.Comparator<PeriodSummary> order=switch(statsSort){
            case "readings"->java.util.Comparator.comparingLong(PeriodSummary::count);
            case "minimum"->java.util.Comparator.comparingLong(PeriodSummary::min);
            case "maximum"->java.util.Comparator.comparingLong(PeriodSummary::max);
            case "average"->java.util.Comparator.comparingDouble(PeriodSummary::average);
            default->java.util.Comparator.comparing(PeriodSummary::label,String.CASE_INSENSITIVE_ORDER);
        };
        totals.sort(orderedSummaries(order));
        var columns=new ArrayList<DesktopTable.Column>();
        for(String key:List.of("measurement","minimum","maximum","average","readings")){
            String title=tr("table."+key)+(statsSort.equals(key)?statsDescending?" ↓":" ↑":"");
            columns.add(new DesktopTable.Column(key,title,key.equals("measurement")?106:55,!key.equals("measurement")));
        }
        var lines=new ArrayList<DesktopTable.Row<Channel>>();
        for(var summary:totals){
            var input=summary.key.input();
            String avg=summary.count==0?"":averageValue(input,summary.average);
            String min=summary.count==0?"":input.percentage()?input.format(summary.min):number(summary.min);
            String max=summary.count==0?"":input.percentage()?input.format(summary.max):number(summary.max);
            var values=List.of(summary.label,min,max,avg,number(summary.count));
            lines.add(new DesktopTable.Row<>(summary.key,values,0,"",DesktopPalette.TEXT,seriesName(summary.key,"")+" · "+String.join(" / ",values.subList(1,values.size()))));
        }
        setAnalyticsTable(y,h-10,columns,lines);
    }
    private java.util.Comparator<PeriodSummary> orderedSummaries(java.util.Comparator<PeriodSummary> order){
        return java.util.Comparator.comparing((PeriodSummary row)->row.count==0).thenComparing(statsDescending?order.reversed():order);
    }
    private void customRangeForm(){
        int y=beginBody(47),foot=h-21;
        windows.get(app).labels.add(new Label(8,y,tr("custom_range"),positions.chrome.accent));
        y=paragraph(y+16,tr("range_help"));
        int width=Math.min(130,(w-36)/2);
        rangeInput(8,y,width,"range_from",rangeStart,v->rangeStart=v);
        rangeInput(16+width,y,width,"range_until",rangeEnd,v->rangeEnd=v);
        endBody(y+33,foot-7);

        int apply=font.width(tr("apply"))+16,cancel=font.width(tr("cancel"))+16;
        button(w-7-apply,foot,apply,tr("apply"),()->{
            try{
                long from=parseElapsed(rangeStart),to=parseElapsed(rangeEnd);
                if(to<=from || to-from>24000000 || to-from<20)throw new IllegalArgumentException();
                closeCustomRange();range(to,to-from);rebuildWidgets();
            }catch(IllegalArgumentException | ArithmeticException invalid){showValidation(App.ANALYTICS,"range_invalid");rebuildWidgets();}
        });
        button(w-11-apply-cancel,foot,cancel,tr("cancel"),()->{closeCustomRange();rebuildWidgets();});
    }
    private void closeCustomRange(){
        rangeEditor=false;localError="";resetScroll();
    }
    private void rangeInput(int x,int y,int width,String key,String value,Consumer<String> edit){
        propertyLabel(x,y,tr(key));
        var box=field(x,y+11,width,tr(key),value);box.setResponder(edit);
        numberBoxes.put(new NumberKey(view.plot().chart().id(),-1,key,false),box);
    }
    private static String elapsedInput(long tick){
        long minutes=Math.floorMod(tick,24000)*1440/24000;
        return String.format(java.util.Locale.ROOT,"%d %02d:%02d",tick/24000+1,minutes/60,minutes%60);
    }
    private static long parseElapsed(String text){
        var fields=text.strip().split("[ :]+",-1);
        if(fields.length!=3)throw new IllegalArgumentException();
        long day=Long.parseLong(fields[0]);int hour=Integer.parseInt(fields[1]),minute=Integer.parseInt(fields[2]);
        if(day<1 || hour<0 || hour>23 || minute<0 || minute>59)throw new IllegalArgumentException();
        return Math.addExact(Math.multiplyExact(day-1,24000),Math.ceilDiv((hour*60+minute)*24000L,1440));
    }
    private void readAxis(){
        var axis=axisRight?chartDraft.right():chartDraft.left();
        manualAxis=!axis.automatic();referenceLine=axis.threshold()!=null;axisInvalid=false;
        var scale=axisPercent()?2:0;
        axisLow=axis.automatic()?"":java.math.BigDecimal.valueOf(axis.low(),scale).stripTrailingZeros().toPlainString();
        axisHigh=axis.automatic()?"":java.math.BigDecimal.valueOf(axis.high(),scale).stripTrailingZeros().toPlainString();
        axisLabel=axis.label();axisThreshold=axis.threshold()==null?"":java.math.BigDecimal.valueOf(axis.threshold(),scale).stripTrailingZeros().toPlainString();
    }
    private boolean axisPercent(){return chartDraft.series().stream().anyMatch(s->s.right()==axisRight && s.key().input().percentage());}
    private void axisField(int x,int y,int width,String key,String value,Consumer<String> edit){
        String label=tr(key);
        int space=Math.min(font.width(label)+5,width-38);propertyLabel(x,y+4,fit(label,space));
        var box=field(x+space,y,width-space,label,value);box.setMaxLength(key.equals("reference_name")?40:22);box.setResponder(edit);
        numberBoxes.put(new NumberKey(chartDraft.id(),axisRight?1:0,key,false),box);
    }
    private void applyAxis(){
        try{
            int scale=axisPercent()?2:0;
            boolean automatic=!manualAxis;
            var axis=new net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Axis(automatic,
                    automatic?0:new java.math.BigDecimal(axisLow).movePointRight(scale).longValueExact(),
                    automatic?100:new java.math.BigDecimal(axisHigh).movePointRight(scale).longValueExact(),
                    !referenceLine?null:new java.math.BigDecimal(axisThreshold).movePointRight(scale).longValueExact(),axisLabel);
            chartDraft=new net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Chart(chartDraft.id(),chartDraft.revision(),chartDraft.name(),chartDraft.style(),
                    chartDraft.series(),chartDraft.ticks(),axisRight?chartDraft.left():axis,axisRight?axis:chartDraft.right());localError="";axisInvalid=false;
        }catch(IllegalArgumentException | ArithmeticException invalid){showValidation(App.ANALYTICS,"axis_invalid");axisInvalid=true;}
    }
    private void range(long end,long ticks){send(Action.CHART_RANGE,null,0,end+","+ticks,new byte[0]);}
    private void editChart(String name,net.sprocketgames.mainframe.hardware.ControlRoomLibrary.PlotStyle style,List<net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Series> lines,int ticks){
        chartDraft=new net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Chart(chartDraft.id(),chartDraft.revision(),name,style,lines,ticks,chartDraft.left(),chartDraft.right());
    }
    private StationView.Plot previewPlot;
    private net.sprocketgames.mainframe.hardware.ControlRoomLibrary.ChartFrame previewFrame;
    private net.sprocketgames.mainframe.hardware.ControlRoomLibrary.ChartFrame preview(StationView.Plot plot,Chart chart){
        if(plot==previewPlot && previewFrame!=null && previewFrame.chart()==chart)return previewFrame;
        var data=plot.series();
        if(chart!=plot.chart()){
            var byKey=new java.util.HashMap<Channel,List<net.sprocketgames.mainframe.core.RecordingPool.Bucket>>();
            for(int i=0;i<Math.min(data.size(),plot.chart().series().size());i++)byKey.put(plot.chart().series().get(i).key(),data.get(i));
            data=chart.series().stream().map(line->byKey.getOrDefault(line.key(),List.of())).toList();
        }
        previewPlot=plot;
        return previewFrame=new net.sprocketgames.mainframe.hardware.ControlRoomLibrary.ChartFrame(chart,plot.from(),plot.to(),data,plot.state());
    }
    private void drawChart(Paint p){
        var plot=view.plot();if(plot==null || plot.chart()==null || sourceMode!=null || rangeEditor || periodStats)return;
        var chart=chartDraft==null?plot.chart():chartDraft;int x=left+12,y=top+chartGraphY(),bottom=top+chartGraphEnd(),ww=w-24,hh=Math.max(12,bottom-y);
        var frame=preview(plot,chart);
        var point=net.sprocketgames.mainframe.client.ChartPainter.draw(new DashboardPainter.Surface(){
            public void text(String s,int x,int y,int c){p.text(s,x,y,c);}
            public void rect(int x,int y,int w,int h,int c){p.rect(x,y,w,h,c);}
        },frame,x,y,ww,hh,focused==App.ANALYTICS && !launcher && openDropdown==null && confirmation==null?chartMouseX:-1,chartMouseY,true);
        if(chart.series().size()>4){
            String legend=tr("many_series",chart.series().size());
            int colour=DesktopPalette.MUTED;
            for(int i=0;point!=null && i<frame.series().size();i++){
                if(frame.series().get(i).stream().noneMatch(sample->sample==point))continue;
                var line=chart.series().get(i);
                legend=seriesName(line.key(),"");
                colour=line.color();break;
            }
            if(chartDraft!=null)p.text(fit(legend,w-16),left+8,top+chartGraphY()-13,colour);
        }else for(int j=0;j<chart.series().size();j++){
            var line=chart.series().get(j);int width=(w-16)/chart.series().size();
            int lx=left+8+j*width,ly=top+chartGraphY()-13;
            p.rect(lx,ly+2,5,5,line.color());p.text(line.right()?"R":"L",lx+8,ly,DesktopPalette.MUTED);
            p.text(fit(legendLabel(j,line),width-22),lx+18,ly,DesktopPalette.TEXT);
        }
        hoveredReadings=null;
        if(focused==App.ANALYTICS && !launcher && openDropdown==null && confirmation==null){
            hoveredReadings=net.sprocketgames.mainframe.client.ChartPainter.probe(frame,ww,hh,chartMouseX-x,chartMouseY-y);
            if(hoveredReadings!=null && hoveredReadings!=formattedProbe){
                formattedProbe=hoveredReadings;
                var tip=new StringBuilder(elapsedLabel(hoveredReadings.tick()));
                for(int i=0;i<hoveredReadings.samples().size();i++){
                    var b=hoveredReadings.samples().get(i);var line=chart.series().get(i);
                    tip.append("\n").append(legendLabel(i,line)).append("  ");
                    if(b==null){tip.append(tr("no_sample"));continue;}
                    var input=line.key().input();String units=net.sprocketgames.mainframe.hardware.ControlRoomLibrary.units(line.key());
                    String value=b.count()==1?input.format(b.min()):averageValue(input,b.mean());
                    if(!input.percentage())value+=" "+units;
                    tip.append(b.count()>1?tr("average_of",value,b.count()):value);
                }
                int other=chart.series().size()-hoveredReadings.samples().size();
                if(other>0)tip.append("\n").append(tr("more_series",other));
                hoverText=tip.toString();chartTip=null;
            }
        }
        String axisTitle=fit(tr("world_age_axis"),ww);
        p.text(axisTitle,x+(ww-font.width(axisTitle))/2,bottom+2,DesktopPalette.MUTED);
        if(chart.series().isEmpty())p.text(tr("add_series"),x+4,y+5,DesktopPalette.MUTED);
    }
    private static String elapsedLabel(long tick){
        long minutes=Math.floorMod(tick,24000)*1440/24000;
        return tr("elapsed_time",tick/24000+1,String.format(java.util.Locale.ROOT,"%02d:%02d",minutes/60,minutes%60));
    }
    private String seriesName(net.sprocketgames.mainframe.core.HistoryLog.Channel key,String name){
        return sensorName(key,name==null?"":name)+" · "+measurementName(key);
    }
    private void selectArchive(net.sprocketgames.mainframe.core.HistoryLog.Channel key){
        send(Action.ARCHIVE_SELECT,key.device(),key.input().ordinal(),key.resource(),new byte[0]);
    }
    private Board displayedBoard(){
        return boardDraft==null?view.dashboard():boardDraft;
    }
    private void monitor(){
        var board=displayedBoard();
        if(boardDraft==null){
            var choices=view.boards();
            var current=choices.stream().filter(d->board!=null && d.id().equals(board.id())).findFirst().orElse(null);
            int create=font.width(tr("new_board"))+16,edit=font.width(tr("edit_board"))+16;
            int duplicate=font.width(tr("duplicate_board"))+16;
            boolean stacked=board!=null && monitorFooterWrap();
            int selector=Math.min(w-create-21,Math.max(98,Math.min(178,current==null?0:font.width(current.name())+24)));
            if(stacked){create=Math.max(create,duplicate);selector=edit;}
            dropdown(7,24,selector,"dashboards",choices,current,tr("choose_board"),d->d.name(),
                    d->send(Action.BOARD_SELECT,d.id(),0,"",new byte[0]));
            button(w-7-create,24,create,tr("new_board"),this::newBoard);
            if(board!=null){
                int y=h-23,editY=stacked?y-19:y;
                button(7,editY,edit,tr("edit_board"),()->{boardDraftBase=board;boardDraft=board;resetBoardEditor();request(Action.REFRESH);rebuildWidgets();});
                button(stacked?w-7-create:11+edit,editY,stacked?create:duplicate,tr("duplicate_board"),()->{
                    boardDraftBase=null;
                    boardDraft=new Board(UUID.randomUUID(),0,fitName(board.name()+" 2"),board.width(),board.height(),board.background(),board.accent(),board.widgets(),board.skin(),board.snapToGrid());
                    resetBoardEditor();rebuildWidgets();
                });
                rightAction(ActionTone.DELETE,y,tr("delete"),()->confirm(ActionTone.DELETE,"delete",tr("delete_board"),board.name(),
                        ()->send(Action.BOARD_DELETE,board.id(),0,Long.toString(board.revision()),new byte[0])));
            }
        }else{
            var nameBox=field(7,23,Math.max(68,w-125),tr("name"),board.name());
            nameBox.setResponder(name->{if(!name.isBlank())boardDraft=boardDraft.edit(name,boardDraft.width(),boardDraft.height(),boardDraft.widgets());});
            field=nameBox;
            button(w-114,23,52,tr("save"),()->{
                if(!widgetNumberError.isEmpty())return;
                if(!invalidBoardFields.isEmpty()){showValidation(App.MONITOR,"board_fields_invalid");rebuildWidgets();return;}
                var data=BOARD_JSON.toJson(boardDraft).getBytes(java.nio.charset.StandardCharsets.UTF_8);
                if(data.length>net.sprocketgames.mainframe.runtime.ControlRoomLimits.BOARD_BYTES){
                    showValidation(App.MONITOR,"dashboard_size");rebuildWidgets();return;
                }
                awaitingBoard=true;send(Action.BOARD_SAVE,boardDraft.id(),0,"",data);
            });
            button(w-59,23,52,tr("cancel"),()->{boardDraft=null;boardDraftBase=null;resetBoardEditor();request(Action.REFRESH);rebuildWidgets();});
            editorToolbar();
            int tabsY=boardTop()+boardHeight()+(propertiesCollapsed?3:DIVIDER_HEIGHT);
            var dashboard=tr("dashboard");var widget=tr("widget_tab");
            int first=font.width(dashboard)+14,second=font.width(widget)+14;
            row(7,tabsY,first,dashboard,!widgetTab,()->propertiesTab(false));
            widgetPropertiesTab=row(9+first,tabsY,second,widget,widgetTab,()->propertiesTab(true));
            widgetPropertiesTab.active=selectedWidget>=0;
            String toggle=tr(propertiesCollapsed?"show_properties":"hide_properties");
            int toggleWidth=Math.min(w-22-first-second,font.width(toggle)+10);
            button(w-7-toggleWidth,tabsY,toggleWidth,toggle,()->{propertiesCollapsed=!propertiesCollapsed;rebuildWidgets();});
            if(!propertiesCollapsed){
                if(widgetTab && selectedWidget>=0)widgetProperties(board,currentWidget(),tabsY+21);
                else dashboardProperties(board,tabsY+21);
            }
        }
    }
    private void resetBoardEditor(){
        invalidBoardFields.clear();localError="";propertiesCollapsed=false;selectWidget(-1);
    }
    private void propertiesTab(boolean widget){
        if(widgetTab!=widget){widgetTab=widget;resetScroll();}
        rebuildWidgets();
    }
    private int check(int x,int y,int maxWidth,String text,boolean checked,Runnable toggle){
        int width=Math.min(maxWidth,font.width(text)+16);
        var button=button(x,y,width,text,toggle);
        if(button!=null)checks.put(button,checked);
        return width;
    }
    private void swatch(int x,int y,String title,int colour,boolean inherit,Consumer<Integer> change){
        var b=button(x,y,28,title,()->{
            colourPicker=new DesktopColourPicker(title,colour,inherit,value->{colourPicker=null;change.accept(value);rebuildWidgets();},
                    ()->{colourPicker=null;rebuildWidgets();});
            rebuildWidgets();
        });
        swatches.put(b,colour);
    }
    private void editorToolbar(){
        int y=43;
        int zoomWidth=font.width("500%")+6,zoomStart=w-7-zoomWidth-32;
        int slot=(zoomStart-14)/3;
        int add=Math.min(slot+5,font.width(tr("add_widget"))+22);
        int duplicate=Math.min(slot,font.width(tr("duplicate"))+10);

        dropdown(7,y,add,"add_widget",WIDGET_KINDS,null,tr("add_widget"),k->tr("widget."+k.name().toLowerCase(java.util.Locale.ROOT)),kind->addWidgetToBoard(kind,false));
        button(9+add,y,duplicate,tr("duplicate"),()->addWidgetToBoard(currentWidget().kind(),true)).active=selectedWidget>=0;
        rightAction(ActionTone.REMOVE,h-21,tr("remove"),()->{
            var widgets=new ArrayList<>(boardDraft.widgets());widgets.remove(selectedWidget);
            boardDraft=boardDraft.edit(boardDraft.name(),boardDraft.width(),boardDraft.height(),widgets);
            selectWidget(-1);rebuildWidgets();
        }).active=selectedWidget>=0;
        var win=windows.get(app);
        button(zoomStart,y,16,"−",()->zoomBoard(-1,left+w/2.0,top+boardTop()+boardHeight()/2.0)).active=win.boardZoom>.5f;
        String percent=Math.round(win.boardZoom*100)+"%";
        win.labels.add(new Label(zoomStart+16+(zoomWidth-font.width(percent))/2,y+4,percent));
        button(w-23,y,16,"+",()->zoomBoard(1,left+w/2.0,top+boardTop()+boardHeight()/2.0)).active=win.boardZoom<5;
    }
    private void addWidgetToBoard(Kind kind,boolean duplicate){
        if(boardDraft.widgets().size()>=limits().widgets()){showValidation(App.MONITOR,"dashboard_limit");rebuildWidgets();return;}
        var widgets=new ArrayList<>(boardDraft.widgets());
        int shift=GRID*(1+widgets.size()%4);
        var widget=duplicate?currentWidget():new Widget(kind,0,0,Math.max(80,net.sprocketgames.mainframe.hardware.ControlRoomLibrary.minWidth(kind)),kind==Kind.TEXT?18:Math.max(42,net.sprocketgames.mainframe.hardware.ControlRoomLibrary.minHeight(kind)),"",null,null,"",0,100);
        int x=duplicate?widget.x()+GRID:shift,y=duplicate?widget.y()+GRID:shift;
        widgets.add(widget.bounds(Math.min(boardDraft.width()-widget.width(),x),Math.min(boardDraft.height()-widget.height(),y),widget.width(),widget.height()));
        boardDraft=boardDraft.edit(boardDraft.name(),boardDraft.width(),boardDraft.height(),widgets);
        selectWidget(widgets.size()-1);rebuildWidgets();
    }
    private void dashboardProperties(Board board,int topY){
        int y=beginBody(topY),half=(w-33)/2,right=11+half;
        y=heading(y,tr("board_layout"));
        propertyLabel(8,y+4,tr("dimensions"));
        int dx=Math.max(80,font.width(tr("dimensions"))+14);
        dimensionField(board,dx,y,42,true);propertyLabel(dx+46,y+4,"×");dimensionField(board,dx+57,y,42,false);y+=19;
        check(8,y,half,tr("grid_snap"),board.snapToGrid(),()->{
            var b=boardDraft;boardDraft=new Board(b.id(),b.revision(),b.name(),b.width(),b.height(),b.background(),b.accent(),b.widgets(),b.skin(),!b.snapToGrid());
            rebuildWidgets();
        });
        dropdown(right,y,Math.min(130,half),"board_template",List.of("blank","computer","energy","stock","machine"),null,tr("template"),v->tr("template."+v),v->{
            Runnable apply=()->{boardDraft=DashboardTemplates.apply(v,boardDraft);resetBoardEditor();rebuildWidgets();};
            if(boardDraft.widgets().isEmpty())apply.run();else confirm(ActionTone.DELETE,"replace",tr("replace_widgets"),boardDraft.name(),apply);
        });
        y+=19;y=heading(y,tr("appearance"));
        propertyLabel(8,y,tr("dashboard_palette"));propertyLabel(right,y,tr("widget_style_label"));y+=11;
        dropdown(8,y,half,"dashboard_palette",List.of(Scheme.values()),board.skin().scheme(),"",
                scheme->tr("scheme."+scheme.name().toLowerCase(java.util.Locale.ROOT)),scheme->{
                    boardDraft=scheme.apply(boardDraft);rebuildWidgets();
                });
        dropdown(right,y,half,"widgets_style",List.of("framed","borderless","clear"),board.skin().transparent()?"clear":board.skin().border()?"framed":"borderless","",
                value->tr("widgets_style."+value),value->{var skin=boardDraft.skin();setBoardAppearance(boardDraft.background(),boardDraft.accent(),new net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Skin(
                        skin.text(),skin.heading(),skin.widget(),value.equals("clear"),value.equals("framed"),skin.scheme()));rebuildWidgets();});
        y+=19;
        boardColour(board,8,y,half,"background",board.background());boardColour(board,right,y,half,"text",board.skin().text());y+=18;
        boardColour(board,8,y,half,"heading",board.skin().heading());boardColour(board,right,y,half,"widget",board.skin().widget());y+=18;
        boardColour(board,8,y,half,"accent",board.accent());endBody(y+18,h-26);
    }
    private void setBoardAppearance(int bg,int accent,net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Skin skin){
        var b=boardDraft;boardDraft=new Board(b.id(),b.revision(),b.name(),b.width(),b.height(),bg,accent,b.widgets(),skin,b.snapToGrid());
    }
    private void boardColour(Board board,int x,int y,int width,String part,int colour){
        var key="colour_"+part;
        int swatchX=x+Math.min(width-28,90);
        propertyLabel(x,y+4,fit(tr(key),swatchX-x-2));
        swatch(swatchX,y,tr(key),colour,false,rgb->{
            var b=boardDraft;var skin=b.skin();
            setBoardAppearance(part.equals("background")?rgb:b.background(),part.equals("accent")?rgb:b.accent(),new net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Skin(
                    part.equals("text")?rgb:skin.text(),part.equals("heading")?rgb:skin.heading(),part.equals("widget")?rgb:skin.widget(),skin.transparent(),skin.border()));
        });
    }
    private void validBoardField(String key){
        invalidBoardFields.remove(key);
        if(invalidBoardFields.isEmpty() && localError.equals(tr("board_fields_invalid")))localError="";
    }
    private void dimensionField(Board board,int x,int y,int width,boolean horizontal){
        String key=horizontal?"board_width":"board_height";
        var input=field(x,y,width,tr(key),invalidBoardFields.getOrDefault(key,Integer.toString(horizontal?board.width():board.height())));
        numberBoxes.put(new NumberKey(board.id(),-1,key,false),input);
        input.setResponder(text->{
            var b=boardDraft;
            try{
                int value=Integer.parseInt(text);
                int minimum=horizontal?120:64,maximum=horizontal?limits().canvasWidth():limits().canvasHeight();
                for(var widget:b.widgets())minimum=Math.max(minimum,horizontal?widget.x()+widget.width():widget.y()+widget.height());
                if(value<minimum || value>Math.max(maximum,horizontal?b.width():b.height())){invalidBoardFields.put(key,text);return;}
                validBoardField(key);boardDraft=b.edit(b.name(),horizontal?value:b.width(),horizontal?b.height():value,b.widgets());
            }catch(NumberFormatException invalid){invalidBoardFields.put(key,text);}
        });
    }
    private void selectWidget(int index){
        if(selectedWidget!=index || index<0){
            widgetTab=index>=0;settingsFor=-1;
            widgetNumberError="";
            var window=windows.get(App.MONITOR);
            if(window!=null)window.offset=0;
        }
        selectedWidget=index;
    }
    private void propertyLabel(int x,int y,String text){
        windows.get(app).labels.add(new Label(x,y,text,DesktopPalette.MUTED));
    }
    private void widgetField(Board board,int x,int y,int width,String key,String value,Consumer<String> edit){
        var input=field(x,y,width,tr(key),value);input.setResponder(edit);
        numberBoxes.put(new NumberKey(board.id(),selectedWidget,key,false),input);
    }
    private static int widgetScale(Widget widget){
        return widget.percentage()?2:0;
    }
    static Widget bindSensor(Widget widget,StationView.Device device){
        var previous=widget.source();
        var hint=widget.format().hint();
        var input=device.inputs().getFirst();
        String resource="";
        if(previous!=null && device.inputs().contains(previous.input())){
            input=previous.input();
            resource=previous.resource();
        }else if(hint!=null && device.inputs().contains(hint.input())){
            input=hint.input();
            resource=hint.resource();
        }
        return widget.bind(new net.sprocketgames.mainframe.core.HistoryLog.Channel(device.id(),input,resource),null);
    }
    private static String widgetMeasurement(Widget widget,StarterRule.Input input){
        var hint=widget.format().hint();
        if(hint!=null && hint.usedCapacity() && hint.input()==input){
            return switch(input){
                case CPU_WORK -> tr("tile.cpu");
                case CPU_FREE_RULES -> tr("tile.memory");
                case CPU_FREE_STORAGE -> tr("tile.recording_used");
                default -> inputLabel(input);
            };
        }
        return inputLabel(input);
    }
    private static String widgetNumber(Long value,int scale){
        return value==null?"":java.math.BigDecimal.valueOf(value,scale).stripTrailingZeros().toPlainString();
    }
    private static long parseWidgetNumber(String value,int scale){
        String text=value.strip();
        if(scale==2 && text.endsWith("%"))text=text.substring(0,text.length()-1).strip();
        return new java.math.BigDecimal(text).movePointRight(scale).longValueExact();
    }
    private void applyWidgetNumbers(){
        var widget=boardDraft.widgets().get(selectedWidget);
        int scale=widgetScale(widget);
        String field="axis_low";
        try{
            long low=parseWidgetNumber(widgetLow,scale);
            field="axis_high";
            long high=parseWidgetNumber(widgetHigh,scale);
            if(low>=high){widgetValidation(tr("widget_range_invalid"));return;}
            field="warning_value_label";
            Long warning=widgetAmber.isBlank()?null:parseWidgetNumber(widgetAmber,scale);
            field="critical_value_label";
            Long critical=widgetRed.isBlank()?null:parseWidgetNumber(widgetRed,scale);
            setWidget(new Widget(widget.kind(),widget.x(),widget.y(),widget.width(),widget.height(),widget.title(),widget.source(),widget.output(),widget.icon(),
                    low,high,widget.holdTicks(),warning,critical,widget.format()));
            widgetValidation("");
            statusChanged=true;
        }catch(NumberFormatException | ArithmeticException invalid){
            widgetValidation(tr(scale==2?"widget_percentage_invalid":"widget_whole_number_invalid",tr(field)));
        }
    }
    private void widgetValidation(String message){
        if(!message.equals(widgetNumberError)){
            widgetNumberError=message;
            statusChanged=true;
        }
    }
    private enum ThresholdMode {
        LOW(false,false), HIGH(true,true), LOW_WARNING(false,true), HIGH_WARNING(true,false);
        final boolean warningAbove,criticalAbove;
        ThresholdMode(boolean warningAbove,boolean criticalAbove){
            this.warningAbove=warningAbove;this.criticalAbove=criticalAbove;
        }
        static ThresholdMode of(Widget widget){
            boolean warning=widget.format().has(WARN_ABOVE),critical=widget.format().has(CRITICAL_ABOVE);
            return warning?(critical?HIGH:HIGH_WARNING):(critical?LOW_WARNING:LOW);
        }
        Widget apply(Widget widget){
            var format=widget.format();
            if(format.has(WARN_ABOVE)!=warningAbove)format=format.toggle(WARN_ABOVE);
            if(format.has(CRITICAL_ABOVE)!=criticalAbove)format=format.toggle(CRITICAL_ABOVE);
            return widget.appearance(format);
        }
        String advisory(Widget widget){
            Long warning=widget.amberBelow(),critical=widget.redBelow();
            if(warning==null || critical==null)return "";
            if(warningAbove==criticalAbove)
                return (warningAbove?warning>=critical:warning<=critical)?tr("warning_hidden"):"";
            long above=warningAbove?warning:critical,below=warningAbove?critical:warning;
            if(above>=below)return "";
            return tr(above+1==below?"threshold_no_normal":"threshold_overlap");
        }
    }
    private void widgetProperties(Board board,Widget widget,int topY){
        int y=beginBody(topY),half=(w-33)/2;
        String kind=tr("widget."+widget.kind().name().toLowerCase(java.util.Locale.ROOT));
        y=heading(y,widget.title().isBlank()?kind:widget.title()+" · "+kind);
        int scale=widgetScale(widget);
        if(settingsFor!=selectedWidget){
            widgetLow=widgetNumber(widget.minimum(),scale);widgetHigh=widgetNumber(widget.maximum(),scale);
            widgetAmber=widgetNumber(widget.amberBelow(),scale);widgetRed=widgetNumber(widget.redBelow(),scale);
            settingsFor=selectedWidget;
        }
        propertyLabel(8,y+4,tr(widget.kind()==Kind.TEXT?"widget.text":"name"));
        widgetField(board,80,y,Math.min(180,w-103),widget.kind()==Kind.TEXT?"widget.text":"name",widget.title(),text->{
            var current=boardDraft.widgets().get(selectedWidget);
            setWidget(new Widget(current.kind(),current.x(),current.y(),current.width(),current.height(),text,current.source(),current.output(),current.icon(),
                    current.minimum(),current.maximum(),current.holdTicks(),current.amberBelow(),current.redBelow(),current.format()));
        });
        y+=19;
        boolean paired=w>=360;int cw=paired?(w-32)/2:w-30, labelWidth=Math.min(72,cw/2);
        int inputX=8+labelWidth,secondX=paired?11+cw:8;
        int optionWidth=Math.min(150,cw-labelWidth);
        if(widget.kind()!=Kind.TEXT)y=heading(y,tr("data_source"));
        if(widget.control()){
            propertyLabel(8,y+4,tr("actuator"));
            var options=view.devices().stream().filter(d->d.role().equals("actuator")).toList();
            dropdown(inputX,y,optionWidth,"widget_output",options,options.stream().filter(d->d.id().equals(widget.output())).findFirst().orElse(null),
                    tr("actuator"),this::name,d->updateWidget(currentWidget().bind(null,d.id())));
        }else if(widget.kind()==Kind.ICON){
            resourcePicker(8,y,w-30,"widget_icon",StarterRule.Input.ITEM_COUNT,widget.icon(),tr("choose_icon"),false,
                    id->{var live=currentWidget();updateWidget(new Widget(live.kind(),live.x(),live.y(),live.width(),live.height(),live.title(),null,null,id,live.minimum(),live.maximum(),live.holdTicks(),live.amberBelow(),live.redBelow(),live.format()));});
        }else if(widget.kind()==Kind.CHART){
            propertyLabel(8,y+4,tr("saved_chart_label"));
            var options=view.plot()==null?List.<net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Summary>of():view.plot().charts();
            dropdown(inputX,y,optionWidth,"widget_chart",options,options.stream().filter(d->d.id().equals(widget.output())).findFirst().orElse(null),tr("choose_chart"),
                    d->d.name(),d->updateWidget(currentWidget().bind(null,d.id())));
        }else if(widget.kind()!=Kind.TEXT){
            propertyLabel(8,y+4,tr("sensor"));
            var hint=widget.format().hint();
            var options=view.devices().stream().filter(d->!d.inputs().isEmpty()).toList();
            var current=options.stream().filter(d->widget.source()!=null && d.id().equals(widget.source().device())).findFirst().orElse(null);
            dropdown(inputX,y,optionWidth,"widget_source",options,current,tr("sensor"),this::name,d->{
                var live=currentWidget();
                updateWidget(bindSensor(live,d));
            });
            if(!paired)y+=19;
            propertyLabel(secondX,y+4,tr("measurement"));
            if(current!=null)dropdown(secondX+labelWidth,y,optionWidth,"widget_input",current.inputs(),widget.source().input(),"",input->widgetMeasurement(widget,input),
                    input->updateWidget(currentWidget().bind(new net.sprocketgames.mainframe.core.HistoryLog.Channel(current.id(),input),null)));
            else if(hint!=null)propertyLabel(secondX+labelWidth,y+4,fit(widgetMeasurement(widget,hint.input()),optionWidth));
        }
        if(widget.kind()!=Kind.TEXT)y+=widget.kind()==Kind.ICON?42:22;
        if(widget.control()){
            propertyLabel(8,y+4,tr("duration"));
            dropdown(inputX,y,optionWidth,"command_duration",List.of(1,10,20,40,100,200,600,1200),widget.holdTicks(),"",ticks->duration(ticks),
                    ticks->{var live=currentWidget();updateWidget(new Widget(live.kind(),live.x(),live.y(),live.width(),live.height(),live.title(),live.source(),live.output(),live.icon(),
                            live.minimum(),live.maximum(),ticks,live.amberBelow(),live.redBelow(),live.format()));});y+=22;
        }
        var source=widget.source();
        if(source!=null && source.input().selectable()){
            resourcePicker(8,y,w-30,"dashboard_resource",source.input(),source.resource(),tr("all_types"),true,
                    id->updateWidget(currentWidget().bind(new net.sprocketgames.mainframe.core.HistoryLog.Channel(source.device(),source.input(),id),widget.output())));y+=44;
        }

        y=heading(y,tr("display_options"));
        var fmt=widget.format();
        int next=8,available=w-22;
        if(widget.kind()!=Kind.TEXT){
            next+=check(next,y,available,tr("show_title"),!fmt.has(HIDE_TITLE),()->toggleOption(HIDE_TITLE))+6;
        }
        if(widget.kind()==Kind.BAR || widget.kind()==Kind.GAUGE)
            next+=check(next,y,available-next,tr("show_value"),!fmt.has(HIDE_VALUE),()->toggleOption(HIDE_VALUE))+6;
        if(widget.kind()==Kind.STATUS || widget.control())
            next+=check(next,y,available-next,tr("show_status"),!fmt.has(HIDE_STATUS),()->toggleOption(HIDE_STATUS))+6;
        if(widget.kind()!=Kind.TEXT)y+=18;
        if(widget.kind()==Kind.TEXT){
            propertyLabel(8,y+4,tr("text_size"));
            dropdown(inputX,y,optionWidth,"text_size",List.of(0,1,2,3,4),fmt.textSize(),"",n->n==0?tr("auto"):n+"×",
                    n->updateWidget(currentWidget().appearance(fmt.lettering(n,fmt.alignment()))));
            if(!paired)y+=19;
            propertyLabel(secondX,y+4,tr("alignment"));
            dropdown(secondX+labelWidth,y,optionWidth,"alignment",List.of(Alignment.values()),fmt.alignment(),"",v->tr("align_"+v.name().toLowerCase(java.util.Locale.ROOT)),
                    v->updateWidget(currentWidget().appearance(fmt.lettering(fmt.textSize(),v))));y+=19;
        }
        if(widget.kind()==Kind.VALUE || widget.kind()==Kind.GAUGE || widget.kind()==Kind.BAR){
            int unitsWidth=check(8,y,available,tr("units_on"),fmt.units(),()->updateWidget(currentWidget().appearance(fmt.numbers(fmt.digits(),fmt.abbreviated(),!fmt.units(),fmt.interval()))));
            check(17+unitsWidth,y,available-unitsWidth-12,tr("abbreviate_numbers"),fmt.abbreviated(),()->updateWidget(currentWidget().appearance(fmt.numbers(fmt.digits(),!fmt.abbreviated(),fmt.units(),fmt.interval()))));y+=18;
            propertyLabel(8,y+4,tr("precision_label"));
            dropdown(inputX,y,optionWidth,"widget_digits",List.of(-1,0,1,2,3),fmt.digits(),"",n->tr(n<0?"auto_precision":"precision",n),
                    n->updateWidget(currentWidget().appearance(fmt.numbers(n,fmt.abbreviated(),fmt.units(),fmt.interval()))));
            if(paired && source!=null)next=secondX;else {next=8;y+=19;}
        }else next=8;
        if(source!=null){
            String intervalLabel=tr("update_interval");
            int labelSpace=Math.max(labelWidth,font.width(intervalLabel)+6);
            propertyLabel(next,y+4,intervalLabel);
            if(cw-labelSpace<48){
                y+=16;
                labelSpace=0;
            }
            dropdown(next+labelSpace,y,Math.min(optionWidth,cw-labelSpace),"widget_period",List.of(20,40,100,200,600,1200),fmt.interval(),"",n->duration(n),
                    n->updateWidget(currentWidget().appearance(fmt.numbers(fmt.digits(),fmt.abbreviated(),fmt.units(),n))));y+=19;
        }
        if(!widget.usesHardwareCapacity() && (widget.kind()==Kind.GAUGE || widget.kind()==Kind.STATUS || widget.kind()==Kind.BAR)){
            y=heading(y,tr("range"));
            propertyLabel(8,y+4,tr("axis_low"));widgetField(board,8+labelWidth,y,Math.min(66,optionWidth),"axis_low",widgetLow,v->{widgetLow=v;applyWidgetNumbers();});
            if(!paired)y+=19;
            propertyLabel(secondX,y+4,tr("axis_high"));widgetField(board,secondX+labelWidth,y,Math.min(66,optionWidth),"axis_high",widgetHigh,v->{widgetHigh=v;applyWidgetNumbers();});y+=19;
        }
        if(widget.kind()==Kind.VALUE || widget.kind()==Kind.BAR || widget.kind()==Kind.GAUGE || widget.kind()==Kind.STATUS){
            y=heading(y,tr("threshold_colours"));
            var tones=fmt.tones();
            var mode=ThresholdMode.of(widget);
            propertyLabel(8,y+4,tr("threshold_mode"));
            dropdown(76,y,Math.min(164,w-98),"threshold_mode",List.of(ThresholdMode.values()),mode,"",
                    m->tr("threshold_mode."+m.name().toLowerCase(java.util.Locale.ROOT)),m->updateWidget(m.apply(currentWidget())));y+=18;
            propertyLabel(8,y+4,tr("normal_state"));
            widgetColour(widget,76,y,"normal",tones.normal(board.accent()));y+=18;
            for(boolean critical:List.of(false,true)){
                DisplayOption above=critical?CRITICAL_ABOVE:WARN_ABOVE;
                String state=critical?"critical":"warning";
                propertyLabel(8,y+4,tr(state+"_state"));
                propertyLabel(76,y+4,tr(fmt.has(above)?"above":"below"));
                int width=Math.min(70,w-195);
                widgetField(board,134,y,width,critical?"critical_value_label":"warning_value_label",critical?widgetRed:widgetAmber,v->{if(critical)widgetRed=v;else widgetAmber=v;applyWidgetNumbers();});
                widgetColour(widget,138+width,y,state,critical?tones.criticalColour(board.lightSurface()):tones.warningColour(board.lightSurface()));y+=18;
            }
        }
        endBody(y,h-26);
    }
    private void toggleOption(DisplayOption option){updateWidget(currentWidget().appearance(currentWidget().format().toggle(option)));}
    private void widgetColour(Widget widget,int x,int y,String state,int swatch){
        swatch(x,y,tr("widget_colour."+state),swatch,true,colour->{
            var fmt=currentWidget().format();var tones=fmt.tones();
            var changed=new Colours(state.equals("normal")?colour:tones.normal(),state.equals("warning")?colour:tones.warning(),state.equals("critical")?colour:tones.critical());
            updateWidget(currentWidget().appearance(fmt.tones(changed)));
        });
    }
    private static String fitName(String s){return s.substring(0,Math.min(48,s.length()));}
    private void newBoard(){
        boardDraftBase=null;
        boardDraft=Board.blank(tr("new_dashboard"));
        resetBoardEditor();rebuildWidgets();
    }
    private Widget currentWidget(){return boardDraft.widgets().get(selectedWidget);}
    private void setWidget(Widget widget){
        var list=new ArrayList<>(boardDraft.widgets());list.set(selectedWidget,widget);
        boardDraft=boardDraft.edit(boardDraft.name(),boardDraft.width(),boardDraft.height(),list);
    }
    private void updateWidget(Widget widget){
        var before=boardDraft;
        var original=before.widgets().get(selectedWidget);
        if(widgetScale(original)!=widgetScale(widget)){
            settingsFor=-1;widgetValidation("");
            if(widgetScale(widget)==2 && original.minimum()==0 && original.maximum()==100)
                widget=new Widget(widget.kind(),widget.x(),widget.y(),widget.width(),widget.height(),widget.title(),widget.source(),widget.output(),widget.icon(),
                        0,10000,widget.holdTicks(),widget.amberBelow(),widget.redBelow(),widget.format());
        }
        setWidget(widget);
        if(!boardDraft.sameReadings(before))request(Action.REFRESH);
        rebuildWidgets();
    }
    private float boardScale(Board board){
        return windows.get(app).boardZoom*Math.min((w-16f)/board.width(),boardHeight()/(float)board.height());
    }
    private int boardTop(){return boardDraft==null?44:63;}
    private int paneHeightBudget(){return Math.max(12,h-boardTop()-43-DIVIDER_HEIGHT);}
    private int clampCanvasHeight(int requested,int available){
        int maximum=Math.max(12,available-(app==App.ANALYTICS?52:48));
        return Math.clamp(requested,Math.min(32,maximum),maximum);
    }
    private boolean hasDivider(){
        return app==App.ANALYTICS?chart() && chartDraft!=null && sourceMode==null && !chartCollapsed:app==App.MONITOR && boardDraft!=null && !propertiesCollapsed;
    }
    private int dividerY(){return app==App.ANALYTICS?chartGraphEnd()+13:boardTop()+boardHeight();}
    private boolean onPropertiesDivider(double x,double y){
        if(!hasDivider())return false;
        int start=top+dividerY();
        return x>=left+7 && x<left+w-7 && y>=start && y<start+DIVIDER_HEIGHT;
    }
    private boolean monitorFooterWrap(){
        return w<font.width(tr("edit_board"))+font.width(tr("duplicate_board"))+font.width(tr("delete"))+70;
    }
    private int boardHeight(){
        if(boardDraft==null)return Math.max(1,h-(displayedBoard()!=null && monitorFooterWrap()?94:75));
        if(propertiesCollapsed)return Math.max(12,h-boardTop()-46);
        int available=paneHeightBudget();
        return clampCanvasHeight(Math.round(available*windows.get(app).canvasShare/1000f),available);
    }
    private int gridCoordinate(int origin,double delta){
        if(delta==0)return origin;
        return boardDraft.snapToGrid()?GRID*(int)Math.round((origin+delta)/GRID):(int)Math.round(origin+delta);
    }
    private void zoomBoard(int steps,double x,double y){
        var board=displayedBoard();
        var win=windows.get(app);
        float before=boardScale(board);
        float next=Math.clamp(win.boardZoom+steps*.25f,boardDraft==null?1f:.5f,5f);
        if(win.boardZoom==next)return;
        double anchorX=(x-boardX(board,before))/before,anchorY=(y-boardY(board,before))/before;
        win.boardZoom=next;
        float scale=boardScale(board);
        int width=Math.round(board.width()*scale),overflow=Math.max(0,width-(w-16));
        win.boardPanX=Math.clamp((int)Math.round(x-anchorX*scale-left-(w-width)/2),-overflow/2,overflow/2);
        win.boardPanY=Math.clamp((int)Math.round(y-anchorY*scale-top-boardTop()),-Math.max(0,Math.round(board.height()*scale)-boardHeight()),0);
        changedLayout();rebuildWidgets();
    }
    private int boardX(Board b,float scale){
        int overflow=Math.max(0,Math.round(b.width()*scale)-(w-16));
        int offset=Math.clamp(windows.get(app).boardPanX,-overflow/2,overflow/2);
        return left+(w-Math.round(b.width()*scale))/2+offset;
    }
    private int boardY(Board b,float scale){
        int overflow=Math.max(0,Math.round(b.height()*scale)-boardHeight());
        return top+boardTop()+Math.clamp(windows.get(app).boardPanY,-overflow,0);
    }
    private boolean onCanvas(double x,double y){return x>=left+8 && x<left+w-8 && y>=top+boardTop() && y<top+boardTop()+boardHeight();}
    private Long selectedPanel;
    private Configuration panelDraft;
    private String panelNameText;
    private UUID playlistSelection;
    private boolean savingPanel,locatingPanel;
    private int displayPreviewRequest=-1;
    private DesktopTable<Long> displayTable;
    private int displayPan;
    private String displaySort="name";
    private boolean displayDescending;
    private Bounds panelPreviewBounds;
    private StationView.Panel previewPanelRow;
    private DisplayProfile previewSettings;
    private UUID previewBoardId;
    private String previewMessage;
    private int panelPreviewClip,panelDivider,displayControlsWidth;
    private final List<Integer> displayRules=new ArrayList<>();
    private String panelError="";

    private StationView.Panel selectedDisplay(){
        return selectedPanel==null?null:view.panels().stream().filter(p->p.pos()==selectedPanel).findFirst().orElse(null);
    }
    private static Configuration configuration(StationView.Panel panel){return new Configuration(panel.board(),panel.profile());}
    private Configuration currentPanel(StationView.Panel panel){return panelDraft==null?configuration(panel):panelDraft;}
    private String displayDashboardName(UUID id){
        if(id==null)return tr("display_unassigned");
        return view.boards().stream().filter(b->b.id().equals(id)).findFirst().map(b->b.name()).orElse(tr("display_missing_dashboard"));
    }
    private String displayContent(StationView.Panel panel){
        var profile=panel.profile();
        return profile.cycling() && !profile.playlist().isEmpty()?tr("display_playlist_count",profile.playlist().size()):displayDashboardName(panel.board());
    }
    private void displays(){
        displayTable=null;panelPreviewBounds=null;previewPanelRow=null;panelDivider=0;displayRules.clear();
        var panel=selectedDisplay();
        if(selectedPanel==null){displayOverview();return;}
        if(panel==null){
            paragraph(30,tr(panelDraft!=null || view.graphics()!=null && view.graphics().ready()?"display_missing":"display_waiting"));
            if(view.localDisplay()==null)button(8,h-21,44,tr("back"),()->leaveDisplay(this::backToDisplayOverview));
            return;
        }
        displayConfiguration(panel);
    }
    private static final int DISPLAY_TABLE_Y=41;
    private void displayOverview(){
        int footer=h-21;
        var graphics=view.graphics();
        if(graphics!=null){
            String capacity=graphics.ready()?tr("display_capacity_summary",number(graphics.assigned()),number(Math.max(0,view.displayCapacity()-graphics.assigned())))
                    :tr("display_graphics_checking");
            propertyLabel(8,27,fit(capacity,w-22));
        }
        if(view.panels().isEmpty()){
            propertyLabel(8,49,fit(tr("no_panels"),w-22));
            return;
        }
        var columns=new ArrayList<DesktopTable.Column>();
        for(String key:List.of("name","dimensions","content","status")){
            String title=tr("display_column."+key);
            if(key.equals(displaySort))title+=displayDescending?" ↓":" ↑";
            columns.add(new DesktopTable.Column(key,title,key.equals("name")?80:key.equals("content")?96:60,false));
        }
        var lines=new ArrayList<DesktopTable.Row<Long>>();
        for(var panel:view.panels()){
            var cells=List.of(panel.name(),tr("display_dimensions",panel.width(),panel.height()),displayContent(panel),tr("display_connected"));
            var tip=String.join(" · ",cells)+" · "+net.minecraft.core.BlockPos.of(panel.pos()).toShortString();
            lines.add(new DesktopTable.Row<>(panel.pos(),cells,0,"",DesktopPalette.MUTED,tip));
        }
        displayTable=new DesktopTable<>(font,w-23,footer-DISPLAY_TABLE_Y-5,columns,lines,"content");
        displayPan=Math.clamp(displayPan,0,displayTable.horizontalMax());
        var win=windows.get(app);win.listMax=displayTable.verticalMax();win.offset=Math.min(win.offset,win.listMax);
        win.listTop=DISPLAY_TABLE_Y+DesktopTable.HEADER;win.listRows=displayTable.visibleRows;
        if(view.displayPages()>1){
            button(8,footer,22,"‹",()->displayPage(view.displayPage()-1)).active=view.displayPage()>0;
            button(33,footer,22,"›",()->displayPage(view.displayPage()+1)).active=view.displayPage()+1<view.displayPages();
            propertyLabel(61,footer+4,tr("display_page",view.displayPage()+1,view.displayPages()));
        }
    }
    private void displayPage(int page){
        windows.get(App.DISPLAYS).offset=0;
        send(Action.DISPLAY_PAGE,null,page,displaySort+","+displayDescending,new byte[0]);
    }
    private void selectDisplay(long position){
        leaveDisplay(()->{
            selectedPanel=position;windows.get(App.DISPLAYS).offset=0;
            var panel=selectedDisplay();
            var profile=panel==null?null:panel.profile();
            playlistSelection=profile!=null && profile.cycling() && !profile.playlist().isEmpty()?profile.playlist().getFirst():null;
            requestDisplayPreview();rebuildWidgets();
        });
    }
    private void backToDisplayOverview(){selectedPanel=null;displayPage(view.displayPage());rebuildWidgets();}
    private boolean displayClick(int x,int y){
        if(displayTable==null)return false;
        String header=displayTable.header(x-8,y-DISPLAY_TABLE_Y,displayPan);
        if(header!=null){
            displayDescending=header.equals(displaySort) && !displayDescending;
            displaySort=header;displayPage(0);return true;
        }
        var row=displayTable.row(x-8,y-DISPLAY_TABLE_Y,windows.get(App.DISPLAYS).offset);
        if(row==null)return false;
        selectDisplay(row.target());return true;
    }
    private void leaveDisplay(Runnable leave){
        if(savingPanel || locatingPanel)return;
        var panel=selectedDisplay();
        if(panelDraft==null || panel!=null && panelDraft.equals(configuration(panel))){
            resetPanelDraft();leave.run();
        }else confirm(ActionTone.DELETE,"discard_yes",tr("discard_display_changes"),panel==null?tr("displays"):panel.name(),
                ()->{resetPanelDraft();leave.run();});
    }
    private void resetPanelDraft(){
        panelDraft=null;panelNameText=null;playlistSelection=null;savingPanel=false;locatingPanel=false;panelError="";
    }
    private void requestDisplayPreview(){
        if(selectedPanel!=null)displayPreviewRequest=age+1;
    }
    private UUID previewDashboard(Configuration config){
        var profile=config.profile();
        if(!profile.cycling() || profile.playlist().isEmpty())return config.board();
        return playlistSelection!=null && profile.playlist().contains(playlistSelection)?playlistSelection:profile.playlist().getFirst();
    }
    private void sendDisplayPreview(){
        var panel=selectedDisplay();
        var config=panelDraft!=null?panelDraft:panel==null?null:configuration(panel);
        UUID board=config==null?playlistSelection:previewDashboard(config);
        String selection=board!=null?board.toString():config==null?"":"-";
        send(Action.DISPLAY_SELECT,new UUID(0,selectedPanel),0,selection,new byte[0]);
    }
    private void panelEdit(StationView.Panel panel,UUID board,DisplayProfile profile){
        if(savingPanel || locatingPanel)return;
        panelError="";
        var next=new Configuration(board,profile);
        panelDraft=next.equals(configuration(panel))?null:next;
    }
    private void panelSettings(StationView.Panel panel,DisplayProfile profile,String name,DisplayProfile.Scale scale,int brightness,boolean touch,
                               List<UUID> playlist,int interval,boolean cycling){
        panelEdit(panel,currentPanel(panel).board(),
                new DisplayProfile(profile.revision(),name,scale,brightness,touch,playlist,interval,profile.epoch(),cycling));
    }
    private void displayConfiguration(StationView.Panel panel){
        var config=currentPanel(panel);
        var profile=config.profile();
        previewPanelRow=panel;previewSettings=profile;previewBoardId=previewDashboard(config);
        previewMessage=displayDashboardName(previewBoardId);
        boolean sideBySide=w>=340;
        String back=tr("back"),clear=tr("unassign"),cancel=tr("cancel"),save=tr("save");
        int bw=font.width(back)+16,cw=font.width(clear)+16,aw=font.width(cancel)+16,sw=font.width(save)+16;
        int right=w-8, foot=h-21;
        boolean twoRows=cw+aw+sw+(view.localDisplay()==null?bw:0)+31>w;
        int clearY=foot-(twoRows?19:0),bodyEnd=clearY-5;
        int y=beginBody(24);
        int x=sideBySide?Math.min(220,w/2)+12:8;
        int controls=w-x-18;
        int previewWidth=sideBySide?x-24:w-25;
        int previewHeight=sideBySide?Math.max(35,bodyEnd-46):Math.min(90,Math.max(32,(bodyEnd-24)/2));
        int previewY=sideBySide?24:y;
        panelPreviewBounds=new Bounds(8,previewY,previewWidth,previewHeight+16);
        panelPreviewClip=bodyEnd;
        if(sideBySide)panelDivider=x-10;
        displayControlsWidth=controls;
        if(!sideBySide)y+=previewHeight+22;
        displayHeading(x,y,tr("display_section"));y+=12;
        propertyLabel(x,y+4,tr("name"));
        int labelSpace=Math.min(76,Math.max(font.width(tr("name"))+7,controls/3));
        var name=field(x+labelSpace,y,Math.min(170,controls-labelSpace),tr("name"),panelNameText==null?profile.name():panelNameText);
        name.setMaxLength(48);
        name.setHint(Component.literal(panel.name()));
        name.setResponder(value->{
            panelNameText=value;
            var d=currentPanel(panel).profile();
            panelSettings(panel,d,value,d.scale(),d.brightness(),d.interactive(),d.playlist(),d.interval(),d.cycling());
            var saveButton=displaySaveButton;
            if(saveButton!=null)saveButton.active=panelDraft!=null;
        });
        field=name;
        y+=19;
        String dimensions=tr("display_dimensions",panel.width(),panel.height());
        propertyLabel(x,y+4,fit(dimensions+" · "+tr("display_connected"),controls-(font.width(tr("locate"))+21)));
        int locateWidth=font.width(tr("locate"))+16;
        button(x+controls-locateWidth,y,locateWidth,tr("locate"),()->{
            locatingPanel=true;panelRequestDeadline=clockMillis()+4000;
            send(Action.DISPLAY_LOCATE,new UUID(0,panel.pos()),0,"",new byte[0]);
            rebuildWidgets();
        }).active=!locatingPanel && !savingPanel;
        y+=22;
        displayHeading(x,y,tr("display_content_section"));y+=12;
        var boards=view.boards();
        var assigned=boards.stream().filter(b->b.id().equals(config.board())).findFirst().orElse(null);
        propertyLabel(x,y,tr("display_dashboard"));y+=11;
        dropdown(x,y,Math.min(controls,174),"assigned_board",boards,assigned,displayDashboardName(config.board()),b->b.name(),b->{
            panelEdit(panel,b.id(),currentPanel(panel).profile());requestDisplayPreview();
        });
        y+=19;
        int half=(controls-6)/2;
        propertyLabel(x,y,tr("display_scaling"));
        propertyLabel(x+half+6,y,tr("display_brightness"));y+=11;
        dropdown(x,y,Math.min(82,half),"panel_scale",List.of(DisplayProfile.Scale.values()),profile.scale(),"",
                mode->tr("scale."+mode.name().toLowerCase(java.util.Locale.ROOT)),mode->{
            var d=currentPanel(panel).profile();panelSettings(panel,d,d.name(),mode,d.brightness(),d.interactive(),d.playlist(),d.interval(),d.cycling());
        });
        dropdown(x+half+6,y,Math.min(70,half),"brightness",List.of(10,25,50,75,100),profile.brightness(),"",v->v+"%",v->{
            var d=currentPanel(panel).profile();panelSettings(panel,d,d.name(),d.scale(),v,d.interactive(),d.playlist(),d.interval(),d.cycling());
        });
        y+=19;
        check(x,y,controls,tr("touch_input"),profile.interactive(),()->{
            var d=currentPanel(panel).profile();
            panelSettings(panel,d,d.name(),d.scale(),d.brightness(),!d.interactive(),d.playlist(),d.interval(),d.cycling());rebuildWidgets();
        });
        y+=21;
        String cycle=tr("display_cycle_toggle");
        int cycleWidth=font.width(cycle)+15;
        boolean inlineCycle=controls>=font.width(tr("display_cycling"))+cycleWidth+10;
        if(inlineCycle){
            windows.get(app).labels.add(new Label(x,y+4,tr("display_cycling"),positions.chrome.accent));
            displayRules.add(y+17);
        }else{
            displayHeading(x,y,tr("display_cycling"));y+=12;
        }
        check(inlineCycle?x+controls-cycleWidth:x,y,inlineCycle?cycleWidth:controls,cycle,profile.cycling(),()->{
            var d=currentPanel(panel).profile();
            panelSettings(panel,d,d.name(),d.scale(),d.brightness(),d.interactive(),d.playlist(),d.interval(),!d.cycling());
            requestDisplayPreview();rebuildWidgets();
        });
        y+=20;
        if(profile.cycling())y=displayPlaylist(panel,profile,x,y,controls);
        endBody(y+2,bodyEnd);
        if(view.localDisplay()==null)button(8,twoRows?clearY:foot,bw,back,()->leaveDisplay(this::backToDisplayOverview)).active=!savingPanel && !locatingPanel;
        displaySaveButton=button(right-sw,foot,sw,save,()->{
            savingPanel=true;panelRequestDeadline=clockMillis()+4000;
            send(Action.DISPLAY_SETTINGS,new UUID(0,panel.pos()),0,"configuration",BOARD_JSON.toJson(currentPanel(panel)).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            rebuildWidgets();
        });
        displaySaveButton.active=panelDraft!=null && !savingPanel && !locatingPanel;
        button(right-sw-aw-4,foot,aw,cancel,()->{
            resetPanelDraft();
            requestDisplayPreview();rebuildWidgets();
        }).active=!savingPanel && !locatingPanel;
        button(ActionTone.REMOVE,twoRows?right-cw:right-sw-aw-cw-8,clearY,cw,clear,
                ()->confirm(ActionTone.REMOVE,"unassign",tr("display_clear_confirm"),panel.name(),()->{
                    var d=currentPanel(panel).profile();
                    panelEdit(panel,null,new DisplayProfile(d.revision(),d.name(),d.scale(),d.brightness(),d.interactive(),List.of(),d.interval(),d.epoch(),false));
                    playlistSelection=null;requestDisplayPreview();
                })).active=(config.board()!=null || !profile.playlist().isEmpty()) && !savingPanel && !locatingPanel;
    }
    private Button displaySaveButton;
    private void displayHeading(int x,int y,String value){
        windows.get(app).labels.add(new Label(x,y,value,positions.chrome.accent));
        displayRules.add(y+9);
    }
    private int displayPlaylist(StationView.Panel panel,DisplayProfile profile,int x,int y,int controls){
        var pages=profile.playlist();
        if(pages.isEmpty()){
            propertyLabel(x,y,fit(tr("display_playlist_empty"),controls));y+=14;
        }
        for(int i=0;i<pages.size();i++){
            UUID id=pages.get(i);
            row(x,y,controls,(i+1)+". "+displayDashboardName(id),id.equals(previewDashboard(currentPanel(panel))),()->{
                playlistSelection=id;requestDisplayPreview();rebuildWidgets();
            });
            y+=17;
        }
        var add=view.boards().stream().filter(b->!pages.contains(b.id())).toList();
        int addWidth=font.width(tr("playlist_add"))+19;
        int timeWidth=font.width(tr("cycle_every",duration(profile.interval())))+19;
        boolean oneRow=controls>=addWidth+timeWidth+10;
        dropdown(x,y,Math.min(addWidth,controls),"playlist_append",pages.size()>=limits().playlist()?List.of():add,null,
                tr("playlist_add"),b->b.name(),b->{
            var updated=new ArrayList<>(pages);
            updated.add(b.id());playlistSelection=b.id();setPlaylist(panel,profile,updated);requestDisplayPreview();
        });
        if(!oneRow)y+=19;
        dropdown(oneRow?x+controls-timeWidth:x,y,Math.min(timeWidth,controls),"cycle_interval",List.of(20,100,200,600,1200),profile.interval(),"",
                v->tr("cycle_every",duration(v)),v->panelSettings(panel,profile,profile.name(),profile.scale(),profile.brightness(),
                        profile.interactive(),pages,v,true));
        y+=19;
        int selected=pages.isEmpty()?-1:pages.indexOf(previewDashboard(currentPanel(panel)));
        if(!pages.isEmpty()){
            button(x,y,22,"↑",()->movePlaylistDashboard(panel,profile,selected,-1)).active=selected>0;
            button(x+25,y,22,"↓",()->movePlaylistDashboard(panel,profile,selected,1)).active=selected>=0 && selected+1<pages.size();
            String remove=tr("remove_cycle_page");
            int ww=Math.min(controls-51,font.width(remove)+14);
            button(ActionTone.REMOVE,x+controls-ww,y,ww,remove,()->{
                var updated=new ArrayList<>(pages);
                updated.remove(selected);
                playlistSelection=updated.isEmpty()?null:updated.get(Math.min(selected,updated.size()-1));
                setPlaylist(panel,profile,updated);requestDisplayPreview();rebuildWidgets();
            }).active=selected>=0;
            y+=20;
        }
        return y;
    }
    private void setPlaylist(StationView.Panel panel,DisplayProfile d,List<UUID> playlist){
        panelSettings(panel,d,d.name(),d.scale(),d.brightness(),d.interactive(),playlist,d.interval(),true);
    }
    private void movePlaylistDashboard(StationView.Panel panel,DisplayProfile profile,int selected,int change){
        var pages=new ArrayList<>(profile.playlist());
        playlistSelection=pages.get(selected);
        java.util.Collections.swap(pages,selected,selected+change);
        setPlaylist(panel,profile,pages);rebuildWidgets();
    }
    private void panelPreview(Paint p){
        if(displayTable!=null){
            displayTable.paint(p,left+8,top+DISPLAY_TABLE_Y,windows.get(App.DISPLAYS).offset,displayPan,positions.chrome.accent,null,3);
            return;
        }
        var bounds=panelPreviewBounds;
        var panel=previewPanelRow;
        if(panel==null || bounds==null)return;
        UUID boardId=previewBoardId;
        var picture=panel.preview();
        double ratio=(panel.width()-.19)/(panel.height()-.12);
        int ww=Math.max(1,Math.min(bounds.w,(int)Math.round((bounds.h-16)*ratio)));
        int hh=Math.max(1,(int)Math.round(ww/ratio));
        int x=left+bounds.x+(bounds.w-ww)/2,y=top+bounds.y+15;
        p.clip(left+8,top+24,w-26,Math.max(1,panelPreviewClip-24));
        if(panelDivider>0)p.rect(left+panelDivider,top+24,1,panelPreviewClip-24,0xff4d6467);
        for(int rule:displayRules)p.rect(left+(panelDivider>0?panelDivider+10:8),top+rule,displayControlsWidth,1,0xff43595b);
        String previewTitle=tr("display_preview");
        p.rect(x-1,y-1,ww+2,hh+2,0xff4d6467);
        p.rect(x,y,ww,hh,0xff172225);
        if(boardId==null || picture==null || !boardId.equals(picture.board().id())){
            String message=previewMessage;
            if(font.width(message)>ww-8 || hh<font.lineHeight+4)previewTitle=message;
            else p.text(message,x+(ww-font.width(message))/2,y+(hh-font.lineHeight)/2,DesktopPalette.MUTED);
            p.text(fit(previewTitle,bounds.w),left+bounds.x,top+bounds.y,DesktopPalette.MUTED);
            p.unclip();return;
        }
        p.text(fit(previewTitle,bounds.w),left+bounds.x,top+bounds.y,DesktopPalette.MUTED);
        var board=picture.board();var settings=previewSettings;
        var map=settings.mapping(ww,hh,board.width(),board.height());
        p.clip(x,y,ww,hh);
        p.transform(x+(int)Math.round(map.x()),y+(int)Math.round(map.y()),(float)map.sx(),(float)map.sy());
        DashboardPainter.draw(board,picture.values(),picture.charts(),DashboardPainter.viewport(new DashboardPainter.Surface(){
            public void item(String id,int x,int y,int size){var icon=DesktopResource.lookup("item",id);if(icon!=null){p.canvas(x,y,size/16f);p.resource(icon,0,0);p.endCanvas();}}
            public void text(String value,int x,int y,int colour,int scale){p.canvas(x,y,scale);p.text(value,0,0,colour);p.endCanvas();}
            public void rect(int x,int y,int w,int h,int color){p.rect(x,y,w,h,color);}
            public void text(String s,int x,int y,int color){p.text(s,x,y,color);}
        },map,settings.brightness()));
        p.endCanvas();p.unclip();p.unclip();
    }
    private int channelRows() { return view.channel()!=null && view.property()!=null && view.property().selectable()?36:0; }
    private record Badge(int x,int y,String icon,String text,int color,String tip){}
    private static final int NEUTRAL=0xffc4d6ce,AMBER=0xffefba74,RED=0xfff39586;
    private String equipmentQuery="",roleFilter="",statusFilter="",previewResource="",detailTab="details";
    private DeviceCapability match=DeviceCapability.ALL;
    private StarterRule.Input previewInput;
    private boolean deviceDetail,directoryRequested,directoryPending;
    private int queryAt;
    private String helpQuery="",article="",helpGroup="",linkedFrom="";
    private final java.util.Map<String,String> helpIndex=new java.util.HashMap<>();
    private DesktopReference.Section section=DesktopReference.Section.ALL;
    private List<DesktopReference.Entry> reference=List.of();
    private List<String> indexedProviders=List.of();
    private net.minecraft.locale.Language indexedLanguage;
    private int bodyStart,firstWidget,firstLabel,firstBadge;
    private static String guide(String key,Object... args){return DesktopReference.text(key,args);}
    private void resetScroll(){windows.get(app).offset=0;}
    private int beginBody(int y){
        var win=windows.get(app);win.pixelScroll=true;win.listTop=y;bodyStart=y;
        firstWidget=building.size();firstLabel=win.labels.size();firstBadge=win.badges.size();
        return y-win.offset;
    }
    private void endBody(int y,int end){
        var win=windows.get(app);win.scrollHeight=Math.max(8,end-bodyStart);
        win.resources.removeIf(icon->icon.y<bodyStart || icon.y+16>end);
        win.listMax=Math.max(0,y+win.offset-end);
        win.offset=Math.min(win.offset,win.listMax);
        building.subList(firstWidget,building.size()).removeIf(b->b.getY()<top+bodyStart || b.getY()+b.getHeight()>top+end);
        win.selectors.removeIf(b->!building.contains(b));
        win.labels.subList(firstLabel,win.labels.size()).removeIf(l->l.y<bodyStart || l.y+9>end);
        win.badges.subList(firstBadge,win.badges.size()).removeIf(l->l.y<bodyStart || l.y+10>end);
    }
    private int resourceInfo(int y,DesktopResource resource){return resourceInfo(y,resource,w-23);}
    private int resourceInfo(int y,DesktopResource resource,int right){
        if(resource==null)return y;
        var win=windows.get(app);
        var lines=font.getSplitter().splitLines(resource.label(),Math.max(24,right-29),net.minecraft.network.chat.Style.EMPTY);
        win.resources.add(new ResourceIcon(y,resource));
        int lineY=y+2;
        for(var line:lines){win.labels.add(new Label(29,lineY,line.getString()));lineY+=font.lineHeight+2;}
        return Math.max(y+18,lineY)+2;
    }
    private record ResourceIcon(int x,int y,DesktopResource resource){
        ResourceIcon(int y,DesktopResource resource){this(8,y,resource);}
    }
    private int paragraph(int y,String value){
        var win=windows.get(app);
        for(var line:font.getSplitter().splitLines(value,Math.max(40,w-32),net.minecraft.network.chat.Style.EMPTY)){
            win.labels.add(new Label(9,y,line.getString()));y+=font.lineHeight+2;
        }
        return y+4;
    }
    private void badge(int x,int y,String icon,String value,int color,String tip){
        windows.get(app).badges.add(new Badge(x,y,icon,value,color,tip));
    }
    private void thermalBadge(int x,int y,double heat){
        int throttle=net.sprocketgames.mainframe.hardware.power.PowerSystem.THROTTLE_START;
        boolean hot=heat>throttle,warm=heat>=throttle*9/10;
        badge(x,y,hot?"heat_hot":warm?"heat_warm":"thermometer",heat>=0?guide(hot?"thermal_hot":warm?"thermal_warm":"thermal",Math.round(heat)):tr("unavailable"),hot?RED:warm?AMBER:NEUTRAL,
                heat>=0?guide(hot?"hot_tip":warm?"warm_tip":"cool_tip"):tr("unavailable"));
    }
    private int healthBadges(int x,int y){
        thermalBadge(x,y,view.temperature());
        int[] used={view.work(),view.usedMemoryMb(),view.stored()}, limits={view.capacity(),view.memoryMb(),view.diskSize()};
        String[] names={"usage","slots","storage"},icons={"work","ram","drive"},tips={"work_tip","slots_tip","storage_tip"};
        for(int i=0;i<3;i++){
            int color=(i==0 && view.waitingForWork()>0 || i>0 && limits[i]>0 && used[i]>=limits[i] || i==1 && limits[i]==0)
                    ?RED:limits[i]>0 && (long)used[i]*5>=4L*limits[i]?AMBER:NEUTRAL;
            badge(x,y+14*(i+1),icons[i],i==2 && limits[i]==0?guide("no_drive"):i==0?guide(names[i],used[i],limits[i]):guide(names[i],memory(used[i]),memory(limits[i])),color,guide(tips[i]));
        }
        return y+59;
    }
    private void searchField(int y,int width,String key,String value,Consumer<String> changed){
        var box=field(8,y,width,guide(key),value);
        box.setHint(Component.literal(guide(key)).withStyle(style->style.withColor(0x829194)));
        numberBoxes.put(new NumberKey(null,-1,key,false),box);
        box.setResponder(text->{changed.accept(text);resetScroll();rebuildWidgets();});
    }
    private void queueDirectory(){directoryPending=true;queryAt=age+3;}
    private String directoryQuery(){return (equipmentQuery+" "+roleFilter+" "+statusFilter).strip();}
    private void requestDirectory(int page){directoryRequested=true;directoryPending=false;send(Action.DIRECTORY,null,page,directoryQuery(),match.encode());}
    private void inspectDevice(){
        directoryRequested=true;
        if(device!=null)send(Action.INSPECT,device,deviceRole.equals("sensor")?(detailTab.equals("readings") && previewInput!=null?previewInput.ordinal():StarterRule.Input.values().length):-1,previewResource,new byte[0]);
    }
    private void devices(){
        var rows=view.directoryOpen()?view.directory():view.devices();
        if(deviceDetail){
            var current=selectedDevice();
            if(view.localSensor()==null)button(8,23,50,guide("back"),()->{deviceDetail=false;resetScroll();requestDirectory(view.directoryPage());rebuildWidgets();});
            if(view.localSensor()==null){
                var tabs=current!=null && current.role().equals("actuator")?List.of("details","settings"):List.of("details","readings","settings");
                int x=64;
                for(String tab:tabs){
                    int tw=font.width(guide(tab))+12;
                    row(x,23,tw,guide(tab),detailTab.equals(tab),()->{detailTab=tab;resetScroll();inspectDevice();rebuildWidgets();});
                    x+=tw+3;
                }
            }
            int headerY=view.localSensor()==null?46:25;
            if(current!=null){
                headerY=heading(headerY,deviceTitle(current)+" · "+deviceType(current));
                headerY=deviceLocation(current,headerY);
            }
            int y=beginBody(headerY);
            if(current==null)y=paragraph(y,guide("no_reading"));
            else y=current.connected()?deviceDetails(current,y):paragraph(y,guide("lost_link",name(current)));
            endBody(y,h-10);return;
        }
        int roleWidth=font.width(guide("group"))+22;
        int statusWidth=Math.max(font.width(guide("offline")),font.width(guide("online")))+22;
        int searchWidth=w-roleWidth-statusWidth-30;
        boolean inline=searchWidth>=90;
        int filtersY=inline?23:43,roleX=inline?12+searchWidth:8;
        searchField(23,inline?searchWidth:w-16,"search_devices",equipmentQuery,text->{equipmentQuery=text;queueDirectory();});
        dropdown(roleX,filtersY,roleWidth,"role_filter",List.of("","sensor","actuator","group"),roleFilter,"",
                value->value.isEmpty()?guide("filter_role"):value.equals("group")?guide("group"):tr(value),
                value->{roleFilter=value;queueDirectory();resetScroll();});
        dropdown(roleX+roleWidth+4,filtersY,statusWidth,"status_filter",List.of("","connected","unavailable"),statusFilter,"",
                value->value.isEmpty()?guide("filter_status"):guide(value.equals("connected")?"online":"offline"),
                value->{statusFilter=value;queueDirectory();resetScroll();});
        int y=filtersY+21;
        boolean matching=!match.equals(DeviceCapability.ALL);
        if(matching){
            String label=match.input()!=null?DesktopReference.measurement(match.input()):guide(match.action());
            String clear=guide("clear_match",label);
            button(ActionTone.REMOVE,8,y,Math.min(w-18,font.width(clear)+15),clear,()->{
                match=DeviceCapability.ALL;resetScroll();requestDirectory(0);rebuildWidgets();
            });
            y+=20;
            rows=rows.stream().filter(match::matches).toList();
        }
        var win=windows.get(app);
        java.util.Comparator<StationView.Device> sort=switch(win.tableSort){
            case "role"->java.util.Comparator.comparing(this::deviceType);
            case "status"->java.util.Comparator.comparing(StationView.Device::connected).reversed();
            default->java.util.Comparator.comparing(this::deviceTitle,String.CASE_INSENSITIVE_ORDER);
        };
        var lines=new ArrayList<DesktopTable.Row<StationView.Device>>();
        for(var d:sortedPage(rows,win,sort.thenComparing(this::deviceTitle))){
            String status=guide(d.connected()?"online":"offline");
            var icon=equipment(d);
            String tip=deviceTitle(d)+" · "+deviceType(d)+" · "+status+(icon==null?"":" · "+icon.id());
            lines.add(new DesktopTable.Row<>(d,List.of(deviceTitle(d),deviceType(d),status),icon==null?0:12,"",
                    d.connected()?DesktopPalette.MUTED:AMBER,tip,icon));
        }
        int footer=h-23;
        buildDirectoryTable(y,footer,List.of("device","role","status"),List.of(85,77,62),lines);
        if(rows.isEmpty())paragraph(y+23,view.notice().equals("network_rechecking")?tr("network_rechecking"):!view.powered()?tr("offline"):
                view.directoryPending()?tr("devices_searching"):guide(matching && directoryQuery().isBlank()?(match.input()!=null?"no_measurement":"no_action"):"no_devices"));
        int page=view.directoryPage(),pages=Math.max(1,view.directoryPages());
        pageControls(footer,page,pages,guide("page_hint",page+1,pages),this::requestDirectory);
    }
    private String deviceTitle(StationView.Device d){
        return d.name().isEmpty() && !d.blockName().isEmpty()?Component.translatable(d.blockName()).getString():name(d);
    }
    private String deviceType(StationView.Device d){
        return d.group()?guide("group")+" / "+tr(d.role()):tr(d.role());
    }
    private int deviceDetailWidth(){
        // Eight pixels at the left, eleven at the right for the scroll track and its gap.
        return w-19;
    }
    private static String dimensionName(String id){
        int separator=id.indexOf(':');
        String namespace=separator<0?"minecraft":id.substring(0,separator);
        String path=id.substring(separator+1);
        String key="dimension."+namespace+"."+path.replace('/','.');
        if(net.minecraft.locale.Language.getInstance().has(key))return Component.translatable(key).getString();
        var title=new java.util.StringJoiner(" ");
        for(String word:path.split("[_/. -]+"))if(!word.isEmpty())
            title.add(word.substring(0,1).toUpperCase(java.util.Locale.ROOT)+word.substring(1));
        return title.toString();
    }
    private int deviceLocation(StationView.Device d,int y){
        String title=guide("locate");
        int width=font.width(title)+16,x=w-8-width;
        String coords=guide("coordinates",d.x(),d.y(),d.z());
        String dimension=fit(dimensionName(d.dimension()),Math.max(1,x-13-font.width(coords)-font.width(" · ")));
        propertyLabel(8,y+4,dimension+" · "+coords);
        var locate=button(x,y,width,title,()->{
            locatingDeviceName=d.name().isBlank() && !d.blockName().isBlank()?Component.translatable(d.blockName()).getString():name(d);
            send(Action.LOCATE,d.id(),d.role().equals("sensor")?0:1,"",new byte[0]);
        });
        locate.active=minecraft.level!=null && d.dimension().equals(StationPlatform.clientDimension(minecraft.level));
        return y+20;
    }
    private int deviceDetails(StationView.Device d,int y){
        var inspection=view.inspection();
        if(inspection!=null && (!inspection.id().equals(d.id()) || !inspection.role().equals(d.role())))inspection=null;
        int width=deviceDetailWidth();
        if(detailTab.equals("details")){
            propertyLabel(8,y,guide(d.connected()?"online":"offline"));
            y+=14;
        }
        if(detailTab.equals("settings")){
            var win=windows.get(App.DEVICES);
            if(!d.id().equals(win.renameTarget)){win.renameTarget=d.id();win.renameDraft=null;}
            propertyLabel(8,y,tr("name"));y+=11;
            int nameWidth=Math.min(150,width-73),renameWidth=font.width(tr("rename"))+15;
            var nameBox=field(8,y,nameWidth,win.renameDraft==null?d.name():win.renameDraft);
            field=nameBox;
            nameBox.setResponder(text->win.renameDraft=text.equals(d.name())?null:text);
            button(12+nameWidth,y,renameWidth,tr("rename"),()->{
                send(Action.RENAME,d.id(),0,nameBox.getValue(),new byte[0]);
                win.renameDraft=null;
            });
            y+=21;
            if(d.role().equals("sensor")){
                propertyLabel(8,y,tr("poll_interval_label"));y+=11;
                dropdown(8,y,Math.min(130,width),"poll_interval",ProgramBook.POLL_INTERVALS,d.pollTicks(),"",interval->tr("poll",duration(interval)),
                        interval->send(Action.POLL,device,interval,"",new byte[0]));y+=20;
                if(view.effectivePoll()>0 && view.effectivePoll()!=d.pollTicks())y=paragraph(y,tr("logging_poll",duration(d.pollTicks()),duration(view.effectivePoll())));
            }else if(d.connected()){
                if(d.hasPort()){button(8,y,font.width(tr("port"))+16,tr("port"),()->{portDevice=device;portFamily=0;portRateDraft=portBatchDraft=null;send(Action.PORT_SELECT,portDevice,0,"",new byte[0]);tab(App.PORT);});y+=20;}
            }
            return y;
        }
        if(detailTab.equals("details")){
            if(!d.blockName().isEmpty()){
                y=resourceInfo(y,DesktopResource.lookup("block",d.block()));
                if(!d.face().isEmpty())y=paragraph(y,guide("face",d.face()));
            }
            if(!d.inputs().isEmpty())y=paragraph(y,guide("measurements",String.join(", ",d.inputs().stream().map(DesktopReference::measurement).toList())));
            if(inspection!=null){
                if(d.group())y=paragraph(y,guide("members",String.join(", ",inspection.members())));
                y=paragraph(y,inspection.bindings().isEmpty()?guide("no_bindings"):guide("bindings",String.join(", ",inspection.bindings())));
            }
        }else if(d.role().equals("sensor") && !d.inputs().isEmpty()){
            var input=d.inputs().contains(previewInput)?previewInput:d.inputs().getFirst();
            propertyLabel(8,y,tr("measurement"));y+=11;
            dropdown(8,y,Math.min(200,width),"device_measurement",d.inputs(),input,"",DesktopReference::measurement,
                    value->{previewInput=value;previewResource="";inspectDevice();});y+=19;
            if(input.selectable()){
                resourcePicker(8,y,width,"device_resource",input,previewResource,tr("any_resource"),true,id->{previewResource=id;inspectDevice();});
                y+=38;
            }
            boolean current=inspection!=null && inspection.input()==input && previewResource.equals(inspection.resource()) && inspection.available();
            y=paragraph(y,current?DesktopReference.measurement(input)+"  "+input.format(inspection.value())+" · "+guide("age",inspection.age()):guide("no_reading"));
            if(input==StarterRule.Input.CPU_TEMPERATURE && current){
                thermalBadge(8,y,inspection.value());y+=16;
            }
        }
        if(d.role().equals("actuator") && d.connected()){
            if(inspection!=null){
                if(inspection.signal()>=0)y=paragraph(y,guide("signal",inspection.signal()));
                if(inspection.gate()!=null){
                    y=paragraph(y,guide("gate_state",guide(inspection.gate()?"open":"closed")));
                    y=paragraph(y,guide("profile",guide(inspection.mode().equals("ANY")?"any_item":inspection.mode().toLowerCase(java.util.Locale.ROOT))));
                    for(String id:inspection.items())y=resourceInfo(y,DesktopResource.lookup("item",id));
                }
            }
            y=paragraph(y,tr("source."+(d.authority().isEmpty()?"idle":d.authority())));
            y=paragraph(y,guide(d.hasPort()?"gate_hint":"redstone_hint"));
        }
        return y;
    }
    private StationView.Device selectedDevice(){
        var directory=view.directoryOpen()?view.directory().stream():java.util.stream.Stream.<StationView.Device>empty();
        return java.util.stream.Stream.concat(java.util.stream.Stream.ofNullable(view.inspectedDevice()),
                java.util.stream.Stream.concat(directory,view.devices().stream()))
                .filter(d->d.id().equals(device) && d.role().equals(deviceRole)).findFirst().orElse(null);
    }
    private String deviceArticle(StationView.Device d){
        if(d.role().equals("actuator"))return d.hasPort()?"gate":"redstone";
        if(d.inputs().isEmpty())return "app.devices";
        var input=detailTab.equals("readings")
                ?d.inputs().contains(previewInput)?previewInput:d.inputs().getFirst()
                :d.inputs().stream().filter(value->!DesktopReference.group(value).equals("environment")).findFirst().orElse(d.inputs().getFirst());
        return "input."+DesktopReference.key(input);
    }
    private int heading(int y,String title){
        var win=windows.get(app);
        for(var line:font.getSplitter().splitLines(title,Math.max(40,w-32),net.minecraft.network.chat.Style.EMPTY)){
            win.labels.add(new Label(9,y,line.getString(),positions.chrome.accent));y+=font.lineHeight+2;
        }
        return y+2;
    }
    private String contextHelpArticle(App item){
        return switch(item){
            case HARDWARE -> hardwarePage.article;
            case EDIT -> {
                var node=selected();
                yield node==null?"app.edit":"node."+DesktopReference.key(node.kind());
            }
            case DEVICES -> {
                var current=deviceDetail?selectedDevice():null;
                yield current==null?"app.devices":deviceArticle(current);
            }
            case PROGRAMS, MONITOR, ANALYTICS, DISPLAYS, PORT, SETTINGS -> "app."+DesktopReference.key(item);
            case HELP, PROCESSES -> null;
        };
    }
    private void showArticle(String id){
        article=id;linkedFrom="";
        var win=windows.get(App.HELP);
        if(win!=null)win.offset=0;
        tab(App.HELP);
    }
    private void openArticle(String id){article=id;resetScroll();rebuildWidgets();}
    private void helpSection(DesktopReference.Section value){
        section=value;helpGroup="";helpQuery="";article="";linkedFrom="";resetScroll();rebuildWidgets();
    }
    private int helpRow(int y,String title,Runnable action){return helpRow(y,title,action,null);}
    private int helpRow(int y,String title,Runnable action,ActionTone tone){
        if(y>=bodyStart && y+16<=h-9)tint(row(8,y,w-30,title,false,action),tone);
        return y+18;
    }
    private void findDevices(DesktopReference.Entry entry){
        match=new DeviceCapability(entry.input(),entry.action());equipmentQuery="";roleFilter="";statusFilter="";
        deviceDetail=false;tab(App.DEVICES);resetScroll();requestDirectory(0);rebuildWidgets();
    }
    private void help(){
        var language=net.minecraft.locale.Language.getInstance();
        if(language!=indexedLanguage || !view.providers().equals(indexedProviders)){
            reference=DesktopReference.catalog(view.providers());indexedLanguage=language;indexedProviders=view.providers();
            helpIndex.clear();for(var entry:reference)helpIndex.put(entry.id(),entry.searchText());
        }
        var selected=reference.stream().filter(entry->entry.id().equals(article)).findFirst().orElse(null);
        if(selected!=null){
            String back=guide("back");
            int backWidth=font.width(back)+16,backX=w-8-backWidth;
            button(backX,23,backWidth,back,()->{
                String previous=linkedFrom;linkedFrom="";openArticle(previous);
            });
            int titleY=27;
            for(var line:font.getSplitter().splitLines(selected.title(),Math.max(30,backX-16),net.minecraft.network.chat.Style.EMPTY)){
                windows.get(app).labels.add(new Label(8,titleY,line.getString(),positions.chrome.accent));
                titleY+=font.lineHeight+2;
            }
            int headerEnd=Math.max(43,titleY+3);
            if(selected.input()!=null || !selected.action().isEmpty()){
                button(8,headerEnd,Math.min(w-16,font.width(guide("matches"))+16),guide("matches"),()->findDevices(selected));
                headerEnd+=21;
            }
            int y=beginBody(headerEnd);
            y=paragraph(y,selected.text());
            if(selected.section()==DesktopReference.Section.INTEGRATIONS){
                y=heading(y+3,guide("mod_readings"));
                for(var entry:reference)if(entry.input()!=null && selected.id().equals("integration."+DesktopReference.provider(entry.input())))
                    y=helpRow(y,entry.title(),()->{linkedFrom=selected.id();openArticle(entry.id());});
            }
            if(selected.section()==DesktopReference.Section.APPLICATIONS){
                y=heading(y+3,guide("actual"));y=healthBadges(8,y);
            }
            for(var part:selected.parts()){
                y=heading(y+3,guide(part.heading()));y=paragraph(y,part.body());
                if(part.heading().equals("compatible") && !selected.equipment().isEmpty())
                    y=heading(y+3,guide("equipment_examples"));
                if(part.heading().equals("compatible") || part.heading().equals("needs") || part.heading().equals("requires") && selected.section()==DesktopReference.Section.APPLICATIONS)
                    for(String id:selected.equipment())y=resourceInfo(y,DesktopResource.lookup("item",id));
                if(part.heading().equals("how"))for(String id:selected.resources())y=resourceInfo(y,DesktopResource.lookup(DesktopReference.resourceFamily(selected),id));
                if(part.heading().equals("settings_heading"))y=helpDiagram(y,selected.id());
            }
            if(selected.section()==DesktopReference.Section.APPLICATIONS){
                button(8,y,font.width(label(App.HARDWARE))+16,label(App.HARDWARE),()->tab(App.HARDWARE));y+=20;
            }
            endBody(y,h-9);return;
        }
        int sectionWidth=Math.min(w/2,java.util.Arrays.stream(DesktopReference.Section.values())
                .mapToInt(section->font.width(guide(DesktopReference.key(section)))).max().orElse(80)+19);
        int searchWidth=w-sectionWidth-21;
        searchField(23,searchWidth,"search_help",helpQuery,value->helpQuery=value);
        dropdown(w-sectionWidth-8,23,sectionWidth,"help_section",List.of(DesktopReference.Section.values()),section,"",
                value->guide(DesktopReference.key(value)),this::helpSection);
        boolean nested=section!=DesktopReference.Section.ALL;
        if(nested)button(8,42,56,guide("back"),()->{
            if(helpGroup.isEmpty())helpSection(DesktopReference.Section.ALL);
            else{helpGroup="";resetScroll();rebuildWidgets();}
        });
        int y=beginBody(nested?63:45);
        String query=helpQuery.strip().toLowerCase(java.util.Locale.ROOT);
        if(query.isEmpty() && !nested){
            for(var category:DesktopReference.Section.values())if(category!=DesktopReference.Section.ALL)
                y=helpRow(y,guide(DesktopReference.key(category)),()->helpSection(category));
        }else if(query.isEmpty() && section==DesktopReference.Section.SENSORS && helpGroup.isEmpty()){
            for(String group:List.of("energy","items","fluids","chemicals","environment","computer","rotation")){
                if(reference.stream().anyMatch(e->e.section()==section && e.group().equals(group)))
                    y=helpRow(y,guide(group),()->{helpGroup=group;resetScroll();rebuildWidgets();});
            }
        }else{
            boolean any=false;
            if(!helpGroup.isEmpty())y=heading(y,guide(helpGroup));
            if(section==DesktopReference.Section.INTEGRATIONS && query.isEmpty()){
                y=heading(y,guide("standard"));y=paragraph(y,guide("standard_info"));
            }
            var results=query.isEmpty()?reference:reference.stream().filter(e->helpIndex.get(e.id()).contains(query))
                    .sorted(java.util.Comparator.comparingInt(e->{
                        String title=e.title().toLowerCase(java.util.Locale.ROOT);
                        return title.equals(query)?0:title.startsWith(query)?1:title.contains(query)?2:3;
                    })).toList();
            for(var entry:results){
                if(nested && entry.section()!=section || !helpGroup.isEmpty() && !entry.group().equals(helpGroup))continue;
                any=true;y=helpRow(y,entry.title(),()->openArticle(entry.id()));
            }
            if(!any)y=paragraph(y,guide(view.providers().isEmpty() && section==DesktopReference.Section.INTEGRATIONS && query.isEmpty()?"no_integrations":"none"));
        }
        endBody(y,h-9);
    }
    private Button row(int x,int y,int width,String title,boolean selected,Runnable action){
        var b=button(x,y,width,title,action);
        if(b!=null){rows.add(b);if(selected)selectedRows.add(b);}return b;
    }
    private static String portText(String key,Object... args) {
        return Component.translatable("gui.mainframe.port."+key,args).getString();
    }
    private String portRateDraft,portBatchDraft;
    private void port() {
        if(view.policies().isEmpty() || portDevice==null){paragraph(29,portText("unavailable"));return;}
        var entries=view.policies();
        var policy=entries.get(Math.floorMod(portFamily,entries.size()));
        var family=net.sprocketgames.mainframe.core.PortLimits.Family.valueOf(policy.family());
        int footer=h-21;
        var release=rightAction(ActionTone.REMOVE,footer,portText("release"),()->confirm(ActionTone.REMOVE,"port_release",
                portText("confirm_release"),portText("settings"),()->{
                    portRateDraft=portBatchDraft=null;
                    send(Action.PORT_EDIT,portDevice,net.sprocketgames.mainframe.runtime.PortMenuData.RELEASE,"",new byte[0]);
                }));
        int resetWidth=font.width(portText("reset"))+16;
        int resetX=w-12-release.getWidth()-resetWidth;
        button(ActionTone.DELETE,resetX,footer,resetWidth,portText("reset"),()->confirm(ActionTone.DELETE,"port_reset",
                portText("confirm_reset"),portText(policy.family().toLowerCase(java.util.Locale.ROOT)),()->editPort(family,6))).active=policy.delivered()>0;
        if(family!=net.sprocketgames.mainframe.core.PortLimits.Family.ENERGY){
            String clear=portText("any");
            int cw=font.width(clear)+16;
            button(ActionTone.REMOVE,resetX-cw-4,footer,cw,clear,()->editPort(family,1)).active=!policy.filter().isBlank();
        }
        propertyLabel(8,27,portText("family"));
        dropdown(59,23,100,"port_family",entries,policy,"",entry->portText(entry.family().toLowerCase(java.util.Locale.ROOT)),entry->{
            portFamily=entries.indexOf(entry);portRateDraft=portBatchDraft=null;resetScroll();
        });
        int y=beginBody(45);
        y=heading(y,tr("port_limits"));
        y=portCounter(y,family,false,policy.rate());
        y=portCounter(y,family,true,policy.batch());
        y=paragraph(y,portText("edit_unlimited"));
        y=heading(y+2,tr("port_activity"));
        y=paragraph(y,portText("delivered",number(policy.delivered())));
        if(family!=net.sprocketgames.mainframe.core.PortLimits.Family.ENERGY){
            y=heading(y+5,tr("port_filter"));
            var resource=DesktopResource.lookup(family.name().toLowerCase(java.util.Locale.ROOT),policy.filter());
            String held=portText(switch(family){case FLUID->"held_fluid";case CHEMICAL->"held_chemical";default->"held";});
            int matchWidth=font.width(held)+16,matchX=w-8-matchWidth;
            button(matchX,y,matchWidth,held,()->editPort(family,0));
            if(resource==null){
                String filter=portText("filter",policy.filter().isEmpty()?portText("all"):policy.filter());
                int lineY=y+4;
                for(var line:font.getSplitter().splitLines(filter,Math.max(24,matchX-13),net.minecraft.network.chat.Style.EMPTY)){
                    propertyLabel(8,lineY,line.getString());lineY+=font.lineHeight+2;
                }
                y=Math.max(y+20,lineY+1);
            }else y=Math.max(y+20,resourceInfo(y,resource,matchX-5));
        }
        endBody(y,footer-5);
    }
    private int portCounter(int y,net.sprocketgames.mainframe.core.PortLimits.Family family,boolean batch,int current){
        int step=batch?4:2;
        String caption=portText(batch?"batch_label":"rate_label");
        String unit=portText(family.name().toLowerCase(java.util.Locale.ROOT)+"_unit");
        String rateUnit=portText("per_tick_unit",unit);
        int unitWidth=Math.max(font.width(rateUnit),font.width(unit));
        int x=13+Math.max(font.width(portText("batch_label")),font.width(portText("rate_label")));
        int applyWidth=font.width(tr("apply"))+16,applyX=w-8-applyWidth;
        int boxWidth=Math.min(82,Math.max(36,applyX-x-64-unitWidth));
        int decreaseX=x,increaseX=x+boxWidth+24,unitsX=increaseX+24;
        propertyLabel(8,y+4,caption);
        propertyLabel(unitsX,y+4,batch?unit:rateUnit);
        String draftValue=batch?portBatchDraft:portRateDraft;
        var value=field(x+21,y+1,boxWidth,caption,draftValue==null?Integer.toString(current):draftValue);
        value.setMaxLength(7);
        value.setFilter(text->text.chars().allMatch(c->c>='0' && c<='9'));
        numberBoxes.put(new NumberKey(portDevice,family.ordinal(),batch?"port_batch":"port_rate",false),value);
        button(decreaseX,y,18,"−",()->editPort(family,step)).active=current>0;
        button(increaseX,y,18,"+",()->editPort(family,step+1)).active=current<net.sprocketgames.mainframe.core.PortLimits.MAX_LIMIT;
        var apply=button(applyX,y,applyWidth,tr("apply"),()->{
            int typed=portLimit(value.getValue());
            if(typed<0 || typed==current)return;
            clearPortDraft(batch);
            send(Action.PORT_EDIT,portDevice,net.sprocketgames.mainframe.runtime.PortMenuData.button(family,step+1),
                    Integer.toString(typed),new byte[0]);
        });
        int initial=portLimit(value.getValue());
        apply.active=initial>=0 && initial!=current;
        value.setResponder(text->{
            int typed=portLimit(text);
            if(batch)portBatchDraft=text;
            else portRateDraft=text;
            apply.active=typed>=0 && typed!=current;
        });
        return y+20;
    }
    private static int portLimit(String text){
        if(text.isEmpty())return -1;
        int value=Integer.parseInt(text);
        return value<=net.sprocketgames.mainframe.core.PortLimits.MAX_LIMIT?value:-1;
    }
    private void clearPortDraft(boolean batch){
        if(batch)portBatchDraft=null;
        else portRateDraft=null;
    }
    private void editPort(net.sprocketgames.mainframe.core.PortLimits.Family family,int operation) {
        if(operation>=2 && operation<=5)clearPortDraft(operation>=4);
        send(Action.PORT_EDIT,portDevice,net.sprocketgames.mainframe.runtime.PortMenuData.button(family,operation),"",new byte[0]);
    }
    private void editor() {
        if (draft == null) return;

        String folderLabel=tr("folder_field");
        int labelWidth=font.width(folderLabel)+5;
        int enableWidth=Math.max(font.width(tr("save_enable")),Math.max(font.width(tr("enable")),font.width(tr("disable"))))+14;
        int saveWidth=font.width(tr("save"))+14;
        int enableX=w-7-enableWidth,saveX=enableX-4-saveWidth;
        int fieldSpace=saveX-7-8-labelWidth;
        int nameWidth=fieldSpace*2/3;
        int folderX=10+nameWidth;
        field=field(7,24,nameWidth,dirty && draftNameText!=null?draftNameText:draft.name());
        windows.get(app).labels.add(new Label(folderX,27,folderLabel));
        folder=field(folderX+labelWidth,24,fieldSpace-nameWidth,folderLabel,draft.folder());
        folder.setHint(Component.translatable("mainframe.station.optional").withStyle(style->style.withColor(0x829194)));
        field.setResponder(value->{draftNameText=value;if(!value.isBlank())draft=draft.describe(value,draft.folder(),draft.priority());markDirty();});
        folder.setResponder(value->{draft=draft.describe(draft.name(),value,draft.priority());markDirty();});
        button(saveX,23,saveWidth,tr("save"),this::save);
        enableControl=button(enableX,23,enableWidth,tr(dirty ? "save_enable" : draft.enabled() ? "disable" : "enable"),() -> {
            if(!invalidFields.isEmpty() || !rawNumbers.isEmpty())return;
            var fault=draft.validation().fault();
            if((dirty || !draft.enabled()) && fault!=LogicProgram.Fault.NONE){
                showValidation(App.EDIT,"fault."+fault.name().toLowerCase(java.util.Locale.ROOT));
                statusChanged=true;
                return;
            }
            if(dirty)save(true);else request(Action.TOGGLE);
        });
        int column = sidebarLeft();
        int settingsX=column+9, settingsWidth=w-settingsX-7;
        sidebarMax=0;
        var n=selected();
        var inspector=windows.get(app);
        if(n==null){
            int y=49;
            for(var line:font.getSplitter().splitLines(tr("select_node"),settingsWidth,net.minecraft.network.chat.Style.EMPTY)){
                inspector.labels.add(new Label(settingsX,y,line.getString(),DesktopPalette.MUTED));y+=11;
            }
        }else{
            var win=inspector;
            int first=building.size(),firstLabel=win.labels.size();
            settings(n,settingsX,settingsWidth);
            var controls=building.subList(first,building.size());
            var labels=win.labels.subList(firstLabel,win.labels.size());
            int bottom=Math.max(controls.stream().mapToInt(widget->widget.getY()+widget.getHeight()-top).max().orElse(45),
                    labels.stream().mapToInt(label->label.y+font.lineHeight).max().orElse(45));
            sidebarMax=Math.max(0,bottom-inspectorEnd());
            sidebarOffset=Math.clamp(sidebarOffset,0,sidebarMax);
            for(var widget:controls) widget.setY(widget.getY()-sidebarOffset);
            controls.removeIf(widget->widget.getY()<top+43 || widget.getY()+widget.getHeight()>top+inspectorEnd());
            win.selectors.removeIf(widget->!building.contains(widget));
            labels.replaceAll(label->new Label(label.x,label.y-sidebarOffset,label.text,label.color));
            labels.removeIf(label->label.y<43 || label.y+9>inspectorEnd());
        }
        int actionY=h-36;
        String addLabel=tr("add_node")+" +";
        var add=button(7,actionY,font.width(addLabel)+14,addLabel,() -> {
            if (draft.nodes().size()>=LogicProgram.MAX_NODES) return;
            var nodes=new ArrayList<>(draft.nodes());
            int id=nodes.stream().mapToInt(LogicProgram.Node::id).max().orElse(-1)+1;
            nodes.add(newSensorNode(id));
            chosen=id;sidebarOffset=0;inputLink=-1;apply(nodes);
        });
        add.active=draft.nodes().size()<LogicProgram.MAX_NODES;
        dropdown(settingsX,h-19,settingsWidth,"priority",java.util.stream.IntStream.range(0,16).boxed().toList(),
                draft.priority(),"",priority->tr("priority",priority),priority->{
            draft=draft.describe(draft.name(),draft.folder(),priority);markDirty();
        });
        if(n!=null)button(ActionTone.REMOVE,settingsX,h-56,settingsWidth,tr("remove_node"),()->askRemoval(n.id()));
        button(ActionTone.DELETE,settingsX,actionY,settingsWidth,tr("delete_program"),()->askRemoval(-1));
        int zoomX=column-76;
        button(zoomX,actionY,16,"−",()->changeGraphZoom(zoom/1.2,left+column/2.0,top+(h-12)/2.0)).active=zoom>.45;
        button(zoomX+19,actionY,35,Math.round(zoom*100)+"%",()->changeGraphZoom(1,left+column/2.0,top+(h-12)/2.0));
        button(zoomX+57,actionY,16,"+",()->changeGraphZoom(zoom*1.2,left+column/2.0,top+(h-12)/2.0)).active=zoom<1.8;
    }
    private void confirm(ActionTone tone,String verb,String title,String subject,Runnable action){
        confirmation=new Confirmation(null,-1,title,subject,tone,verb,action);rebuildWidgets();
    }
    private void askRemoval(int nodeId){
        inputLink=-1;
        confirmation=new Confirmation(draft.id(),nodeId);
        rebuildWidgets();
    }
    private void cancelRemoval(){
        confirmation=null;
        rebuildWidgets();
    }
    private void confirmRemoval(){
        var target=confirmation;
        confirmation=null;
        if(target.action()!=null){target.action().run();rebuildWidgets();return;}
        if(target.removesNode()){
            int id=target.nodeId();
            rawNumbers.keySet().removeIf(key->key.node()==id);
            var nodes=draft.nodes().stream().filter(node->node.id()!=id)
                    .map(node->node.withSources(node.sources().stream().filter(source->source!=id).toList())).toList();
            chosen=-1;inputLink=-1;apply(nodes);
        }else{
            send(Action.DELETE,target.automation(),0,"",new byte[0]);
            rebuildWidgets();
        }
    }
    private String dialogTitle(){return confirmation.title()!=null?confirmation.title():tr(confirmation.removesNode()?"confirm_remove_node":"confirm_delete");}
    private String dialogTarget(){
        if(confirmation.subject()!=null)return confirmation.subject();
        return confirmation.removesNode()?"#"+chosen+"  "+kind(selected().kind()):draft.name();
    }
    private List<net.minecraft.util.FormattedCharSequence> dialogQuestion=List.of(),dialogSubject=List.of();
    private int dialogHeight,dialogTitleHeight;
    private void buildRemovalDialog(){
        String action=tr(confirmation.verb());
        String cancel=tr("cancel");
        int buttonWidth=Math.max(font.width(action),font.width(cancel))+16;
        int contentWidth=Math.max(font.width(dialogTitle()),font.width(dialogTarget()))+16;
        dialogWidth=Math.min(width-4,Math.max(2*buttonWidth+20,Math.min(270,contentWidth)));
        dialogQuestion=font.split(Component.literal(dialogTitle()),dialogWidth-16);
        dialogSubject=font.split(Component.literal(dialogTarget()),dialogWidth-16);
        dialogTitleHeight=7+(font.lineHeight+2)*dialogQuestion.size();
        dialogHeight=dialogTitleHeight+9+(font.lineHeight+2)*dialogSubject.size()+24;
        var editor=windows.get(confirmation.action()==null?App.EDIT:focused);
        int centreX=editor==null?width/2:editor.x+editor.width/2;
        int centreY=editor==null?(height-BAR)/2:editor.y+editor.height/2;
        dialogX=Math.clamp(centreX-dialogWidth/2,2,width-dialogWidth-2);
        dialogY=Math.clamp(centreY-dialogHeight/2,1,Math.max(1,height-BAR-dialogHeight));
        int half=(dialogWidth-20)/2;
        building=dialogButtons;
        var cancelButton=button(dialogX+8,dialogY+dialogHeight-23,half,cancel,this::cancelRemoval);
        button(confirmation.tone(),dialogX+12+half,dialogY+dialogHeight-23,half,action,this::confirmRemoval);
        dialogButtons.forEach(this::addWidget);
        setFocused(cancelButton);
    }
    private void paintRemovalDialog(Paint p,int mx,int my){
        p.layer();
        p.rect(0,0,width,height,0x67000000);
        surface(p,"frame",dialogX,dialogY,dialogWidth,dialogHeight,DesktopPalette.PANEL);
        p.rect(dialogX+2,dialogY+2,dialogWidth-4,dialogTitleHeight,positions.chrome.title);
        int y=dialogY+5;
        for(var line:dialogQuestion){p.nodeText(line,dialogX+8,y,DesktopPalette.TEXT);y+=font.lineHeight+2;}
        y=dialogY+dialogTitleHeight+8;
        for(var line:dialogSubject){p.nodeText(line,dialogX+8,y,DesktopPalette.TEXT);y+=font.lineHeight+2;}
        for(var widget:dialogButtons)control(p,widget,true,mx,my);
    }
    private static String kind(LogicProgram.Kind kind) { return tr("node."+kind.name().toLowerCase(java.util.Locale.ROOT)); }
    private void changeKind(LogicProgram.Node previous,LogicProgram.Kind kind) {
        if(previous.kind()==kind)return;
        sidebarOffset=0;
        var defaults=StationRoom.node(previous.id(),kind,previous.x(),previous.y(),List.of());
        var incoming=previous.sources().stream().filter(id->draft.nodes().stream()
                .anyMatch(source->source.id()==id && defaults.accepts(source))).limit(defaults.sockets()).toList();
        var replacement=defaults.withSources(incoming);
        var nodes=draft.nodes().stream().map(node->{
            if(node.id()==replacement.id())return replacement;
            if(!node.sources().contains(replacement.id()) || node.accepts(replacement))return node;
            return node.withSources(node.sources().stream().filter(id->id!=replacement.id()).toList());
        }).toList();
        inputLink=-1;
        apply(nodes);
    }
    private LogicProgram.Node selected() {
        return draft == null ? null : draft.nodes().stream().filter(n -> n.id()==chosen).findFirst().orElse(null);
    }
    private void select(LogicProgram.Node n) {
        if (inputLink>=0) {
            var dest=draft.nodes().stream().filter(i -> i.id()==inputLink).findFirst().orElse(null);
            inputLink=-1;
            if (dest!=null && dest.id()!=n.id() && dest.accepts(n)) {
                var edges=new ArrayList<>(dest.sources());
                if (edges.size()>=dest.sockets()) edges.clear();
                if (!edges.contains(n.id())) edges.add(n.id());
                replace(dest.withSources(edges));
            }
        } else {chosen=n.id();sidebarOffset=0;}
        rebuildWidgets();
    }
    private void settings(LogicProgram.Node n,int x,int width) {
        windows.get(app).labels.add(new Label(x,46,tr("node_settings"),positions.chrome.accent));
        int y=59;
        dropdown(x,y,width,"node_kind",List.of(LogicProgram.Kind.values()),n.kind(),
                StationScreenBase::kind,kind->changeKind(n,kind),n.kind()==LogicProgram.Kind.CLOCK?tr("timer_short"):kind(n.kind()));
        y+=18;
        if (n.kind()==LogicProgram.Kind.SENSOR || n.kind()==LogicProgram.Kind.TREND || n.kind()==LogicProgram.Kind.ACTION) {
            String role=n.kind()==LogicProgram.Kind.ACTION ? "actuator" : "sensor";
            var candidates=view.devices().stream().filter(d -> d.role().equals(role)).toList();
            var current=candidates.stream().filter(d -> d.id().equals(n.device())).findFirst();
            boolean paginate=view.devicePages()>1;
            dropdown(x,y,width,"binding",candidates,current.orElse(null),
                    this::name,
                    device->{
                        var bound=n.bind(device.id());
                        if(n.kind()!=LogicProgram.Kind.ACTION && !device.inputs().isEmpty() && !device.inputs().contains(n.input()))
                            bound=bound.settings(device.inputs().getFirst(),bound.comparison(),bound.value(),bound.band());
                        if(n.kind()==LogicProgram.Kind.ACTION && device.profileSupport()==0) bound=bound.options("",false,null,null);
                        replace(recordingDefault(n,bound));
                    },current.map(this::name).orElseGet(()->n.bindingName().isBlank()?tr("bind"):tr("rebind",n.bindingName())),this::equipment);
            y+=18;
            if(paginate) {
                button(x,y,width,tr("previous_device_page",view.devicePage()+1,view.devicePages()),
                        ()->send(Action.DEVICES,null,view.devicePage()-1,"",new byte[0])).active=view.devicePage()>0;
                button(x,y+18,width,tr("next_device_page",view.devicePage()+1,view.devicePages()),
                        ()->send(Action.DEVICES,null,view.devicePage()+1,"",new byte[0])).active=view.devicePage()+1<view.devicePages();
                y+=36;
            }
            if (n.kind()==LogicProgram.Kind.ACTION && current.isPresent() && current.get().profileSupport()>0) {
                dropdown(x,y,width,"action_mode",List.of(false,true),n.profiles(),"",profiles->tr(profiles?"transfer_action":"redstone_action"),
                        profiles->replace(n.options("",false,profiles?TransferProfile.OPEN:null,profiles?TransferProfile.CLOSED:null)));
                y+=18;
                if(n.profiles()) y=profileSettings(n,x,y,width,current.get().profileSupport()==2);
            }
            if (n.kind()!=LogicProgram.Kind.ACTION && current.isPresent()) {
                var inputs=current.get().inputs();
                dropdown(x,y,width,"node_input",inputs,n.input(),"",StationScreenBase::inputLabel,
                        input->replace(recordingDefault(n,n.settings(input,n.comparison(),n.value(),n.band()))));
                y+=18;
                if(n.input().selectable()) {
                    resourcePicker(x,y,width,"node_resource",n.input(),n.resource(),tr("any_resource"),true,
                            id->replace(recordingDefault(n,n.options(id,false,null,null))));
                    y+=36;
                }
            }
        }
        if (n.kind()==LogicProgram.Kind.THRESHOLD) {
            dropdown(x,y,width,"comparison",List.of(StarterRule.Comparison.values()),n.comparison(),"",
                    comparison->Component.translatable("gui.mainframe.comparison."+comparison.ordinal()).getString(),
                    comparison->editValue(n,n.input(),comparison,n.value(),n.band()));
            y+=18;
            y=numberField(x,y,width,tr("compare_to"),n.value(),false,h<225,value->changeNumber(value,false));
            y=numberField(x,y,width,tr("release_band"),n.band(),false,h<225,value->changeNumber(value,true));
        }
        if(n.kind()==LogicProgram.Kind.DELAY) {
            dropdown(x,y,width,"delay_mode",List.of(false,true),n.delayOff(),"",off->tr(off?"delay_off":"delay_on"),
                    off->replace(n.options("",off,null,null)));
            y+=18;
        }
        if (n.kind()==LogicProgram.Kind.CLOCK || n.kind()==LogicProgram.Kind.DELAY || n.kind()==LogicProgram.Kind.TREND) {
            dropdown(x,y,width,"time_unit",List.of(TimeUnit.values()),timeUnit,"",
                    unit->tr(unit==TimeUnit.SECONDS?"seconds":"time_ticks"),unit->timeUnit=unit);
            y+=18;
            String title=tr(switch(n.kind()) {
                case CLOCK -> "timer_period";
                case DELAY -> "delay_time";
                default -> "history_window";
            });
            boolean seconds=timeUnit==TimeUnit.SECONDS;
            y=numberField(x,y,width,title,n.value(),seconds,false,value->changeNumber(value,false));
            if(n.kind()==LogicProgram.Kind.CLOCK)
                y=numberField(x,y,width,tr("timer_on"),n.band(),seconds,false,value->changeNumber(value,true));
        }
        if (n.sockets()>0) {
            button(x,y,width,tr(inputLink==n.id() ? "pick_source" : "connect"),() -> {inputLink=n.id(); rebuildWidgets();});
            if(n.sources().size()>1){
                tint(dropdown(x,y+18,width,"disconnect_input",n.sources(),null,this::sourceLabel,
                        id->disconnectInput(n,id),tr("disconnect_input")),ActionTone.REMOVE);
            }else{
                var disconnect=button(ActionTone.REMOVE,x,y+18,width,tr("disconnect_input"),()->disconnectInput(n,n.sources().getFirst()));
                disconnect.active=!n.sources().isEmpty();
            }
        }
    }
    private String sourceLabel(int id) {
        for(var node:draft.nodes())if(node.id()==id)return "#"+id+"  "+kind(node.kind())+"  "+summary(node);
        return "#"+id;
    }
    private void disconnectInput(LogicProgram.Node destination,int source) {
        inputLink=-1;
        var sources=new ArrayList<>(destination.sources());
        sources.remove(Integer.valueOf(source));
        replace(destination.withSources(sources));
    }
    private LogicProgram.Node recordingDefault(LogicProgram.Node prior,LogicProgram.Node next) {
        if(next.kind()!=LogicProgram.Kind.TREND || prior.value()!=20) return next;
        int interval=view.recordings().stream().filter(r->r.device().equals(next.device()) && r.input()==next.input()
                && r.resource().equals(next.resource())).mapToInt(StationView.Recording::ticks).findFirst().orElse(20);
        return next.settings(next.input(),next.comparison(),Math.max(20,interval),next.band());
    }
    private void scrollSidebar(int amount) {
        sidebarOffset=Math.clamp(sidebarOffset+amount,0,sidebarMax);
        rebuildWidgets();
    }
    private int profileSettings(LogicProgram.Node n,int x,int y,int width,boolean items) {
        dropdown(x,y,width,"profile_condition",List.of(false,true),editingOff,"",off->tr(off?"profile_off":"profile_on"),off->editingOff=off);
        var profile=editingOff?n.offProfile():n.onProfile();
        Consumer<TransferProfile> update=p->replace(n.options("",false,editingOff?n.onProfile():p,editingOff?p:n.offProfile()));
        dropdown(x,y+18,width,"profile_gate",List.of(true,false),profile.open(),"",open->tr(open?"gate_open":"gate_closed"),
                open->update.accept(new TransferProfile(open,profile.mode(),profile.items())));
        y+=36;
        if(!items) return y;
        dropdown(x,y,width,"filter_mode",List.of(TransferProfile.Mode.values()),profile.mode(),"",
                mode->tr("filter_"+mode.name().toLowerCase(java.util.Locale.ROOT)),
                mode->update.accept(new TransferProfile(profile.open(),mode,profile.items())));
        y+=18;
        if(profile.mode()==TransferProfile.Mode.ANY) return y;
        if(profile.items().size()<TransferProfile.MAX_ITEMS) {
            resourcePicker(x,y,width,"filter_item",StarterRule.Input.ITEM_COUNT,"",tr("add_item"),false,id->{
                var listed=new java.util.HashSet<>(profile.items()); listed.add(id);
                update.accept(new TransferProfile(profile.open(),profile.mode(),listed));
            });
            y+=36;
        }
        if(profile.items().isEmpty()){
            windows.get(app).labels.add(new Label(x,y,tr(profile.mode()==TransferProfile.Mode.ALLOW?"empty_allow":"empty_block")));
            y+=14;
        }
        for(String id:new java.util.TreeSet<>(profile.items())) {
            var item=DesktopResource.lookup("item",id);
            var remove=button(ActionTone.REMOVE,x,y,width,"− "+item.label(),()->{
                var listed=new java.util.HashSet<>(profile.items());listed.remove(id);
                update.accept(new TransferProfile(profile.open(),profile.mode(),listed));
            });identify(remove,item);
            y+=18;
        }
        return y;
    }
    private LogicProgram.Node source(LogicProgram.Node n) {
        return n.sources().isEmpty()?null:draft.nodes().stream().filter(node->node.id()==n.sources().getFirst()).findFirst().orElse(null);
    }
    private int numberField(int x,int y,int width,String label,long value,boolean seconds,boolean inline,LongConsumer edit) {
        int labelSpace=inline?Math.max(0,Math.min(font.width(label)+5,width-28)):0;
        String caption=inline?font.plainSubstrByWidth(label,Math.max(0,labelSpace-4)):label;
        windows.get(app).labels.add(new Label(x,y+(inline?4:1),caption));
        var node=selected();
        boolean compare=node.kind()==LogicProgram.Kind.THRESHOLD;
        var source=source(node);
        boolean percent=compare && source!=null && source.input().percentage();
        boolean signed=compare && label.equals(tr("compare_to")) && source!=null && source.kind()==LogicProgram.Kind.TREND;
        String formatted=seconds?seconds(value):percent?java.math.BigDecimal.valueOf(value,2).stripTrailingZeros().toPlainString():Long.toString(value);
        var box=field(x+labelSpace,y+(inline?0:11),width-labelSpace,label,formatted);
        var key=new NumberKey(draft.id(),chosen,label,seconds);
        numberBoxes.put(key,box);
        box.setMaxLength(22);
        box.setFilter(text->text.matches((signed?"-?":"")+"[0-9]*"+(seconds || percent?"(\\.[0-9]{0,2})?":"")));
        box.setResponder(text->{
            long number;
            try {
                var amount=new java.math.BigDecimal(text);
                number=amount.multiply(java.math.BigDecimal.valueOf(seconds?20:percent?100:1)).longValueExact();
                if(!compare && (number>Integer.MAX_VALUE || node.kind()==LogicProgram.Kind.TREND && number<1)
                        || !signed && number<0 || percent && (number < -10000 || number > 10000))
                    throw new IllegalArgumentException();
            } catch(IllegalArgumentException | ArithmeticException invalid) {
                markDirty();
                rawNumbers.put(key,text);
                invalidFields.put(box,tr(seconds?"invalid_seconds":"invalid_number"));
                box.setTextColor(0xffffc3ad);
                return;
            }
            rawNumbers.remove(key);
            invalidFields.remove(box);
            box.setTextColor(0xffe0e0e0);
            edit.accept(number);
        });
        if(rawNumbers.containsKey(key))box.setValue(rawNumbers.get(key));
        return y+(inline?18:28);
    }
    private void changeNumber(long number,boolean band) {
        var n=selected();
        if(n==null || number==(band?n.band():n.value()))return;
        var updated=n.settings(n.input(),n.comparison(),band?n.value():number,band?number:n.band());
        draft=draft.withNodes(draft.nodes().stream().map(node->node.id()==n.id()?updated:node).toList());
        markDirty();
    }
    private static String inputLabel(StarterRule.Input input) {
        return Component.translatable("gui.mainframe.input."+input.ordinal()).getString();
    }
    private static String seconds(long ticks) {
        return java.math.BigDecimal.valueOf(ticks*5L,2).stripTrailingZeros().toPlainString();
    }
    private String duration(long ticks) {
        return timeUnit==TimeUnit.SECONDS?tr("short_seconds",seconds(ticks)):tr("ticks",ticks);
    }
    private void editValue(LogicProgram.Node n,StarterRule.Input input,StarterRule.Comparison comparison,long value,long band) {
        replace(n.settings(input,comparison,value,band));
    }
    private void replace(LogicProgram.Node edit) {
        var prior=selected();
        if(prior!=null && edit.id()==prior.id() && edit.kind()!=prior.kind())rawNumbers.keySet().removeIf(key->key.node()==edit.id());
        apply(draft.nodes().stream().map(n -> n.id()==edit.id() ? edit : n).toList());
    }
    private void apply(List<LogicProgram.Node> nodes) {
        String name=field==null || field.getValue().isBlank() ? draft.name() : field.getValue();
        draft=draft.describe(name,folder==null?draft.folder():folder.getValue(),draft.priority()).withNodes(nodes);
        markDirty(); rebuildWidgets();
    }
    private void save() { save(false); }
    private void save(boolean enable) {
        if (draft==null || !invalidFields.isEmpty() || !rawNumbers.isEmpty()) return;
        String name=field==null || field.getValue().isBlank() ? draft.name() : field.getValue();
        draft=draft.describe(name,folder==null?draft.folder():folder.getValue(),draft.priority()).enabled(false);
        var one=new ProgramBook();
        var result=one.saveResult(draft,0);
        if(result!=ProgramBook.EditResult.APPLIED) { showValidation(App.EDIT,result.noticeKey());statusChanged=true;return; }
        dirty=enable; send(enable?Action.SAVE_ENABLE:Action.SAVE,draft.id(),0,"",one.bytes(false));
    }
    protected void paint(Paint p,int mouseX,int mouseY) {
        chartMouseX=mouseX;chartMouseY=mouseY;
        var theme=positions.chrome;
        p.rect(0,0,width,height,positions.background.background);
        if(loggingIn()){
            login(p);
            return;
        }
        loginComplete=true;
        if(workspaceRestoring){
            String waiting=tr("restoring");p.text(waiting,(width-font.width(waiting))/2,height/2,DesktopPalette.TEXT);return;
        }
        long now=System.nanoTime();
        transitions.values().removeIf(tr->tr.progress(now)>=1);
        for(var item:order){
            if(!visible(item))continue;
            context(item);
            var win=windows.get(item);
            var motion=transitions.get(item);
            p.layer();
            if(motion!=null){
                var rect=motion.at(now);float sx=rect.w/(float)w,sy=rect.h/(float)win.height;
                p.transform(rect.x-Math.round(left*sx),rect.y-Math.round(top*sy),sx,sy);
            }
            p.clip(left,top,w,win.height);
            surface(p,"frame",left,top,w,win.height,DesktopPalette.PANEL);
            p.rect(left+2,top+2,w-4,16,item==focused?theme.title:0xff37464a);
            p.rect(left+2,top+18,w-4,1,item==focused?theme.accent:0xff566365);
            p.icon(item,left+4,top+5,10);
            int titleWidth=w-(win.helpControl==null?76:93);
            p.text(fit(label(item),titleWidth),left+20,top+5,0xffe8efde);
            paintContents(p);
            if(hasDivider()){
                int y=top+dividerY()+DIVIDER_HEIGHT/2;
                boolean highlighted=item==focused && !launcher && confirmation==null && openDropdown==null
                        && (draggingPropertiesDivider || onPropertiesDivider(mouseX,mouseY));
                p.rect(left+7,y,w-14,1,highlighted?theme.accent:0xff566365);
                p.rect(left+(w-24)/2,y-1,24,3,highlighted?theme.accent:DesktopPalette.MUTED);
            }
            for(var widget:windows.get(item).widgets)
                control(p,widget,colourPicker==null && confirmation==null && item==focused && !launcher && (openDropdown==null || widget==searchBox),mouseX,mouseY);
            int lineY=top+win.height-5-win.footerLines.size()*(font.lineHeight+2);
            for(var line:win.footerLines){
                p.nodeText(line,left+7,lineY,AMBER);
                lineY+=font.lineHeight+2;
            }
            p.sprite("grip",left+w-9,top+win.height-9,7,7);
            paintTracks(p);
            var selectors=windows.get(item).selectors;
            if(!selectors.isEmpty()){
                for(var selector:selectors){
                    int x=selector.getX()+selector.getWidth()-11,y=selector.getY()+7;
                    int color=selector.active?0xffe8efde:0xff929b99;
                    p.rect(x,y,5,1,color);
                    p.rect(x+1,y+1,3,1,color);
                    p.rect(x+2,y+2,1,1,color);
                }
            }
            p.unclip();if(motion!=null)p.endCanvas();
        }
        for(var entry:transitions.entrySet())if(entry.getValue().leaving()){
            var motion=entry.getValue();var rect=motion.at(now);int alpha=(int)(200*(1-motion.progress(now)))<<24;
            p.layer();p.rect(rect.x,rect.y,rect.w,rect.h,alpha|0x26383b);
            p.rect(rect.x+1,rect.y+1,Math.max(1,rect.w-2),Math.min(15,rect.h),alpha|(theme.title&0xffffff));
            if(rect.w>55 && rect.h>=16)p.text(fit(label(entry.getKey()),rect.w-8),rect.x+4,rect.y+3,alpha|0xd3e3df);
        }
        if(focused!=null)context(focused);
        p.layer();
        p.rect(0,height-BAR,width,BAR,0xff13272a);
        startMenu.paint(p,mouseX,mouseY,theme,now,menuFraction(now),launcher && confirmation==null);
        for(var widget:desktop)if(widget.getY()>=height-BAR)control(p,widget,confirmation==null && openDropdown==null,mouseX,mouseY);
        var activeButton=taskButtons.get(focused);
        if(activeButton!=null)p.rect(activeButton.getX()+2,activeButton.getY()+activeButton.getHeight()-3,activeButton.getWidth()-4,1,theme.accent);
        if(taskTrack!=null)taskTrack.draw(p,theme.title,5);
        if(minecraft.level!=null){
            long time=worldTime();
            int minutes=(int)((Math.floorMod(time,24000L)*60/1000+360)%1440);
            p.text(String.format(java.util.Locale.ROOT,"%02d:%02d",minutes/60,minutes%60),width-TRAY+17,height-BAR+2,0xffd8eee5);
            p.text(tr("day",Math.floorDiv(time,24000L)+1),width-TRAY+17,height-BAR+12,0xffadcbc5);
            int x=width-TRAY+1,y=height-BAR+7;
            if(minecraft.level.isRaining() || minecraft.level.isThundering()){
                p.rect(x,y+2,12,4,0xffb7ccd1);p.rect(x+3,y,6,3,0xffb7ccd1);
                if(minecraft.level.isThundering()){p.rect(x+6,y+5,3,3,0xffffce62);p.rect(x+4,y+8,3,2,0xffffce62);}
                else {p.rect(x+2,y+7,1,3,0xff72bcee);p.rect(x+8,y+7,1,3,0xff72bcee);}
            }else if(minutes<360 || minutes>=1080){
                p.rect(x+2,y,8,8,0xffcad8eb);p.rect(x+5,y-1,6,6,0xff13272a);
            }else{
                p.rect(x+3,y+1,6,6,0xffffcd67);p.rect(x+5,y-2,2,2,0xffffcd67);
                p.rect(x+5,y+8,2,2,0xffffcd67);p.rect(x,y+3,2,2,0xffffcd67);p.rect(x+10,y+3,2,2,0xffffcd67);
            }
        }
        if(colourPicker!=null){
            p.layer();colourPicker.paint(p,font,theme,mouseX,mouseY);
            for(int i=DesktopColourPicker.PRESETS.length;i<colourPicker.controls.size();i++)control(p,colourPicker.controls.get(i),true,mouseX,mouseY);
        }else if(confirmation!=null){
            paintRemovalDialog(p,mouseX,mouseY);
        }else if(dropdownMenu!=null){
            p.layer();
            dropdownMenu.paint(p,mouseX,mouseY,theme);
        }else if(!movingWindow && !resizing && !pressed) paintTooltip(p,mouseX,mouseY);
        notifications.paint(p,font,theme,width,height-BAR,mouseX,mouseY,clockMillis(),animationsEnabled());
    }
    private static void surface(Paint p,String type,int x,int y,int w,int h,int fill){
        p.rect(x,y,w,h,fill);p.sprite(type,x,y,w,h);
    }
    private String fit(String value,int max){
        if(font.width(value)<=max)return value;
        return font.plainSubstrByWidth(value,Math.max(0,max-font.width("…")))+"…";
    }
    private void paintTooltip(Paint p,int mx,int my){
        var widgets=my>=height-BAR || launcher || focused==null?desktop:windows.get(focused).widgets;
        if(focused!=null && !launcher && my<height-BAR){
            var help=windows.get(focused).helpControl;
            if(help!=null && help.isMouseOver(mx,my) && openDropdown==null && confirmation==null){
                tooltip(p,font,guide("node_link"),mx,my,width,height);return;
            }
            if(focused==App.MONITOR && boardDraft!=null && selectedWidget<0 && widgetPropertiesTab!=null
                    && mx>=widgetPropertiesTab.getX() && mx<widgetPropertiesTab.getX()+widgetPropertiesTab.getWidth()
                    && my>=widgetPropertiesTab.getY() && my<widgetPropertiesTab.getY()+widgetPropertiesTab.getHeight()){
                tooltip(p,font,tr("select_widget_hint"),mx,my,width,height);return;
            }
            var listWindow=windows.get(focused);
            if(listWindow.directoryTable!=null && openDropdown==null && confirmation==null){
                int x=mx-listWindow.x-8,y=my-listWindow.y-listWindow.tableY;
                if(listWindow.directoryTable.header(x,y,listWindow.tablePan)!=null){
                    tooltip(p,font,tr((focused==App.DEVICES?view.directoryPages():view.programPages())>1?"sort_page":"sort_column"),mx,my,width,height);
                    return;
                }
                var entry=listWindow.directoryTable.row(x,y,listWindow.offset);
                if(entry!=null){tooltip(p,font,entry.tip(),mx,my,width,height);return;}
            }
            if(focused==App.DISPLAYS && displayTable!=null && confirmation==null){
                var win=windows.get(focused);
                var line=displayTable.row(mx-win.x-8,my-win.y-DISPLAY_TABLE_Y,win.offset);
                if(line!=null){tooltip(p,font,line.tip(),mx,my,width,height);return;}
            }
            if(focused==App.ANALYTICS && analyticsTable!=null && openDropdown==null && confirmation==null){
                var win=windows.get(focused);
                if(!chart() && (analyticPage.equals("storage")?storagePaged || view.archive().more():view.loggingPages()>1)
                        && analyticsTable.header(mx-win.x-7,my-win.y-analyticsTableY,analyticsPan)!=null){
                    tooltip(p,font,tr("sort_page"),mx,my,width,height);return;
                }
                var line=analyticsTable.row(mx-win.x-7,my-win.y-analyticsTableY,win.offset);
                if(line!=null){tooltip(p,font,line.tip(),mx,my,width,height);return;}
            }
            if(focused==App.ANALYTICS && chart() && sourceMode==null && !periodStats && !rangeEditor && hoveredReadings!=null && openDropdown==null && confirmation==null){
                var win=windows.get(App.ANALYTICS);
                int x0=Math.max(0,win.x+3),y0=Math.max(0,win.y+20);
                int x1=Math.min(width,win.x+win.width-3),y1=Math.min(height-BAR,win.y+win.height-3);
                if(x1>x0 && y1>y0){
                    if(chartTip==null || tipAreaWidth!=x1-x0 || tipAreaHeight!=y1-y0){
                        tipAreaWidth=x1-x0;tipAreaHeight=y1-y0;
                        chartTip=TooltipLayout.measure(font,hoverText,tipAreaWidth,tipAreaHeight);
                    }
                    chartTip.draw(p,mx,my,x0,y0,x1,y1);
                }
                return;
            }
            if(focused==App.PROCESSES && processTip(p,mx,my))return;
            for(var icon:windows.get(focused).resources){
                if(mx>=left+icon.x() && mx<left+icon.x()+16 && my>=top+icon.y() && my<top+icon.y()+16){
                    tooltip(p,font,icon.resource().label(),mx,my,width,height);return;
                }
            }
            for(var badge:windows.get(focused).badges){
                int x=left+badge.x,y=top+badge.y;
                if(mx>=x && mx<x+14 && my>=y && my<y+12){
                    var lines=font.getSplitter().splitLines(badge.tip,Math.min(width-22,188),net.minecraft.network.chat.Style.EMPTY);
                    int tw=lines.stream().mapToInt(font::width).max().orElse(0)+8,th=lines.size()*11+6;
                    int tx=Math.clamp(mx+5,1,Math.max(1,width-tw)),ty=Math.clamp(my+9,1,Math.max(1,height-th));
                    surface(p,"panel",tx,ty,tw,th,DesktopPalette.FIELD);
                    for(var line:lines){p.text(line.getString(),tx+4,ty+3,DesktopPalette.TEXT);ty+=11;}return;
                }
            }
        }
        for(var widget:widgets){
            if(!(widget instanceof Button b) || !b.isMouseOver(mx,my))continue;
            String title=b.getMessage().getString();
            boolean selector=focused!=null && windows.get(focused).selectors.contains(b);
            var resource=resourceControls.get(b);
            if(resource==null && !swatches.containsKey(b) && !buttonIcons.containsKey(b) && font.width(title)<=b.getWidth()-(selector?18:8))continue;
            tooltip(p,font,resource==null?title:resource.label(),mx,my,width,height);return;
        }
    }
    static void tooltip(Paint p,net.minecraft.client.gui.Font font,String value,int mx,int my,int width,int height){
        TooltipLayout.measure(font,value,width,height).draw(p,mx,my,0,0,width,height);
    }
    private record TooltipLayout(List<net.minecraft.util.FormattedCharSequence> lines,int width,int height,int lineHeight){
        static TooltipLayout measure(net.minecraft.client.gui.Font font,String text,int width,int height){
            var lines=font.split(Component.literal(text),Math.max(1,Math.min(260,width-10)));
            int count=Math.min(lines.size(),Math.max(0,(height-7)/(font.lineHeight+1)));
            if(count<lines.size())lines=lines.subList(0,count);
            int tw=lines.stream().mapToInt(font::width).max().orElse(0)+8;
            return new TooltipLayout(lines,Math.min(width,tw),Math.min(height,count*(font.lineHeight+1)+5),font.lineHeight+1);
        }
        void draw(Paint p,int mx,int my,int x0,int y0,int x1,int y1){
            int x=mx+5+width<=x1?mx+5:mx-width-5;
            int y=my+13+height<=y1?my+13:my-height-3;
            x=Math.clamp(x,x0,x1-width);y=Math.clamp(y,y0,y1-height);
            surface(p,"panel",x,y,width,height,DesktopPalette.FIELD);
            for(var line:lines){p.nodeText(line,x+4,y+3,DesktopPalette.TEXT);y+=lineHeight;}
        }
    }
    private void control(Paint p,AbstractWidget widget,boolean interactive,int mx,int my){
        if(!widget.visible)return;
        int x=widget.getX(),y=widget.getY(),ww=widget.getWidth(),hh=widget.getHeight();
        var theme=positions.chrome;
        boolean hover=interactive && widget.isMouseOver(mx,my),focus=interactive && widget.isFocused();
        if(widget instanceof EditBox){
            surface(p,"inset",x-4,y-4,ww+8,hh+6,DesktopPalette.FIELD);
            if(focus)p.rect(x-2,y+hh,ww+4,1,theme.accent);
            p.widget(widget,interactive);return;
        }
        if(!(widget instanceof Button b)){p.widget(widget,interactive);return;}
        var checked=checks.get(b);
        if(checked!=null){DesktopCheckbox.paint(p,font,x,y+(hh-10)/2,ww,b.getMessage().getString(),checked,b.active,hover||focus);return;}
        var swatch=swatches.get(b);
        if(swatch!=null){p.rect(x,y+2,ww,hh-4,hover||focus?theme.accent:DesktopPalette.MUTED);p.rect(x+2,y+4,ww-4,hh-8,swatch);return;}
        boolean row=rows.contains(b),selected=selectedRows.contains(b);
        var hardware=hardwareRows.get(b);
        int color=!b.active?0xff2e3a3e:hover || selected?theme.title:row?(hardware==null?DesktopPalette.PANEL:SIDEBAR_FILL):DesktopPalette.CONTROL;
        var tone=actionTones.get(b);
        if(b.active && tone!=null)color=hover?tone.hover:tone.normal;
        if(row){
            p.rect(x,y,ww,hh,color);p.rect(x,y+hh-1,ww,1,0xff435457);
            if(selected)p.rect(x,y+2,2,hh-4,theme.accent);
        }else surface(p,hover && pressed?"inset":"raised",x,y,ww,hh,color);
        if(focus)p.rect(x+3,y+hh-3,ww-6,1,theme.accent);
        String title=b.getMessage().getString();
        String icon=buttonIcons.get(b);
        if(icon!=null){
            p.sprite(icon,x+(ww-12)/2,y+(hh-12)/2,12,12);
            return;
        }
        if(title.equals("‹") || title.equals("›")){
            int centre=x+ww/2,mid=y+hh/2,dir=title.equals("›")?1:-1;
            for(int i=-2;i<=2;i++)p.rect(centre+dir*(1-Math.abs(i)),mid+i,1,1,b.active?DesktopPalette.TEXT:DesktopPalette.MUTED);
            return;
        }
        if(title.equals("−") || title.equals("×")){
            p.sprite(title.equals("×")?"close":"minimise",x+(ww-7)/2,y+(hh-7)/2,7,7);
            return;
        }
        boolean selector=app!=null && windows.get(app)!=null && windows.get(app).selectors.contains(b);
        var resource=resourceControls.get(b);
        if(resource!=null){
            p.resource(resource,x+4,y+(hh-16)/2);
            if(hardware!=null){
                int titleColor=hardware.missing?0xff80918e:DesktopPalette.TEXT;
                int valueColor=hardware.missing?0xff81918e:DesktopPalette.MUTED;
                if(hardware.missing)p.rect(x+4,y+(hh-16)/2,16,16,0x99223136);
                var gauge=hardware.gauge;
                int textY=y+(hh-(gauge==null?19:22))/2;
                if(gauge!=null && (gauge.color==RED || gauge.color==AMBER))valueColor=gauge.color;
                p.text(fit(title,ww-(hardware.heatIcon==null?28:41)),x+23,textY,titleColor);
                if(hardware.heatIcon!=null)p.sprite(hardware.heatIcon,x+ww-14,textY,10,10);
                p.text(fit(hardware.summary,ww-28),x+23,textY+10,valueColor);
                if(gauge!=null)p.progress(x+23,textY+20,ww-28,2,gauge.value,gauge.capacity,gauge.color);
                return;
            }
            p.text(fit(title,ww-(selector?36:27)),x+23,y+(hh-8)/2,b.active?DesktopPalette.TEXT:DesktopPalette.MUTED);
            return;
        }
        String line=fit(title,ww-(selector?18:8));
        int tx=row?x+5:x+Math.max(3,(ww-(selector?10:0)-font.width(line))/2);
        p.text(line,tx,y+(hh-8)/2+(pressed && hover?1:0),b.active?DesktopPalette.TEXT:DesktopPalette.MUTED);
    }
    private void login(Paint p){
        long elapsed=Math.max(0,clockMillis()-loginStarted);
        boolean animate=minecraft.options.screenEffectScale().get()>0;
        int shrink=animate && elapsed>610?(int)Math.min(50,(elapsed-610)*50/170):0;
        int boxW=Math.min(166,width-8)-shrink*2,boxH=58-shrink;
        int x=(width-boxW)/2,y=(height-boxH)/2;
        surface(p,"frame",x,y,boxW,boxH,DesktopPalette.PANEL);
        p.rect(x+2,y+2,boxW-4,Math.min(11,boxH-4),positions.chrome.title);
        if(shrink>0)return;
        p.head(x+9,y+20,24);
        String player=minecraft.getUser().getName();
        p.text(fit(player,boxW-51),x+41,y+17,DesktopPalette.TEXT);
        p.text(tr("logging_in"),x+41,y+29,DesktopPalette.MUTED);
        surface(p,"inset",x+41,y+43,boxW-50,8,DesktopPalette.FIELD);
        for(int i=0;i<9;i++)p.rect(x+45+i*11,y+46,8,2,(i+(animate?(int)(elapsed/80):0))%5<3?positions.chrome.accent:positions.chrome.title);
    }
    private void paintContents(Paint p){
        var contents=windows.get(app);
        if(contents.directoryTable!=null)contents.directoryTable.paint(p,left+8,top+contents.tableY,contents.offset,contents.tablePan,positions.chrome.accent,contents.tableSelection,2);
        for(int line:contents.dividers)p.rect(left+8,top+line,w-24,1,0xff43595b);
        if(app==App.PROCESSES)paintProcesses(p);
        if(app==App.ANALYTICS && analyticsTable!=null){
            boolean storage=analyticPage.equals("storage");
            if(storage)p.progress(left+8,top+57,w-23,4,view.stored(),view.diskSize(),positions.chrome.accent);
            analyticsTable.paint(p,left+7,top+analyticsTableY,windows.get(app).offset,analyticsPan,positions.chrome.accent,storage?storageSelection:chart()?null:selectedLog,storage || chart()?-1:4);
        }
        if(app==App.DISPLAYS)panelPreview(p);
        if(app==App.EDIT && draft!=null){
            drawGraph(p);
            int divider=left+sidebarLeft();
            int footer=editorFooterTop();
            p.rect(divider,top+43,1,footer-43,0xff43595b);
            p.rect(left+7,top+footer,w-14,1,0xff43595b);
        }
        if(app==App.HELP)drawHelpDiagram(p);
        if(app==App.HARDWARE){
            var sidebar=hardwareSidebar(w,h);
            int x=sidebar==null?8:sidebar.detailsX();
            if(sidebar!=null){
                int paneWidth=sidebar.right-SIDEBAR_LEFT,paneHeight=sidebar.bottom-SIDEBAR_TOP;
                p.rect(left+SIDEBAR_LEFT,top+SIDEBAR_TOP,paneWidth,paneHeight,SIDEBAR_EDGE);
                p.rect(left+SIDEBAR_LEFT+1,top+SIDEBAR_TOP+1,paneWidth-2,paneHeight-2,SIDEBAR_FILL);
            }
            for(int line:hardwareDividers)p.rect(left+x,top+line,w-x-18,1,0xff47595b);
            for(var m:hardwareMeters)p.progress(left+m.x,top+m.y,m.width,5,m.gauge.value,m.gauge.capacity,m.gauge.color);
            for(var f:hardwareFigures){
                p.canvas(left+f.x,top+f.y,f.scale);p.text(f.text,0,0,f.color);p.endCanvas();
            }
        }
        for(var icon:windows.get(app).resources)p.resource(icon.resource(),left+icon.x(),top+icon.y());
        for(var label:windows.get(app).labels)
            p.text(label.text(),left+label.x(),top+label.y(),label.color());
        for(var badge:windows.get(app).badges){
            p.sprite(badge.icon,left+badge.x,top+badge.y,10,10);
            p.text(fit(badge.text,w-badge.x-28),left+badge.x+15,top+badge.y+1,badge.color);
        }
        if(app==App.MONITOR && displayedBoard()!=null){
            var board=displayedBoard();float scale=boardScale(board);
            p.clip(left+8,top+boardTop(),w-16,boardHeight());
            p.canvas(boardX(board,scale),boardY(board,scale),scale);
            boolean readings=boardDraft==null || hasDraftReadings();
            int hover=boardDraft==null && focused==App.MONITOR && confirmation==null && !launcher && onCanvas(chartMouseX,chartMouseY)
                    ?board.commandAt((chartMouseX-boardX(board,scale))/scale,(chartMouseY-boardY(board,scale))/scale):-1;
            DashboardPainter.draw(board,readings?view.widgetValues():List.of(),readings?view.widgetCharts():java.util.Map.of(),new DashboardPainter.Surface(){
                public void background(Board b){
                    DashboardPainter.Surface.super.background(b);
                    if(boardDraft!=null)drawBoardGrid(p,b,scale);
                }
                public void item(String id,int x,int y,int size){var icon=DesktopResource.lookup("item",id);if(icon!=null){p.canvas(x,y,size/16f);p.resource(icon,0,0);p.endCanvas();}}
                public void text(String value,int x,int y,int colour,int scale){p.canvas(x,y,scale);p.text(value,0,0,colour);p.endCanvas();}
                public void rect(int x,int y,int w,int h,int color){p.rect(x,y,w,h,color);}
                public void text(String value,int x,int y,int color){p.text(value,x,y,color);}
            },hover,pressed);
            if(app==App.MONITOR && boardDraft!=null){
                p.rect(board.width()-5,board.height()-5,5,5,board.accent());
            }
            if(app==App.MONITOR && boardDraft!=null && selectedWidget>=0 && selectedWidget<board.widgets().size()){
                var widget=board.widgets().get(selectedWidget);p.rect(widget.x(),widget.y(),widget.width(),1,0xffe5be79);
                p.rect(widget.x(),widget.y(),1,widget.height(),0xffe5be79);
                p.rect(widget.x()+widget.width()-1,widget.y(),1,widget.height(),0xffe5be79);
                p.rect(widget.x(),widget.y()+widget.height()-1,widget.width(),1,0xffe5be79);
                p.rect(widget.x()+widget.width()-5,widget.y()+widget.height()-5,5,5,0xffe5be79);
            }
            p.endCanvas();p.unclip();
        }
        if(app==App.ANALYTICS && chart())drawChart(p);
    }
    private void drawBoardGrid(Paint p,Board board,float scale){
        int stride=GRID;
        while(stride*scale<6)stride*=2;
        int x0=boardX(board,scale),y0=boardY(board,scale);
        int firstX=Math.max(1,(int)Math.ceil((left+8-x0)/(scale*stride)))*stride;
        int firstY=Math.max(1,(int)Math.ceil((top+boardTop()-y0)/(scale*stride)))*stride;
        int endX=Math.min(board.width(),(int)Math.ceil((left+w-8-x0)/scale));
        int endY=Math.min(board.height(),(int)Math.ceil((top+boardTop()+boardHeight()-y0)/scale));
        for(int gx=firstX;gx<endX;gx+=stride)for(int gy=firstY;gy<endY;gy+=stride)p.rect(gx,gy,1,1,0x5986a6a3);
    }
    private String statusText(App item){
        if(item==App.DISPLAYS && !panelError.isEmpty())return panelError;
        if(item==App.MONITOR && boardDraft!=null && !widgetNumberError.isEmpty())return widgetNumberError;
        String notice=view.notice();
        var owner=noticeApp==null?focused:noticeApp;
        String status=!notice.isEmpty() && !toastNotice(notice) && owner==item
                ? tr(notice) : item==localErrorApp?localError:"";
        if(status.isEmpty() && item==App.MONITOR && boardDraft!=null && widgetTab && selectedWidget>=0 && selectedWidget<boardDraft.widgets().size()){
            var widget=currentWidget();
            status=ThresholdMode.of(widget).advisory(widget);
        }
        if(item==App.EDIT && draft!=null && !rawNumbers.isEmpty())
            status=tr(rawNumbers.keySet().stream().anyMatch(NumberKey::seconds)?"invalid_seconds":"invalid_number");
        else if(item==App.EDIT && draft!=null && dirty && draft.nodes().stream().anyMatch(n ->
                n.kind()==LogicProgram.Kind.CLOCK && (n.band()<1 || n.value()<n.band())))
            status=tr("fault.invalid_timer");
        if(status.isEmpty() && item==App.EDIT && draft!=null && draft.enabled() && !dirty && chosen>=0) {
            var signal=view.signals().getOrDefault(chosen,LogicProgram.Signal.UNKNOWN);
            status=tr("state."+signal.name().toLowerCase(java.util.Locale.ROOT));
            if(view.windows().containsKey(chosen)) status+="  "+tr("actual_window",duration(view.windows().get(chosen)));
        }
        if(status.isEmpty() && item==App.EDIT && draft!=null && dirty)status=tr("unsaved");
        return status;
    }

    private final java.util.Map<Integer,NodeLayout> nodeLayouts=new java.util.HashMap<>();
    private final java.util.Map<Integer,LogicProgram.Node> nodeIndex=new java.util.HashMap<>();
    private LogicProgram measuredDraft;
    private StationView measuredView;
    private TimeUnit measuredUnit;
    private net.minecraft.locale.Language measuredLanguage;
    private int minNodeX,minNodeY,maxNodeX,maxNodeY;
    private void measureNodes(){
        var language=net.minecraft.locale.Language.getInstance();
        if(draft==measuredDraft && view==measuredView && timeUnit==measuredUnit && language==measuredLanguage)return;
        nodeIndex.clear();nodeLayouts.clear();
        minNodeX=minNodeY=maxNodeX=maxNodeY=0;
        for(var n:draft.nodes()){
            nodeIndex.put(n.id(),n);
            String title=switch(n.kind()){
                case CLOCK -> tr("timer_short");
                case SENSOR -> tr("sensor");
                default -> kind(n.kind());
            };
            var box=NodeLayout.measure(font,title,summary(n));
            nodeLayouts.put(n.id(),box);
            minNodeX=Math.min(minNodeX,n.x());minNodeY=Math.min(minNodeY,n.y());
            maxNodeX=Math.max(maxNodeX,n.x()+box.width());maxNodeY=Math.max(maxNodeY,n.y()+box.height());
        }
        measuredDraft=draft;measuredView=view;measuredUnit=timeUnit;measuredLanguage=language;
    }
    private String summary(LogicProgram.Node n) {
        return switch(n.kind()) {
            case THRESHOLD -> (n.comparison()==StarterRule.Comparison.AT_LEAST?"≥ ":"≤ ")+(source(n)==null?Long.toString(n.value()):source(n).input().format(n.value()));
            case SENSOR, TREND -> n.device()==null?tr("no_sensor"):n.resource().isEmpty()?inputLabel(n.input()):DesktopResource.lookup(DesktopResource.family(n.input()),n.resource()).label();
            case ACTION -> n.profiles()?tr("transfer_action"):view.devices().stream().filter(d->d.role().equals("actuator") && d.id().equals(n.device()))
                    .findFirst().map(this::name).orElse(tr("bind"));
            case CLOCK -> tr("timer_summary",duration(n.band()),duration(n.value()));
            case DELAY -> tr(n.delayOff()?"off_after":"on_after",duration(n.value()));
            case AND, OR, NOT -> n.sources().isEmpty()?tr("no_inputs"):tr("input_nodes",
                    String.join(", ",n.sources().stream().map(id->"#"+id).toList()));
        };
    }
    private boolean inGraph(double x,double y) {
        return focused!=null && !launcher && app==App.EDIT && draft!=null && x>=left+6 && x<left+sidebarLeft()
                && y>=top+43 && y<top+h-39;
    }
    private void paintNode(Paint p,NodeLayout box,int x,int y,int border,int fill){
        p.rect(x,y,box.width(),box.height(),border);
        p.rect(x+1,y+1,box.width()-2,box.height()-2,fill);
        int lineY=y+NodeLayout.PADDING;
        for(var line:box.title()){p.nodeText(line,x+NodeLayout.PADDING,lineY,0xfff1ecdc);lineY+=font.lineHeight;}
        lineY+=NodeLayout.GAP;
        for(var line:box.detail()){p.nodeText(line,x+NodeLayout.PADDING,lineY,0xffc2d7cc);lineY+=font.lineHeight;}
    }
    private record DiagramNode(int x,int y,NodeLayout box,int[] sources){}
    private int helpDiagram(int y,String articleId){
        var steps=HelpCircuit.forArticle(articleId);
        if(steps.isEmpty())return y;
        y=heading(y+3,guide("diagram"));
        int[] levels=new int[steps.size()],counts=new int[steps.size()];
        for(int i=0;i<steps.size();i++){
            for(int parent:steps.get(i).sources())levels[i]=Math.max(levels[i],levels[parent]+1);
            counts[levels[i]]++;
        }
        var diagram=windows.get(app).diagram;
        for(int depth=0;depth<counts.length && counts[depth]>0;depth++){
            int column=0,height=0,cell=(w-30)/counts[depth];
            for(int i=0;i<steps.size();i++)if(levels[i]==depth){
                var step=steps.get(i);
                var box=NodeLayout.measure(font,tr("node."+DesktopReference.key(step.kind())),guide("flow."+step.detail()),cell-4);
                diagram.add(new DiagramNode(8+column++*cell+(cell-box.width())/2,y,box,step.sources()));
                height=Math.max(height,box.height());
            }
            y+=height+10;
        }
        return y;
    }
    private void drawHelpDiagram(Paint p){
        var win=windows.get(app);
        if(win.diagram.isEmpty())return;
        p.clip(left+7,top+win.listTop,w-24,win.scrollHeight);
        for(var node:win.diagram){
            int bx=left+node.x+node.box.width()/2,by=top+node.y;
            for(int index:node.sources){
                var source=win.diagram.get(index);
                int ax=left+source.x+source.box.width()/2,ay=top+source.y+source.box.height();
                int mid=(ay+by)/2;
                p.rect(ax,ay,1,mid-ay+1,positions.chrome.accent);
                p.rect(Math.min(ax,bx),mid,Math.abs(ax-bx)+1,1,positions.chrome.accent);
                p.rect(bx,mid,1,by-mid,positions.chrome.accent);
            }
        }
        for(var node:win.diagram)paintNode(p,node.box,left+node.x,top+node.y,0xff607573,0xff354e50);
        p.unclip();
    }
    private void drawGraph(Paint p) {
        int x0=left+6,x1=left+sidebarLeft(),y0=top+43,y1=top+h-39;
        p.rect(x0,y0,x1-x0,y1-y0,0xff213337);
        measureNodes();
        p.clip(x0,y0,x1-x0,y1-y0);
        int originX=left+10+panX,originY=top+49+panY;
        p.canvas(originX,originY,(float)zoom);
        for(var n:draft.nodes())for(int src:n.sources()){
            var prior=nodeIndex.get(src);
            if(prior==null)continue;
            var a=nodeLayouts.get(src);var b=nodeLayouts.get(n.id());
            int ax=prior.x()+a.width(),ay=prior.y()+a.height()/2;
            int bx=n.x(),by=n.y()+b.height()/2,mid=(ax+bx)/2;
            p.rect(Math.min(ax,mid),ay,Math.max(1,Math.abs(ax-mid)),1,positions.chrome.accent);
            p.rect(mid,Math.min(ay,by),1,1+Math.abs(ay-by),positions.chrome.accent);
            p.rect(Math.min(mid,bx),by,Math.max(1,Math.abs(mid-bx)),1,positions.chrome.accent);
        }
        for(var n:draft.nodes()){
            var box=nodeLayouts.get(n.id());
            int x=n.x(),y=n.y(),nw=box.width(),nh=box.height();
            if(originX+x*zoom>=x1 || originX+(x+nw)*zoom<=x0 || originY+y*zoom>=y1 || originY+(y+nh)*zoom<=y0)continue;
            paintNode(p,box,x,y,n.id()==chosen?positions.chrome.accent:0xff607573,
                    n.device()==null && (n.kind()==LogicProgram.Kind.SENSOR || n.kind()==LogicProgram.Kind.ACTION)?0xff594939:0xff354e50);
            if(!dirty && draft.enabled()){
                var signal=view.signals().getOrDefault(n.id(),LogicProgram.Signal.UNKNOWN);
                int color=switch(signal){case ON->0xff8ae0a8;case OFF->0xff7d9197;case UNKNOWN->0xffe6b975;};
                p.rect(x+3,y+nh-3,nw-6,2,color);
            }
        }
        p.endCanvas();p.unclip();
    }
    private record Track(int x,int y,int length,int page,int max,int offset,boolean horizontal,Integer graphBase,boolean hardwareCategories){
        Track(int x,int y,int length,int page,int max,int offset,boolean horizontal,Integer graphBase){
            this(x,y,length,page,max,offset,horizontal,graphBase,false);
        }
        Track(int x,int y,int length,int page,int max,int offset,boolean horizontal){
            this(x,y,length,page,max,offset,horizontal,null);
        }
        int thumb(){return Math.min(length,Math.max(7,(int)((long)length*page/(page+max))));}
        int travel(){return length-thumb();}
        int start(){return max==0?0:(int)((long)offset*travel()/max);}
        boolean contains(double px,double py){
            return px>=x && py>=y && px<x+(horizontal?length:7) && py<y+(horizontal?7:length);
        }
        boolean onThumb(double px,double py){double axis=horizontal?px-x:py-y;return axis>=start() && axis<start()+thumb();}
        void draw(Paint p,int color){draw(p,color,7);}
        void draw(Paint p,int color,int thickness){
            if(max<=0 || length<8)return;
            p.rect(x,y,horizontal?length:thickness,horizontal?thickness:length,DesktopPalette.TRACK);
            surface(p,"raised",x+(horizontal?start():0),y+(horizontal?0:start()),horizontal?thumb():thickness,horizontal?thickness:thumb(),color);
        }
    }
    private Track verticalTrack(){
        var win=windows.get(app);
        if(app==App.EDIT && chosen>=0 && sidebarMax>0){
            int length=inspectorEnd()-43;
            return new Track(left+w-6,top+43,length,length,sidebarMax,sidebarOffset,false);
        }
        if(win.listMax<=0)return null;
        int trackX=left+w-(app==App.PROGRAMS || app==App.PORT?7:app==App.DEVICES && deviceDetail?9:13);
        return new Track(trackX,top+win.listTop,win.pixelScroll?win.scrollHeight:win.listRows*(win.directoryTable!=null || app==App.PROCESSES || app==App.DISPLAYS && displayTable!=null || app==App.ANALYTICS && analyticsTable!=null?DesktopTable.ROW:18),win.pixelScroll?win.scrollHeight:win.listRows,win.listMax,win.offset,false);
    }
    private LogicProgram.Node newSensorNode(int id){
        measureNodes();
        var node=StationRoom.node(id,LogicProgram.Kind.SENSOR,0,0,List.of());
        var box=NodeLayout.measure(font,tr("sensor"),summary(node));
        int x=Math.max(-4096,(int)Math.ceil(-panX/zoom)+4);
        int firstX=x,y=Math.max(-4096,(int)Math.ceil(-panY/zoom)+8);
        int right=(int)Math.floor((sidebarLeft()-12-panX)/zoom);
        for(int attempts=0;attempts<=draft.nodes().size()*2;attempts++){
            int next=x;
            for(var other:draft.nodes()){
                var occupied=nodeLayouts.get(other.id());
                if(x<other.x()+occupied.width()+6 && x+box.width()+6>other.x()
                        && y<other.y()+occupied.height()+6 && y+box.height()+6>other.y())
                    next=Math.max(next,other.x()+occupied.width()+6);
            }
            if(next==x)break;
            x=next;
            if(x+box.width()>right){x=firstX;y+=box.height()+6;}
        }
        x=Math.clamp(x,-4096,4096);y=Math.clamp(y,-4096,4096);
        if(y*zoom+panY+box.height()*zoom>h-91)panY=(int)Math.floor(h-91-(y+box.height())*zoom);
        return node.move(x,y);
    }
    private Track graphTrack(boolean horizontal){
        if(app!=App.EDIT || draft==null)return null;
        measureNodes();
        int page=horizontal?sidebarLeft()-20:h-99;
        if(page<8 || draft.nodes().isEmpty())return null;
        int viewStart=horizontal?-panX:-panY;
        int low=(int)Math.floor((horizontal?minNodeX:minNodeY)*zoom);
        int high=(int)Math.ceil((horizontal?maxNodeX:maxNodeY)*zoom)+4;
        int base=Math.min(low,viewStart);
        int end=Math.max(Math.max(page,viewStart+page),high);
        int max=end-base-page;
        if(max<=0)return null;
        int x=horizontal?left+7:left+sidebarLeft()-8;
        int y=horizontal?top+h-46:top+44;
        return new Track(x,y,page,page,max,viewStart-base,horizontal,base);
    }
    private void paintTracks(Paint p){
        var categories=hardwareTrack();if(categories!=null)categories.draw(p,positions.chrome.title);
        var vertical=verticalTrack();if(vertical!=null)vertical.draw(p,positions.chrome.title,app==App.PROGRAMS || app==App.EDIT || app==App.PORT?5:7);
        var pan=processTrack();if(pan!=null)pan.draw(p,positions.chrome.title);
        var across=graphTrack(true);if(across!=null)across.draw(p,positions.chrome.title);
        var down=graphTrack(false);if(down!=null)down.draw(p,positions.chrome.title);
    }
    private void setScroll(Track track,int offset){
        int next=Math.clamp(offset,0,track.max);
        var win=windows.get(app);
        if(win.directoryTable!=null && track.horizontal){win.tablePan=next;return;}
        if(app==App.ANALYTICS && analyticsTable!=null && track.horizontal){analyticsPan=next;return;}
        if(app==App.DISPLAYS && displayTable!=null && track.horizontal){displayPan=next;return;}
        if(app==App.PROCESSES){
            if(track.horizontal)processPan=next;
            else {windows.get(app).offset=next;changedLayout();}
            return;
        }
        if(track.hardwareCategories){if(hardwareFirst!=next){hardwareFirst=next;rebuildWidgets();}return;}
        if(track.graphBase!=null){
            if(track.horizontal)panX=-next-track.graphBase;else panY=-next-track.graphBase;
            changedLayout();return;
        }
        if(app==App.EDIT)sidebarOffset=next;
        else windows.get(app).offset=next;
        changedLayout();rebuildWidgets();
    }
    private boolean captureTrack(Track track,double x,double y){
        if(track==null || track.max<=0 || !track.contains(x,y))return false;
        if(!track.onThumb(x,y))setScroll(track,track.offset+((track.horizontal?x-track.x:y-track.y)<track.start()?-track.page:track.page));
        else {dragTrack=track;scrollDistance=0;}
        return true;
    }
    protected boolean pointerDown(double x,double y,int button) {
        if(loggingIn() || workspaceRestoring)return true;
        if(notifications.click(x,y,button,clockMillis()))return true;
        pressed=button==0;
        if(colourPicker!=null){
            if(button!=0 || colourPicker.begin(x,y))return true;
            return colourPicker.controls.stream().noneMatch(c->c.isMouseOver(x,y));
        }
        if(confirmation!=null)return button!=0 || dialogButtons.stream().noneMatch(widget->widget.isMouseOver(x,y));
        if(dropdownMenu!=null){
            if(button==0 && dropdownMenu.startDrag(x,y)){scrollDistance=0;return true;}
            if(dropdownMenu.contains(x,y) || searchBox!=null && searchBox.isMouseOver(x,y))return false;
            return closeDropdown();
        }
        if(button==0 && y<height && taskTrack!=null && taskTrack.contains(x,y)){
            if(taskTrack.onThumb(x,y)){
                draggingTasks=true;firstTaskOnDrag=taskFirst;taskDragDistance=0;
            }else scrollTasks(x<taskTrack.x+taskTrack.start()?-1:1);
            return true;
        }
        long menuTime=System.nanoTime();
        double menu=menuFraction(menuTime);
        if(menu>0 && startMenu.click(x,y,button,menuTime,menu,launcher))return true;
        if(launcher && y<height-BAR){showLauncher(false);rebuildWidgets();return true;}
        if(y<height-BAR && confirmation==null){
            long now=System.nanoTime();
            for(var motion:transitions.values())if(motion.progress(now)<1 &&
                    (motion.at(now).contains(x,y) || !motion.leaving && motion.to.contains(x,y)))return true;
        }
        if(desktop.stream().anyMatch(widget->widget.isMouseOver(x,y)))return false;
        if(launcher){showLauncher(false);rebuildWidgets();return true;}
        if(y>=height-BAR)return true;
        App target=null;
        for(var item:order.reversed())if(visible(item) && windows.get(item).contains(x,y)){target=item;break;}
        if(target==null)return true;
        if(target!=focused)tab(target);
        if(button==0 && !windows.get(target).maximized && x>=left+w-11 && y>=top+windows.get(target).height-11){
            resizing=true;resizeX=w;resizeY=windows.get(target).height;return true;
        }
        if(button==0 && onPropertiesDivider(x,y)){
            draggingPropertiesDivider=true;dividerHeightOnDrag=app==App.ANALYTICS?chartPreviewHeight():boardHeight();return true;
        }
        if(button==0 && (captureTrack(processTrack(),x,y) || captureTrack(hardwareTrack(),x,y) || captureTrack(verticalTrack(),x,y) || captureTrack(graphTrack(true),x,y) || captureTrack(graphTrack(false),x,y)))return true;
        if(button==0){
            for(var widget:windows.get(target).widgets)if(widget instanceof EditBox box &&
                    x>=box.getX()-4 && x<box.getX()+box.getWidth()+4 && y>=box.getY()-4 && y<box.getY()+box.getHeight()+2
                    && !box.isMouseOver(x,y)){
                setFocused(box);box.moveCursorTo(x<=box.getX()?0:box.getValue().length(),false);return true;
            }
        }
        var targetWindow=windows.get(target);
        int titleControls=targetWindow.helpControl==null?55:72;
        if(button==0 && !targetWindow.maximized && x<left+w-titleControls && y<top+18){
            movingWindow=true;return true;
        }
        if((target==App.DEVICES || target==App.PROGRAMS) && button==0 && directoryClick((int)x-left,(int)y-top))return true;
        if(target==App.DISPLAYS && button==0 && displayClick((int)x-left,(int)y-top))return true;
        if(target==App.ANALYTICS && button==0 && analyticsClick((int)x-left,(int)y-top))return true;
        if(target==App.PROCESSES && processClick((int)x-left,(int)y-top,button))return true;
        if(target==App.ANALYTICS && button==0 && chart() && sourceMode==null && chartDraft==null && !periodStats && !rangeEditor && view.plot()!=null &&
                view.plot().chart()!=null && x>=left+12 && x<left+w-12 && y>=top+chartGraphY() && y<top+chartGraphEnd()){
            var plot=view.plot();var lines=plot.series();
            var frame=new net.sprocketgames.mainframe.hardware.ControlRoomLibrary.ChartFrame(plot.chart(),plot.from(),plot.to(),lines);
            int height=Math.max(12,chartGraphEnd()-chartGraphY());
            var point=net.sprocketgames.mainframe.client.ChartPainter.pick(frame,w-24,height,(int)x-left-12,(int)y-top-chartGraphY());
            for(int i=0;point!=null && i<lines.size();i++)if(lines.get(i).stream().anyMatch(b->b==point)){
                send(Action.CHART_DETAILS,plot.chart().id(),i,point.start()+","+point.end(),new byte[0]);return true;
            }
        }
        boolean dashboardCanvas=target==App.MONITOR && displayedBoard()!=null && onCanvas(x,y);
        if(dashboardCanvas && (button==2 || button==1)){movingCanvas=true;emptyCanvasClick=false;return true;}
        if(dashboardCanvas && button==0){
            var board=displayedBoard();float scale=boardScale(board);
            double bx=(x-boardX(board,scale))/scale,by=(y-boardY(board,scale))/scale;
            if(target==App.MONITOR && boardDraft!=null && bx>=0 && by>=0 && bx<=board.width()+3 && by<=board.height()+3 && (bx>=board.width()-4 || by>=board.height()-4)){
                canvasWidth=bx>=board.width()-4;canvasHeight=by>=board.height()-4;widgetDx=widgetDy=0;
                originalWidth=board.width();originalHeight=board.height();dragScale=scale;return true;
            }
            if(bx>=0 && bx<board.width() && by>=0 && by<board.height()){
                for(int i=board.widgets().size()-1;i>=0;i--){
                    var widget=board.widgets().get(i);
                    if(bx<widget.x() || by<widget.y() || bx>=widget.x()+widget.width() || by>=widget.y()+widget.height())continue;
                    if(target==App.MONITOR && boardDraft!=null){
                        selectedWidgetClick=selectedWidget==i && !widgetTab;
                        selectWidget(i);originalWidget=widget;widgetDx=widgetDy=0;draggingWidget=true;
                        resizingWidget=bx>=widget.x()+widget.width()-6 && by>=widget.y()+widget.height()-6;rebuildWidgets();
                    }else if(widget.control() && i<view.widgetValues().size() && view.widgetValues().get(i).available()){
                        int action=board.commandAt(bx,by);
                        if(action>=0)send(Action.BOARD_CONTROL,board.id(),action,Long.toString(board.revision()),new byte[0]);
                    }
                    return true;
                }
            }
            if(boardDraft!=null){emptyCanvasClick=true;movingCanvas=true;}
            return true;
        }
        if (!inGraph(x,y)) return false;
        measureNodes();
        double graphX=(x-left-10-panX)/zoom,graphY=(y-top-49-panY)/zoom;
        for(var n:draft.nodes().reversed())if(button==0 && nodeLayouts.get(n.id()).contains(graphX-n.x(),graphY-n.y())){
            if (inputLink>=0) select(n);
            else {if(chosen!=n.id())sidebarOffset=0;chosen=n.id();draggedNode=n.id();rebuildWidgets();}
            return true;
        }
        panning=true; return true;
    }
    protected boolean pointerDrag(double dx,double dy) {
        if(colourPicker!=null){
            if(colourPicker.channel>=0)colourPicker.move(minecraft.mouseHandler.xpos()*width/minecraft.getWindow().getWidth());
            return true;
        }
        if(draggingPropertiesDivider){
            if(focused!=App.MONITOR && focused!=App.ANALYTICS){draggingPropertiesDivider=false;return true;}
            context(focused);if(!hasDivider()){draggingPropertiesDivider=false;return true;}
            int available=app==App.ANALYTICS?chartBudget():paneHeightBudget();
            dividerHeightOnDrag+=dy;
            int next=clampCanvasHeight((int)Math.round(dividerHeightOnDrag),available);
            if(next!=(app==App.ANALYTICS?chartPreviewHeight():boardHeight())){
                windows.get(app).canvasShare=Math.round(next*1000f/available);
                rebuildWidgets();
            }
            return true;
        }
        if(movingCanvas && focused!=null){
            if(dx!=0 || dy!=0)emptyCanvasClick=false;
            context(focused);var win=windows.get(app);var board=displayedBoard();if(board==null)return true;
            float scale=boardScale(board);
            int overflow=Math.max(0,Math.round(board.width()*scale)-(w-16));
            win.boardPanX=Math.clamp(win.boardPanX+(int)Math.round(dx),-overflow/2,overflow/2);
            win.boardPanY=Math.clamp(win.boardPanY+(int)Math.round(dy),-Math.max(0,Math.round(board.height()*scale)-boardHeight()),0);
            changedLayout();return true;
        }
        if((canvasWidth || canvasHeight) && boardDraft!=null){
            widgetDx+=dx/dragScale;widgetDy+=dy/dragScale;
            int minW=boardDraft.widgets().stream().mapToInt(i->i.x()+i.width()).max().orElse(0);
            int minH=boardDraft.widgets().stream().mapToInt(i->i.y()+i.height()).max().orElse(0);
            int width=canvasWidth?Math.clamp(gridCoordinate(originalWidth,widgetDx),Math.max(120,minW),Math.max(originalWidth,limits().canvasWidth())):originalWidth;
            int height=canvasHeight?Math.clamp(gridCoordinate(originalHeight,widgetDy),Math.max(64,minH),Math.max(originalHeight,limits().canvasHeight())):originalHeight;
            if(width!=boardDraft.width() || height!=boardDraft.height())boardDraft=boardDraft.edit(boardDraft.name(),width,height,boardDraft.widgets());return true;
        }
        if(confirmation!=null)return true;
        if(dropdownMenu!=null && dropdownMenu.dragging()){
            if(dropdownMenu.drag(dy))dropdownFirst=dropdownMenu.first();
            return true;
        }
        if(draggingTasks){
            if(taskTrack!=null){
                taskDragDistance+=dx;
                int next=Math.clamp(firstTaskOnDrag+(int)Math.round(taskDragDistance*taskTrack.max/Math.max(1,taskTrack.travel())),0,taskTrack.max);
                if(next!=taskFirst)scrollTasks(next-taskFirst);
            }
            return true;
        }
        if(draggingWidget && boardDraft!=null && focused==App.MONITOR){
            float scale=boardScale(boardDraft);widgetDx+=dx/scale;widgetDy+=dy/scale;
            var a=originalWidget;
            if(dx!=0 || dy!=0)selectedWidgetClick=false;
            var moved=resizingWidget?a.bounds(a.x(),a.y(),Math.clamp(gridCoordinate(a.width(),widgetDx),net.sprocketgames.mainframe.hardware.ControlRoomLibrary.minWidth(a.kind()),boardDraft.width()-a.x()),Math.clamp(gridCoordinate(a.height(),widgetDy),net.sprocketgames.mainframe.hardware.ControlRoomLibrary.minHeight(a.kind()),boardDraft.height()-a.y())):
                    a.bounds(Math.clamp(gridCoordinate(a.x(),widgetDx),0,boardDraft.width()-a.width()),Math.clamp(gridCoordinate(a.y(),widgetDy),0,boardDraft.height()-a.height()),a.width(),a.height());
            if(!currentWidget().equals(moved))setWidget(moved);
            return true;
        }
        if(resizing && focused!=null){
            var win=windows.get(focused);
            resizeX=Math.clamp(resizeX+dx,Math.min(minWidth(focused),width-4),Math.max(Math.min(minWidth(focused),width-4),width-win.x-2));
            resizeY=Math.clamp(resizeY+dy,Math.min(minHeight(focused),height-BAR-3),Math.max(Math.min(minHeight(focused),height-BAR-3),height-BAR-win.y));
            if(win.width==(int)Math.round(resizeX) && win.height==(int)Math.round(resizeY))return true;
            win.normalW=(int)Math.round(resizeX);win.normalH=(int)Math.round(resizeY);
            changedLayout();rebuildWidgets();return true;
        }
        if(dragTrack!=null){
            scrollDistance+=dragTrack.horizontal?dx:dy;
            int delta=(int)Math.round(scrollDistance*dragTrack.max/Math.max(1,dragTrack.travel()));
            setScroll(dragTrack,dragTrack.offset+delta);
            return true;
        }
        if (movingWindow && focused!=null) {
            var win=windows.get(focused);
            int x=Math.clamp(win.x+(int)Math.round(dx),2,Math.max(2,width-win.width-2));
            int y=Math.clamp(win.y+(int)Math.round(dy),1,Math.max(1,height-BAR-win.height));
            for(var widget:win.widgets){
                widget.setX(widget.getX()+x-win.x);
                widget.setY(widget.getY()+y-win.y);
            }
            win.x=x;win.y=y;context(focused);
            return true;
        }
        if (panning) { panX+=(int)Math.round(dx); panY+=(int)Math.round(dy); return true; }
        if (draggedNode<0) return false;
        var n=selected(); if (n==null) return false;
        replace(n.move(Math.clamp(n.x()+(int)Math.round(dx/zoom),-4096,4096),Math.clamp(n.y()+(int)Math.round(dy/zoom),-4096,4096)));
        return true;
    }
    protected boolean pointerUp() {
        pressed=false;
        if(colourPicker!=null && colourPicker.channel>=0){colourPicker.channel=-1;return true;}
        if(draggingPropertiesDivider){draggingPropertiesDivider=false;changedLayout();return true;}
        if(movingCanvas){movingCanvas=false;if(emptyCanvasClick){emptyCanvasClick=false;selectWidget(-1);rebuildWidgets();}return true;}
        if(canvasWidth || canvasHeight){canvasWidth=canvasHeight=false;pressed=false;rebuildWidgets();return true;}
        if(draggingWidget){draggingWidget=false;if(selectedWidgetClick){selectedWidgetClick=false;propertiesTab(true);}return true;}
        if(draggingTasks){draggingTasks=false;return true;}
        if(dropdownMenu!=null && dropdownMenu.endDrag())return true;
        boolean used=movingWindow || panning || draggedNode>=0 || resizing || dragTrack!=null;
        if(used)changedLayout();
        resizing=false;dragTrack=null;movingWindow=false; panning=false; draggedNode=-1; return used;
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if(confirmation!=null || colourPicker!=null)return true;
        if(dropdownMenu!=null){
            if(dropdownMenu.contains(x,y) && dropdownMenu.scroll(vertical))dropdownFirst=dropdownMenu.first();
            return true;
        }
        if(loginActive() || launcher)return true;
        if(y>=height-BAR){
            if(x>=48 && x<width-TRAY){
                double delta=horizontal!=0?horizontal:-vertical;
                if(delta<0 && taskFirst>0)scrollTasks(-1);
                else if(delta>0 && taskLast<windows.size())scrollTasks(1);
            }
            return true;
        }
        if(focused==null)return true;
        App target=null;
        for(var item:order.reversed())if(visible(item) && windows.get(item).contains(x,y)){target=item;break;}
        if(target==null)return true;
        if(target==focused && target==App.MONITOR){
            context(target);
            if(displayedBoard()!=null && onCanvas(x,y)){
                zoomBoard((int)Math.signum(vertical),x,y);return true;
            }
        }
        if(target==App.MONITOR && boardDraft!=null || target==App.ANALYTICS && chartDraft!=null && sourceMode==null){
            var win=windows.get(target);
            if((target==App.MONITOR?propertiesCollapsed:chartCollapsed) || y<win.y+win.listTop || y>=win.y+win.listTop+win.scrollHeight)return true;
        }
        var listWindow=windows.get(target);
        if(listWindow.directoryTable!=null && horizontal!=0){
            listWindow.tablePan=Math.clamp(listWindow.tablePan-(int)Math.signum(horizontal)*24,0,listWindow.directoryTable.horizontalMax());return true;
        }
        if(target==App.DISPLAYS && displayTable!=null && horizontal!=0){displayPan=Math.clamp(displayPan-(int)Math.signum(horizontal)*24,0,displayTable.horizontalMax());return true;}
        if(target==App.ANALYTICS && analyticsTable!=null && horizontal!=0){analyticsPan=Math.clamp(analyticsPan-(int)Math.signum(horizontal)*24,0,analyticsTable.horizontalMax());return true;}
        if(target==App.PROCESSES && horizontal!=0 && processTable!=null){processPan=Math.clamp(processPan-(int)Math.signum(horizontal)*24,0,processTable.horizontalMax());return true;}
        if(target==App.PROCESSES){
            var window=windows.get(target);
            window.offset=Math.clamp(window.offset-(int)Math.signum(vertical),0,window.listMax);
            changedLayout();return true;
        }
        if(target==App.HARDWARE){
            var hwWindow=windows.get(target);
            var sidebar=hardwareSidebar(hwWindow.width,hwWindow.height-hwWindow.footerInset);
            if(sidebar!=null && x>=hwWindow.x+SIDEBAR_LEFT && x<hwWindow.x+sidebar.right
                    && y>=hwWindow.y+SIDEBAR_TOP && y<hwWindow.y+sidebar.bottom){
                int next=Math.clamp(hardwareFirst-(int)Math.signum(vertical),0,HardwarePage.values().length-sidebar.rows);
                if(next!=hardwareFirst){hardwareFirst=next;rebuildWidgets();}return true;
            }
        }
        if(target!=focused) {
            var win=windows.get(target);
            if(win.listMax>0){
                win.offset=Math.clamp(win.offset-(int)Math.signum(vertical)*(win.pixelScroll?18:1),0,win.listMax);
                changedLayout();rebuildWidgets();
            }
            return true;
        }
        var win=windows.get(focused);
        if(win.listMax>0){
            win.offset=Math.clamp(win.offset-(int)Math.signum(vertical)*(win.pixelScroll?18:1),0,win.listMax);changedLayout();rebuildWidgets();return true;
        }
        if(focused==App.EDIT && x>=left+sidebarLeft() && x<left+w && y>=top+43 && y<top+inspectorEnd() && sidebarMax>0) {
            scrollSidebar(vertical>0?-18:18); return true;
        }
        if (!inGraph(x,y)) return true;
        changeGraphZoom(zoom*(vertical>0?1.2:1/1.2),x,y);return true;
    }
    private void changeGraphZoom(double value,double x,double y){
        double old=zoom;
        zoom=Math.clamp(value,.45,1.8);
        panX+=(int)((x-left-10-panX)*(1-zoom/old));panY+=(int)((y-top-49-panY)*(1-zoom/old));
        changedLayout();rebuildWidgets();
    }
}
