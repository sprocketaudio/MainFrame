package net.sprocketgames.mainframe.hardware;

import com.google.gson.Gson;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.server.level.ServerLevel;

/** Compatibility definitions and research credit belong to the world, independently of drives and backups. */
final class MaterialWorldState {
    private static final Gson JSON=new Gson();
    private record Knowledge(int processed,Long unlockedAt) {}
    private record Notice(long id,String kind,String material,int detail,long createdAt,Set<UUID> readBy,
                          long timestamp,NotificationService.Upgrade upgrade,NotificationService.Report report) {}
    private record Archive(int version,Map<String,MiningCatalogue.Resource> legacy,Map<UUID,Set<String>> unlocked,
                           Map<UUID,Map<String,Knowledge>> personal,Map<UUID,Map<String,Knowledge>> parties,
                           Map<UUID,List<Notice>> personalNotices,Map<UUID,List<Notice>> partyNotices,
                           Map<UUID,Set<UUID>> upgradeReports,long nextNoticeId,Map<UUID,Integer> milestones,
                           Map<UUID,Set<String>> personalProductions,Map<UUID,Set<String>> partyProductions,Map<UUID,Map<UUID,Long>> clearedParty,
                           Map<UUID,List<Notice>> computers,Set<UUID> reportedUpgrades, ProductionLedger.Archive production) {}
    private static final int NOTICE_LIMIT=64;

    private final Runnable dirty;
    final ProductionLedger production;
    private final Map<String,MiningCatalogue.Resource> legacy=new TreeMap<>();
    private final Map<UUID,Set<String>> unlocked=new HashMap<>();
    private final Map<UUID,Map<String,Knowledge>> personal=new HashMap<>(),parties=new HashMap<>();
    private final Map<UUID,List<Notice>> personalNotices=new HashMap<>(),partyNotices=new HashMap<>();
    private final Map<UUID,List<Notice>> computers=new HashMap<>();
    private final Set<UUID> pendingUpgrades=new HashSet<>();
    private final Set<UUID> reportedUpgrades=new HashSet<>();
    private final Map<UUID,int[]> unreadCounts=new HashMap<>();
    private final Map<UUID,Integer> milestones=new HashMap<>();
    private final Map<UUID,Set<String>> personalProductions=new HashMap<>(),partyProductions=new HashMap<>();
    int milestones(UUID owner){return milestones.getOrDefault(owner,0);}
    boolean earn(UUID owner,int bit){
        int flags=milestones(owner);
        if(!writable() || (flags & bit)!=0)return false;
        milestones.put(owner,flags|bit);
        dirty.run();
        return true;
    }
    boolean migrateMastery(UUID owner,int mastery,int retired,boolean complete){
        int flags=milestones(owner);
        if((flags & MainframeMilestones.SYNTHESIS_MASTERY_MIGRATED)!=0)return false;
        milestones.put(owner,(flags & ~(mastery|retired)) | MainframeMilestones.SYNTHESIS_MASTERY_MIGRATED
                | (complete?mastery:0));
        dirty.run();
        return true;
    }
    private final Map<UUID,Map<UUID,Long>> clearedParty=new HashMap<>();
    private long nextNoticeId=1;
    private long nextResearchRevision;
    private final Map<MaterialResearch.Scope,Long> researchRevisions=new HashMap<>();
    private byte[] unreadable;

    MaterialWorldState(Runnable dirty){this.dirty=dirty;this.production=new ProductionLedger(dirty);}
    static MaterialWorldState at(ServerLevel world){return NativeMaterialWorld.at(world);}
    Map<String,MiningCatalogue.Resource> legacy(){return Map.copyOf(legacy);}
    boolean unlocked(UUID owner,String material){return unlocked.getOrDefault(owner,Set.of()).contains(material);}
    boolean writable(){return unreadable==null;}
    long researchRevision(MaterialResearch.Scope scope){return researchRevisions.getOrDefault(scope,0L);}
    private void researchChanged(MaterialResearch.Scope scope){researchRevisions.put(scope,++nextResearchRevision);}

    private Map<UUID,Set<String>> productions(MaterialResearch.Scope scope){
        return scope.party()?partyProductions:personalProductions;
    }

    Set<String> completedProductions(MaterialResearch.Scope scope){
        return productions(scope).getOrDefault(scope.id(),Set.of());
    }

    void completeSynthesis(MaterialResearch.Scope scope,String material){
        if(!writable() || !productions(scope).computeIfAbsent(scope.id(),key->new HashSet<>()).add(material))return;
        researchChanged(scope);
        dirty.run();
    }

    private Map<UUID,Map<String,Knowledge>> ledger(MaterialResearch.Scope scope){return scope.party()?parties:personal;}

    MaterialResearch.Discovery discovery(MaterialResearch.Scope scope,MaterialCatalogue.Material material){
        var entry=ledger(scope).getOrDefault(scope.id(),Map.of()).get(material.id());
        return new MaterialResearch.Discovery(entry==null?0:entry.processed(),
                material.unlock().type().equals("known") || !scope.party() && unlocked(scope.id(),material.id())
                        || entry!=null && entry.unlockedAt()!=null);
    }

    void award(MaterialResearch.Scope scope,MaterialCatalogue.Material material,int inputs,long tick,boolean notify){
        if(!writable() || discovery(scope,material).unlocked())return;
        var records=ledger(scope).computeIfAbsent(scope.id(),key->new TreeMap<>());
        var prior=records.get(material.id());
        int required=material.unlock().required();
        int processed=(int)Math.min(required,(prior==null?0L:prior.processed())+inputs);
        boolean learned=required==0 || processed>=required;
        records.put(material.id(),new Knowledge(processed,learned?tick:null));
        if(learned && notify)addNotice(scope,"UNLOCKED",material.id(),0,tick);
        researchChanged(scope);
        dirty.run();
    }

    void reconcile(Map<String,MaterialCatalogue.Material> catalogue,long tick){
        if(!writable())return;
        for(var ledger:List.of(personal,parties))for(var records:ledger.values())for(var entry:records.entrySet()){
            var material=catalogue.get(entry.getKey());
            var previous=entry.getValue();
            if(material==null || previous.unlockedAt()!=null || !material.unlock().type().equals("processing")
                    || previous.processed()<material.unlock().required())continue;
            entry.setValue(new Knowledge(previous.processed(),tick));
            dirty.run();
        }
    }

    void remember(Map<String,MiningCatalogue.Resource> definitions){
        if(unreadable!=null)return;
        boolean changed=false;
        for(var entry:definitions.entrySet()){
            var previous=legacy.get(entry.getKey());
            if(previous==null && legacy.size()<8192 || previous!=null && previous.miningDifficulty()==0
                    && entry.getValue().miningDifficulty()>0){
                legacy.put(entry.getKey(),entry.getValue());
                changed=true;
            }
        }
        if(changed)dirty.run();
    }

    void credit(UUID owner,Set<String> signatures){
        if(owner==null || unreadable!=null)return;
        boolean changed=false;
        for(String signature:signatures){
            String material=MaterialCatalogue.oldMaterial(signature);
            if(material!=null && unlocked.computeIfAbsent(owner,key->new TreeSet<>()).add(material)){
                researchChanged(new MaterialResearch.Scope(owner,false));
                changed=true;
            }
        }
        if(changed)dirty.run();
    }

    private int[] counts(UUID computer){
        return unreadCounts.computeIfAbsent(computer,id->{
            int[] totals=new int[net.sprocketgames.mainframe.core.LogicProgram.Severity.values().length];
            for(var notice:computers.getOrDefault(id,List.of()))if(!notice.readBy().contains(id)){
                var severity=notice.report()==null?net.sprocketgames.mainframe.core.LogicProgram.Severity.WARNING:notice.report().severity();
                totals[severity.ordinal()]++;
            }
            return totals;
        });
    }

    int unread(UUID computer,net.sprocketgames.mainframe.core.LogicProgram.Severity severity){
        var totals=counts(computer);
        if(severity!=null)return totals[severity.ordinal()];
        int sum=0;
        for(int total:totals)sum+=total;
        return sum;
    }

    NotificationService.View inbox(UUID computer,UUID owner,MaterialResearch.Scope partyScope,boolean expanded){
        var personal=personalNotices.getOrDefault(owner,List.of());
        boolean shared=partyScope!=null && partyScope.party();
        var team=shared?partyNotices.getOrDefault(partyScope.id(),List.of()):List.<Notice>of();
        long through=shared?clearedParty.getOrDefault(owner,Map.of()).getOrDefault(partyScope.id(),0L):0;
        var local=computers.getOrDefault(computer,List.of());
        var result=new ArrayList<NotificationService.Entry>();
        int unread=unread(computer,null);
        // A computer uses one shared reader marker. Never store the identity of the operator.
        for(int i=local.size()-1;i>=0 && (expanded || result.isEmpty());i--)
            result.add(entry(local.get(i),computer,false));
        for(var stream:List.of(personal,team))for(var notice:stream){
            if(stream==team && notice.id()<=through)continue;
            if(!notice.readBy().contains(owner))unread++;
            if(!expanded && !result.isEmpty()){
                if(result.getFirst().id()>notice.id())continue;
                result.clear();
            }
            result.add(entry(notice,owner,stream==team));
        }
        if(expanded)result.sort(Comparator.comparingLong(NotificationService.Entry::id).reversed());
        return new NotificationService.View(result,unread);
    }

    private static NotificationService.Entry entry(Notice n,UUID reader,boolean party){
        return new NotificationService.Entry(n.id(),n.kind(),n.material(),n.detail(),n.createdAt(),n.timestamp(),
                n.readBy().contains(reader),party,n.report());
    }

    private void append(UUID computer,Notice notice){
        var stream=computers.computeIfAbsent(computer,k->new ArrayList<>());
        if(stream.size()==NOTICE_LIMIT)stream.removeFirst();
        stream.add(notice);
        unreadCounts.remove(computer);
        dirty.run();
    }

    void report(NotificationService.Report report,long tick){
        if(!writable() || report.computer()==null)return;
        append(report.computer(),new Notice(nextNoticeId++,"OPERATION","",0,Math.max(0,tick),Set.of(),System.currentTimeMillis(),null,report));
    }

    void clearNotices(UUID computer,UUID viewer,MaterialResearch.Scope party,long through){
        if(!writable() || through<1)return;
        long last=Math.min(through,nextNoticeId-1);
        var stream=personalNotices.get(viewer);
        boolean changed=stream!=null && stream.removeIf(event->event.id()<=last);
        var local=computers.get(computer);
        if(local!=null && local.removeIf(event->event.id()<=last)){
            unreadCounts.remove(computer);
            changed=true;
        }
        if(party!=null && party.party() && partyNotices.containsKey(party.id())){
            long seen=partyNotices.get(party.id()).stream().mapToLong(Notice::id).filter(id->id<=last).max().orElse(0);
            if(seen>clearedParty.getOrDefault(viewer,Map.of()).getOrDefault(party.id(),0L)){
                clearedParty.computeIfAbsent(viewer,k->new HashMap<>()).put(party.id(),seen);
                changed=true;
            }
        }
        if(changed)dirty.run();
    }

    boolean readNotice(UUID computer,UUID owner,MaterialResearch.Scope partyScope,long id){
        boolean changed=markRead(computers.get(computer),computer,id);
        if(changed)unreadCounts.remove(computer);
        changed|=markRead(personalNotices.get(owner),owner,id);
        if(partyScope!=null && partyScope.party())changed|=markRead(partyNotices.get(partyScope.id()),owner,id);
        if(changed)dirty.run();
        return changed;
    }

    boolean readAllNotices(UUID computer,UUID owner,MaterialResearch.Scope partyScope){
        boolean changed=markAll(computers.get(computer),computer);
        if(changed)unreadCounts.remove(computer);
        changed|=markAll(personalNotices.get(owner),owner);
        if(partyScope!=null && partyScope.party())changed|=markAll(partyNotices.get(partyScope.id()),owner);
        if(changed)dirty.run();
        return changed;
    }

    NotificationService.Upgrade upgrade(UUID computer,long id){
        for(var notice:computers.getOrDefault(computer,List.of()))
            if(notice.id()==id)return notice.upgrade();
        return null;
    }

    void reportUpgrade(UUID computer,long tick,java.util.function.Supplier<NotificationService.Upgrade> snapshot){
        if(!writable() || computer==null)return;
        if(reportedUpgrades.contains(computer)){
            if(pendingUpgrades.remove(computer)){
                var stream=computers.get(computer);
                for(int i=0;i<stream.size();i++){
                    var n=stream.get(i);
                    if(n.upgrade()!=null || !n.kind().equals("UPGRADE_ISSUE"))continue;
                    var report=snapshot.get();
                    if(report.issues().isEmpty()){pendingUpgrades.add(computer);return;}
                    stream.set(i,new Notice(n.id(),n.kind(),n.material(),report.issues().size(),n.createdAt(),
                            n.readBy(),n.timestamp(),report,null));
                    dirty.run();
                    break;
                }
            }
            return;
        }
        var upgrade=snapshot.get();
        if(upgrade.issues().isEmpty())return;
        reportedUpgrades.add(computer);
        append(computer,new Notice(nextNoticeId++,"UPGRADE_ISSUE","",upgrade.issues().size(),
                Math.max(0,tick),Set.of(),System.currentTimeMillis(),upgrade,null));
    }

    private void addNotice(MaterialResearch.Scope scope,String kind,String material,int detail,long tick){
        addNotice(scope,kind,material,detail,tick,null);
    }

    private void addNotice(MaterialResearch.Scope scope,String kind,String material,int detail,long tick,NotificationService.Upgrade upgrade){
        var streams=scope.party()?partyNotices:personalNotices;
        if(streams.size()>=8192 && !streams.containsKey(scope.id()))return;
        var stream=streams.computeIfAbsent(scope.id(),key->new ArrayList<>());
        if(stream.size()==NOTICE_LIMIT)stream.removeFirst();
        stream.add(new Notice(nextNoticeId++,kind,material,detail,Math.max(0,tick),Set.of(),System.currentTimeMillis(),upgrade,null));
    }

    private static boolean markRead(List<Notice> stream,UUID reader,long id){
        if(stream==null)return false;
        for(int i=0;i<stream.size();i++){
            var notice=stream.get(i);
            if(notice.id()!=id || notice.readBy().contains(reader))continue;
            var readers=new HashSet<>(notice.readBy());readers.add(reader);
            stream.set(i,new Notice(notice.id(),notice.kind(),notice.material(),notice.detail(),notice.createdAt(),
                    Set.copyOf(readers),notice.timestamp(),notice.upgrade(),notice.report()));
            return true;
        }
        return false;
    }

    private static boolean markAll(List<Notice> stream,UUID reader){
        if(stream==null)return false;
        boolean changed=false;
        for(int i=0;i<stream.size();i++){
            var notice=stream.get(i);
            if(notice.readBy().contains(reader))continue;
            var readers=new HashSet<>(notice.readBy());readers.add(reader);
            stream.set(i,new Notice(notice.id(),notice.kind(),notice.material(),notice.detail(),notice.createdAt(),
                    Set.copyOf(readers),notice.timestamp(),notice.upgrade(),notice.report()));
            changed=true;
        }
        return changed;
    }

    byte[] bytes(){
        if(unreadable!=null)return unreadable;
        return JSON.toJson(new Archive(9,legacy,unlocked,personal,parties,personalNotices,partyNotices,Map.of(),
                nextNoticeId,milestones,personalProductions,partyProductions,clearedParty,computers,reportedUpgrades,production.archive()))
                .getBytes(StandardCharsets.UTF_8);
    }

    void load(byte[] bytes){
        try{
            var saved=JSON.fromJson(new String(bytes,StandardCharsets.UTF_8),Archive.class);
            if(saved==null || (saved.version<1 || saved.version>9) || saved.legacy==null || saved.unlocked==null
                    || saved.version>=2 && (saved.personal==null || saved.parties==null) || saved.legacy.size()>8192
                    || saved.legacy.entrySet().stream().anyMatch(entry->entry.getValue()==null || !entry.getKey().equals(entry.getValue().item())
                        || entry.getValue().synthesisDifficulty()<=0 || entry.getValue().synthesisDifficulty()>Integer.MAX_VALUE/20)
                    || saved.unlocked.containsValue(null))
                throw new IllegalArgumentException("Unsupported material data archive");
            legacy.putAll(saved.legacy);
            unlocked.putAll(saved.unlocked);
            if(saved.version>=2){
                readLedger(saved.personal,personal,saved.version);
                readLedger(saved.parties,parties,saved.version);
            }
            if(saved.version>=3)readNotices(saved);
            if(saved.version>=7)clearedParty.putAll(saved.clearedParty);
            if(saved.version>=6){
                readProductions(saved.personalProductions,personalProductions);
                readProductions(saved.partyProductions,partyProductions);
            }
            if(saved.version>=9)production.load(saved.production);
            if(saved.milestones!=null)milestones.putAll(saved.milestones);
        }catch(RuntimeException invalid){
            unreadable=bytes;
            production.clear();
            legacy.clear();
            unlocked.clear();
            personal.clear();
            parties.clear();
            personalNotices.clear();
            partyNotices.clear();clearedParty.clear();
            computers.clear();reportedUpgrades.clear();unreadCounts.clear();
            personalProductions.clear();
            partyProductions.clear();
            com.mojang.logging.LogUtils.getLogger().error("Cannot read material world state",invalid);
        }
    }

    private static void readProductions(Map<UUID,Set<String>> from,Map<UUID,Set<String>> to){
        if(from==null)throw new IllegalArgumentException("Missing production records");
        from.forEach((owner,materials)->{
            if(owner==null || materials==null || materials.stream().anyMatch(id->id==null || id.isEmpty()))
                throw new IllegalArgumentException("Invalid production record");
            to.put(owner,new HashSet<>(materials));
        });
    }

    private void readNotices(Archive saved){
        if(saved.personalNotices==null || saved.partyNotices==null || saved.upgradeReports==null || saved.nextNoticeId<1
                || saved.personalNotices.size()>8192 || saved.partyNotices.size()>8192 || saved.upgradeReports.size()>8192)
            throw new IllegalArgumentException("Invalid notification archive");
        readNotices(saved.personalNotices,personalNotices);
        readNotices(saved.partyNotices,partyNotices);
        if(saved.version>=8){
            readNotices(saved.computers,computers);
            reportedUpgrades.addAll(saved.reportedUpgrades);
        }else migrateNotices(saved);
        computers.forEach((id,list)->{
            for(var n:list)if(n.kind().equals("UPGRADE_ISSUE") && n.upgrade()==null)pendingUpgrades.add(id);
        });
        long max=java.util.stream.Stream.of(personalNotices,partyNotices,computers)
                .flatMap(map->map.values().stream()).flatMap(List::stream).mapToLong(Notice::id).max().orElse(0);
        if(saved.nextNoticeId<=max)throw new IllegalArgumentException("Invalid notification sequence");
        nextNoticeId=saved.nextNoticeId;
    }

    // Versions 3-7 delivered operations to the owner and could copy the same upgrade
    // report into several operators' histories. Only move events with a reliable origin.
    private void migrateNotices(Archive saved){
        record Migration(UUID computer,Notice notice){}
        var moved=new ArrayList<Migration>();
        var upgrades=new HashMap<UUID,Notice>();
        for(var row:personalNotices.entrySet()){
            var known=saved.upgradeReports.getOrDefault(row.getKey(),Set.of());
            long reports=row.getValue().stream().filter(n->n.kind().equals("UPGRADE_ISSUE")).count();
            for(var it=row.getValue().iterator();it.hasNext();){
                var n=it.next();
                boolean upgrade=n.kind().equals("UPGRADE_ISSUE");
                UUID id=n.report()!=null?n.report().computer():n.upgrade()!=null?n.upgrade().source():null;
                if(upgrade && id==null && reports==1 && known.size()==1)id=known.iterator().next();
                if(id==null)continue;
                it.remove();
                var old=upgrade?upgrades.get(id):null;
                boolean read=n.readBy().contains(row.getKey()) || old!=null && !old.readBy().isEmpty();
                if(old!=null && (n.upgrade()==null || old.upgrade()!=null && old.id()<n.id()))n=old;
                var shared=new Notice(n.id(),n.kind(),n.material(),n.detail(),n.createdAt(),read?Set.of(id):Set.of(),
                        n.timestamp(),n.upgrade(),n.report());
                if(upgrade)upgrades.put(id,shared);
                else moved.add(new Migration(id,shared));
            }
        }
        // Carry forward delivery markers even for reports already cleared in the old OS.
        for(var ids:saved.upgradeReports.values())reportedUpgrades.addAll(ids);
        reportedUpgrades.addAll(upgrades.keySet());
        upgrades.forEach((id,n)->moved.add(new Migration(id,n)));
        moved.sort(Comparator.comparingLong(m->m.notice().id()));
        for(var row:moved)append(row.computer(),row.notice());
        dirty.run();
    }

    private static void readNotices(Map<UUID,List<Notice>> from,Map<UUID,List<Notice>> to){
        from.forEach((scope,events)->{
            if(scope==null || events==null || events.size()>NOTICE_LIMIT || events.stream().anyMatch(event->event==null
                    || event.id()<1 || event.kind()==null || !Set.of("IDENTIFIED","UNLOCKED","UPGRADE_ISSUE","OPERATION").contains(event.kind())
                    || event.kind().equals("OPERATION")!=(event.report()!=null)
                    || event.material()==null || event.material().length()>256 || event.detail()<0 || event.detail()>1024
                    || event.createdAt()<0 || event.timestamp()<0 || event.readBy()==null || event.readBy().size()>4096
                    || event.readBy().contains(null) || event.upgrade()!=null && (event.upgrade().computer()==null
                    || event.upgrade().issues()==null || event.upgrade().issues().size()>MiningUpgrade.MAX_NOTES)))
                throw new IllegalArgumentException("Invalid notification events");
            to.put(scope,new ArrayList<>(events));
        });
    }

    private static void readLedger(Map<UUID,Map<String,Knowledge>> from,Map<UUID,Map<String,Knowledge>> to,int version){
        from.forEach((owner,entries)->{
            if(owner==null || entries==null || entries.values().stream().anyMatch(entry->entry==null || entry.processed()<0 || entry.unlockedAt()!=null && entry.unlockedAt()<0))
                throw new IllegalArgumentException("Invalid material research record");
            var retained=new TreeMap<String,Knowledge>();
            entries.forEach((id,entry)->{
                if(entry.unlockedAt()!=null || version>=4 && entry.processed()>0)retained.put(id,entry);
            });
            if(!retained.isEmpty())to.put(owner,retained);
        });
    }
}
