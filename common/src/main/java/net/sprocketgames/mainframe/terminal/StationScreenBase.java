package net.sprocketgames.mainframe.terminal;

import net.sprocketgames.mainframe.manufacturing.ManufacturingService.Target;
import net.sprocketgames.mainframe.cartography.MapClient;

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
import net.sprocketgames.mainframe.core.AttachmentTopology;
import net.sprocketgames.mainframe.client.AttachmentIcons;
import net.sprocketgames.mainframe.client.DashboardPainter;
import net.sprocketgames.mainframe.client.ActionTone;
import net.sprocketgames.mainframe.manufacturing.Orders;
import net.sprocketgames.mainframe.manufacturing.ProductFilter;
import net.sprocketgames.mainframe.client.DiagnosticIcon;
import net.sprocketgames.mainframe.client.ScreenFrame;
import net.sprocketgames.mainframe.manufacturing.ProductionText;
import net.sprocketgames.mainframe.manufacturing.ProductionCatalogue;
import net.sprocketgames.mainframe.manufacturing.MaterialRouteSync;
import net.sprocketgames.mainframe.manufacturing.MachineInventory;
import net.sprocketgames.mainframe.hardware.ManufacturingSlotColors;
import net.sprocketgames.mainframe.manufacturing.MaterialRouteText;
import net.sprocketgames.mainframe.hardware.MaterialRouteView;

import java.util.ArrayList;
import net.minecraft.client.gui.components.AbstractWidget;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.sprocketgames.mainframe.core.HistoryLog.Channel;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Chart;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Series;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Axis;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.PlotStyle;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.function.LongConsumer;
import net.sprocketgames.mainframe.core.TransferProfile;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.core.MaterialDataStorage;
import net.sprocketgames.mainframe.core.MaterialDataStorage.Signature;
import net.sprocketgames.mainframe.core.HardwareSurvey;
import net.sprocketgames.mainframe.hardware.HardwareDiagnosis;
import net.sprocketgames.mainframe.hardware.HardwareDiagnosis.Severity;
import net.sprocketgames.mainframe.core.LogicProgram;
import net.sprocketgames.mainframe.core.ProgramBook;
import net.sprocketgames.mainframe.core.StarterRule;
import static net.sprocketgames.mainframe.terminal.StationPacket.Action;
import static net.sprocketgames.mainframe.terminal.HardwareAlerts.Reading.*;

abstract class StationScreenBase extends Screen {
    private static final com.google.gson.Gson BOARD_JSON=new com.google.gson.Gson();
    static final int WATERMARK_WIDTH=592, WATERMARK_HEIGHT=296, WATERMARK_ALPHA=51;
    enum App { PROGRAMS, DEVICES, MONITOR, HARDWARE, ANALYTICS, EDIT, PORT, SETTINGS, HELP, DISPLAYS, PROCESSES, MINING, MANUFACTURING, CATALOGUE, MIGRATION, BIOLOGY, SIMULATION, HARDWARE_ACCESS, CARTOGRAPHY, ORDERS;
        boolean deferred(){return this==BIOLOGY || this==SIMULATION;}
    }
    static String appIcon(App item){
        return switch(item){
            case BIOLOGY -> "help";
            case SIMULATION -> "mining";
            case MIGRATION -> "settings";
            case HARDWARE, HARDWARE_ACCESS -> "hardware";
            default -> item.name().toLowerCase(java.util.Locale.ROOT);
        };
    }
    interface Paint extends DesktopTable.Surface {
        default void signature(DesktopResource material,int x,int y){
            signature(material,x,y,16);
        }
        default void signature(DesktopResource material,int x,int y,int size){
            sprite(size==16?"signature_tile":"signature_tile_"+size,x,y,size,size);
            canvas(x,y,size/16f);
            canvas(2,2,.75f);
            resource(material,0,0);
            endCanvas();
            sprite("signature_grid",0,0,16,16);
            endCanvas();
        }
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
        default void material(DesktopResource resource,int x,int y,int size,int greyHeight){
            material(resource,x,y,size,greyHeight,false);
        }
        void material(DesktopResource resource,int x,int y,int size,int greyHeight,boolean product);
        void itemStack(net.minecraft.world.item.ItemStack stack,int x,int y);
        void itemTooltip(net.minecraft.world.item.ItemStack stack,int x,int y);
        void sprite(String id,int x,int y,int width,int height);
        void watermark(int x,int y,int width,int height);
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
        void application(Screen child,int mx,int my);
    }
    private MapClient.Chart mapWindow;
    private int mapDrag=-1;
    public boolean hasMapWindow(){return mapWindow!=null;}
    private void releaseMap(){
        if(mapWindow!=null)mapWindow.removed();
        mapWindow=null;mapDrag=-1;
    }
    private StationView view;
    private net.sprocketgames.mainframe.runtime.PeripheralConfig.View interfaceView;
    private net.sprocketgames.mainframe.runtime.PeripheralConfig.View parentDeviceView;
    private StationView.Device configurationDevice;
    private int lastDirectoryRequest=-10;
    private net.sprocketgames.mainframe.client.PeripheralPanel interfacePanel;
    private Bounds interfaceBounds;
    private final java.util.List<AbstractWidget> interfaceControls=new java.util.ArrayList<>();

    boolean receiveResourceInterface(net.sprocketgames.mainframe.runtime.PeripheralConfig.View incoming){
        if(incoming.open()){
            if(!windows.containsKey(App.DEVICES) || configurationDevice==null){
                StationPlatform.sendInterface(new net.sprocketgames.mainframe.runtime.PeripheralConfig.Request(
                        incoming.session(),net.sprocketgames.mainframe.runtime.PeripheralConfig.Operation.CLOSE,0,""));
                return true;
            }
            if(incoming.resourceInterface() && interfaceView!=null && !interfaceView.resourceInterface())
                parentDeviceView=interfaceView;
            interfacePanel=null;
            interfaceBounds=null;
            interfaceView=incoming;
            tab(App.DEVICES);
            rebuildWidgets();
            return true;
        }
        if(interfaceView==null || !interfaceView.session().equals(incoming.session()))return false;
        if(incoming.name().isEmpty()){
            closeResourceInterface();
            rebuildWidgets();
        }else{
            interfaceView=incoming;
            if(interfacePanel!=null)interfacePanel.receive(incoming);
        }
        return true;
    }

    private void clearResourceInterface(){
        interfaceView=null;
        interfacePanel=null;
        interfaceBounds=null;
        interfaceControls.clear();
    }

    private void closeResourceInterface(){
        if(interfaceView!=null && minecraft.getConnection()!=null){
            sendInterface(net.sprocketgames.mainframe.runtime.PeripheralConfig.Operation.CLOSE);
            if(parentDeviceView!=null)
                StationPlatform.sendInterface(new net.sprocketgames.mainframe.runtime.PeripheralConfig.Request(
                        parentDeviceView.session(),net.sprocketgames.mainframe.runtime.PeripheralConfig.Operation.CLOSE,0,""));
        }
        parentDeviceView=null;
        configurationDevice=null;
        clearResourceInterface();
    }

    private void backFromInterface(){
        if(parentDeviceView!=null){
            sendInterface(net.sprocketgames.mainframe.runtime.PeripheralConfig.Operation.CLOSE);
            var parent=parentDeviceView;
            clearResourceInterface();
            interfaceView=parent;
            parentDeviceView=null;
        }else{
            closeResourceInterface();
            deviceDetail=false;
            requestDirectory(windows.get(App.DEVICES).offset);
        }
        rebuildWidgets();
    }

    private void sendInterface(net.sprocketgames.mainframe.runtime.PeripheralConfig.Operation operation){
        StationPlatform.sendInterface(
                new net.sprocketgames.mainframe.runtime.PeripheralConfig.Request(interfaceView.session(),operation,0,""));
    }
    private final DeviceChoices deviceChoices=new DeviceChoices();
    private App app = App.PROGRAMS;
    private LogicProgram draft;
    private int chosen = -1, age;
    private LogicProgram.Node recipeRequest;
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
            case "device_inaccessible","bridge_saved" -> App.DEVICES;
            default -> focused;
        };
    }
    private final DesktopNotifications notifications=new DesktopNotifications();
    private String locatingDeviceName="";
    private App locatingDeviceSource=App.DEVICES;

    private void locatingDevice(App source,String name){
        locatingDeviceSource=source;
        locatingDeviceName=name;
    }
    private long panelRequestDeadline;
    private boolean desktopNotifications(){
        return !standalone() && view.localDisplay()==null && view.localSensor()==null;
    }
    private void notifyDesktop(App source,DesktopNotifications.Type type,String message){
        if(!desktopNotifications())return;
        notifications.post(source,type,label(source),message,clockMillis());
    }
    private App notificationSource(String notice){
        return switch(notice){
            case "assembly_located","assembly_locate_unavailable" -> App.HARDWARE;
            case "platter_located","platter_cleared","platter_assigned" -> productionSource==null?App.HARDWARE:productionSource;
            case "located_device","locate_unavailable" -> locatingDeviceSource;
            case "configuration_saved","configuration_restored","backup_changed","backup_refused","restore_refused" -> App.SETTINGS;
            case "logger_started","logger_exists","logger_unavailable" -> App.ANALYTICS;
            case "production_refused" -> productionSource==null?App.MANUFACTURING:productionSource;
            case "mining_removed" -> App.MINING;
            case "recipe_removed" -> App.MANUFACTURING;
            case "exported","imported","blank_disk_required","automation_disk_required" -> App.PROGRAMS;
            case "enabled_edit","deleted" -> App.EDIT;
            case "display_saved","located_display","display_locate_unavailable" -> App.DISPLAYS;
            default -> null;
        };
    }
    private void desktopFeedback(StationView incoming){
        String notice=incoming.notice();
        var source=notificationSource(notice);
        if(source==null)return;
        var type=switch(notice){
            case "logger_exists","logger_unavailable","backup_changed","backup_refused","restore_refused","blank_disk_required","automation_disk_required","production_refused","assembly_locate_unavailable","locate_unavailable","display_locate_unavailable" -> DesktopNotifications.Type.WARNING;
            default -> DesktopNotifications.Type.INFORMATION;
        };
        String message=switch(notice){
            case "located_device" -> tr(notice,locatingDeviceName.isBlank()?tr("device_title"):locatingDeviceName);
            case "located_display" -> tr("highlighting_display",locatingDeviceName.isBlank()?tr("displays"):locatingDeviceName);
            default -> tr(notice);
        };
        notifyDesktop(source,type,message);
    }
    private void displayFeedback(String notice){
        if(savingPanel && switch(notice){case "display_saved","display_changed","invalid"->true;default->false;}){
            savingPanel=false;
            panelError=notice.equals("display_saved")?"":tr("display_changed");
            if(notice.equals("display_saved"))panelDraft=null;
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
                && java.util.Objects.equals(view.localDisplay(),incoming.localDisplay()) && incoming.localSensor()==null && !incoming.localBridge();
    }
    void resumeDisplay(StationView incoming){
        view=incoming;
        deviceChoices.update(incoming);

        liveProduction=null;
        updateProductionProgress(incoming.production());
        showLauncher(false);openDropdown=null;directoryRequested=false;confirmation=null;
        if(focused!=App.DISPLAYS){
            order.remove(App.DISPLAYS);order.add(App.DISPLAYS);focused=App.DISPLAYS;
        }
        markRestoredWindows();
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
        editorChanged=true;
        if(saveControl!=null)saveControl.active=true;
        if(enableControl!=null) enableControl.setMessage(Component.literal(tr("save_enable")));
    }
    private UUID device;
    private String deviceRole="";
    private UUID bridgeDraftId;
    private String bridgeFrequencyDraft;
    private int windowAreaHeight(){return view.guideOnly()?height:height-BAR;}
    private boolean standalone(){return localMachine() || view.localBridge() || view.guideOnly();}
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
            clearLoggerDraft();sourceMode=null;chartDraft=null;awaitingChart=false;propertiesSeries=0;rangeEditor=false;periodStats=false;
            retentionOpen=false;analyticsPan=0;localError="";filterAt=-1;
        }
        analyticPage=page;windows.get(App.ANALYTICS).offset=0;refreshWindow(App.ANALYTICS);rebuildWidgets();
    }
    private boolean editingOff;
    private int sidebarOffset,sidebarMax;
    private int panelWidth;
    private boolean resizingPanel,fitOnOpen,panelHidden;
    private AutomationGraph.Layout editorLayout(){return new AutomationGraph.Layout(w,h,panelWidth,panelHidden);}
    private int sidebarLeft(){return editorLayout().divider();}
    private int inspectorEnd(){return editorFooterTop()-22;}
    private int editorFooterTop(){return editorLayout().footer();}
    private final java.util.Map<DropdownKey,String> queries=new java.util.HashMap<>();
    private final java.util.Map<Button,String> buttonTips=new java.util.IdentityHashMap<>();
    private final java.util.Map<Button,DesktopResource> resourceControls=new java.util.IdentityHashMap<>();
    private static net.minecraft.locale.Language resourceLanguage;
    private void identify(Button button,DesktopResource resource){
        if(button!=null && resource!=null)resourceControls.put(button,resource);
    }
    private ResourceSearch.Catalog resourceCatalog(StarterRule.Input input){
        if(resourceLanguage!=net.minecraft.locale.Language.getInstance()){
            resourceLanguage=net.minecraft.locale.Language.getInstance();
            CATALOGS.clear();
        }
        var families=CATALOGS.computeIfAbsent(minecraft.getConnection(),unused->new java.util.HashMap<>());
        String family=input.chemical()?"chemical":input.fluid()?"fluid":"item";
        return families.computeIfAbsent(family,unused->new ResourceSearch.Catalog(
                StationPlatform.resources(input).iterator(),id->NativeResources.resolve(family,id).name(),
                family.equals("item")?ItemPickerOrder.comparator():null));
    }
    private List<?> filterSource;
    private String filterMachineType="",filterMode="";
    private net.minecraft.locale.Language filterLanguage;
    private ResourceSearch.Catalog filterCatalog;
    private java.util.Set<String> filterItems;
    private ProductionView.Face selectedSide(ProductionView.MachineDetail detail){
        return detail.faces().stream().filter(f->f.name().equals(selectedFace)).findFirst().orElse(detail.faces().getFirst());
    }
    private static boolean canAddFilter(ProductionView.Face face,ProductionView.Machine machine){
        return face.filters().size()<ProductionView.Face.MAX_FILTER_ITEMS
                && !face.mode().equals("DISABLED");
    }
    private ResourceSearch.Catalog machineFilterCatalog(){
        var detail=productionData().detail();
        String machine=detail.machine().type();
        boolean material=machine.equals("material_synthesiser");
        boolean bio=machine.equals("bio_synthesiser");
        String mode=selectedSide(detail).mode();
        var routes=MaterialRouteSync.view().routes();
        var biology=MaterialRouteSync.view().biology();
        List<?> source=material?routes:bio?biology:ProductionCatalogue.visibleRows();
        var language=net.minecraft.locale.Language.getInstance();
        if(source!=filterSource || language!=filterLanguage || !machine.equals(filterMachineType) || !mode.equals(filterMode)){
            filterSource=source;
            filterMachineType=machine;
            filterMode=mode;
            filterLanguage=language;
            // Include the whole visible catalogue, even when another attachment is needed.
            filterItems=bio?ProductionCatalogue.biologicalFilters(biology,mode)
                    :material?routes.stream().map(MaterialRouteView.Route::output)
                    .filter(id->!id.isBlank()).collect(java.util.stream.Collectors.toSet())
                    :ProductionCatalogue.filterItems(machine,mode);
            filterCatalog=new ResourceSearch.Catalog(filterItems.iterator(),StationScreenBase::materialName,
                    ItemPickerOrder.comparator());
        }
        return filterCatalog;
    }
    private void resourcePicker(int x,int y,int width,String key,StarterRule.Input input,String selected,
                                String defaultLabel,boolean allowAll,Consumer<String> choose) {
        var identity=new DropdownKey(app,key);
        boolean editor=app==App.EDIT;
        if(editor && !identity.equals(openDropdown)){
            var item=DesktopResource.lookup(DesktopResource.family(input),selected);
            String title=selected.isEmpty()?defaultLabel:AutomationPresentation.resourceName(item);
            var anchor=dropdown(x,y,width,key,List.of(selected),selected,id->title,choose,title);
            if(!AutomationPresentation.missing(item))identify(anchor,item.captioned(title));
            buttonTips.put(anchor,title);
            return;
        }
        String query=queries.getOrDefault(identity,"");
        var box=field(x,y,width,tr("search_resource"),query);
        numberBoxes.put(new NumberKey(draft==null?null:draft.id(),chosen,app.name()+key,false),box);
        box.setHint(Component.literal(tr("search_resource")).withStyle(style->style.withColor(0x829194)));
        boolean open=identity.equals(openDropdown) && app==focused && !launcher;
        if(app==focused && !launcher){
            visibleCatalog="production.filter".equals(key)?machineFilterCatalog():resourceCatalog(input);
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
        Function<String,DesktopResource> resource=id->{
            var r=DesktopResource.lookup(DesktopResource.family(input),id);
            if(!editor || r==null)return r;
            String namespace=id.substring(0,Math.max(0,id.indexOf(':')));
            return r.captioned(namespace);
        };
        if(editor)y-=18;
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
        Confirmation(UUID automation,int nodeId){this(automation,nodeId,null,null,nodeId>=0?ActionTone.REMOVE:ActionTone.DELETE,nodeId>=0?"remove_node":"delete_program",null);}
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
    private AutomationGraph.Port wiring;
    private int newNodeSource;
    private AutomationGraph.Point newNodeLocation;
    private static final List<LogicProgram.Kind> NODE_CHOICES=List.of(LogicProgram.Kind.SENSOR,LogicProgram.Kind.TREND,
            LogicProgram.Kind.THRESHOLD,LogicProgram.Kind.AND,LogicProgram.Kind.OR,LogicProgram.Kind.NOT,
            LogicProgram.Kind.DELAY,LogicProgram.Kind.CLOCK,LogicProgram.Kind.ACTION,LogicProgram.Kind.NOTIFICATION);
    private final java.util.Set<Integer> bottomOnly=new java.util.HashSet<>();
    private AutomationGraph.Edge selectedWire;
    private AutomationGraph.Point pressOrigin;
    private double pressedX,pressedY;
    private String graphMessage="",graphTip="";
    private int messageUntil;
    private AutomationPresentation presentation;
    private LogicProgram presentedDraft;
    private StationView presentedView;
    private TimeUnit presentedUnit;
    private net.minecraft.locale.Language presentedLanguage;
    private boolean presentedDirty;
    private boolean editorChanged;
    private LogicProgram saving,savedProgram;
    private String pendingGraph,savedGraph;
    private int editorRequest;
    private Button saveControl;
    private static String ui(String key,Object... args){return AutomationPresentation.ui(key,args);}
    private int panX, panY;
    private double zoom = 1;
    private int draggedNode = -1;
    private boolean panning, movingWindow, launcher, openingEditor;
    private boolean notificationsOpen;
    private final MaterialRoutePanel materialRoutes=new MaterialRoutePanel();
    private MaterialRouteView sizedCatalogue;
    private net.sprocketgames.mainframe.hardware.MaterialRouteView lastSynthesisCatalogue;
    private boolean catchupSummaryShown;
    private int notificationFirst, lastNotificationPoll=-100;
    private static final int BAR=23, LOGOUT_WIDTH=20, TRAY=67+LOGOUT_WIDTH+3;
    private final List<App> order=new ArrayList<>();
    private record Label(int x,int y,String text,int color,String tip,int right,boolean alignRight) {
        Label(int x,int y,String text,int color,String tip){this(x,y,text,color,tip,0,false);}
        Label(int x,int y,String text,int color){this(x,y,text,color,null);}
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
        int waitingForSnapshot;
        WorkMeter workMeter;
        MiningGpuMeter miningGpuMeter;
        MiningVramTip miningVramTip;
        String footerMessage="";
        List<net.minecraft.util.FormattedCharSequence> footerLines=List.of();
        final List<Badge> badges=new ArrayList<>();
        final List<ResourceIcon> resources=new ArrayList<>();
        final List<DiagramNode> diagram=new ArrayList<>();
        int cableDiagram=-1;
        EditBox field,folder;
        Button helpControl,renameButton;
        EditBox renameBox;
        UUID renameTarget;
        String renameDraft,renameTitle;
        Consumer<String> renameSave;
        final List<AbstractWidget> widgets=new ArrayList<>();
        final List<Button> selectors=new ArrayList<>();
        final List<Label> labels=new ArrayList<>();
        final List<Integer> dividers=new ArrayList<>();
        DesktopTable<?> directoryTable;
        final java.util.Map<DesktopTable.Row<?>,ProductionView.Job> machineRows=new java.util.IdentityHashMap<>();
        final java.util.Map<DesktopTable.Row<?>,ProductionView.SynthesisRow> synthesisRows=new java.util.IdentityHashMap<>();
        final java.util.Map<DesktopTable.Row<?>,MaterialRouteView.Route> synthesisRoutes=new java.util.IdentityHashMap<>();
        Object tableSelection;
        int tableX, tableY, tablePan;
        boolean inlineJobs;
        FurnaceLayout furnaceLayout;
        Bounds synthesisTransposerPanel;
        final java.util.Map<String,Bounds> synthesisSlots=new java.util.LinkedHashMap<>();
        boolean centreOnOpen;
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
    private GuideProgress guideProgress;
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
    abstract boolean physicalShiftDown();
    private static long clockMillis(){return System.nanoTime()/1_000_000L;}
    private boolean animationsEnabled(){return minecraft.options.screenEffectScale().get()>0;}
    static double easeOut(double progress){return 1-Math.pow(1-progress,3); }

    StationScreenBase(StationView view) {
        super(Component.translatable("block.mainframe.terminal"));
        this.view = view;
        if(!view.guideOnly()){
            deviceChoices.update(view);
            loadDraft();
            updateProductionProgress(view.production());
        }
    }
    UUID session() { return view.session(); }
    private static String tr(String key,Object... args) { return Component.translatable("mainframe.station."+key,args).getString(); }
    private void loadDraft() {
        savedGraph=view.selectedProgram();
        draft=savedProgram=ProgramBook.decode(savedGraph,false).programs().stream().findFirst().orElse(null);
        draftRevision = view.revision();
    }
    void refresh(StationView incoming) {
        refresh(incoming,0);
    }
    void refresh(StationView incoming,int request) {
        for(var window:windows.values())if(window.waitingForSnapshot<=request)window.waitingForSnapshot=0;
        liveProduction=null;
        updateProductionProgress(incoming.production());
        if(!incoming.guideOnly() && desktopNotifications() && incoming.notifications()!=null && !incoming.notifications().entries().isEmpty()){
            var entry=incoming.notifications().entries().getFirst();
            if(catchupSummaryShown && entry.id()>latestNotice && entry.report()!=null && !entry.read() && !notificationsOpen){
                var tone=switch(entry.severity()){
                    case INFORMATION->DesktopNotifications.Type.INFORMATION;
                    case WARNING->DesktopNotifications.Type.WARNING;
                    case CRITICAL->DesktopNotifications.Type.ERROR;
                };
                notifications.post(null,tone,notificationTitle(entry),
                        notificationSourceText(entry.report())+" · "+notificationDetail(entry),clockMillis());
            }
            latestNotice=Math.max(latestNotice,entry.id());
        }
        if(!catchupSummaryShown){
            catchupSummaryShown=true;
            if(!incoming.guideOnly() && desktopNotifications() && incoming.notifications()!=null && incoming.notifications().unread()>0)
                notifications.post(null,DesktopNotifications.Type.INFORMATION,tr("notifications_title"),
                        tr("notifications_catchup",incoming.notifications().unread()),clockMillis());
        }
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
        deviceChoices.update(incoming);
        if(sourceMode==SourceMode.NEW_CHART || sourceMode==SourceMode.ADD_SERIES)refreshChartSources(view.archive());
        else{chartSweep.clear();chartDatasets.clear();}
        if(incoming.notice().equals("bridge_saved") && incoming.bridge()!=null &&
                java.util.Objects.equals(bridgeFrequencyDraft,Integer.toString(incoming.bridge().frequency())))bridgeFrequencyDraft=null;
        desktopFeedback(incoming);
        displayFeedback(incoming.notice());
        if(sourceMode==SourceMode.LOG && awaitingLogger){
            if(incoming.notice().equals("logger_started") && java.util.Objects.equals(activeChannel(),loggerChannel())){
                selectedLog=activeChannel();analyticsSearch="";retentionOpen=false;
                sourceMode=null;clearLoggerDraft();windows.get(App.ANALYTICS).offset=0;
                request(Action.REFRESH);
            }else if(List.of("logger_exists","logger_unavailable","install_storage","logging_limit","network_rechecking").contains(incoming.notice())){
                awaitingLogger=false;
            }
        }
        if(incoming.notice().equals("located_display"))return;
        if(incoming.notice().equals("configuration_restored")){
            clearLoggerDraft();dirty=false;confirmation=null;openingEditor=false;chosen=-1;inputLink=-1;
            rawNumbers.clear();draftNameText=null;boardDraft=null;chartDraft=null;boardDraftBase=null;
            awaitingBoard=false;awaitingChart=false;sourceMode=null;panelDraft=null;
            productionDrafts.clear();productionProgress.clear();exactPoints=List.of();inspectedChart=null;
        }
        if(resumeDashboard)request(Action.REFRESH);
        if(incoming.notice().equals("deleted")){
            dirty=false;confirmation=null;chosen=-1;inputLink=-1;
            remove(App.EDIT);
        }
        boolean accepted=saving!=null && incoming.revision()>draftRevision && incoming.selectedProgram().equals(pendingGraph);
        if(dirty && incoming.revision()!=draftRevision){
            savedProgram=ProgramBook.decode(incoming.selectedProgram(),false).programs().stream().findFirst().orElse(null);
            if(accepted || incoming.selectedProgram().equals(savedGraph)){
                draftRevision=incoming.revision();
                savedGraph=incoming.selectedProgram();
            }
        }
        if(!dirty || accepted && saving==draft){
            loadDraft();dirty=false;rawNumbers.clear();draftNameText=null;
        }
        if(accepted || !dirty || !incoming.notice().isEmpty()){saving=null;pendingGraph=null;}
        if(draft==null && windows.containsKey(App.EDIT))remove(App.EDIT);
        if(chosen>=0 && draft!=null && selected()==null){chosen=-1;inputLink=-1;}
        if(workspaceRestoring){
            workspaceRestoring=false;
            if(view.policies().isEmpty() && windows.containsKey(App.PORT))remove(App.PORT);
        }
        if(openingEditor && request>=editorRequest){
            openingEditor=false;
            if(draft!=null && incoming.notice().isEmpty()){chosen=-1;inputLink=-1;confirmation=null;selectedWire=null;wiring=null;fitOnOpen=true;bottomOnly.clear();messageUntil=0;tab(App.EDIT);return;}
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
        long revision=action==Action.SAVE_ENABLE || action==Action.SAVE || action==Action.DELETE?draftRevision:view.revision();
        send(action,target,page,label,data,revision);
    }
    private void send(Action action,UUID target,int page,String label,byte[] data,long revision){
        if(view.guideOnly())return;
        if(action!=Action.PRODUCTION_LIVE)lastSnapshotRequest=age;
        transmit(new StationPacket.Edit(view.session(),revision,action,
                target == null ? StationPacket.EMPTY : target,page,label,data,(notificationsOpen?StationPacket.INBOX_VIEW:0) | (visible(App.EDIT) || openingEditor?StationPacket.AUTOMATION_VIEW:0) | (visible(App.SETTINGS) && backupPage?StationPacket.FLOPPY_VIEW:0) | (visible(App.MONITOR) && boardDraft==null?1:0) | (visible(App.DISPLAYS)?64:0) | (visible(App.MONITOR) && boardDraft!=null?128:0) | (visible(App.ANALYTICS)?16|(sourceMode==SourceMode.LOG?StationPacket.LOGGER_VIEW:0)|(chart()?(sourceMode==null?2:512):analyticPage.equals("logging") && selectedLog!=null && sourceMode==null?1024:0):0) | (visible(App.PROCESSES)?32:0) | (visible(App.MINING) || visible(App.SIMULATION)?2048|4:0) | (visible(App.MANUFACTURING)?4096:0) | ((platterOrigin!=null && visible(platterOrigin))?8192:0) | (helpStorageVisible()?StationPacket.HELP_STORAGE_VIEW:0) | (visible(App.HARDWARE)?4 | ((hardwarePage.ordinal()+1)<<14):0) | (visible(App.DEVICES) && deviceDetail && (detailTab.equals("readings") || detailTab.equals("details") && net.sprocketgames.mainframe.manufacturing.MachineKind.isMachine(deviceRole))?8:0),windowRequest));
    }
    private int windowRequest, lastSnapshotRequest=-100, lastProductionRequest=-100;
    private boolean helpStorageVisible(){
        return !view.guideOnly() && view.powered() && visible(App.HELP) && liveHelpArticle();
    }
    private boolean liveHelpArticle(){return article.equals("app.hardware") || article.equals("app.processes");}
    private boolean liveApp(App item){return item==App.HELP?helpStorageVisible():item!=App.CARTOGRAPHY && item!=App.ORDERS && item!=App.SETTINGS && item!=App.BIOLOGY && item!=App.CATALOGUE && item!=App.MIGRATION;}
    private boolean awaitingSnapshot(App item){
        var window=windows.get(item);
        return window!=null && window.waitingForSnapshot>0;
    }
    private boolean contentLoading(App item){
        return awaitingSnapshot(item) && (item!=App.MANUFACTURING || localMachine())
                && (item!=App.DEVICES || interfaceView==null);
    }
    private void waitForSnapshot(App item){
        windows.get(item).waitingForSnapshot=++windowRequest;
        if(item==App.MINING || item==App.MANUFACTURING)
            productionProgress.keySet().removeIf(key->(key.machine()==null)==(item==App.MINING));
    }
    private void markRestoredWindows(){
        for(var item:order)if(visible(item) && liveApp(item))waitForSnapshot(item);
    }
    private void refreshWindow(App item){
        waitForSnapshot(item);
        if(item==App.DEVICES && configurationDevice==null && (!deviceDetail || device==null))requestDirectory(view.directoryStart());
        else if(item==App.DEVICES)inspectDevice();
        else request(Action.REFRESH);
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
    private net.minecraft.client.gui.screens.Screen contextHelpParent;
    void contextParent(net.minecraft.client.gui.screens.Screen parent){contextHelpParent=parent;}
    net.minecraft.client.gui.screens.Screen contextParent(){return contextHelpParent;}
    void contextArticle(String id){showArticle(id);}
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() {
        if(view.guideOnly()){if(contextHelpParent!=null)minecraft.setScreen(contextHelpParent);else super.onClose();return;}
        confirmDesktopExit(this::closeDesktop);
    }
    private void confirmDesktopExit(Runnable exit){
        leaveDisplay(()->leaveAutomation(()->leaveControlRoomApp(App.MONITOR,()->leaveControlRoomApp(App.ANALYTICS,exit))));
    }
    private void logOut(){
        if(standalone() || minecraft.level==null){closeDesktop();return;}
        persistWorkspace();
        closeSession();
        minecraft.setScreen(new CrtLogoutScreen(animationsEnabled()));
    }
    private void closeDesktop(){
        persistWorkspace();
        closeSession();super.onClose();
    }
    private boolean sessionClosed;
    private void closeSession(){
        if(sessionClosed)return;
        closeResourceInterface();
        sessionClosed=true;StationClient.closed(session());
        if(!view.guideOnly() && minecraft.getConnection()!=null)request(Action.CLOSE);
    }
    @Override public void removed(){
        releaseMap();
        if(view.guideOnly()){
            super.removed();
            return;
        }
        if(standalone())closeSession();
        else if(backupPage && !sessionClosed && minecraft.getConnection()!=null)releaseFloppy();
        persistWorkspace();
        movingWindow=false;resizing=false;dragTrack=null;panning=false;draggedNode=-1;
        super.removed();
    }
    private void changedLayout(){workspaceDirty=true;saveAfter=age+8;}
    private void persistWorkspace(){
        if(standalone() || view.localDisplay()!=null || view.localSensor()!=null){workspaceDirty=false;return;}
        if(positions==null || !workspaceDirty)return;
        for(var entry:windows.entrySet())storeWindow(entry.getKey(),entry.getValue());
        positions.set("order",order.stream().map(Enum::name).collect(java.util.stream.Collectors.joining(",")));
        if(!workspaceRestoring)positions.set("program",windows.containsKey(App.EDIT) && draft!=null?draft.id():null);
        positions.set("node",chosen);
        positions.set("panX",panX);positions.set("panY",panY);
        positions.set("editorZoom",(int)Math.round(zoom*10000));
        positions.set("editorPanelHidden",panelHidden?1:0);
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
        win.centreOnOpen=item==App.CATALOGUE && localMachine() || item==App.MANUFACTURING && localFurnace();
        if(localMachine()){
            win.x=Math.max(2,(width-456)/2)+cascade*5;win.y=Math.max(2,(height-240)/2)+cascade*5;
        }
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
            if(item.deferred() || item==App.HARDWARE_ACCESS || item==App.MIGRATION || windows.containsKey(item)
                    || item==App.EDIT && program==null || item==App.PORT && portDevice==null)continue;
            var win=initialWindow(item);
            win.hidden=positions.coordinate(key+".hidden",0)==1;
            win.offset=Math.clamp(positions.coordinate(key+".offset",0),0,256);
            windows.put(item,win);order.add(item);
        }
        focusFront();
        chosen=positions.coordinate("node",-1);panX=Math.clamp(positions.coordinate("panX",0),-20000,20000);
        panY=Math.clamp(positions.coordinate("panY",0),-20000,20000);
        panelHidden=positions.coordinate("editorPanelHidden",0)!=0;
        zoom=Math.clamp(positions.coordinate("editorZoom",positions.coordinate("zoom",100)*100)/10000.0,AutomationGraph.MIN_ZOOM,AutomationGraph.MAX_ZOOM);
        markRestoredWindows();
        if(windows.containsKey(App.EDIT) || windows.containsKey(App.PORT)){
            workspaceRestoring=true;
            send(Action.RESTORE,program,0,portDevice==null?"":portDevice.toString(),new byte[0]);
        }else if(focused!=null && liveApp(focused))refreshWindow(focused);
        else if(windows.values().stream().anyMatch(win->win.waitingForSnapshot>0))request(Action.REFRESH);
    }
    @Override public void tick() {
        if(view.guideOnly())return;
        ++age;
        if(visible(App.ORDERS))orderPanel.poll();
        if(mapWindow!=null && visible(App.CARTOGRAPHY))mapWindow.tick();
        var action=visible(App.EDIT)?selected():null;
        if(action!=recipeRequest){
            recipeRequest=action;
            if(action!=null && action.kind()==LogicProgram.Kind.ACTION && action.device()!=null){
                var row=deviceChoices.values().stream().filter(d->d.id().equals(action.device())).findFirst().orElse(null);
                if(row==null)recipeRequest=null; // The device list arrives in pages.
                else if(row.machine())send(Action.RECIPE_TARGETS,action.device(),draft.nodes().indexOf(action),action.resource(),new byte[0]);
            }
        }
        var catalogue=net.sprocketgames.mainframe.manufacturing.MaterialRouteSync.view();
        if(visible(App.MANUFACTURING) && unifiedSynthesisWindow() && lastSynthesisCatalogue!=catalogue){
            lastSynthesisCatalogue=catalogue;
            rebuildWidgets();
        }
        if(visible(App.CATALOGUE) && sizedCatalogue!=catalogue)rebuildWidgets();
        if(migrationLoading && visible(App.MIGRATION) && age-migrationRequested>=40){
            migrationIssues.clear();requestMigration();
        }
        if(desktopNotifications() && age-lastNotificationPoll>=40 && (notificationsOpen || age-lastSnapshotRequest>=60)){
            lastNotificationPoll=age;
            send(Action.NOTIFICATIONS_SYNC,null,0,"",new byte[0]);
        }
        if(interfaceView!=null && minecraft.getConnection()!=null && age%10==0)
            sendInterface(net.sprocketgames.mainframe.runtime.PeripheralConfig.Operation.REFRESH);
        if(awaitingLogger && age-loggerRequestAge>=80){
            awaitingLogger=false;request(Action.REFRESH);rebuildWidgets();
        }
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
                if(analyticPage.equals("storage")){storagePaged=false;send(Action.ARCHIVE_FIRST,null,0,archiveSearch,new byte[0]);}
                else send(Action.LOG_LIST,null,0,analyticsSearch,new byte[0]);
            }
            rebuildWidgets();
        }
        if(editorChanged && focused==App.EDIT && !launcher && confirmation==null && openDropdown==null){
            editorChanged=false;rebuildWidgets();
        }
        if(statusChanged){
            statusChanged=false;
            if(focused!=null && !statusText(focused).equals(windows.get(focused).footerMessage))rebuildWidgets();
        }
        if(machinePanel.filterOpen)machinePanel.filterSearch.advance();
        if(searchBox!=null){
            if(search.advance())rebuildWidgets();
        }else if(visibleCatalog!=null && visibleCatalog.advance()!=null){
            visibleCatalog=null;
        }
        if(platterOrigin!=null && focused==platterOrigin)refreshPlatters();
        else if(focused==App.MINING && targetPicker)refreshChoicePicker(true);
        else if(focused==App.MINING && miningTarget.isEmpty())refreshMiningTargets();
        else if(focused==App.MANUFACTURING){
            if(recipePicker)refreshChoicePicker(false);
            if(!localMachine())refreshMachineDirectory();
        }
        if(workspaceRestoring && age%40==0){
            if(age>=200){onClose();return;}
            send(Action.RESTORE,positions.id("program"),0,portDevice==null?"":portDevice.toString(),new byte[0]);
            return;
        }
        if(workspaceDirty && age>=saveAfter && !movingWindow && !resizing && dragTrack==null)persistWorkspace();
        if(!visible(App.DEVICES) && directoryRequested){send(Action.DIRECTORY,null,-1,"",new byte[0]);directoryRequested=false;}
        else if(focused==App.DEVICES && !deviceDetail && configurationDevice==null && (!directoryRequested || directoryPending && age>=queryAt)){requestDirectory(0);}
        else if(focused==App.DEVICES && !deviceDetail && configurationDevice==null && view.directoryOpen()
                && age-lastDirectoryRequest>=4 && !directoryPending){
            int offset=requestedOffset(windows.get(App.DEVICES),view.directoryStart(),view.directory().size(),view.directoryTotal());
            if(offset>=0)requestDirectory(offset);
            else if(age-lastSnapshotRequest>=10)request(Action.REFRESH);
        }
        else if(age-lastSnapshotRequest>=2 && windows.values().stream().anyMatch(win->!win.hidden && win.waitingForSnapshot>0)){
            if(visible(App.DEVICES) && deviceDetail && device!=null)inspectDevice();
            else if(focused==App.DEVICES && !view.directoryOpen())requestDirectory(0);
            else request(Action.REFRESH);
        }else if(age-lastSnapshotRequest>=(order.stream().anyMatch(item->visible(item) && liveApp(item))?10:100)){
            if(visible(App.DEVICES) && deviceDetail && device!=null)inspectDevice();
            else request(Action.REFRESH);
        }else if(age>lastSnapshotRequest && age-lastProductionRequest>=3 &&
                (visible(App.MINING) || visible(App.SIMULATION) || !localMachine() && visible(App.MANUFACTURING) || platterOrigin!=null && visible(platterOrigin))){
            lastProductionRequest=age;
            request(Action.PRODUCTION_LIVE);
        }
    }
    private Button tint(Button button,ActionTone tone){
        if(button!=null && tone!=null)actionTones.put(button,tone);
        return button;
    }
    private Button rightAction(ActionTone tone,int y,String label,Runnable click){
        int width=font.width(label)+16;
        return button(tone,w-7-width,y,width,label,click);
    }
    private Button applyIconButton(int x,int y,int width,Runnable click){
        var apply=button(x,y,width,tr("apply"),click);
        buttonIcons.put(apply,"batch_confirm");
        return apply;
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
    private Button locateButton(int x,int y,int width,net.minecraft.core.BlockPos position,Runnable action){
        var button=button(x,y,width,net.sprocketgames.mainframe.client.LocateControl.label().getString(),action);
        if(button!=null){
            net.sprocketgames.mainframe.client.LocateControl.describe(button,position);
            buttonTips.put(button,net.sprocketgames.mainframe.client.LocateControl.coordinates(position));
        }
        return button;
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
        return dropdown(x,y,width,control,options,selected,label,select,title,resource,null);
    }
    private <T> Button dropdown(int x,int y,int width,String control,List<T> options,T selected,
                              Function<T,String> label,Consumer<T> select,String title,Function<T,DesktopResource> resource,
                              Function<T,StationDropdown.StatusLabel> statusLabel){
        var key=new DropdownKey(app,control);
        var anchor=button(x,y,width,title,()->{
            if(app==App.EDIT)queries.remove(key);
            openDropdown=key;
            dropdownFirst=selected==null?0:Math.max(0,options.indexOf(selected));
            rebuildWidgets();
        });
        if(anchor==null)return null;
        boolean products=control.equals("orders.availability");
        if(resource!=null && selected!=null && !products)identify(anchor,resource.apply(selected));
        windows.get(app).selectors.add(anchor);
        anchor.active=!options.isEmpty();
        if(anchor.active && key.equals(openDropdown) && app==focused && !launcher){
            var menu=new StationDropdown<>(options,selected,label,dropdownFirst,resource,products);
            menu.statusLabel=statusLabel;
            menu.showFullOption=app==App.EDIT;
            int originalY=anchor.getY();
            if(app==App.EDIT && anchor.getX()>=left+sidebarLeft() && y>=45 && !control.equals("wire_next")) anchor.setY(originalY-sidebarOffset);
            int above=anchor.getY();
            if(searchBox!=null && app!=App.EDIT)above-=18;
            menu.layout(anchor,above,this.width,height-BAR,font,searchBox!=null,option->{
                openDropdown=null;
                if(app==App.EDIT)queries.remove(key);
                select.accept(option);
                rebuildWidgets();
            });
            anchor.setY(originalY);
            dropdownMenu=menu;
            if(app==App.EDIT && searchBox!=null && anchor.getX()>=left+sidebarLeft()){
                building.remove(anchor);
                windows.get(app).selectors.remove(anchor);
            }
        }
        return anchor;
    }
    protected boolean closeDropdown() {
        if(openDropdown==null)return false;
        openDropdown=null;
        rebuildWidgets();
        return true;
    }
    private String label(App item){if(view.localBridge() && item==App.DEVICES && view.bridge()!=null)return view.bridge().name();return tr(item.name().toLowerCase(java.util.Locale.ROOT));}
    protected boolean blocksTyping(){return loginActive() || confirmation!=null || dropdownMenu!=null && searchBox==null || launcher;}
    protected boolean desktopKey(int key,boolean shift){
        if(focused!=null && confirmation==null && !launcher && openDropdown==null){
            var win=windows.get(focused);
            if(win!=null && win.renameBox!=null && (key==256 || win.renameBox.isFocused() && (key==257 || key==335))){
                finishMachineName(win,key!=256);
                return true;
            }
        }
        if(focused==App.CATALOGUE && confirmation==null && !launcher){
            if(key==256){closeWindow(App.CATALOGUE);return true;}
            var search=windows.get(App.CATALOGUE).field;
            if(search!=null && search.isFocused()){
                if(key==257 || key==335){materialRoutes.nextMatch();return true;}
                return false;
            }
            if(key==263 || key==262){materialRoutes.scroll(key==263?-36:36,0);return true;}
            if(key==265 || key==264){materialRoutes.scroll(0,key==265?-24:24);return true;}
        }
        if(focused==App.DEVICES && interfacePanel!=null && !launcher && confirmation==null && openDropdown==null){
            if(interfacePanel.key(key))return true;
            if(key==256){backFromInterface();return true;}
        }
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
        if(focused==App.EDIT && draft!=null && !launcher && confirmation==null && dropdownMenu==null){
            if(key==256 && (wiring!=null || inputLink>=0 || selectedWire!=null)){
                wiring=null;inputLink=-1;selectedWire=null;rebuildWidgets();return true;
            }
            if(!(getFocused() instanceof EditBox) && !panning && draggedNode<0 && wiring==null){
                if(key==261 && selectedWire!=null){removeWire();return true;}
                if(key==261 && selected()!=null){askRemoval(chosen);return true;}
                if(key==268){fitGraph();changedLayout();rebuildWidgets();return true;}
                if(key>=262 && key<=265){
                    panX+=key==262?-24:key==263?24:0;panY+=key==264?-24:key==265?24:0;
                    changedLayout();return true;
                }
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
        if(item==App.CARTOGRAPHY)releaseMap();
        if(item==App.DEVICES)closeResourceInterface();
        if(item==App.ANALYTICS){clearLoggerDraft();sourceMode=null;}
        if(item==App.SETTINGS && backupPage){releaseFloppy();backupPage=false;}
        if(positions!=null)storeWindow(item,old);
        order.remove(item);focusFront();changedLayout();
    }
    record Bounds(int x,int y,int w,int h){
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
    private App restrictedApp(){
        return localMachine()?App.MANUFACTURING:view.localSensor()!=null?App.DEVICES:view.localDisplay()!=null?App.DISPLAYS:null;
    }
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
        if(standalone() || open==launcher)return;
        long now=System.nanoTime();menuFrom=menuFraction(now);menuStarted=now;launcher=open;
        if(open)startMenu.reset();
    }
    private void tab(App next){
        if(next.deferred())return;
        if(next==App.HARDWARE_ACCESS){
            if(view.hardwareAccess() && !standalone() && restrictedApp()==null){
                showLauncher(false);
                request(Action.HARDWARE_ACCESS);
            }
            return;
        }
        if(next==App.CARTOGRAPHY &&
                (standalone() || view.localSensor()!=null || view.localDisplay()!=null))return;
        if(view.localBridge() && next!=App.DEVICES && next!=App.HELP)return;
        if(localMachine() && next!=App.MANUFACTURING && next!=App.HELP && next!=App.CATALOGUE && next!=App.BIOLOGY)return;
        var win=windows.get(next);
        boolean opening=win==null,restoring=win!=null && win.hidden;
        if(win==null){
            win=initialWindow(next);
            windows.put(next,win);
        }
        win.hidden=false;revealTask=next;
        order.remove(next);order.add(next);focused=next;
        showLauncher(false);changedLayout();
        if(next==App.ORDERS){
            if(opening && !orderPanel.mode.equals(Orders.DEFAULT_PAGE))orderPanel.page(Orders.DEFAULT_PAGE);
            else if(opening || restoring)orderPanel.open();
        }
        if((opening || restoring) && liveApp(next))refreshWindow(next);
        rebuildWidgets();
        if(opening || restoring){var end=Bounds.of(win);animate(next,restoring?taskAnchor(next):end.inset(),end,restoring?200:150,false);}
    }
    private void minimize(App item){
        animate(item,Bounds.of(windows.get(item)),taskAnchor(item),200,true);
        windows.get(item).hidden=true;openDropdown=null;revealTask=item;focusFront();changedLayout();rebuildWidgets();if(item==App.PROCESSES || item==App.MONITOR || item==App.ANALYTICS || item==App.DISPLAYS)request(Action.REFRESH);
    }
    private void closeWindow(App item){
        if(item==platterOrigin)leavePlatters();
        if(view.guideOnly() && item==App.HELP){onClose();return;}
        if(localMachine() && item==App.MANUFACTURING || view.localBridge() && item==App.DEVICES){onClose();return;}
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
        boolean peripheralField=focused==App.DEVICES && current instanceof EditBox && interfaceControls.contains(current);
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
        if (minecraft.screen instanceof PhysicalScreen host && host.station == this) {
            // Only the container owns the screen lifecycle. Publishing Init for its
            // embedded desktop makes JEI switch screens on each machine snapshot.
            clearWidgets();
            clearFocus();
            init();
            setInitialFocus();
        } else {
            super.rebuildWidgets();
        }
        // Embedded peripheral fields survive a live refresh. Restore the same widget
        // with its selection intact, but never transfer focus across device sessions.
        if(peripheralField && win==windows.get(focused) && win!=null && !win.hidden && !launcher
                && confirmation==null && dropdownMenu==null && interfaceControls.contains(current)
                && children().contains(current) && ((EditBox)current).visible)setFocused(current);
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
                if(numberKey!=null && !wasSearching && !numberKey.label().startsWith("orders.") && !box.getValue().equals(previous.getValue()))box.setValue(previous.getValue());
                setFocused(box);
                box.moveCursorTo(Math.min(cursor,box.getValue().length()),false);
                box.setHighlightPos(Math.min(anchor,box.getValue().length()));
            }
        }
    }
    @Override protected void init(){
        StationClient.returned(this);
        presentedDraft=null;
        if(positions==null){
            UUID playerId=minecraft.player==null?minecraft.getUser().getProfileId():minecraft.player.getUUID();
            positions=new DesktopPositions(minecraft.gameDirectory.toPath(),playerId,view.worldId(),view.computerId());

            startMenu.shortcuts.load(positions);
            loginStarted=clockMillis();
            processMask=positions.coordinate("processResourceColumns",31)&127;
            if(view.guideOnly()){
                loginComplete=true;app=App.HELP;
                windows.put(App.HELP,initialWindow(App.HELP));order.add(App.HELP);focused=App.HELP;
            }else if(localMachine()){
                loginComplete=true;windows.put(App.MANUFACTURING,initialWindow(App.MANUFACTURING));
                order.add(App.MANUFACTURING);focused=App.MANUFACTURING;
            }else if(view.localBridge()){
                loginComplete=true;device=view.computerId();deviceRole="bridge";deviceDetail=true;
                windows.put(App.DEVICES,initialWindow(App.DEVICES));order.add(App.DEVICES);focused=App.DEVICES;
            }else if(view.localSensor()!=null){
                device=view.localSensor();deviceRole="sensor";deviceDetail=true;detailTab="settings";
                windows.put(App.DEVICES,initialWindow(App.DEVICES));order.add(App.DEVICES);focused=App.DEVICES;
            }else if(view.localDisplay()==null)restoreWorkspace();
            else{selectedPanel=view.localDisplay();var win=initialWindow(App.DISPLAYS);windows.put(App.DISPLAYS,win);order.add(App.DISPLAYS);focused=App.DISPLAYS;}

        }
        cpuSlider.unbind();checks.clear();attachmentButtons.clear();actionTones.clear();buttonIcons.clear();swatches.clear();rows.clear();selectedRows.clear();deviceTabs.clear();resourceControls.clear();buttonTips.clear();dialogButtons.clear();
        desktop.clear();
        taskButtons.clear();
        if(!standalone())startMenu.shortcuts.layout(width,height-BAR,font,this::label,restrictedApp(),view.hardwareAccess());
        dropdownMenu=null;searchBox=null;visibleCatalog=null;
        numberBoxes.clear();
        hardwareRows.clear();
        invalidFields.clear();
        for(var item:order){
            var win=windows.get(item);
            int preferredWidth=switch(item){
                case ORDERS -> 570; case CARTOGRAPHY -> Math.clamp(width*5/6,380,448); case BIOLOGY -> 510; case SIMULATION -> 650; case CATALOGUE -> materialRoutes.preferredWidth(font,windowAreaHeight()-3); case MIGRATION -> 516; case MINING -> 680; case MANUFACTURING -> localFurnace()?machineWidth():localMachine()?456:690; case SETTINGS -> settingsWidth(); case HARDWARE,HARDWARE_ACCESS -> 470; case PROCESSES -> 462; case DISPLAYS -> 458; case MONITOR -> 465;
                case PORT -> 300; case ANALYTICS -> 472; case PROGRAMS -> 448; case DEVICES -> view.localSensor()!=null || view.localBridge()?255:390;case HELP -> 548; case EDIT -> 650;
            };
            int preferredHeight=switch(item){
                case SETTINGS -> settingsHeight(win.normalW>0?win.normalW:preferredWidth); case HARDWARE,HARDWARE_ACCESS -> 288; case PROCESSES -> 242;
                case ORDERS -> 309; case CARTOGRAPHY -> Math.clamp(windowAreaHeight()*5/6,238,264); case BIOLOGY,SIMULATION -> 266; case CATALOGUE -> materialRoutes.preferredHeight(font,Math.min(width-4,win.normalW>0?win.normalW:preferredWidth)); case MIGRATION -> 225; case MINING -> 240; case MANUFACTURING -> localFurnace()?machineHeight():localMachine()?284:240; case MONITOR -> 285; case DISPLAYS -> 286;
                case PROGRAMS -> 202;
                case DEVICES -> view.localSensor()!=null || view.localBridge()?180:266;case HELP -> 324;
                case PORT -> 225; case ANALYTICS -> 278; case EDIT -> 360;
            };
            if(item==App.CATALOGUE)sizedCatalogue=net.sprocketgames.mainframe.manufacturing.MaterialRouteSync.view();
            if(item==App.MANUFACTURING && localMachine()){
                // Ignore dimensions saved by the old resizable machine screens.
                win.normalW=win.normalH=0;
                win.maximized=false;
            }
            win.preferredW=preferredWidth;win.preferredH=preferredHeight;
            win.width=win.maximized?width-4:Math.min(width-4,Math.max(minWidth(item),win.normalW>0?win.normalW:preferredWidth));
            win.footerMessage=win.waitingForSnapshot>0?"":statusText(item);
            int statusWidth=win.width-24;
            win.footerLines=item==App.EDIT || win.footerMessage.isEmpty()?List.of():font.split(Component.literal(win.footerMessage),Math.max(1,statusWidth));
            // The editor and paged lists already leave a one-line status gutter.
            int gutter=switch(item){case EDIT,PROGRAMS,ANALYTICS->16;default->0;};
            int footerHeight=win.footerLines.isEmpty()?0:win.footerLines.size()*(font.lineHeight+2)+6;
            win.footerInset=Math.max(0,footerHeight-gutter);
            int windowArea=windowAreaHeight();
            int minimumHeight=item==App.DEVICES && interfaceView!=null?255:minHeight(item);
            win.height=win.maximized?windowArea-3:Math.min(windowArea-3,Math.max(minimumHeight+win.footerInset,win.normalH>0?win.normalH:preferredHeight+win.footerInset));
            if(win.centreOnOpen || fixedWindow(item)){
                win.x=(width-win.width)/2;
                win.y=(height-win.height)/2;
                win.centreOnOpen=false;
            }
            win.listMax=0;
            win.x=Math.clamp(win.x,2,Math.max(2,width-win.width-2));
            win.y=Math.clamp(win.y,1,Math.max(1,windowArea-win.height));
            if(win.hidden)continue;
            String priorText=win.field==null?null:win.field.getValue();
            boolean editing=win.field!=null && win.field.isFocused();
            boolean editingFolder=win.folder!=null && win.folder.isFocused();
            win.widgets.clear();win.selectors.clear();win.labels.clear();win.dividers.clear();win.directoryTable=null;win.furnaceLayout=null;win.inlineJobs=false;win.tableSelection=null;win.badges.clear();win.resources.clear();win.diagram.clear();win.cableDiagram=-1;win.workMeter=null;win.pixelScroll=false;building=win.widgets;context(item);
            win.miningGpuMeter=null;
            win.miningVramTip=null;
            win.machineRows.clear();
            win.synthesisRows.clear();
            win.synthesisRoutes.clear();
            win.synthesisSlots.clear();win.synthesisTransposerPanel=null;
            field=null;folder=null;
            String articleId=contextHelpArticle(item);
            win.helpControl=articleId!=null && net.minecraft.locale.Language.getInstance().has("mainframe.help."+articleId)
                    ?button(w-(standalone()?DesktopChrome.HELP_FROM_RIGHT:69),DesktopChrome.TITLE_CONTROL_Y,DesktopChrome.TITLE_CONTROL_WIDTH,"?",()->showArticle(articleId)):null;
            if(win.helpControl!=null){
                win.helpControl.setHeight(DesktopChrome.TITLE_CONTROL_HEIGHT);
                win.helpControl.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("mainframe.help.node_link")));
            }
            if(!standalone() && !fixedWindow(item))button(w-52,4,14,win.maximized?"❐":"□",()->maximise(item)).setHeight(12);
            if(!standalone())button(w-35,4,14,"−",()->minimize(item)).setHeight(12);
            button(w-18,4,14,"×",()->closeWindow(item)).setHeight(12);
            win.renameButton=null;
            win.renameBox=null;
            win.renameTitle=null;
            win.renameSave=null;
            if(item==App.MANUFACTURING && !contentLoading(item) && productionData()!=null && productionData().detail()!=null
                    && !productionData().detail().collectionPending()){
                var machine=productionData().detail().machine();
                titleRename(machine.id(),machine.name(),48,name->machineEdit(machine,"rename","",name));
            }
            if(!contentLoading(item))buildContents();
            else{field=win.field;folder=win.folder;}
            if(field!=null && priorText!=null && item==App.PROGRAMS)
                field.setValue(priorText);
            win.field=field;win.folder=folder;
            if(win.renameButton==null && !contentLoading(item)){win.renameTarget=null;win.renameDraft=null;}
            if(item==focused && !launcher && dropdownMenu==null && confirmation==null && colourPicker==null){
                win.widgets.forEach(this::addWidget);
                if(editing && field!=null)setFocused(field);
                if(editingFolder && folder!=null)setFocused(folder);
            }
        }
        building=desktop;left=0;top=0;
        if(!standalone()){
        var start=button(2,height-BAR+3,43,tr("start"),()->{showLauncher(!launcher);rebuildWidgets();});
        buildTaskbar();
        if(launcher){
            startMenu.layout(start.getX(),width,height-BAR,font,restrictedApp(),view.hardwareAccess(),this::label,desktop::add,this::openFolder,this::tab);
        }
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
    private static final int NOTIFICATION_ROW=44, NOTICE_ALL=-1, NOTICE_TRAY=-2, NOTICE_CLEAR=-3, NOTICE_HELP=-4, NOTICE_CLOSE=-5;
    private long clearingThrough;
    private int clearExpires;
    private long latestNotice;
    private static int noticeColour(LogicProgram.Severity severity){
        return switch(severity){
            case INFORMATION -> 0xff99d6ca;
            case WARNING -> Severity.WARNING.colour();
            case CRITICAL -> Severity.ERROR.colour();
        };
    }
    private long pressedNotice;
    private long migrationNotice;
    private boolean migrationLoading;
    private int migrationRequested;
    private String migrationComputer="";
    private UUID migrationSource;
    private int migrationSelected;
    private final List<net.sprocketgames.mainframe.hardware.MiningService.UpgradeEntry> migrationIssues=new ArrayList<>();
    private int notificationX(){return width-LOGOUT_WIDTH-5-20;}
    private int taskEnd(){return width-TRAY-(desktopNotifications()?23:3);}
    private Bounds notificationToggle(){return new Bounds(notificationX(),height-BAR+3,20,16);}
    private Bounds notificationPanel(){
        int right=notificationX()+20;
        int width=Math.min(340,right-4);
        int h=Math.min(269,Math.max(93,height-BAR-10));
        return new Bounds(right-width,height-BAR-h-4,width,h);
    }
    private Button notificationClear(Bounds panel){
        String title=tr(clearingThrough!=0 && age<clearExpires?"notifications_sure":"notifications_clear");
        int w=font.width(tr("notifications_sure"))+14;
        var button=Button.builder(Component.literal(title),unused->{}).bounds(panel.x+panel.w-w-8,panel.y+23,w,16).build();
        button.active=!notificationEntries().isEmpty();
        return button;
    }
    private Button notificationReadAll(Bounds panel){
        String title=tr("notifications_read_all");
        int width=font.width(title)+12;
        var button=Button.builder(Component.literal(title),unused->{})
                .bounds(notificationClear(panel).getX()-width-4,panel.y+23,width,16).build();
        button.active=view.notifications().unread()>0;
        return button;
    }
    private int notificationVisible(Bounds panel){return Math.max(1,(panel.h-49)/NOTIFICATION_ROW);}
    private List<net.sprocketgames.mainframe.hardware.NotificationService.Entry> notificationEntries(){
        return view.notifications().entries();
    }
    private void clampNotificationScroll(){
        notificationFirst=Math.clamp(notificationFirst,0,
                Math.max(0,notificationEntries().size()-notificationVisible(notificationPanel())));
    }
    private long notificationHit(double x,double y){
        if(notificationToggle().contains(x,y))return NOTICE_TRAY;
        if(!notificationsOpen)return 0;
        var panel=notificationPanel();
        if(!panel.contains(x,y))return 0;
        if(x>=panel.x+panel.w-21 && x<panel.x+panel.w-5 && y>=panel.y+3 && y<panel.y+16)return NOTICE_CLOSE;
        if(x>=panel.x+panel.w-40 && x<panel.x+panel.w-24 && y>=panel.y+3 && y<panel.y+16)return NOTICE_HELP;
        var clear=notificationClear(panel);
        if(clear.isMouseOver(x,y) && clear.active)return NOTICE_CLEAR;
        var all=notificationReadAll(panel);
        if(all.isMouseOver(x,y) && all.active)return NOTICE_ALL;
        int rowY=(int)y-panel.y-43;
        if(rowY<0 || rowY>=notificationVisible(panel)*NOTIFICATION_ROW)return 0;
        int index=notificationFirst+rowY/NOTIFICATION_ROW;
        return index<notificationEntries().size()?notificationEntries().get(index).id():0;
    }
    private void paintNotificationButton(Paint p,int mx,int my){
        var button=notificationToggle();
        boolean hover=notificationHit(mx,my)==NOTICE_TRAY;
        DesktopChrome.surface(p,hover && pressedNotice==NOTICE_TRAY?"inset":"raised",button.x,button.y,button.w,button.h,
                hover || notificationsOpen?positions.chrome.title:DesktopPalette.CONTROL);
        // A compact message icon fits beside the weather display.
        int unread=view.notifications().unread();
        int left=button.x+(unread>0?2:4),top=button.y+(unread>0?7:4);
        p.rect(left,top,11,7,DesktopPalette.MUTED);
        p.rect(left+1,top+1,9,5,DesktopPalette.FIELD);
        p.rect(left+2,top+1,7,1,DesktopPalette.MUTED);
        p.rect(left+4,top+2,3,1,DesktopPalette.MUTED);
        if(unread>0){
            String count=Integer.toString(unread);
            int bw=font.width(count)+4;
            p.rect(button.x+button.w-bw,button.y-2,bw,10,DesktopPalette.FIELD);
            p.text(count,button.x+button.w-bw+2,button.y-1,RED);
        }
    }
    private void paintNotificationCentre(Paint p,int mx,int my){
        var panel=notificationPanel();
        int x=panel.x,y=panel.y,w=panel.w;
        p.layer();
        DesktopChrome.window(p,x,y,w,panel.h,DesktopPalette.PANEL,positions.chrome.title,positions.chrome.accent);
        p.text(tr("notifications_title"),x+8,y+5,DesktopPalette.TEXT);
        DesktopChrome.surface(p,"raised",x+w-21,y+3,16,13,DesktopPalette.CONTROL);
        DesktopChrome.surface(p,"raised",x+w-40,y+3,16,13,DesktopPalette.CONTROL);
        p.text("?",x+w-34,y+6,DesktopPalette.TEXT);
        p.text("X",x+w-16,y+6,DesktopPalette.TEXT);
        Button all=notificationReadAll(panel),clear=notificationClear(panel);
        p.text(fit(tr("notifications_unread",view.notifications().unread()),all.getX()-x-12),x+8,y+27,DesktopPalette.MUTED);
        boolean prior=pressed;
        pressed=pressedNotice==NOTICE_ALL;
        control(p,all,true,mx,my);
        pressed=pressedNotice==NOTICE_CLEAR;
        actionTones.put(clear,ActionTone.DELETE);
        control(p,clear,true,mx,my);
        actionTones.remove(clear);
        pressed=prior;
        clampNotificationScroll();
        var entries=notificationEntries();
        if(entries.isEmpty()){
            p.text(tr("notifications_empty"),x+8,y+52,DesktopPalette.MUTED);
            return;
        }
        long hovered=notificationHit(mx,my);
        String tip=hovered==NOTICE_CLEAR?tr("notifications_history"):null;
        int visible=notificationVisible(panel),rowWidth=w-16-(entries.size()>visible?8:0);
        for(int i=0;i<visible && notificationFirst+i<entries.size();i++){
            var entry=entries.get(notificationFirst+i);
            int ry=y+43+i*NOTIFICATION_ROW;
            boolean hot=hovered==entry.id();
            DesktopChrome.surface(p,hot && pressedNotice==entry.id()?"inset":"raised",x+8,ry,rowWidth,NOTIFICATION_ROW-2,
                    hot?positions.chrome.title:entry.read()?DesktopPalette.PANEL:DesktopPalette.CONTROL);
            if(!entry.read())p.rect(x+9,ry+4,2,NOTIFICATION_ROW-10,positions.chrome.accent);
            int iconX=x+14;
            if(entry.report()!=null && entry.severity()!=LogicProgram.Severity.INFORMATION)
                DiagnosticIcon.paint(p,iconX+2,ry+15,entry.severity()==LogicProgram.Severity.CRITICAL?Severity.ERROR:Severity.WARNING);
            else if(entry.report()!=null)p.sprite("help_button",iconX,ry+13,14,14);
            else if(entry.kind().equals("UPGRADE_ISSUE"))DiagnosticIcon.paint(p,iconX+2,ry+11,Severity.WARNING);
            else if(!entry.material().isEmpty())p.sprite("mining",iconX,ry+8,14,14);
            else p.sprite("help_button",iconX,ry+8,14,14);
            String stamp=notificationTimestamp(entry);
            var severity=AutomationPresentation.severity(entry.severity());
            int colour=noticeColour(entry.severity());
            String title=notificationTitle(entry),detail=notificationDetail(entry);
            p.text(fit(title,rowWidth-34-font.width(severity)),x+33,ry+5,entry.read()?DesktopPalette.MUTED:DesktopPalette.TEXT);
            p.text(severity,x+8+rowWidth-font.width(severity)-5,ry+5,colour);
            p.text(fit(detail,rowWidth-30),x+33,ry+17,DesktopPalette.MUTED);
            String source=entry.report()==null?"":notificationSourceText(entry.report());
            int dateX=x+8+rowWidth-font.width(stamp)-5;
            p.text(fit(source,Math.max(0,dateX-x-38)),x+33,ry+29,positions.chrome.accent);
            p.text(stamp,dateX,ry+29,DesktopPalette.MUTED);
            if(hot)tip=title+"\n"+detail+(source.isBlank()?"":"\n"+source)
                    +(noticeDestination(entry)==null?"":"\n"+tr("notifications_open"));
        }
        if(tip!=null)tooltip(p,font,tip,mx,my,width,height);
        if(entries.size()>visible)
            new Track(x+w-13,y+43,visible*NOTIFICATION_ROW-2,visible,entries.size()-visible,notificationFirst,false)
                    .draw(p,positions.chrome.title,5);
    }

    private static final java.time.format.DateTimeFormatter NOTICE_TIME=java.time.format.DateTimeFormatter
            .ofPattern("d MMM HH:mm",java.util.Locale.getDefault(java.util.Locale.Category.FORMAT))
            .withZone(java.time.ZoneId.systemDefault());
    private String notificationSourceText(net.sprocketgames.mainframe.hardware.NotificationService.Report report){
        String name=report.source();
        if(report.code().startsWith("gpu_") && !report.detail().isBlank())name=report.detail();
        return name.isBlank()?report.host():report.host()+" · "+name;
    }
    private String notificationDetail(net.sprocketgames.mainframe.hardware.NotificationService.Entry entry){
        var report=entry.report();
        if(report==null)return entry.kind().equals("UPGRADE_ISSUE")?tr("notifications_report_hint"):
                entry.kind().equals("UNLOCKED")?tr("notifications_simulation_available",notificationMaterial(entry.material())):notificationMaterial(entry.material());
        if(report.code().equals("automation"))return report.message().isBlank()?tr("alert.triggered",report.source()):report.message();
        if(report.code().startsWith("module.")){
            try{return HardwareDiagnosis.text(net.sprocketgames.mainframe.core.HardwareSurvey.Status.valueOf(report.detail())).getString();}
            catch(IllegalArgumentException unknown){return tr("alert.module.body");}
        }
        if(report.code().equals("recovered"))return tr("alert.recovered."+report.detail().toLowerCase(java.util.Locale.ROOT));
        return tr("alert."+report.code()+".body",report.detail());
    }
    private Runnable noticeDestination(net.sprocketgames.mainframe.hardware.NotificationService.Entry entry){
        var report=entry.report();
        if(report==null || !view.computerId().equals(report.computer()) || !view.powered())return null;
        var target=report.target();
        if(report.code().equals("automation") || report.code().equals("admission")){
            if(view.programs().stream().noneMatch(program->program.id().equals(target)))return null;
            return ()->openAutomation(target,report.source());
        }
        if(target!=null && !target.equals(report.computer())){
            // The directory uses computer-scoped measurement IDs. Manufacturing selects the physical device.
            var binding=net.sprocketgames.mainframe.runtime.SystemTelemetry.productionId(report.computer(),target);
            var row=deviceChoices.values().stream().filter(d->d.connected() && !d.routed()
                    && d.id().equals(d.machine()?binding:target)).findFirst().orElse(null);
            if(row==null)return null;
            if(row.machine())return ()->{tab(App.MANUFACTURING);selectMachine(target);};
            if(!row.role().equals("sensor") && !row.role().equals("actuator"))return null;
            return ()->{
                tab(App.DEVICES);device=target;deviceRole=row.role();configurationDevice=row;
                inspectDevice();send(Action.CONFIGURE_DEVICE,target,deviceRole.equals("sensor")?0:1,"",new byte[0]);
            };
        }
        if(report.code().startsWith("module.")){
            var category=report.code().substring("module.".length());
            for(var page:HardwarePage.values())if(page.name().equalsIgnoreCase(category))
                return ()->{tab(App.HARDWARE);chooseHardware(page);};
            return null;
        }
        var page=switch(report.code()){
            case "power","blackout","delivery","battery","assist","critical_battery","depleted"->HardwarePage.POWER;
            case "ram","memory_stop"->HardwarePage.RAM;
            case "graphics","gpu_heat","gpu_shutdown","gpu_power","vram","display"->HardwarePage.GRAPHICS;
            case "storage","recording"->HardwarePage.STORAGE;
            case "addresses","network","devices_lost"->HardwarePage.NETWORKING;
            default->HardwarePage.CPU;
        };
        return ()->{tab(App.HARDWARE);chooseHardware(page);};
    }
    private String notificationTimestamp(net.sprocketgames.mainframe.hardware.NotificationService.Entry entry){
        if(entry.timestamp()>0)return NOTICE_TIME.format(java.time.Instant.ofEpochMilli(entry.timestamp()));
        if(entry.createdAt()>0)return tr("day",1+entry.createdAt()/24000);
        return tr("notifications_earlier");
    }

    private void activateNotice(long id){
        if(id==NOTICE_TRAY){
            clearingThrough=0;
            notificationsOpen=!notificationsOpen;
            if(notificationsOpen){showLauncher(false);lastNotificationPoll=-100;rebuildWidgets();}
            return;
        }
        if(id==NOTICE_CLOSE){notificationsOpen=false;return;}
        if(id==NOTICE_HELP){notificationsOpen=false;showArticle("notifications");return;}
        if(id==NOTICE_CLEAR && !notificationEntries().isEmpty()){
            if(clearingThrough!=0 && age<clearExpires){
                send(Action.NOTIFICATIONS_CLEAR,null,0,Long.toString(clearingThrough),new byte[0]);
                clearingThrough=0;notificationFirst=0;
            }else{clearingThrough=notificationEntries().getFirst().id();clearExpires=80+age;}
            return;
        }
        clearingThrough=0;
        if(id==NOTICE_ALL){
            send(Action.NOTIFICATIONS_READ_ALL,null,0,"",new byte[0]);
            return;
        }
        for(var entry:notificationEntries())if(entry.id()==id){
            if(entry.kind().equals("UPGRADE_ISSUE")){
                notificationsOpen=false;
                migrationNotice=id;migrationLoading=true;migrationComputer="";migrationSource=null;migrationSelected=0;migrationIssues.clear();
                tab(App.MIGRATION);
                windows.get(App.MIGRATION).offset=0;
                requestMigration();
            }else{
                if(!entry.read())send(Action.NOTIFICATION_READ,null,0,Long.toString(id),new byte[0]);
                var destination=noticeDestination(entry);
                if(destination!=null){notificationsOpen=false;destination.run();}
                else if(!entry.material().isEmpty()){
                    notificationsOpen=false;
                    materialRoutes.reveal(entry.material());
                    tab(App.CATALOGUE);
                }
            }
            return;
        }
    }

    private void requestMigration(){
        migrationRequested=age;
        send(Action.MIGRATION_REPORT,null,0,Long.toString(migrationNotice),new byte[0]);
    }

    void migration(StationPacket.Migration packet,net.sprocketgames.mainframe.hardware.NotificationService.Upgrade page){
        if(packet.notice()!=migrationNotice || packet.start()!=migrationIssues.size())return;
        if(page!=null){
            migrationSource=page.source();
            migrationComputer=page.computer();
            migrationIssues.addAll(page.issues());
        }
        migrationLoading=!packet.done();
        if(!migrationLoading && visible(App.MIGRATION))rebuildWidgets();
    }

    private void migrationApp(){
        if(migrationLoading){paragraph(28,tr("refreshing"));return;}
        if(migrationIssues.isEmpty()){
            endBody(paragraph(beginBody(28),tr("migration_earlier")),h-8);
            return;
        }
        if(view.computerId().equals(migrationSource))productionHeader(migrationComputer,tr("mining"),()->tab(App.MINING));
        else propertyLabel(8,28,fit(migrationComputer,w-16));
        var rows=new ArrayList<DesktopTable.Row<Runnable>>();
        var families=net.sprocketgames.mainframe.manufacturing.MaterialRouteSync.view().families();
        String selectedDetails="";
        var win=windows.get(app);
        for(int index=0;index<migrationIssues.size();index++){
            var issue=migrationIssues.get(index);
            String family=issue.family().isEmpty()?tr("migration_no_family"):families.stream()
                    .filter(entry->entry.id().equals(issue.family())).map(net.sprocketgames.mainframe.hardware.MaterialRouteView.Family::name)
                    .findFirst().orElse(issue.family());
            String target=materialName(issue.oldTarget());
            String action=tr(issue.conflict()?"migration_conflict_action":issue.family().isEmpty()?"migration_missing_action":"migration_work_action");
            String reason=tr(issue.conflict()?"migration_conflict":issue.family().isEmpty()?"migration_missing":"migration_work");
            String card=issue.gpu().isEmpty()?prod("automatic"):issue.gpu();
            String settings=tr("migration_settings",prod(issue.enabled()?"synthesis.on":"synthesis.off"),
                    issue.priority(),card,issue.cap(),number(issue.paidWork()));
            String details=target+" · "+family+"\n"+settings+"\n"+action;
            int selection=index;
            Runnable choose=()->{migrationSelected=selection;rebuildWidgets();};
            if(index==migrationSelected){win.tableSelection=choose;selectedDetails=settings+"\n"+action;}
            rows.add(productionRow(issue.oldTarget(),details,List.of(target,family,reason),choose));
        }
        var lines=font.getSplitter().splitLines(selectedDetails,w-20,net.minecraft.network.chat.Style.EMPTY);
        int detailsY=h-Math.min(h-88,lines.size()*(font.lineHeight+2)+12);
        industryTable(44,detailsY,null,List.of("migration_target","migration_family","status"),List.of(84,65,99),rows,21);
        win.dividers.add(detailsY);
        int y=detailsY+6;
        for(var line:lines){
            if(y+font.lineHeight>=h-4)break;
            win.labels.add(new Label(8,y,line.getString(),DesktopPalette.MUTED));
            y+=font.lineHeight+2;
        }
    }
    private String notificationTitle(net.sprocketgames.mainframe.hardware.NotificationService.Entry entry){
        if(entry.report()!=null){
            var report=entry.report();
            if(report.code().equals("automation"))return report.title().isBlank()?ui("default_title"):report.title();
            return report.code().startsWith("module.")?tr("alert.module.title"):tr("alert."+report.code()+".title");
        }
        String key=switch(entry.kind()){
            case "IDENTIFIED" -> "notifications_identified";
            case "UNLOCKED" -> "notifications_unlocked";
            case "UPGRADE_ISSUE" -> "notifications_upgrade";
            default -> "notifications_title";
        };
        return entry.party()?tr("notifications_team_prefix",tr(key)):tr(key);
    }
    private String notificationMaterial(String id){
        if(id==null || id.isBlank())return "";
        return net.sprocketgames.mainframe.manufacturing.MaterialRouteSync.view().routes().stream()
                .filter(route->route.id().equals(id)).findFirst().map(route->materialName(route.output()))
                .orElse(Component.translatable("mainframe.routes.undiscovered").getString());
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
        var logout=button(width-LOGOUT_WIDTH-2,height-BAR+3,LOGOUT_WIDTH,tr("log_out"),()->confirmDesktopExit(this::logOut));
        buttonIcons.put(logout,"log_out");
        if(width!=lastDesktopWidth){revealTask=focused;lastDesktopWidth=width;}
        var tasks=java.util.Arrays.stream(App.values()).filter(windows::containsKey).toList();
        int y=height-BAR+3,x=48,end=taskEnd();
        int total=tasks.stream().mapToInt(item->taskWidth(item)+2).sum();
        boolean overflow=!tasks.isEmpty() && total>end-x;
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
            button(taskEnd()-14,y,14,"›",()->scrollTasks(1)).active=taskLast<tasks.size();
            taskTrack=new Track(trackX,height-5,trackWidth,tasks.size()-lastStart,lastStart,taskFirst,true);
        }
    }
    private enum HardwarePage {
        CPU(DesktopReference.CPU_HARDWARE,"processor","parallel_unit"), RAM("hardware.ram","ram","dense_ram"),
        POWER("hardware.power","power_controller","advanced_power_controller","power_input","hardware_connector","backup_battery","advanced_backup_battery"),
        STORAGE("production.partitions","drive_controller","drive_platter"),
        GRAPHICS("hardware.graphics","graphics_controller","graphics_processor","matrix_processor","graphics_capacity","graphics_output"),
        NETWORKING("hardware.network","network_controller"),
        COMMUNICATIONS("tablet","communications_array","antenna_element","quantum_antenna"),
        COOLING("hardware.cooling","cooling_fin","coolant_pipe");
        final String key,article;
        final List<String> parts;
        HardwarePage(String article,String... parts){
            this.key=name().toLowerCase(java.util.Locale.ROOT);this.article=article;this.parts=List.of(parts);
        }
        String title(){return hw(key);}
    }
    private static String hw(String key,Object... args){return Component.translatable("mainframe.hardware.ui."+key,args).getString();}
    private HardwarePage hardwarePage=HardwarePage.CPU;
    private UUID editingAssembly;
    private String assemblyDraft="";
    private final AssemblySections assemblySections=new AssemblySections();
    private final java.util.Map<Button,AssemblySections.Header> assemblyHeaders=new java.util.IdentityHashMap<>();
    private int hardwareFirst,hardwareSampleAge;
    private record Gauge(long value,long capacity,int color){}
    private record Meter(int x,int y,int width,Gauge gauge){}
    private record Figure(int x,int y,String text,float scale,int color){}
    private record HardwareRow(String summary,Gauge gauge,boolean missing,Severity severity){}
    private final List<Integer> hardwareDividers=new ArrayList<>();
    private final List<Meter> hardwareMeters=new ArrayList<>();
    private final List<Figure> hardwareFigures=new ArrayList<>();
    private final java.util.Map<Button,HardwareRow> hardwareRows=new java.util.IdentityHashMap<>();
    private final java.util.Map<Button,Severity> hardwareCategories=new java.util.IdentityHashMap<>();
    private static final int SIDEBAR_LEFT=6, SIDEBAR_TOP=23, SIDEBAR_BOTTOM=10;
    private static final int SIDEBAR_INSET=4, SIDEBAR_ROW_GAP=2, SIDEBAR_ROW_MIN=24;
    private static final int SIDEBAR_FILL=0xff26363a, SIDEBAR_EDGE=0xff526568;
    private record SectionSidebar(int right,int bottom,int contentTop,int rows,int total){
        int contentHeight(){return bottom-SIDEBAR_INSET-contentTop();}
        int rowTop(int index){return contentTop()+index*(contentHeight()+SIDEBAR_ROW_GAP)/rows;}
        int rowHeight(int index){return rowTop(index+1)-rowTop(index)-SIDEBAR_ROW_GAP;}
        int trackX(){return right-SIDEBAR_INSET-7;}
        int rowRight(){return scrolls()?trackX()-3:right-SIDEBAR_INSET;}
        int detailsX(){return right+12;}
        boolean scrolls(){return rows<total;}
    }
    private static SectionSidebar hardwareSidebar(int width,int height){
        if(width<282)return null;
        return sectionSidebar(Math.clamp(width/3,105,152)-2,height,SIDEBAR_TOP+SIDEBAR_INSET,
                HardwarePage.values().length,HardwarePage.values().length);
    }
    private static SectionSidebar sectionSidebar(int right,int height,int contentTop,int total,int maxRows){
        int bottom=height-SIDEBAR_BOTTOM;
        int contentHeight=bottom-SIDEBAR_INSET-contentTop;
        int rows=Math.clamp((contentHeight+SIDEBAR_ROW_GAP)/(SIDEBAR_ROW_MIN+SIDEBAR_ROW_GAP),1,maxRows);
        return new SectionSidebar(right,bottom,contentTop,rows,total);
    }
    private SectionSidebar manufacturingSidebar(int width,int height){
        var directory=matchingMachineDirectory();
        return sectionSidebar(Math.clamp(width-408,76,166),height,SIDEBAR_TOP+SIDEBAR_INSET+21,
                directory==null?0:directory.total(),ProductionView.Choices.LIMIT);
    }
    private Track sidebarTrack(){
        if(app==App.HELP){
            int extent=h-9-HELP_NAV_TOP;
            return helpNavMax<=0 || extent<=0?null:new Track(left+helpPaneX(w)-8,top+HELP_NAV_TOP,
                    extent,extent,helpNavMax,helpNavigationOffset(),false,true);
        }
        var sidebar=app==App.HARDWARE && platterOrigin!=app?hardwareSidebar(w,h):
                app==App.ORDERS?orderPanel.sidebar(w,h):app==App.MANUFACTURING && !localMachine()?manufacturingSidebar(w,h):null;
        int first=app==App.HARDWARE?hardwareFirst:app==App.ORDERS?orderPanel.first:machineFirst;
        return sidebar==null || !sidebar.scrolls()?null:new Track(left+sidebar.trackX(),top+sidebar.contentTop(),sidebar.contentHeight(),
                sidebar.rows,sidebar.total-sidebar.rows,first,false,true);
    }
    private void chooseHardware(HardwarePage page){
        hardwarePage=page;windows.get(App.HARDWARE).offset=0;refreshWindow(App.HARDWARE);rebuildWidgets();
    }
    private String hardwareSummary(HardwarePage page,HardwareDetails d){
        if(d==null)return tr("unavailable");
        return switch(page){
            case CPU -> hw("work_short",number(view.work()),number(view.capacity()));
            case RAM -> d.banks()==0?hw("missing"):hw("slots_short",memory(d.usedMemoryMb()),memory(view.memoryMb()));
            case POWER -> powerRatio(d);
            case STORAGE -> d.drives()==0?hw("missing"):HardwareAssemblies.storageRatio(d.storage());
            case GRAPHICS -> d.cards().isEmpty()?hw("missing"):gpuRatio(d.gpuWork(),d.gpuCapacity());
            case NETWORKING -> d.networkControllers()==0?hw("missing"):hw("address_row",number(d.addresses()),number(d.effectiveAddresses()));
            case COMMUNICATIONS -> d.arrays()==0?hw("missing"):hw("range",number(d.range()));
            case COOLING -> d.fins()+d.coolantPorts()==0?hw("passive"):hw("temperature",number(Math.round(view.temperature())));
        };
    }
    private static Severity hardwareSeverity(HardwarePage page,HardwareDetails details){
        if(details==null)return Severity.NORMAL;
        var severity=details.alerts().category(HardwareSurvey.Category.valueOf(page.name()));
        return page==HardwarePage.STORAGE && !details.storage().complete()?severity.highest(Severity.WARNING):severity;
    }
    private static String hardwareMissingText(HardwarePage page,HardwareDetails details){
        return details.alerts().fault(HardwareSurvey.Category.valueOf(page.name()))==Severity.NORMAL?hw("missing"):hw("assembly.unavailable");
    }
    private int hwText(int x,int y,String text,int color){
        return hwText(x,y,w-x-18,text,color);
    }
    private int hwText(int x,int y,int width,String text,int color){
        var win=windows.get(app);
        for(var line:font.getSplitter().splitLines(text,Math.max(32,width),net.minecraft.network.chat.Style.EMPTY)){
            win.labels.add(new Label(x,y,line.getString(),color));y+=font.lineHeight+2;
        }
        return y+3;
    }
    private static String number(long value){return String.format(java.util.Locale.ROOT,"%,d",value);}
    private static String ratio(Gauge g){return hw("ratio",number(g.value),number(g.capacity));}
    private Gauge usage(long value,long capacity){
        return capacity>0?new Gauge(value,capacity,positions.chrome.accent):null;
    }
    private Gauge usage(HardwarePage page,HardwareDetails d){
        return switch(page){
            case CPU -> usage(view.work(),view.capacity());
            case RAM -> usage(d.usedMemoryMb(),view.memoryMb());
            case POWER -> usage(Math.round(d.powerMeter().consumption()*40),40L*d.delivery());
            case STORAGE -> d.storage().complete()?usage(d.storage().usedMb(),d.storage().capacityMb()):null;
            case GRAPHICS -> new Gauge(d.gpuWork(),d.gpuCapacity(),positions.chrome.accent);
            case NETWORKING -> usage(d.addresses(),d.effectiveAddresses());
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
        if(gauge!=null && y+2>=bodyStart && y+7<=h-9)hardwareMeters.add(new Meter(x,y+2,width,gauge));
        return y+13;
    }
    private int stats(int x,int y,String... pairs){
        return stats(x,y,i->DesktopPalette.TEXT,pairs);
    }
    private int stats(int x,int y,IntUnaryOperator valueColor,String... pairs){
        int width=w-x-18,half=(width-10)/2;
        for(int i=0;i<pairs.length;){
            int columns=2;
            if(i+3>=pairs.length || font.width(pairs[i])>half || font.width(pairs[i+2])>half
                    || font.width(pairs[i+1])>half || font.width(pairs[i+3])>half)columns=1;
            int bottom=y;
            for(int j=0;j<columns;j++,i+=2){
                int at=x+j*(half+10);
                windows.get(app).labels.add(new Label(at,y,pairs[i],DesktopPalette.MUTED));
                bottom=Math.max(bottom,figure(at,y+11,pairs[i+1],columns==2?half:width,1.5f,valueColor.applyAsInt(i/2)));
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
    private int heatGauge(int x,int y,Severity severity){
        double heat=view.temperature();
        String icon=switch(severity){case NORMAL->"thermometer";case WARNING->"heat_warm";case ERROR->"heat_hot";};
        badge(x,y,icon,heat>=0?guide("thermal",Math.round(heat)):tr("unavailable"),severity.colourOr(NEUTRAL),
                heat>=0?hw("heat_limit",net.sprocketgames.mainframe.hardware.power.PowerSystem.THROTTLE_START):tr("unavailable"));
        y+=14;
        if(heat<0)return y;
        int limit=net.sprocketgames.mainframe.hardware.power.PowerSystem.THROTTLE_START;
        int color=severity.colourOr(positions.chrome.accent);
        if(y>=bodyStart && y+5<=h-9)hardwareMeters.add(new Meter(x,y,w-x-18,new Gauge(Math.round(heat),limit,color)));
        return hwText(x,y+8,hw("heat_limit",limit),DesktopPalette.MUTED);
    }
    private static final int PROCESS_X=7,PROCESS_Y=79;
    private final java.util.Map<String,Integer> processPages=new java.util.LinkedHashMap<>();
    private ProcessReport.Filter processFilter=ProcessReport.Filter.ALL;
    private String processSort="name";
    private boolean processDescending,processSorted;
    private int processMask=31,processPan,processMenuX;
    private final DropdownKey processMenu=new DropdownKey(App.PROCESSES,"columns");
    private record ProcessTarget(StationView.ProcessRow row,int page){}
    private DesktopTable<ProcessTarget> processTable;
    private StationView.ProcessRow lastProcessClick;
    private long processClickAt;
    private record SummaryMeter(String label,String value,int amount,int cap){}
    private List<SummaryMeter> processMeters=List.of();
    private static final int[] PROCESS_WIDTHS={94,82,40,40,48,48,60,58,52};
    private static String gpuRatio(int used,int capacity){
        String work=gpu(used),limit=gpu(capacity);
        int unit=work.indexOf(' ');
        if(work.substring(unit).equals(limit.substring(limit.indexOf(' '))))work=work.substring(0,unit);
        return work+" / "+limit;
    }
    private String processTitle(String key){return tr("process."+key.toLowerCase(java.util.Locale.ROOT));}
    private boolean processQueryChanged;
    private ProcessReport.Query processQuery(){
        return new ProcessReport.Query(processSort,processDescending,processFilter,processColumn(ProcessReport.COLUMNS.indexOf("storage")),processPages);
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
            case "status"->!r.reason().isBlank() && !r.state().equals("RUNNING")?ProductionText.state(r.reason().split(" · ",2)[0]):processStatus(r.state());
            case "cpu"->r.units()<0 || view.capacity()==0?"·":processRate(r.units()*100/view.capacity())+"%";
            case "power"->r.fe()<0?"·":hw("rate",PROCESS_POWER.format(r.fe()));
            case "ram"->memory(r.ramMb());
            case "storage"->r.storageMb()<0?"·":memory(r.storageMb());
            case "gpu"->view.hardware()==null || view.hardware().gpuCapacity()==0?"·":processRate(r.gpuWork()*100.0/view.hardware().gpuCapacity())+"%";
            case "vram"->r.service().equals("SIMULATION")?"·":memory(r.vramMb());
            default->r.deviceRefs()<0?"·":number(r.deviceRefs());
        };
    }
    private DesktopTable.Row<ProcessTarget> processLine(StationView.ProcessRow r,List<DesktopTable.Column> cols,int page){
        var values=new ArrayList<String>();
        for(var col:cols)values.add(page==0?processValue(col.key(),r):values.isEmpty()?tr(page<0?"previous_page":"next_page"):"");
        String arrow=!r.expandable() || page!=0?"":processPages.containsKey(r.service())?"table_open":"table_closed";
        int severity=ProcessReport.severity(r.state());
        int color=severity==5?RED:severity==4?AMBER:severity==3?positions.chrome.accent:DesktopPalette.MUTED;
        String tip=processName(r);
        if(!r.reason().isBlank()){
            for(String reason:r.reason().split(" · "))tip+=" · "+ProductionText.state(reason);
        }else if(severity>=4)tip=tr("wait."+r.state().toLowerCase(java.util.Locale.ROOT));
        return new DesktopTable.Row<>(new ProcessTarget(r,page),values,r.detail() || page!=0?18:10,arrow,color,tip);
    }
    private void processes(){
        var win=windows.get(app);
        int used=view.work(),cap=view.capacity();
        var hw=view.hardware();
        processMeters=List.of(new SummaryMeter(processTitle("cpu"),cap<=0?"·":processRate(100.0*used/cap)+"%",used,cap),
                new SummaryMeter(processTitle("gpu"),hw==null || hw.gpuCapacity()==0?"·":processRate(100.0*hw.gpuWork()/hw.gpuCapacity())+"%",hw==null?0:hw.gpuWork(),hw==null?0:hw.gpuCapacity()),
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
        int statusWidth=PROCESS_WIDTHS[1];
        for(var row:view.processes())
            statusWidth=Math.max(statusWidth,font.width(processValue("status",row))+12);
        for(int i=0;i<ProcessReport.COLUMNS.size();i++)if(processColumn(i)){
            String key=ProcessReport.COLUMNS.get(i);
            String title=processTitle(key)+(processSorted && processSort.equals(key)?(processDescending?" ↓":" ↑"):"");
            columns.add(new DesktopTable.Column(key,title,i==1?statusWidth:PROCESS_WIDTHS[i],i>=2));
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
        processTable=new DesktopTable<>(font,w-14,h-PROCESS_Y-9,columns,rows,"",0,rows.size(),Integer.MAX_VALUE,DesktopTable.ROW,9);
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
                positions.set("processResourceColumns",processMask);changedLayout();openDropdown=null;
                if(processSort.equals(key)){processSort="name";processDescending=false;queryProcesses();}
                else if(key.equals("storage"))queryProcesses();
                else rebuildWidgets();
            });
            dropdownMenu=menu;
        }
    }
    private void paintProcesses(Paint p){
        int width=(w-18)/processMeters.size(),x=left+PROCESS_X;
        for(var meter:processMeters){
            p.text(meter.label,x,top+23,DesktopPalette.MUTED);
            float scale=Math.min(1.25f,(width-6f)/Math.max(1,font.width(meter.value)));
            p.canvas(x,top+35,scale);p.text(meter.value,0,0,DesktopPalette.TEXT);p.endCanvas();
            p.progress(x,top+50,width-8,3,meter.amount,meter.cap,positions.chrome.accent);
            x+=width;
        }
        processTable.paint(p,left+PROCESS_X,top+PROCESS_Y,windows.get(app).offset,processPan,positions.chrome.accent);
    }
    private Track processTrack(){
        var win=windows.get(app);
        if(win.directoryTable!=null && win.directoryTable.horizontalMax()>0)
            return new Track(left+win.tableX,top+win.tableY+DesktopTable.HEADER+win.directoryTable.visibleRows*win.directoryTable.rowHeight+1,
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
        if(processTable==null || awaitingSnapshot(App.PROCESSES))return false;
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
        if(processTable==null || awaitingSnapshot(App.PROCESSES))return true;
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
        if(r.service().equals("MINING")){tab(App.MINING);return;}
        if(r.target()==null)return;
        switch(r.service()){
            case "MANUFACTURING"->{tab(App.MANUFACTURING);selectMachine(r.target());}
            case "AUTOMATION"->{openAutomation(r.target(),"");}
            case "DASHBOARD"->{tab(App.MONITOR);send(Action.BOARD_SELECT,r.target(),0,"",new byte[0]);}
            case "DISPLAYS"->{tab(App.DISPLAYS);selectDisplay(r.target().getLeastSignificantBits());}
            case "RECORDING","HISTORY"->{if(r.source()!=null){tab(App.ANALYTICS);if(r.service().equals("HISTORY"))storageSelection=r.source();else selectedLog=r.source();changePage(r.service().equals("HISTORY")?"storage":"logging");selectArchive(r.source());}}
            case "POLLING"->{
                device=r.target();
                deviceRole=deviceChoices.values().stream().filter(d->d.machine() && d.id().equals(device))
                        .map(StationView.Device::role).findFirst().orElse("sensor");
                deviceDetail=true;detailTab="readings";previewInput=r.source().input();previewResource=r.source().resource();
                tab(App.DEVICES);inspectDevice();
            }
        }
    }

    private int faultDetail(int x,int y,int width,HardwareAssemblies.Page page,HardwareSurvey.Fault fault,String message,int color){
        var site=fault==null?null:fault.position();
        if(site==null || !fault.reason().hasFaultSite() || !net.sprocketgames.mainframe.hardware.wiring.DeviceMarker.inDimension(page.dimension()))
            return hwText(x,y+3,width,message,color);
        var cell=new net.minecraft.core.BlockPos(site.x(),site.y(),site.z());
        int locateWidth=Math.min(width/3,font.width(tr("locate"))+15);
        locateButton(x+width-locateWidth,y,locateWidth,cell,()->{
            send(Action.ASSEMBLY_LOCATE,new UUID(0,cell.asLong()),page.category().ordinal(),"fault",new byte[0]);
            onClose();
        });
        return Math.max(y+18,hwText(x,y+3,width-locateWidth-6,message,color));
    }
    private int assemblyList(int x,int y,HardwareAssemblies.Page page){
        if(page==null || !page.category().name().equals(hardwarePage.name()))return y;
        int width=w-x-18;
        if(page.warning()!=null && page.sections().stream().noneMatch(section->page.warning().equals(section.unformed()))){
            var issue=page.warning();
            y=faultDetail(x,y,width,page,issue,HardwareDiagnosis.text(issue.reason()).getString(),HardwareDiagnosis.severity(issue.reason()).colour());
        }
        String prefix=page.category().name()+"/";
        var installed=new java.util.HashSet<String>();
        for(var s:page.sections())installed.add(prefix+s.kind()+"/"+s.anchor());
        assemblySections.retain(prefix,installed);
        if(page.sections().isEmpty())return y;
        y=hwText(x,hardwareSection(y),hw("assemblies"),positions.chrome.accent);
        boolean first=true;
        for(var section:page.sections()){
            if(!first && y-1>=bodyStart && y-1<h-9)hardwareDividers.add(y-1);
            first=false;
            var at=section.anchor();
            String key=prefix+section.kind()+"/"+at;
            String title=section.name();
            String summary=section.summary().isEmpty()?"":switch(section.kind()){
                case "networking"->hw("assembly.addresses",section.summary());
                case "communications"->hw("range",section.summary());
                default->section.summary();
            };
            String status=hw("assembly."+section.status());
            int color=section.severity().colourOr(switch(section.status()){case "unavailable","idle"->DesktopPalette.MUTED;default->0;});
            var header=new AssemblySections.Header(key,title,summary,status,color,section.severity());
            var button=row(x,y,width,title,false,()->{assemblySections.toggle(key);rebuildWidgets();});
            button.setHeight(header.height());
            if(header.clipsName(font,width)){
                buttonTips.put(button,title);
                button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(title)));
            }
            assemblyHeaders.put(button,header);
            y+=header.height()+2;
            if(assemblySections.open(key)){
                var pos=new net.minecraft.core.BlockPos(at.x(),at.y(),at.z());
                var target=net.sprocketgames.mainframe.hardware.AssemblyIdentity.target(section.kind(),pos);
                if(section.unformed()==null && target.equals(editingAssembly)){
                    int saveWidth=font.width(tr("save"))+12;
                    int cancelWidth=font.width(tr("cancel"))+12;
                    int textWidth=width-saveWidth-cancelWidth-8;
                    field=field(x,y,textWidth,title,assemblyDraft);
                    field.setResponder(text->assemblyDraft=text);
                    button(x+textWidth+2,y,saveWidth,tr("save"),()->{
                        send(Action.ASSEMBLY_RENAME,target,0,assemblyDraft,new byte[0]);
                        editingAssembly=null;rebuildWidgets();
                    });
                    button(x+textWidth+saveWidth+4,y,cancelWidth,tr("cancel"),()->{editingAssembly=null;rebuildWidgets();});
                    y+=20;
                }else if(section.unformed()==null){
                    int locateWidth=font.width(tr("locate"))+15;
                    int renameWidth=DesktopChrome.TITLE_CONTROL_WIDTH;
                    int renameX=x+width-renameWidth;
                    var locate=locateButton(renameX-4-locateWidth,y,locateWidth,pos,()->send(Action.ASSEMBLY_LOCATE,target,0,"",new byte[0]));
                    locate.active=net.sprocketgames.mainframe.hardware.wiring.DeviceMarker.inDimension(page.dimension());
                    var rename=button(renameX,y,renameWidth,tr("rename"),()->{
                        editingAssembly=target;assemblyDraft=title;rebuildWidgets();
                    });
                    buttonIcons.put(rename,"rename");
                    y+=20;
                }
                for(var metric:section.metrics())if(metric.label().equals("fault"))
                    y=faultDetail(x+6,y+1,width-6,page,section.unformed(),metric.value(),metric.severity().colourOr(DesktopPalette.TEXT));
                var metrics=section.metrics().stream().filter(metric->!metric.label().equals("fault")).toList();
                y=assemblyMetrics(x,y,width,metrics);
                if(section.storage()!=null)y=driveAllocation(x+6,y,width-6,section.storage());
                if(!section.advice().isEmpty())y=hwText(x+6,y,width-6,hw(section.advice()),section.severity().colourOr(DesktopPalette.TEXT));
                for(var group:section.groups()){
                    y=hwText(x+6,hardwareSection(y),group.name(),positions.chrome.accent);
                    y=assemblyMetrics(x,y,width,group.metrics());
                }
                y+=3;
            }
        }
        return y;
    }
    private int assemblyMetrics(int x,int y,int width,List<HardwareAssemblies.Metric> metrics){
        int requiredWidth=metrics.stream().mapToInt(metric->
                Math.max(font.width(hw("assembly.metric."+metric.label())),font.width(metric.value()))).max().orElse(0);
        int columns=width>=224 && (width-8)/2>=requiredWidth+4?2:1;
        int stride=(width-8)/columns;
        for(int i=0;i<metrics.size();i++){
            var metric=metrics.get(i);int col=i%columns,atX=x+6+stride*col;
            String tip=hardwarePage==HardwarePage.COOLING && metric.label().equals("active")?hw("assembly.metric.active_tip"):null;
            windows.get(app).labels.add(new Label(atX,y,fit(hw("assembly.metric."+metric.label()),stride-4),DesktopPalette.MUTED,tip));
            windows.get(app).labels.add(new Label(atX,y+11,fit(metric.value(),stride-4),metric.severity().colourOr(DesktopPalette.TEXT),tip));
            if(col+1==columns || i+1==metrics.size())y+=25;
        }
        return y;
    }
    private static String assignmentLabel(net.sprocketgames.mainframe.core.StorageUsage.Assignment assignment) {
        return prod(assignment.label());
    }
    private int compactMetric(int x,int y,int width,String caption,String value,int color){
        int valueWidth=font.width(value);
        if(font.width(caption)+valueWidth+10>width){
            y=hwText(x,y,width,caption,DesktopPalette.MUTED);
            return hwText(x,y,width,value,color);
        }
        var labels=windows.get(app).labels;
        labels.add(new Label(x,y,caption,DesktopPalette.MUTED));
        labels.add(new Label(x+width-valueWidth,y,value,color));
        return y+font.lineHeight+3;
    }
    private int driveAllocation(int x,int y,int width,net.sprocketgames.mainframe.core.StorageUsage storage){
        if(!storage.complete())y=hwText(x,y,width,hw("storage.partial"),AMBER);
        var assignments=net.sprocketgames.mainframe.core.StorageUsage.Assignment.values();
        int labelWidth=java.util.Arrays.stream(assignments).mapToInt(a->font.width(assignmentLabel(a))).max().orElse(0);
        int first=Math.max(labelWidth,font.width(tr("library.assignment")))+10;
        String[] headings={tr("library.assignment"),hw("storage.platters"),tr("library.used"),tr("library.capacity")};
        int column=(width-first)/3;
        String unknown=tr("unavailable");
        boolean table=column>=java.util.Arrays.stream(headings).skip(1).mapToInt(font::width).max().orElse(0)+5;
        if(table)y=allocationRow(x,y,width,first,column,headings,DesktopPalette.MUTED);
        for(var assignment:assignments){
            var allocation=storage.allocation(assignment);
            String count=number(allocation.platters()),used=memory(allocation.usedMb()),cap=memory(allocation.capacityMb());
            if(!storage.complete()){
                if(allocation.platters()==0)count=used=cap=unknown;
                else {
                    count=hw("storage.at_least",count);
                    used=hw("storage.at_least",used);
                    cap=hw("storage.at_least",cap);
                }
            }
            if(table)y=allocationRow(x,y,width,first,column,new String[]{assignmentLabel(assignment),count,used,cap},DesktopPalette.TEXT);
            else {
                y=hwText(x,y,width,assignmentLabel(assignment),positions.chrome.accent);
                y=compactMetric(x,y,width,headings[1],count,DesktopPalette.TEXT);
                y=compactMetric(x,y,width,headings[2],used,DesktopPalette.TEXT);
                y=compactMetric(x,y,width,headings[3],cap,DesktopPalette.TEXT);
            }
        }
        return y+4;
    }
    private int allocationRow(int x,int y,int width,int first,int column,String[] cells,int color){
        var labels=windows.get(app).labels;
        labels.add(new Label(x,y,fit(cells[0],first-5),color,cells[0]));
        for(int i=1;i<cells.length;i++){
            int right=x+Math.min(width,first+i*column)-4;
            int space=column-5;
            var text=fit(cells[i],space);
            labels.add(new Label(right-font.width(text),y,text,color,cells[i]));
        }
        return y+font.lineHeight+3;
    }
    private void hardware(){
        HardwareDetails d=age-hardwareSampleAge<=100?view.hardware():null;
        var sidebar=hardwareSidebar(w,h);
        int start=24;
        hardwareDividers.clear();hardwareMeters.clear();hardwareFigures.clear();hardwareCategories.clear();assemblyHeaders.clear();
        if(sidebar==null){
            Function<HardwarePage,StationDropdown.StatusLabel> status=page->{
                var severity=hardwareSeverity(page,d);
                return new StationDropdown.StatusLabel(page.title(),"",0,severity);
            };
            var selected=status.apply(hardwarePage);
            var selector=dropdown(8,23,w-16,"hardware.category",List.of(HardwarePage.values()),hardwarePage,
                    HardwarePage::title,this::chooseHardware,hardwarePage.title(),null,status);
            if(selector!=null && selected.severity()!=Severity.NORMAL)hardwareCategories.put(selector,selected.severity());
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
                boolean noCapacity=d!=null && shortValue.equals(hw("missing"));
                if(noCapacity)shortValue=hardwareMissingText(page,d);
                hardwareRows.put(b,new HardwareRow(shortValue,d==null?null:usage(page,d),
                        noCapacity,hardwareSeverity(page,d)));
            }
        }
        int x=sidebar==null?8:sidebar.detailsX();
        int y=hwText(x,beginBody(start),hardwarePage.title(),positions.chrome.accent)+3;
        if(d==null){endBody(hwText(x,y,hw("unavailable"),DesktopPalette.MUTED),h-9);return;}
        String summary=hardwareSummary(hardwarePage,d);
        int color=DesktopPalette.TEXT;
        var meter=usage(hardwarePage,d);
        var alerts=d.alerts();
        var cpuHeat=alerts.severity(CPU_TEMPERATURE);
        boolean missing=summary.equals(hw("missing"));
        if(missing)y=hwText(x,y,hardwareMissingText(hardwarePage,d),DesktopPalette.MUTED);
        switch(hardwarePage){
            case CPU -> {
                if(meter!=null)y=gauge(x,y,hw("cpu_work_label"),hw("units_tick",ratio(meter)),meter);
                String capacity=tr("work_capacity",number(net.sprocketgames.mainframe.core.ProcessingCapacity.workPerSecond(view.work())),number(net.sprocketgames.mainframe.core.ProcessingCapacity.workPerSecond(view.capacity())));
                windows.get(app).labels.add(new Label(x,y,capacity,DesktopPalette.MUTED,tr("work_capacity_tip"),w-18,true));
                y+=font.lineHeight+2;
                y=heatGauge(x,y+2,cpuHeat);
                y=stats(x,hardwareSection(y),i->i==1?alerts.severity(CPU_QUEUE).colourOr(color):color,
                        hw("rated_capacity"),hw("units_tick",number(d.normalBudget())),hw("queued"),number(alerts.cpuWaiting()));
            }
            case RAM -> {
                if(meter!=null)y=gauge(x,y,hw("automation_slots"),memory(d.usedMemoryMb())+" / "+memory(view.memoryMb()),meter);
                var wait=alerts.severity(RAM_QUEUE);
                if(wait!=Severity.NORMAL)y=hwText(x,y,d.ramPaused()>0?hw("ram_paused",number(d.ramPaused())):hw("ram_work_wait"),wait.colour());
                y=hwText(x,hardwareSection(y),hw("memory_allocation"),positions.chrome.accent);
                for(var service:net.sprocketgames.mainframe.core.WorkloadScheduler.Service.values()){
                    Integer reserved=d.memoryReservations().get(service);
                    if(reserved==null)continue;
                    String label=service==net.sprocketgames.mainframe.core.WorkloadScheduler.Service.SYSTEM
                            ?hw("operating_system"):tr("service."+service.name().toLowerCase(java.util.Locale.ROOT));
                    y=compactMetric(x,y,w-x-18,label,memory(reserved),color);
                }
                y=compactMetric(x,y+4,w-x-18,hw("available_memory"),memory(d.availableMemoryMb()),color);
                if(!missing)y=stats(x,hardwareSection(y),hw("banks_label"),number(d.banks()),hw("total_memory"),memory(view.memoryMb()));
            }
            case POWER -> {
                var reading=d.powerMeter();
                var supply=alerts.severity(POWER_SUPPLY);
                int width=w-x-18;
                y=gauge(x,y,hw("power.consumption"),powerRatio(d),meter);
                if(reading.deficit()){
                    y=hwText(x,y,hw("power_work_wait"),supply.colour());
                    if(reading.unmetDemand()>0)y=powerMetric(x,y,width,"power.shortfall",reading.unmetDemand());
                }else if(reading.batteryAssist())y=hwText(x,y,hw("power.battery_assist"),supply.colour());

                y=hwText(x,hardwareSection(y),hw("power.breakdown"),positions.chrome.accent);
                y=powerMetric(x,y,width,"power.idle_consumption",reading.idle());
                y=powerMetric(x,y,width,"power.cpu_consumption",reading.cpu());
                y=powerMetric(x,y,width,"power.gpu_consumption",reading.gpu());

                y=hwText(x,hardwareSection(y),hw("power.supply_statistics"),positions.chrome.accent);
                y=stats(x,y,hw("power.external_input"),powerRate(reading.incoming()),
                        hw("power.demand"),powerRate(reading.demand()));
                if(!d.integrated() && Double.isFinite(d.ratedDemand()))y=stats(x,y,hw("power.delivery"),powerRate(d.delivery()),
                        hw("power.rated"),powerRate(d.ratedDemand()));

                y=hwText(x,hardwareSection(y),hw("power.reserve"),positions.chrome.accent);
                var reserve=d.reserve();
                if(!reserve.complete())y=hwText(x,y,hw("reserve_unknown"),DesktopPalette.MUTED);
                else if(reserve.count()==0)y=hwText(x,y,hw("no_backup"),DesktopPalette.MUTED);
                else {
                    var battery=new Gauge(reserve.stored(),reserve.capacity(),positions.chrome.accent);
                    int percent=(int)Math.round(100.0*reserve.stored()/Math.max(1,reserve.capacity()));
                    y=gauge(x,y,hw("battery"),percent+"%",battery);
                    y=hwText(x,y,hw("fe",ratio(battery)),DesktopPalette.MUTED);
                    double netDischarge=reading.netDischarge();
                    if(netDischarge==0)y=hwText(x,y,hw("power.battery_idle"),DesktopPalette.MUTED);
                    else y=powerMetric(x,y,width,netDischarge>0?"discharging":"charging",Math.abs(netDischarge));
                    if(reading.sustainedDischarge())
                        y=compactMetric(x,y,width,hw("power.runtime"),batteryRuntime(reserve.stored(),netDischarge),color);
                }
            }
            case STORAGE -> {
                var storage=d.storage();
                if(!missing || !storage.complete())y=gauge(x,y,hw("storage.total_used"),HardwareAssemblies.storageRatio(storage),meter);
                button(x,y,w-x-18,tr("production.platters"),this::openPlatters);y+=20;
                if(!storage.complete())y=hwText(x,y,hw("storage.partial"),AMBER);
                if(meter!=null && meter.value>=meter.capacity)y=hwText(x,y,tr("production.storage_full"),DesktopPalette.MUTED);
                var recordings=alerts.severity(STORAGE_READINGS);
                var mining=alerts.severity(MINING_STORAGE);
                if(recordings!=Severity.NORMAL)y=hwText(x,y,hw("recording_storage_wait"),recordings.colour());
                if(mining!=Severity.NORMAL)y=hwText(x,y,hw("mining_storage_wait"),mining.colour());
                y=hwText(x,hardwareSection(y),hw("storage.allocation"),positions.chrome.accent);
                for(var assignment:net.sprocketgames.mainframe.core.StorageUsage.Assignment.values()){
                    var allocation=storage.allocation(assignment);
                    if(allocation.capacityMb()==0){
                        y=compactMetric(x,y,w-x-18,assignmentLabel(assignment),
                                storage.complete()?hw("storage.no_assignment"):tr("unavailable"),DesktopPalette.MUTED);
                    } else {
                        String value=memory(allocation.usedMb())+" / "+memory(allocation.capacityMb());
                        if(!storage.complete())value=hw("storage.accessible_only",value);
                        y=gauge(x,y,assignmentLabel(assignment),value,usage(allocation.usedMb(),allocation.capacityMb()));
                    }
                }
                y=stats(x,hardwareSection(y),hw("controllers"),number(d.drives()),hw("platter_count"),number(d.platterCount()));
            }
            case GRAPHICS -> {
                var gpuHeat=alerts.severity(GPU_TEMPERATURE);
                var gpuMemory=alerts.severity(GPU_MEMORY);
                if(!d.cards().isEmpty()){
                    int work=d.gpuWork(),available=d.gpuCapacity(),rated=d.gpuRated();
                    String utilisation=available==0?"": " · "+processRate(100.0*work/available)+"%";
                    y=gauge(x,y,hw("gpu_utilisation"),gpuRatio(work,available)+utilisation,meter);
                    int vram=d.vramMb(),reserved=d.reservedVramMb();
                    var memoryGauge=new Gauge(reserved,vram,positions.chrome.accent);
                    y=gauge(x,y,prod("vram"),memory(reserved)+" / "+memory(vram),memoryGauge,gpuMemory.colourOr(color));
                    if(alerts.severity(GPU_POWER)!=Severity.NORMAL)y=hwText(x,y,hw("gpu_power_wait"),Severity.WARNING.colour());
                    if(gpuMemory!=Severity.NORMAL)y=hwText(x,y,hw("gpu_memory_wait"),gpuMemory.colour());
                    y=stats(x,hardwareSection(y),hw("rated_capacity"),gpu(rated),hw("gpu_work_power"),powerRate(d.powerMeter().gpu()));
                    if(rated>0){
                        double peak=d.cards().stream().filter(c->c.hasCompute()).mapToDouble(c->c.hottest()).max().orElse(0);
                        y=stats(x,y,i->gpuHeat.colourOr(color),hw("gpu_peak"),hw("temperature",String.format(java.util.Locale.ROOT,"%.1f",peak)),
                                hw("gpu_throttling"),processRate(100.0*d.thermallyLostGpuCapacity()/rated)+"%");
                    }
                }else if(gpuMemory!=Severity.NORMAL)y=hwText(x,y,hw("gpu_memory_wait"),gpuMemory.colour());
                y=hwText(x,hardwareSection(y),hw("display_slots"),positions.chrome.accent);
                y=hwText(x,y,d.displays().ready()?hw("display_row",d.displays().assigned(),d.displayCapacity()):hw("display_unknown"),DesktopPalette.MUTED);
                var display=alerts.severity(GPU_DISPLAYS);
                if(alerts.displayFault()!=null)y=hwText(x,y,Component.translatable("mainframe.graphics."+alerts.displayFault()).getString(),display.colour());
                if(d.displays().waiting()>0)y=hwText(x,y,hw("waiting_displays")+" "+d.displays().waiting(),display.colour());
            }
            case NETWORKING -> {
                if(d.invalidCableRoute())y=hwText(x,y,Component.translatable("mainframe.wire.rigid_branch").getString(),alerts.severity(NETWORK_ROUTE).colour());
                if(meter!=null)y=gauge(x,y,hw("address_slots"),ratio(meter),meter);
                String slots=hw("ratio",number(d.networkControllers()),number(HardwareSurvey.networkControllerSlots(d.networkLimit())));
                y=stats(x,hardwareSection(y),i->i==1?alerts.severity(NETWORK_ADDRESSES).colourOr(color):color,
                        hw("network_controllers"),slots,hw("waiting_devices"),number(view.waiting()));
            }
            case COMMUNICATIONS -> {
                if(!missing)y=stats(x,y,hw("arrays_label"),number(d.arrays()),hw("tablet_range"),hw("range",d.range()),
                        hw("remote_access"),hw(d.quantum()?"any_dimension":"local_dimension"));
            }
            case COOLING -> {
                var flow=alerts.severity(COOLANT_FLOW);
                y=heatGauge(x,y,cpuHeat);
                if(d.fins()+d.coolantPorts()==0)y=hwText(x,y,hw("passive"),color);
                else y=stats(x,hardwareSection(y),i->i==2?flow.colourOr(color):color,
                        hw("fins"),number(d.fins()),hw("coolers_label"),number(d.coolantPorts()),hw("coolant"),hw("mb_tick",d.waterUsed()));
                if(flow!=Severity.NORMAL)y=hwText(x,y,hw("coolant_flow_wait"),flow.colour());
            }
        }
        y=assemblyList(x,y,d.assemblies());
        y=hardwareSection(y);
        y=hwText(x,y,hw("upgrades"),positions.chrome.accent);
        if(d.integrated()){
            y=hwText(x,y,hw("integrated."+hardwarePage.name().toLowerCase(java.util.Locale.ROOT)),color);
            endBody(y,h-9);
            return;
        }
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
        if(hardwarePage==HardwarePage.GRAPHICS && d.cards().stream().anyMatch(card->card.thermalLimited()))
            y=hwText(x,y,hw("graphics.cooling_advice"),alerts.severity(GPU_TEMPERATURE).colourOr(color));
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
    private static String powerRate(double rate){
        return hw("rate",PROCESS_POWER.format(rate));
    }
    private static String powerRatio(HardwareDetails details){
        if(details.integrated())return powerRate(details.powerMeter().consumption());
        return hw("rate",hw("ratio",PROCESS_POWER.format(details.powerMeter().consumption()),number(details.delivery())));
    }
    private int powerMetric(int x,int y,int width,String key,double rate){
        return compactMetric(x,y,width,hw(key),powerRate(rate),DesktopPalette.TEXT);
    }
    private static String batteryRuntime(long stored,double netDischarge){
        long seconds=(long)(stored/netDischarge/20);
        if(seconds>=3600)return hw("power.runtime_hours",number(seconds/3600),number(seconds/60%60));
        if(seconds>=60)return hw("power.runtime_minutes",number(seconds/60),number(seconds%60));
        return hw("power.runtime_seconds",number(seconds));
    }
    private App productionSource;
    private App platterOrigin;
    private int platterReturnOffset,platterReturnPan,lastPlatterRequest=-10;
    private boolean targetPicker,recipePicker,showMachineSettings,showCardSettings;
    private UUID selectedPlatter,productionMachine;
    private String miningTarget="",targetSearch="",recipeSearch="",selectedFace="FRONT";
    private int lastMiningRequest,lastTargetRequest,lastMachineRequest;
    private String machineSearch="";
    private int machineFirst,machineSearchAt=-1;
    private int targetSearchAt=-1,recipeSearchAt=-1;
    private int lastRecipeRequest;
    private final java.util.Map<String,String> productionDrafts=new java.util.HashMap<>();
    private record ProgressKey(UUID machine,String recipe){}
    private final java.util.Map<ProgressKey,ProductionProgress> productionProgress=new java.util.HashMap<>();
    private ProductionView liveProduction;
    private StationPacket.MachineSlots machineSlots;
    private boolean backupPage;
    private StationPacket.FloppySlots floppySlots;
    void refreshFloppySlots(StationPacket.FloppySlots incoming){
        if(!visible(App.SETTINGS) || !backupPage)return;
        floppySlots=incoming;
        rebuildWidgets();
    }
    private net.minecraft.world.item.ItemStack inventoryCarried(){
        if(focused==App.SETTINGS && backupPage && floppySlots!=null)return floppySlots.carried();
        if(localMachine() && minecraft!=null && minecraft.player!=null)return minecraft.player.inventoryMenu.getCarried();
        return machineSlots==null?net.minecraft.world.item.ItemStack.EMPTY:machineSlots.carried();
    }
    private void releaseFloppy(){
        transmitInventory(new StationPacket.InventoryClick(session(),view.computerId(),StationPacket.FLOPPY_SLOT,0,
                StationPacket.InventoryAction.EJECT,0,List.of()));
        floppySlots=null;
    }
    private final java.util.Map<String,net.sprocketgames.mainframe.manufacturing.MachineInventory.Row> machineBuffers=new java.util.HashMap<>();
    void refreshMachineSlots(StationPacket.MachineSlots slots){
        if(slots.reset() || machineSlots==null || !slots.machine().equals(machineSlots.machine()))machineBuffers.clear();
        for(var row:slots.rows())machineBuffers.put(row.job(),row);
        machineSlots=slots;
        if(slots.reset() || slots.rows().stream().anyMatch(row->row.job().startsWith(MachineInventory.COLLECTION_SLOT)))
            machinePanel.remaining=machineBuffers.values().stream()
                    .filter(row->row.job().startsWith(MachineInventory.COLLECTION_SLOT) && !row.output().stack().isEmpty())
                    .map(MachineInventory.Row::output).sorted(java.util.Comparator.comparingInt(MachineInventory.Buffer::slot)).toList();
    }
    abstract void transmitInventory(StationPacket.InventoryClick click);

    Bounds machineArea(){
        var win=windows.get(App.MANUFACTURING);
        return focused==App.MANUFACTURING && win!=null && !win.hidden && localFurnace() && !launcher && confirmation==null
                ?new Bounds(win.x,win.y,win.width,win.height):null;
    }
    Bounds jeiArea(){
        // JEI uses these bounds to lay out its search field and preserve search focus.
        // Keep them tied to the physical window, independently of slot input and modal state.
        if(localMachine() && unifiedSynthesisWindow() && !biologicalWindow() && visible(App.CATALOGUE))
            return new Bounds(0,0,width,height);
        var win=windows.get(App.MANUFACTURING);
        if(localMachine() && win!=null && !win.hidden && win.width>0 && win.height>0){
            return new Bounds(win.x,win.y,win.width,win.height);
        }
        return new Bounds(0,0,width,height);
    }
    record HoverItem(net.minecraft.world.item.ItemStack stack,Bounds area){}
    HoverItem machineItem(double x,double y){
        var win=windows.get(App.MANUFACTURING);
        if(openDropdown!=null || launcher || confirmation!=null || ItemHover.typing(this)
                || notificationsOpen && notificationPanel().contains(x,y))return null;
        var painted=ItemHover.get(this,x,y);
        if(painted!=null)return painted;
        if(focused==App.ORDERS && visible(App.ORDERS))return orderPanel.hoverItem(x,y);
        if(focused!=App.MANUFACTURING || !visible(App.MANUFACTURING))return null;
        if(machinePanel.filterVisible()){
            int index=machinePanel.filterIndex(x,y);
            if(index<0 || index>=machinePanel.face.filters().size())return null;
            var item=DesktopResource.lookup("item",machinePanel.face.filters().get(index));
            return item==null?null:new HoverItem(item.stack(),machinePanel.filterSlot(index));
        }
        if(!machinePanel.current(win))return null;
        var slot=inventorySlotAt(win,x,y);
        if(slot!=null && !slot.stack.isEmpty())return new HoverItem(slot.stack,slot.bounds);
        if(win.furnaceLayout!=null){
            int i=win.furnaceLayout.target(x-win.x,y-win.y)-1;
            if(i>=0){
                var b=win.furnaceLayout.slot(i);
                return new HoverItem(minecraft.player.getInventory().getItem(i),new Bounds(win.x+b.x,win.y+b.y,18,18));
            }
        }
        var hit=machinePanel.hit(x,y);
        String id=slot!=null?slot.ghost:hit!=null?hit.item():"";
        var item=id.isEmpty()?null:DesktopResource.lookup("item",id);
        return item==null?null:new HoverItem(item.stack(),slot==null?hit.area():slot.bounds);
    }
    record DropArea(Bounds area,Runnable accept){}
    List<DropArea> machineDrops(net.minecraft.world.item.ItemStack stack){
        var win=windows.get(App.MANUFACTURING);
        if(machineArea()==null || stack.isEmpty() || openDropdown!=null || !inventoryCarried().isEmpty())return List.of();
        var item=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        if(machinePanel.filterVisible())return machinePanel.filterDrop(item);
        if(!machinePanel.current(win) || machinePanel.selecting>=0)return List.of();
        // An order input can also be a filterable output (e.g. paper in the press).
        if(StationClient.preferJeiCheatStack() && machinePanel.data.jobs().stream()
                .anyMatch(job->job.ordered() && job.ingredients().stream().anyMatch(input->input.item().equals(item))))
            return List.of();
        var matches=machinePanel.choices().stream().filter(o->o.item().equals(item)).toList();
        if(matches.isEmpty())return List.of();
        var id=machinePanel.owner;
        return machinePanel.hits.stream().filter(hit->hit.lane()>=0).map(hit->new DropArea(hit.area(),()->{
            if(!machinePanel.current(win) || !id.equals(machinePanel.owner) || !inventoryCarried().isEmpty())return;
            if(matches.size()==1)machinePanel.choose(matches.getFirst(),hit.lane());
            else machinePanel.picker(hit.lane());
        })).toList();
    }

    boolean machineDropHighlight;
    private boolean ghostDropActive(){
        if(machineDropHighlight && !inventoryCarried().isEmpty())machineDropHighlight=false;
        return machineDropHighlight;
    }
    private final MachinePanel machinePanel=new MachinePanel();

    private final class MachinePanel {
        private record Hit(Bounds area,List<Component> tip,Runnable action,String item,int lane) {}
        private record Option(String id,String item,String family,List<Component> tip,boolean ready) {}
        private final List<Hit> hits=new ArrayList<>();
        private final List<InventorySlot> slots=new ArrayList<>();
        private final List<Option> options=new ArrayList<>();
        private List<String> groups=List.of();
        private int selecting=-1,laneOffset,gridOffset;
        private boolean collecting,queueOpen;
        private int queueOffset,queueRequested,queueInset,queueOverflow;
        private List<MachineInventory.Buffer> remaining=List.of();
        private Track track;
        private String query="",family="";
        private UUID owner;
        private ProductionView.MachineDetail data;
        private Window window;
        private static final int BORDER=0xff1d2b30,INSET=0xff192b30,DIV=0xff50676a,MINT=0xff93d6c6,MUTED=0xff859a9d;
        private boolean synth(){return data.synthesis()!=null;}
        private final ResourceSearch filterSearch=new ResourceSearch();
        private boolean filterOpen;
        private ProductionView.Face face;
        private int filterX,filterY;

        private boolean filterVisible(){
            return showMachineSettings && !filterOpen && face!=null && window!=null && productionData()!=null
                    && window==windows.get(App.MANUFACTURING) && productionData().detail()==data
                    && filterY>=window.listTop && filterY+18<=window.listTop+window.scrollHeight;
        }
        private Bounds filterSlot(int index){
            return new Bounds(window.x+filterX+20*index,window.y+filterY,18,18);
        }
        private int filterIndex(double x,double y){
            if(!filterVisible())return -1;
            int size=face.filters().size()+(canAddFilter(face,data.machine())?1:0);
            for(int i=0;i<size;i++)
                if(filterSlot(i).contains(x,y))return i;
            return -1;
        }
        private List<DropArea> filterDrop(String item){
            var side=face.name();
            var id=owner;
            if(face.filters().contains(item) || face.filters().size()>=ProductionView.Face.MAX_FILTER_ITEMS)return List.of();
            machineFilterCatalog();
            if(!filterItems.contains(item))return List.of();
            return List.of(new DropArea(filterSlot(face.filters().size()),()->{
                if(filterVisible() && owner.equals(id) && face.name().equals(side))edit("filter",side,item);
            }));
        }
        private void paintFilter(Paint p,int mx,int my){
            for(int i=0;i<face.filters().size();i++){
                var area=filterSlot(i);
                var item=DesktopResource.lookup("item",face.filters().get(i));
                paintSlot(p,area,item==null?net.minecraft.world.item.ItemStack.EMPTY:item.stack(),area.contains(mx,my));
            }
            if(!canAddFilter(face,data.machine()))return;
            var area=filterSlot(face.filters().size());
            paintSlot(p,area,net.minecraft.world.item.ItemStack.EMPTY,area.contains(mx,my));
            if(ghostDropActive())p.rect(area.x,area.y,18,18,0x5545dd75);
            p.rect(area.x+5,area.y+8,8,2,MINT);
            p.rect(area.x+8,area.y+5,2,8,MINT);
        }
        private boolean filterClick(int i,int button){
            if(i<0)return false;
            if(i<face.filters().size()){
                if(button==1)edit("unfilter",face.name(),face.filters().get(i));
            }else if(button==0){
                filterOpen=true;
                picker(0);
            }
            return true;
        }
        private void closeFilter(){
            filterOpen=false;
            filterSearch.close();
            picker(-1);
        }
        private void filterPicker(){
            var catalog=machineFilterCatalog();
            filterSearch.request(catalog,query,false);
            var search=field(10,24,w-20,tr("search_resource"),query);
            numberBoxes.put(new NumberKey(owner,-1,"manufacturing.filter_search",false),search);
            search.setHint(Component.literal(tr("search_resource")));
            search.setResponder(value->{query=value;gridOffset=0;filterSearch.request(catalog,value,false);});
            button(w-62,h-25,54,tr("back"),this::closeFilter);
        }
        private boolean current(Window v){return v==window && v!=null && (!showMachineSettings || filterOpen)
                && v==windows.get(App.MANUFACTURING) && data!=null && productionData()!=null && productionData().detail()==data
                && !contentLoading(App.MANUFACTURING) && (productionMachine==null || owner.equals(productionMachine));}
        private String filterTip(){return prod(remote()?"remote_filter_lane":"filter_lane");}
        private int pane;
        private boolean remote(){return pane!=0;}
        private void resetSelection(){
            selecting=-1;laneOffset=0;track=null;queueOpen=false;filterOpen=false;face=null;
            filterSearch.close();synthesisAmount=null;
        }
        private void picker(int lane){
            selecting=lane;query="";family="";gridOffset=0;track=null;productionPage();
        }
        private void edit(String op,String key,String value){machineEdit(data.machine(),op,key,value);}
        private void build(ProductionView.MachineDetail d){
            pane=left-windows.get(app).x;
            if(!d.machine().id().equals(owner)){resetSelection();owner=d.machine().id();}
            if(data==null || !d.machine().id().equals(data.machine().id()) || d.collectionPending()!=data.collectionPending()){
                collecting=false;laneOffset=0;track=null;
            }
            data=d;window=windows.get(app);hits.clear();slots.clear();
            if(d.collectionPending() || d.queue()==null)queueOpen=false;
            if(queueOpen){
                window.furnaceLayout=null;
                productionHeader(prod("queue",d.queue().total()),this::toggleQueue);
                if(d.queue().held()){
                    paragraph(51,prod("surplus"));
                    int bw=font.width(prod("resume_supply"))+20;
                    button((w-bw)/2,h-33,bw,prod("resume_supply"),()->edit("resume_supply","",""));
                }else if(d.queue().total()==0)paragraph(51,prod("empty_queue"));
                return;
            }
            if(d.collectionPending()){
                selecting=-1;
                window.furnaceLayout=new FurnaceLayout(w,h,h-100,(w-FurnaceLayout.GRID_WIDTH)/2,h-83,40);
                if(collecting){
                    productionHeader(prod("collect_items"),()->{collecting=false;track=null;productionPage();});
                }else{
                    productionHeader(prod("collection_paused"),null);
                    paragraph(47,prod("collection_explain"));
                    int bw=font.width(prod("collect_items"))+28;
                    button(ActionTone.REMOVE,(w-bw)/2,h-132,bw,prod("collect_items"),()->{collecting=true;productionPage();});
                }
                return;
            }
            if(filterOpen){face=selectedSide(d);filterPicker();return;}
            if(selecting>=0){
                options.clear();options.addAll(choices());
                var search=field(10,24,w-20,prod("find_material"),query);
                numberBoxes.put(new NumberKey(owner,selecting,"manufacturing.recipe_search",false),search);
                search.setHint(Component.literal(prod("find_material")));
                search.setResponder(v->{query=v;gridOffset=0;});
                button(w-62,h-25,54,tr("back"),()->picker(-1));
                return;
            }
            if(remote()){buildRemote();return;}
            boolean materialSynth=synth() && !biologicalWindow();
            int inventoryX=8,inventoryY=h-83,settingsX=w-74,settingsWidth=66;
            if(materialSynth){
                int panelX=inventoryX+FurnaceLayout.GRID_WIDTH+8;
                int panelWidth=w-panelX-8;
                int buttonGap=6;
                int catalogueWidth=(panelWidth-buttonGap)/2;
                settingsX=panelX+catalogueWidth+buttonGap;
                settingsWidth=panelWidth-catalogueWidth-buttonGap;
                button(panelX,h-26,catalogueWidth,prod("catalogue_button"),()->tab(App.CATALOGUE));
                int panelHeight=48;
                int slotSize=FurnaceLayout.CELL;
                window.synthesisTransposerPanel=new Bounds(panelX,inventoryY,panelWidth,panelHeight);
                window.synthesisSlots.put(":calibration",new Bounds(panelX+(panelWidth-slotSize)/2,
                        inventoryY+(panelHeight-slotSize)/2,slotSize,slotSize));
            }
            if(fabricationMachine() && d.queue()!=null){
                int start=178;
                settingsWidth=(w-8-start-4)/2;
                settingsX=w-8-settingsWidth;
                var queueButton=button(start,h-26,settingsWidth,prod("queue",d.queue().total()),this::toggleQueue);
                buttonTips.put(queueButton,prod(d.queue().held()?"surplus":"queue_tip"));
            }
            window.furnaceLayout=new FurnaceLayout(w,h,h-100,inventoryX,inventoryY,40);
            int icons=AttachmentIcons.supported(d.machine().type()).size();
            productionHeading(8,26,w-8-icons*17-(icons>0?6:0),"connected_to",ProductionText.host(d.machine().status()).getString());
            if(physicalProduction(d.machine()))productionHeading(8,40,w-(isExtractor()?80:160),"processing_mode",prod("mode."+d.process()));
            button(settingsX,h-26,settingsWidth,tr("settings"),()->{
                showMachineSettings=true;productionDrafts.remove("cpu");productionPage();
            });
        }
        private void add(int x,int y,int w,int h,String text,Runnable action){
            hits.add(new Hit(new Bounds(x,y,w,h),List.of(Component.literal(text)),action,"",-1));
        }
        private Hit hit(double x,double y){
            for(int i=hits.size()-1;i>=0;i--)if(hits.get(i).area.contains(x,y))return hits.get(i);
            return null;
        }
        private void slot(int x,int y,String key,MachineInventory.Buffer b,String ghost,int color,String tip){
            slot(x,y,key,b,ghost,color,tip,0);
        }
        private void slot(int x,int y,String key,MachineInventory.Buffer b,String ghost,int color,String tip,int count){
            slots.add(new InventorySlot(new Bounds(x,y,18,18),key,b==null || remote()?-1:b.slot(),b==null?net.minecraft.world.item.ItemStack.EMPTY:b.stack(),tip,ghost,color,false,count));
        }
        private void paint(Paint p,Window win,int mx,int my){
            hits.clear();slots.clear();
            int x=win.x+pane,y=win.y,ww=win.width-pane,hh=win.height-win.footerInset;
            if(queueOpen){paintQueue(p,x,y,ww,hh);return;}
            if(data.collectionPending()){
                var layout=win.furnaceLayout;
                p.rect(x+8,y+layout.divider(),ww-16,1,DIV);
                centre(p,prod("inventory"),x+ww/2,y+layout.inventoryY()-11);
                if(collecting)collection(x,y,ww,layout.divider());
                return;
            }
            if(selecting>=0){grid(p,x,y,ww,hh,mx,my);return;}
            if(remote()){paintRemote(p,x,y,ww,mx,my);return;}
            var layout=win.furnaceLayout;
            int top=synth()?41:fabricationMachine()?38:55;
            int area=layout.divider()-top;
            p.rect(x+8,y+top,ww-16,1,DIV);
            p.rect(x+8,y+layout.divider(),ww-16,1,DIV);
            attachmentIcons(p,x,ww);
            if(synth())chambers(p,x,y+top,ww,area,mx,my);
            else lanes(p,x,y+top,ww,area);
            int iy=y+layout.inventoryY();
            centre(p,prod("inventory"),x+layout.inventoryX()+81,iy-11);
            if(!synth() || biologicalWindow()){
                int left=x+178,end=x+ww-8;
                centre(p,prod("supply"),(left+end)/2,iy-11);
                surface(p,"inset",left,iy,end-left,54,DesktopPalette.CONTROL);
                var reagent=reagentInventorySlot(win);
                if(reagent!=null){
                    surface(p,"inset",left,iy+56,76,22,DesktopPalette.CONTROL);
                    p.text(fit(prod("reagent"),48),left+6,iy+63,MINT);
                    p.text(fit(prod("reagent"),48),left+6,iy+63,reagent.index<0?DesktopPalette.MUTED:MINT);
                    paintAttachmentSlot(p,reagent,reagent.bounds.contains(mx,my),ManufacturingSlotColors.REAGENT);
                }
            }
        }
        private void collection(int x,int y,int ww,int divider){
            int count=remaining.size(),rows=(count+8)/9;
            int shown=Math.min(rows,Math.max(1,(divider-48)/18));
            int top=y+44+(divider-44-shown*18)/2;
            int left=x+(ww-FurnaceLayout.GRID_WIDTH)/2;
            track(top,shown*18,shown,rows-shown);
            for(int i=0;i<shown*9 && i+laneOffset*9<count;i++){
                var buffer=remaining.get(i+laneOffset*9);
                slot(left+i%9*18,top+i/9*18,MachineInventory.COLLECTION_SLOT+buffer.slot(),buffer,
                        "",ManufacturingSlotColors.OUTPUT,prod("collect_items"));
            }
        }
        private void centre(Paint p,String text,int cx,int y){p.text(text,cx-font.width(text)/2,y,MINT);}
        private void toggleQueue(){
            queueOpen=!queueOpen;
            queueOffset=queueRequested=queueInset=queueOverflow=0;
            track=null;
            if(data.queue().start()!=0)production("jobs","page","","",owner,0);
            productionPage();
        }
        private void paintQueue(Paint p,int x,int y,int ww,int hh){
            var queue=data.queue();
            if(queue.total()==0){track=null;return;}
            int top=y+47,bottom=y+hh-8;
            int left=x+8,right=x+ww-19;
            int contentWidth=Math.max(1,right-left-12);
            int ingredientGap=10;
            int ingredientWidth=Math.max(1,(contentWidth-5-ingredientGap)/2);
            int ingredientStride=ingredientWidth+ingredientGap;
            int pitch=font.lineHeight+3;
            int cursor=top,shown=0;
            track(top,Math.max(1,bottom-top),Math.max(1,(bottom-top)/70),queue.total()-1);
            queueOverflow=0;
            p.clip(left,top,right-left,Math.max(1,bottom-top));
            for(int row=queueOffset-queue.start();row>=0 && row<queue.rows().size();row++){
                var job=queue.rows().get(row);
                String item=materialName(job.output());
                String counts=number(job.completed())+" / "+number(job.total());
                String lane=job.lane()<0?"":prod("order_lane",job.lane()+1);
                boolean sameOutput=job.output().equals(job.target());
                String order=sameOutput?Component.translatable("mainframe.visor.order_number",job.order()).getString()
                        :prod("order_name",job.order(),materialName(job.target()));
                String status=tr("orders.status."+job.status());
                var state=font.split(Component.literal(status),contentWidth);
                boolean sideStatus=font.width(status)<=contentWidth/2;
                int statusWidth=sideStatus?font.width(status):0;
                var title=font.split(Component.literal(item),Math.max(1,contentWidth-28-Math.max(font.width(counts),statusWidth)));
                String metadata=lane.isEmpty()?order:lane+" · "+order;
                var context=font.split(Component.literal(metadata),contentWidth);
                var ingredients=new ArrayList<List<net.minecraft.util.FormattedCharSequence>>();
                for(var need:job.needs()){
                    String text=materialName(need.item())+" ×"+number(need.required());
                    ingredients.add(font.split(Component.literal(text),ingredientWidth));
                }
                int ingredientLines=0;
                for(int i=0;i<ingredients.size();i+=2){
                    int rightLines=i+1<ingredients.size()?ingredients.get(i+1).size():0;
                    ingredientLines+=Math.max(ingredients.get(i).size(),rightLines);
                }
                int heading=Math.max(2*pitch,title.size()*pitch);
                int cardHeight=12+heading+(context.size()+(sideStatus?0:state.size())+ingredientLines)*pitch
                        +(ingredients.isEmpty()?0:pitch+5);
                if(shown>0 && cursor+cardHeight>bottom)break;
                if(shown==0){
                    queueOverflow=Math.max(0,cardHeight-(bottom-top));
                    queueInset=Math.min(queueInset,queueOverflow);
                    cursor-=queueInset;
                }
                p.rect(left,cursor,right-left,cardHeight,INSET);
                var icon=DesktopResource.lookup("item",job.output());
                if(icon!=null)p.resource(icon,left+6,cursor+5);
                int textY=cursor+6;
                for(var line:title){
                    p.nodeText(line,left+26,textY,DesktopPalette.TEXT);
                    textY+=pitch;
                }
                p.text(counts,right-6-font.width(counts),cursor+6,MINT);
                int colour=job.status().equals("processing")?MINT:AMBER;
                if(sideStatus)p.text(status,right-6-statusWidth,cursor+6+pitch,colour);
                textY=cursor+6+heading;
                for(var line:context){
                    p.nodeText(line,left+6,textY,MUTED);
                    textY+=pitch;
                }
                if(!sideStatus)for(var line:state){
                    p.nodeText(line,left+6,textY,colour);
                    textY+=pitch;
                }
                if(!ingredients.isEmpty()){
                    p.rect(left+6,textY,right-left-12,1,DIV);
                    textY+=5;
                    p.text(prod("ingredients"),left+6,textY,MINT);
                    textY+=pitch;
                    for(int i=0;i<ingredients.size();i+=2){
                        int nextY=textY;
                        for(int col=0;col<2 && i+col<ingredients.size();col++){
                            int lineY=textY;
                            for(var line:ingredients.get(i+col)){
                                p.nodeText(line,left+11+col*ingredientStride,lineY,DesktopPalette.TEXT);
                                lineY+=pitch;
                            }
                            nextY=Math.max(nextY,lineY);
                        }
                        textY=nextY;
                    }
                }
                int hitTop=Math.max(top,cursor);
                hits.add(new Hit(new Bounds(left,hitTop,right-left,Math.min(bottom,cursor+cardHeight)-hitTop),
                        List.of(Component.literal(item+"  "+counts),Component.literal(order),Component.literal(status)),null,job.output(),-1));
                cursor+=cardHeight+4;
                shown++;
                if(cursor>=bottom)break;
            }
            p.unclip();
            if(queueOffset==0 && shown==queue.total() && queueOverflow==0)track=null;
        }
        private void scroll(int offset){
            if(queueOpen){
                if(queueOffset!=offset)queueInset=0;
                queueOffset=offset;
                if((offset<queueRequested || offset>=queueRequested+7) && offset!=queueRequested){
                    queueRequested=Math.max(0,offset-2);
                    production("jobs","page","","",owner,queueRequested);
                }
            }else if(selecting>=0)gridOffset=offset;
            else if(laneOffset!=offset){
                laneOffset=offset;
                if(remote())rebuildWidgets();
            }
        }
        private void track(int y,int height,int rows,int max){
            int offset=Math.clamp(queueOpen?queueOffset:selecting>=0?gridOffset:laneOffset,0,max);
            scroll(offset);
            track=max==0?null:new Track(window.x+window.width-15,y,height,rows,max,offset,false);
        }
        private void attachmentIcons(Paint p,int x,int ww){
            var attachments=AttachmentIcons.supported(data.machine().type());
            int pos=x+ww-8-attachments.size()*17;
            for(var module:attachments){
                String id="mainframe:"+module.id;
                boolean installed=attachmentInstalled(data,module);
                paintModule(p,DesktopResource.lookup("item",id),pos,window.y+21,installed);
                var name=Component.literal(materialName(id));
                List<Component> tip=installed?List.of(name):List.of(name,
                        Component.literal(prod("synthesis.module_absent")).withStyle(net.minecraft.ChatFormatting.GRAY));
                hits.add(new Hit(new Bounds(pos,window.y+21,16,16),tip,null,id,-1));
                pos+=17;
            }
        }
        private void multipliers(Paint p,int right,boolean ore){
            int y=window.y+40;
            String label=fit(prod(ore?"ore_blocks":"raw_materials"),26);
            p.text(label,right-42-font.width(label),y,DesktopPalette.TEXT);
            var attachments=AttachmentIcons.supported(data.machine().type());
            for(int step=0;step<2;step++){
                String mode=step==0?"precision":"assisted";
                String value=(ore?3+step*2:2+step)+"x";
                int sx=right-(1-step)*21-font.width(value);
                p.text(value,sx,y,data.process().equals(mode)?MINT:MUTED);
                var lines=new ArrayList<Component>();
                for(var part:attachments){
                    if(step==0 && (part==AttachmentTopology.Kind.REAGENT || part==AttachmentTopology.Kind.CONNECTOR))continue;
                    lines.add(requirement(materialName("mainframe:"+part.id),attachmentInstalled(data,part)));
                }
                hits.add(new Hit(new Bounds(sx-3,y-2,font.width(value)+6,12),lines,null,"",-1));
            }
        }
        // Widget positions are relative to the details pane. Slot and hover bounds are absolute.
        private record Remote(int top,int divider,int span,boolean fabrication){
            int rowHeight(){return Math.min(32,(divider-top-DesktopTable.HEADER)/4);}
            int rowTop(int i){return top+DesktopTable.HEADER+i*rowHeight();}
            int laneY(int i){return rowTop(i)+(rowHeight()-18)/2;}
            int gap(){return span>=510?12:span>=396?4:2;}
            int rateWidth(){return span>=510?58:span>=396?33:span>=270?29:0;}
            int batchWidth(){return span>=510?96:span>=396?62:span>=290?52:44;}
            int priorityWidth(){return span>=510?76:span>=290?53:44;}
            int inset(){return span>=396?8:4;}
            int rateX(){return span-inset()-rateWidth();}
            int batchX(){return rateX()-gap()-batchWidth();}
            int priorityX(){return batchX()-gap()-priorityWidth();}
            int inputsWidth(){return fabrication?56:18;}
            // Keep slots at their native size even when the desktop is narrower than the window minimum.
            int laneWidth(){return Math.min(242,priorityX()-inset()-2);}
            int laneLeft(){return (priorityX()+inset()-2-laneWidth())/2;}
            int lockWidth(){return laneWidth()>=220?(fabrication?44:32):laneWidth()>=206?40:20;}
            int inputWidth(){return fabrication?58:laneWidth()>=220?42:32;}
            int outputWidth(){return laneWidth()>=220?40:laneWidth()>=206?36:20;}
            int refeedWidth(){return laneWidth()>=220?44:laneWidth()>=206?40:20;}
            int laneX(){return laneLeft()+lockWidth()/2-10;}
            int inputX(){return laneLeft()+lockWidth()+(inputWidth()-inputsWidth())/2;}
            int progressX(){return laneLeft()+lockWidth()+inputWidth();}
            int progressWidth(){return laneWidth()-lockWidth()-inputWidth()-outputWidth()-refeedWidth();}
            int outputX(){return progressX()+progressWidth()+outputWidth()/2-9;}
            int refeedX(){return progressX()+progressWidth()+outputWidth()+refeedWidth()/2-9;}
            int barGap(){return Math.min(6,(outputX()-inputX()-inputsWidth()-8)/2);}
            int barX(){return fabrication?inputX()+inputsWidth()+barGap():progressX();}
            int barWidth(){return fabrication?outputX()-barX()-barGap():progressWidth();}
        }
        private Remote remoteLayout;
        private ProductionView.Job lane(int index){
            for(var job:data.jobs())if(job.lane()==index)return job;
            return null;
        }
        private int laneCount(){return Math.max(4,data.jobs().stream().mapToInt(j->j.lane()+1).max().orElse(0));}
        private MachineInventory.Row buffer(String key){
            return machineSlots!=null && owner.equals(machineSlots.machine())?machineBuffers.get(key):null;
        }
        private void enabled(int x,int y,String id,boolean on){
            check(x,y,10,"",on,()->edit("enabled",id,Boolean.toString(!on)));
            buttonTips.put((Button)building.getLast(),prod("table_hint.enabled"));
        }
        private void buildRemote(){
            var machine=data.machine();
            int icons=AttachmentIcons.supported(machine.type()).size();
            int end=w-8-icons*17-(icons>0?6:0);
            String status="";
            if(synth()){
                var sim=data.synthesis();
                if(!sim.status().equals("ready"))status=prod("synthesis."+sim.status());
                else if(moduleInstalled(sim,"field_modulator") && !sim.fieldPowered())status=prod("synthesis.field_power");
            }
            int statusWidth=Math.min((end-12)/2,font.width(status));
            window.labels.add(new Label(8,26,fit(machine.name(),end-statusWidth-16),MINT,machine.name()));
            if(!status.isEmpty())window.labels.add(new Label(end-statusWidth,26,fit(status,statusWidth),DesktopPalette.MUTED,status));
            int top=physicalProduction(machine)?55:39;
            if(physicalProduction(machine))productionHeading(8,40,w-(isExtractor()?80:160),"processing_mode",prod("mode."+data.process()));
            remoteLayout=new Remote(top,h-33,w,fabricationMachine());
            if(synth()){
                buildChamberControls();
                if(!biologicalWindow()){
                    catalogueButton(8+catalogueButtonWidth(),h-25);
                    if(moduleInstalled(data.synthesis(),"dimensional_transposer"))
                        window.synthesisSlots.put(":calibration",new Bounds(pane+w/2-9,h-26,18,18));
                }
            }else{
                laneOffset=0;
                track=null;
                var layout=remoteLayout;
                for(int i=0;i<4;i++){
                    var job=lane(i);
                    var pending=data.pendingLanes().getOrDefault(i,ProductionView.LaneSettings.DEFAULT);
                    String key=job==null?ProductionView.LaneSettings.PREFIX+i:job.id();
                    int y=layout.laneY(i)+1;
                    String rate=processRate(job==null?0:job.rate()*60)+"/m";
                    if(layout.rateWidth()>0)laneLabel(layout.rateX(),layout.rateWidth(),y+4,rate,DesktopPalette.MUTED);
                    var priority=dropdown(layout.priorityX(),y,layout.priorityWidth(),"production.priority."+key,
                            List.of(0,1,2),job==null?pending.priority():job.priority(),"",
                            StationScreenBase::priorityText,choice->edit("priority",key,choice.toString()));
                    buttonTips.put(priority,prod("table_hint.priority"));
                    if(job!=null && job.ordered()){
                        laneLabel(layout.batchX(),layout.batchWidth(),y+4,number(job.completed())+"/"+number(job.batch()),MINT);
                    }else inlineBatch(layout.batchX(),y,layout.batchWidth(),machine,key,
                            job==null?pending.batch():job.batch(),job==null?0:job.completed());
                }
            }
            button(w-74,h-25,66,tr("settings"),()->{
                showMachineSettings=true;productionDrafts.remove("cpu");productionPage();
            });
        }
        private void laneLabel(int x,int width,int y,String text,int color){
            String shown=fit(text,width);
            window.labels.add(new Label(x+(width-font.width(shown))/2,y,shown,color,text));
        }
        private void columnHeading(Paint p,String text,int cx,int y){
            p.text(text,cx-font.width(text)/2,y,DesktopPalette.TEXT);
        }
        private void paintRemote(Paint p,int x,int y,int ww,int mx,int my){
            var layout=remoteLayout;
            int div=y+layout.divider(),top=y+layout.top();
            p.rect(x+8,div,ww-16,1,DIV);
            attachmentIcons(p,x,ww);
            if(synth()){
                p.rect(x+8,top,ww-16,1,DIV);
                chambers(p,x,top,ww,div-top,mx,my);
            }else{
                int inset=layout.inset();
                int width=ww-2*inset;
                DesktopTable.paintHeader(p,x+inset,top,width,positions.chrome.accent);
                for(int i=0;i<4;i++)
                    DesktopTable.paintRow(p,x+inset,y+layout.rowTop(i),width,layout.rowHeight(),true,false,positions.chrome.accent);
                int line=top+4;
                if(layout.laneWidth()>=206){
                    columnHeading(p,prod(layout.fabrication()?"control":"lock"),x+layout.laneX()+10,line);
                    columnHeading(p,prod("input"),x+layout.inputX()+layout.inputsWidth()/2,line);
                    String progress=tr("library.progress");
                    int extra=Math.max(0,font.width(progress)+4-layout.progressWidth());
                    if(extra<=(layout.inputWidth()-font.width(prod("input"))-4)/2)
                        columnHeading(p,progress,x+layout.progressX()+(layout.progressWidth()-extra)/2,line);
                    columnHeading(p,prod("output"),x+layout.outputX()+9,line);
                    columnHeading(p,prod("refeed"),x+layout.refeedX()+9,line);
                }
                columnHeading(p,prod("priority"),x+layout.priorityX()+layout.priorityWidth()/2,line);
                columnHeading(p,tr("library.batch"),x+layout.batchX()+layout.batchWidth()/2,line);
                if(layout.rateWidth()>0)columnHeading(p,tr("library.production_rate"),x+layout.rateX()+layout.rateWidth()/2,line);
                lanes(p,x,top,ww,div-top);
            }
        }
        private List<ProductionView.SynthesisRow> chamberRows(){
            var visible=new ArrayList<ProductionView.SynthesisRow>(java.util.Collections.nCopies(4,null));
            for(var row:data.synthesis().rows())if(row.configured() && row.chamber()>0 && row.chamber()<=4)visible.set(row.chamber()-1,row);
            for(var row:data.synthesis().rows())if(row.configured() && row.chamber()==0){
                int vacant=visible.indexOf(null);
                if(vacant<0)visible.add(row);else visible.set(vacant,row);
            }
            return visible;
        }
        private int chamberStep(){
            return Math.min(93,(remoteLayout.divider()-remoteLayout.top()-10)/2);
        }
        private int chamberStart(){
            return (remoteLayout.divider()+remoteLayout.top())/2-chamberStep()+2;
        }
        private void buildChamberControls(){
            var rows=chamberRows();
            laneOffset=Math.clamp(laneOffset,0,Math.max(0,(rows.size()+1)/2-2));
            for(int i=0;i<4 && i+laneOffset*2<rows.size();i++){
                var row=rows.get(i+laneOffset*2);
                if(row==null || row.locked() || !row.active())continue;
                int x=w/2-106+i%2*108,y=chamberStart()+(1+i/2)*chamberStep()-21;
                enabled(x,y,row.id(),row.enabled());
                var priority=dropdown(x+14,y,27,"synthesis.priority."+row.id(),List.of(1,2,3,4,5,6,7,8,9),row.priority(),"",
                        Object::toString,choice->edit("priority",row.id(),choice.toString()));
                buttonTips.put(priority,prod("table_hint.priority"));
                synthesisAmount(x+44,y,60,data.machine(),row);
            }
        }
        private void lanes(Paint p,int x,int top,int ww,int area){
            boolean fab=fabricationMachine();
            if(!fab){
                if(!isExtractor())multipliers(p,x+ww-88,false);
                multipliers(p,x+ww-8,true);
            }
            if(!remote())track(top+4,area-8,4,laneCount()-4);
            for(int i=0;i<4;i++){
                int index=i+laneOffset;
                var job=lane(index);
                int y=remote()?window.y+remoteLayout.laneY(i):top+area*(2*i+1)/8-9;
                int l=remote()?x+remoteLayout.laneX():x+ww/2-(fab?101:82);
                int input=remote()?x+remoteLayout.inputX():l+22;
                int bar=remote()?x+remoteLayout.barX():input+(fab?64:26);
                int barWidth=remote()?remoteLayout.barWidth():70;
                int out=remote()?x+remoteLayout.outputX():bar+78;
                var buffers=job==null?null:buffer(job.id());
                boolean ordered=job!=null && job.ordered();
                String quantity=ordered?prod("order_progress",number(job.completed()),number(job.batch()),number(Math.max(0,job.batch()-job.completed()))):"";
                if(ordered){
                    for(int n=0;n<3;n++){
                        p.rect(l+3,y+4+n*4,2,2,MINT);
                        p.rect(l+7,y+4+n*4,8,2,MINT);
                    }
                    String order=quantity;
                    if(data.queue()!=null)for(var entry:data.queue().rows())if(entry.lane()==index){
                        order=materialName(entry.target())+"  #"+entry.order()+"\n"+quantity;
                        break;
                    }
                    indicator(l,y,20,18,"order",MINT,order,remote()?null:this::toggleQueue);
                }else{
                    boolean locked=job!=null?job.pinned():data.pendingLanes().getOrDefault(index,ProductionView.LaneSettings.DEFAULT).locked();
                    int color=locked?MINT:MUTED;
                    p.rect(l+5,y+8,9,7,color);p.rect(l+9,y+10,1,3,INSET);
                    p.rect(l+(locked?6:10),y+4,7,2,color);p.rect(l+(locked?6:10),y+5,2,4,color);p.rect(l+(locked?11:15),y+5,2,locked?4:2,color);
                    if(job!=null)add(l,y,20,18,prod(locked?"unpin_recipe":"pin_recipe"),()->edit("pin",job.id(),Boolean.toString(!locked)));
                    else if(index<4){
                        var tip=Component.translatableWithFallback(locked?"mainframe.station.production.unlock_empty_row":"mainframe.station.production.lock_empty_row",
                                locked?"Unlock empty row":"Lock empty row for manual use").getString();
                        add(l,y,20,18,tip,()->edit("pin",ProductionView.LaneSettings.PREFIX+index,Boolean.toString(!locked)));
                    }
                }
                if(!remote() && job!=null && !ordered)indicators(p,l,y,out+45,job);
                long remaining=ordered?Math.max(0,job.batch()-job.completed()):0;
                long crafts=ordered?Math.ceilDiv(remaining,Math.max(1,job.batchOutput())):0;
                for(int n=0;n<(fab?3:1);n++){
                    var b=buffers==null?null:n==0?buffers.input():buffers.extraInputs().size()>=n?buffers.extraInputs().get(n-1):null;
                    var ingredient=job!=null && job.ingredients().size()>n?job.ingredients().get(n):null;
                    if(ingredient!=null && ingredient.item().isEmpty())ingredient=null;
                    String ghost=ingredient!=null?ingredient.item():job!=null && !fab?job.input():"";
                    if(job==null && index<4 && !remote())b=new MachineInventory.Buffer(index*3+n,net.minecraft.world.item.ItemStack.EMPTY);
                    int needed=ingredient==null?0:(int)Math.min(Integer.MAX_VALUE,ingredient.count()*(ordered?crafts:1));
                    slot(input+19*n,y,job==null?MachineInventory.EMPTY_LANE:job.id(),b,ghost,ManufacturingSlotColors.INPUT,
                            ingredient==null?prod("input_slot"):prod("fabrication_ingredient",needed,materialName(ghost)),ordered?needed:0);
                }
                var meter=job==null?null:productionProgress.get(jobProgressKey(data.machine(),job.id()));
                double progress=meter==null?0:meter.fraction(System.nanoTime());
                boolean paused=job!=null && switch(job.status()){
                    case "Paused","Recipe paused","Manual hold","Automation paused" -> true;
                    default -> false;
                };
                int colorFill=meter!=null && meter.stalled()?AMBER:MINT;
                int trackColour=job==null?0xff37494e:0xff495e61;
                if(paused){
                    colorFill=0x33000000 | (colorFill & 0xffffff);
                    trackColour=0x33495e61;
                }
                int filledSegments=(int)(progress*12);
                boolean showYield=!fab && job!=null && job.status().equals("Working") && job.batchInput()>0;
                if(showYield){
                    float multiplier=job.mode().equals("standard")?1f:(float)job.batchOutput()/job.batchInput();
                    String label=(multiplier==(int)multiplier?Integer.toString((int)multiplier):Float.toString(multiplier))+"x";
                    float scale=.65f;
                    p.transform(bar+Math.round((barWidth-font.width(label)*scale)/2),y+1,scale,scale);
                    p.text(label,0,0,MINT);
                    p.endCanvas();
                }
                p.transform(bar,y+(fab?5:9),barWidth/(70f*16),1);
                for(int n=0;n<12;n++){
                    p.rect(96*n,0,64,8,n<filledSegments?colorFill:trackColour);
                }
                p.endCanvas();
                if(job!=null)add(bar,y,barWidth+1,18,materialName(job.item())+"\n"+ProductionText.state(job.status())+"\n"+Math.round(progress*100)+"%   "+processRate(job.rate()*60)+"/min"+(ordered?"\n"+quantity:""),null);
                if(paused){
                    int centre=bar+barWidth/2;
                    p.rect(centre-5,y+2,3,14,AMBER);
                    p.rect(centre+2,y+2,3,14,AMBER);
                    if(!job.enabled())indicator(centre-5,y+2,10,14,"paused",AMBER,"",null);
                }
                boolean chooseRecipe=job==null || job.id().startsWith(":manual/") && !job.pinned() && job.outputCount()==0
                        && (buffers==null || buffers.output().stack().isEmpty());
                String outputTip=chooseRecipe?filterTip():job.item().isBlank()?"":materialName(job.item());
                slot(out,y,chooseRecipe?"":job.id(),chooseRecipe || buffers==null?null:buffers.output(),job==null?"":job.item(),
                        ManufacturingSlotColors.OUTPUT,outputTip,(int)Math.min(Integer.MAX_VALUE,remaining));
                if(chooseRecipe && index<4)hits.add(new Hit(new Bounds(out,y,18,18),List.of(Component.literal(filterTip())),()->picker(index),"",index));
                int a=remote()?x+remoteLayout.refeedX():out+23,c=job!=null && job.reuse()?MINT:MUTED;
                p.rect(a+3,y+5,9,2,c);p.rect(a+11,y+6,2,2,c);p.rect(a+13,y+8,2,4,c);p.rect(a+11,y+12,2,2,c);p.rect(a+7,y+14,5,2,c);
                for(int j=0;j<4;j++){p.rect(a+2+j,y+5-j,2,2,c);p.rect(a+2+j,y+5+j,2,2,c);}
                if(job!=null)add(a,y,18,18,prod(job.reuse()?"stop_reuse":"reuse"),()->edit("reuse",job.id(),Boolean.toString(!job.reuse())));
                if(job!=null && ordered && !remote() && job.stockCredit() && hasExistingStock(job.item())){
                    int icon=a+20;
                    inventoryCreditIcon(p,icon,y);
                    add(icon,y,18,18,Component.translatableWithFallback("mainframe.production.credit_stock",
                            "Count items from your inventory toward this step.").getString(),()->edit("credit_stock",job.id(),""));
                }
            }
        }
        private void inventoryCreditIcon(Paint p,int x,int y){
            // Stacked items and a bent arrow into the slot.
            p.rect(x+3,y+2,5,5,MUTED);
            p.rect(x+1,y+4,6,6,INSET);
            p.rect(x+1,y+5,5,5,MINT);
            p.rect(x+9,y+3,5,2,MINT);
            p.rect(x+12,y+5,2,6,MINT);
            for(int i=1;i<=3;i++){
                p.rect(x+12-i,y+9-i,2,2,MINT);
                p.rect(x+12+i,y+9-i,2,2,MINT);
            }
            p.rect(x+1,y+12,2,4,MUTED);
            p.rect(x+15,y+12,2,4,MUTED);
            p.rect(x+3,y+14,12,2,MUTED);
        }
        private boolean hasExistingStock(String item){
            if(minecraft.player==null)return false;
            var expected=ProductionCatalogue.stack(item,1);
            if(expected.isEmpty())return false;
            var inventory=minecraft.player.getInventory();
            for(int i=0;i<36;i++)
                if(net.minecraft.world.item.ItemStack.isSameItemSameComponents(inventory.getItem(i),expected))return true;
            return false;
        }
        private void indicator(int x,int y,int width,int height,String key,int colour,String extra,Runnable action){
            var tip=new ArrayList<Component>();
            tip.add(Component.literal(prod("indicator."+key)).withColor(colour&0xffffff));
            if(!key.equals("batch") && !key.equals("complete"))tip.add(Component.literal(prod("indicator."+key+"_info")));
            if(!extra.isEmpty())tip.add(Component.literal(extra));
            if(!key.equals("paused"))tip.add(Component.literal(prod("indicator."+(key.equals("order")?"orders":"manage"))).withColor(0x77aaa6));
            hits.add(new Hit(new Bounds(x,y,width,height),tip,action,"",-1));
        }
        private void indicators(Paint p,int lock,int y,int right,ProductionView.Job job){
            int x=lock-12;
            if(job.priority()!=1){
                boolean high=job.priority()>1;
                int color=high?MINT:0xff81aace;
                for(int i=0;i<=4;i++){
                    int line=y+6+(high?4-i:i);
                    p.rect(x+1+i,line,1,2,color);p.rect(x+9-i,line,1,2,color);
                }
                indicator(x,y+2,11,14,high?"high":"low",color,"",null);
            }
            if(job.batch()>0){
                boolean done=job.completed()>=job.batch();
                int color=done?MINT:0xffc6d5d4;
                String count=job.completed()+"/"+job.batch();
                int width=count.length()*4-1;
                // Keep even two 19-digit values inside the margin. The tooltip always gives exact counts.
                int available=window.x+window.width-right-7;
                if(width>available){
                    count=shortCount(job.completed())+"/"+shortCount(job.batch());
                    width=count.length()*4-1;
                }
                for(int n=0;n<count.length();n++){
                    char ch=count.charAt(n);
                    int bits=DIGITS["0123456789/kMGTPE".indexOf(ch)];
                    for(int i=0;i<15;i++)if((bits&(1<<(14-i)))!=0)p.rect(right+n*4+i%3,y+6+i/3,1,1,color);
                }
                indicator(right-2,y+2,width+4,14,done?"complete":"batch",color,
                        prod(done?"indicator.finished":"indicator.remaining",number(job.completed()),number(job.batch())),null);
            }
        }
        private static String shortCount(long value){
            if(value<1000000)return Long.toString(value);
            int unit=0;
            while(value>=1000){unit++;value/=1000;}
            return value+""+" kMGTPE".charAt(unit);
        }
        private static final int[] DIGITS={
            0b111_101_101_101_111,0b010_110_010_010_111,0b111_001_111_100_111,0b111_001_111_001_111,
            0b101_101_111_001_001,0b111_100_111_001_111,0b111_100_111_101_111,0b111_001_010_010_010,
            0b111_101_111_101_111,0b111_101_111_001_111,0b001_001_010_100_100,0b100_101_110_101_101,
            0b101_111_111_101_101,0b111_100_101_101_111,0b111_010_010_010_010,0b111_101_111_100_100,
            0b111_100_110_100_111};
        private Component requirement(String msg,boolean met){return Component.literal(msg).withStyle(met?net.minecraft.ChatFormatting.GREEN:net.minecraft.ChatFormatting.RED);}
        private Option material(ProductionView.SynthesisRow r){
            var lines=new ArrayList<Component>();
            lines.add(Component.literal(materialName(r.id())));
            var route=materialRoute(r.route());
            String group="";
            boolean ready=r.active() && !r.locked();
            if(route!=null && !r.redeeming()){
                group=route.family();
                boolean stock=r.familyCount()>=route.signatures();
                lines.add(requirement(MaterialRouteText.familyCost(route.signatures(),MaterialRouteText.family(group)).getString(),stock));
                ready&=stock;
                for(String id:AttachmentIcons.required(data.machine().type(),route.setup().attachments())){
                    boolean met=moduleInstalled(data.synthesis(),id);
                    lines.add(requirement(materialName("mainframe:"+id),met));
                    if(id.equals("field_modulator") && met && !data.synthesis().fieldPowered()){
                        lines.add(requirement(prod("synthesis.field_power"),false));ready=false;
                    }
                }
                String cal=route.setup().calibration();
                if(!cal.equals("none")){
                    String needed=MaterialRouteText.calibrationItem(cal);
                    var row=buffer(":calibration");
                    boolean met=row!=null && row.input().stack().is(DesktopResource.lookup("item",needed).stack().getItem());
                    lines.add(requirement(materialName(needed),met));ready&=met;
                }
            }else if(biologicalWindow()){
                for(var entry:net.sprocketgames.mainframe.manufacturing.MaterialRouteSync.view().biology()){
                    var recipe=entry.recipe();var product=recipe.product();
                    if(!entry.known() || !product.item().equals(r.id()))continue;
                    group=product.family().id();
                    boolean stock=r.familyCount()>=product.cost();
                    lines.add(requirement(MaterialRouteText.familyCost(product.cost(),MaterialRouteText.family(group)).getString(),stock));
                    ready&=stock;
                    for(String id:AttachmentIcons.required(data.machine().type(),net.sprocketgames.mainframe.hardware.BiologicalCatalogue.route(recipe).simulation().attachments())){
                        boolean met=moduleInstalled(data.synthesis(),id);
                        lines.add(requirement(materialName("mainframe:"+id),met));
                        ready&=met;
                    }
                    if(recipe.inputCount()>0){
                        int count=0;
                        var ingredient=DesktopResource.lookup("item",recipe.input());
                        for(int i=0;i<16 && ingredient!=null;i++){
                            var row=buffer(MachineInventory.SUPPLY_SLOT+i);
                            if(row!=null && row.input().stack().is(ingredient.stack().getItem()))count+=row.input().stack().getCount();
                        }
                        lines.add(requirement(recipe.inputCount()+" "+materialName(recipe.input()),count>=recipe.inputCount()));
                        ready&=count>=recipe.inputCount();
                    }
                    break;
                }
            }
            if(r.status().startsWith("Requires ")){ready=false;lines.add(requirement(synthesisStatusLabel(r.status()),false));}
            return new Option(r.id(),r.id(),group,lines,ready);
        }
        private void chambers(Paint p,int x,int top,int ww,int area,int mx,int my){
            var visible=chamberRows();
            track(top+4,area-8,2,Math.max(0,(visible.size()+1)/2-2));
            int step=remote()?chamberStep():Math.min(74,(area-12)/4*2),left=x+ww/2-106;
            int y0=remote()?window.y+chamberStart():top+area/2-step+2;
            surface(p,"inset",left-4,y0-4,220,2*step+4,BORDER);
            int activeColor=biologicalWindow()?0xffb7ee98:0xffadfffa;
            for(int i=0;i<4;i++){
                int n=laneOffset*2+i,l=left+i%2*108,y=y0+i/2*step,h=step-(remote()?23:4);
                var row=n<visible.size()?visible.get(n):null;
                var bounds=new Bounds(l,y,104,h);
                boolean hot=bounds.contains(mx,my);
                surface(p,"raised",l,y,104,h,0xff34474a);
                surface(p,"inset",l+3,y+3,98,h-6,hot?0xff233d40:INSET);
                int cx=l+52,cy=y+h/2;
                // Mirror pixel spans about the seam between the two central pixels.
                for(int sign:new int[]{-1,1}){
                    int side=sign<0?cx-33:cx+32;
                    for(int j=2;j<=10;j+=4){
                        p.rect(cx+sign*40-2,cy-j-1,4,1,DIV);
                        p.rect(cx+sign*40-2,cy+j,4,1,DIV);
                    }
                    int u=side-(sign>0?6:0);
                    p.rect(u,y+10,7,1,DIV);
                    p.rect(u,y+h-11,7,1,DIV);
                    p.rect(side,y+10,1,5,DIV);
                    p.rect(side,y+h-15,1,5,DIV);
                }
                if(row==null){
                    if(n>=4)continue;
                    p.rect(cx-7,cy-1,14,2,hot?MINT:MUTED);p.rect(cx-1,cy-7,2,14,hot?MINT:MUTED);
                    hits.add(new Hit(bounds,List.of(Component.literal(prod("select_material"))),()->picker(n),"",n));
                    continue;
                }
                var option=material(row);
                int size=Math.max(12,Math.min(48,h-12)),sx=cx-size/2,sy=cy-size/2;
                var meter=productionProgress.get(jobProgressKey(data.machine(),row.id()));
                double progress=meter==null?0:meter.fraction(System.nanoTime());
                double scan=size*(1-progress);
                paintMaterial(p,row.id(),sx,sy,size,sy+(int)Math.round(scan));
                if(progress>0 && progress<1){
                    int accent=meter.stalled()?AMBER:activeColor;
                    // Move in physical pixels even at higher GUI scales. Keep the colour boundary under the glow.
                    int line=(int)Math.round(scan*16);
                    p.transform(l,sy,1,1f/16);
                    p.rect(23,line-16,58,64,accent&0xffffff|0x44000000);
                    p.rect(23,line,58,16,accent);
                    for(int j=0;j<2;j++)p.rect(22+j*58,line-16,2,48,accent);
                    p.endCanvas();
                }
                if(!option.ready() && progress==0){
                    int badge=l+86;
                    p.rect(badge,y+6,12,12,BORDER);
                    p.rect(badge+1,y+7,10,10,AMBER);
                    p.rect(badge+5,y+8,2,5,INSET);
                    p.rect(badge+5,y+14,2,2,INSET);
                }
                var lines=new ArrayList<>(option.tip());
                lines.add(Component.literal(synthesisStatusLabel(row.status())));
                lines.add(Component.literal(Math.round(progress*100)+"%   "+processRate(row.rate())+"/min"));
                var buffer=buffer(row.id());
                if(buffer!=null && !buffer.output().stack().isEmpty())
                    slot(l+79,y+h-23,row.id(),buffer.output(),"",ManufacturingSlotColors.OUTPUT,"");
                else{
                    lines.add(Component.literal(prod("clear_chamber")));
                }
                hits.add(new Hit(bounds,lines,()->edit("chamber",row.id(),"0"),row.id(),-1));
            }
        }
        private void paintMaterial(Paint p,String key,int x,int y,int size,int scan){
            var icon=DesktopResource.lookup("item",key);
            if(icon==null)return;
            p.material(icon,x,y,size,scan-y);
        }
        private List<Option> choices(){
            var result=new ArrayList<Option>();
            if(synth()){
                for(var row:data.synthesis().rows())if(!row.locked() && !row.configured())result.add(material(row));
                if(!biologicalWindow())for(var route:net.sprocketgames.mainframe.manufacturing.MaterialRouteSync.view().routes())
                    if(route.mystery())result.add(new Option("","","",MaterialRouteText.mystery(route.hint()),false));
            }else{
                var seen=new java.util.HashSet<String>();
                for(var row:net.sprocketgames.mainframe.manufacturing.ProductionCatalogue.visibleRows()){
                    if(!row.machine().equals(data.machine().type()))continue;
                    String key=fabricationMachine()?row.recipeId():row.output();
                    if(key.isBlank() || row.output().isBlank() || !seen.add(key) ||
                            !fabricationMachine() && data.jobs().stream().anyMatch(j->j.id().equals(key)))continue;
                    var lines=new ArrayList<Component>();lines.add(Component.literal(materialName(row.output())));
                    for(var ing:row.ingredients())lines.add(Component.literal(ing.count()+" "+materialName(ing.items().getFirst())));
                    result.add(new Option(key,row.output(),"",lines,true));
                }
            }
            // Preserve the family tabs in catalogue order when sorting the items below them.
            groups=result.stream().map(Option::family).filter(f->!f.isBlank()).distinct().toList();
            result.sort(java.util.Comparator.comparing((Option o)->o.item().isBlank())
                    .thenComparing(Option::item,ItemPickerOrder.comparator()));
            return result;
        }
        private void choose(Option option,int index){
            if(option.id().isEmpty() || index<0 || index>=4)return;
            edit(synth()?"chamber":"add",option.id(),Integer.toString(synth()?index+1:index));
            picker(-1);
        }
        private void grid(Paint p,int x,int y,int ww,int hh,int mx,int my){
            int start=50;
            if(!filterOpen && synth()){
                int col=(ww-20)/24;
                for(int i=0;i<=groups.size();i++){
                    int u=x+10+i%col*24,v=y+49+i/col*22;
                    String id=i==0?"":groups.get(i-1);
                    p.rect(u,v,20,20,family.equals(id)?DIV:BORDER);
                    p.sprite(i==0?"signature_tile":net.sprocketgames.mainframe.client.FamilySignatureIcon.sprite(id),u+2,v+2,16,16);
                    if(i==0)centre(p,prod("all_choices"),u+10,v+6);
                    add(u,v,20,20,i==0?prod("all_choices"):MaterialRouteText.family(id).getString(),()->{family=id;gridOffset=0;});
                }
                start+=22*(groups.size()/col+1);
            }
            String q=query.strip().toLowerCase(java.util.Locale.ROOT);
            List<Option> filtered=filterOpen?List.of():options.stream().filter(o->family.isEmpty() || o.family().equals(family))
                    .filter(o->q.isBlank() || !o.item().isBlank() && materialName(o.item()).toLowerCase(java.util.Locale.ROOT).contains(q)).toList();
            int count=filterOpen?filterSearch.options().size():filtered.size();
            if(filterOpen && count==0)centre(p,tr(filterSearch.ready()?"no_matches":"searching"),x+ww/2,y+start+8);
            int cell=filterOpen || hh<280?24:32,cols=Math.max(1,(ww-16)/cell),rows=Math.max(1,(hh-start-29)/cell);
            if(count>cols*rows)cols=Math.max(1,(ww-25)/cell);
            track(y+start,rows*cell-2,rows,Math.max(0,(count+cols-1)/cols-rows));
            int first=gridOffset*cols;
            for(int i=0;i<rows*cols && first+i<count;i++){
                int u=x+(ww-cols*cell-(track==null?0:9))/2+i%cols*cell,v=y+start+i/cols*cell;
                var bounds=new Bounds(u,v,cell-2,cell-2);
                boolean hot=bounds.contains(mx,my);
                boolean unavailable=!filterOpen && synth() && !filtered.get(first+i).ready();
                if(unavailable){
                    surface(p,"inset",u,v,cell-2,cell-2,hot?0xff595b5e:0xff3c3e41);
                    p.rect(u+1,v+cell-4,cell-4,1,0xff616467);
                    p.rect(u+cell-4,v+1,1,cell-4,0xff616467);
                }else surface(p,"inset",u,v,cell-2,cell-2,hot?DIV:!filterOpen && synth()?0xff234448:INSET);
                if(filterOpen){
                    String id=filterSearch.options().get(first+i);
                    var item=DesktopResource.lookup("item",id);
                    if(item==null)continue;
                    p.resource(item,u+3,v+3);
                    boolean selected=face.filters().contains(id);
                    if(selected)p.rect(u,v+cell-4,cell-2,2,MINT);
                    hits.add(new Hit(bounds,List.of(Component.literal(item.name())),()->{
                        if(!selected)edit("filter",face.name(),id);
                        closeFilter();
                    },id,-1));
                    continue;
                }
                var o=filtered.get(first+i);
                if(o.item().isEmpty())centre(p,"?",u+cell/2,v+cell/2-4);
                else paintMaterial(p,o.item(),u+3,v+3,cell-8,o.ready()?v+3:v+cell-5);
                hits.add(new Hit(bounds,o.tip(),()->choose(o,selecting),o.item(),-1));
            }
        }
    }
    ProductionView.MachineDetail physicalDetail(){
        return localMachine() && !sessionClosed?productionData().detail():null;
    }
    java.util.List<net.minecraft.world.item.ItemStack> transferStock(){
        var result=new java.util.ArrayList<net.minecraft.world.item.ItemStack>();
        for(int i=0;;i++){
            var row=machineBuffers.get(":supply"+i);
            if(row==null)return result;
            result.add(row.input().stack());
        }
    }
    net.minecraft.world.item.ItemStack transferReagent(){
        var row=machineBuffers.get(":reagent");
        return row==null?null:row.input().stack();
    }
    boolean canStock(UUID id){
        return machineSlots!=null && machineSlots.machine().equals(id) && inventoryCarried().isEmpty();
    }
    private boolean localMachine(){return view.production()!=null && view.production().local();}
    boolean dimsMachineBackground(){return localMachine();}
    private boolean fixedWindow(App item){
        return view.guideOnly() || item==App.MANUFACTURING && localMachine();
    }
    int machineWidth(){
        if(!unifiedSynthesisWindow() || biologicalWindow())return 338;
        int label=Math.max(font.width(prod("catalogue_button")),font.width(tr("settings")));
        int controlsWidth=2*(label+8)+6;
        int panelWidth=Math.max(controlsWidth,font.width(materialName("mainframe:dimensional_transposer"))+12);
        return Math.max(338,FurnaceLayout.GRID_WIDTH+24+panelWidth);
    }
    int machineHeight(){return unifiedSynthesisWindow()?310:fabricationMachine()?240:255;}
    private boolean localFurnace(){
        var data=productionData();
        return data!=null && data.local() && data.detail()!=null
                && (physicalProduction(data.detail().machine()) || fabricationMachine() || unifiedSynthesisWindow());
    }
    private boolean fabricationMachine(){
        var data=productionData();
        return data!=null && data.detail()!=null && net.sprocketgames.mainframe.manufacturing.MachineKind.isFabrication(data.detail().machine().type());
    }
    private ProductionView productionData(){return liveProduction==null?view.production():liveProduction;}
    void refreshProduction(ProductionView live){
        var prior=productionData();
        if(prior==null || live==null)return;
        // Searches are carried forward from the full response.
        var next=new ProductionView(live.mining(),live.platters(),live.machines(),live.detail(),
                prior.miningChoices(),live.recipeChoices()==null?prior.recipeChoices():live.recipeChoices(),live.local(),live.chambers());
        // An unchanged report can still confirm that a machine has been waiting.
        updateProductionProgress(next);
        if(next.equals(prior))return;
        liveProduction=next;
        rebuildWidgets();
    }
    private ProgressKey jobProgressKey(ProductionView.Machine machine,String recipe){return new ProgressKey(machine.id(),recipe);}
    private UUID pushedMachineWork;

    void refreshMachineWork(StationPacket.MachineWork packet){
        var data=productionData();
        if(!localMachine() || data==null || data.detail()==null || !packet.machine().equals(data.detail().machine().id()))return;
        pushedMachineWork=packet.machine();
        long now=System.nanoTime();
        boolean animate=animationsEnabled();
        for(var row:packet.rows()){
            var key=jobProgressKey(data.detail().machine(),row.row());
            productionProgress.computeIfAbsent(key,id->new ProductionProgress())
                    .sampleProduction(row.paid(),row.goal(),row.completed(),now,animate,row.working()?"working":"idle");
        }
    }

    private void updateProductionProgress(ProductionView data){
        var visibleKeys=new java.util.HashSet<ProgressKey>();
        long now=System.nanoTime();
        boolean animate=minecraft!=null && animationsEnabled();
        if(data!=null && data.mining()!=null && !awaitingSnapshot(App.MINING))
            for(var job:data.mining().jobs()){
                var key=new ProgressKey(null,job.id());
                visibleKeys.add(key);
                productionProgress.computeIfAbsent(key,id->new ProductionProgress())
                        .sample(job.progress(),job.goal(),job.stored(),now,animate);
            }
        if(data!=null && data.detail()!=null && !awaitingSnapshot(App.MANUFACTURING))
            for(var job:data.detail().jobs()){
                var key=jobProgressKey(data.detail().machine(),job.id());
                visibleKeys.add(key);
                if(data.detail().machine().id().equals(pushedMachineWork))continue;
                var meter=productionProgress.computeIfAbsent(key,id->new ProductionProgress());
                meter.sampleProduction(job.progress(),job.goal(),job.completed(),now,animate,job.status());
            }
        if(data!=null && data.detail()!=null && data.detail().synthesis()!=null && !awaitingSnapshot(App.MANUFACTURING))
            for(var job:data.detail().synthesis().rows()){
                var key=jobProgressKey(data.detail().machine(),job.id());
                visibleKeys.add(key);
                if(data.detail().machine().id().equals(pushedMachineWork))continue;
                productionProgress.computeIfAbsent(key,id->new ProductionProgress())
                        .sampleProduction(job.cpu()+job.gpu(),job.cpuGoal()+job.gpuGoal(),job.completed(),now,animate,job.status());
            }
        productionProgress.keySet().retainAll(visibleKeys);
    }
    private void productionPage(){
        resetScroll();windows.get(app).tablePan=0;windows.get(app).tableSort="";openDropdown=null;rebuildWidgets();
    }
    private void production(String section,String op,String id,String value,UUID subject,int page){
        productionSource=app;
        var command=new ProductionView.Command(section,op,id,value);
        send(Action.PRODUCTION,subject,page,"",BOARD_JSON.toJson(command).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    private static String prod(String key,Object... args){return tr("production."+key,args);}
    private static String progressText(long paid,long total){
        return total<=0?tr("unavailable"):Math.clamp((int)(100.0*paid/total),0,100)+"%";
    }
    private record WorkMeter(int x,int y,int width,ProductionProgress progress){}
    private int workProgress(int y,ProgressKey key,long paid,long total,String status){
        y=paragraph(y,total<=0?status:prod("work_progress",progressText(paid,total),status));
        var progress=productionProgress.get(key);
        if(progress==null || !progress.available())return y;
        windows.get(app).workMeter=new WorkMeter(left-windows.get(app).x+9,y-1,w-32,progress);
        return y+11;
    }
    static void paintProgress(DesktopTable.Surface p,int x,int y,int width,int height,double fraction,int colour){
        DesktopChrome.progress(p,x,y,width,height,fraction,colour);
    }
    private static String materialName(String id){
        var r=DesktopResource.lookup("item",id);return r==null?id:r.name();
    }
    private static String signatureName(ProductionView.Target target){return prod("signature_name",target.name());}
    private static String locationText(long pos){
        return net.sprocketgames.mainframe.client.LocateControl.coordinates(net.minecraft.core.BlockPos.of(pos));
    }
    private static String priorityText(int n){return prod(List.of("low","normal","high").get(Math.clamp(n,0,2)));}
    private void productionHeader(String title,Runnable back){
        productionHeader(title,tr("back"),back);
    }
    private void productionHeader(String title,String action,Runnable navigate){
        int bw=navigate==null?0:Math.max(45,font.width(action)+14);
        String heading=font.plainSubstrByWidth(title,w-24-bw);
        if(app==App.MANUFACTURING)windows.get(app).labels.add(new Label(8,28,heading,positions.chrome.accent));
        else propertyLabel(8,28,heading);
        if(navigate!=null)button(w-8-bw,23,bw,action,navigate);
    }
    private int catalogueButton(int right,int y){
        String title=net.sprocketgames.mainframe.manufacturing.MaterialRouteText.text("button").getString();
        int size=catalogueButtonWidth();
        if(app==App.MANUFACTURING && biologicalWindow())return right;
        button(right-size,y,size,title,()->tab(App.CATALOGUE));
        return right-size;
    }
    private int catalogueButtonWidth(){
        return font.width(app==App.MANUFACTURING && biologicalWindow()?tr("biology"):MaterialRouteText.text("button").getString())+12;
    }


    private void industryPager(int page,int count,java.util.function.IntConsumer next){
        industryPager(h,page,count,next);
    }
    private void industryPager(int footer,int page,int count,java.util.function.IntConsumer next){
        pageControls(footer-23,page,page+(count>=8?2:1),prod("page",page+1),next);
    }
    private DesktopTable.Row<Runnable> productionRow(String item,String tip,List<String> values,Runnable action){
        return productionRow(item,tip,values,action,false,null);
    }
    private DesktopTable.Row<Runnable> productionRow(String item,String tip,List<String> values,Runnable action,boolean signature,ProductionProgress progress){
        var icon=DesktopResource.lookup("item",item);
        return new DesktopTable.Row<>(action,values,icon==null?0:signature?16:14,"",DesktopPalette.TEXT,tip,icon,signature,3,progress);
    }
    private void industryTable(int y,String empty,List<String> keys,List<Integer> widths,List<DesktopTable.Row<Runnable>> rows){
        industryTable(y,h-25,empty,keys,widths,rows,DesktopTable.ROW);
    }
    private void industryTable(int y,int footer,String empty,List<String> keys,List<Integer> widths,List<DesktopTable.Row<Runnable>> rows,int rowHeight){
        var win=windows.get(app);int column=keys.indexOf(win.tableSort);
        if(column>=0){
            java.util.Comparator<DesktopTable.Row<Runnable>> comparator;
            if(!win.machineRows.isEmpty() && win.tableSort.equals("input"))
                comparator=java.util.Comparator.comparingInt(row->win.machineRows.get(row).inputCount());
            else if(!win.machineRows.isEmpty() && win.tableSort.equals("output"))
                comparator=java.util.Comparator.comparingInt(row->win.machineRows.get(row).outputCount());
            else if(!win.machineRows.isEmpty() && win.inlineJobs && win.tableSort.equals("enabled"))
                comparator=java.util.Comparator.comparing(row->win.machineRows.get(row).enabled());
            else if(!win.machineRows.isEmpty() && win.inlineJobs && win.tableSort.equals("priority"))
                comparator=java.util.Comparator.comparingInt(row->win.machineRows.get(row).priority());
            else if(!win.machineRows.isEmpty() && win.inlineJobs && win.tableSort.equals("batch"))
                comparator=java.util.Comparator.comparingLong(row->win.machineRows.get(row).batch());
            else if(!win.machineRows.isEmpty() && win.tableSort.equals("production_rate"))
                comparator=java.util.Comparator.comparingDouble(row->win.machineRows.get(row).rate());
            else comparator=java.util.Comparator.comparing(row->row.cells().get(column),String.CASE_INSENSITIVE_ORDER);
            rows.sort(win.tableDescending?comparator.reversed():comparator);
        }
        // Keep columns in place as live status labels change.
        if(fabricationMachine() && !selectedFabricationRecipe.isEmpty()){
            for(int i=0;i<rows.size();i++){
                var job=win.machineRows.get(rows.get(i));
                if(job!=null && job.id().equals(selectedFabricationRecipe)){
                    win.offset=i;
                    selectedFabricationRecipe="";
                    break;
                }
            }
        }
        buildDirectoryTable(y,footer,keys,widths,rows,"",0,rows.size(),Integer.MAX_VALUE,rowHeight);
        if(rows.isEmpty() && empty!=null)propertyLabel(11,y+20,font.plainSubstrByWidth(prod(empty),w-27));
    }
    private void openPicker(boolean mining){
        if(mining){targetPicker=true;lastTargetRequest=age;targetSearchAt=-1;targetSearch="";}
        else{recipePicker=true;recipeSearchAt=-1;recipeSearch="";lastRecipeRequest=age;}
        waitForSnapshot(app);
        production(mining?"targets":"recipes","search","","",null,0);productionPage();
    }
    private void miningPicker(ProductionView data){
        productionHeader(prod("choose_target"),()->{
            targetPicker=false;
            production("targets","close","","",null,0);productionPage();
        });
        productionSearch(targetSearch,"search_hint",s->{targetSearch=s;targetSearchAt=age+5;},()->searchChoices(true));
        var choices=matchingChoices(data,true);
        if(choices==null){paragraph(65,prod("searching"));return;}
        if(choices.total()==0){paragraph(65,prod("no_matches"));return;}
        var rows=new ArrayList<DesktopTable.Row<Runnable>>();
        for(var choice:choices.rows()){
            var cells=List.of(choice.input(),memory(choice.vram()),Integer.toString(choice.difficulty()),memory(choice.size()));
            String tip=choice.vram()>choice.availableVram()?prod("selector_vram_warning",memory(choice.vram()),memory(choice.availableVram())):choice.input();
            rows.add(new DesktopTable.Row<Runnable>(()->{
                targetPicker=false;
                production("mining","add",choice.id(),"",null,0);productionPage();
            },cells,0,"",choice.vram()>choice.availableVram()?0xffffb86b:DesktopPalette.TEXT,tip,
                    null,false,-1,null,false,familySprite(choice.id(),0)));
        }
        buildDirectoryTable(65,h-8,List.of("signature","vram","difficulty","signature_size"),List.of(100,75,85,80),rows,"signature",choices.start(),choices.total(),ProductionView.Choices.LIMIT);
    }
    private void productionSearch(String query,String hint,java.util.function.Consumer<String> changed,Runnable find){
        int bw=Math.max(52,font.width(tr("search"))+12);
        field=field(8,44,w-20-bw,tr("search"),query);
        field.setMaxLength(128);
        field.setValue(query);
        field.setHint(Component.literal(prod(hint)));
        field.setResponder(changed);
        button(w-8-bw,44,bw,tr("search"),find);
    }
    private void searchChoices(boolean mining){
        if(mining)targetSearchAt=-1;else recipeSearchAt=-1;
        windows.get(mining?App.MINING:App.MANUFACTURING).offset=0;
        requestChoices(mining,0);rebuildWidgets();
    }
    private void requestChoices(boolean mining,int offset){
        if(mining)lastTargetRequest=age;else lastRecipeRequest=age;
        production(mining?"targets":"recipes","search",mining?(windows.get(app).tableDescending?"-":"")+windows.get(app).tableSort:"",mining?targetSearch:recipeSearch,null,offset);
    }
    private ProductionView.Choices matchingChoices(ProductionView data,boolean mining){
        if(data==null)return null;
        var choices=mining?data.miningChoices():data.recipeChoices();
        return choices!=null && choices.query().equals((mining?targetSearch:recipeSearch).strip())?choices:null;
    }
    private int requestedOffset(Window win,int start,int loaded,int total){
        if(win.offset>=start && Math.min(total,win.offset+win.listRows)<=start+loaded)return -1;
        int lead=Math.clamp(ProductionView.Choices.LIMIT-win.listRows,0,12);
        return Math.max(0,win.offset-lead);
    }
    private void refreshChoicePicker(boolean mining){
        int due=mining?targetSearchAt:recipeSearchAt;
        if(due>=0){if(age>=due)searchChoices(mining);return;}
        if(age-(mining?lastTargetRequest:lastRecipeRequest)<4)return;
        var choices=matchingChoices(productionData(),mining);
        if(choices==null)return;
        int offset=requestedOffset(windows.get(mining?App.MINING:App.MANUFACTURING),choices.start(),choices.rows().size(),choices.total());
        if(offset>=0)requestChoices(mining,offset);
    }
    private void refreshMiningTargets(){
        var data=productionData();
        if(data==null || data.mining()==null || age-lastMiningRequest<4)return;
        var jobs=data.mining();var win=windows.get(App.MINING);
        int offset=requestedOffset(win,jobs.start(),jobs.jobs().size(),jobs.total());
        if(offset>=0){lastMiningRequest=age;production("mining","page",win.tableSort,win.tableDescending?"desc":"",null,offset);}
    }
    private String selectedFabricationRecipe="";
    private void miningApp(){
        var data=productionData();
        if(data==null || data.mining()==null){productionHeader(tr("unavailable"),prod("platters"),this::openPlatters);return;}
        var m=data.mining();
        String platterLabel=prod("platters");
        int platterWidth=Math.max(45,font.width(platterLabel)+14);
        int catalogueLeft=catalogueButton(w-13-platterWidth,23);
        propertyLabel(8,28,fit(prod("cards",m.cards(),gpu(m.rated())),catalogueLeft-13));
        button(w-8-platterWidth,23,platterWidth,platterLabel,this::openPlatters);
        int top=miningReadouts(m);
        var rows=new ArrayList<DesktopTable.Row<ProductionView.Target>>();
        int signatureWidth=77;
        int vramWidth=font.width(memory(512))+8;
        for(var job:m.jobs()){
            String status=miningStatusLabel(job.status());
            String vram=memory(job.vramMb());
            var icon=familySprite(job.id(),0);
            signatureWidth=Math.max(signatureWidth,font.width(job.name())+8+(icon==null?0:DesktopTable.CellSprite.SPACE));
            vramWidth=Math.max(vramWidth,font.width(vram)+8);
            rows.add(new DesktopTable.Row<>(job,List.of(job.name(),"","","","","",vram,progressText(job.progress(),job.goal()),
                    processRate(job.rate()),number(job.stored()),status),0,"",storageWaiting(job.status())?AMBER:DesktopPalette.TEXT,"",
                    null,false,7,productionProgress.get(new ProgressKey(null,job.id())),false,icon));
        }
        var keys=List.of("signature","enabled","card","priority","gpu_cap","stock_limit","vram","progress","rate","stored","status");
        buildDirectoryTable(top+3,h-5,keys,List.of(signatureWidth,20,99,41,55,60,vramWidth,46,49,42,85),rows,"signature",
                m.start(),m.total(),ProductionView.Choices.LIMIT,20);
        var win=windows.get(app);
        win.inlineJobs=true;
        var table=win.directoryTable;
        var cards=new java.util.LinkedHashMap<String,String>();
        cards.put("",prod("automatic"));
        if(view.hardware()!=null)for(var card:view.hardware().cards())if(card.processors()>0 && card.vram()>0)
            cards.put(card.x()+","+card.y()+","+card.z(),card.name());
        for(int i=0;i<table.visibleRows;i++){
            int index=win.offset+i-m.start();
            if(index<0 || index>=m.jobs().size())continue;
            var job=m.jobs().get(index);
            int y=win.tableY+DesktopTable.HEADER+i*table.rowHeight+2;
            for(var control:List.of("enabled","card","priority","gpu_cap","stock_limit")){
                var span=table.columnBounds(control,win.tablePan);
                if(span==null || span.w()<18)continue;
                int x=win.x+win.tableX-left+span.x()+2,size=span.w()-4;
                switch(control){
                    case "enabled" -> check(x,y,size,"",job.enabled(),()->miningEdit(job,"enabled",String.valueOf(!job.enabled())));
                    case "card" -> {
                        var choices=new java.util.LinkedHashMap<>(cards);
                        choices.putIfAbsent(job.card(),tr("unavailable"));
                        dropdown(x,y,size,"mining.card."+job.id(),List.copyOf(choices.keySet()),job.card(),"",choices::get,
                                selected->miningEdit(job,"card",selected));
                    }
                    case "priority" -> dropdown(x,y,size,"mining.priority."+job.id(),List.of(1,2,3,4,5,6,7,8,9),job.priority(),"",
                            Object::toString,selected->miningEdit(job,"priority",selected.toString()));
                    case "gpu_cap" -> miningNumber(x,y,size,job,"cap",job.cap(),1,100,job.cap()+"%");
                    case "stock_limit" -> miningNumber(x,y,size,job,"stock",job.stockLimit(),0,1_000_000,
                            job.stockLimit()==0?prod("unlimited"):number(job.stockLimit()));
                }
            }
        }
    }

    private String miningEditKey="",miningEditValue="";
    private void miningEdit(ProductionView.Target job,String action,String value){
        production("mining",action,job.id(),value,null,0);
    }
    private void miningNumber(int x,int y,int width,ProductionView.Target job,String action,int current,int min,int max,String label){
        String key=job.id()+"/"+action;
        if(!miningEditKey.equals(key) || width<38){
            button(x,y,width,label,()->{miningEditKey=key;miningEditValue=Integer.toString(current);rebuildWidgets();});
            return;
        }
        var edit=field(x,y,width-19,label,miningEditValue);
        field=edit;
        edit.setMaxLength(7);
        edit.setFilter(value->value.chars().allMatch(Character::isDigit));
        var save=applyIconButton(x+width-17,y,17,()->{
            miningEdit(job,action,edit.getValue());miningEditKey="";rebuildWidgets();
        });
        Consumer<String> changed=value->{
            miningEditValue=value;
            try{int n=Integer.parseInt(value);save.active=n>=min && n<=max;}
            catch(NumberFormatException ignored){save.active=false;}
        };
        edit.setResponder(changed);
        changed.accept(edit.getValue());
        buttonTips.put(save,tr("apply"));
    }
    static boolean storageWaiting(String reason){
        return reason.equals("Needs a Mining platter") || reason.equals("Mining storage full");
    }
    static String miningStatusKey(String reason){
        return switch(reason){
            case "Needs a Mining platter" -> "waiting_storage";
            case "Mining storage full" -> "storage_full";
            case "Resource unavailable","Signature exceeds platter capacity" -> "failed";
            default -> "";
        };
    }
    private static String miningStatusLabel(String reason){
        if(reason.endsWith("VRAM on one card"))return prod("short.no_vram");
        return switch(reason){
            case "Working","Paused","Offline" -> ProductionText.state(reason);
            case "Needs a Mining platter" -> prod("short.no_platter");
            case "Mining storage full" -> prod("short.storage_full");
            case "Stock limit reached" -> prod("short.stock_full");
            case "Waiting for disk write" -> prod("short.storage_busy");
            case "Waiting for power" -> prod("short.no_power");
            case "Waiting for RAM" -> prod("short.no_ram");
            case "Waiting for CPU" -> prod("short.cpu_busy");
            case "Waiting for GPU cooling" -> prod("short.cooling");
            case "Waiting for assigned card" -> prod("short.no_card");
            case "Needs a Graphics Processor or a Matrix Processor" -> prod("short.no_processor");
            case "Waiting for GPU","Waiting for GPU processing capacity" -> prod("short.gpu_busy");
            case "Signature exceeds platter capacity" -> prod("short.too_large");
            case "Conflicting 0.2 mining settings" -> prod("short.conflict");
            case "Resource unavailable" -> prod("short.unavailable");
            default -> ProductionText.miningState(reason,"");
        };
    }

    private static String synthesisStatusLabel(String status){
        if(status.startsWith("Requires ") && status.endsWith(" MIPS"))
            return MaterialRouteText.text("requires_mips",status.substring(9,status.length()-5)).getString();
        String key=switch(status){
            case "cpu_power","gpu_power" -> "no_power";
            case "output_full" -> "output_full";
            case "batch_complete" -> "complete";
            case "reagent" -> "no_reagent";
            case "access" -> "no_access";
            case "setup","invalid_setup","attachments" -> "setup";
            case "calibration" -> "calibration";
            case "no_host" -> "no_host";
            case "ram" -> "no_ram";
            case "cpu" -> "cpu_busy";
            case "blocked","gpu_blocked" -> "blocked";
            case "no_storage" -> "no_platter";
            case "gpu_turn","gpu_granted" -> "gpu_busy";
            case "gpu_card" -> "no_card";
            case "gpu_processor" -> "no_processor";
            case "gpu_thermal" -> "cooling";
            default -> status;
        };
        return Component.translatableWithFallback("mainframe.station.production.short."+key,prod("synthesis."+status)).getString();
    }
    private record MiningGpuMeter(Meter meter,String tip){}
    private record MiningVramTip(Bounds bounds,String text){}
    private record MiningReading(String label,String value,int valueWidth,String suffix,int colour){}
    private int miningReadouts(ProductionView.Mining m){
        var win=windows.get(app);
        int used=m.paid(),capacity=m.available();
        String value=gpuRatio(used,capacity);
        if(capacity>0)value=prod("gpu_utilisation_value",value,processRate(100.0*used/capacity));
        int x=8,y=44,right=w-8,valueX=right-font.width(value);
        win.labels.add(new Label(x,y,fit(hw("gpu_utilisation"),valueX-x-8),DesktopPalette.MUTED));
        win.labels.add(new Label(valueX,y,value,DesktopPalette.TEXT));
        var gauge=new Gauge(used,capacity,positions.chrome.accent);
        var meter=new Meter(x,y+font.lineHeight+2,right-x,gauge);
        win.miningGpuMeter=new MiningGpuMeter(meter,prod("gpu_utilisation_tip",gpu(used),gpu(m.allocated()),gpu(capacity),gpu(m.rated())));
        y=meter.y()+10;
        var vram=new MiningReading(prod("vram"),memory(m.reserved()),miningNumberWidth(m.vram(),1024,"MB","GB")," / "+memory(m.vram()),DesktopPalette.TEXT);
        String tip=prod("vram_totals",memory(m.reserved()),memory(m.vram()),memory(m.requiredVramMb()));
        if(m.additionalVramMb()>0)tip+="\n"+prod("vram_upgrade",memory(m.additionalVramMb()));
        if(m.unplacedTargets()>0)tip+="\n"+prod("vram_unplaced",m.unplacedTargets());
        tip+="\n"+prod("vram_pools");
        win.miningVramTip=new MiningVramTip(new Bounds(9,y,miningReadingWidth(vram),font.lineHeight),tip);
        var storage=new MiningReading(prod("mining_storage"),memory(m.used()),miningNumberWidth(m.capacity(),1024,"MB","GB")," / "+memory(m.capacity()),DesktopPalette.TEXT);
        y=miningReadoutLine(y,vram,storage);
        String warning=switch(m.storage()==null?ProductionView.MiningStorage.UNAVAILABLE:m.storage()){
            case NO_DRIVE -> "storage_no_drive";
            case UNASSIGNED -> "storage_unassigned";
            case FULL -> "storage_full_warning";
            default -> "";
        };
        if(!warning.isEmpty()){
            for(var line:font.getSplitter().splitLines(prod(warning),w-16,net.minecraft.network.chat.Style.EMPTY)){
                win.labels.add(new Label(8,y,line.getString(),AMBER));
                y+=font.lineHeight+2;
            }
            y+=4;
        }
        return y;
    }
    private int productionGuidance(int y,String... keys){
        var labels=windows.get(app).labels;
        for(String key:keys){
            for(var line:font.getSplitter().splitLines(prod(key),w-16,net.minecraft.network.chat.Style.EMPTY)){
                labels.add(new Label(8,y,line.getString(),DesktopPalette.MUTED));
                y+=font.lineHeight+2;
            }
        }
        return y;
    }
    // Reserve both unit formats, including the two fractional digits used above the unit boundary.
    private int miningNumberWidth(int capacity,int divisor,String smallUnit,String largeUnit){
        int digit=0;
        for(int i=0;i<=9;i++)digit=Math.max(digit,font.width(Integer.toString(i)));
        int smallDigits=Integer.toString(Math.min(capacity,divisor-1)).length();
        int smallWidth=smallDigits*digit+font.width(" "+smallUnit);
        if(capacity<divisor)return smallWidth;
        int largeDigits=Integer.toString(capacity/divisor).length();
        return Math.max(smallWidth,(largeDigits+2)*digit+font.width(". "+largeUnit));
    }
    private int miningReadoutLine(int y,MiningReading... readings){
        int x=9;
        var labels=windows.get(app).labels;
        for(var reading:readings){
            int labelWidth=font.width(reading.label+" ");
            int width=miningReadingWidth(reading);
            if(x>9 && x+width>w-9){x=9;y+=font.lineHeight+2;}
            labels.add(new Label(x,y,reading.label));
            int right=x+labelWidth+reading.valueWidth;
            labels.add(new Label(right-font.width(reading.value),y,reading.value,reading.colour));
            if(!reading.suffix.isEmpty())labels.add(new Label(right,y,reading.suffix,reading.colour));
            x+=width+10;
        }
        return y+font.lineHeight+6;
    }
    private int miningReadingWidth(MiningReading reading){
        return font.width(reading.label+" ")+reading.valueWidth+font.width(reading.suffix);
    }
    private void numberSetting(int y,String key,String name,long current,long min,long max,java.util.function.LongConsumer apply){
        int x=9,right=w-22;
        int labelWidth=Math.min(Math.max(69,font.width(name)+8),(right-x)/2);
        numberSetting(y,key,name,current,min,max,x+labelWidth,right,apply);
    }
    private void numberSetting(int y,String key,String name,long current,long min,long max,int valueX,int right,java.util.function.LongConsumer apply){
        int x=9,bw=Math.max(44,font.width(tr("apply"))+12);
        propertyLabel(x,y+4,fit(name,valueX-x-4));
        var edit=field(valueX,y,right-valueX-bw-4,name,productionDrafts.getOrDefault(key,String.valueOf(current)));
        edit.setMaxLength(19);edit.setFilter(s->s.chars().allMatch(c->c>='0' && c<='9'));field=edit;
        var save=button(right-bw,y,bw,tr("apply"),()->{
            try{long value=Long.parseLong(edit.getValue());if(value>=min && value<=max){apply.accept(value);productionDrafts.remove(key);}}
            catch(NumberFormatException ignored){}
        });
        Consumer<String> changed=s->{productionDrafts.put(key,s);try{long value=Long.parseLong(s);save.active=value>=min && value<=max && value!=current;}
            catch(NumberFormatException invalid){save.active=false;}};
        save.active=productionDrafts.containsKey(key);if(save.active)changed.accept(edit.getValue());edit.setResponder(changed);
    }
    private void productionPriority(int y,int x,int right,int priority,Consumer<Integer> change){
        propertyLabel(9,y+4,prod("priority"));
        dropdown(x,y,right-x,"production.priority",List.of(0,1,2),priority,"",StationScreenBase::priorityText,change);
    }
    private void miningInspector(ProductionView.Target j){
        productionHeader(signatureName(j),()->{miningTarget="";production("mining","page","","",null,0);productionPage();});
        int y=beginBody(44);
        y=resourceInfo(y,DesktopResource.lookup("item",j.icon()),w-23,true);
        y=workProgress(y,new ProgressKey(null,j.id()),j.progress(),j.goal(),ProductionText.miningState(j.status(),memory(j.vramMb())));
        y=paragraph(y,prod("target_cost",String.format(java.util.Locale.ROOT,"%.2f",j.goal()/20.0),memory(j.vramMb()),memory(j.signatureMb())));
        check(9,y,w-30,prod("enabled"),j.enabled(),()->production("mining","enabled",j.id(),String.valueOf(!j.enabled()),null,0));y+=20;
        int right=Math.min(w-22,267);
        int valueX=Math.min(9+Math.max(84,font.width(prod("card"))+10),right-108);
        productionPriority(y,valueX,right,j.priority(),n->production("mining","priority",j.id(),n.toString(),null,0));y+=21;
        String advanced=prod(showCardSettings?"hide_advanced":"advanced");
        int advancedWidth=Math.max(font.width(prod("advanced")),font.width(prod("hide_advanced")))+16;
        button(9,y,Math.min(advancedWidth,right-9),advanced,()->{showCardSettings=!showCardSettings;rebuildWidgets();});y+=22;
        if(showCardSettings){
            var cards=new java.util.LinkedHashMap<String,net.sprocketgames.mainframe.hardware.display.GraphicsNode.Reading>();
            cards.put("",null);
            if(view.hardware()!=null && view.hardware().cards()!=null)for(var card:view.hardware().cards())
                cards.put(card.x()+","+card.y()+","+card.z(),card);
            cards.putIfAbsent(j.card(),null);
            propertyLabel(9,y+4,fit(prod("card"),valueX-13));
            var selected=cards.get(j.card());
            int locateWidth=selected==null?0:font.width(tr("locate"))+20;
            dropdown(valueX,y,right-valueX-locateWidth,"production.card",List.copyOf(cards.keySet()),j.card(),"",
                    key->{
                        if(key.isEmpty())return prod("automatic");
                        var card=cards.get(key);
                        if(card!=null)return card.name();
                        return j.cardName().isEmpty()?tr("unavailable"):j.cardName()+" · "+tr("unavailable");
                    },
                    key->production("mining","card",j.id(),key,null,0));
            if(selected!=null){
                var pos=new net.minecraft.core.BlockPos(selected.x(),selected.y(),selected.z());
                locateButton(right-locateWidth+4,y,locateWidth-4,pos,()->send(Action.ASSEMBLY_LOCATE,
                        net.sprocketgames.mainframe.hardware.AssemblyIdentity.target("graphics",pos),0,"",new byte[0]));
            }
            y+=21;
            numberSetting(y,"gpu",prod("gpu_cap"),j.cap(),1,100,valueX,right,n->production("mining","cap",j.id(),String.valueOf(n),null,0));y+=21;
        }
        endBody(y,h-27);
        rightAction(ActionTone.REMOVE,h-23,tr("remove"),()->confirm(ActionTone.REMOVE,"remove",prod("remove_target"),signatureName(j),()->{
            miningTarget="";production("mining","remove",j.id(),"",null,0);
        }));
    }
    private ProductionView.MachineDirectory matchingMachineDirectory(){
        var data=productionData();
        var directory=data==null?null:data.machines();
        return directory!=null && directory.query().equals(machineSearch.strip())?directory:null;
    }
    private void refreshMachineDirectory(){
        if(machineSearchAt>=0){
            if(age>=machineSearchAt)requestMachineDirectory(0);
            return;
        }
        var directory=matchingMachineDirectory();
        var win=windows.get(App.MANUFACTURING);
        if(age-lastMachineRequest<4)return;
        if(directory==null){
            requestMachineDirectory(0);
            return;
        }
        var sidebar=manufacturingSidebar(win.width,win.height-win.footerInset);
        if(machineFirst<directory.start() || Math.min(machineFirst+sidebar.rows,directory.total())>
                directory.start()+directory.rows().size())
            requestMachineDirectory(Math.max(0,machineFirst-Math.min(12,ProductionView.Choices.LIMIT-sidebar.rows)));
    }
    private void requestMachineDirectory(int offset){
        machineSearchAt=-1;lastMachineRequest=age;
        production("machines","page","",machineSearch.strip(),null,offset);
    }
    private void manufacturingApp(){
        var data=productionData();
        if(localMachine()){manufacturingDetail(data);return;}
        var sidebar=manufacturingSidebar(w,h);
        buildMachineSidebar(sidebar,data);
        var win=windows.get(app);
        int firstLabel=win.labels.size(),paneX=sidebar.detailsX();
        // Existing detail controls use pane-local coordinates. Widgets use the pane origin when built.
        left+=paneX;w-=paneX;
        try{
            manufacturingDetail(data);
        }finally{
            left-=paneX;w+=paneX;
        }
        win.labels.subList(firstLabel,win.labels.size()).replaceAll(l->new Label(l.x+paneX,l.y,l.text,l.color,l.tip));
        win.resources.replaceAll(icon->new ResourceIcon(icon.x+paneX,icon.y,icon.resource,icon.signature));
    }
    private void buildMachineSidebar(SectionSidebar sidebar,ProductionView data){
        int x=SIDEBAR_LEFT+SIDEBAR_INSET;
        var search=field(x,SIDEBAR_TOP+SIDEBAR_INSET,sidebar.right-SIDEBAR_INSET-x,
                prod("search_machines"),machineSearch);
        search.setHint(Component.literal(prod("search_machine_names")));
        numberBoxes.put(new NumberKey(null,-1,"manufacturing.machine_search",false),search);
        search.setResponder(text->{
            machineSearch=text;machineFirst=0;machineSearchAt=age+3;rebuildWidgets();
        });
        var directory=matchingMachineDirectory();
        if(directory==null || directory.total()==0){
            String text=prod(directory==null?"searching":machineSearch.isBlank()?"no_machine_list":"no_matches");
            propertyLabel(x,sidebar.contentTop()+3,fit(text,sidebar.right-SIDEBAR_INSET-x));
            return;
        }
        machineFirst=Math.clamp(machineFirst,0,Math.max(0,directory.total()-sidebar.rows));
        UUID selected=productionMachine!=null?productionMachine:data.detail()==null?null:data.detail().machine().id();
        for(int i=0;i<sidebar.rows;i++){
            int index=machineFirst+i-directory.start();
            if(index<0 || index>=directory.rows().size())continue;
            var machine=directory.rows().get(index);
            boolean active=machine.id().equals(selected);
            var button=row(x,sidebar.rowTop(i),sidebar.rowRight()-x,machine.name(),active,()->{
                if(!active)selectMachine(machine.id());
            });
            button.setHeight(sidebar.rowHeight(i));
            identify(button,DesktopResource.lookup("item","mainframe:"+machine.type()));
            String status=prod("machine_status."+machine.operation());
            hardwareRows.put(button,new HardwareRow(status,null,false,Severity.NORMAL));
            if(Math.max(font.width(machine.name()),font.width(status))>button.getWidth()-28)
                buttonTips.put(button,machine.name()+" · "+status);
        }
    }
    private void manufacturingDetail(ProductionView data){
        if(data==null || awaitingSnapshot(App.MANUFACTURING) && !localMachine()){
            productionHeader(tr("refreshing"),null);return;
        }
        var detail=data.detail();
        if(detail==null || productionMachine!=null && !detail.machine().id().equals(productionMachine)){
            productionHeader(prod("machine_unavailable"),null);
            paragraph(45,prod(machineSearch.isBlank() && (data.machines()==null || data.machines().total()==0)
                    ?"no_machines":"select_machine"));
            return;
        }
        var machine=detail.machine();
        if(detail.collectionPending()){
            if(!data.local()){
                productionHeader(prod("collection_paused"),null);
                paragraph(47,prod("collection_remote"));
                return;
            }
            showMachineSettings=false;
            machinePanel.filterOpen=false;
        }
        if(showMachineSettings && !machinePanel.filterOpen)machineSettings(detail);
        else machinePanel.build(detail);
    }

    private UUID inlineBatchMachine;
    private String inlineBatchJob="",inlineBatchValue="";

    private void inlineBatch(int x,int y,int size,ProductionView.Machine machine,String key,long target,long completed){
        if(size>=44 && machine.id().equals(inlineBatchMachine) && key.equals(inlineBatchJob)){
            var edit=field(x,y,size-36,prod("quantity"),inlineBatchValue);
            edit.setMaxLength(19);
            edit.setFilter(text->text.chars().allMatch(c->c>='0' && c<='9'));
            field=edit;
            var save=applyIconButton(x+size-33,y,16,()->{
                long amount=Long.parseLong(edit.getValue());
                inlineBatchJob="";
                machineEdit(machine,"start_batch",key,Long.toString(amount));
                rebuildWidgets();
            });
            Consumer<String> changed=text->{
                inlineBatchValue=text;
                try{save.active=Long.parseLong(text)>0;}
                catch(NumberFormatException invalid){save.active=false;}
            };
            changed.accept(edit.getValue());
            edit.setResponder(changed);
            buttonTips.put(save,fabricationMachine()?prod("fabrication_fixed_batch"):tr("apply"));
            var cancel=button(x+size-16,y,16,"×",()->{inlineBatchJob="";rebuildWidgets();});
            buttonTips.put(cancel,tr("cancel"));
            return;
        }
        boolean fixed=target>0;
        String title=fixed?number(completed)+"/"+number(target):prod("unlimited");
        String caption=fixed && font.width(title)>size-18?prod("fixed_batch"):title;
        var batch=dropdown(x,y,size,"production.batch."+key,List.of("unlimited","fixed_batch"),fixed?"fixed_batch":"unlimited",
                StationScreenBase::prod,choice->{
                    if(choice.equals("unlimited"))machineEdit(machine,"batch_mode",key,"unlimited");
                    else editInlineBatch(machine,key,target);
                },caption);
        if(fixed)buttonTips.put(batch,prod("batch_status",number(completed),number(target)));
    }

    private void editInlineBatch(ProductionView.Machine machine,String key,long target){
        inlineBatchMachine=machine.id();
        inlineBatchJob=key;
        inlineBatchValue=Long.toString(Math.max(1,target));
    }
    private void productionHeading(int x,int y,int right,String key,String value){
        var label=fit(prod(key,"").stripTrailing(),Math.max(1,right-x));
        var labels=windows.get(app).labels;
        labels.add(new Label(x,y,label,positions.chrome.accent));
        int valueX=x+font.width(label)+4;
        if(valueX<right)labels.add(new Label(valueX,y,fit(value,right-valueX),DesktopPalette.MUTED));
    }
    private void selectMachine(UUID next){
        machinePanel.resetSelection();
        productionMachine=next;recipePicker=false;showMachineSettings=false;inlineBatchJob="";selectedFace="FRONT";
        productionDrafts.remove("cpu");productionDrafts.remove("batch");
        waitForSnapshot(App.MANUFACTURING);
        production("machines","select","","",next,0);productionPage();
    }
    private void machineEdit(ProductionView.Machine machine,String action,String job,String value){
        production("jobs",action,job,value,machine.id(),0);
    }
    private record SynthesisAmount(UUID machine,String material) {}
    private SynthesisAmount synthesisAmount;
    private String synthesisValue="";
    private static boolean attachmentInstalled(ProductionView.MachineDetail detail,AttachmentTopology.Kind part){
        return detail.synthesis()!=null?moduleInstalled(detail.synthesis(),part.id):detail.attachments().contains(part.name());
    }
    private static void paintModule(Paint p,DesktopResource icon,int x,int y,boolean installed){
        if(icon==null)return;
        if(installed)p.resource(icon,x,y);
        else{
            p.material(icon,x,y,16,16);
            p.layer();
            p.rect(x,y,16,16,0x55000000 | (DesktopPalette.PANEL & 0xffffff));
        }
    }
    private record AttachmentControl(DesktopResource icon,boolean installed) {}

    private static DesktopTable.CellSprite familySprite(String family,int column){
        String sprite=net.sprocketgames.mainframe.client.FamilySignatureIcon.sprite(family);
        return sprite.isEmpty()?null:new DesktopTable.CellSprite(column,sprite);
    }
    private final java.util.Map<Button,AttachmentControl> attachmentButtons=new java.util.IdentityHashMap<>();

    private boolean biologicalWindow(){
        var data=productionData();
        return data!=null && data.detail()!=null && "bio_synthesiser".equals(data.detail().machine().type());
    }
    private boolean unifiedSynthesisWindow(){
        var data=productionData();
        return data!=null && data.detail()!=null && (data.detail().synthesis()!=null
                || data.detail().collectionPending() && "material_synthesiser".equals(data.detail().machine().type()));
    }
    private static MaterialRouteView.Route materialRoute(String id){
        return net.sprocketgames.mainframe.manufacturing.MaterialRouteSync.view().routes().stream()
                .filter(route->route.id().equals(id)).findFirst().orElse(null);
    }
    private static boolean moduleInstalled(ProductionView.Synthesis sim,String id){
        return sim.modules().stream().anyMatch(module->module.id().equals(id));
    }

    private String synthesisCard(ProductionView.Synthesis view,String id){
        return id.isEmpty()?prod("automatic"):view.cards().stream().filter(card->card.id().equals(id))
                .map(ProductionView.SynthesisCard::name).findFirst().orElse(tr("unavailable"));
    }
    private static String synthesisBatchLabel(ProductionView.SynthesisRow row){
        return row.batch()==0?prod("automatic"):number(row.completed())+"/"+number(row.batch());
    }
    private String synthesisResourceName(ProductionView.SynthesisRow row){
        String name=materialName(row.id());
        return row.redeeming()?prod("synthesis.legacy_resource",name):name;
    }
    private boolean synthesisAmount(int x,int y,int size,ProductionView.Machine machine,ProductionView.SynthesisRow row){
        var key=new SynthesisAmount(machine.id(),row.id());
        if(size>=48 && key.equals(synthesisAmount)){
            var edit=field(x,y,size-34,prod("quantity"),synthesisValue);
            edit.setMaxLength(19);
            edit.setFilter(text->text.chars().allMatch(c->c>='0' && c<='9'));
            edit.setResponder(text->synthesisValue=text);
            numberBoxes.put(new NumberKey(machine.id(),-1,"synthesis."+row.id()+".batch",false),edit);
            var apply=applyIconButton(x+size-32,y,15,()->{
                try{
                    long n=Long.parseLong(synthesisValue);
                    synthesisAmount=null;
                    machineEdit(machine,"batch",row.id(),Long.toString(n));
                    rebuildWidgets();
                }catch(NumberFormatException invalid){localError=tr("invalid");}
            });
            buttonTips.put(apply,prod("synthesis.amount_hint"));
            button(x+size-15,y,15,"×",()->{synthesisAmount=null;rebuildWidgets();});
            return true;
        }
        String text=synthesisBatchLabel(row);
        button(x,y,size,fit(text,size-5),()->{
            synthesisAmount=key;synthesisValue=Long.toString(row.batch());rebuildWidgets();
        });
        return false;
    }
    private final ManufacturingCpuSlider cpuSlider=new ManufacturingCpuSlider();
    private int manufacturingAllocation(int x,int y,int width,int modeWidth,ProductionView.MachineDetail detail){
        var machine=detail.machine();
        int right=x+width;
        y=settingsLabel(x,y,modeWidth,prod("cpu_allocation"));
        String mode=detail.cpuLimited()?"limited":"automatic";
        dropdown(x,y,modeWidth,"production.cpu_mode",List.of("automatic","limited"),mode,"",s->prod(s),s->{
            productionDrafts.remove("cpu");machineEdit(machine,"cpu_mode","",s);
        });
        y+=21;
        if(!detail.cpuLimited())return y;
        int applyWidth=Math.min(width-79,Math.max(44,font.width(tr("apply"))+12)),editWidth=39;
        int editX=right-applyWidth-editWidth-6;
        y=settingsLabel(x,y,width,prod("cpu_maximum"));
        var edit=field(editX,y,editWidth,prod("cpu_maximum"),productionDrafts.getOrDefault("cpu",String.valueOf(detail.cpuPercent())));
        edit.setMaxLength(3);
        edit.setFilter(text->text.chars().allMatch(Character::isDigit));
        field=edit;
        var slider=button(x,y,editX-x-5,prod("cpu_maximum"),()->setFocused(edit));
        var apply=button(right-applyWidth,y,applyWidth,tr("apply"),()->{
            int percent=ManufacturingCpuSlider.percent(edit.getValue());
            if(percent<1)return;
            productionDrafts.remove("cpu");machineEdit(machine,"cpu_percent","",String.valueOf(percent));
        });
        cpuSlider.bind(slider,edit,detail);
        Consumer<String> changed=text->{
            int percent=ManufacturingCpuSlider.percent(text);
            apply.active=percent>0 && percent!=detail.cpuPercent();
        };
        changed.accept(edit.getValue());
        edit.setResponder(text->{productionDrafts.put("cpu",text);changed.accept(text);});
        y+=23;
        if(detail.effectiveCpu()<0){
            for(var line:font.getSplitter().splitLines(prod("cpu_disconnected"),width,net.minecraft.network.chat.Style.EMPTY)){
                propertyLabel(x,y,line.getString());
                y+=font.lineHeight+2;
            }
            y+=4;
        }
        return y;
    }
    private void titleRename(UUID id,String name,int limit,Consumer<String> save){
        var win=windows.get(app);
        int x=w-(standalone()?35:69)-(win.helpControl==null?0:17);
        if(!id.equals(win.renameTarget)){
            win.renameTarget=id;
            win.renameDraft=null;
        }
        win.renameTitle=name;
        win.renameSave=save;
        if(win.renameDraft!=null){
            win.renameBox=field(19,2,x-22,tr("name"),win.renameDraft);
            win.renameBox.setMaxLength(limit);
            if(app==App.MANUFACTURING)win.renameBox.setHint(Component.literal(prod("default_machine_name")));
            win.renameBox.setResponder(text->win.renameDraft=text);
            numberBoxes.put(new NumberKey(id,-1,app.name()+".title",false),win.renameBox);
        }
        String label=tr(win.renameBox==null?"rename":"apply");
        win.renameButton=button(x,DesktopChrome.TITLE_CONTROL_Y,DesktopChrome.TITLE_CONTROL_WIDTH,label,()->toggleRename(win));
        win.renameButton.setHeight(DesktopChrome.TITLE_CONTROL_HEIGHT);
        buttonTips.put(win.renameButton,label);
        buttonIcons.put(win.renameButton,win.renameBox==null?"rename":"batch_confirm");
    }
    private void toggleRename(Window win){
        if(win.renameBox!=null){finishMachineName(win,true);return;}
        win.renameDraft=win.renameTitle;
        rebuildWidgets();
        if(win.renameBox!=null){
            setFocused(win.renameBox);
            win.renameBox.moveCursorTo(win.renameBox.getValue().length(),false);
            win.renameBox.setHighlightPos(0);
        }
    }
    private void finishMachineName(Window win,boolean save){
        String name=win.renameBox.getValue().strip();
        win.renameDraft=null;
        setFocused(null);
        if(save && !name.equals(win.renameTitle))win.renameSave.accept(name);
        rebuildWidgets();
    }
    private void machineSettings(ProductionView.MachineDetail detail){
        machinePanel.face=null;
        boolean furnace=physicalProduction(detail.machine());
        String back=tr("back");
        int backWidth=Math.max(45,font.width(back)+14);
        button(w-8-backWidth,23,backWidth,back,()->{
            showMachineSettings=false;
            productionPage();
        });
        int available=w-31,columnWidth=Math.min(360,available);
        int x=9+(available-columnWidth)/2;
        int fieldsTop=settingsHeading(x,28,columnWidth-backWidth,prod("machine_settings"));
        if(!localMachine()){
            var machine=detail.machine();
            int bw=font.width(tr("locate"))+16;
            locateButton(w-12-backWidth-bw,23,bw,net.minecraft.core.BlockPos.of(machine.pos()),()->{
                locatingDevice(App.MANUFACTURING,machine.name());
                send(Action.LOCATE,machine.id(),1,"",new byte[0]);
            }).active=net.sprocketgames.mainframe.hardware.wiring.DeviceMarker.inDimension(machine.dimension());
        }
        int y=beginBody(fieldsTop);
        y=machineSettingsFields(x,y,columnWidth,detail);
        endBody(machineTransferSettings(x,y+5,columnWidth,detail,furnace || fabricationMachine()),h-9);
    }
    private int settingsHeading(int x,int y,int width,String text){
        windows.get(app).labels.add(new Label(x,y,fit(text,width),positions.chrome.accent,text));
        return y+font.lineHeight+6;
    }
    private int settingsLabel(int x,int y,int width,String text){
        windows.get(app).labels.add(new Label(x,y,fit(text,width),DesktopPalette.MUTED,text));
        return y+font.lineHeight+2;
    }
    private int machineSettingsFields(int x,int y,int width,ProductionView.MachineDetail detail){
        var machine=detail.machine();
        int right=x+width;
        int modeWidth=(width-8)/2;
        int cardY=y;
        y=manufacturingAllocation(x,y,width,modeWidth,detail);
        if(detail.queue()!=null){
            check(x,y,width,prod("accept_orders"),detail.queue().accepting(),
                    ()->machineEdit(machine,"accept_orders","",Boolean.toString(!detail.queue().accepting())));
            y+=20;
        }
        if(detail.synthesis()!=null){
            var synthesis=detail.synthesis();
            var cards=new java.util.LinkedHashSet<String>();
            cards.add("");
            synthesis.cards().forEach(card->cards.add(card.id()));
            cards.add(synthesis.card());
            int cardX=x+modeWidth+8;
            cardY=settingsLabel(cardX,cardY,right-cardX,prod("card"));
            dropdown(cardX,cardY,right-cardX,"synthesis.card",List.copyOf(cards),synthesis.card(),"",
                    id->synthesisCard(synthesis,id),id->machineEdit(machine,"synthesis_card","",id));
            y=Math.max(y,cardY+22);
            var module=localMachine()?synthesis.modules().stream()
                    .filter(input->input.id().equals("dimensional_transposer")).findFirst().orElse(null):null;
            if(module!=null){
                y=settingsHeading(x,y+3,width,materialName("mainframe:"+module.id()));
                check(x,y,width,prod("synthesis.automatic_input"),module.automaticInput(),
                        ()->machineEdit(machine,"attachment_input",module.id(),Boolean.toString(!module.automaticInput())));
                y+=22;
            }
        }
        return y;
    }
    private int machineTransferSettings(int x,int y,int width,ProductionView.MachineDetail detail,boolean hasInputs){
        var machine=detail.machine();
        int exportWidth=font.width(prod("auto_export"))+16;
        boolean inline=font.width(prod("items_heading"))+8+exportWidth<=width;
        if(inline)settingsHeading(x,y+4,width-exportWidth-8,prod("items_heading"));
        else y=settingsHeading(x,y,width,prod("items_heading"));
        check(inline?x+width-exportWidth:x,y,width,prod("auto_export"),detail.autoExport(),
                ()->machineEdit(machine,"export","",String.valueOf(!detail.autoExport())));
        y+=21;
        if(!detail.faces().isEmpty()){
            var face=selectedSide(detail);
            int sideWidth=(width-8)/2;
            int accessX=x+sideWidth+8;
            int sideY=settingsLabel(x,y,sideWidth,prod("side"));
            Function<ProductionView.Face,StationDropdown.StatusLabel> label=f->new StationDropdown.StatusLabel(
                    prod(f.name().toLowerCase(java.util.Locale.ROOT)),f.configured()?prod("configured"):"",positions.chrome.accent);
            dropdown(x,sideY,sideWidth,"production.side",detail.faces(),face,f->label.apply(f).full(),
                    f->{selectedFace=f.name();rebuildWidgets();},label.apply(face).full(),null,label);
            int accessWidth=x+width-accessX;
            y=settingsLabel(accessX,y,accessWidth,prod("access"));
            dropdown(accessX,y,accessWidth,"production.mode",hasInputs?List.of("INPUT","OUTPUT","BOTH","DISABLED"):List.of("OUTPUT","DISABLED"),
                    face.mode(),"",mode->prod(mode.toLowerCase(java.util.Locale.ROOT)),mode->machineEdit(machine,"face",face.name(),mode));y+=21;
            y=settingsLabel(x,y,width,prod("item_filter"));
            machinePanel.window=windows.get(app);
            machinePanel.owner=machine.id();
            machinePanel.data=detail;
            machinePanel.face=face;
            machinePanel.filterX=x+left-machinePanel.window.x;
            machinePanel.filterY=y;
            return y+21;
        }
        return y;
    }
    private record InventorySlot(Bounds bounds,String job,int index,net.minecraft.world.item.ItemStack stack,String tip,String ghost,int colour,
                                 boolean signature,long count) {
        InventorySlot(Bounds bounds,String job,int index,net.minecraft.world.item.ItemStack stack,String tip,String ghost,int colour){
            this(bounds,job,index,stack,tip,ghost,colour,false,0);
        }
        InventorySlot(Bounds bounds,String job,int index,net.minecraft.world.item.ItemStack stack,String tip){
            this(bounds,job,index,stack,tip,"",0,false,0);
        }
    }
    private List<InventorySlot> visibleInventorySlots(Window win){
        if(win==windows.get(App.SETTINGS)){
            if(!backupPage || view.localSensor()!=null || view.localDisplay()!=null || localMachine())return List.of();
            var disk=floppySlots==null?net.minecraft.world.item.ItemStack.EMPTY:floppySlots.disk();
            return List.of(new InventorySlot(new Bounds(win.x+9,win.y+49,18,18),StationPacket.FLOPPY_SLOT,0,disk,tr("insert_floppy")));
        }
        var slots=new ArrayList<InventorySlot>();
        var table=win.directoryTable;
        var data=productionData();
        var detail=data==null?null:data.detail();
        if(detail!=null && detail.synthesis()!=null){
            boolean current=machineSlots!=null && machineSlots.machine().equals(detail.machine().id());
            win.synthesisSlots.forEach((key,bounds)->{
                var row=current?machineBuffers.get(key):null;
                var buffer=row==null?null:row.input();
                boolean missing=win.synthesisTransposerPanel!=null && key.equals(":calibration")
                        && !moduleInstalled(detail.synthesis(),"dimensional_transposer");
                slots.add(new InventorySlot(new Bounds(win.x+bounds.x,win.y+bounds.y,bounds.w,bounds.h),
                        key,!missing && buffer!=null && localMachine()?buffer.slot():-1,
                        missing || buffer==null?net.minecraft.world.item.ItemStack.EMPTY:buffer.stack(),
                        missing?installAttachmentHint("dimensional_transposer"):prod("synthesis."+key.substring(1)+"_hint"),"",
                        net.sprocketgames.mainframe.hardware.ManufacturingSlotColors.CALIBRATION));
            });
        }
        if(table!=null && detail!=null && detail.synthesis()!=null){
            int x=table.columnCenter("output")-win.tablePan-9;
            if(x>=0 && x+18<=table.width){
                boolean current=machineSlots!=null && machineSlots.machine().equals(detail.machine().id());
                for(int i=0;i<table.visibleRows;i++){
                    int rowY=DesktopTable.HEADER+i*table.rowHeight;
                    var job=win.synthesisRows.get(table.row(0,rowY,win.offset));
                    if(job==null)continue;
                    var buffers=current?machineBuffers.get(job.id()):null;
                    var out=buffers==null?null:buffers.output();
                    slots.add(new InventorySlot(new Bounds(win.x+win.tableX+x,win.y+win.tableY+rowY+(table.rowHeight-18)/2,18,18),
                            job.id(),out==null || !localMachine()?-1:out.slot(),
                            out==null?net.minecraft.world.item.ItemStack.EMPTY:out.stack(),
                            "","",
                            net.sprocketgames.mainframe.hardware.ManufacturingSlotColors.OUTPUT));
                }
            }
        }
        if(table!=null && detail!=null && !win.machineRows.isEmpty()){
            boolean hasBuffers=machineSlots!=null && machineSlots.machine().equals(detail.machine().id());
            for(int i=0;i<table.visibleRows();i++){
                int y=DesktopTable.HEADER+i*table.rowHeight;
                var job=win.machineRows.get(table.row(0,y,win.offset));
                if(job==null)continue;
                var buffers=hasBuffers?machineBuffers.get(job.id()):null;
                int top=win.y+win.tableY+y+(table.rowHeight-18)/2;
                if(fabricationMachine()){
                    int middle=table.columnCenter("ingredients")-win.tablePan;
                    for(int index=0;index<3;index++){
                        int x=middle-27+18*index;
                        if(x<0 || x+18>table.width)continue;
                        var buffer=buffers==null?null:index==0?buffers.input():
                                buffers.extraInputs().size()>=index?buffers.extraInputs().get(index-1):null;
                        var ingredient=index<job.ingredients().size()?job.ingredients().get(index):null;
                        var stack=buffer==null?net.minecraft.world.item.ItemStack.EMPTY:buffer.stack();
                        String tip=ingredient==null?prod("fabrication_unused_slot"):
                                prod("fabrication_ingredient",number(ingredient.count()),materialName(ingredient.item()));
                        slots.add(new InventorySlot(new Bounds(win.x+win.tableX+x,top,18,18),job.id(),
                                buffer==null || ingredient==null && stack.isEmpty()?-1:buffer.slot(),
                                stack,tip,ingredient==null?"":ingredient.item(),net.sprocketgames.mainframe.hardware.ManufacturingSlotColors.INPUT));
                    }
                }
                for(var column:List.of("input","output")){
                    int center=table.columnCenter(column);
                    if(center<0)continue;
                    int x=center-win.tablePan-9;
                    if(x<0 || x+18>table.width)continue;
                    boolean input=column.equals("input");
                    var buffer=buffers==null?null:input?buffers.input():buffers.output();
                    slots.add(new InventorySlot(new Bounds(win.x+win.tableX+x,top,18,18),job.id(),buffer==null?-1:buffer.slot(),
                            buffer==null?net.minecraft.world.item.ItemStack.EMPTY:buffer.stack(),
                            input?prod(localMachine()?"input_slot":"inventory_read_only"):"","",input?net.sprocketgames.mainframe.hardware.ManufacturingSlotColors.INPUT:net.sprocketgames.mainframe.hardware.ManufacturingSlotColors.OUTPUT,false,0));
                }
            }
        }
        if(machinePanel.current(win))slots.addAll(machinePanel.slots);
        // Supply hit testing must also work between a window refresh and its next rendered frame.
        if(localMachine() && detail!=null && !detail.collectionPending() && (detail.synthesis()==null || biologicalWindow()) && win.furnaceLayout!=null){
            for(int i=0;i<16;i++){
                String key=net.sprocketgames.mainframe.manufacturing.MachineInventory.SUPPLY_SLOT+i;
                var row=machineBuffers.get(key);if(row==null)continue;
                var b=win.furnaceLayout.supplySlot(i);
                slots.add(new InventorySlot(new Bounds(win.x+b.x,win.y+b.y,b.w,b.h),net.sprocketgames.mainframe.manufacturing.MachineInventory.SUPPLY_SLOT,row.input().slot(),
                        row.input().stack(),prod("supply_slot"),"",net.sprocketgames.mainframe.hardware.ManufacturingSlotColors.INPUT));
            }
        }
        return slots;
    }
    private static final class InventoryGesture {
        final App app;
        final UUID machine;
        final int button;
        final boolean shift;
        final java.util.Set<Integer> gesture=new java.util.LinkedHashSet<>();
        String job;
        int buffer;

        InventoryGesture(App app,UUID machine,String job,int buffer,int button,boolean shift){
            this.app=app;this.machine=machine;this.job=job;this.buffer=buffer;
            this.button=button;this.shift=shift;
        }
    }
    private InventoryGesture furnaceGesture;


    private Bounds furnaceIntake(Window win){
        int center=win.inlineJobs?win.tableX+win.directoryTable.columnCenter("input")-win.tablePan:win.width/2;
        return win.furnaceLayout.intake(center);
    }
    private static boolean physicalProduction(ProductionView.Machine machine){
        return machine.type().equals("induction_furnace") || machine.type().equals("mineral_extractor");
    }
    private String batchDescription(ProductionView.Job job){
        String text=prod("recovery_batch",number(job.batchInput()),materialName(job.input()),
                number(job.batchOutput()),materialName(job.item()));
        return job.reagentCount()>0?text+" · "+prod("recovery_reagent",number(job.reagentCount()),materialName(job.reagent())):text;
    }
    private String fabricationRequirements(List<ProductionView.Ingredient> ingredients){
        return ingredients.stream().map(i->prod("fabrication_ingredient",number(i.count()),materialName(i.item())))
                .collect(java.util.stream.Collectors.joining("\n"));
    }
    private String fabricationTip(ProductionView.Job job){
        if(job.ingredients().isEmpty())return prod("fabrication_recipe_missing");
        var notes=new ArrayList<String>();
        if(job.status().equals("Missing input"))
            for(var ingredient:job.ingredients())
                if(ingredient.missing()>0)notes.add(prod("fabrication_missing",number(ingredient.missing()),materialName(ingredient.item())));
        notes.add(fabricationRequirements(job.ingredients()));
        notes.add(prod("fabrication_result",number(job.batchOutput()),materialName(job.item())));
        notes.add(prod("fabrication_work",number(job.goal())));
        return String.join("\n",notes);
    }
    private Bounds reagentSlot(Window win){
        if(machinePanel.current(win))return new Bounds(235,win.furnaceLayout.inventoryY()+59,16,16);
        var panel=win.furnaceLayout.attachmentPanel(0,1);
        int cell=FurnaceLayout.CELL;
        return new Bounds(panel.x+(panel.w-cell)/2,panel.y+(panel.h-cell)/2,cell,cell);
    }
    private void paintRecoveryIntake(Paint p,Window win,int mx,int my,boolean active){
        var layout=win.furnaceLayout;
        var intake=furnaceIntake(win);
        int x=win.x,y=win.y;
        surface(p,"inset",x+8,y+layout.intakeTop(),win.width-16,layout.intakeHeight(),DesktopPalette.CONTROL);
        int labelWidth=Math.max(6,intake.x-16);
        p.text(fit(prod("new_material"),labelWidth),x+13,y+layout.intakeTop()+8,positions.chrome.accent);
        var slot=new Bounds(x+intake.x,y+intake.y,intake.w,intake.h);
        paintSlot(p,slot,net.minecraft.world.item.ItemStack.EMPTY,active && slot.contains(mx,my),net.sprocketgames.mainframe.hardware.ManufacturingSlotColors.INPUT);
        var preview=acceptedInputPreview();
        if(preview!=null){
            p.resource(preview,slot.x+1,slot.y+1);
            p.rect(slot.x+1,slot.y+1,16,16,0x80435458);
        }
        p.text("+",slot.x+(slot.w-font.width("+"))/2,slot.y+4,DesktopPalette.MUTED);
        int hintX=intake.x+intake.w+7;
        int hintWidth=Math.max(1,win.width-hintX-10);
        float hintScale=hintWidth<145?.85f:1f;
        var hint=font.split(Component.literal(physicalIntakeHint()),Math.max(1,(int)(hintWidth/hintScale)));
        hintScale=Math.min(hintScale,(layout.intakeHeight()-4)/(float)Math.max(1,hint.size()*font.lineHeight));
        int hintY=y+layout.intakeTop()+Math.max(2,(int)((layout.intakeHeight()-hint.size()*font.lineHeight*hintScale)/2));
        p.clip(x+hintX,y+layout.intakeTop()+2,hintWidth,layout.intakeHeight()-4);
        p.canvas(x+hintX,hintY,hintScale);
        int lineY=0;
        for(var line:hint){p.nodeText(line,0,lineY,DesktopPalette.MUTED);lineY+=font.lineHeight;}
        p.endCanvas();p.unclip();
    }
    private void paintFurnaceInventory(Paint p,Window win,int mx,int my){
        var layout=win.furnaceLayout;
        var theme=positions.chrome;
        int x=win.x,y=win.y;
        boolean active=app==focused && confirmation==null && dropdownMenu==null && !launcher;
        if(!machinePanel.current(win)){
        if(app==App.MANUFACTURING && !unifiedSynthesisWindow() && !fabricationMachine())paintRecoveryIntake(p,win,mx,my,active);
        p.rect(x+8,y+layout.divider(),win.width-16,1,0xff43595b);
        if(app==App.MANUFACTURING && (!unifiedSynthesisWindow() || biologicalWindow())){
            paintManufacturingGuidance(p,win,layout);
        }else if(app==App.MANUFACTURING){
            paintSynthesisGuidance(p,win,layout);
        }
        String inventory=prod("inventory");
        p.text(inventory,x+(win.width-font.width(inventory))/2,y+layout.inventoryY()-11,theme.accent);
        }
        var carried=minecraft.player.getInventory();
        for(int i=0;i<36;i++){
            var b=layout.slot(i);
            var bounds=new Bounds(x+b.x,y+b.y,b.w,b.h);
            paintSlot(p,bounds,carried.getItem(i),active && (bounds.contains(mx,my) ||
                    furnaceGesture!=null && furnaceGesture.app==app && furnaceGesture.gesture.contains(i+1)));
        }
    }
    private void paintManufacturingGuidance(Paint p,Window win,FurnaceLayout layout){
        int x=win.x,y=win.y;
        var theme=positions.chrome;
        var reagent=reagentInventorySlot(win);
        var supplyPanel=layout.attachmentPanel(1,2);
        paintAttachmentPanel(p,supplyPanel,prod("supply_inventory"));
        for(int i=0;i<16;i++){
            var row=machineBuffers.get(net.sprocketgames.mainframe.manufacturing.MachineInventory.SUPPLY_SLOT+i);
            var slot=layout.supplySlot(i);
            paintSlot(p,new Bounds(x+slot.x,y+slot.y,slot.w,slot.h),
                    row==null?net.minecraft.world.item.ItemStack.EMPTY:row.input().stack(),false,
                    net.sprocketgames.mainframe.hardware.ManufacturingSlotColors.INPUT);
        }
        if(reagent!=null){
            var panel=layout.attachmentPanel(0,1);
            paintAttachmentPanel(p,panel,prod("injector"),reagent.index>=0);
            paintAttachmentSlot(p,reagent,false,ManufacturingSlotColors.REAGENT);
            if(reagent.index>=0 && reagent.stack.isEmpty()){
                var absolute=reagent.bounds;
                var ghost=DesktopResource.lookup("item",isExtractor()?"mainframe:cinder_salts":"mainframe:mineral_flux");
                if(ghost!=null){
                    p.resource(ghost,absolute.x+1,absolute.y+1);
                    // Composite over the item layer on both GUI renderers.
                    p.layer();
                    p.rect(absolute.x+1,absolute.y+1,16,16,0xab172428);
                }
            }
        }
    }
    private void paintSynthesisGuidance(Paint p,Window win,FurnaceLayout layout){
        int x=win.x,y=win.y;
        var theme=positions.chrome;
        int guideWidth=layout.guidanceWidth();
        int guideY=y+layout.inventoryY()-11;
        float scale=FurnaceLayout.guidanceScale(win.width);
        int textWidth=Math.max(1,(int)(guideWidth/scale));
        p.clip(x+9,guideY,guideWidth,Math.max(0,y+layout.height()-7-guideY));
        p.canvas(x+9,guideY,scale);
        int lineY=0;
        for(var line:font.split(Component.literal(prod("synthesis.material_production")),textWidth)){
            p.nodeText(line,0,lineY,theme.accent);lineY+=font.lineHeight+2;
        }
        lineY+=3;
        for(var line:font.split(Component.literal(prod("synthesis.material_production_hint")),textWidth)){
            p.nodeText(line,0,lineY,DesktopPalette.MUTED);lineY+=font.lineHeight+2;
        }
        p.endCanvas();p.unclip();
    }
    private void paintAttachmentPanel(Paint p,Bounds panel,String name){
        paintAttachmentPanel(p,panel,name,true);
    }
    private void paintAttachmentPanel(Paint p,Bounds panel,String name,boolean enabled){
        surface(p,"inset",left+panel.x,top+panel.y,panel.w,panel.h,DesktopPalette.CONTROL);
        String title=fit(name,panel.w);
        p.text(title,left+panel.x+(panel.w-font.width(title))/2,top+panel.y-11,enabled?positions.chrome.accent:DesktopPalette.MUTED);
    }
    private boolean furnaceInventoryDown(Window win,double x,double y,int button,boolean shift){
        if(win.furnaceLayout==null)return false;
        boolean intake=!machinePanel.current(win) && app==App.MANUFACTURING && !unifiedSynthesisWindow() && !fabricationMachine() && furnaceIntake(win).contains(x-win.x,y-win.y);
        int target=intake?0:win.furnaceLayout.target(x-win.x,y-win.y);
        if(target<0)return false;
        if(button<=1 && (app==App.SETTINGS?floppySlots!=null:machineSlots!=null))
            startFurnaceGesture(app==App.SETTINGS?StationPacket.FLOPPY_SLOT:StationPacket.FURNACE_INTAKE,
                    0,target,button,shift && target!=0);
        return true;
    }
    private String physicalIntakeHint(){
        return prod("compatible_intake");
    }
    private boolean isExtractor(){
        var data=productionData();
        return data!=null && data.detail()!=null && data.detail().machine().type().equals("mineral_extractor");
    }
    private DesktopResource acceptedInputPreview(){
        var data=productionData();
        if(data==null || data.detail()==null || minecraft.level==null)return null;
        var inputs=data.detail().acceptedInputs();
        if(inputs==null || inputs.isEmpty())return null;
        return DesktopResource.lookup("item",inputs.get(Math.floorMod(minecraft.level.getGameTime()/10,inputs.size())));
    }
    private void startFurnaceGesture(String job,int buffer,int target,int button,boolean shift){
        UUID machine=app==App.SETTINGS?view.computerId():machineSlots.machine();
        furnaceGesture=new InventoryGesture(app,machine,job,buffer,button,shift);
        furnaceGesture.gesture.add(target);
        setFocused(null);
    }
    private void finishFurnaceGesture(){
        var gesture=furnaceGesture;
        furnaceGesture=null;
        var targets=List.copyOf(gesture.gesture);
        var action=gesture.shift?StationPacket.InventoryAction.QUICK_MOVE:targets.size()>1?
                StationPacket.InventoryAction.DRAG:StationPacket.InventoryAction.PICKUP;
        transmitInventory(new StationPacket.InventoryClick(session(),gesture.machine,gesture.job,gesture.buffer,
                action,gesture.button,targets));
    }


    private InventorySlot inventorySlotAt(Window win,double x,double y){
        if(win==null)return null;
        var reagent=reagentInventorySlot(win);
        if(reagent!=null && reagent.bounds.contains(x,y))return reagent;
        return visibleInventorySlots(win).stream().filter(slot->slot.bounds.contains(x,y)).findFirst().orElse(null);
    }
    private InventorySlot reagentInventorySlot(Window win){
        if(win!=windows.get(App.MANUFACTURING) || win.furnaceLayout==null || unifiedSynthesisWindow())return null;
        var key=net.sprocketgames.mainframe.manufacturing.MachineInventory.REAGENT_SLOT;
        var row=machineBuffers.get(key);
        var production=productionData();
        var detail=production==null?null:production.detail();
        if(row==null && (detail==null || !physicalProduction(detail.machine()) || detail.collectionPending()))return null;
        var bounds=reagentSlot(win);
        return new InventorySlot(new Bounds(win.x+bounds.x,win.y+bounds.y,bounds.w,bounds.h),
                key,row==null?-1:row.input().slot(),row==null?net.minecraft.world.item.ItemStack.EMPTY:row.input().stack(),
                row==null?installAttachmentHint("reagent_injector"):prod(isExtractor()?"extraction_injector_hint":"injector_hint"));
    }
    private static String installAttachmentHint(String id){
        return Component.translatableWithFallback("mainframe.production.install_attachment",
                "Install a %s to use this socket.",materialName("mainframe:"+id)).getString();
    }
    private void paintAttachmentSlot(Paint p,InventorySlot slot,boolean highlight,int colour){
        boolean enabled=slot.index>=0;
        paintSlot(p,slot.bounds,slot.stack,enabled && highlight,enabled?colour:0);
        if(!enabled)p.rect(slot.bounds.x,slot.bounds.y,slot.bounds.w,slot.bounds.h,0x55202b30);
    }
    private void paintSlot(Paint p,Bounds b,net.minecraft.world.item.ItemStack stack,boolean highlight){
        paintSlot(p,b,stack,highlight,0);
    }
    private void paintSlot(Paint p,Bounds b,net.minecraft.world.item.ItemStack stack,boolean highlight,int colour){
        surface(p,"inset",b.x,b.y,b.w,b.h,DesktopPalette.FIELD);
        if(colour!=0){p.rect(b.x,b.y,b.w,1,colour);p.rect(b.x,b.y+b.h-1,b.w,1,colour);p.rect(b.x,b.y,1,b.h,colour);p.rect(b.x+b.w-1,b.y,1,b.h,colour);}
        if(highlight)p.rect(b.x+1,b.y+1,b.w-2,b.h-2,0x354ac1b3);
        if(!stack.isEmpty()){
            if(b.w<18 && b.w==b.h){
                p.transform(b.x+1,b.y+1,(b.w-2)/16f,(b.h-2)/16f);
                p.itemStack(stack,0,0);
                p.endCanvas();
            }else p.itemStack(stack,b.x+1,b.y+1);
        }
    }
    private void paintInventorySlots(Paint p,Window win){
        for(var slot:visibleInventorySlots(win)){
            if(!machinePanel.current(win) && slot.job.equals(net.sprocketgames.mainframe.manufacturing.MachineInventory.SUPPLY_SLOT))continue;
            boolean highlight=app==focused && confirmation==null && openDropdown==null
                    && slot.bounds.contains(chartMouseX,chartMouseY);
            if(win.synthesisTransposerPanel!=null && slot.job.equals(":calibration"))
                paintAttachmentSlot(p,slot,highlight,slot.colour);
            else paintSlot(p,slot.bounds,slot.stack,highlight,slot.colour);
            if(slot.job.isEmpty() && slot.colour==ManufacturingSlotColors.OUTPUT){
                int x=slot.bounds.x+4,y=slot.bounds.y+4;
                for(int j=0;j<5;j++)p.rect(x+j,y+j,10-j*2,1,0xff50696a);
                p.rect(x+4,y+5,2,5,0xff50696a);
            }
            if(slot.signature){
                var resource=DesktopResource.lookup("item",slot.ghost);
                if(resource!=null)p.signature(resource,slot.bounds.x+1,slot.bounds.y+1);
                p.layer();
                String count=slot.count>999?"999+":number(slot.count);
                p.text(count,slot.bounds.x+slot.bounds.w-2-font.width(count),slot.bounds.y+slot.bounds.h-9,0xffffffff);
            }
            if(!slot.signature && slot.stack.isEmpty() && !slot.ghost.isEmpty()){
                var preview=DesktopResource.lookup("item",slot.ghost);
                if(preview!=null){
                    int x=slot.bounds.x+1,y=slot.bounds.y+1;
                    p.resource(preview,x,y);
                    p.layer();
                    p.rect(x,y,16,16,0xab172428);
                    if(slot.count>0){
                        p.layer();
                        String count=slot.count>999?"999+":number(slot.count);
                        p.text(count,x+16-font.width(count),y+8,0xffffffff);
                    }
                }
            }
        }
    }
    private boolean inventoryClick(Window win,double x,double y,int button,boolean shift){
        var slot=inventorySlotAt(win,x,y);
        if(slot==null)return false;
        if(button==1 && machinePanel.current(win) && !fabricationMachine() && !unifiedSynthesisWindow()
                && slot.colour==ManufacturingSlotColors.OUTPUT && slot.stack.isEmpty() && inventoryCarried().isEmpty()
                && machinePanel.data.jobs().stream().anyMatch(job->job.pinned() && job.id().equals(slot.job))){
            machinePanel.edit("pin",slot.job,"false");
            return true;
        }
        if(button<=1 && slot.index>=0 && win.furnaceLayout!=null &&
                (app==App.SETTINGS?floppySlots!=null:localMachine() && machineSlots!=null)){
            if(slot.job.equals(MachineInventory.EMPTY_LANE)){
                if(!inventoryCarried().isEmpty())transmitInventory(new StationPacket.InventoryClick(session(),machineSlots.machine(),
                        slot.job,slot.index,StationPacket.InventoryAction.PICKUP,button,List.of(0)));
            }else startFurnaceGesture(slot.job,slot.index,
                    slot.job.equals(MachineInventory.SUPPLY_SLOT)?37+slot.index-1024:0,button,shift);
        }
        return true;
    }

    private void openPlatters(){
        App origin=app;
        if(platterOrigin!=null)leavePlatters();
        var win=windows.get(origin);
        platterOrigin=origin;
        platterReturnOffset=win.offset;
        platterReturnPan=win.tablePan;
        win.offset=0;
        win.tablePan=0;
        requestPlatters(0);
        rebuildWidgets();
    }
    private void leavePlatters(){
        var win=windows.get(platterOrigin);
        if(win!=null){
            win.offset=platterReturnOffset;
            win.tablePan=platterReturnPan;
        }
        platterOrigin=null;
        if(materialOpen){materialOpen=false;production("materials","close","","",null,0);}
        openDropdown=null;
    }
    private void requestPlatters(int offset){
        lastPlatterRequest=age;
        production("platters","page","","",selectedPlatter,offset);
    }
    private void refreshPlatters(){
        var data=productionData();
        if(data==null || data.platters()==null || age-lastPlatterRequest<4)return;
        var page=data.platters();
        if(materialOpen){
            var material=page.material();
            if(material==null || !java.util.Objects.equals(material.platter(),materialDisk))return;
            int offset=requestedOffset(windows.get(platterOrigin),material.start(),material.rows().size(),material.total());
            if(offset>=0)requestMaterial(offset);
            return;
        }
        int offset=requestedOffset(windows.get(platterOrigin),page.start(),page.rows().size(),page.total());
        if(offset>=0)requestPlatters(offset);
    }
    static String platterClearKey(boolean mining){return mining?"clear_signatures":"clear_data";}
    private void platters(){
        var win=windows.get(app);
        var data=productionData();
        var page=data==null?null:data.platters();
        if(materialOpen){materialTable(page==null?null:page.material());return;}
        productionHeader(prod("platters"),()->{leavePlatters();rebuildWidgets();});
        String viewAll=prod("view_all_signatures");
        button(8,43,font.width(viewAll)+14,viewAll,()->openMaterial(null));
        int y=64;
        if(page!=null && page.storage()!=null){
            var storage=page.storage();
            var totals=new ArrayList<String>();
            for(var assignment:net.sprocketgames.mainframe.core.StorageUsage.Assignment.values()){
                var allocation=storage.allocation(assignment);
                String used=memory(allocation.usedMb())+" / "+memory(allocation.capacityMb());
                if(!storage.complete())used=allocation.platters()==0?tr("unavailable"):hw("storage.accessible_only",used);
                totals.add(assignmentLabel(assignment)+" "+used);
            }
            y=paragraph(y,String.join(" · ",totals));
            if(!storage.complete())y=paragraph(y,hw("storage.partial"));
        }
        var note=font.getSplitter().splitLines(prod("platter_explanation"),w-18,net.minecraft.network.chat.Style.EMPTY);
        int noteY=h-29-note.size()*(font.lineHeight+2);
        int lineY=noteY;
        for(var line:note){
            win.labels.add(new Label(8,lineY,line.getString(),DesktopPalette.MUTED));
            lineY+=font.lineHeight+2;
        }
        win.dividers.add(h-28);
        var list=page==null?List.<ProductionView.Platter>of():page.rows();
        var selected=list.stream().filter(p->p.id().equals(selectedPlatter)).findFirst().orElse(null);
        if(selected==null && page!=null && page.selected()!=null && page.selected().id().equals(selectedPlatter))
            selected=page.selected();
        final var platter=selected;

        int assignmentWidth=Math.max(font.width(tr("library.assignment")),
                java.util.Arrays.stream(net.sprocketgames.mainframe.core.StorageUsage.Assignment.values())
                        .mapToInt(assignment->font.width(assignmentLabel(assignment))).max().orElse(0))+24;
        var columns=List.of(
                new DesktopTable.Column("device",tr("library.device"),42,false),
                new DesktopTable.Column("assignment",tr("library.assignment"),assignmentWidth,false),
                new DesktopTable.Column("used",tr("library.used"),42,true),
                new DesktopTable.Column("capacity",tr("library.capacity"),47,true));
        var rows=new ArrayList<DesktopTable.Row<UUID>>();
        for(var disk:list){
            var icon=DesktopResource.lookup("item","mainframe:drive_platter");
            rows.add(new DesktopTable.Row<>(disk.id(),List.of(disk.name(),"",memory(disk.used()),memory(disk.capacity())),
                    14,"",DesktopPalette.TEXT,disk.name()+" · "+locationText(disk.pos()),icon));
        }
        int first=page==null?0:page.start(), count=page==null?0:page.total();
        int rowHeight=20;
        var table=new DesktopTable<>(font,w-16,Math.max(DesktopTable.HEADER,noteY-y-4),columns,rows,
                "device",first,count,Integer.MAX_VALUE,rowHeight,9,true);
        win.directoryTable=table;
        win.tableX=8;
        win.tableY=y;
        win.tableSelection=selectedPlatter;
        win.listTop=y+DesktopTable.HEADER;
        win.listRows=table.visibleRows;
        win.listMax=table.verticalMax();
        win.offset=Math.clamp(win.offset,0,win.listMax);
        for(int row=0;row<table.visibleRows;row++){
            int index=win.offset+row-first;
            if(index<0 || index>=list.size())continue;
            var disk=list.get(index);
            int x=8+table.columnStart(1);
            int bw=table.columnStart(2)-table.columnStart(1);
            var choice=dropdown(x+2,win.listTop+row*rowHeight+2,bw-4,"platter."+disk.id(),List.of(net.sprocketgames.mainframe.core.StorageUsage.Assignment.values()),
                    disk.assignment(),"",b->prod(b.label()),
                    b->{if(b!=disk.assignment())production("platters",b.id(),"","",disk.id(),0);});
            if(choice!=null && disk.used()>0){
                choice.active=false;
                buttonTips.put(choice,prod("partition_busy"));
            }
        }
        if(count==0 && win.listTop+font.lineHeight<noteY)
            propertyLabel(11,win.listTop+4,prod(page==null?"searching":"no_platters"));
        int locateWidth=font.width(tr("locate"))+16;
        var locate=platter==null?button(8,h-23,locateWidth,tr("locate"),()->{}):
                locateButton(8,h-23,locateWidth,net.minecraft.core.BlockPos.of(platter.pos()),
                        ()->production("platters","locate","","",platter.id(),0));
        locate.active=platter!=null;
        boolean mining=platter!=null && platter.mining();
        boolean signatures=mining || platter!=null && platter.assignment()==net.sprocketgames.mainframe.core.StorageUsage.Assignment.BIOLOGICAL;
        if(signatures)button(12+locateWidth,h-23,font.width(prod("platter_contents"))+14,prod("platter_contents"),
                ()->openMaterial(platter.id()));
        rightAction(ActionTone.DELETE,h-23,signatures?prod(platterClearKey(true)):tr(platterClearKey(false)),()->{
            if(platter!=null && platter.used()>0)
                confirm(ActionTone.DELETE,"production.clear",prod(signatures?"clear_signatures_title":"clear_readings_title"),
                        prod(signatures?"clear_signatures_message":"clear_readings_message"),
                        ()->production("platters","clear","","",platter.id(),0));
        }).active=platter!=null && platter.used()>0;
    }
    private boolean materialOpen;
    private UUID materialDisk,materialDestination;
    private Signature selectedMaterial;
    private String materialQuantity="";

    private void openMaterial(UUID disk){
        materialOpen=true;materialDisk=disk;selectedMaterial=null;materialDestination=null;materialQuantity="";
        windows.get(app).offset=0;windows.get(app).tablePan=0;
        requestMaterial(0);rebuildWidgets();
    }
    private void requestMaterial(int offset){
        lastPlatterRequest=age;
        production("materials","page",selectedMaterial==null?"":selectedMaterial.id(),
                selectedMaterial==null?"":selectedMaterial.kind().name(),materialDisk,offset);
    }
    private void closeMaterial(){
        materialOpen=false;windows.get(app).offset=0;windows.get(app).tablePan=0;
        production("materials","close","","",null,0);
        requestPlatters(0);rebuildWidgets();
    }
    private void materialTable(ProductionView.MaterialPage page){
        if(page!=null && !java.util.Objects.equals(page.platter(),materialDisk))page=null;
        productionHeader(materialDisk==null?prod("material_data"):page==null?prod("platter_contents"):page.name(),this::closeMaterial);
        if(page==null){propertyLabel(8,47,prod("searching"));return;}
        var rows=new ArrayList<DesktopTable.Row<Signature>>();
        ProductionView.MaterialRow selected=null;
        for(var row:page.rows()){
            var signature=row.signature();
            if(signature.equals(selectedMaterial))selected=row;
            String kind=prod("signature_"+signature.kind().name().toLowerCase(java.util.Locale.ROOT));
            var icon=signature.kind()==MaterialDataStorage.Kind.FAMILY?familySprite(signature.id(),0):null;
            rows.add(new DesktopTable.Row<>(signature,List.of(materialSignatureName(row),kind,number(row.quantity()),memory(row.used())),
                    icon==null?16:0,"",DesktopPalette.TEXT,signature.id(),
                    icon==null?DesktopResource.lookup("item",row.icon()):null,
                    signature.kind()!=MaterialDataStorage.Kind.FAMILY,-1,null,false,icon));
        }
        if(selected==null && selectedMaterial!=null && selectedMaterial.equals(page.requestedSelection())){
            selected=page.selected();
            if(selected==null){selectedMaterial=null;materialQuantity="";}
        }
        buildDirectoryTable(45,materialDisk==null?h-5:h-53,List.of("signature","signature_type","quantity","used"),
                List.of(89,43,48,43),rows,"signature",page.start(),page.total(),ProductionView.Choices.LIMIT);
        windows.get(app).tableSelection=selectedMaterial;
        if(rows.isEmpty())propertyLabel(8,67,prod("no_signatures"));
        if(materialDisk!=null)materialControls(page,selected);
    }

    private String materialSignatureName(ProductionView.MaterialRow row){
        if(row.signature().id().contains(":bio_family/"))return familyTitle(row.signature().id());
        return row.name().isEmpty()?materialName(row.icon()):row.name();
    }

    private void materialControls(ProductionView.MaterialPage page,ProductionView.MaterialRow selected){
        var choices=new java.util.LinkedHashMap<UUID,String>();
        choices.put(StationPacket.EMPTY,prod("choose_platter"));
        for(var disk:page.disks())if(!disk.id().equals(materialDisk))choices.put(disk.id(),disk.name());
        var destination=choices.containsKey(materialDestination)?materialDestination:StationPacket.EMPTY;
        String allText=prod("all_signatures"),moveText=prod("move_stock"),deleteText=prod("delete_stock");
        int y=h-23,gap=4,quantityWidth=42;
        int allWidth=font.width(allText)+10,moveWidth=font.width(moveText)+12,deleteWidth=font.width(deleteText)+12;
        int destinationWidth=Math.min(150,w-16-4*gap-quantityWidth-allWidth-moveWidth-deleteWidth);
        int quantityX=8+destinationWidth+gap,allX=quantityX+quantityWidth+gap;
        int moveX=allX+allWidth+gap,deleteX=moveX+moveWidth+gap;
        String summary=selected==null?prod("select_signature"):prod("selected_signature",materialSignatureName(selected),number(selected.quantity()));
        propertyLabel(8,y-26,fit(summary,w-16));
        propertyLabel(quantityX,y-12,prod("quantity"));
        dropdown(8,y,destinationWidth,"material.destination",List.copyOf(choices.keySet()),destination,"",choices::get,
                id->{materialDestination=id;rebuildWidgets();});
        var quantity=field(quantityX,y,quantityWidth,allText,materialQuantity);
        field=quantity;quantity.setHint(Component.literal(allText));quantity.setMaxLength(4);
        quantity.setFilter(value->value.chars().allMatch(c->c>='0' && c<='9'));
        quantity.setEditable(selected!=null);
        var all=button(allX,y,allWidth,allText,()->quantity.setValue(""));
        all.active=selected!=null;
        var source=materialDisk;
        var move=button(moveX,y,moveWidth,moveText,()->{
            int amount=materialAmount(selected,materialQuantity);
            if(amount>=0 && !StationPacket.EMPTY.equals(destination))
                sendMaterial("move",source,selected.signature(),amount,destination);
        });
        var delete=button(ActionTone.DELETE,deleteX,y,deleteWidth,deleteText,()->{
            int amount=materialAmount(selected,materialQuantity);
            if(amount>=0)confirm(ActionTone.DELETE,"production.delete_stock",prod("delete_signature_title"),
                    materialSignatureName(selected)+" · "+(amount==0?allText:number(amount)),
                    ()->sendMaterial("delete",source,selected.signature(),amount,null));
        });
        Consumer<String> update=value->{
            materialQuantity=value;
            boolean valid=materialAmount(selected,value)>=0;
            move.active=valid && !StationPacket.EMPTY.equals(destination);
            delete.active=valid;
        };
        update.accept(materialQuantity);
        quantity.setResponder(update);
    }

    private static int materialAmount(ProductionView.MaterialRow selected,String value){
        if(selected==null || selected.quantity()<=0)return -1;
        if(value.isEmpty())return 0;
        try{
            int amount=Integer.parseInt(value);
            return amount>0 && amount<=selected.quantity()?amount:-1;
        }catch(NumberFormatException invalid){return -1;}
    }

    private void sendMaterial(String action,UUID source,Signature signature,int amount,UUID destination){
        production("materials",action,signature.id(),signature.kind()+","+amount
                +(destination==null?"":","+destination),source,0);
    }
    private int biologyPage, chamberPage;
    private double chamberYaw=.62;
    private boolean chamberPreview;
    private final ChamberPreview chamberModel=new ChamberPreview();
    private long chamberSelection=Long.MIN_VALUE;
    private String organismQuery="";
    private static String bioText(String key,Object... args){
        return Component.translatable("mainframe.bio."+key,args).getString();
    }
    private static String familyTitle(String id){
        return id.isEmpty()?bioText("choose"):Component.translatable("mainframe.family."+id.replace(':','.').replace('/','.')).getString();
    }
    private static String organismTitle(String id){
        return Component.translatable(id.replace(':','.').replace('/','.')).getString();
    }
    private final OrderPanel orderPanel=new OrderPanel();
    void receiveOrders(OrderChannel.Update update){orderPanel.receive(update);}

    private final class OrderPanel extends OrderBrowser {
        private Button visorPin;

        private boolean canToggleVisorPin(){
            var order=detail();
            return order!=null && (order.pinned() ||
                    net.sprocketgames.mainframe.wear.VisorClient.chargedVisor());
        }
        private static final int GOOD=0xff99e59a;
        private int x,right;
        private Window window(){return windows.get(App.ORDERS);}
        @Override UUID ticket(){return session();}
        @Override void refresh(boolean reset){
            if(window()==null)return;
            if(reset)window().offset=0;
            rebuildWidgets();
        }
        private record Cell(Orders.Entry entry,boolean selected){}
        private record Line(String label,String quantity,String state,DesktopResource icon,boolean header,boolean expanded){}
        private final java.util.Set<Button> orderTabs=new java.util.HashSet<>();
        private final Map<Button,Cell> cells=new java.util.IdentityHashMap<>();
        private final Map<Button,Line> lines=new java.util.IdentityHashMap<>();
        private final java.util.Set<ResourceIcon> intermediates=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        private final Map<ResourceIcon,String> inputCounts=new java.util.IdentityHashMap<>();
        private HoverItem hoverItem(double mx,double my){
            var win=window();
            for(var icon:win.resources){
                var area=new Bounds(win.x+icon.x,win.y+icon.y,16,16);
                if(area.contains(mx,my))return new HoverItem(icon.resource.stack(),area);
            }
            for(var widget:win.widgets){
                if(!(widget instanceof Button b) || !b.isMouseOver(mx,my))continue;
                var line=lines.get(b);
                var cell=cells.get(b);
                var resource=cell!=null?DesktopResource.lookup("item",cell.entry.item()):line==null?null:line.icon;
                if(resource!=null)return new HoverItem(resource.stack(),new Bounds(b.getX(),b.getY(),b.getWidth(),b.getHeight()));
            }
            return null;
        }
        private int stride;
        private String availabilityLabel(ProductFilter choice){
            if(choice==ProductFilter.ALL)return text("all_products");
            if(choice==ProductFilter.CRAFTABLE)return text("craftable");
            return Component.translatableWithFallback("mainframe.station.orders.category."+choice.name().toLowerCase(java.util.Locale.ROOT),choice.label).getString();
        }
        private int availabilityWidth(){
            return 18+Math.max(font.width(text("all_products")),font.width(text("craftable")));
        }
        SectionSidebar sidebar(int width,int height){
            int column=Math.clamp(width/3+12,108,184);
            int edge=Math.min(column,Math.max(width/3,width-259));
            if(!preview()){
                columns=1;
                return sectionSidebar(edge,height,47,total(),64);
            }
            int filterWidth=edge-SIDEBAR_LEFT-8;
            int gridTop=filterWidth>=font.width(machineName(""))+18+3+availabilityWidth()?87:107;
            int available=Math.max(24,height-SIDEBAR_BOTTOM-SIDEBAR_INSET-gridTop);
            int span=edge-22;
            // Keep the whole viewport inside one bounded server snapshot.
            columns=Math.max(1,span/25);
            while(columns>1 && columns*(available/(span/columns))>64)columns--;
            stride=span/columns;
            int rows=Math.clamp(available/stride,1,64/columns);
            return new SectionSidebar(edge,height-SIDEBAR_BOTTOM,gridTop,rows,Math.ceilDiv(total(),columns));
        }
        void poll(){
            if(visorPin!=null)visorPin.active=canToggleVisorPin();
            var win=window();
            poll(sidebar(win.width,win.height-win.footerInset).rows);
        }
        void paint(Paint p){
            var side=sidebar(w,h);
            int width=side.right-SIDEBAR_LEFT,height=side.bottom-43;
            p.rect(left+SIDEBAR_LEFT,top+43,width,height,SIDEBAR_EDGE);
            p.rect(left+SIDEBAR_LEFT+1,top+44,width-2,height-2,SIDEBAR_FILL);
            if(detail()!=null){
                int start=side.detailsX();
                var icon=DesktopResource.lookup("item",detail().item());
                if(icon!=null)p.resource(icon,left+start,top+43);
                if(active())p.progress(left+start,top+78,w-start-7,3,detail().percent(),100,positions.chrome.accent);
                p.rect(left+start,top+h-31,w-start-7,1,SIDEBAR_EDGE);
            }
        }
        private void caption(int at,int y,int width,String title,int color,String tip){
            String shown=fit(title,Math.max(width,1));
            window().labels.add(new Label(at,y,shown,color,tip!=null?tip:shown.equals(title)?null:title));
        }
        private void line(int y,String value,int color){
            caption(x,y,right-x,value,color,null);
        }
        private int colour(String state){
            return switch(state){
                case "complete","ready","available","processing" -> GOOD;
                case "queued","paused","awaiting_components","awaiting_materials","awaiting_transfer","reserved" -> AMBER;
                default -> RED;
            };
        }
        private void tabs(int start,int end,int y,List<String> names,String current,Consumer<String> choose){
            for(int i=0;i<names.size();i++){
                String name=names.get(i);
                int a=start+(end-start+3)*i/names.size(),b=start+(end-start+3)*(i+1)/names.size()-3;
                String label=text(name);
                if(name.equals("active") && activeCount>=0)label+=" ("+number(activeCount)+")";
                var tab=row(a,y,b-a,label,current.equals(name),()->{if(!current.equals(name))choose.accept(name);});
                orderTabs.add(tab);
                if(font.width(label)>b-a-8)buttonTips.put(tab,label);
            }
        }
        private void directory(SectionSidebar side){
            cells.clear();lines.clear();
            int at=SIDEBAR_LEFT+4,width=side.right-at-4;
            if(preview()){
                var search=field(at,47,width,text("search"),query);
                search.setHint(Component.literal(text("search")));
                search.setResponder(this::search);
                numberBoxes.put(new NumberKey(null,-1,"orders.search",false),search);
                boolean paired=side.contentTop==87;
                int availability=paired?availabilityWidth():width;
                int machines=paired?width-availability-3:width;
                String title=machineName(type);
                if(!type.isEmpty() && font.width(title)>machines-18)title=text("short."+type);
                dropdown(at,67,machines,"orders.type",TYPES,type,OrderBrowser::machineName,this::filter,title);
                var options=ProductFilter.OPTIONS.stream().filter(c->c==ProductFilter.ALL || c==ProductFilter.CRAFTABLE
                        || (categories&c.bit())!=0).toList();
                String caption=availabilityLabel(products);
                if(products==ProductFilter.COMPONENTS && font.width(caption)>availability-18)caption="Parts";
                dropdown(at+width-availability,side.contentTop-20,availability,"orders.availability",options,
                        products,this::availabilityLabel,this::availability,caption,
                        c->c.icon.isEmpty()?null:DesktopResource.lookup("item",c.icon));
            }
            if(frame!=null)first=Math.clamp(first,0,Math.max(0,side.total-side.rows));
            if(total()==0){
                String label=frame==null?tr("refreshing"):preview()?text("no_matches"):text(mode);
                if(error.isEmpty())caption(at+2,side.contentTop+4,width-4,label,DesktopPalette.MUTED,null);
                return;
            }
            int cellWidth=preview()?(side.rowRight()-at+2)/columns:0;
            int gridX=at+(side.rowRight()-at-columns*cellWidth+2)/2;
            for(int i=0;i<side.rows*columns;i++){
                int index=first*columns+i-frame.offset();
                if(index<0 || index>=frame.entries().size())continue;
                var entry=frame.entries().get(index);
                String item=materialName(entry.item());
                boolean selected=detail()!=null && detail().id().equals(entry.id());
                if(preview()){
                    int left=gridX+(i%columns)*cellWidth,top=side.contentTop+(i/columns)*stride;
                    var pick=button(left,top,cellWidth-2,item,()->{if(!selected)select(entry.id());});
                    pick.setHeight(stride-2);
                    cells.put(pick,new Cell(entry,selected));
                    String tip=item+"\n"+machineName(entry.machine());
                    if(!orderable(entry.status()))tip+="\n"+previewStatus(entry.status())+"\n"+statusTip(entry.status(),entry.cpu());
                    buttonTips.put(pick,tip);
                    continue;
                }
                String summary="× "+entry.quantity()+"  ·  "+status(entry.status());
                var pick=row(at,side.rowTop(i),side.rowRight()-at,item,selected,()->select(entry.id()));
                pick.setHeight(side.rowHeight(i));
                identify(pick,DesktopResource.lookup("item",entry.item()));
                var bar=active()?new Gauge(entry.percent(),100,positions.chrome.accent):null;
                hardwareRows.put(pick,new HardwareRow(summary,bar,false,Severity.NORMAL));
                String identifier="  #"+entry.number();
                buttonTips.put(pick,item+identifier+"\n"+summary+"  "+entry.percent()+"%");
            }
        }
        void build(){
            visorPin=null;
            var win=window();
            win.listMax=0;
            orderTabs.clear();
            tabs(6,w-7,23,PAGES,mode,this::page);
            var side=sidebar(w,h);
            directory(side);
            x=side.detailsX();right=w-7;
            var detail=detail();
            if(detail==null){
                if(!error.isEmpty())line(48,status(error),RED);
                else if(frame!=null){
                    String hint=text(query.isBlank() && (!preview() || type.isEmpty() && products==ProductFilter.ALL)?"empty."+mode:"no_matches");
                    int y=48;
                    for(var part:font.getSplitter().splitLines(hint,right-x,net.minecraft.network.chat.Style.EMPTY)){
                        line(y,part.getString(),DesktopPalette.MUTED);y+=11;
                    }
                }
                return;
            }
            String title=materialName(detail.item());
            String count=preview()?"":active()?text("count",detail.completed(),detail.quantity()):"× "+detail.quantity();
            int countWidth=font.width(count);
            String identifier=preview()?"":"  #"+detail.number();
            boolean history=mode.equals("history");
            boolean choosing=detail.status().equals("select_route");
            long machines=detail.jobs().stream().filter(job->!job.status().equals("select_route")).map(Orders.Job::machine)
                    .filter(id->!id.isBlank() && !id.equals("unassigned")).distinct().count();
            String jobs=text(detail.jobs().size()==1?"job":"job_count",detail.jobs().size());
            String assigned=text(machines==1?"machine":"machine_count",machines);
            String summary=jobs+"   ·   "+assigned;
            if(!history && !choosing && (!preview() || detail.seconds()>=0)){
                String estimate=detail.seconds()<0?text("unknown_time"):text("estimate",detail.seconds()/60,detail.seconds()%60);
                summary+="   ·   "+estimate;
            }
            String titleTip=preview() && !choosing?title+"\n"+summary:title+identifier;
            caption(x+20,47,right-x-countWidth-25,title,positions.chrome.accent,titleTip);
            caption(right-countWidth,47,countWidth,count,DesktopPalette.TEXT,null);
            int y=62;
            if(preview()){
                quantityControls(detail,y);
                y+=21;
            }else if(active()){
                caption(x,y+2,right-x-38,status(detail.status()),colour(detail.status()),status(detail.status())+"\n"+statusTip(detail.status(),detail.cpu()));
                caption(right-34,y+2,34,detail.percent()+"%",DesktopPalette.TEXT,null);
                y+=24;
            }
            if(!preview() && !choosing){
                line(y+1,summary,DesktopPalette.MUTED);y+=15;
            }
            int bottom=h-34;
            if(!error.isEmpty() || preview() && !validAmount()){
                bottom-=14;
                line(bottom+1,status(error.isEmpty()?"invalid":error),RED);
            }
            footer(detail,title);
            right=w-17;
            int previous=win.offset;
            body(y,bottom,detail,history,choosing);
            // Collapsing a group or replanning can shorten the list beneath the viewport.
            // Reflow only the body when endBody has clamped it to the new last page.
            if(previous!=win.offset){
                building.subList(firstWidget,building.size()).clear();
                win.labels.subList(firstLabel,win.labels.size()).clear();
                win.resources.clear();
                lines.clear();
                body(y,bottom,detail,history,choosing);
            }
        }
        private void body(int y,int bottom,Orders.Detail detail,boolean history,boolean choosing){
            inputCounts.clear();intermediates.clear();
            int cursor=beginBody(y);
            if(choosing)cursor=routes(cursor,detail.jobs().getFirst());
            else cursor=production(cursor,detail,history,bottom-bodyStart);
            endBody(cursor,bottom);
        }
        private void quantityControls(Orders.Detail detail,int y){
            var item=DesktopResource.lookup("item",detail.item());
            int stack=item==null || item.stack()==null?64:item.stack().getMaxStackSize();
            int start=Math.max(x,right-166);
            if(start-x>22)caption(x,y+4,start-x-2,text("quantity"),DesktopPalette.MUTED,null);
            for(int i=0;i<4;i++){
                int delta=switch(i){case 0->-stack;case 1->-1;case 2->1;default->stack;};
                int at=switch(i){case 0->start;case 1->start+31;case 2->right-54;default->right-28;};
                var b=button(at,y,i==0 || i==3?28:23,(delta<0?"-":"+")+Math.abs(delta),()->adjust(delta));
                if(i==0 || i==3)buttonTips.put(b,text(i==0?"less":"more"));
            }
            var box=field(start+57,y,right-start-114,text("quantity"),amount);
            box.setMaxLength(10);box.setFilter(str->str.matches("[0-9]{0,10}"));box.setResponder(this::quantity);
            numberBoxes.put(new NumberKey(null,-1,"orders.quantity."+detail.id(),false),box);
        }
        private void footer(Orders.Detail detail,String title){
            int y=h-25;
            if(preview()){
                boolean ready=orderable(detail.status());
                int width=Math.min((right-x)/2,Math.max(78,font.width(text("create"))+12));
                String message=previewStatus(detail.status());
                String tip=message+"\n"+statusTip(detail.status(),detail.cpu());
                caption(x,y+4,right-width-x-5,message,colour(detail.status()),tip);
                var create=button(right-width,y,width,text("create"),()->{
                    if(!busy() && validAmount() && Integer.parseInt(amount)==detail.quantity())action("create",detail.id(),"");
                });
                create.active=ready && !busy() && validAmount() && Integer.parseInt(amount)==detail.quantity();
                if(!ready)buttonTips.put(create,tip);
            }else if(active()){
                int width=(right-x-6)/3;
                String pause=detail.paused()?"resume":"pause";
                button(x,y,width,text(pause),()->action(pause,detail.id(),""));
                String pinLabel=detail.pinned()?text("unpin"):Component.translatableWithFallback(
                        "mainframe.station.orders.pin_to_visor","Pin to Visor").getString();
                visorPin=button(x+width+3,y,width,pinLabel,()->{
                    if(canToggleVisorPin())action("pin",detail.id(),"");
                });
                visorPin.active=canToggleVisorPin();
                buttonTips.put(visorPin,text("pin_tip"));
                var cancel=button(ActionTone.DELETE,x+2*width+6,y,right-x-2*width-6,text("cancel"),
                    ()->confirm(ActionTone.DELETE,"orders.cancel",text("confirm"),title+" × "+detail.quantity(),()->action("cancel",detail.id(),"")));
                buttonTips.put(cancel,text("cancel"));
            }else button(right-75,y,75,text("repeat"),()->action("repeat",detail.id(),""));
        }
        private String requiredMachine(Orders.Job job){
            if(job.status().equals("select_route"))return status(job.status());
            if(!job.name().isEmpty())return job.name();
            String type=routeType(job);
            return type.isEmpty()?status("unavailable"):machineName(type)+" · "+status("unavailable");
        }
        private String machineTip(Orders.Job job){
            if(job.status().equals("select_route"))return text("tip.select_route");
            if(job.name().isEmpty())return requiredMachine(job);
            return job.name()+"\n"+dimensionName(job.dimension())+"\n"+locationText(job.pos());
        }
        private boolean orderable(String state){
            return state.equals("ready") || state.equals("awaiting_materials") || state.equals("available");
        }
        private String statusTip(String state,Orders.CpuRequirement cpu){
            if(cpu!=null && state.equals("missing_cpu"))
                return text("cpu_requirement",number(cpu.required()),number(cpu.installed()),materialName(cpu.item()));
            return text("tip."+state);
        }
        private String previewStatus(String state){
            return switch(state){
                case "ready" -> text("ready");
                case "disconnected","unavailable" -> text("machinery");
                default -> status(state);
            };
        }
        private boolean control(Paint p,Button b,int u,int v,int width,int height,boolean hover){
            var theme=positions.chrome;
            if(orderTabs.contains(b) || deviceTabs.contains(b)){
                boolean selected=selectedRows.contains(b);
                int border=selected?theme.accent:hover?DesktopPalette.MUTED:SIDEBAR_EDGE;
                int fill=selected?theme.title:hover?DesktopPalette.CONTROL:SIDEBAR_FILL;
                p.rect(u,v,width,height,border);
                p.rect(u+1,v+1,width-2,height-2,fill);
                if(selected)p.rect(u+1,v+height-2,width-2,1,theme.accent);
                String label=fit(b.getMessage().getString(),width-8);
                p.text(label,u+(width-font.width(label))/2,v+(height-8)/2,DesktopPalette.TEXT);
                return true;
            }
            var cell=cells.get(b);
            if(cell!=null){
                boolean unavailable=!orderable(cell.entry.status());
                int fill=hover?theme.title:DesktopPalette.FIELD;
                surface(p,"inset",u,v,width,height,fill);
                if(cell.selected){
                    p.rect(u,v,width,height,theme.accent);
                    p.rect(u+1,v+1,width-2,height-2,theme.title);
                }
                var icon=DesktopResource.lookup("item",cell.entry.item());
                int size=Math.min(24,Math.min(width,height)-4);
                if(icon!=null)p.material(icon,u+(width-size)/2,v+(height-size)/2,size,0,true);
                if(unavailable){
                    for(int row=0;row<4;row++)
                        p.rect(u+width-6+row,v+2+row,4-row,1,RED);
                }
                return true;
            }
            var line=lines.get(b);
            if(line==null)return false;
            p.rect(u,v,width,height,hover?theme.title:line.header?DesktopPalette.CONTROL:
                    line.expanded?SIDEBAR_FILL:DesktopPalette.FIELD);
            int mid=v+height/2;
            int ink=line.header?theme.accent:DesktopPalette.MUTED;
            for(int i=0;i<3;i++){
                int n=5-2*i;
                if(line.expanded)p.rect(u+4+i,mid-1+i,n,1,ink);
                else p.rect(u+5+i,mid-2+i,1,n,ink);
            }
            if(line.header){
                p.text(fit(line.label,width-18),u+13,mid-4,ink);
                return true;
            }
            if(line.icon!=null)p.resource(line.icon,u+13,mid-8);
            int end=u+width-20-font.width(line.quantity);
            p.text(fit(line.label,end-u-36),u+33,mid-4,DesktopPalette.TEXT);
            p.text(line.quantity,end,mid-4,DesktopPalette.TEXT);
            int color=colour(line.state),at=u+width-13;
            if(color==GOOD){
                for(int i=0;i<3;i++)p.rect(at+i,mid+i,2,2,color);
                for(int i=0;i<5;i++)p.rect(at+2+i,mid+2-i,2,2,color);
            }else if(color==AMBER){
                p.rect(at,mid-3,7,1,color);p.rect(at,mid+3,7,1,color);
                for(int i=0;i<5;i++)p.rect(at+3-Math.abs(i-2),mid+i-2,2*Math.abs(i-2)+1,1,color);
            }else{
                p.rect(at+2,mid-4,2,5,color);p.rect(at+2,mid+2,2,2,color);
            }
            return true;
        }
        private String routeType(Orders.Job job){
            return job.routes().stream().filter(option->option.id().equals(job.recipe()))
                    .map(Orders.Option::label).findFirst().orElse("");
        }
        private Map<String,List<Orders.Job>> groups(Orders.Detail detail){
            var groups=new java.util.LinkedHashMap<String,List<Orders.Job>>();
            for(var job:detail.jobs()){
                String key=job.machine().isBlank()?requiredMachine(job):job.machine();
                groups.computeIfAbsent(key,id->new ArrayList<>()).add(job);
            }
            return groups;
        }
        private int production(int y,Orders.Detail detail,boolean history,int available){
            var groups=groups(detail);
            // Use the space between rows before scrolling a whole job out of view.
            int headers=groups.size(),jobs=detail.jobs().size();
            boolean compact=headers*42+jobs*20>available;
            int headingStep=17,jobStep=compact?17:20;
            for(var group:groups.entrySet()){
                var first=group.getValue().getFirst();
                var key=group.getKey();
                var title=requiredMachine(first);
                var header=button(x,y,right-x,title,()->fold(key));
                boolean open=!collapsed.contains(key);
                lines.put(header,new Line(title,"","",null,true,open));
                buttonTips.put(header,machineTip(first));
                y+=headingStep;
                if(!open)continue;
                for(var job:group.getValue()){
                    boolean show=expanded.equals(job.item());
                    String item=materialName(job.item());
                    String quantity=preview()?"× "+number(job.produced()):text("count",job.completed(),job.produced());
                    int offset=window().offset+y-bodyStart;
                    var pick=button(x,y,right-x,item,()->{
                        if(!show && offset>window().offset+window().scrollHeight/2)window().offset=offset-headingStep;
                        expand(job.item());
                    });
                    pick.setHeight(compact?16:18);
                    lines.put(pick,new Line(item,quantity,job.status(),DesktopResource.lookup("item",job.item()),false,show));
                    String state=preview()?previewStatus(job.status()):status(job.status());
                    String work=job.status().equals("select_route")?"":"\n"+text("work",job.work());
                    String output=preview() && job.produced()>job.required()?"\n"+text("requested",job.required()):"";
                    buttonTips.put(pick,item+"  "+quantity+output+"\n"+state+"\n"+statusTip(job.status(),job.cpu())+work);
                    y+=jobStep;
                    if(show)y=job(y+2,detail,job,history);
                }
                y=inputs(y+2,group.getValue())+4;
            }
            return y;
        }
        private int routes(int y,Orders.Job job){
            line(y,text("route"),positions.chrome.accent);
            y+=12;
            String product=materialName(job.item());
            for(var option:job.routes()){
                String[] key=option.id().split("[|]",3);
                String mode=switch(key[0]){
                    case "standard","precision","assisted" -> prod("mode."+key[0]);
                    case "pressing" -> text("pressing");
                    default -> text("fabrication");
                };
                String input=option.hint().isBlank()?machineName(option.label()):option.inputs()+" × "+materialName(option.hint());
                String label=mode+"   "+input+" → "+option.outputs()+" × "+product;
                boolean chosen=option.id().equals(job.recipe()) && !job.status().equals("select_route");
                var pick=row(x,y,right-x,label,chosen,()->action("route",job.item(),option.id()));
                buttonTips.put(pick,label+"\n"+machineName(option.label())+(key.length>1?"\n"+key[1]:""));
                y+=17;
            }
            if(job.routes().stream().anyMatch(option->option.id().equals(job.recipe()) && !option.manualOnly())){
                check(x,y,right-x,text("remember"),job.remembered(),()->action("remember",job.item(),job.remembered()?"0":"1"));
                y+=18;
            }
            return y+2;
        }
        private int job(int y,Orders.Detail detail,Orders.Job job,boolean history){
            String state=preview()?previewStatus(job.status()):status(job.status());
            var machineOptions=job.machines();
            boolean inspect=active() && !job.machine().isBlank() && !job.machine().equals("unassigned");
            int controlWidth=inspect?Math.min(52,(right-x)/4):0;
            int controls=inspect?2*controlWidth+6:0;
            int machineWidth=Math.min(154,right-x-controls);
            int machineRight=x+machineWidth;
            int statusLeft=machineRight+controls+8;
            var parts=job.attachments().stream().map(id->id.contains(":")?id:"mainframe:"+id)
                    .sorted(java.util.Comparator.comparing(id->!id.equals("mainframe:attachment_connector"))).toList();
            int icons=right-17*parts.size();
            boolean inline=statusLeft+font.width(state)+4<=icons;
            if(!inline)statusLeft=x;
            caption(statusLeft,y+4,icons-statusLeft-4,state,colour(job.status()),state+"\n"+statusTip(job.status(),job.cpu()));
            for(String part:parts){
                var icon=DesktopResource.lookup("item",part);
                if(icon!=null)window().resources.add(new ResourceIcon(icons,y,icon.captioned(text("required_attachment",icon.label()))));
                icons+=17;
            }
            if(!inline)y+=18;
            if(inspect){
                var inspectButton=button(machineRight+3,y,controlWidth,text("inspect"),()->{
                    tab(App.MANUFACTURING);context(App.MANUFACTURING);
                    selectMachine(UUID.fromString(job.machine()));
                });
                inspectButton.active=!job.name().isEmpty();
                buttonTips.put(inspectButton,machineTip(job));
                var locate=locateButton(machineRight+6+controlWidth,y,controlWidth,net.minecraft.core.BlockPos.of(job.pos()),()->{
                    locatingDevice(App.ORDERS,job.name());
                    action("locate",detail.id(),job.machine());
                });
                locate.active=inspectButton.active;
                var locateTip=Component.translatableWithFallback("mainframe.station.orders.locate_world_tip",
                        "Highlight this machine for 30 seconds. Close the desktop to see it.");
                buttonTips.put(locate,locateTip.getString()+"\n"+machineTip(job));
            }
            String machine=preview() && job.name().isEmpty()?status("unavailable"):requiredMachine(job);
            if(!history && (!machineOptions.isEmpty() || preview() && !job.machine().isBlank())){
                var current=machineOptions.stream().filter(o->o.id().equals(job.machine())).findFirst().orElse(null);
                var options=new ArrayList<>(machineOptions);
                if(preview())options.addFirst(new Orders.Option("",text("automatic"),""));
                var pick=dropdown(x,y,machineRight-x,"orders.machine."+job.item(),options,current,Orders.Option::label,
                        option->action(active()?"machine/"+detail.id():"machine",job.item(),option.id()),machine);
                buttonTips.put(pick,machineTip(job));
            }else caption(x,y+4,machineRight-x,machine,DesktopPalette.TEXT,machineTip(job));
            y+=19;
            if(preview() && (job.routes().size()>1 || job.remembered()))
                y=routes(y,job);
            return y+3;
        }
        private int inputs(int y,List<Orders.Job> jobs){
            var totals=new java.util.LinkedHashMap<String,Long>();
            var sources=new java.util.LinkedHashMap<String,Orders.Need>();
            for(var job:jobs)for(var need:job.needs()){
                totals.merge(need.item(),(long)need.required(),Long::sum);
                sources.putIfAbsent(need.item(),need);
            }
            if(totals.isEmpty())return y;
            String label=text("inputs");
            caption(x+4,y+4,font.width(label),label,DesktopPalette.MUTED,null);
            int start=x+font.width(label)+13,at=start;
            for(var entry:totals.entrySet()){
                var need=sources.get(entry.getKey());
                var icon=DesktopResource.lookup("item",need.item());
                if(icon==null)continue;
                String count="× "+number(entry.getValue());
                if(at>start && at+20+font.width(count)>right){at=start;y+=21;}
                String tip=materialName(need.item())+"  "+count;
                if(!need.from().isEmpty())tip+="\n"+text("from",need.from());
                if(!need.alternatives().isEmpty())tip+="\n"+text("alternatives",need.alternatives().stream()
                        .map(StationScreenBase::materialName).collect(java.util.stream.Collectors.joining(", ")));
                var resource=new ResourceIcon(at,y,icon.captioned(tip));
                window().resources.add(resource);
                inputCounts.put(resource,count);
                if(!need.source().isEmpty())intermediates.add(resource);
                at+=font.width(count)+29;
            }
            return y+20;
        }
    }
    private void biologicalCatalogue(){
        var rows=net.sprocketgames.mainframe.manufacturing.MaterialRouteSync.view().biology();
        var search=field(8,23,w-80,tr("biology"),organismQuery);
        search.setMaxLength(96);
        search.setHint(Component.literal(bioText("search")));
        button(w-66,23,58,bioText("find"),()->{organismQuery=search.getValue().strip();biologyPage=0;rebuildWidgets();});
        var term=organismQuery.toLowerCase(java.util.Locale.ROOT);
        var matches=rows.stream().filter(row->(familyTitle(row.recipe().product().family().id())+" "+
                organismTitle(row.target())+" "+materialName(row.recipe().product().item())).toLowerCase(java.util.Locale.ROOT).contains(term))
                .sorted(java.util.Comparator.comparing(row->row.recipe().product().family().id())).toList();
        if(matches.isEmpty()){paragraph(52,bioText("empty"));return;}
        int size=Math.max(1,(h-74)/64),pages=(matches.size()+size-1)/size;
        biologyPage=Math.min(biologyPage,pages-1);
        int y=49;
        for(var row:matches.subList(size*biologyPage,Math.min(matches.size(),size*(biologyPage+1)))){
            var r=row.recipe();
            var p=r.product();
            var f=p.family();
            int count=(int)rows.stream().filter(e->e.known() && e.recipe().product().family().equals(f))
                    .map(e->e.target()).distinct().count();
            String extra=(r.input().isEmpty()?"":" + "+r.inputCount()+" × "+materialName(r.input()));
            for(var module:p.attachments())extra+=" + "+materialName("mainframe:"+module.id);
            String[] lines={familyTitle(f.id())+"  ·  "+bioText(row.known()?"scanned":"scan",organismTitle(row.target())),
                    bioText("interior",f.side(),f.height())+"  ·  "+f.ramMb()+" MB  ·  +"+f.bonus(count)+"%",
                    bioText("cycle",f.work(),f.fluidMb(),f.sizeMb()),
                    p.quantity()+" × "+materialName(p.item())+"  ·  "+bioText("cost",p.cost(),familyTitle(f.id()))+"  ·  "+bioText("work",r.work()),extra};
            for(int i=0;i<lines.length;i++)propertyLabel(10,y+i*11,font.plainSubstrByWidth(lines[i],w-18));
            y+=64;
        }
        pageControls(h-23,biologyPage,pages,(biologyPage+1)+" / "+pages,page->{biologyPage=page;rebuildWidgets();});
    }

    private void simulationApp(){
        var data=productionData();
        if(data==null || data.chambers()==null){paragraph(32,bioText("loading"));return;}
        var nodes=data.chambers();
        if(nodes.isEmpty()){paragraph(32,bioText("missing"));return;}
        var selected=nodes.stream().filter(n->n.position()==chamberSelection).findFirst().orElse(nodes.getFirst());
        chamberSelection=selected.position();
        titleRename(new UUID(0,selected.position()),selected.name(),32,
                name->production("biology","name","",name,selected.token(),0));
        int side=Math.min(134,w/3),x=side+14;
        boolean show=w>=550 || chamberPreview;
        int panel=show && w>=550?w-244:w;
        int space=panel-x-8;
        int size=Math.max(1,(h-75)/20);
        chamberPage=Math.min(chamberPage,(nodes.size()-1)/size);
        int y=24;
        for(var node:nodes.subList(chamberPage*size,Math.min(nodes.size(),(chamberPage+1)*size))){
            String title=node.name().isEmpty()?locationText(node.position()):node.name();
            button(7,y,side,font.plainSubstrByWidth((node==selected?"> ":"")+title,side-8),
                    ()->{chamberSelection=node.position();rebuildWidgets();});
            y+=20;
        }
        if(nodes.size()>size){
            button(7,h-46,32,"<",()->{chamberPage=Math.max(0,chamberPage-1);rebuildWidgets();});
            button(43,h-46,32,">",()->{chamberPage++;rebuildWidgets();});
        }
        button(7,h-24,side,tr("biology"),()->tab(App.BIOLOGY));
        if(w<550)button(x,h-24,92,bioText(show?"controls":"preview"),()->{chamberPreview=!chamberPreview;rebuildWidgets();});
        if(show){
            button(w-56,h-24,21,"<",()->chamberYaw-=Math.PI/8);
            button(w-31,h-24,21,">",()->chamberYaw+=Math.PI/8);
            if(w<550)return;
        }
        var n=selected;
        java.util.function.BiConsumer<String,String> edit=(op,value)->production("biology",op,"",value,n.token(),0);
        button(x,24,space-68,familyTitle(n.family()),()->{
            var choices=n.choices();
            if(!choices.isEmpty())edit.accept("family",choices.get((choices.indexOf(n.family())+1)%choices.size()));
        });
        button(panel-72,24,64,n.enabled()?bioText("stop"):tr("start"),()->edit.accept("enabled",String.valueOf(!n.enabled())));
        String[] ops={"requested","priority","stock"};
        int[] values={n.requested(),n.priority(),n.target()};
        for(int i=0;i<ops.length;i++){
            String op=ops[i];
            int value=values[i],at=46+20*i;
            propertyLabel(x,at+4,bioText(op));
            button(panel-122,at,20,"-",()->edit.accept(op,Integer.toString(value-1)));
            var input=field(panel-100,at,47,Integer.toString(value));
            input.setMaxLength(7);
            button(panel-51,at,20,"+",()->edit.accept(op,Integer.toString(value+1)));
            button(panel-29,at,21,"OK",()->edit.accept(op,input.getValue()));
        }
        String[] detail={bioText("report",n.width(),n.depth(),n.height(),n.active(),bioText("state."+n.state())),
                bioText("capacity",n.capacity(),n.stock()),bioText("memory",n.ram(),n.available()),
                n.fluid()<0?tr("unavailable"):bioText("tank",n.fluid(),64000),
                bioText("throughput",Math.round(n.rate()*10)/10.0,Math.round(n.rate()*n.consumption()*10)/10.0)};
        for(int i=0;i<detail.length;i++)propertyLabel(x,112+i*14,font.plainSubstrByWidth(detail[i],space));
    }

    private void buildContents(){
        if(app==platterOrigin){platters();return;}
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
            case MINING -> miningApp();
            case SIMULATION -> simulationApp();
            case ORDERS -> orderPanel.build();
            case HARDWARE_ACCESS,CARTOGRAPHY -> {}
            case BIOLOGY -> biologicalCatalogue();
            case MANUFACTURING -> manufacturingApp();
            case CATALOGUE -> {
                var hint=MaterialRouteText.text("search");
                field=field(8,21,154,hint.getString(),"");
                field.setMaxLength(128);
                field.setValue(materialRoutes.query());
                field.setHint(hint.copy().withStyle(style->style.withColor(0x829194)));
                field.setResponder(materialRoutes::search);
            }
            case MIGRATION -> migrationApp();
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
    private int minWidth(App item){
        return switch(item){
            case ORDERS,CARTOGRAPHY,BIOLOGY,SIMULATION->380;case CATALOGUE,MIGRATION->248;case MINING->270;case MANUFACTURING->localFurnace()?machineWidth():localMachine()?270:588;case EDIT->310; case ANALYTICS->318;case PROGRAMS,DEVICES,PORT->270; case HELP,MONITOR,DISPLAYS->230; case HARDWARE,HARDWARE_ACCESS,SETTINGS,PROCESSES->210;
        };
    }
    private int synthesisMinWidth(){
        return Math.max(380,FurnaceLayout.GRID_WIDTH+32+2*font.width(materialName("mainframe:dimensional_transposer")));
    }
    private int minHeight(App item){
        return switch(item){
            case ORDERS,CARTOGRAPHY,BIOLOGY,SIMULATION->238;case CATALOGUE,MIGRATION->155;case MINING->168;case MANUFACTURING->localFurnace()?232:localMachine()?(unifiedSynthesisWindow()?218:168):230;case EDIT->204; case HARDWARE,HARDWARE_ACCESS->146; case PROCESSES->153; case SETTINGS->settingsHeight(windows.get(item).width); case ANALYTICS->212;
            case HELP,DEVICES,PROGRAMS->140;case MONITOR->180;case DISPLAYS->156;case PORT->152;
        };
    }
    private String paletteName(DesktopPalette palette){return tr(palette.name().toLowerCase(java.util.Locale.ROOT));}
    private int settingsLabelWidth(){
        return Math.max(font.width(tr("background")),Math.max(font.width(tr("preset")),font.width(tr("chrome"))));
    }
    private int settingsWidth(){
        int valueWidth=java.util.Arrays.stream(DesktopPalette.values()).mapToInt(palette->font.width(paletteName(palette))).max().orElse(80);
        return Math.max(256,8+settingsLabelWidth()+9+valueWidth+20+8);
    }
    private int settingsHeight(int requestedWidth){
        if(backupPage)return 218;
        return Math.min(width-4,requestedWidth)<settingsWidth()?182:146;
    }
    private void showSettingsBackup(boolean backup){
        if(backupPage==backup)return;
        backupPage=backup;
        if(backup)refreshWindow(App.SETTINGS);
        else releaseFloppy();
        rebuildWidgets();
    }

    private void configurationSettings(Window win){
        win.furnaceLayout=FurnaceLayout.fit(w,h,0,105);
        var slot=floppySlots;
        var disk=slot==null?net.minecraft.world.item.ItemStack.EMPTY:slot.disk();
        boolean inserted=ConfigurationFloppy.isFloppy(disk), occupied=inserted && ConfigurationFloppy.occupied(disk);
        String source=occupied?ConfigurationFloppy.source(disk):"";
        String description=!inserted?tr("insert_floppy"):!occupied?tr("floppy_empty"):
                ConfigurationFloppy.isBackup(disk)?tr("floppy_source",source):tr("floppy_transfer");
        win.labels.add(new Label(33,54,fit(description,w-45),DesktopPalette.MUTED));
        int first=font.width(tr("save_configuration"))+18,second=font.width(tr("restore_configuration"))+18;
        boolean stacked=first+second+20>w;
        var token=slot==null?StationPacket.EMPTY:slot.token();
        long revision=view.revision();
        button(8,77,stacked?w-16:first,tr("save_configuration"),()->{
            Runnable save=()->send(Action.SAVE_CONFIGURATION,token,occupied?1:0,"",new byte[0],revision);
            if(occupied)confirm(ActionTone.REMOVE,"replace",tr("replace_backup_title"),tr("replace_backup_warning"),save);
            else save.run();
        }).active=inserted && view.powered() && !view.notice().equals("network_rechecking");
        button(stacked?8:12+first,stacked?98:77,stacked?w-16:second,tr("restore_configuration"),()->
                confirm(ActionTone.DELETE,"restore_backup_yes",tr("restore_backup_title"),tr("restore_backup_warning"),
                        ()->send(Action.RESTORE_CONFIGURATION,token,1,"",new byte[0],revision)))
                .active=inserted && ConfigurationFloppy.isBackup(disk) && view.powered() && !view.notice().equals("network_rechecking");
    }

    private void settingsApp(){
        var choices=List.of(DesktopPalette.values());
        var win=windows.get(App.SETTINGS);
        int first=font.width(tr("appearance"))+16;
        row(8,22,first,tr("appearance"),!backupPage,()->showSettingsBackup(false));
        row(12+first,22,Math.min(w-first-20,font.width(tr("backup_restore"))+16),tr("backup_restore"),backupPage,()->showSettingsBackup(true));
        if(backupPage){configurationSettings(win);return;}
        int y=46,split=settingsLabelWidth()+17;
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
        int footer=h-8;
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
            case "status"->java.util.Comparator.comparing(StationView.Entry::runtime).thenComparing(StationView.Entry::fault);
            case "priority"->java.util.Comparator.comparingInt(StationView.Entry::priority);
            default->java.util.Comparator.comparing(StationView.Entry::name,String.CASE_INSENSITIVE_ORDER);
        };
        var rows=new ArrayList<DesktopTable.Row<StationView.Entry>>();
        for(var entry:sortedRows(view.programs(),win,sort.thenComparing(StationView.Entry::name))){
            boolean faulty=entry.fault()!=LogicProgram.Fault.NONE;
            String state=tr(entry.enabled()?"automation_enabled":"automation_disabled");
            String status=faulty?ui("invalid"):ui("status_"+DesktopReference.key(entry.runtime()));
            String tip=entry.name()+(entry.folder().isBlank()?"":" · "+entry.folder())+"\n"+state+" · "+tr("priority",entry.priority())
                    +"\n"+(faulty?AutomationPresentation.fault(entry.fault()):status);
            int color=faulty || entry.runtime()==StationView.Runtime.UNAVAILABLE?AMBER:
                    entry.enabled()?positions.chrome.accent:DesktopPalette.MUTED;
            rows.add(new DesktopTable.Row<>(entry,List.of(entry.name(),entry.folder().isBlank()?"·":entry.folder(),
                    Integer.toString(entry.priority()),status),0,"",color,tip));
        }
        buildDirectoryTable(tableY,footer,List.of("automation","folder","priority","status"),List.of(94,58,48,94),rows);
        if(draft!=null && windows.containsKey(App.EDIT))win.tableSelection=view.programs().stream().filter(entry->entry.id().equals(draft.id())).findFirst().orElse(null);
        if(rows.isEmpty())paragraph(tableY+23,tr("no_automations"));
    }
    private void openAutomation(UUID id,String name){
        if(id!=null && draft!=null && draft.id().equals(id) && windows.containsKey(App.EDIT)){tab(App.EDIT);return;}
        Runnable open=()->{
            if(localErrorApp==App.EDIT)localError="";
            dirty=false;rawNumbers.clear();draftNameText=null;sidebarOffset=0;
            openingEditor=true;editorRequest=++windowRequest;
            send(id==null?Action.NEW:Action.SELECT,id,0,name,new byte[0]);
        };
        leaveAutomation(open);
    }
    private void pageControls(int y,int current,int pages,String summary,java.util.function.IntConsumer go){
        button(8,y,21,"‹",()->{resetScroll();go.accept(current-1);}).active=current>0;
        button(32,y,21,"›",()->{resetScroll();go.accept(current+1);}).active=current+1<pages;
        propertyLabel(59,y+4,summary);
    }
    private static <T> List<T> sortedRows(List<T> source,Window win,java.util.Comparator<T> sort){
        return win.tableSort.isEmpty()?source:source.stream().sorted(win.tableDescending?sort.reversed():sort).toList();
    }
    private <T> void buildDirectoryTable(int y,int footer,List<String> keys,List<Integer> widths,List<DesktopTable.Row<T>> rows){
        buildDirectoryTable(y,footer,keys,widths,rows,"");
    }
    private <T> void buildDirectoryTable(int y,int footer,List<String> keys,List<Integer> widths,List<DesktopTable.Row<T>> rows,String fitColumn){
        buildDirectoryTable(y,footer,keys,widths,rows,fitColumn,0,rows.size(),Integer.MAX_VALUE);
    }
    private <T> void buildDirectoryTable(int y,int footer,List<String> keys,List<Integer> widths,List<DesktopTable.Row<T>> rows,
                                         String fitColumn,int rowStart,int rowCount,int rowLimit){
        buildDirectoryTable(y,footer,keys,widths,rows,fitColumn,rowStart,rowCount,rowLimit,DesktopTable.ROW);
    }
    private <T> void buildDirectoryTable(int y,int footer,List<String> keys,List<Integer> widths,List<DesktopTable.Row<T>> rows,
                                         String fitColumn,int rowStart,int rowCount,int rowLimit,int rowHeight){
        var win=windows.get(app);
        var columns=new ArrayList<DesktopTable.Column>(keys.size());
        for(int i=0;i<keys.size();i++){
            var key=keys.get(i);
            String name=key.equals("remove_job")?"":key.equals("ingredients")?prod("ingredients"):tr("library."+key);
            if(app==App.MANUFACTURING && (key.equals("progress") || recipePicker && key.equals("work")))name=prod("work_heading");
            if(key.equals(win.tableSort))name+=win.tableDescending?" ↓":" ↑";
            columns.add(new DesktopTable.Column(key,name,widths.get(i),key.equals("available_signatures") || app==App.MINING && targetPicker && !key.equals("signature") || app==App.MANUFACTURING && recipePicker && key.equals("work")));
        }
        int tableWidth=w-16;
        boolean furnace=win.furnaceLayout!=null && !unifiedSynthesisWindow();
        int gap=furnace?2:app==App.MANUFACTURING?13:5;
        var table=new DesktopTable<>(font,tableWidth,Math.max(DesktopTable.HEADER+(furnace?0:rowHeight),footer-y-gap),
                columns,rows,fitColumn,rowStart,rowCount,rowLimit,rowHeight,9,furnace);
        win.directoryTable=table;win.tableX=left-win.x+8;win.tableY=y;win.tablePan=Math.clamp(win.tablePan,0,table.horizontalMax());
        win.listTop=y+DesktopTable.HEADER;win.listRows=table.visibleRows;
        win.listMax=table.verticalMax();win.offset=Math.clamp(win.offset,0,win.listMax);
    }
    private boolean directoryClick(int x,int y){
        var win=windows.get(app);
        var table=win.directoryTable;
        if(table==null)return false;
        if(app==platterOrigin){
            var row=table.row(x-win.tableX,y-win.tableY,win.offset);
            if(row==null)return false;
            if(materialOpen){
                if(materialDisk!=null && row.target() instanceof Signature signature && !signature.equals(selectedMaterial)){
                    selectedMaterial=signature;
                    materialQuantity="";
                    requestMaterial(win.offset);
                    rebuildWidgets();
                }
                return true;
            }
            selectedPlatter=(UUID)row.target();
            requestPlatters(Math.max(0,win.offset-12));
            rebuildWidgets();
            return true;
        }
        var column=table.header(x-win.tableX,y-win.tableY,win.tablePan);
        if(column!=null){
            if(column.equals("remove_job") || app==App.DEVICES && deviceDetail)return true;
            if(app==App.MANUFACTURING && recipePicker)return false;
            if(app==App.MINING && targetPicker){
                win.tableDescending=column.equals(win.tableSort) && !win.tableDescending; win.tableSort=column;win.offset=0;
                production("targets","search",(win.tableDescending?"-":"")+column,targetSearch,null,0);productionPage();return true;
            }
            win.tableDescending=column.equals(win.tableSort) && !win.tableDescending;
            win.tableSort=column;win.offset=0;
            if(app==App.DEVICES)requestDirectory(0);
            if(app==App.MINING)production("mining","page",column,win.tableDescending?"desc":"",null,0);
            rebuildWidgets();return true;
        }
        var row=table.row(x-win.tableX,y-win.tableY,win.offset);
        if(row==null)return false;
        if(row.target() instanceof Runnable action)action.run();
        else if(row.target() instanceof StationView.Entry entry)openAutomation(entry.id(),"");
        else if(row.target() instanceof StationView.Device d){
            if(!d.group() && (d.role().equals("resource_interface") || d.role().equals("sensor") || d.role().equals("actuator"))){
                configurationDevice=d;
                device=d.id();deviceRole=d.role();
                if(!d.role().equals("resource_interface"))inspectDevice();
                if(d.connected())send(Action.CONFIGURE_DEVICE,d.id(),d.role().equals("resource_interface")?2:d.role().equals("sensor")?0:1,"",new byte[0]);
                rebuildWidgets();
                return true;
            }
            device=d.id();deviceRole=d.role();deviceDetail=true;detailTab="details";resetScroll();
            previewInput=d.inputs().isEmpty()?null:d.inputs().getFirst();
            previewResource="";refreshWindow(App.DEVICES);rebuildWidgets();
        }
        return true;
    }
    private DesktopResource equipment(StationView.Device d){
        if(d==null)return null;
        if(d.role().equals("system"))return DesktopResource.lookup("block","mainframe:cpu_control");
        String id=d.block().isEmpty()?(d.group()?"mainframe:group_hub":"mainframe:"+d.role()):d.block();
        return DesktopResource.lookup("block",id);
    }
    private DesktopResource bindingEquipment(StationView.Device d){
        var icon=equipment(d);
        return icon==null?null:icon.captioned(d.targetName().isBlank()?icon.name():d.targetName());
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
    private UUID chartSourceId;
    private final Map<Channel,StationView.Dataset> chartDatasets=new java.util.LinkedHashMap<>();
    private final java.util.Set<Channel> chartSweep=new java.util.HashSet<>();
    private boolean chartSourcesReady;
    private String chartSourceSearch="";

    private void refreshChartSources(StationView.Archive archive){
        if(archive==null || archive.chartBatch()==StationView.ChartBatch.NONE)return;
        if(archive.chartBatch()!=StationView.ChartBatch.CONTINUATION)chartSweep.clear();
        if(archive.chartBatch()==StationView.ChartBatch.RESET){chartDatasets.clear();chartSourcesReady=false;}
        for(var dataset:archive.datasets()){
            chartSweep.add(dataset.key());
            chartDatasets.put(dataset.key(),dataset);
        }
        if(!archive.more()){
            chartDatasets.keySet().retainAll(chartSweep);
            chartSourcesReady=true;
        }
    }
    private boolean addingToInspector,chartCollapsed,manualAxis,referenceLine;
    private String chartTab="chart_tab";
    private int sourceInterval=20;
    private final java.util.LinkedHashMap<UUID,StationPacket.LoggerSource> loggerSources=new java.util.LinkedHashMap<>();
    private List<UUID> loggerChoices=List.of();
    private UUID loggerDevice;
    private String loggerDeviceName="",loggerResource="";
    private StarterRule.Input loggerMeasurement;
    private boolean loggerDirectoryReady,awaitingLogger;
    private int loggerRequestAge;

    private void clearLoggerDraft(){
        loggerDevice=null;loggerDeviceName="";loggerMeasurement=null;loggerResource="";sourceInterval=20;
        awaitingLogger=false;loggerDirectoryReady=false;loggerSources.clear();loggerChoices=List.of();
        queries.remove(new DropdownKey(App.ANALYTICS,"logger_resource"));
    }
    private int analyticsFormX(){
        return 8+Math.min(w/3,Math.max(font.width(tr("table.measurement")),font.width(tr("logger_resource")))+11);
    }
    private void analyticsFormActions(String action,Runnable submit,boolean ready,boolean busy){
        int width=Math.max(80,font.width(action)+14);
        int x=w-7-width,cancelWidth=font.width(tr("cancel"))+16;
        button(x-4-cancelWidth,h-21,cancelWidth,tr("cancel"),this::cancelSource).active=!busy;
        button(x,h-21,width,action,submit).active=ready && !busy;
    }
    void loggerSources(boolean reset,boolean done,List<StationPacket.LoggerSource> batch){
        if(sourceMode!=SourceMode.LOG)return;
        if(reset){loggerDirectoryReady=false;loggerSources.clear();}
        for(var source:batch)loggerSources.put(source.id(),source);
        loggerChoices=List.copyOf(loggerSources.keySet());
        loggerDirectoryReady=done;
        var selected=loggerSources.get(loggerDevice);
        if(selected!=null)loggerDeviceName=selected.name();
        if(minecraft!=null && visible(App.ANALYTICS))rebuildWidgets();
    }
    private Channel loggerChannel(){
        return loggerDevice==null || loggerMeasurement==null?null:new Channel(loggerDevice,loggerMeasurement,loggerResource);
    }
    private void loggerForm(){
        int y=beginBody(45);
        y=heading(y+3,tr("new_recording"))+5;
        int x=analyticsFormX(), width=Math.min(320,w-x-17);
        var source=loggerSources.get(loggerDevice);
        String sourceTitle=source!=null?source.name():loggerDevice!=null?loggerDeviceName:
                loggerChoices.isEmpty() && !loggerDirectoryReady?tr("logger_loading"):tr("choose_source");
        propertyLabel(8,y+4,tr("data_source"));
        var sourceButton=dropdown(x,y,width,"logger_source",loggerChoices,loggerDevice,id->loggerSources.get(id).name(),id->{
            if(!id.equals(loggerDevice)){
                loggerDevice=id;loggerDeviceName=loggerSources.get(id).name();loggerMeasurement=null;loggerResource="";
                queries.remove(new DropdownKey(app,"logger_resource"));
            }
        },sourceTitle);
        sourceButton.active=!awaitingLogger && !loggerChoices.isEmpty();y+=22;
        propertyLabel(8,y+4,tr("table.measurement"));
        var inputs=source==null?List.<StarterRule.Input>of():source.inputs();
        var measurement=dropdown(x,y,width,"logger_measurement",inputs,loggerMeasurement,tr("choose_measurement"),StationScreenBase::inputLabel,input->{
            if(input!=loggerMeasurement){loggerMeasurement=input;loggerResource="";queries.remove(new DropdownKey(app,"logger_resource"));}
        });
        measurement.active=!awaitingLogger && !inputs.isEmpty();y+=22;
        if(loggerMeasurement!=null && loggerMeasurement.selectable()){
            propertyLabel(8,y+4,tr("logger_resource"));
            if(awaitingLogger){
                String resource=loggerResource.isEmpty()?tr("any_resource"):
                        DesktopResource.lookup(DesktopResource.family(loggerMeasurement),loggerResource).label();
                button(x,y,width,resource,()->{}).active=false;
            }else resourcePicker(x,y,width,"logger_resource",loggerMeasurement,loggerResource,tr("any_resource"),true,id->loggerResource=id);
            y+=40;
        }
        propertyLabel(8,y+4,tr("table.interval"));
        dropdown(x,y,width,"logger_interval",intervals(),sourceInterval,"",ticks->duration(ticks),ticks->sourceInterval=ticks).active=!awaitingLogger;
        y+=23;
        var key=loggerChannel();
        boolean valid=key!=null && inputs.contains(loggerMeasurement);
        boolean exists=key!=null && view.recordings().stream().anyMatch(row->row.device().equals(key.device())
                && row.input()==key.input() && row.resource().equals(key.resource()));
        String issue=view.diskSize()==0?"install_storage":
                loggerDirectoryReady && loggerDevice!=null && (source==null || loggerMeasurement!=null && !valid)?"logger_unavailable":
                exists?"logger_exists":loggerDirectoryReady && loggerChoices.isEmpty()?"connect_log_sensor":"";
        if(!issue.isEmpty())y=paragraph(y,tr(issue));
        endBody(y+2,h-25);
        analyticsFormActions(tr("start_recording"),()->{
            awaitingLogger=true;loggerRequestAge=age;
            send(Action.LOG_CREATE,key.device(),StationView.readingSelection(key,sourceInterval),key.resource(),new byte[0]);
            rebuildWidgets();
        },valid && view.diskSize()>0 && !exists,awaitingLogger);
    }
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
        if(sourceMode==SourceMode.LOG){loggerForm();return;}
        if(sourceMode!=null){sourceForm();return;}
        if(chart()){charts();return;}
        boolean storage=analyticPage.equals("storage");
        int y=45;
        if(storage){
            int manageWidth=font.width(prod("platters"))+14;
            button(w-8-manageWidth,y-4,manageWidth,prod("platters"),this::openPlatters);
            propertyLabel(8,y,fit(tr("disk_summary",memory(view.stored()),memory(view.diskSize())),w-manageWidth-24));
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
                    int option=eraseAge;confirm(ActionTone.DELETE,"clear_data",tr("clear_age."+option),seriesName(selected,""),()->send(Action.ARCHIVE_CLEAR,selected.device(),StationView.readingSelection(selected,option),selected.resource(),new byte[0]));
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
        analyticsTable=new DesktopTable<>(font,w-14,analyticsTableEnd-y,columns,lines,"measurement",0,lines.size(),Integer.MAX_VALUE,DesktopTable.ROW,9);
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
        return deviceChoices.values().stream().filter(d->d.id().equals(key.device())).findFirst().map(this::name).orElse(tr("saved_sensor"));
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
        chartSourceId=null;chartSourceSearch="";chartDatasets.clear();chartSweep.clear();chartSourcesReady=false;filterAt=-1;
        addingToInspector=mode==SourceMode.ADD_SERIES && chartDraft!=null;
        if(!addingToInspector)axisInvalid=false;
        clearLoggerDraft();sourceMode=mode;pickedSource=null;sourceInterval=20;localError="";resetScroll();
        chartDraft=mode==SourceMode.NEW_CHART?new Chart(UUID.randomUUID(),0,tr("untitled_chart"),PlotStyle.LINE,List.of(),1200,Axis.AUTO,Axis.AUTO):chart;
        rebuildWidgets();
        if(mode==SourceMode.LOG)request(Action.LOGGER_OPEN);
        else{storagePaged=false;archiveSearch="";send(Action.ARCHIVE_FIRST,null,0,"",new byte[0]);}
    }
    private void chooseSource(Channel channel){
        pickedSource=channel;localError="";
        send(Action.ARCHIVE_SELECT,channel.device(),channel.input().ordinal(),channel.resource(),new byte[0]);
        rebuildWidgets();
    }
    private void cancelSource(){
        clearLoggerDraft();sourceMode=null;if(!addingToInspector)chartDraft=null;addingToInspector=false;awaitingChart=false;localError="";resetScroll();request(Action.REFRESH);rebuildWidgets();
    }
    private StationDropdown.StatusLabel datasetLabel(StationView.Dataset dataset){
        boolean recorded=dataset.interval()>0;
        String key=recorded?(dataset.paused()?"paused":"dataset_recording"):"dataset_historical";
        int color=recorded?(dataset.paused()?AMBER:positions.chrome.accent):DesktopPalette.MUTED;
        return new StationDropdown.StatusLabel(measurementName(dataset.key()),tr(key),color);
    }
    private void sourceForm(){
        int y=heading(beginBody(45)+3,tr(sourceMode==SourceMode.NEW_CHART?"new_chart":"add_series"))+5;
        int x=analyticsFormX(),width=Math.min(320,w-x-17);
        String query=chartSourceSearch.strip().toLowerCase(java.util.Locale.ROOT);
        if(chartDatasets.size()>12 || !chartSourceSearch.isEmpty()){
            propertyLabel(8,y+4,tr("search"));
            var search=field(x,y,width,tr("search_datasets"),chartSourceSearch);
            search.setHint(Component.literal(tr("search_datasets")));
            search.setResponder(text->{chartSourceSearch=text;rebuildWidgets();});
            field=search;y+=22;
        }
        var sensors=new java.util.LinkedHashMap<UUID,String>();
        var choices=new ArrayList<Channel>();
        for(var dataset:chartDatasets.values()){
            var key=dataset.key();
            String name=sensorName(key,dataset.name());
            if(!query.isEmpty() && !(name+" "+datasetLabel(dataset).full()+" "+key.device()+" "+key.resource())
                    .toLowerCase(java.util.Locale.ROOT).contains(query))continue;
            sensors.putIfAbsent(key.device(),name);
            if(key.device().equals(chartSourceId))choices.add(key);
        }
        var selected=sensors.containsKey(chartSourceId)?chartSourceId:null;
        var choice=choices.contains(pickedSource)?pickedSource:null;
        propertyLabel(8,y+4,tr("data_source"));
        dropdown(x,y,width,"channel",List.copyOf(sensors.keySet()),selected,tr("choose_source"),sensors::get,id->{
            if(!id.equals(chartSourceId)){chartSourceId=id;pickedSource=null;}
        });y+=22;
        propertyLabel(8,y+4,tr("table.measurement"));
        Function<Channel,StationDropdown.StatusLabel> labels=key->datasetLabel(chartDatasets.get(key));
        String title=tr("choose_measurement");
        if(choice!=null){
            var label=labels.apply(choice);
            title=label.prefix(font,width-18)+" · "+label.status();
        }
        var measurement=dropdown(x,y,width,"measurement",choices,choice,key->labels.apply(key).full(),this::chooseSource,title,null,labels);
        if(choice!=null)buttonTips.put(measurement,labels.apply(choice).full());
        y+=22;
        boolean ready=choice!=null && choice.equals(activeChannel()) && (view.interval()>0 || view.archive().selectedStored());
        if(view.diskSize()==0)y=paragraph(y,tr("install_storage"));
        else if(sensors.isEmpty())y=paragraph(y,tr(!chartSourcesReady?"logger_loading":query.isEmpty()?"no_chart_sources":"no_matching_logs"));
        endBody(y+2,h-25);
        analyticsFormActions(tr(sourceMode==SourceMode.NEW_CHART?"create_chart":"add_series"),this::commitSource,
                ready && view.diskSize()>0,awaitingChart);
    }
    private void commitSource(){
        var chart=chartDraft;var key=pickedSource;
        if(awaitingChart || key==null || chart==null || !key.equals(activeChannel()) || !chartDatasets.containsKey(key)
                || view.diskSize()==0 || view.interval()<=0 && !view.archive().selectedStored())return;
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
                int addWidth=font.width(add)+16;
                button(7,h-42,addWidth,add,()->openSource(SourceMode.ADD_SERIES,chart));
                var remove=rightAction(ActionTone.REMOVE,h-42,tr("remove_line"),()->{
                    var lines=new ArrayList<>(chartDraft.series());
                    lines.remove(propertiesSeries);
                    editChart(chartDraft.name(),chartDraft.style(),lines,chartDraft.ticks());rebuildWidgets();
                });
                remove.active=!chart.series().isEmpty();
                if(remove.active){
                    int index=propertiesSeries,rangeX=15+addWidth;
                    var line=chart.series().get(index);
                    check(rangeX,h-42,remove.getX()-left-rangeX-6,tr("show_min_max_range"),line.showMinMax(),
                            ()->setChartLine(index,line.right(),line.color(),!line.showMinMax()));
                }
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
                swatch(8,y,tr("line_colour"),line.color(),false,colour->setChartLine(index,line.right(),colour,line.showMinMax()));
                row(40,y,ax-44,fit(seriesName(line.key(),""),ax-55),i==propertiesSeries,()->{propertiesSeries=index;rebuildWidgets();});
                dropdown(ax,y,w-12-ax,"series_axis_"+index,List.of(false,true),line.right(),"",
                        v->tr(v?"right_axis":"left_axis"),v->{propertiesSeries=index;setChartLine(index,v,line.color(),line.showMinMax());});
            }
            y+=17;
        }
        return y;
    }
    private void setChartLine(int index,boolean right,int colour,boolean showMinMax){
        var lines=new ArrayList<>(chartDraft.series());var line=lines.get(index);
        if(lines.stream().anyMatch(other->!other.key().equals(line.key()) && other.right()==right &&
                !net.sprocketgames.mainframe.hardware.ControlRoomLibrary.units(other.key()).equals(net.sprocketgames.mainframe.hardware.ControlRoomLibrary.units(line.key())))){
            showValidation(App.ANALYTICS,"invalid_chart");rebuildWidgets();return;
        }
        lines.set(index,new Series(line.key(),right,colour,showMinMax));editChart(chartDraft.name(),chartDraft.style(),lines,chartDraft.ticks());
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
        return format.format(average/input.sampleDivisor())+(input.percentage()?"%":"");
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
            String min=summary.count==0?"":input.sampleDivisor()>1?input.format(summary.min):number(summary.min);
            String max=summary.count==0?"":input.sampleDivisor()>1?input.format(summary.max):number(summary.max);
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
        axisLow=axis.automatic()?"":net.sprocketgames.mainframe.core.NumberText.compact(java.math.BigDecimal.valueOf(axis.low(),scale));
        axisHigh=axis.automatic()?"":net.sprocketgames.mainframe.core.NumberText.compact(java.math.BigDecimal.valueOf(axis.high(),scale));
        axisLabel=axis.label();axisThreshold=axis.threshold()==null?"":net.sprocketgames.mainframe.core.NumberText.compact(java.math.BigDecimal.valueOf(axis.threshold(),scale));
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
                    if(!input.percentage())value+=" "+net.sprocketgames.mainframe.core.NumberText.unit(units,b.mean());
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
        return value==null?"":net.sprocketgames.mainframe.core.NumberText.compact(java.math.BigDecimal.valueOf(value,scale));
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
            propertyLabel(8,y+4,tr("control_target"));
            var options=deviceChoices.values().stream().filter(StationView.Device::controllable).toList();
            dropdown(inputX,y,optionWidth,"widget_output",options,options.stream().filter(d->d.id().equals(widget.output())).findFirst().orElse(null),
                    tr("control_target"),this::name,d->updateWidget(currentWidget().bind(null,d.id())));
        }else if(widget.kind()==Kind.ICON){
            resourcePicker(8,y,w-30,"widget_icon",StarterRule.Input.ITEM_COUNT,widget.icon(),tr("choose_icon"),false,
                    id->{var live=currentWidget();updateWidget(new Widget(live.kind(),live.x(),live.y(),live.width(),live.height(),live.title(),null,null,id,live.minimum(),live.maximum(),live.holdTicks(),live.amberBelow(),live.redBelow(),live.format()));});
        }else if(widget.kind()==Kind.CHART){
            propertyLabel(8,y+4,tr("saved_chart_label"));
            var options=view.plot()==null?List.<net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Summary>of():view.plot().charts();
            dropdown(inputX,y,optionWidth,"widget_chart",options,options.stream().filter(d->d.id().equals(widget.output())).findFirst().orElse(null),tr("choose_chart"),
                    d->d.name(),d->updateWidget(currentWidget().bind(null,d.id())));
        }else if(widget.kind()!=Kind.TEXT){
            propertyLabel(8,y+4,tr("data_source"));
            var hint=widget.format().hint();
            var options=deviceChoices.values().stream().filter(d->!d.inputs().isEmpty()).toList();
            var current=options.stream().filter(d->widget.source()!=null && d.id().equals(widget.source().device())).findFirst().orElse(null);
            dropdown(inputX,y,optionWidth,"widget_source",options,current,tr("choose_source"),this::name,d->{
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
        if(app==platterOrigin)return false;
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
            var tip=String.join(" · ",cells)+" · "+locationText(panel.pos());
            lines.add(new DesktopTable.Row<>(panel.pos(),cells,0,"",DesktopPalette.MUTED,tip));
        }
        displayTable=new DesktopTable<>(font,w-16,footer-DISPLAY_TABLE_Y-5,columns,lines,"content",0,lines.size(),Integer.MAX_VALUE,DesktopTable.ROW,9);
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
        panelDraft=null;playlistSelection=null;savingPanel=false;locatingPanel=false;panelError="";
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
        if(!savingPanel && !locatingPanel){
            titleRename(new UUID(0,panel.pos()),profile.name(),48,name->{
                var d=currentPanel(panel).profile();
                panelSettings(panel,d,name,d.scale(),d.brightness(),d.interactive(),d.playlist(),d.interval(),d.cycling());
            });
        }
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
        String dimensions=tr("display_dimensions",panel.width(),panel.height());
        propertyLabel(x,y+4,fit(dimensions+" · "+tr("display_connected"),controls-(font.width(tr("locate"))+21)));
        int locateWidth=font.width(tr("locate"))+16;
        locateButton(x+controls-locateWidth,y,locateWidth,net.minecraft.core.BlockPos.of(panel.pos()),()->{
            locatingPanel=true;panelRequestDeadline=clockMillis()+4000;
            locatingDevice(App.DISPLAYS,panel.name());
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
    private final java.util.Set<Button> deviceTabs=new java.util.HashSet<>();
    private boolean deviceDetail,directoryRequested,directoryPending;
    private int queryAt;
    private String helpQuery="",article="";
    private int helpNavOffset, helpSearchOffset, helpNavMax;
    private boolean revealHelpSelection=true;
    private final java.util.Map<Button,HelpNavRow> helpNavButtons=new java.util.IdentityHashMap<>();
    private record HelpNavRow(String title,List<String> lines,boolean category,boolean selected,int y,int height,Runnable action){}
    private static final int HELP_NAV_TOP=47;
    private static int helpPaneX(int width){return Math.clamp(width*2/5,1,206);}
    private int helpNavigationOffset(){return helpQuery.isBlank()?helpNavOffset:helpSearchOffset;}
    private void scrollHelpNavigation(int value){
        if(helpQuery.isBlank())helpNavOffset=value;
        else helpSearchOffset=value;
    }
    private final java.util.Map<String,String> helpIndex=new java.util.HashMap<>();
    private List<DesktopReference.Entry> reference=List.of(), helpChapters=List.of();
    private List<String> indexedProviders=List.of();
    private net.minecraft.locale.Language indexedLanguage;
    private long indexedHelpRevision=-1;
    private int bodyStart,firstWidget,firstLabel,firstBadge,firstResource;
    private static String guide(String key,Object... args){return DesktopReference.text(key,args);}
    private void resetScroll(){windows.get(app).offset=0;}
    private int beginBody(int y){
        var win=windows.get(app);win.pixelScroll=true;win.listTop=y;bodyStart=y;
        firstWidget=building.size();firstLabel=win.labels.size();firstBadge=win.badges.size();firstResource=win.resources.size();
        return y-win.offset;
    }
    private void endBody(int y,int end){
        var win=windows.get(app);win.scrollHeight=Math.max(8,end-bodyStart);
        if(win.workMeter!=null && (win.workMeter.y<bodyStart || win.workMeter.y+5>end))win.workMeter=null;
        win.resources.subList(firstResource,win.resources.size()).removeIf(icon->icon.y<bodyStart || icon.y+16>end);
        win.listMax=Math.max(0,y+win.offset-end);
        win.offset=Math.min(win.offset,win.listMax);
        building.subList(firstWidget,building.size()).removeIf(b->b.getY()<top+bodyStart || b.getY()+b.getHeight()>top+end);
        win.selectors.removeIf(b->!building.contains(b));
        win.labels.subList(firstLabel,win.labels.size()).removeIf(l->l.y<bodyStart || l.y+9>end);
        win.badges.subList(firstBadge,win.badges.size()).removeIf(l->l.y<bodyStart || l.y+10>end);
    }
    private int resourceInfo(int y,DesktopResource resource){return resourceInfo(y,resource,w-23);}
    private int resourceInfo(int y,DesktopResource resource,int right){
        return resourceInfo(y,resource,right,false);
    }
    private int resourceInfo(int y,DesktopResource resource,int right,boolean signature){
        if(resource==null)return y;
        var win=windows.get(app);
        var lines=font.getSplitter().splitLines(signature?resource.name():resource.label(),Math.max(24,right-29),net.minecraft.network.chat.Style.EMPTY);
        win.resources.add(new ResourceIcon(8,y,resource,signature));
        int lineY=y+2;
        for(var line:lines){win.labels.add(new Label(29,lineY,line.getString()));lineY+=font.lineHeight+2;}
        return Math.max(y+18,lineY)+2;
    }
    private record ResourceIcon(int x,int y,DesktopResource resource,boolean signature){
        ResourceIcon(int x,int y,DesktopResource resource){this(x,y,resource,false);}
        ResourceIcon(int y,DesktopResource resource){this(8,y,resource,false);}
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
        int[] used={view.work(),view.usedMemoryMb()}, limits={view.capacity(),view.memoryMb()};
        String[] names={"usage","slots"},icons={"work","ram"},tips={"work_tip","slots_tip"};
        for(int i=0;i<2;i++){
            int color=(i==0 && view.waitingForWork()>0 || i==1 && (limits[i]==0 || used[i]>=limits[i]))
                    ?RED:limits[i]>0 && (long)used[i]*5>=4L*limits[i]?AMBER:NEUTRAL;
            badge(x,y+14*(i+1),icons[i],i==0?guide(names[i],used[i],limits[i]):guide(names[i],memory(used[i]),memory(limits[i])),color,guide(tips[i]));
        }
        var storage=view.overallStorage();
        String stored=storage==null?tr("unavailable"):storage.installed()==0 && storage.complete()?guide("no_drive"):
                hw("storage.help_summary",HardwareAssemblies.storageRatio(storage));
        int state=storage==null?NEUTRAL:!storage.complete()?AMBER:
                storage.capacityMb()>0 && storage.usedMb()>=storage.capacityMb()?RED:
                storage.capacityMb()>0 && storage.usedMb()*5>=4*storage.capacityMb()?AMBER:NEUTRAL;
        badge(x,y+42,"drive",stored,state,guide("storage_tip"));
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
    private void requestDirectory(int offset){
        directoryRequested=true;directoryPending=false;lastDirectoryRequest=age;
        var window=windows.get(App.DEVICES);
        String sort=window==null?"":(window.tableDescending?"-":"")+window.tableSort;
        send(Action.DIRECTORY,null,offset,sort+"\n"+directoryQuery(),match.encode());
    }
    private void inspectDevice(){
        directoryRequested=true;
        if(device==null)return;
        boolean source=deviceRole.equals("sensor") || net.sprocketgames.mainframe.manufacturing.MachineKind.isMachine(deviceRole);
        int reading=detailTab.equals("readings") && previewInput!=null?previewInput.ordinal():StarterRule.Input.values().length;
        send(Action.INSPECT,device,deviceRole.equals("bridge")?-2:source?reading:-1,previewResource,new byte[0]);
    }
    private static List<StationView.Device> uniqueHubRows(List<StationView.Device> rows){
        var result=new ArrayList<StationView.Device>();
        var groupRows=new java.util.HashMap<UUID,Integer>();
        for(var row:rows){
            if(!row.group()){result.add(row);continue;}
            Integer prior=groupRows.get(row.id());
            if(prior==null){groupRows.put(row.id(),result.size());result.add(row);continue;}
            var existing=result.get(prior);
            boolean prefer=row.connected()&&!existing.connected()
                    || row.connected()==existing.connected()&&!row.inputs().isEmpty()&&existing.inputs().isEmpty()
                    || row.connected()==existing.connected()&&row.inputs().isEmpty()==existing.inputs().isEmpty()
                    && row.role().equals("sensor")&&!existing.role().equals("sensor");
            if(prefer)result.set(prior,row);
        }
        return List.copyOf(result);
    }
    private void devices(){
        if(interfaceView!=null){
            button(8,23,50,guide("back"),this::backFromInterface);
            var selected=configurationDevice;
            if(selected!=null){
                boolean child=parentDeviceView!=null;
                var target=child?selected.targetPort():selected.id();
                int locateWidth=font.width(tr("locate"))+16;
                if(target!=null)locateButton(w-8-locateWidth,23,locateWidth,interfaceView.pos(),()->{
                    locatingDevice(App.DEVICES,interfaceView.name());
                    send(Action.LOCATE,target,interfaceView.resourceInterface()?2:interfaceView.sensor()?0:1,"",new byte[0]);
                }).active=minecraft.level!=null && selected.dimension().equals(StationPlatform.clientDimension(minecraft.level));
                var inspection=view.inspection();
                if(!interfaceView.resourceInterface() && inspection!=null && inspection.id().equals(selected.id())){
                    int available=w-74-locateWidth;
                    String bindings=inspection.bindings().isEmpty()?guide("no_bindings"):guide("bindings",String.join(", ",inspection.bindings()));
                    windows.get(app).labels.add(new Label(64,27,fit(bindings,Math.max(0,available)),DesktopPalette.MUTED,bindings));
                }
            }
            var bounds=new Bounds(left,top+14,w,h-14);
            if(!bounds.equals(interfaceBounds)){
                interfaceBounds=bounds;
                interfaceControls.clear();
                var buttons=new java.util.ArrayList<Button>();
                interfacePanel=new net.sprocketgames.mainframe.client.PeripheralPanel(font,bounds.x,bounds.y,bounds.w,bounds.h,
                        interfaceView,buttons::add,interfaceControls::add,StationPlatform::sendInterface,
                        ()->{},()->{},StationPlatform::interfaceChemicalName);
                interfaceControls.addAll(buttons.subList(2,buttons.size()));
            }
            titleRename(interfaceView.session(),interfaceView.name(),48,
                    name->interfacePanel.request(net.sprocketgames.mainframe.runtime.PeripheralConfig.Operation.RENAME,0,name));
            building.addAll(interfaceControls);
            return;
        }
        if(configurationDevice!=null){
            button(8,23,50,guide("back"),this::backFromInterface);
            var selected=configurationDevice;
            int y=deviceLocation(selected,heading(46,deviceTitle(selected)));
            paragraph(y,!selected.connected()?guide("lost_link",deviceTitle(selected)):
                    view.notice().equals("device_inaccessible")?tr("device_inaccessible"):tr("devices_searching"));
            return;
        }
        var rows=view.directoryOpen()?view.directory():deviceChoices.values().stream().filter(d->!d.role().equals("system")).toList();
        if(!view.directoryOpen() && (roleFilter.isEmpty() || roleFilter.equals("group")))rows=uniqueHubRows(rows);
        if(deviceDetail && deviceRole.equals("bridge")){
            var bridge=view.bridge();
            if(bridge!=null && bridge.id().equals(device))
                titleRename(bridge.id(),bridge.name(),40,name->send(Action.BRIDGE_CONFIG,bridge.id(),bridge.frequency(),name,new byte[0]));
            int y=23;
            if(!view.localBridge()){
                button(8,y,50,guide("back"),()->{deviceDetail=false;resetScroll();requestDirectory(view.directoryStart());rebuildWidgets();});
                y+=21;
            }
            y=beginBody(y);
            if(bridge==null || !bridge.id().equals(device))y=paragraph(y,tr("device_inaccessible"));
            else y=bridgeSettings(bridge,y);
            endBody(y,h-10);return;
        }
        if(deviceDetail){
            var current=selectedDevice();
            int headerY=25;
            if(view.localSensor()==null){
                int backX=w-8-42;
                button(backX,23,42,guide("back"),()->{deviceDetail=false;resetScroll();requestDirectory(view.directoryStart());rebuildWidgets();});
                if(current!=null)headerY=deviceHeader(current,backX);
                else headerY=46;
            }else if(current!=null){
                headerY=heading(headerY,deviceTitle(current)+" · "+deviceType(current));
                headerY=deviceLocation(current,headerY);
            }
            if(current!=null && current.connected() && !current.machine())
                titleRename(current.id(),current.name(),48,name->send(Action.RENAME,current.id(),0,name,new byte[0]));
            if(current!=null && detailTab.equals("readings") && current.connected()){
                deviceReadings(current,headerY);return;
            }
            int y=beginBody(headerY);
            if(current==null)y=paragraph(y,guide("no_reading"));
            else y=deviceDetails(current,y);
            endBody(y,h-10);return;
        }
        int roleWidth=Math.max(font.width(guide("group")),font.width(tr("resource_interface")))+22;
        int statusWidth=Math.max(font.width(guide("offline")),font.width(guide("online")))+22;
        int searchWidth=w-roleWidth-statusWidth-30;
        boolean inline=searchWidth>=90;
        int filtersY=inline?23:43,roleX=inline?12+searchWidth:8;
        searchField(23,inline?searchWidth:w-16,"search_devices",equipmentQuery,text->{equipmentQuery=text;queueDirectory();});
        dropdown(roleX,filtersY,roleWidth,"role_filter",List.of("","sensor","actuator","manufacturing","resource_interface","group","bridge"),roleFilter,"",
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
        for(var d:view.directoryOpen()?rows:sortedRows(rows,win,sort.thenComparing(this::deviceTitle))){
            String status=d.role().equals("resource_interface")?tr("interface_reachable"):guide(d.connected()?"online":"offline");
            var icon=!d.group() && (d.role().equals("sensor") || d.role().equals("actuator"))
                    ?DesktopResource.lookup("block","mainframe:"+d.role()):equipment(d);
            String tip=deviceTitle(d)+" · "+deviceType(d)+" · "+status;
            lines.add(new DesktopTable.Row<>(d,List.of(deviceTitle(d),deviceType(d),status),icon==null?0:12,"",
                    d.connected()?DesktopPalette.MUTED:AMBER,tip,icon));
        }
        int footer=h-8;
        int roleColumn=Math.max(77,Math.max(font.width(guide("group")),font.width(tr("resource_interface")))+12);
        int statusColumn=Math.max(62,font.width(guide("offline"))+10);
        buildDirectoryTable(y,footer,List.of("device","role","status"),List.of(85,roleColumn,statusColumn),lines,"device",
                view.directoryOpen()?view.directoryStart():0,view.directoryOpen()?view.directoryTotal():lines.size(),48);
        if(rows.isEmpty())paragraph(y+23,view.notice().equals("network_rechecking")?tr("network_rechecking"):!view.powered()?tr("offline"):
                view.directoryPending()?tr("devices_searching"):guide(matching && directoryQuery().isBlank()?(match.input()!=null?"no_measurement":"no_action"):"no_devices"));
    }
    private int bridgeSettings(net.sprocketgames.mainframe.runtime.WirelessBridges.View bridge,int y){
        if(!bridge.id().equals(bridgeDraftId)){
            bridgeDraftId=bridge.id();bridgeFrequencyDraft=null;
        }
        int right=w-16;
        int x=14+font.width(tr("frequency"));
        propertyLabel(8,y+4,tr("frequency"));
        String saved=bridge.frequency()==0?"":Integer.toString(bridge.frequency());
        folder=field(x,y,Math.min(115,right-x),tr("frequency"),bridgeFrequencyDraft==null?saved:bridgeFrequencyDraft);
        folder.setMaxLength(10);folder.setFilter(text->text.isEmpty() || text.chars().allMatch(ch->ch>='0' && ch<='9'));
        var editFrequency=folder;
        y+=23;
        y=paragraph(y,tr("bridge_status."+bridge.status()));
        if(!bridge.peer().isEmpty())y=paragraph(y,tr("bridge_peer",bridge.peer(),Math.round(bridge.distance())));
        int saveWidth=font.width(tr("save"))+16;
        var save=button(right-saveWidth,y+4,saveWidth,tr("save"),()->{
            String text=editFrequency.getValue();
            try{
                int frequency=text.isEmpty()?0:Integer.parseInt(text);
                send(Action.BRIDGE_CONFIG,bridge.id(),frequency,bridge.name(),new byte[0]);
            }catch(NumberFormatException invalid){showValidation(App.DEVICES,"bridge_frequency_invalid");}
        });
        save.active=!editFrequency.getValue().equals(saved);
        editFrequency.setResponder(text->{bridgeFrequencyDraft=text;save.active=!text.equals(saved);});
        return y+25;
    }
    private String deviceTitle(StationView.Device d){
        return d.name().isEmpty() && !d.blockName().isEmpty()?Component.translatable(d.blockName()).getString():name(d);
    }
    private String deviceType(StationView.Device d){
        return d.machine()?Component.translatable(d.blockName()).getString():d.group()?guide("group"):tr(d.role());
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
        int width=font.width(tr("locate"))+16,x=w-8-width;
        propertyLabel(8,y+4,fit(dimensionName(d.dimension()),x-13));
        deviceLocate(d,x,y,width);
        return y+20;
    }
    private void deviceLocate(StationView.Device d,int x,int y,int width){
        var locate=locateButton(x,y,width,new net.minecraft.core.BlockPos(d.x(),d.y(),d.z()),()->{
            locatingDevice(App.DEVICES,d.name().isBlank() && !d.blockName().isBlank()?Component.translatable(d.blockName()).getString():name(d));
            send(Action.LOCATE,d.id(),d.role().equals("resource_interface")?2:d.role().equals("sensor")?0:1,"",new byte[0]);
        });
        locate.active=minecraft.level!=null && d.dimension().equals(StationPlatform.clientDimension(minecraft.level));
    }
    private int deviceHeader(StationView.Device d,int backX){
        var win=windows.get(app);
        int locate=font.width(tr("locate"))+14,right=backX-4-locate;
        deviceLocate(d,right,23,locate);
        boolean machine=net.sprocketgames.mainframe.manufacturing.MachineKind.isMachine(d.role());
        int shortcut=font.width(tr("manufacturing"))+14;
        int nameX=28;
        boolean wrap=machine && right-4-shortcut<nameX+5+font.width(deviceTitle(d));
        if(machine){
            var inspection=deviceInspection(d);
            var target=inspection==null?null:inspection.manufacturingId();
            int x=wrap?w-8-shortcut:right-shortcut-4;
            button(x,wrap?44:23,shortcut,tr("manufacturing"),()->{
                machineSearch="";machineFirst=0;
                tab(App.MANUFACTURING);
                selectMachine(target);
            }).active=d.connected() && target!=null;
            if(!wrap)right=x;
        }
        var icon=!d.group() && (d.role().equals("sensor") || d.role().equals("actuator"))
                ?DesktopResource.lookup("block","mainframe:"+d.role()):equipment(d);
        if(icon!=null)win.resources.add(new ResourceIcon(8,23,icon));
        win.labels.add(new Label(nameX,27,fit(deviceTitle(d),right-nameX-5),positions.chrome.accent,deviceTitle(d)));
        var tabs=new ArrayList<String>();tabs.add("details");
        if(d.connected() && !d.inputs().isEmpty())tabs.add("readings");
        if(d.connected() && d.role().equals("sensor"))tabs.add("settings");
        if(!tabs.contains(detailTab))detailTab="details";
        int x=8;
        for(String key:tabs){
            String text=key.equals("details")?tr("device_overview"):key.equals("readings")?tr("live_readings"):guide(key);
            int width=font.width(text)+20;
            deviceTabs.add(row(x,44,width,text,key.equals(detailTab),()->{
                detailTab=key;resetScroll();refreshWindow(App.DEVICES);rebuildWidgets();
            }));
            x+=width+3;
        }
        return 66;
    }
    private StationView.Inspection deviceInspection(StationView.Device d){
        var i=view.inspection();
        return i!=null && i.id().equals(d.id()) && i.role().equals(d.role())?i:null;
    }
    private String deviceValue(StationView.Device d,StationView.DeviceReading sample){
        var input=sample.input();
        if(input.binary())return Component.translatable(sample.value()==0?"gui.no":"gui.yes").getString();
        String value=input.format(sample.value());
        if(input.percentage())return value;
        String unit=net.sprocketgames.mainframe.hardware.ControlRoomLibrary.units(new Channel(d.id(),input,""));
        if(unit.isBlank() || unit.equals(input.name()))return value;
        return value+" "+net.sprocketgames.mainframe.core.NumberText.unit(unit,sample.value());
    }
    private void deviceReadings(StationView.Device d,int y){
        var i=deviceInspection(d);
        var lines=new ArrayList<DesktopTable.Row<Runnable>>();
        for(var input:d.inputs()){
            var sample=i==null?null:i.readings().stream().filter(r->r.input()==input).findFirst().orElse(null);
            String label=DesktopReference.measurement(input);
            boolean valid=sample!=null && sample.available();
            String value=valid?deviceValue(d,sample):"-";
            if(valid && !input.binary()){
                String unit=net.sprocketgames.mainframe.hardware.ControlRoomLibrary.units(new Channel(d.id(),input,""));
                if(label.endsWith(" ("+unit+")"))label=label.substring(0,label.length()-unit.length()-3);
            }
            String tip=label+"  "+value+(valid?"\n"+guide("age",sample.age()):"");
            if(input.selectable()){
                label+="  ▾";
                if(input==previewInput && !previewResource.isEmpty())label+="  "+previewResource;
            }
            lines.add(new DesktopTable.Row<>(()->{
                if(input.selectable()){previewInput=input;previewResource="";inspectDevice();rebuildWidgets();}
            },List.of(label,value),0,"",DesktopPalette.MUTED,tip));
        }
        int bottom=h-4;
        if(previewInput!=null && previewInput.selectable() && d.inputs().contains(previewInput)){
            bottom-=38;
            resourcePicker(8,bottom,Math.min(200,w-16),"device_resource",previewInput,previewResource,tr("any_resource"),true,id->{previewResource=id;inspectDevice();});
        }
        buildDirectoryTable(y,bottom,List.of("measurement","reading_value"),List.of(100,Math.min(126,w/3)),lines,"measurement",0,lines.size(),Integer.MAX_VALUE,12);
    }
    private int deviceField(int x,int y,int width,String key,String value){
        var labels=windows.get(app).labels;
        int split=Math.min(width>=200 || x!=8?87:74,width-64);
        labels.add(new Label(x,y,fit(key,split-4),DesktopPalette.MUTED,key));
        labels.add(new Label(x+split,y,fit(value,width-split),DesktopPalette.TEXT,value));
        return y+15;
    }
    private int deviceDetails(StationView.Device d,int y){
        if(d.role().equals("recall_pad"))return paragraph(y,Component.translatable("mainframe.tooltip.purpose.recall_pad").getString());
        var inspection=deviceInspection(d);
        int width=deviceDetailWidth();
        if(detailTab.equals("settings")){
            if(d.role().equals("sensor")){
                if(inspection!=null && inspection.detectionRange()>0
                        && inspection.input()==net.sprocketgames.mainframe.core.StarterRule.Input.PLAYER_NEARBY){
                    var rangeLabel=Component.translatable(net.sprocketgames.mainframe.runtime.PeripheralSettings.RANGE_LABEL).getString();
                    propertyLabel(8,y,rangeLabel);y+=11;
                    var range=dropdown(8,y,Math.min(130,width),"detection_range",
                            net.sprocketgames.mainframe.core.PlayerDetectionRange.OPTIONS,inspection.detectionRange(),"",
                            value->net.sprocketgames.mainframe.runtime.PeripheralSettings.rangeText(value).getString(),
                            value->send(Action.DETECTION_RANGE,d.id(),value,"",new byte[0]));
                    if(range!=null){
                        var tip=Component.translatable(net.sprocketgames.mainframe.runtime.PeripheralSettings.RANGE_TOOLTIP);
                        buttonTips.put(range,tip.getString());
                        range.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tip));
                    }
                    y+=20;
                }
                if(d.connected() && d.pollTicks()>0){
                    propertyLabel(8,y,tr("poll_interval_label"));y+=11;
                    dropdown(8,y,Math.min(130,width),"poll_interval",ProgramBook.POLL_INTERVALS,d.pollTicks(),"",interval->tr("poll",duration(interval)),
                            interval->send(Action.POLL,device,interval,"",new byte[0]));y+=20;
                    if(view.effectivePoll()>0 && view.effectivePoll()!=d.pollTicks())
                        y=paragraph(y,tr("logging_poll",duration(d.pollTicks()),duration(view.effectivePoll())));
                }
            }
            return y;
        }
        int gap=36;
        boolean pair=width>=364 && font.width(deviceType(d))+74+gap+156<=width;
        int col=pair?(width-gap)/2+7:width;
        int second=pair?width-col-gap:width;
        int start=y+3;
        y=deviceField(8,start,col,tr("device_type"),deviceType(d));
        y=deviceField(8,y,col,tr("device_dimension"),dimensionName(d.dimension()));
        y=deviceField(8,y,col,tr("device_connection"),guide(d.connected()?"online":"offline"));
        if(!d.machine() && !d.blockName().isEmpty())y=deviceField(8,y,col,tr("device_target"),Component.translatable(d.blockName()).getString());
        if(!d.face().isEmpty())y=deviceField(8,y,col,tr("device_face"),d.face());
        if(inspection==null)return y;
        int x=pair?8+col+gap:8,other=pair?start:y;
        if(d.machine()){
            for(var r:inspection.readings())if(r.available()){
                String key=switch(r.input()){
                    case MANUFACTURING_WORKING -> "device_active";
                    case CPU_WORK -> "device_cpu";
                    case MANUFACTURING_RATE -> "device_rate";
                    default -> "";
                };
                if(!key.isEmpty())other=deviceField(x,other,second,tr(key),deviceValue(d,r));
            }
        }
        if(d.role().equals("actuator")){
            if(inspection.signal()>=0)other=deviceField(x,other,second,tr("device_signal"),Integer.toString(inspection.signal()));
            if(inspection.gate()!=null){
                other=deviceField(x,other,second,tr("device_gate"),guide(inspection.gate()?"open":"closed"));
                other=deviceField(x,other,second,tr("device_profile"),guide(inspection.mode().equals("ANY")?"any_item":inspection.mode().toLowerCase(java.util.Locale.ROOT)));
            }
        }
        y=Math.max(y,other)+4;
        if(d.machine() && inspection.signal()>=0){
            y=heading(y,tr("device_operation"));
            var active=inspection.readings().stream().filter(r->r.input()==StarterRule.Input.MANUFACTURING_WORKING && r.available()).findFirst();
            String status=inspection.signal()==0?tr("production_held"):active.map(r->tr(r.value()>0?"device_running":"device_idle")).orElse(tr("production_allowed"));
            y=deviceField(8,y,width,tr("device_status"),status);
        }
        if(d.controllable() && !d.authority().isEmpty())y=deviceField(8,y,width,tr("device_control"),tr("source."+d.authority()));
        for(var r:inspection.readings())if(d.machine() && r.available() && r.value()>0 && switch(r.input()){
            case MANUFACTURING_MISSING,MANUFACTURING_FULL,MANUFACTURING_LIMITED,MANUFACTURING_PAUSED,MANUFACTURING_BLOCKED -> true;
            default -> false;
        })y=deviceField(8,y,width,tr("device_restrictions"),DesktopReference.measurement(r.input()));
        for(String id:inspection.items()){
            var item=DesktopResource.lookup("item",id);
            if(item!=null)y=paragraph(y,item.name());
        }
        if(d.group())y=paragraph(heading(y, tr("device_members")),String.join(", ",inspection.members()));
        if(!inspection.bindings().isEmpty())y=paragraph(heading(y,tr("device_automations")),String.join(", ",inspection.bindings()));
        return y;
    }
    private StationView.Device selectedDevice(){
        var directory=view.directoryOpen()?view.directory().stream():java.util.stream.Stream.<StationView.Device>empty();
        return java.util.stream.Stream.concat(java.util.stream.Stream.ofNullable(view.inspectedDevice()),
                java.util.stream.Stream.concat(directory,deviceChoices.values().stream()))
                .filter(d->d.id().equals(device) && d.role().equals(deviceRole)).findFirst().orElse(null);
    }
    private String deviceArticle(StationView.Device d){
        if(d.role().equals("resource_interface"))return "hardware.resource_interface";
        if(d.role().equals("recall_pad"))return "recall_pad";
        if(d.role().equals("bridge"))return "hardware.wireless";
        if(d.role().equals("actuator"))return d.hasPort()?"gate":"redstone";
        if(d.machine() && !detailTab.equals("readings"))return "app.manufacturing";
        if(d.inputs().isEmpty())return "app.devices";
        var input=detailTab.equals("readings")
                ?d.inputs().contains(previewInput)?previewInput:d.inputs().getFirst()
                :d.inputs().stream().filter(value->!DesktopReference.group(value).equals("environment")).findFirst().orElse(d.inputs().getFirst());
        return input.systemOnly()?"input."+DesktopReference.measurementArticleKey(input):"input."+DesktopReference.key(input);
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
                if(interfaceView!=null && interfaceView.resourceInterface())
                    yield "hardware.resource_interface";
                if(interfaceView==null && configurationDevice!=null
                        && configurationDevice.role().equals("resource_interface"))
                    yield "hardware.resource_interface";
                var current=deviceDetail?selectedDevice():null;
                yield current==null?"app.devices":deviceArticle(current);
            }
            case MANUFACTURING -> {
                var detail=view.production()==null?null:view.production().detail();
                yield detail==null?"app.manufacturing":biologicalWindow()?"app.biology":showMachineSettings?"production.io":"production."+detail.machine().type();
            }
            case PROGRAMS, MONITOR, ANALYTICS, DISPLAYS, PORT, SETTINGS, MINING, PROCESSES -> "app."+DesktopReference.key(item);
            case HELP, MIGRATION -> null;
            case CATALOGUE -> "production.material_synthesiser";
            case BIOLOGY -> "app.biology";
            case SIMULATION -> "app.simulation";
            case HARDWARE_ACCESS -> "advanced_computer";
            case ORDERS,CARTOGRAPHY -> "app."+DesktopReference.key(item);
        };
    }
    private void showArticle(String id){
        selectHelpEntry(id,-1,true);
        tab(App.HELP);
    }
    private void ensureHelpProgress(){
        if(guideProgress!=null)return;
        UUID playerId=minecraft.player==null?minecraft.getUser().getProfileId():minecraft.player.getUUID();
        guideProgress=new GuideProgress(minecraft.gameDirectory.toPath(),playerId);
        article=guideProgress.article();
        var references=helpReference();
        boolean valid=java.util.stream.Stream.concat(helpChapters.stream(),references.stream())
                .anyMatch(entry->entry.id().equals(article));
        if(!valid){
            article="chapter.help_discovery";
            int chapter=java.util.stream.IntStream.range(0,DesktopReference.CHAPTERS.size())
                    .filter(i->DesktopReference.CHAPTERS.get(i).slug().equals("help_discovery")).findFirst().orElse(0);
            guideProgress.select(article,chapter);
            if(!guideProgress.expanded(DesktopReference.HelpGroup.GETTING_STARTED))
                guideProgress.toggle(DesktopReference.HelpGroup.GETTING_STARTED);
        }
    }
    private void selectHelpEntry(String id,int chapter,boolean reveal){
        ensureHelpProgress();
        var win=windows.get(App.HELP);
        boolean wasLive=liveHelpArticle();
        if(!article.equals(id) && win!=null)win.offset=0;
        article=id;
        if(win!=null && visible(App.HELP) && !view.guideOnly() && view.powered() && wasLive!=liveHelpArticle())
            request(Action.REFRESH);
        guideProgress.select(id,chapter);
        if(reveal){
            helpQuery="";
            helpReference().stream().filter(entry->entry.id().equals(id)).findFirst().ifPresent(entry->{
                var group=DesktopReference.helpGroup(entry);
                if(!guideProgress.expanded(group))guideProgress.toggle(group);
            });
            revealHelpSelection=true;
        }
        if(focused==App.HELP && win!=null)rebuildWidgets();
    }
    private int helpHeading(int y,String title){
        return heading(y+font.lineHeight+2,title);
    }
    private int helpRow(int y,String title,Runnable action){
        if(y>=bodyStart && y+16<=h-9)row(8,y,w-30,fit(title,w-38),false,action);
        return y+18;
    }
    private void findDevices(DesktopReference.Entry entry){
        match=new DeviceCapability(entry.input(),entry.action());equipmentQuery="";roleFilter="";statusFilter="";
        deviceDetail=false;tab(App.DEVICES);resetScroll();requestDirectory(0);rebuildWidgets();
    }
    private List<DesktopReference.Entry> helpReference(){
        var language=net.minecraft.locale.Language.getInstance();
        if(language!=indexedLanguage || indexedHelpRevision!=HelpIndexCache.revision() || !view.providers().equals(indexedProviders)){
            var index=HelpIndexCache.get(view.providers());
            reference=index.reference();helpChapters=index.chapters();
            indexedLanguage=language;indexedProviders=view.providers();indexedHelpRevision=HelpIndexCache.revision();
            helpIndex.clear();helpIndex.putAll(index.search());
        }
        return reference;
    }
    private void help(){
        ensureHelpProgress();
        helpReference();
        var win=windows.get(app);
        int paneX=helpPaneX(w);
        buildHelpNavigation(paneX);
        int firstLabel=win.labels.size();
        var selected=java.util.stream.Stream.concat(helpChapters.stream(),reference.stream())
                .filter(entry->entry.id().equals(article)).findFirst().orElse(null);
        left+=paneX;w-=paneX;
        try{
            buildHelpReading(win,selected);
        }finally{
            left-=paneX;w+=paneX;
        }
        win.labels.subList(firstLabel,win.labels.size()).replaceAll(l->new Label(l.x+paneX,l.y,l.text,l.color,l.tip));
        win.resources.replaceAll(icon->new ResourceIcon(icon.x+paneX,icon.y,icon.resource,icon.signature));
        win.badges.replaceAll(badge->new Badge(badge.x+paneX,badge.y,badge.icon,badge.text,badge.color,badge.tip));
    }
    private void buildHelpReading(Window win,DesktopReference.Entry selected){
        int firstReadingWidget=building.size(),firstReadingLabel=win.labels.size(),offset=win.offset;
        renderHelpReading(selected);
        if(win.offset!=offset){
            building.subList(firstReadingWidget,building.size()).clear();
            win.labels.subList(firstReadingLabel,win.labels.size()).clear();
            win.resources.clear();win.badges.clear();win.diagram.clear();win.cableDiagram=-1;
            renderHelpReading(selected);
        }
    }
    private void renderHelpReading(DesktopReference.Entry selected){
        if(selected==null){endBody(beginBody(24),h-9);return;}
        boolean guidedArticle=selected.id().startsWith("chapter.");
        int y=heading(beginBody(24),selected.title());
        if(!standalone() && !guidedArticle && (selected.input()!=null || !selected.action().isEmpty()))
            y=helpRow(y,guide("matches"),()->findDevices(selected));
        for(String paragraph:selected.text().split("\n\n",-1)){
            y=paragraph(y,paragraph)+3;
        }
        if(!guidedArticle){
            var examples=DesktopReference.constructionExamples(selected.id());
            for(var example:examples){
                var label=examples.size()==1?guide("construction_guide"):guide("construction_example",
                        Component.translatable("mainframe.board."+example.key()).getString());
                y=helpRow(y,label,()->net.sprocketgames.mainframe.hardware.GuideAccess.openReference(example));
            }
        }
        if(!guidedArticle && selected.section()==DesktopReference.Section.INTEGRATIONS){
            y=helpHeading(y,guide("mod_readings"));
            for(var entry:reference)if(entry.input()!=null && selected.id().equals("integration."+DesktopReference.provider(entry.input())))
                y=helpRow(y,entry.title(),()->selectHelpEntry(entry.id(),-1,true));
        }
        if(DesktopReference.showsIntroEquipment(selected)){
            y=helpHeading(y,guide("equipment_examples"));
            for(String id:selected.equipment())y=resourceInfo(y,DesktopResource.lookup("item",id));
        }
        for(var part:selected.parts()){
            y=helpHeading(y,guide(part.heading()));y=paragraph(y,part.body());
            if(part.heading().equals("compatible") && !selected.equipment().isEmpty())
                y=helpHeading(y,guide("equipment_examples"));
            if(part.heading().equals("compatible") || part.heading().equals("needs") || part.heading().equals("requires") && selected.section()==DesktopReference.Section.APPLICATIONS)
                for(String id:selected.equipment())y=resourceInfo(y,DesktopResource.lookup("item",id));
            if(part.heading().equals("how"))for(String id:selected.resources())y=resourceInfo(y,DesktopResource.lookup(DesktopReference.resourceFamily(selected),id));
            if(part.heading().equals("settings_heading"))y=helpDiagram(y,selected.id());
            if(part.heading().equals("cables.rules")){
                windows.get(app).cableDiagram=y+4;
                y+=86;
            }
        }
        if(!standalone() && DesktopReference.showsLiveSummary(selected)){
            y=helpHeading(y,guide("actual"));y=healthBadges(8,y);
        }
        if(!standalone() && selected.section()==DesktopReference.Section.APPLICATIONS)
            y=helpRow(y,label(App.HARDWARE),()->tab(App.HARDWARE));
        endBody(y,h-9);
    }

    private void buildHelpNavigation(int paneX){
        helpNavButtons.clear();
        var searchField=field(10,25,paneX-22,guide("search_help"),helpQuery);
        searchField.setHint(Component.literal(guide("search_help")).withStyle(style->style.withColor(0x829194)));
        numberBoxes.put(new NumberKey(null,-1,"search_help",false),searchField);
        searchField.setResponder(value->{helpQuery=value;helpSearchOffset=0;rebuildWidgets();});
        String query=helpQuery.strip().toLowerCase(java.util.Locale.ROOT);
        boolean searching=!query.isEmpty();
        List<HelpNavRow> navigation=new ArrayList<>();
        int y=HELP_NAV_TOP;
        if(!view.guideOnly()){
            String catalogue=net.sprocketgames.mainframe.manufacturing.MaterialRouteText.text("title").getString();
            if(!searching || catalogue.toLowerCase(java.util.Locale.ROOT).contains(query)){
                var item=helpNavRow(catalogue,false,false,y,paneX,()->tab(App.CATALOGUE));
                navigation.add(item);
                y+=item.height();
            }
        }
        for(var group:DesktopReference.HelpGroup.values()){
            boolean chapters=group==DesktopReference.HelpGroup.GETTING_STARTED;
            List<DesktopReference.Entry> entries=chapters?helpChapters:
                    reference.stream().filter(entry->DesktopReference.helpGroup(entry)==group).toList();
            var matches=entries.stream().filter(entry->!searching || helpIndex.get(entry.id()).contains(query)).toList();
            if(searching && matches.isEmpty())continue;
            boolean expanded=searching || guideProgress.expanded(group);
            String header=(expanded?"− ":"+ ")+guide(DesktopReference.groupKey(group));
            var category=helpNavRow(header,true,false,y,paneX,()->{
                guideProgress.toggle(group);
                rebuildWidgets();
            });
            navigation.add(category);y+=category.height();
            if(!expanded)continue;
            for(var entry:matches){
                int chapter=chapters?entries.indexOf(entry):-1;
                String title=chapters?(chapter+1)+". "+entry.title():entry.title();
                var item=helpNavRow(title,false,entry.id().equals(article),y,paneX,
                        ()->selectHelpEntry(entry.id(),chapter,false));
                navigation.add(item);y+=item.height();
            }
            if(matches.isEmpty() && group==DesktopReference.HelpGroup.INTEGRATIONS){
                var empty=helpNavRow(guide("no_integrations"),false,false,y,paneX,null);
                navigation.add(empty);y+=empty.height();
            }
        }
        if(navigation.isEmpty()){
            var empty=helpNavRow(guide("none"),false,false,y,paneX,null);
            navigation.add(empty);y+=empty.height();
        }
        int bottom=Math.max(HELP_NAV_TOP,h-9);
        helpNavMax=Math.max(0,y-bottom);
        if(revealHelpSelection && !searching){
            for(var item:navigation)if(item.selected()){
                if(item.y()<HELP_NAV_TOP+helpNavOffset)helpNavOffset=item.y()-HELP_NAV_TOP;
                else if(item.y()+item.height()>bottom+helpNavOffset)helpNavOffset=item.y()+item.height()-bottom;
                break;
            }
            revealHelpSelection=false;
        }
        int offset=Math.clamp(helpNavigationOffset(),0,helpNavMax);
        scrollHelpNavigation(offset);
        for(var item:navigation){
            int first=Math.max(HELP_NAV_TOP,item.y()-offset);
            int last=Math.min(bottom,item.y()+item.height()-offset);
            if(first>=last)continue;
            var widget=button(7,first,paneX-17,item.title(),item.action()==null || searching && item.category()?()->{}:item.action());
            if(widget==null)continue;
            widget.setHeight(last-first);
            widget.active=item.action()!=null && (!searching || !item.category());
            helpNavButtons.put(widget,item);
        }
    }
    private HelpNavRow helpNavRow(String title,boolean category,boolean selected,int y,int paneX,Runnable action){
        var lines=font.getSplitter().splitLines(title,Math.max(12,paneX-(category?25:34)),net.minecraft.network.chat.Style.EMPTY)
                .stream().map(line->line.getString()).toList();
        return new HelpNavRow(title,lines,category,selected,y,Math.max(16,lines.size()*(font.lineHeight+1)+6),action);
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
    private AutomationPresentation graphView(){
        var language=net.minecraft.locale.Language.getInstance();
        if(presentedDraft!=draft || presentedView!=view || presentedUnit!=timeUnit || presentedLanguage!=language || dirty!=presentedDirty){
            presentation=new AutomationPresentation(draft,view,deviceChoices.values(),this::name,this::bindingEquipment,
                    this::duration,!dirty && draft.enabled() && draftRevision==view.revision(),bottomOnly);
            presentedDraft=draft;presentedView=view;presentedUnit=timeUnit;presentedLanguage=language;presentedDirty=dirty;
        }
        return presentation;
    }
    private void editor(){
        if(draft==null)return;
        editorChanged=false;
        var layout=editorLayout();
        var data=graphView();
        if(fitOnOpen){fitGraph();fitOnOpen=false;}
        if(selectedWire!=null && !data.graph.edges.contains(selectedWire))selectedWire=null;
        int saveWidth=font.width(tr("save"))+16;
        int enableWidth=font.width(tr("save_enable"))+16;
        int enableX=w-7-enableWidth,saveX=enableX-4-saveWidth;
        int saveY=layout.compact()?58:34;
        int priorityX=(layout.compact()?w-7:saveX-6)-60;
        int folderX=11+(priorityX-16)*3/5;
        propertyLabel(7,23,tr("name"));
        propertyLabel(folderX,23,tr("folder_field"));
        propertyLabel(priorityX,23,ui("priority"));
        field=field(7,34,folderX-11,dirty && draftNameText!=null?draftNameText:draft.name());
        folder=field(folderX,34,priorityX-folderX-5,tr("folder_field"),draft.folder());
        folder.setHint(Component.translatable("mainframe.station.optional").withStyle(style->style.withColor(0x829194)));
        field.setResponder(value->{draftNameText=value;if(!value.isBlank())draft=draft.describe(value,draft.folder(),draft.priority());markDirty();});
        folder.setResponder(value->{draft=draft.describe(draft.name(),value,draft.priority());markDirty();});
        var priority=dropdown(priorityX,34,60,"priority",java.util.stream.IntStream.range(0,16).boxed().toList(),
                draft.priority(),"",Object::toString,value->{
                    draft=draft.describe(draft.name(),draft.folder(),value);markDirty();
                });
        buttonTips.put(priority,ui("priority_hint"));
        saveControl=button(saveX,saveY,saveWidth,tr("save"),this::save);
        saveControl.active=dirty;
        buttonTips.put(saveControl,ui("save_hint"));
        enableControl=button(enableX,saveY,enableWidth,tr(dirty?"save_enable":draft.enabled()?"disable":"enable"),()->{
            if(!rawNumbers.isEmpty() || (dirty || !draft.enabled()) && draft.validation().fault()!=LogicProgram.Fault.NONE){
                locateIssue();return;
            }
            if(dirty)save(true);else request(Action.TOGGLE);
        });
        buttonTips.put(enableControl,ui(dirty?"enable_hint":draft.enabled()?"disable_hint":"run_hint"));
        var add=dropdown(7,58,79,"create_node",NODE_CHOICES,null,k->ui("add_"+DesktopReference.key(k)),
                k->createNode(k,-1,null),tr("add_node")+" +");
        add.active=draft.nodes().size()<LogicProgram.MAX_NODES;
        buttonTips.put(add,ui(add.active?"add_hint":"full"));
        boolean saved=savedProgram!=null && savedProgram.id().equals(draft.id());
        boolean running=saved && savedProgram.enabled();
        String state=saved?tr(running?"automation_enabled":"automation_disabled"):ui("unavailable");
        if(dirty)state=ui("saved_state",state);
        int stateRight=layout.compact()?saveX-4:layout.divider()-6;
        windows.get(app).labels.add(new Label(92,62,fit(state,stateRight-92),
                running?positions.chrome.accent:DesktopPalette.MUTED,state));
        if(panelHidden)sidebarMax=0;
        else inspector(layout,data);
        if(new DropdownKey(App.EDIT,"wire_next").equals(openDropdown) && newNodeLocation!=null){
            var source=data.graph.nodes.get(newNodeSource);
            if(source!=null){
                var options=NODE_CHOICES.stream().filter(k->StationRoom.node(0,k,0,0,List.of()).accepts(source)).toList();
                int mx=(int)Math.round(newNodeLocation.x()*zoom)+panX+6;
                int my=(int)Math.round(newNodeLocation.y()*zoom)+panY+layout.canvas();
                var anchor=dropdown(mx,my,100,"wire_next",options,null,k->ui("add_"+DesktopReference.key(k)),
                        k->createNode(k,newNodeSource,newNodeLocation),"");
                building.remove(anchor);windows.get(app).selectors.remove(anchor);
            }
        }
        int actionY=layout.footer()+4,zoomX=w-90;
        int toggleX=panelToggleX();
        String toggle=ui(panelHidden?"show_panel":"hide_panel");
        button(toggleX,actionY,zoomX-44-toggleX,toggle,this::togglePanel);
        var fitButton=button(zoomX-40,actionY,36,ui("fit"),()->{fitGraph();changedLayout();rebuildWidgets();});
        buttonTips.put(fitButton,ui("navigate"));
        button(zoomX,actionY,17,"−",()->zoomCentre(zoom/1.2)).active=zoom>AutomationGraph.MIN_ZOOM;
        button(zoomX+20,actionY,38,Math.max(1,Math.round(zoom*100))+"%",()->zoomCentre(1));
        button(zoomX+61,actionY,17,"+",()->zoomCentre(zoom*1.2)).active=zoom<AutomationGraph.MAX_ZOOM;
        var issue=firstIssue();
        int findWidth=issueButtonWidth(issue);
        if(findWidth>0){
            var find=button(7,actionY,findWidth,ui("locate"),()->locateIssue(issue));
            buttonTips.put(find,kind(data.graph.nodes.get(issue.id()).kind())+" · "+issue.message());
        }
    }
    private int panelToggleX(){
        int width=Math.max(font.width(ui("show_panel")),font.width(ui("hide_panel")))+14;
        return w-134-width;
    }
    private void togglePanel(){
        var before=editorLayout();
        var bounds=graphView().graph.bounds();
        boolean fitted=zoom==AutomationGraph.fit(bounds,before)
                && panX==before.centreX(bounds,zoom) && panY==before.centreY(bounds,zoom);
        panelHidden=!panelHidden;
        if(fitted)fitGraph();
        else panX+=editorLayout().canvasWidth()/2-before.canvasWidth()/2;
        changedLayout();
        rebuildWidgets();
    }
    private int issueButtonWidth(AutomationPresentation.Issue issue){
        return issue!=null && graphView().graph.nodes.containsKey(issue.id())?font.width(ui("locate"))+14:0;
    }
    private AutomationPresentation.Issue firstIssue(){
        if(!rawNumbers.isEmpty()){
            var key=rawNumbers.keySet().iterator().next();
            return new AutomationPresentation.Issue(key.node(),tr(key.seconds()?"invalid_seconds":"invalid_number"),false);
        }
        var issues=graphView().issues.values();
        for(var issue:issues)if(!issue.warning())return issue;
        return issues.isEmpty()?null:issues.iterator().next();
    }
    private void locateIssue(){locateIssue(firstIssue());}
    private void locateIssue(AutomationPresentation.Issue issue){
        if(issue==null)return;
        if(issue.id()>=0){
            panelHidden=false;
            selectNode(issue.id());sidebarOffset=0;
            zoom=Math.clamp(zoom,.85,1.0);
            centreBox(graphView().graph.boxes.get(chosen));
        }else selectNode(-1);
        changedLayout();rebuildWidgets();
    }
    private void createNode(LogicProgram.Kind kind,int source,AutomationGraph.Point drop){
        if(draft.nodes().size()>=LogicProgram.MAX_NODES)return;
        int id=0;
        var graph=graphView().graph;
        while(graph.nodes.containsKey(id))id++;
        var node=StationRoom.node(id,kind,0,0,source<0?List.of():List.of(source));
        if(source>=0 && (!graph.nodes.containsKey(source) || !node.accepts(graph.nodes.get(source))))return;
        int x=drop==null?(int)((14-panX)/zoom):drop.x();
        int y=drop==null?(int)((12-panY)/zoom):drop.y()-AutomationGraph.box(node).height()/2;
        var n=graph.place(node,x,y,(int)((editorLayout().canvasWidth()-12-panX)/zoom));
        var box=AutomationGraph.box(n);
        if(box.right()*zoom+panX>editorLayout().canvasWidth()-6 || box.bottom()*zoom+panY>editorLayout().canvasHeight()-6
                || box.x()*zoom+panX<6 || box.y()*zoom+panY<6)centreBox(box);
        var nodes=new ArrayList<>(draft.nodes());nodes.add(n);
        selectNode(id);apply(nodes);
    }
    private int panelText(int x,int y,int width,String text,int color){
        for(var line:font.getSplitter().splitLines(text,width,net.minecraft.network.chat.Style.EMPTY)){
            windows.get(app).labels.add(new Label(x,y,line.getString(),color));y+=11;
        }
        return y+3;
    }
    private int panelLabel(int x,int y,String label){
        propertyLabel(x,y,label);return y+11;
    }
    private void inspector(AutomationGraph.Layout layout,AutomationPresentation data){
        int x=layout.divider()+8,width=w-x-11;
        int start=layout.compact()?layout.canvas():layout.header();
        var win=windows.get(app);
        var node=selected();
        int first=building.size(),firstLabel=win.labels.size();
        int y=panelText(x,start+5,width,ui(node!=null?"properties":selectedWire!=null?"connection":"overview"),positions.chrome.accent);
        if(node!=null){
            var issue=data.issues.get(node.id());
            if(issue!=null && !AutomationPresentation.unbound(node))
                y=panelText(x,y,width,issue.message(),issue.warning()?AMBER:0xffffb49e);
            settings(node,x,y,width);
        }else if(selectedWire!=null){
            y=panelText(x,y,width,data.label(selectedWire.source()),DesktopPalette.TEXT);
            y=panelText(x,y,width,ui("feeds",data.label(selectedWire.destination())),DesktopPalette.TEXT);
            panelText(x,y+5,width,ui("rewire"),DesktopPalette.MUTED);
        }else{
            var summary=data.overview();
            for(String rule:summary)y=panelText(x,y+4,width,rule,DesktopPalette.TEXT);
            var messages=new java.util.LinkedHashSet<String>();
            for(var issue:data.issues.values()){
                var target=data.graph.nodes.get(issue.id());
                String message=target==null?issue.message():kind(target.kind())+" · "+issue.message();
                if(messages.add(message))y=panelText(x,y+3,width,message,AMBER);
            }
            if(summary.isEmpty() && draft.nodes().stream().anyMatch(n->n.sources().size()<n.sockets()))
                y=panelText(x,y+4,width,ui("connect_hint"),DesktopPalette.MUTED);
            if(dirty)panelText(x,y+4,width,ui("draft_hint"),DesktopPalette.MUTED);
        }
        var controls=building.subList(first,building.size());
        var labels=win.labels.subList(firstLabel,win.labels.size());
        int end=inspectorEnd();
        int bottom=Math.max(controls.stream().mapToInt(widget->widget.getY()+widget.getHeight()-top+4).max().orElse(start),
                labels.stream().mapToInt(label->label.y+font.lineHeight).max().orElse(start));
        sidebarMax=Math.max(0,bottom-end+3);
        sidebarOffset=Math.clamp(sidebarOffset,0,sidebarMax);
        for(var widget:controls)widget.setY(widget.getY()-sidebarOffset);
        controls.removeIf(widget->widget.getY()-(widget instanceof EditBox?4:0)<top+start
                || widget.getY()+widget.getHeight()+(widget instanceof EditBox?4:0)>top+end);
        win.selectors.removeIf(widget->!building.contains(widget));
        labels.replaceAll(label->new Label(label.x,label.y-sidebarOffset,label.text,label.color,label.tip));
        labels.removeIf(label->label.y<start || label.y+font.lineHeight>end);
        if(node!=null)button(ActionTone.REMOVE,x,end+2,width,tr("remove_node"),()->askRemoval(node.id()));
        else if(selectedWire!=null)button(ActionTone.REMOVE,x,end+2,width,ui("disconnect"),this::removeWire);
        else{
            String delete=tr("delete_program");
            int buttonWidth=Math.min(width,font.width(delete)+14);
            button(ActionTone.DELETE,x+width-buttonWidth,end+2,buttonWidth,delete,()->askRemoval(-1));
        }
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
        return confirmation.removesNode()?graphView().label(confirmation.nodeId()):draft.name();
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
        inputLink=-1;
        replace(replacement);
    }
    private LogicProgram.Node selected() {
        return draft == null ? null : draft.nodes().stream().filter(n -> n.id()==chosen).findFirst().orElse(null);
    }
    private void selectNode(int id){
        if(chosen!=id){sidebarOffset=0;editingOff=false;}
        chosen=id;selectedWire=null;inputLink=-1;wiring=null;messageUntil=0;
    }
    private void showGraphMessage(String text){
        graphMessage=text;messageUntil=age+65;
    }
    private void connectPorts(AutomationGraph.Port start,AutomationGraph.Port end){
        var graph=graphView().graph;
        var problem=graph.check(start,end);
        if(problem!=null){showGraphMessage(connectionProblem(problem));return;}
        var next=graph.wired(start,end);
        var input=start.output()?end:start;
        if(next.sources().size()==1 && input.index()==1)bottomOnly.add(next.id());
        selectNode(next.id());replace(next);
    }
    private String connectionProblem(AutomationGraph.Problem problem){
        return ui(problem==AutomationGraph.Problem.CYCLE?"cycle_error":DesktopReference.key(problem));
    }
    private void removeWire(){
        if(selectedWire==null)return;
        var target=graphView().graph.nodes.get(selectedWire.destination());
        int source=selectedWire.source();
        if(target==null || !target.sources().contains(source))return;
        selectNode(target.id());disconnectInput(target,source);
    }
    private <T> void editorPicker(int x,int y,int width,String key,List<T> options,T selected,String title,
                                  Function<T,String> label,Function<T,DesktopResource> icon,Consumer<T> choose){
        var identity=new DropdownKey(app,key);
        boolean open=identity.equals(openDropdown) && app==focused && !launcher;
        if(open){
            String query=queries.getOrDefault(identity,"");
            String hint=ui(key.equals("recipe_target")?"search_recipes":icon==null?"search_inputs":"search_devices");
            var box=field(x,y,width,hint,query);
            box.setHint(Component.literal(hint).withStyle(style->style.withColor(0x829194)));
            numberBoxes.put(new NumberKey(draft.id(),chosen,key,false),box);
            searchBox=box;
            box.setResponder(value->{
                queries.put(identity,value);dropdownFirst=0;rebuildWidgets();
            });
            String needle=query.strip().toLowerCase(java.util.Locale.ROOT);
            if(!needle.isEmpty())options=options.stream().filter(option->label.apply(option).toLowerCase(java.util.Locale.ROOT).contains(needle)).toList();
            if(options.isEmpty()){
                dropdown(x,y,width,key,List.of(ui("search_empty")),null,Function.identity(),unused->{},title);
                dropdownMenu.rows().forEach(row->row.active=false);
                return;
            }
        }
        var anchor=dropdown(x,y,width,key,options,selected,label,choose,title,icon);
        buttonTips.put(anchor,title);
    }
    private void editNotification(int id,String text,boolean title){
        var node=selected();
        if(node==null || node.id()!=id || node.notification()==null)return;
        var alert=node.notification();
        var update=node.notifyWith(alert.edit(title?text:alert.title(),title?alert.message():text,alert.severity()));
        draft=draft.withNodes(draft.nodes().stream().map(current->current.id()==id?update:current).toList());
        markDirty();
    }
    private void settings(LogicProgram.Node n,int x,int y,int width){
        y=panelLabel(x,y,ui("node_type"));
        dropdown(x,y,width,"node_kind",List.of(LogicProgram.Kind.values()),n.kind(),
                StationScreenBase::kind,k->changeKind(n,k),kind(n.kind()));
        y+=21;
        if(n.notification()!=null){
            var alert=n.notification();
            y=panelLabel(x,y,ui("alert_title"));
            var title=field(x,y,width,ui("alert_title"),alert.title());
            title.setFilter(value->value.chars().noneMatch(Character::isISOControl));
            title.setHint(Component.literal(ui("default_title")));
            title.setResponder(value->editNotification(n.id(),value,true));
            y=panelLabel(x,y+21,ui("alert_message"));
            var message=field(x,y,width,ui("alert_message"),"");
            message.setFilter(value->value.chars().noneMatch(Character::isISOControl));
            message.setMaxLength(160);message.setValue(alert.message());
            message.setHint(Component.literal(ui("alert_hint")));
            message.setResponder(value->editNotification(n.id(),value,false));
            y=panelLabel(x,y+21,ui("alert_severity"));
            dropdown(x,y,width,"alert_severity",List.of(LogicProgram.Severity.values()),alert.severity(),
                    AutomationPresentation::severity,level->{
                        var current=selected();
                        if(current==null || current.notification()==null)return;
                        var settings=current.notification();
                        replace(current.notifyWith(settings.edit(settings.title(),settings.message(),level)));
                    },ui("alert_severity"));
            y+=21;
        }
        boolean output=n.kind()==LogicProgram.Kind.ACTION;
        if(n.kind()==LogicProgram.Kind.SENSOR || n.kind()==LogicProgram.Kind.TREND || output){
            var candidates=deviceChoices.values().stream().filter(d->output?d.controllable():!d.inputs().isEmpty()).toList();
            var current=candidates.stream().filter(d->d.id().equals(n.device())).findFirst().orElse(null);
            y=panelLabel(x,y,tr("device_title"));
            String title=current!=null?name(current):n.device()==null?tr("bind"):
                    n.bindingName().isBlank()?ui("device_missing"):tr("rebind",n.bindingName());
            editorPicker(x,y,width,"binding",candidates,current,title,this::name,this::bindingEquipment,device->{
                var bound=n.bind(device.id());
                if(output && !n.resource().isEmpty() && (!device.machine() || n.device()!=null && !n.device().equals(device.id())))
                    bound=bound.options("",false,null,null);
                if(!output && !device.inputs().contains(n.input()))
                    bound=bound.settings(device.inputs().getFirst(),bound.comparison(),bound.value(),bound.band());
                if(output && n.profiles() && device.profileSupport()<(AutomationPresentation.filtered(n)?2:1)){
                    var cleared=bound.options("",false,null,null);
                    confirm(ActionTone.REMOVE,"remove",ui("clear_profile"),ui("clear_body"),()->replace(cleared));
                }else replace(recordingDefault(n,bound));
            });
            y+=21;
            if(current==null && n.device()!=null)y=panelText(x,y,width,ui(output?"choose_output":"choose_sensor"),DesktopPalette.MUTED);
            if(output && current!=null && current.machine()){
                y=panelLabel(x,y,ui("target"));
                var options=new ArrayList<Target>();
                var whole=new Target(current.id(),"","",true,true);
                options.add(whole);
                view.recipeTargets().stream().filter(option->option.machine().equals(current.id()))
                        .sorted(java.util.Comparator.comparing(AutomationPresentation::targetName,String.CASE_INSENSITIVE_ORDER))
                        .forEach(options::add);
                var target=options.stream().filter(option->option.key().equals(n.resource())).findFirst().orElse(null);
                editorPicker(x,y,width,"recipe_target",options,target,AutomationPresentation.targetName(target),
                        AutomationPresentation::targetName,option->DesktopResource.lookup("item",option.item()),
                        option->replace(n.options(option.key(),false,null,null)));
                y+=21;
                if(target==null || !target.available())y=panelText(x,y,width,ui("recipe_missing"),DesktopPalette.MUTED);
            }
            if(output && current!=null && current.profileSupport()>0){
                y=panelLabel(x,y,ui("mode"));
                dropdown(x,y,width,"action_mode",List.of(false,true),n.profiles(),"",profiles->tr(profiles?"transfer_action":"redstone_action"),
                        profiles->replace(n.options("",false,profiles?TransferProfile.OPEN:null,profiles?TransferProfile.CLOSED:null)));
                y+=21;
                if(n.profiles())y=profileSettings(n,x,y,width,current.profileSupport()==2);
            }
            if(!output && current!=null){
                y=panelLabel(x,y,tr("measurement"));
                var inputs=current.inputs().stream().sorted(java.util.Comparator.comparing(StarterRule.Input::binary).reversed()
                        .thenComparing(StationScreenBase::inputLabel,String.CASE_INSENSITIVE_ORDER)).toList();
                // Keep the unit in the picker if it distinguishes two readings such as FE and joules.
                var labels=new java.util.HashSet<String>();
                var ambiguous=new java.util.HashSet<String>();
                for(var input:inputs){
                    String label=AutomationPresentation.measurement(input);
                    if(!labels.add(label))ambiguous.add(label);
                }
                Function<StarterRule.Input,String> choice=input->{
                    String label=AutomationPresentation.measurement(input);
                    return ambiguous.contains(label)?inputLabel(input):label;
                };
                editorPicker(x,y,width,"node_input",inputs,n.input(),choice.apply(n.input()),
                        input->choice.apply(input)+" · "+ui(n.kind()==LogicProgram.Kind.SENSOR && input.binary()?"boolean":"numeric"),null,
                        input->replace(recordingDefault(n,n.settings(input,n.comparison(),n.value(),n.band()))));
                y+=21;
                if(n.input().selectable()){
                    y=panelLabel(x,y,ui("filter_"+DesktopResource.family(n.input())));
                    resourcePicker(x,y,width,"node_resource",n.input(),n.resource(),tr("any_resource"),true,
                            id->replace(recordingDefault(n,n.options(id,false,null,null))));
                    y+=21;
                }
            }
        }
        if(n.kind()==LogicProgram.Kind.THRESHOLD){
            y=panelLabel(x,y,ui("condition"));
            dropdown(x,y,width,"comparison",List.of(StarterRule.Comparison.values()),n.comparison(),"",
                    AutomationPresentation::condition,
                    comparison->editValue(n,n.input(),comparison,n.value(),n.band()));
            y=numberField(x,y+21,width,tr("compare_to"),n.value(),false,false,value->changeNumber(value,false));
            y=numberField(x,y+4,width,tr("release_band"),n.band(),false,false,value->changeNumber(value,true))+5;
            y=panelText(x,y,width,graphView().reset(n),DesktopPalette.MUTED);
        }
        if(n.kind()==LogicProgram.Kind.DELAY){
            y=panelLabel(x,y,ui("mode"));
            dropdown(x,y,width,"delay_mode",List.of(false,true),n.delayOff(),"",off->tr(off?"delay_off":"delay_on"),
                    off->replace(n.options("",off,null,null)));
            y+=21;
        }
        if(n.kind()==LogicProgram.Kind.CLOCK || n.kind()==LogicProgram.Kind.DELAY || n.kind()==LogicProgram.Kind.TREND){
            y=panelLabel(x,y,ui("units"));
            var units=dropdown(x,y,width,"time_unit",List.of(TimeUnit.values()),timeUnit,"",
                    unit->tr(unit==TimeUnit.SECONDS?"seconds":"time_ticks"),unit->timeUnit=unit);
            units.active=rawNumbers.keySet().stream().noneMatch(key->key.node()==n.id());
            String title=tr(switch(n.kind()){
                case CLOCK -> "timer_period";
                case DELAY -> "delay_time";
                default -> "history_window";
            });
            boolean seconds=timeUnit==TimeUnit.SECONDS;
            y=numberField(x,y+21,width,title,n.value(),seconds,false,value->changeNumber(value,false))+5;
            if(n.kind()==LogicProgram.Kind.CLOCK)y=numberField(x,y,width,tr("timer_on"),n.band(),seconds,false,value->changeNumber(value,true))+5;
            if(n.kind()==LogicProgram.Kind.TREND)y=panelText(x,y,width,graphView().live && view.windows().containsKey(n.id())
                    ?tr("actual_window",duration(view.windows().get(n.id()))):ui("recorded"),DesktopPalette.MUTED);
        }
        var data=graphView();
        var rows=data.cards.get(n.id());
        if(!AutomationPresentation.unbound(n)){
            y=panelText(x,y+2,width,output?ui("mode"):AutomationPresentation.type(n),positions.chrome.accent);
            if(output){
                for(int i=1;i<rows.size();i++)y=panelText(x,y,width,rows.get(i).text(),DesktopPalette.TEXT);
            }else{
                if(n.kind()==LogicProgram.Kind.AND || n.kind()==LogicProgram.Kind.OR || n.kind()==LogicProgram.Kind.NOT)
                    y=panelText(x,y,width,rows.getFirst().text(),DesktopPalette.TEXT);
                y=panelText(x,y,width,rows.getLast().text(),DesktopPalette.TEXT);
            }
        }
        if(n.sockets()>0){
            y=panelText(x,y+3,width,ui("connections"),positions.chrome.accent);
            if(n.sources().size()<n.sockets()){
                button(x,y,width,tr(inputLink==n.id()?"pick_source":"connect"),()->{inputLink=n.id();rebuildWidgets();});
                y+=19;
            }
            if(n.sources().size()>1)
                tint(dropdown(x,y,width,"disconnect_input",n.sources(),null,
                        id->(n.sources().getFirst().equals(id)?"A":"B")+" · "+data.label(id),
                        id->disconnectInput(n,id),tr("disconnect_input")),ActionTone.REMOVE);
            else if(!n.sources().isEmpty())
                button(ActionTone.REMOVE,x,y,width,tr("disconnect_input"),()->disconnectInput(n,n.sources().getFirst()));
        }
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
        y=panelLabel(x,y,ui("profile"));
        dropdown(x,y,width,"profile_condition",List.of(false,true),editingOff,"",off->tr(off?"profile_off":"profile_on"),off->editingOff=off);
        var profile=editingOff?n.offProfile():n.onProfile();
        Consumer<TransferProfile> update=p->replace(n.options("",false,editingOff?n.onProfile():p,editingOff?p:n.offProfile()));
        y=panelLabel(x,y+21,ui("gate"));
        dropdown(x,y,width,"profile_gate",List.of(true,false),profile.open(),"",open->tr(open?"gate_open":"gate_closed"),
                open->update.accept(new TransferProfile(open,profile.mode(),profile.items())));
        y+=21;
        if(!items) return y;
        y=panelLabel(x,y,ui("filter_item"));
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
            y+=21;
        }
        if(profile.items().isEmpty())
            y=panelText(x,y,width,tr(profile.mode()==TransferProfile.Mode.ALLOW?"empty_allow":"empty_block"),DesktopPalette.MUTED);
        for(String id:new java.util.TreeSet<>(profile.items())) {
            var item=DesktopResource.lookup("item",id);
            var remove=button(ActionTone.REMOVE,x,y,width,"− "+AutomationPresentation.resourceName(item),()->{
                var listed=new java.util.HashSet<>(profile.items());listed.remove(id);
                update.accept(new TransferProfile(profile.open(),profile.mode(),listed));
            });identify(remove,item);buttonTips.put(remove,AutomationPresentation.resourceName(item));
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
        var node=selected();
        boolean compare=node.kind()==LogicProgram.Kind.THRESHOLD;
        var source=source(node);
        boolean percent=compare && source!=null && source.input().percentage();
        boolean signed=compare && label.equals(tr("compare_to")) && source!=null && source.kind()==LogicProgram.Kind.TREND;
        String formatted=seconds?seconds(value):percent?net.sprocketgames.mainframe.core.NumberText.compact(java.math.BigDecimal.valueOf(value,2)):Long.toString(value);
        String unit=compare?(percent?"%":AutomationPresentation.units(source).strip()):"";
        String full=unit.isBlank()?caption:caption+" ("+unit+")";
        windows.get(app).labels.add(new Label(x,y+(inline?4:1),fit(full,width),DesktopPalette.MUTED,
                compare && label.equals(tr("release_band"))?ui("comparison_hint"):full));
        var box=field(x+labelSpace,y+(inline?0:11),width-labelSpace,label,formatted);
        var key=new NumberKey(draft.id(),chosen,label,seconds);
        numberBoxes.put(key,box);
        box.setMaxLength(22);
        box.setFilter(text->text.matches((signed?"-?":"")+"[0-9]*"+(seconds || percent?"(\\.[0-9]{0,2})?":"")));
        if(rawNumbers.containsKey(key)){
            box.setValue(rawNumbers.get(key));
            invalidFields.put(box,tr(seconds?"invalid_seconds":"invalid_number"));
            box.setTextColor(0xffffc3ad);
        }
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
            if(rawNumbers.remove(key)!=null){statusChanged=true;editorChanged=true;}
            invalidFields.remove(box);
            box.setTextColor(0xffe0e0e0);
            edit.accept(number);
        });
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
        return net.sprocketgames.mainframe.core.NumberText.compact(java.math.BigDecimal.valueOf(ticks*5L,2));
    }
    private String duration(long ticks) {
        return timeUnit==TimeUnit.SECONDS?tr("short_seconds",seconds(ticks)):tr("ticks",ticks);
    }
    private void editValue(LogicProgram.Node n,StarterRule.Input input,StarterRule.Comparison comparison,long value,long band) {
        replace(n.settings(input,comparison,value,band));
    }
    private void replace(LogicProgram.Node edit) {
        var prior=graphView().graph.nodes.get(edit.id());
        var nodes=draft.nodes().stream().map(node->{
            if(node.id()==edit.id())return edit;
            if(!node.sources().contains(edit.id()) || node.accepts(edit))return node;
            return node.withSources(node.sources().stream().filter(id->id!=edit.id()).toList());
        }).toList();
        int lost=draft.nodes().stream().mapToInt(n->n.sources().size()).sum()-nodes.stream().mapToInt(n->n.sources().size()).sum();
        Runnable update=()->{
            if(prior!=null && edit.kind()!=prior.kind())rawNumbers.keySet().removeIf(key->key.node()==edit.id());
            apply(nodes);
        };
        if(lost>0 && prior!=null && (edit.kind()!=prior.kind() || edit.input()!=prior.input()))
            confirm(ActionTone.REMOVE,"graph.disconnect",ui("disconnect_confirm"),ui("disconnect_count",lost),update);
        else update.run();
    }
    private void apply(List<LogicProgram.Node> nodes) {
        String name=field==null || field.getValue().isBlank() ? draft.name() : field.getValue();
        var before=graphView().graph.nodes;
        var retained=new java.util.HashSet<Integer>();
        for(var after:nodes)if(after.sockets()==2 && after.sources().size()==1){
            var n=before.get(after.id());
            if(bottomOnly.contains(after.id()) || n!=null && n.sources().size()==2 && after.sources().getFirst().equals(n.sources().getLast()))
                retained.add(after.id());
        }
        bottomOnly.clear();bottomOnly.addAll(retained);
        draft=draft.describe(name,folder==null?draft.folder():folder.getValue(),draft.priority()).withNodes(nodes);
        markDirty(); rebuildWidgets();
    }
    private void save() { save(false); }
    private void save(boolean enable) {
        if(draft==null)return;
        if(!rawNumbers.isEmpty()){locateIssue();return;}
        String name=field==null || field.getValue().isBlank() ? draft.name() : field.getValue();
        var submission=draft.describe(name,folder==null?draft.folder():folder.getValue(),draft.priority());
        var one=new ProgramBook();
        var result=one.saveResult(submission.enabled(false),0);
        if(result!=ProgramBook.EditResult.APPLIED) { showValidation(App.EDIT,result.noticeKey());statusChanged=true;return; }
        var expected=new ProgramBook();
        expected.save(submission.enabled(enable),Integer.MAX_VALUE);
        saving=draft;pendingGraph=expected.encode(false);
        send(enable?Action.SAVE_ENABLE:Action.SAVE,draft.id(),0,"",one.bytes(false));
    }
    protected void paint(Paint p,int mouseX,int mouseY) {
        ItemHover.begin(this,mouseX,mouseY);
        chartMouseX=mouseX;chartMouseY=mouseY;
        var theme=positions.chrome;
        p.rect(0,0,width,height,standalone()?0x880b1317:positions.background.background);
        if(loggingIn()){
            login(p);
            return;
        }
        loginComplete=true;
        if(workspaceRestoring){
            String waiting=tr("restoring");p.text(waiting,(width-font.width(waiting))/2,height/2,DesktopPalette.TEXT);return;
        }
        if(!standalone()){
            int desktopHeight=height-BAR;
            int markHeight=Math.min(width*6*WATERMARK_HEIGHT/(WATERMARK_WIDTH*25),desktopHeight*2/5);
            if(markHeight>0){
                int markWidth=markHeight*WATERMARK_WIDTH/WATERMARK_HEIGHT;
                p.layer();
                p.watermark((width-markWidth)/2,(desktopHeight-markHeight)/2,markWidth,markHeight);
            }
            p.layer();
            startMenu.shortcuts.paint(p,font,mouseX,mouseY,clearDesktop(mouseX,mouseY));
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
            ItemHover.cover(left,top,w,win.height);
            p.clip(left,top,w,win.height);
            DesktopChrome.window(p,left,top,w,win.height,DesktopPalette.PANEL,
                    item==focused?theme.title:0xff37464a,item==focused?theme.accent:0xff566365);
            p.icon(item,left+4,top+5,10);
            int titleWidth=w-(win.helpControl==null?76:93);
            var production=item==App.MANUFACTURING?productionData():null;
            var machine=production==null || production.detail()==null?null:production.detail().machine();
            boolean embeddedInterface=item==App.DEVICES && interfacePanel!=null;
            String title=embeddedInterface?tr(interfaceView.resourceInterface()?"resource_interface":interfaceView.sensor()?"sensor":"actuator")
                    :machine==null || !localMachine()?label(item):machine.name();
            if(win.renameButton!=null){
                titleWidth=win.renameButton.getX()-left-24;
                if(!win.renameTitle.isBlank() && (item!=App.MANUFACTURING || localMachine()))title=win.renameTitle;
                else if(item==App.DISPLAYS && previewPanelRow!=null)title=previewPanelRow.name();
            }
            if(win.renameBox==null)p.text(fit(title,titleWidth),left+20,top+5,0xffe8efde);
            paintContents(p);
            if(!contentLoading(item) && hasDivider()){
                int y=top+dividerY()+DIVIDER_HEIGHT/2;
                boolean highlighted=item==focused && !launcher && confirmation==null && openDropdown==null
                        && (draggingPropertiesDivider || onPropertiesDivider(mouseX,mouseY));
                p.rect(left+7,y,w-14,1,highlighted?theme.accent:0xff566365);
                p.rect(left+(w-24)/2,y-1,24,3,highlighted?theme.accent:DesktopPalette.MUTED);
            }
            for(var widget:windows.get(item).widgets)
                if(!embeddedInterface || !interfaceControls.contains(widget))
                    control(p,widget,colourPicker==null && confirmation==null && item==focused && !launcher && (openDropdown==null || widget==searchBox),mouseX,mouseY);
            if(embeddedInterface && !(movingWindow && item==focused))
                paintResourceInterface(p,mouseX,mouseY,item==focused && !launcher && confirmation==null && openDropdown==null);
            int lineY=top+win.height-5-win.footerLines.size()*(font.lineHeight+2);
            for(var line:win.footerLines){
                p.nodeText(line,left+7,lineY,AMBER);
                lineY+=font.lineHeight+2;
            }
            if(!fixedWindow(item))p.sprite("grip",left+w-9,top+win.height-9,7,7);
            if(!contentLoading(item))paintTracks(p);
            if(win.furnaceLayout!=null)paintFurnaceInventory(p,win,mouseX,mouseY);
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
        if(!standalone()){
        p.rect(0,height-BAR,width,BAR,0xff13272a);
        startMenu.paint(p,mouseX,mouseY,theme,now,menuFraction(now),launcher && confirmation==null);
        for(var widget:desktop)if(widget.getY()>=height-BAR)control(p,widget,confirmation==null && openDropdown==null,mouseX,mouseY);
        var activeButton=taskButtons.get(focused);
        if(activeButton!=null)p.rect(activeButton.getX()+2,activeButton.getY()+activeButton.getHeight()-3,activeButton.getWidth()-4,1,theme.accent);
        if(taskTrack!=null)taskTrack.draw(p,theme.title,5);
        if(minecraft.level!=null){
            long time=worldTime();
            int minutes=DesktopChrome.minutes(time);
            String clock=DesktopChrome.clock(minutes);
            int clockRight=desktopNotifications()?notificationX()-5:width-LOGOUT_WIDTH-2-8;
            String day=fit(tr("day",Math.floorDiv(time,24000L)+1),clockRight-(taskEnd()+18));
            int clockX=clockRight-Math.max(font.width(clock),font.width(day));
            p.text(clock,clockX,height-BAR+2,0xffd8eee5);
            p.text(day,clockX,height-BAR+12,0xffadcbc5);
            int x=clockX-15,y=height-BAR+7;
            DesktopChrome.weather(p,x,y,DesktopChrome.sky(minutes,minecraft.level.isRaining(),minecraft.level.isThundering()));
        }
        }
        if(desktopNotifications() && confirmation==null && dropdownMenu==null)paintNotificationButton(p,mouseX,mouseY);
        if(notificationsOpen && desktopNotifications() && confirmation==null && dropdownMenu==null)paintNotificationCentre(p,mouseX,mouseY);
        if(colourPicker!=null){
            p.layer();colourPicker.paint(p,font,theme,mouseX,mouseY);
            for(int i=DesktopColourPicker.PRESETS.length;i<colourPicker.controls.size();i++)control(p,colourPicker.controls.get(i),true,mouseX,mouseY);
        }else if(confirmation!=null){
            paintRemovalDialog(p,mouseX,mouseY);
        }else if(dropdownMenu!=null){
            p.layer();
            dropdownMenu.paint(p,mouseX,mouseY,theme);
        }else if(!movingWindow && !resizing && (!pressed || wiring!=null) && (!notificationsOpen || !notificationPanel().contains(mouseX,mouseY))) paintTooltip(p,mouseX,mouseY);
        if(desktopNotifications() && !notificationsOpen)notifications.paint(p,font,theme,width,height-BAR,mouseX,mouseY,clockMillis(),animationsEnabled());
        if((localMachine() || focused==App.SETTINGS && backupPage) && !inventoryCarried().isEmpty()){
            p.layer();
            p.itemStack(inventoryCarried(),mouseX-8,mouseY-8);
        }
    }
    private static void surface(Paint p,String type,int x,int y,int w,int h,int fill){
        DesktopChrome.surface(p,type,x,y,w,h,fill);
    }
    private String fit(String value,int max){
        if(font.width(value)<=max)return value;
        return font.plainSubstrByWidth(value,Math.max(0,max-font.width("…")))+"…";
    }
    private void paintResourceInterface(Paint p,int mx,int my,boolean interactive){
        p.clip(left+2,top+21,w-4,h-23);
        interfacePanel.paint(new net.sprocketgames.mainframe.client.BasicConsole.ChromeSurface(){
            public void rect(int x,int y,int w,int h,int color){p.rect(x,y,w,h,color);}
            public void sprite(String id,int x,int y,int w,int h){p.sprite(id,x,y,w,h);}
            public void text(net.minecraft.util.FormattedCharSequence line,int x,int y,int color){p.nodeText(line,x,y,color);}
            public void smallText(net.minecraft.util.FormattedCharSequence line,int x,int y,int color){text(line,x,y,color);}
            public void clip(int x,int y,int w,int h){p.clip(x,y,w,h);}
            public void unclip(){p.unclip();}
            public void item(String id,int x,int y){var entry=DesktopResource.lookup("block",id);if(entry!=null)p.resource(entry,x,y);}
            public void resource(DesktopResource entry,int x,int y){p.resource(entry,x,y);}
            public void field(EditBox box){p.widget(box,interactive);}
            public void tooltip(Component message,int x,int y){
                StationScreenBase.tooltip(p,font,message.getString(),x,y,width,height);
            }
        },interactive?mx:-1,interactive?my:-1,interactive && pressed,false);
        p.unclip();
    }
    private boolean inlineControlHovered(Window win,int x,int y){
        return win.widgets.stream().anyMatch(widget->widget.visible && widget.isMouseOver(x,y));
    }

    private void miningTableTooltip(Paint p,Window win,ProductionView.Target job,int x,int y,int mx,int my){
        var table=win.directoryTable;
        String column=table.column(x,win.tablePan);
        if(column==null)return;
        boolean control=switch(column){
            case "enabled","card","priority","gpu_cap","stock_limit" -> true;
            default -> false;
        };
        boolean overContent=control?inlineControlHovered(win,mx,my):table.contentHovered(font,x,y,win.offset,win.tablePan);
        if(!overContent)return;
        String tip=switch(column){
            case "signature" -> job.goal()<=0 ? job.name() : job.name()+"\n"+prod("table_hint.signature",
                    number(job.goal()/20),memory(job.vramMb()),memory(job.signatureMb()));
            case "enabled" -> prod("table_hint.enabled");
            case "card" -> prod("table_hint.card")+"\n"+(job.card().isEmpty()?prod("automatic"):job.cardName());
            case "priority" -> prod("table_hint.priority")+"\n"+job.priority();
            case "gpu_cap" -> prod("table_hint.gpu_cap",job.cap());
            case "stock_limit" -> prod("table_hint.stock")+"\n"+(job.stockLimit()==0?prod("unlimited"):number(job.stockLimit()));
            case "vram" -> prod("vram_requirement",memory(job.vramMb()));
            case "progress" -> prod("table_hint.mining_progress",number(job.progress()),number(job.goal()));
            case "status" -> switch(job.status()){
                case "Working" -> prod("table_hint.mining_working");
                case "Paused" -> prod("table_hint.mining_paused");
                case "Offline" -> prod("table_hint.mining_offline");
                default -> ProductionText.miningState(job.status(),memory(job.vramMb()));
            };
            default -> null;
        };
        if(tip!=null)tooltip(p,font,tip,mx,my,width,height);
    }

    private void synthesisTableTooltip(Paint p,Window win,DesktopTable.Row<?> row,int x,int y,int mx,int my){
        var table=win.directoryTable;
        String column=table.column(x,win.tablePan);
        var job=win.synthesisRows.get(row);
        if(column==null || job==null)return;
        var route=win.synthesisRoutes.get(row);
        if(biologicalWindow() && (column.equals("resource") || column.equals("input")
                || column.equals("status") && job.locked())){
            for(var bio:net.sprocketgames.mainframe.manufacturing.MaterialRouteSync.view().biology()){
                var recipe=bio.recipe();
                var product=recipe.product();
                if(!product.item().equals(job.id()) || !product.organism().equals(job.route()))continue;
                String tip=synthesisResourceName(job)+"\n"+bioText(bio.known()?"scanned":"scan",organismTitle(bio.target()))
                        +"\n"+bioText("cost",product.cost(),familyTitle(product.family().id()))
                        +"\n"+bioText("work",recipe.work());
                if(!recipe.input().isEmpty())tip+="\n"+recipe.inputCount()+" × "+materialName(recipe.input());
                tooltip(p,font,tip,mx,my,width,height);
                return;
            }
        }
        boolean control=column.equals("enabled") || column.equals("priority") || column.equals("batch");
        if(control ? !job.active() || !inlineControlHovered(win,mx,my) : !table.contentHovered(font,x,y,win.offset,win.tablePan))return;
        if(column.equals("resource")){
            if(route!=null && !job.redeeming())routeTooltip(p,font,MaterialRouteText.tooltip(route,MaterialRouteText.family(route.family()),
                    positions.chrome.accent & 0xffffff),mx,my,width,height);
            else tooltip(p,font,synthesisResourceName(job)+(job.redeeming()?"\n"+prod("synthesis.legacy_work",number(job.cpuGoal())):""),mx,my,width,height);
            return;
        }
        String tip=switch(column){
            case "enabled" -> prod("table_hint.enabled");
            case "priority" -> prod("table_hint.priority")+"\n"+job.priority();
            case "batch" -> prod("synthesis.batch_hint")+"\n"+(job.batch()==0?prod("automatic"):
                    prod("batch_status",number(job.completed()),number(job.batch())));
            case "progress" -> prod("synthesis.work",number(job.cpu()),number(job.cpuGoal()),number(job.gpu()),number(job.gpuGoal()));
            case "production_rate" -> prod("synthesis.rate_hint");
            case "input" -> job.redeeming()?prod("synthesis.legacy_input",number(job.legacyCount())):route==null?null:
                    prod("synthesis.family_input",number(route.signatures()),MaterialRouteText.family(route.family()).getString(),number(job.familyCount()));
            case "status" -> job.locked() && route!=null?prod("synthesis.locked")+"\n"+MaterialRouteText.requirement(route.requirement()).getString():
                    job.status().startsWith("Requires ")?synthesisStatusLabel(job.status()):prod("synthesis."+job.status());
            default -> null;
        };
        if(tip!=null)tooltip(p,font,tip,mx,my,width,height);
    }

    private void paintTooltip(Paint p,int mx,int my){
        if(launcher && my<height-BAR){
            long now=System.nanoTime();
            String tip=startMenu.heartTip(mx,my,now,menuFraction(now));
            if(tip!=null)tooltip(p,font,tip,mx,my,width,height);
            return;
        }
        int tipWidth=focused==App.MANUFACTURING && localMachine()?Math.min(width,windows.get(focused).x+windows.get(focused).width):width;
        var widgets=my>=height-BAR || launcher || focused==null?desktop:windows.get(focused).widgets;
        if(focused!=null && !launcher && my<height-BAR){
            if(contentLoading(focused))return;
            if(focused==App.EDIT && !graphTip.isBlank()){
                tooltip(p,font,graphTip,mx,my,tipWidth,height);return;
            }
            if(focused==App.CATALOGUE && !materialRoutes.tooltip().isEmpty()){
                routeTooltip(p,font,materialRoutes.tooltip(),mx,my,tipWidth,height);return;
            }
            if(focused==App.MANUFACTURING || focused==App.SETTINGS){
                int filterIndex=focused==App.MANUFACTURING?machinePanel.filterIndex(mx,my):-1;
                if(filterIndex>=0){
                    var items=machinePanel.face.filters();
                    if(filterIndex<items.size())routeTooltip(p,font,List.of(Component.literal(materialName(items.get(filterIndex))),
                            Component.literal(prod("remove_filter_item")).withStyle(net.minecraft.ChatFormatting.GOLD)),mx,my,tipWidth,height);
                    else tooltip(p,font,items.isEmpty()?prod("filter_empty"):tr("add_item"),mx,my,tipWidth,height);
                    return;
                }
                if(machinePanel.current(windows.get(focused)) && inventoryCarried().isEmpty()){
                    var hit=machinePanel.hit(mx,my);
                    if(hit!=null && inventorySlotAt(windows.get(focused),mx,my)==null){
                        routeTooltip(p,font,hit.tip(),mx,my,tipWidth,height);return;
                    }
                }
                var slot=inventorySlotAt(windows.get(focused),mx,my);
                if(slot!=null){
                    if(!inventoryCarried().isEmpty())return;
                    if(!slot.stack().isEmpty() && windows.get(focused).synthesisSlots.containsKey(slot.job()))
                        tooltip(p,font,slot.stack().getHoverName().getString()+"\n"+slot.tip(),mx,my,tipWidth,height);
                    else if(!slot.stack().isEmpty() && slot.ghost().isEmpty())p.itemTooltip(slot.stack(),mx,my);
                    else if(!slot.tip().isEmpty())tooltip(p,font,slot.tip(),mx,my,tipWidth,height);
                    return;
                }
            }
            for(var widget:widgets){
                String tip=buttonTips.get(widget);
                if(tip!=null && widget.visible && mx>=widget.getX() && mx<widget.getX()+widget.getWidth()
                        && my>=widget.getY() && my<widget.getY()+widget.getHeight()){
                    tooltip(p,font,tip,mx,my,tipWidth,height);return;
                }
            }
            var help=windows.get(focused).helpControl;
            if(help!=null && help.isMouseOver(mx,my) && openDropdown==null && confirmation==null){
                tooltip(p,font,guide("node_link"),mx,my,tipWidth,height);return;
            }
            if(focused==App.MONITOR && boardDraft!=null && selectedWidget<0 && widgetPropertiesTab!=null
                    && mx>=widgetPropertiesTab.getX() && mx<widgetPropertiesTab.getX()+widgetPropertiesTab.getWidth()
                    && my>=widgetPropertiesTab.getY() && my<widgetPropertiesTab.getY()+widgetPropertiesTab.getHeight()){
                tooltip(p,font,tr("select_widget_hint"),mx,my,tipWidth,height);return;
            }
            var listWindow=windows.get(focused);
            if(listWindow.furnaceLayout!=null && (focused==App.SETTINGS || unifiedSynthesisWindow()) &&
                    inventoryCarried().isEmpty()){
                int slot=listWindow.furnaceLayout.target(mx-listWindow.x,my-listWindow.y);
                if(slot>0){
                    var stack=minecraft.player.getInventory().getItem(slot-1);
                    if(!stack.isEmpty())p.itemTooltip(stack,mx,my);
                    return;
                }
            }
            if(focused==App.ORDERS || focused==App.EDIT || focused==App.HARDWARE || focused==App.DEVICES && interfacePanel!=null){
                int x=mx-listWindow.x,y=my-listWindow.y;
                for(var label:listWindow.labels){
                    if(label.tip()!=null && y>=label.y() && y<label.y()+font.lineHeight
                            && x>=(label.alignRight()?label.right()-font.width(label.text()):label.x())
                            && x<(label.alignRight()?label.right():label.x()+font.width(label.text()))){
                        tooltip(p,font,label.tip(),mx,my,tipWidth,height);return;
                    }
                }
            }
            if(focused==App.MANUFACTURING && !unifiedSynthesisWindow() && listWindow.furnaceLayout!=null && inventoryCarried().isEmpty()){
                int x=mx-listWindow.x,y=my-listWindow.y;
                int slot=listWindow.furnaceLayout.target(x,y);
                if(slot>0){
                    var stack=minecraft.player.getInventory().getItem(slot-1);
                    if(!stack.isEmpty())p.itemTooltip(stack,mx,my);
                    return;
                }
                var layout=listWindow.furnaceLayout;
                if(!machinePanel.current(listWindow) && !fabricationMachine() && (furnaceIntake(listWindow).contains(x,y) || y>=layout.intakeTop() && y<layout.divider())){
                    var preview=acceptedInputPreview();
                    tooltip(p,font,preview==null?physicalIntakeHint():prod("accepted_inputs",preview.name()),mx,my,tipWidth,height);return;
                }
            }
            var vramTip=listWindow.miningVramTip;
            if(vramTip!=null && vramTip.bounds().contains(mx-listWindow.x,my-listWindow.y)){
                tooltip(p,font,vramTip.text(),mx,my,tipWidth,height);return;
            }
            if(listWindow.miningGpuMeter!=null){
                var summary=listWindow.miningGpuMeter;
                var meter=summary.meter();
                int x=mx-listWindow.x,y=my-listWindow.y;
                if(x>=meter.x() && x<meter.x()+meter.width() && y>=meter.y()-font.lineHeight-2 && y<meter.y()+5){
                    tooltip(p,font,summary.tip(),mx,my,tipWidth,height);return;
                }
            }
            if(listWindow.directoryTable!=null && openDropdown==null && confirmation==null){
                var table=listWindow.directoryTable;
                int x=mx-listWindow.x-listWindow.tableX,y=my-listWindow.y-listWindow.tableY;
                var row=table.row(x,y,listWindow.offset);
                if(row!=null && focused!=platterOrigin && listWindow.inlineJobs){
                    if(focused==App.MINING && row.target() instanceof ProductionView.Target job){
                        miningTableTooltip(p,listWindow,job,x,y,mx,my);
                        return;
                    }
                    if(focused==App.MANUFACTURING && unifiedSynthesisWindow()){
                        synthesisTableTooltip(p,listWindow,row,x,y,mx,my);
                        return;
                    }
                }
                if(focused==App.MANUFACTURING && "production_rate".equals(listWindow.directoryTable.header(x,y,listWindow.tablePan))){
                    tooltip(p,font,prod("rate_hint"),mx,my,tipWidth,height);
                    return;
                }
                if(focused==App.MANUFACTURING && !unifiedSynthesisWindow() && (listWindow.furnaceLayout!=null ||
                        !listWindow.machineRows.isEmpty() && physicalProduction(productionData().detail().machine()))){
                    var job=listWindow.machineRows.get(table.row(x,y,listWindow.offset));
                    String column=table.column(x,listWindow.tablePan);
                    String tip=job!=null && "resource".equals(column)
                            ?listWindow.directoryTable.row(x,y,listWindow.offset).tip()
                            :job!=null && "status".equals(column)?ProductionText.state(job.status())
                            :table.truncated(x,y,listWindow.offset,listWindow.tablePan);
                    if(job!=null && !"resource".equals(column) && tip==null)return;
                    if(tip!=null){tooltip(p,font,tip,mx,my,tipWidth,height);return;}
                }
                if(listWindow.directoryTable.header(x,y,listWindow.tablePan)!=null){
                    if(focused==App.MINING && targetPicker){
                        String key=listWindow.directoryTable.header(x,y,listWindow.tablePan);
                        if(!key.equals("signature")){tooltip(p,font,prod("selector_"+key+"_hint"),mx,my,tipWidth,height);return;}
                    }
                    if(focused==App.MANUFACTURING && recipePicker)return;
                    tooltip(p,font,tr(focused!=App.DEVICES && view.programPages()>1?"sort_page":"sort_column"),mx,my,tipWidth,height);
                    return;
                }
                var entry=listWindow.directoryTable.row(x,y,listWindow.offset);
                if(entry!=null){tooltip(p,font,entry.tip(),mx,my,tipWidth,height);return;}
            }
            if(focused==App.DISPLAYS && displayTable!=null && confirmation==null){
                var win=windows.get(focused);
                var line=displayTable.row(mx-win.x-8,my-win.y-DISPLAY_TABLE_Y,win.offset);
                if(line!=null){tooltip(p,font,line.tip(),mx,my,tipWidth,height);return;}
            }
            if(focused==App.ANALYTICS && focused!=platterOrigin && analyticsTable!=null && openDropdown==null && confirmation==null){
                var win=windows.get(focused);
                if(!chart() && (analyticPage.equals("storage")?storagePaged || view.archive()!=null && view.archive().more():view.loggingPages()>1)
                        && analyticsTable.header(mx-win.x-7,my-win.y-analyticsTableY,analyticsPan)!=null){
                    tooltip(p,font,tr("sort_page"),mx,my,tipWidth,height);return;
                }
                var line=analyticsTable.row(mx-win.x-7,my-win.y-analyticsTableY,win.offset);
                if(line!=null){tooltip(p,font,line.tip(),mx,my,tipWidth,height);return;}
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
                    tooltip(p,font,icon.resource().label(),mx,my,tipWidth,height);return;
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
            if(hardwareRows.containsKey(b))continue;
            String title=b.getMessage().getString();
            boolean selector=focused!=null && windows.get(focused).selectors.contains(b);
            var resource=resourceControls.get(b);
            if(resource==null && !swatches.containsKey(b) && !buttonIcons.containsKey(b) && font.width(title)<=b.getWidth()-(selector?18:8))continue;
            tooltip(p,font,resource==null?title:resource.label(),mx,my,tipWidth,height);return;
        }
    }
    static void tooltip(Paint p,net.minecraft.client.gui.Font font,String value,int mx,int my,int width,int height){
        TooltipLayout.measure(font,value,width,height).draw(p,mx,my,0,0,width,height);
    }
    static void routeTooltip(Paint p,net.minecraft.client.gui.Font font,List<Component> text,int mx,int my,int width,int height){
        var lines=text.stream().flatMap(line->line.getString().isEmpty()
                ?java.util.stream.Stream.of(net.minecraft.util.FormattedCharSequence.EMPTY)
                :font.split(line,Math.max(1,Math.min(260,width-10))).stream())
                .limit(Math.max(0,(height-7)/(font.lineHeight+1))).toList();
        int box=lines.stream().mapToInt(font::width).max().orElse(0)+8;
        p.layer();
        new TooltipLayout(lines,Math.min(width,box),lines.size()*(font.lineHeight+1)+5,font.lineHeight+1)
                .draw(p,mx,my,0,0,width,height);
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
        var helpRow=app==App.HELP?helpNavButtons.get(b):null;
        if(helpRow!=null){
            p.clip(x,y,ww,hh);
            if(helpRow.category() || helpRow.selected() || hover || focus)
                p.rect(x,y,ww,hh,helpRow.selected() || hover || focus?theme.title:DesktopPalette.CONTROL);
            if(helpRow.selected())p.rect(x,y,2,hh,theme.accent);
            int lineY=top+helpRow.y()-helpNavigationOffset()+4;
            for(String line:helpRow.lines()){
                p.text(line,x+(helpRow.category()?4:12),lineY,helpRow.category()?theme.accent:0xffe8efde);
                lineY+=font.lineHeight+1;
            }
            p.unclip();
            return;
        }
        if(cpuSlider.owns(b)){cpuSlider.paint(p,font,positions.chrome.accent,hover||focus);return;}
        var assembly=assemblyHeaders.get(b);
        if(assembly!=null){
            assemblySections.paint(p,font,assembly,x,y,ww,hover||focus?theme.title:DesktopPalette.PANEL,theme.accent);
            return;
        }
        var attachment=attachmentButtons.get(b);
        if(attachment!=null){
            paintModule(p,attachment.icon(),x,y,attachment.installed());
            return;
        }
        var checked=checks.get(b);
        if(checked!=null){DesktopCheckbox.paint(p,font,x,y+(hh-10)/2,ww,b.getMessage().getString(),checked,b.active,hover||focus);return;}
        var swatch=swatches.get(b);
        if(swatch!=null){p.rect(x,y+2,ww,hh-4,hover||focus?theme.accent:DesktopPalette.MUTED);p.rect(x+2,y+4,ww-4,hh-8,swatch);return;}
        if((app==App.ORDERS || deviceTabs.contains(b)) && orderPanel.control(p,b,x,y,ww,hh,hover||focus))return;
        boolean row=rows.contains(b),selected=selectedRows.contains(b);
        var hardware=hardwareRows.get(b);
        int color=!b.active?0xff2e3a3e:hover || selected?theme.title:row?(hardware==null?DesktopPalette.PANEL:SIDEBAR_FILL):DesktopPalette.CONTROL;
        var tone=actionTones.get(b);
        if(b.active && tone!=null)color=hover?tone.hover:tone.normal;
        if(row){
            p.rect(x,y,ww,hh,color);p.rect(x,y+hh-1,ww,1,0xff435457);
            if(selected)p.rect(x,y+2,2,hh-4,theme.accent);
        }else surface(p,hover && pressed || b==orderPanel.visorPin && !b.active?"inset":"raised",x,y,ww,hh,color);
        if(focus)p.rect(x+3,y+hh-3,ww-6,1,theme.accent);
        String title=b.getMessage().getString();
        String icon=buttonIcons.get(b);
        if(!b.active && "batch_confirm".equals(icon))icon="batch_confirm_disabled";
        if(title.equals("×"))icon="close";
        if(title.equals("?"))icon="help_button";
        if(title.equals("−"))icon="minimise";
        if(title.equals("□"))icon="maximise";
        if(title.equals("❐"))icon="restore";
        if(icon!=null){
            DesktopChrome.icon(p,icon,x,y,ww,hh);
            return;
        }
        if(title.equals("‹") || title.equals("›")){
            int centre=x+ww/2,mid=y+hh/2,dir=title.equals("›")?1:-1;
            for(int i=-2;i<=2;i++)p.rect(centre+dir*(1-Math.abs(i)),mid+i,1,1,b.active?DesktopPalette.TEXT:DesktopPalette.MUTED);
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
                boolean attention=hardware.severity!=Severity.NORMAL;
                p.text(fit(title,ww-28-(attention?DiagnosticIcon.WIDTH+3:0)),x+23,textY,titleColor);
                DiagnosticIcon.paint(p,x+ww-5-DiagnosticIcon.WIDTH,textY-1,hardware.severity);
                p.text(fit(hardware.summary,ww-28),x+23,textY+10,valueColor);
                if(gauge!=null)p.progress(x+23,textY+20,ww-28,2,gauge.value,gauge.capacity,gauge.color);
                return;
            }
            p.text(fit(title,ww-(selector?36:27)),x+23,y+(hh-8)/2,b.active?DesktopPalette.TEXT:DesktopPalette.MUTED);
            return;
        }
        var category=hardwareCategories.get(b);
        int lineY=y+(hh-8)/2+(pressed && hover?1:0);
        int iconSpace=category==null?0:DiagnosticIcon.WIDTH+3;
        String line=fit(title,ww-(selector?18:8)-iconSpace);
        int tx=row?x+5:x+Math.max(3,(ww-(selector?10:0)-font.width(line)-iconSpace)/2);
        p.text(line,tx,lineY,b.active?DesktopPalette.TEXT:DesktopPalette.MUTED);
        if(category!=null)DiagnosticIcon.paint(p,x+ww-23-DiagnosticIcon.WIDTH,lineY-1,category);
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
        if(contentLoading(app)){
            p.text(tr("refreshing"),left+9,top+28,DesktopPalette.MUTED);
            return;
        }
        if(app==App.SIMULATION && (w>=550 || chamberPreview)){
            var data=productionData();
            if(data!=null && data.chambers()!=null)for(var n:data.chambers()){
                if(n.position()!=chamberSelection)continue;
                int start=w>=550?w-244:Math.min(134,w/3)+14;
                int y=top+24;
                p.rect(left+start,y,w-start-8,h-52,0xff1b232a);
                if(n.projection()!=null){
                    chamberModel.paint(p,left+start,y,w-start-8,h-52,chamberYaw,n.projection(),System.nanoTime()/50000000.0);
                }else p.text(bioText("state."+n.state()),left+start+6,y+7,DesktopPalette.MUTED);
            }
        }
        if(app==App.CARTOGRAPHY){
            boolean active=focused==app && !launcher && confirmation==null && dropdownMenu==null && !notificationsOpen && !movingWindow && !resizing;
            if(mapWindow==null)mapWindow=MapClient.embedded(this);
            mapWindow.bounds(left,top,w,h);
            p.application(mapWindow,active?chartMouseX:-1,active?chartMouseY:-1);
            return;
        }
        if(app==App.CATALOGUE){
            boolean active=focused==app && !launcher && confirmation==null && dropdownMenu==null && !notificationsOpen && !movingWindow && !resizing;
            materialRoutes.paint(p,font,positions.chrome,left,top,w,h,active?chartMouseX:-1,active?chartMouseY:-1);
            return;
        }
        if(contents.directoryTable!=null){
            Object selected=contents.tableSelection;
            if(app==App.MINING && app!=platterOrigin && app==focused && !launcher && confirmation==null && dropdownMenu==null && !movingWindow && !resizing){
                var hovered=contents.directoryTable.row(chartMouseX-left-contents.tableX,chartMouseY-top-contents.tableY,contents.offset);
                if(hovered!=null)selected=hovered.target();
            }
            contents.directoryTable.paint(p,left+contents.tableX,top+contents.tableY,contents.offset,contents.tablePan,positions.chrome.accent,selected,app==App.PROGRAMS?3:app==App.MINING && targetPicker?1:app==App.MINING && app!=platterOrigin?10:app==App.MANUFACTURING && unifiedSynthesisWindow()?8:2);
        }
        if(machinePanel.current(contents))machinePanel.paint(p,contents,chartMouseX,chartMouseY);
        else if(app==App.MANUFACTURING && machinePanel.filterVisible())machinePanel.paintFilter(p,chartMouseX,chartMouseY);
        if(contents.synthesisTransposerPanel!=null)
            paintAttachmentPanel(p,contents.synthesisTransposerPanel,materialName("mainframe:dimensional_transposer"),moduleInstalled(productionData().detail().synthesis(),"dimensional_transposer"));
        if(app==App.SETTINGS && backupPage || app==App.MANUFACTURING && (machinePanel.current(contents) || contents.furnaceLayout!=null || !contents.machineRows.isEmpty() || !contents.synthesisSlots.isEmpty() || !contents.synthesisRows.isEmpty()))
            paintInventorySlots(p,contents);
        if(ghostDropActive() && machinePanel.current(contents) && machinePanel.selecting<0){
            p.layer();
            for(var hit:machinePanel.hits)if(hit.lane()>=0){
                var b=hit.area();
                p.rect(b.x(),b.y(),b.w(),b.h(),0x5545dd75);
            }
        }
        for(int line:contents.dividers)p.rect(left+8,top+line,w-24,1,0xff43595b);
        if(app==App.PROCESSES)paintProcesses(p);
        if(app==App.ANALYTICS && app!=platterOrigin && analyticsTable!=null){
            boolean storage=analyticPage.equals("storage");
            if(storage)p.progress(left+8,top+57,w-23,4,view.stored(),view.diskSize(),positions.chrome.accent);
            analyticsTable.paint(p,left+7,top+analyticsTableY,windows.get(app).offset,analyticsPan,positions.chrome.accent,storage?storageSelection:chart()?null:selectedLog,storage || chart()?-1:4);
        }
        if(app==App.DISPLAYS)panelPreview(p);
        if(contents.miningGpuMeter!=null){
            var meter=contents.miningGpuMeter.meter();
            var gauge=meter.gauge();
            p.progress(left+meter.x(),top+meter.y(),meter.width(),5,gauge.value(),gauge.capacity(),gauge.color());
        }
        if(app==App.EDIT && draft!=null)drawGraph(p);
        if(app==App.HELP){
            int paneX=helpPaneX(w);
            p.rect(left+5,top+21,paneX-5,h-26,SIDEBAR_FILL);
            p.rect(left+paneX,top+21,1,h-26,SIDEBAR_EDGE);
            left+=paneX;w-=paneX;
            try{drawHelpDiagram(p);}finally{left-=paneX;w+=paneX;}
        }
        if(app==App.ORDERS)orderPanel.paint(p);
        if(app==App.MANUFACTURING && !localMachine())paintSidebar(p,manufacturingSidebar(w,h));
        if(app==App.HARDWARE && platterOrigin!=app){
            var sidebar=hardwareSidebar(w,h);
            int x=sidebar==null?8:sidebar.detailsX();
            if(sidebar!=null)paintSidebar(p,sidebar);
            for(int line:hardwareDividers)p.rect(left+x,top+line,w-x-18,1,0xff47595b);
            for(var m:hardwareMeters)p.progress(left+m.x,top+m.y,m.width,5,m.gauge.value,m.gauge.capacity,m.gauge.color);
            for(var f:hardwareFigures){
                p.canvas(left+f.x,top+f.y,f.scale);p.text(f.text,0,0,f.color);p.endCanvas();
            }
        }
        if(contents.workMeter!=null){
            var meter=contents.workMeter;
            paintProgress(p,left+meter.x,top+meter.y,meter.width,5,meter.progress.fraction(System.nanoTime()),positions.chrome.accent);
        }
        for(var icon:contents.resources){
            if(app==App.ORDERS && orderPanel.inputCounts.containsKey(icon)){
                int u=left+icon.x(),v=top+icon.y();
                boolean component=orderPanel.intermediates.contains(icon);
                p.rect(u-1,v-1,18,18,component?positions.chrome.accent:SIDEBAR_EDGE);
                p.rect(u,v,16,16,DesktopPalette.FIELD);
                p.text(orderPanel.inputCounts.get(icon),u+19,v+4,DesktopPalette.TEXT);
            }
            if(icon.signature())p.signature(icon.resource(),left+icon.x(),top+icon.y());
            else p.resource(icon.resource(),left+icon.x(),top+icon.y());
        }
        for(var label:windows.get(app).labels)
            p.text(label.text(),left+(label.alignRight()?label.right()-font.width(label.text()):label.x()),top+label.y(),label.color());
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
        String status=!notice.isEmpty() && !notice.equals("located_display") && (notificationSource(notice)==null || !desktopNotifications() && notice.equals("production_refused")) && owner==item
                ? tr(notice) : item==localErrorApp?localError:"";
        if(status.isEmpty() && item==App.MONITOR && boardDraft!=null && widgetTab && selectedWidget>=0 && selectedWidget<boardDraft.widgets().size()){
            var widget=currentWidget();
            status=ThresholdMode.of(widget).advisory(widget);
        }
        if(item==App.EDIT && dirty && notice.equals("changed"))return ui("conflict");
        if(item==App.EDIT && draft!=null && !rawNumbers.isEmpty())
            status=tr(rawNumbers.keySet().stream().anyMatch(NumberKey::seconds)?"invalid_seconds":"invalid_number");
        else if(item==App.EDIT && draft!=null && dirty && draft.nodes().stream().anyMatch(n ->
                n.kind()==LogicProgram.Kind.CLOCK && (n.band()<1 || n.value()<n.band())))
            status=tr("fault.invalid_timer");
        if(status.isEmpty() && item==App.EDIT && draft!=null){
            if(dirty)return tr("unsaved");
            if(!draft.enabled())return draft.validation().fault()==LogicProgram.Fault.NONE?ui("status_ready"):tr("automation_disabled");
            return ui(view.signals().isEmpty()?"status_waiting":"status_running");
        }
        return status;
    }

    private boolean inGraph(double x,double y){
        return focused==App.EDIT && !launcher && app==App.EDIT && draft!=null && x>=left+6 && x<left+sidebarLeft()
                && y>=top+editorLayout().canvas() && y<top+editorFooterTop();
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
        y=helpHeading(y,guide("diagram"));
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
        if(win.diagram.isEmpty() && win.cableDiagram==-1)return;
        p.clip(left+7,top+win.listTop,w-24,win.scrollHeight);
        if(win.cableDiagram!=-1) drawCableDiagram(p,top+win.cableDiagram);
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

    private void drawCableDiagram(Paint paint,int y){
        int x=left+8,width=w-30;
        paint.rect(x,y,width,80,DesktopPalette.FIELD);
        for(int example=0;example<2;example++){
            boolean valid=example==1;
            int row=y+5+example*39;
            int status=valid?positions.chrome.accent:RED;
            paint.text(fit(guide(valid?"cables.diagram_switch":"cables.diagram_direct"),width-16),x+8,row,status);
            int start=x+17,end=x+width-20,centre=(start+end)/2,axle=row+23;
            int copper=0xffbf865e;
            paint.rect(start,axle,centre-start,2,copper);
            paint.rect(start-3,axle-2,6,6,copper);
            int fork=valid?centre+27:centre;
            paint.rect(fork,axle-7,2,16,copper);
            for(int branch:new int[]{-7,7}){
                paint.rect(fork,axle+branch,end-fork,2,copper);
                paint.rect(end-3,axle+branch-2,6,6,copper);
            }
            if(valid){
                paint.rect(centre-27,axle-11,54,24,ScreenFrame.LINE);
                paint.rect(centre-26,axle-10,52,22,ScreenFrame.TITLE);
                String label=fit(guide("cables.diagram_device"),48);
                paint.text(label,centre-font.width(label)/2,axle-3,ScreenFrame.TEXT);
                paint.rect(centre-29,axle-2,5,6,copper);
                paint.rect(fork-3,axle-9,5,6,copper);
                paint.rect(fork-3,axle+5,5,6,copper);
            }
        }
    }
    private void centreBox(AutomationGraph.Box box){
        if(box==null)return;
        var layout=editorLayout();
        panX=layout.centreX(box,zoom);
        panY=layout.centreY(box,zoom);
    }
    private void fitGraph(){
        var bounds=graphView().graph.bounds();
        zoom=AutomationGraph.fit(bounds,editorLayout());
        centreBox(bounds);
    }
    private void zoomCentre(double value){
        var layout=editorLayout();
        changeGraphZoom(value,left+6+layout.canvasWidth()/2.0,top+layout.canvas()+layout.canvasHeight()/2.0);
    }
    private double graphX(double screenX){return (screenX-left-6-panX)/zoom;}
    private double graphY(double screenY){return (screenY-top-editorLayout().canvas()-panY)/zoom;}
    private int cardAt(AutomationGraph graph,double x,double y){
        if(chosen>=0 && graph.boxes.containsKey(chosen) && graph.boxes.get(chosen).contains(x,y))return chosen;
        for(var n:draft.nodes().reversed())if(graph.boxes.get(n.id()).contains(x,y))return n.id();
        return -1;
    }
    private String portTip(AutomationGraph.Port port,LogicProgram.Node n){
        if(port.output())return ui(AutomationGraph.binary(n)?"binary_output":n.type()==LogicProgram.Type.NUMBER?"number_output":"bool_output");
        return ui(n.kind()==LogicProgram.Kind.THRESHOLD?"number_input":"bool_input")+
                (graphView().graph.occupied(port)?"\n"+ui("rewire"):"");
    }
    private void drawGraph(Paint p){
        var layout=editorLayout();
        int x0=left+6,y0=top+layout.canvas(),divider=left+layout.divider(),footer=top+layout.footer();
        int start=top+(layout.compact()?layout.canvas():layout.header());
        p.rect(x0,top+53,w-12,1,SIDEBAR_EDGE);
        if(!panelHidden){
            p.rect(divider,start,1,footer-start,SIDEBAR_EDGE);
            p.rect(divider-1,(start+footer)/2-8,3,16,resizingPanel || Math.abs(chartMouseX-divider)<3?positions.chrome.accent:SIDEBAR_EDGE);
        }
        p.rect(x0,footer,w-12,1,SIDEBAR_EDGE);
        var data=graphView();
        var graph=data.graph;
        boolean inside=inGraph(chartMouseX,chartMouseY) && dropdownMenu==null && confirmation==null;
        double mx=graphX(chartMouseX),my=graphY(chartMouseY);
        var hover=inside?graph.portAt(mx,my,zoom):null;
        int card=inside?cardAt(graph,mx,my):-1;
        var edge=inside && card<0 && hover==null?graph.edgeAt(mx,my,zoom):null;
        graphTip="";
        p.rect(x0,y0,divider-x0,footer-y0,DesktopPalette.FIELD);
        p.clip(x0,y0,divider-x0,footer-y0);
        // Keep one-pixel dots on graph coordinates and thin them out as the user zooms out.
        double spacing=20*zoom;
        while(spacing<14)spacing*=2;
        double startX=x0+panX-Math.floor(panX/spacing)*spacing;
        double startY=y0+panY-Math.floor(panY/spacing)*spacing;
        for(double y=startY;y<footer;y+=spacing)
            for(double x=startX;x<divider;x+=spacing)p.rect((int)Math.round(x),(int)Math.round(y),1,1,0xff314246);
        p.canvas(x0+panX,y0+panY,(float)zoom);
        var viewport=AutomationGraph.Viewport.of(panX,panY,zoom,divider-x0,footer-y0);
        for(var line:graph.edges){
            if(!viewport.visible(line))continue;
            var source=graph.nodes.get(line.source());
            boolean active=data.signal(source.id())==LogicProgram.Signal.ON &&
                    (source.type()==LogicProgram.Type.BOOLEAN || AutomationGraph.binary(source));
            int color=line.equals(selectedWire)?0xffffcf8e:edge==line?DesktopPalette.TEXT:
                    data.live && data.signal(source.id())==LogicProgram.Signal.UNKNOWN?AMBER:active?positions.chrome.accent:0xff718989;
            var path=line.path();
            for(int i=1;i<path.size();i++)wireLine(p,path.get(i-1),path.get(i),color);
            var end=path.getLast();
            for(int i=0;i<4;i++)p.rect(end.x()-5-i,end.y()-i,1,2*i+1,color);
        }
        for(var n:draft.nodes())if(n.id()!=chosen)drawCard(p,data,n,n.id()==card,false);
        var selected=graph.nodes.get(chosen);
        if(selected!=null)drawCard(p,data,selected,card==chosen,true);
        if(wiring!=null && graph.ports.containsKey(wiring)){
            var a=graph.ports.get(wiring);
            var b=hover==null?new AutomationGraph.Point((int)mx,(int)my):graph.ports.get(hover);
            int mid=(a.x()+b.x())/2;
            var bendA=new AutomationGraph.Point(mid,a.y());var bendB=new AutomationGraph.Point(mid,b.y());
            int color=hover==null?DesktopPalette.TEXT:graph.check(wiring,hover)==null?positions.chrome.accent:0xffe59a86;
            wireLine(p,a,bendA,color);wireLine(p,bendA,bendB,color);wireLine(p,bendB,b,color);
        }
        for(var entry:graph.ports.entrySet()){
            if(!viewport.visible(entry.getValue()))continue;
            var port=entry.getKey();
            var n=graph.nodes.get(port.node());
            var point=entry.getValue();
            boolean number=port.output()?n.type()==LogicProgram.Type.NUMBER && !AutomationGraph.binary(n):n.kind()==LogicProgram.Kind.THRESHOLD;
            int color=number?0xffb6c3ec:0xff8bcbbb;
            if(wiring!=null && !wiring.equals(port))color=graph.check(wiring,port)==null?0xffa7e8b1:0xff975f57;
            boolean over=port.equals(hover) || port.equals(wiring);
            int size=over?5:4;
            int px=point.x(),py=point.y();
            if(number){
                p.rect(px-size,py-size,size*2+1,size*2+1,DesktopPalette.FIELD);
                p.rect(px-size+1,py-size+1,size*2-1,size*2-1,color);
            }else for(int i=-size;i<=size;i++){
                int half=size-Math.abs(i);
                p.rect(px-half,py+i,half*2+1,1,DesktopPalette.FIELD);
                if(half>0)p.rect(px-half+1,py+i,half*2-1,1,color);
            }
            p.rect(px-1,py-1,3,3,over?DesktopPalette.TEXT:DesktopPalette.PANEL);
        }
        p.endCanvas();p.unclip();
        if(wiring!=null && inside){
            var problem=graph.check(wiring,hover);
            graphTip=hover==null?ui(wiring.output() && graph.nodes.size()<LogicProgram.MAX_NODES?"create_hint":"drag_hint"):problem!=null?connectionProblem(problem):
                    ui(graph.occupied(wiring)?"replace":"valid");
        }else if(hover!=null)graphTip=portTip(hover,graph.nodes.get(hover.node()));
        else if(card>=0 && draggedNode<0){
            var n=graph.nodes.get(card);
            var issue=data.issues.get(card);
            graphTip=data.detail(n);
            if(!AutomationPresentation.unbound(n)){
                if(issue!=null)graphTip+="\n"+issue.message();
                if(n.kind()==LogicProgram.Kind.ACTION)graphTip+="\n"+ui("physical");
                if(!data.live && !dirty)graphTip+="\n"+ui("live_hint");
            }
        }else if(edge!=null)graphTip=ui("wire_hint");
        if(inside && age<messageUntil)graphTip=graphMessage;
        var issue=firstIssue();
        int findWidth=issueButtonWidth(issue);
        int sx=left+(findWidth==0?8:12+findWidth);
        int max=left+panelToggleX()-4-sx;
        String status=age<messageUntil?graphMessage:inputLink>=0?ui("connect"):windows.get(app).footerMessage;
        String detail=status;
        if(issue!=null && !dirty && view.notice().isEmpty() && (localErrorApp!=App.EDIT || localError.isEmpty())
                && age>=messageUntil && inputLink<0){
            int count=data.issues.size();
            detail=issue.message();
            if(draft.nodes().isEmpty())status=ui("no_nodes");
            else if(count>1)status=ui(issue.warning()?"warnings":"issues",count);
            else if(!panelHidden && (chosen<0 && selectedWire==null || chosen==issue.id()) || font.width(detail)>max)
                status=ui(issue.warning()?"one_warning":"one_issue");
            else status=detail;
        }
        String shown=fit(status,max);
        p.text(shown,sx,footer+8,dirty || issue!=null || age<messageUntil?AMBER:positions.chrome.accent);
        if(focused==App.EDIT && !shown.equals(detail) && chartMouseX>=sx && chartMouseX<sx+font.width(shown)
                && chartMouseY>=footer && chartMouseY<top+h)graphTip=detail;
    }
    private static void wireLine(Paint p,AutomationGraph.Point a,AutomationGraph.Point b,int color){
        p.rect(Math.min(a.x(),b.x()),Math.min(a.y(),b.y()),1+Math.abs(a.x()-b.x()),1+Math.abs(a.y()-b.y()),color);
    }
    private void drawCard(Paint p,AutomationPresentation data,LogicProgram.Node node,boolean hover,boolean selected){
        var box=data.graph.boxes.get(node.id());
        int x=box.x(),y=box.y(),width=box.width(),height=box.height();
        if(x*zoom+panX>editorLayout().canvasWidth() || y*zoom+panY>editorLayout().canvasHeight()
                || box.right()*zoom+panX<0 || box.bottom()*zoom+panY<0)return;
        int tint=switch(node.kind()){
            case SENSOR,TREND->DesktopPalette.TEAL.title;
            case DELAY,CLOCK->DesktopPalette.INDIGO.title;
            case ACTION,NOTIFICATION->DesktopPalette.AMBER.title;
            default->0xff405753;
        };
        int border=selected?positions.chrome.accent:hover?DesktopPalette.TEXT:0xff53696a;
        p.rect(x+2,y+2,width,height,0x77091112);
        if(selected)p.rect(x-1,y-1,width+2,height+2,border);
        p.rect(x,y,width,height,border);
        p.rect(x+1,y+1,width-2,height-2,hover?0xff34494b:0xff293b40);
        p.rect(x+1,y+1,width-2,14,tint);
        if(zoom<.24)return;
        var issue=data.issues.get(node.id());
        boolean invalid=rawNumbers.keySet().stream().anyMatch(key->key.node()==node.id());
        String suffix=issue!=null || invalid?"!":node.notification()!=null?AutomationPresentation.severity(node.notification().severity()):node.kind()==LogicProgram.Kind.SENSOR || node.kind()==LogicProgram.Kind.TREND?
                AutomationPresentation.type(node):"";
        int suffixX=box.right()-6-font.width(suffix);
        p.text(fit(kind(node.kind()),suffixX-x-9),x+6,y+4,DesktopPalette.TEXT);
        if(!suffix.isEmpty())p.text(suffix,suffixX,y+4,invalid || issue!=null && !issue.warning()?0xffffaa94:issue!=null?AMBER:node.notification()!=null?noticeColour(node.notification().severity()):0xffcbdfd8);
        var lines=data.cards.get(node.id());
        for(int i=0;i<lines.size();i++){
            var line=lines.get(i);
            int lx=x+8,ly=y+19+12*i;
            if(line.icon()!=null){
                p.canvas(lx,ly-1,.625f);p.resource(line.icon(),0,0);p.endCanvas();lx+=13;
            }
            int right=box.right()-7;
            if(line.values().isEmpty()){
                p.text(fit(line.text(),right-lx),lx,ly,i==0?DesktopPalette.TEXT:0xffc3d2ce);
                continue;
            }
            int columns=line.values().size();
            for(int j=0;j<columns;j++){
                var value=line.values().get(j);
                int start=lx+j*(right-lx+6)/columns;
                int end=lx+(j+1)*(right-lx+6)/columns-6;
                int color=switch(value.signal()){
                    case ON->0xff9bddb0;
                    case OFF->0xffadc2cf;
                    case UNKNOWN->DesktopPalette.MUTED;
                    case null->data.live && i==lines.size()-1?positions.chrome.accent:0xffc3d2ce;
                };
                String text=fit(value.text(),end-start-font.width(value.label())-4);
                p.text(value.label(),start,ly,0xffc3d2ce);
                p.text(text,end-font.width(text),ly,color);
            }
        }
    }
    private void paintSidebar(Paint p,SectionSidebar sidebar){
        int paneWidth=sidebar.right-SIDEBAR_LEFT,paneHeight=sidebar.bottom-SIDEBAR_TOP;
        p.rect(left+SIDEBAR_LEFT,top+SIDEBAR_TOP,paneWidth,paneHeight,SIDEBAR_EDGE);
        p.rect(left+SIDEBAR_LEFT+1,top+SIDEBAR_TOP+1,paneWidth-2,paneHeight-2,SIDEBAR_FILL);
    }
    record Track(int x,int y,int length,int page,int max,int offset,boolean horizontal,boolean sidebar){
        Track(int x,int y,int length,int page,int max,int offset,boolean horizontal){
            this(x,y,length,page,max,offset,horizontal,false);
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
        if(machinePanel.current(win))return machinePanel.track;
        if(app==App.EDIT && sidebarMax>0){
            int start=editorLayout().compact()?editorLayout().canvas():editorLayout().header();
            int length=inspectorEnd()-start;
            return new Track(left+w-8,top+start,length,length,sidebarMax,sidebarOffset,false);
        }
        if(win.listMax<=0)return null;
        int trackX=left+w-(app==App.PROGRAMS || app==App.PORT?7:app==App.DEVICES && deviceDetail?9:13);
        if(win.directoryTable!=null || app==App.DISPLAYS && displayTable!=null)trackX=left+w-15;
        else if(app==App.PROCESSES || app==App.ANALYTICS && analyticsTable!=null)trackX=left+w-14;
        int rowHeight=win.directoryTable!=null?win.directoryTable.rowHeight:
                app==App.PROCESSES || app==App.DISPLAYS && displayTable!=null || app==App.ANALYTICS && analyticsTable!=null?DesktopTable.ROW:18;
        return new Track(trackX,top+win.listTop,win.pixelScroll?win.scrollHeight:win.listRows*rowHeight,win.pixelScroll?win.scrollHeight:win.listRows,win.listMax,win.offset,false);
    }
    private void paintTracks(Paint p){
        var categories=sidebarTrack();if(categories!=null)categories.draw(p,positions.chrome.title);
        var vertical=verticalTrack();if(vertical!=null)vertical.draw(p,positions.chrome.title,app==App.PROGRAMS || app==App.EDIT || app==App.PORT?5:7);
        var pan=processTrack();if(pan!=null)pan.draw(p,positions.chrome.title);
    }
    private void setScroll(Track track,int offset){
        int next=Math.clamp(offset,0,track.max);
        if(machinePanel.current(windows.get(app))){machinePanel.scroll(next);return;}
        if(app==App.CATALOGUE){materialRoutes.offset(track.horizontal,next);return;}
        var win=windows.get(app);
        if(win.directoryTable!=null && track.horizontal){win.tablePan=next;if(win.inlineJobs)rebuildWidgets();return;}
        if(app==App.ANALYTICS && analyticsTable!=null && track.horizontal){analyticsPan=next;return;}
        if(app==App.DISPLAYS && displayTable!=null && track.horizontal){displayPan=next;return;}
        if(app==App.PROCESSES){
            if(track.horizontal)processPan=next;
            else {windows.get(app).offset=next;changedLayout();}
            return;
        }
        if(track.sidebar){scrollSections(app,next);return;}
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
    protected boolean pointerDown(double x,double y,int button,boolean shift) {
        if(loggingIn() || workspaceRestoring)return true;
        if(desktopNotifications() && !notificationsOpen && notifications.click(x,y,button,clockMillis()))return true;
        if(desktopNotifications() && confirmation==null && dropdownMenu==null && colourPicker==null){
            long hit=notificationHit(x,y);
            if(hit!=0 || notificationsOpen && notificationPanel().contains(x,y)){
                if(button==0)pressedNotice=hit;
                return true;
            }
            notificationsOpen=false;
        }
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
        if(menu>0 && startMenu.click(x,y,button,menuTime,menu,launcher)){
            startMenu.shortcuts.layout(width,height-BAR,font,this::label,restrictedApp(),view.hardwareAccess());
            return true;
        }
        if(launcher && y<height-BAR){showLauncher(false);rebuildWidgets();return true;}
        if(y<height-BAR && confirmation==null){
            long now=System.nanoTime();
            for(var motion:transitions.values())if(motion.progress(now)<1 &&
                    (motion.at(now).contains(x,y) || !motion.leaving && motion.to.contains(x,y)))return true;
        }
        if(desktop.stream().anyMatch(widget->widget.isMouseOver(x,y)))return false;
        if(launcher){showLauncher(false);rebuildWidgets();return true;}
        if(y>=windowAreaHeight() && !localMachine())return true;
        App target=null;
        for(var item:order.reversed())if(visible(item) && windows.get(item).contains(x,y)){target=item;break;}
        if(target==null){
            if(button==0 && !standalone() && confirmation==null){
                if(startMenu.shortcuts.press(x,y))return true;
            }
            var area=machineArea();
            if((button==0 || button==1) && area!=null && !area.contains(x,y) && machineSlots!=null && !inventoryCarried().isEmpty()
                    && !net.sprocketgames.mainframe.hardware.GuideAccess.hoveringOverlayItem()){
                transmitInventory(new StationPacket.InventoryClick(session(),machineSlots.machine(),StationPacket.OUTSIDE_MACHINE,
                        0,StationPacket.InventoryAction.PICKUP,button,List.of()));
                return true;
            }
            return !localMachine() || !StationClient.viewerInstalled;
        }
        if(target!=focused)tab(target);
        if(target==App.DEVICES && interfacePanel!=null && button==0 && interfacePanel.click(x,y))return true;
        if(button==0 && !fixedWindow(target) && !windows.get(target).maximized && x>=left+w-11 && y>=top+windows.get(target).height-11){
            resizing=true;resizeX=w;resizeY=windows.get(target).height;return true;
        }
        var targetWindow=windows.get(target);
        if(button==0 && targetWindow.renameButton!=null && targetWindow.renameButton.isMouseOver(x,y)){
            toggleRename(targetWindow);
            return true;
        }
        if(targetWindow.renameBox!=null && y<top+18 && x<targetWindow.renameButton.getX())return false;
        int titleControls=(targetWindow.helpControl==null?55:72)+(targetWindow.renameButton==null?0:17);
        if(button==0 && !fixedWindow(target) && !targetWindow.maximized && x<left+w-titleControls && y<top+18){
            movingWindow=true;return true;
        }
        if(contentLoading(target))return y>=top+18;
        if(y>=top+19 && target==App.CARTOGRAPHY){
            if(mapWindow!=null){
                if(mapWindow.inMap(x,y))mapDrag=button;
                mapWindow.click(x,y,button);
            }
            return true;
        }
        if(target==App.MANUFACTURING && machinePanel.filterClick(machinePanel.filterIndex(x,y),button))return true;
        if(button==0 && target==App.MANUFACTURING && cpuSlider.begin(x,y))return true;
        if(button==0 && onPropertiesDivider(x,y)){
            draggingPropertiesDivider=true;dividerHeightOnDrag=app==App.ANALYTICS?chartPreviewHeight():boardHeight();return true;
        }
        if((target==App.MANUFACTURING || target==App.SETTINGS) && furnaceInventoryDown(windows.get(target),x,y,button,shift))return true;
        if(button==0 && target==App.CATALOGUE &&
                (captureTrack(materialRoutes.track(true),x,y) || captureTrack(materialRoutes.track(false),x,y)))return true;
        if(button==0 && (captureTrack(processTrack(),x,y) || captureTrack(sidebarTrack(),x,y) || captureTrack(verticalTrack(),x,y)))return true;
        if(button==0){
            for(var widget:windows.get(target).widgets)if(widget instanceof EditBox box &&
                    x>=box.getX()-4 && x<box.getX()+box.getWidth()+4 && y>=box.getY()-4 && y<box.getY()+box.getHeight()+2
                    && !box.isMouseOver(x,y)){
                setFocused(box);box.moveCursorTo(x<=box.getX()?0:box.getValue().length(),false);return true;
            }
        }
        if(button==0 && machinePanel.current(targetWindow) && inventoryCarried().isEmpty()){
            var hit=machinePanel.hit(x,y);
            var slot=inventorySlotAt(targetWindow,x,y);
            if(hit!=null && hit.action()!=null && (slot==null || slot.job().isEmpty())){
                hit.action().run();return true;
            }
        }
        if((target==App.MANUFACTURING || target==App.SETTINGS) && inventoryClick(targetWindow,x,y,button,shift))return true;
        if((target==platterOrigin || targetWindow.inlineJobs) && targetWindow.widgets.stream().anyMatch(widget->widget.isMouseOver(x,y)))return false;
        if(windows.get(target).directoryTable!=null && button==0 && directoryClick((int)x-left,(int)y-top))return true;
        if(target==platterOrigin)return false;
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
        if(focused==App.EDIT && draft!=null && !panelHidden && button==0 && Math.abs(x-left-sidebarLeft())<=3
                && y>=top+(editorLayout().compact()?editorLayout().canvas():editorLayout().header()) && y<top+editorFooterTop()){
            resizingPanel=true;return true;
        }
        if(!inGraph(x,y))return false;
        setFocused(null);messageUntil=0;
        var graph=graphView().graph;
        double gx=graphX(x),gy=graphY(y);
        pressedX=x;pressedY=y;
        if(button==0){
            var port=graph.portAt(gx,gy,zoom);
            int id=cardAt(graph,gx,gy);
            if(inputLink>=0 && (id>=0 || port!=null)){
                var receiver=graph.nodes.get(inputLink);
                inputLink=-1;
                if(receiver!=null)connectPorts(new AutomationGraph.Port(port==null?id:port.node(),-1),new AutomationGraph.Port(receiver.id(),graph.sourceAt(receiver,0)<0?0:1));
                rebuildWidgets();return true;
            }
            if(port!=null){
                wiring=port;selectedWire=null;return true;
            }
            if(id>=0){
                var node=graph.nodes.get(id);
                selectNode(id);draggedNode=id;pressOrigin=new AutomationGraph.Point(node.x(),node.y());
                rebuildWidgets();return true;
            }
            var wire=graph.edgeAt(gx,gy,zoom);
            if(wire!=null){
                selectNode(-1);sidebarOffset=0;selectedWire=wire;
                rebuildWidgets();return true;
            }
        }
        pressOrigin=new AutomationGraph.Point(panX,panY);
        panning=true;return true;
    }
    private boolean clearDesktop(double x,double y){
        return y<height-BAR && !launcher && confirmation==null && dropdownMenu==null && colourPicker==null
                && !notificationsOpen && order.stream().noneMatch(a->visible(a) && windows.get(a).contains(x,y));
    }
    protected boolean pointerDrag(double mouseX,double mouseY,double dx,double dy) {
        if(startMenu.shortcuts.captured()){
            startMenu.shortcuts.move(mouseX,mouseY,clearDesktop(mouseX,mouseY));
            return true;
        }
        if(mapDrag>=0 && mapWindow!=null && focused==App.CARTOGRAPHY){
            mapWindow.drag(mapDrag,mouseX,mouseY,dx,dy);
            return true;
        }
        if(pressedNotice!=0)return true;
        if(furnaceGesture!=null){
            var win=windows.get(furnaceGesture.app);
            if(win!=null && win.furnaceLayout!=null && !furnaceGesture.shift && !MachineInventory.EMPTY_LANE.equals(furnaceGesture.job)
                    && (!StationPacket.FURNACE_INTAKE.equals(furnaceGesture.job) || !furnaceGesture.gesture.contains(0))){
                int slot=win.furnaceLayout.target(mouseX-win.x,mouseY-win.y);
                if(slot>=0)furnaceGesture.gesture.add(slot);
                else{
                    var input=furnaceGesture.app==App.SETTINGS || unifiedSynthesisWindow()?inventorySlotAt(win,mouseX,mouseY)
                            :inventorySlotAt(win,mouseX,mouseY);
                    if(input!=null && input.index>=0 && input.bounds.contains(mouseX,mouseY)){
                        if(furnaceGesture.job.equals(StationPacket.FURNACE_INTAKE)){
                            furnaceGesture.job=input.job;
                            furnaceGesture.buffer=input.index;
                            if(MachineInventory.EMPTY_LANE.equals(input.job)){
                                int source=furnaceGesture.gesture.iterator().next();
                                furnaceGesture.gesture.clear();
                                furnaceGesture.gesture.add(source);
                            }
                        }
                        if(furnaceGesture.job.equals(input.job))furnaceGesture.gesture.add(
                                input.job.equals(net.sprocketgames.mainframe.manufacturing.MachineInventory.SUPPLY_SLOT)?37+input.index-1024:0);
                    }
                }
            }
            return true;
        }
        if(cpuSlider.drag(mouseX))return true;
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
        if(wiring!=null)return true;
        if(resizingPanel){
            panelWidth=Math.clamp((int)Math.round(left+w-mouseX),128,Math.max(128,w-152));
            rebuildWidgets();return true;
        }
        if(panning){
            panX=pressOrigin.x()+(int)Math.round(mouseX-pressedX);
            panY=pressOrigin.y()+(int)Math.round(mouseY-pressedY);
            return true;
        }
        if(draggedNode<0)return false;
        var n=selected();
        if(n==null || n.id()!=draggedNode)return false;
        int x=AutomationGraph.coordinate(pressOrigin.x()*AutomationGraph.SCALE+(mouseX-pressedX)/zoom);
        int y=AutomationGraph.coordinate(pressOrigin.y()*AutomationGraph.SCALE+(mouseY-pressedY)/zoom);
        if(x!=n.x() || y!=n.y()){
            draft=draft.withNodes(draft.nodes().stream().map(node->node.id()==draggedNode?n.move(x,y):node).toList());
            markDirty();
        }
        return true;
    }
    protected boolean pointerUp(double x,double y) {
        if(ghostDropActive() && furnaceGesture==null)return false;
        if(startMenu.shortcuts.captured()){
            pressed=false;
            App open=startMenu.shortcuts.release(x,y,clearDesktop(x,y));
            startMenu.shortcuts.layout(width,height-BAR,font,this::label,restrictedApp(),view.hardwareAccess());
            if(open!=null)tab(open);
            return true;
        }
        if(mapDrag>=0){
            if(mapWindow!=null)mapWindow.release(mapDrag);
            mapDrag=-1;pressed=false;return true;
        }
        if(resizingPanel){resizingPanel=false;pressed=false;return true;}
        if(wiring!=null){
            var start=wiring;wiring=null;pressed=false;
            if(inGraph(x,y)){
                var graph=graphView().graph;
                var end=graph.portAt(graphX(x),graphY(y),zoom);
                if(end!=null && !start.equals(end))connectPorts(start,end);
                else if(start.output() && end==null && graph.nodes.size()<LogicProgram.MAX_NODES
                        && cardAt(graph,graphX(x),graphY(y))<0 && Math.hypot(x-pressedX,y-pressedY)>6){
                    newNodeSource=start.node();
                    newNodeLocation=new AutomationGraph.Point((int)Math.round(graphX(x)),(int)Math.round(graphY(y)));
                    openDropdown=new DropdownKey(App.EDIT,"wire_next");dropdownFirst=0;
                }else if(start.equals(end) && !start.output()){
                    selectNode(-1);
                    selectedWire=graph.edges.stream().filter(e->e.destination()==start.node() && e.index()==start.index()).findFirst().orElse(null);
                }
            }
            rebuildWidgets();return true;
        }
        if(panning && Math.hypot(x-pressedX,y-pressedY)<2){
            selectNode(-1);sidebarOffset=0;rebuildWidgets();
        }
        if(pressedNotice!=0){
            long id=pressedNotice;pressedNotice=0;
            if(notificationHit(x,y)==id)activateNotice(id);
            return true;
        }
        if(furnaceGesture!=null){pressed=false;finishFurnaceGesture();return true;}
        pressed=false;
        if(cpuSlider.end())return true;
        if(colourPicker!=null && colourPicker.channel>=0){colourPicker.channel=-1;return true;}
        if(draggingPropertiesDivider){draggingPropertiesDivider=false;changedLayout();return true;}
        if(movingCanvas){movingCanvas=false;if(emptyCanvasClick){emptyCanvasClick=false;selectWidget(-1);rebuildWidgets();}return true;}
        if(canvasWidth || canvasHeight){canvasWidth=canvasHeight=false;pressed=false;rebuildWidgets();return true;}
        if(draggingWidget){draggingWidget=false;if(selectedWidgetClick){selectedWidgetClick=false;propertiesTab(true);}return true;}
        if(draggingTasks){draggingTasks=false;return true;}
        if(dropdownMenu!=null && dropdownMenu.endDrag())return true;
        boolean used=movingWindow || panning || draggedNode>=0 || resizing || dragTrack!=null;
        if(used)changedLayout();
        boolean movedInterface=movingWindow && focused==App.DEVICES && interfacePanel!=null;
        resizing=false;dragTrack=null;movingWindow=false; panning=false; draggedNode=-1;
        if(movedInterface)rebuildWidgets();
        return used;
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if(confirmation!=null || colourPicker!=null || wiring!=null || draggedNode>=0 || panning)return true;
        if(notificationsOpen && desktopNotifications() && notificationPanel().contains(x,y)){
            notificationFirst-=(int)Math.signum(vertical);
            clampNotificationScroll();
            return true;
        }
        if(dropdownMenu!=null){
            if(dropdownMenu.contains(x,y) && dropdownMenu.scroll(vertical))dropdownFirst=dropdownMenu.first();
            return true;
        }
        if(loginActive() || launcher)return true;
        if(y>=windowAreaHeight()){
            if(x>=48 && x<taskEnd()){
                double delta=horizontal!=0?horizontal:-vertical;
                if(delta<0 && taskFirst>0)scrollTasks(-1);
                else if(delta>0 && taskLast<windows.size())scrollTasks(1);
            }
            return true;
        }
        if(focused==null)return true;
        App target=null;
        for(var item:order.reversed())if(visible(item) && windows.get(item).contains(x,y)){target=item;break;}
        if(target==null)return !localMachine() || !StationClient.viewerInstalled;
        if(contentLoading(target))return true;
        if(target==App.CARTOGRAPHY && mapWindow!=null)return !mapWindow.inMap(x,y) || mapWindow.mouseScrolled(x,y,horizontal,vertical);
        if(machinePanel.current(windows.get(target)) && x>=windows.get(target).x+machinePanel.pane){
            if(machinePanel.queueOpen && machinePanel.queueOverflow>0){
                int inset=Math.clamp(machinePanel.queueInset-(int)Math.signum(vertical)*24,0,machinePanel.queueOverflow);
                if(inset!=machinePanel.queueInset){
                    machinePanel.queueInset=inset;
                    return true;
                }
            }
            var track=machinePanel.track;
            if(track!=null)machinePanel.scroll(Math.clamp(track.offset-(int)Math.signum(vertical),0,track.max));
            return true;
        }
        if(target==App.CATALOGUE){
            boolean shift=physicalShiftDown();
            double across=horizontal!=0?horizontal:shift?-vertical:0;
            materialRoutes.scroll((int)Math.signum(across)*36,shift?0:-(int)Math.signum(vertical)*24);
            return true;
        }
        if(target==focused && target==App.DEVICES && interfacePanel!=null && interfacePanel.scroll(vertical))return true;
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
        if(target==platterOrigin){
            int first=listWindow.y+listWindow.listTop;
            if(y>=first && y<first+listWindow.listRows*20){
                listWindow.offset=Math.clamp(listWindow.offset-(int)Math.signum(vertical),0,listWindow.listMax);
                rebuildWidgets();
            }
            return true;
        }
        if(target==App.HELP){
            if(x<listWindow.x+helpPaneX(listWindow.width)){
                if(y>=listWindow.y+HELP_NAV_TOP)
                    scrollSections(target,Math.clamp(helpNavigationOffset()-(int)Math.signum(vertical)*24,0,helpNavMax));
                return true;
            }
            if(y<listWindow.y+listWindow.listTop || y>=listWindow.y+listWindow.listTop+listWindow.scrollHeight)return true;
        }
        if(listWindow.furnaceLayout!=null && (y<listWindow.y+listWindow.furnaceLayout.tableTop()+DesktopTable.HEADER
                || y>=listWindow.y+(target==App.SETTINGS || unifiedSynthesisWindow() || fabricationMachine()
                ?listWindow.furnaceLayout.divider():listWindow.furnaceLayout.intakeTop())))return true;
        if(listWindow.directoryTable!=null && horizontal!=0){
            listWindow.tablePan=Math.clamp(listWindow.tablePan-(int)Math.signum(horizontal)*24,0,listWindow.directoryTable.horizontalMax());
            if(listWindow.inlineJobs)rebuildWidgets();
            return true;
        }
        if(target==App.DISPLAYS && displayTable!=null && horizontal!=0){displayPan=Math.clamp(displayPan-(int)Math.signum(horizontal)*24,0,displayTable.horizontalMax());return true;}
        if(target==App.ANALYTICS && analyticsTable!=null && horizontal!=0){analyticsPan=Math.clamp(analyticsPan-(int)Math.signum(horizontal)*24,0,analyticsTable.horizontalMax());return true;}
        if(target==App.PROCESSES && horizontal!=0 && processTable!=null){processPan=Math.clamp(processPan-(int)Math.signum(horizontal)*24,0,processTable.horizontalMax());return true;}
        if(target==App.PROCESSES){
            var window=windows.get(target);
            window.offset=Math.clamp(window.offset-(int)Math.signum(vertical),0,window.listMax);
            changedLayout();return true;
        }
        int bodyHeight=listWindow.height-listWindow.footerInset;
        var sectionPane=target==App.HARDWARE && platterOrigin!=target?hardwareSidebar(listWindow.width,bodyHeight):
                target==App.ORDERS?orderPanel.sidebar(listWindow.width,bodyHeight):
                target==App.MANUFACTURING && !localMachine()?manufacturingSidebar(listWindow.width,bodyHeight):null;
        if(sectionPane!=null && x>=listWindow.x+SIDEBAR_LEFT && x<listWindow.x+sectionPane.right
                && y>=listWindow.y+SIDEBAR_TOP && y<listWindow.y+sectionPane.bottom){
            int first=target==App.HARDWARE?hardwareFirst:target==App.ORDERS?orderPanel.first:machineFirst;
            scrollSections(target,Math.clamp(first-(int)Math.signum(vertical),0,Math.max(0,sectionPane.total-sectionPane.rows)));
            return true;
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
        if(focused==App.EDIT && x>=left+sidebarLeft() && x<left+w && y>=top+editorLayout().header() && y<top+inspectorEnd() && sidebarMax>0) {
            scrollSidebar(vertical>0?-18:18); return true;
        }
        if (!inGraph(x,y)) return true;
        changeGraphZoom(zoom*(vertical>0?1.2:1/1.2),x,y);return true;
    }
    private void scrollSections(App target,int next){
        if(target==App.ORDERS){orderPanel.first=next;rebuildWidgets();return;}
        if(target==App.HELP){
            scrollHelpNavigation(next);
            rebuildWidgets();
            return;
        }
        int first=target==App.HARDWARE?hardwareFirst:machineFirst;
        if(first==next)return;
        if(target==App.HARDWARE)hardwareFirst=next;
        else machineFirst=next;
        rebuildWidgets();
    }
    private void changeGraphZoom(double value,double x,double y){
        double old=zoom;
        zoom=Math.clamp(value,AutomationGraph.MIN_ZOOM,AutomationGraph.MAX_ZOOM);
        panX+=(int)Math.round((x-left-6-panX)*(1-zoom/old));
        panY+=(int)Math.round((y-top-editorLayout().canvas()-panY)*(1-zoom/old));
        changedLayout();rebuildWidgets();
    }
}
