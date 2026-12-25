package net.sprocketgames.mainframe.terminal;

import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.manufacturing.Orders;
import net.sprocketgames.mainframe.manufacturing.ProductFilter;

/** Client-side navigation and drafts. Only server previews determine what can be ordered. */
abstract class OrderBrowser {
    static final List<String> PAGES=List.of(Orders.DEFAULT_PAGE,"active","history");
    static final List<String> TYPES=List.of("","industrial_press","laser_fabricator");
    private static ProductFilter remembered=ProductFilter.ALL;
    ProductFilter products=remembered;
    int categories;
    Orders.Frame frame;
    // Switching pages discards the page data while the header keeps its last count.
    int activeCount=-1;
    int first,columns=1;
    final java.util.Set<String> collapsed=new java.util.HashSet<>();
    String expanded="";
    void expand(String item){
        expanded=expanded.equals(item)?"":item;
        refresh(false);
    }
    void fold(String id){
        if(!collapsed.add(id))collapsed.remove(id);
        refresh(false);
    }
    String mode=Orders.DEFAULT_PAGE,query="",type="",amount="",error="";
    private String pending="",selection="";
    private int serial,debounce,timeout,pollDelay,errorTime;
    private final java.util.ArrayList<Orders.Entry> productPages=new java.util.ArrayList<>();
    private boolean loadingProductPage;
    private int productPageFingerprint;

    abstract UUID ticket();
    abstract void refresh(boolean reset);
    static String text(String key,Object... args){
        return Component.translatable("mainframe.station.orders."+key,args).getString();
    }
    static String status(String id){return text("status."+id);}
    static String machineName(String type){
        if(type.isEmpty())return text("all");
        var item=DesktopResource.lookup("item","mainframe:"+type);
        return item==null?type:item.name();
    }
    boolean preview(){return mode.equals("new");}
    boolean active(){return mode.equals("active");}
    int total(){return frame==null?0:frame.total();}
    Orders.Detail detail(){return frame==null?null:frame.detail();}
    boolean busy(){return !pending.isEmpty() || debounce!=0;}
    boolean validAmount(){return parse()>0 && parse()<=Integer.MAX_VALUE;}
    private long parse(){return amount.isEmpty()?0:Long.parseLong(amount);}
    void adjust(int delta){
        amount=Long.toString(Math.clamp(parse()+delta,1,Integer.MAX_VALUE));
        debounce=1;
        refresh(false);
    }
    void quantity(String value){
        amount=value;debounce=validAmount()?4:0;
        refresh(false);
    }
    void search(String value){query=value;first=0;debounce=-4;}
    void open(){
        frame=null;
        if(preview() && products!=ProductFilter.ALL){
            filter(type);
            return;
        }
        request("open","","",0);
    }
    void poll(int rows){
        if(errorTime>0 && --errorTime==0){error="";refresh(false);}
        if(!pending.isEmpty()){
            if(--timeout<=0)open();
            return;
        }
        if(debounce<0){
            if(++debounce==0)select("");
            return;
        }
        if(debounce>0){
            if(--debounce==0 && validAmount())request("quantity","","",(int)parse());
            return;
        }
        int start=first*columns,visible=rows*columns;
        if(frame!=null && (start<frame.offset() || Math.min(start+visible,total())>frame.offset()+frame.entries().size())){
            request(mode,selection,query,Math.max(0,start-Math.clamp(64-visible,0,12)));
            return;
        }
        if(--pollDelay<=0)request(frame==null?"open":"refresh","","",0);
    }
    void receive(OrderChannel.Update packet){
        if(packet.sequence()!=serial)return;
        String command=pending;
        pending="";
        var incoming=packet.data();
        boolean continuation=loadingProductPage;
        loadingProductPage=false;
        if(!continuation)productPages.clear();
        boolean transition=packet.error().isEmpty() && (command.equals("create") || command.equals("repeat"));
        if(transition){
            mode=command.equals("repeat")?"new":"active";
            type=query=selection=amount="";first=0;
            if(command.equals("repeat"))products=ProductFilter.ALL;
        }
        if(preview() && incoming!=null && packet.error().isEmpty()){
            if(debounce<0){productPages.clear();return;}
            if(!transition && frame!=null && frame.total()==incoming.total()
                    && frame.entries().size()==frame.total()
                    && frame.catalogueFingerprint()==incoming.catalogueFingerprint()){
                incoming=withProducts(incoming,frame.entries());
            }else{
                int offset=incoming.offset();
                // The server may overlap the last page to keep it full.
                if(offset>productPages.size() || continuation && productPageFingerprint!=incoming.catalogueFingerprint()){
                    productPages.clear();
                    request(mode,incoming.detail()==null?"":incoming.detail().id(),query,0);
                    return;
                }
                productPageFingerprint=incoming.catalogueFingerprint();
                productPages.subList(offset,productPages.size()).clear();
                productPages.addAll(incoming.entries());
                if(productPages.size()<incoming.total()){
                    String id=incoming.detail()==null?"":incoming.detail().id();
                    request(mode,id,query,productPages.size());
                    loadingProductPage=true;
                    return;
                }
                var order=ItemPickerOrder.comparator();
                var entries=productPages.stream().sorted(java.util.Comparator.comparing(Orders.Entry::item,order)).toList();
                incoming=withProducts(incoming,entries);
            }
        }
        productPages.clear();
        frame=incoming;
        activeCount=frame==null?-1:frame.activeCount();
        if(!packet.error().isEmpty()){
            error=packet.error();
            errorTime=frame==null?0:90;
        }else if(frame!=null && errorTime==0)error="";
        if(preview() && frame!=null && frame.categories()!=0){
            categories=frame.categories();
            if((categories&products.bit())==0)products=ProductFilter.ALL;
        }
        var selected=detail();
        String id=selected==null?"":selected.id();
        boolean changed=transition || !selection.equals(id);
        if(changed){expanded="";collapsed.clear();}
        selection=id;
        if(changed || (debounce<=0 && command.equals("quantity")))
            amount=selected==null?"":Integer.toString(selected.quantity());
        refresh(changed);
    }
    private static Orders.Frame withProducts(Orders.Frame frame,List<Orders.Entry> products){
        return new Orders.Frame(products,frame.total(),0,frame.detail(),frame.categories(),frame.activeCount(),
                frame.catalogueFingerprint());
    }
    void page(String target){
        mode=target;first=0;
        selection=amount=query="";
        select("");
    }
    void select(String id){
        selection="";frame=null;
        request(mode,id,query,preview()?0:Math.max(0,first*columns));
        refresh(true);
    }
    void availability(ProductFilter choice){
        remembered=products=choice;
        filter(type);
    }
    void filter(String machine){
        type=machine;first=0;selection="";frame=null;
        request("filter",machine,query,products.ordinal());
        refresh(true);
    }
    void action(String action,String id,String value){
        request(action,id,value,0);
        refresh(false);
    }
    void request(String action,String id,String value,int number){
        loadingProductPage=false;
        if(!action.equals("refresh")){
            error="";errorTime=0;debounce=0;
            pending=action;timeout=80;
        }
        pollDelay=12;
        // A slow refresh may cross later polls. Invalidate it only when the user changes the view.
        if(!action.equals("refresh"))serial++;
        StationPlatform.sendOrders(new OrderChannel.Request(ticket(),serial,new Orders.Command(action,id,value,number)));
    }
}
