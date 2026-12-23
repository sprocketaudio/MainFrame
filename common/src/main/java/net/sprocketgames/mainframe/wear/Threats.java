package net.sprocketgames.mainframe.wear;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import static net.sprocketgames.mainframe.wear.FieldNotes.JSON;

/** Server-owned observations. No target ID or discovery is accepted from the client. */
final class Threats {
    static final String APP="threat_analysis";
    private static final String PREFIX="mf_field_threat_";
    static final class Profile {
        String id,name;
        double minHealth=-1,maxHealth,minArmour=-1,maxArmour,minAttack=-1,maxAttack,damage;
        int encounters,kills;
        Set<String> drops=new LinkedHashSet<>();
        Map<String,String> variants=new LinkedHashMap<>();
        transient int slot;
        transient Set<UUID> recent=new LinkedHashSet<>();

        boolean observe(Mob mob,double attack){
            double hp=mob.getMaxHealth(),armour=mob.getArmorValue();
            boolean changed=hp>maxHealth || hp<minHealth || armour>maxArmour || armour<minArmour
                    || attack>=0 && (minAttack<0 || attack<minAttack || attack>maxAttack);
            minHealth=minHealth<0?hp:Math.min(minHealth,hp);
            maxHealth=Math.max(maxHealth,hp);
            minArmour=minArmour<0?armour:Math.min(minArmour,armour);
            maxArmour=Math.max(maxArmour,armour);
            if(attack>=0){
                minAttack=minAttack<0?attack:Math.min(minAttack,attack);
                maxAttack=Math.max(maxAttack,attack);
            }
            if(recent.add(mob.getUUID())){
                if(recent.size()>64)recent.remove(recent.iterator().next());
                encounters++;
                changed=true;
            }
            return changed;
        }
    }

    record Live(int entity,int progress,String name,double hp,double max,int armour,double attack,
                String kind,boolean targeting,String effects,String variants,int exceptional){}
    private final Map<String,Profile> profiles=new LinkedHashMap<>();
    private final String key;
    private UUID focus;
    private int scanEntity=-1;
    // Validate a lock between five-tick updates without searching the area again.
    void checkScan(ServerPlayer p){
        if(scanEntity<0)return;
        if(p.level().getEntity(scanEntity) instanceof Mob m && m.getUUID().equals(focus)
                && m.isAlive() && !m.isInvisibleTo(p) && p.isAlive() && !p.isSpectator()
                && m.getBoundingBox().inflate(.20).clip(p.getEyePosition(),p.getEyePosition().add(p.getLookAngle().scale(16))).isPresent()
                && p.hasLineOfSight(m) && key.equals(PREFIX+Visors.device(p)) && Visors.active(p,APP))return;
        focus=null;
        scanEntity=-1;
    }
    private int started;
    private Set<String> scanning=Set.of();
    private Iterator<Profile> outgoing;
    private boolean first;
    private int requested=-100;

    Threats(ServerPlayer p,UUID device){
        key=PREFIX+device;
        load(p,key,profiles);
    }

    // Separate strings keep larger catalogues out of the waypoint size budget.
    private static void load(ServerPlayer p,String key,Map<String,Profile> result){
        var tag=p.getPersistentData();
        for(int i=0;;i++){
            String raw=NativeVisor.data(tag,key+"_"+i);
            if(raw.isEmpty())break;
            var profile=JSON.fromJson(raw,Profile.class);
            profile.slot=i;
            String seen=NativeVisor.data(tag,key+"_seen_"+i);
            if(!seen.isEmpty())profile.recent.addAll(Arrays.asList(JSON.fromJson(seen,UUID[].class)));
            result.put(profile.id,profile);
        }
    }
    private static void write(ServerPlayer p,String key,int i,Profile profile){
        var tag=p.getPersistentData();
        tag.putString(key+"_"+i,JSON.toJson(profile));
        tag.putString(key+"_seen_"+i,JSON.toJson(profile.recent));
    }
    private void save(ServerPlayer p,Profile profile){
        write(p,key,profile.slot,profile);
    }
    static void sync(ServerPlayer p,UUID device,UUID library,boolean restore){
        String local=PREFIX+device,remote=PREFIX+"backup_"+library;
        String target=restore?local:remote;
        Map<String,Profile> merged=new LinkedHashMap<>(),source=new LinkedHashMap<>();
        load(p,target,merged);
        load(p,restore?remote:local,source);
        for(Profile r:source.values()){
            Profile a=merged.putIfAbsent(r.id,r);
            if(a==null)continue;
            a.minHealth=Math.min(a.minHealth,r.minHealth);a.maxHealth=Math.max(a.maxHealth,r.maxHealth);
            a.minArmour=Math.min(a.minArmour,r.minArmour);a.maxArmour=Math.max(a.maxArmour,r.maxArmour);
            if(r.minAttack>=0)a.minAttack=a.minAttack<0?r.minAttack:Math.min(a.minAttack,r.minAttack);
            a.maxAttack=Math.max(a.maxAttack,r.maxAttack);
            a.damage=Math.max(a.damage,r.damage);
            a.kills=Math.max(a.kills,r.kills);
            a.encounters=Math.max(a.encounters,r.encounters);
            a.variants.putAll(r.variants);a.drops.addAll(r.drops);
            a.recent.addAll(r.recent);
            while(a.recent.size()>64)a.recent.remove(a.recent.iterator().next());
        }
        int i=0;
        for(Profile profile:merged.values())write(p,target,i++,profile);
    }

    void stopListing(){outgoing=null;}
    void send(ServerPlayer p){
        if(p.tickCount-requested<10)return;
        requested=p.tickCount;
        outgoing=List.copyOf(profiles.values()).iterator();
        first=true;
        page(p);
    }
    private void page(ServerPlayer p){
        List<FieldNotes.Note> notes=new ArrayList<>();
        int size=0;
        while(outgoing.hasNext() && size<12000){
            var r=outgoing.next();
            var note=new FieldNotes.Note("threat",r.name,r.id,0,0,JSON.toJson(r),r.encounters);
            size+=JSON.toJson(note).length();
            notes.add(note);
        }
        WearPacket.send(p,first?"notes":"more_threats",JSON.toJson(notes));
        first=false;
        if(!outgoing.hasNext())outgoing=null;
    }

    private static String id(Mob m){return BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).toString();}
    private static double attack(Mob m){
        var value=m.getAttribute(Attributes.ATTACK_DAMAGE);
        return value==null?-1:value.getValue();
    }
    void combat(ServerPlayer p,Mob mob,float damage){
        Profile r=profiles.get(id(mob));
        if(r==null)return;
        if(r.observe(mob,attack(mob)) || damage>r.damage){
            r.damage=Math.max(r.damage,damage);
            save(p,r);
        }
    }
    boolean observing(Mob mob,boolean killed){
        return (killed || mob.getUUID().equals(focus)) && profiles.containsKey(id(mob));
    }
    void death(ServerPlayer p,Mob mob,boolean killed,Collection<ItemEntity> drops){
        if(mob.isInvisibleTo(p) || mob.distanceToSqr(p)>256 || !p.hasLineOfSight(mob))return;
        Profile r=profiles.get(id(mob));
        r.observe(mob,attack(mob));
        if(killed)r.kills++;
        for(var drop:drops){
            String item=BuiltInRegistries.ITEM.getKey(drop.getItem().getItem()).toString();
            if(!drop.getItem().isEmpty() && item.length()<=128 && r.drops.size()<96)r.drops.add(item);
        }
        save(p,r);
    }

    private Mob target(ServerPlayer p){
        var eye=p.getEyePosition();
        var end=eye.add(p.getLookAngle().scale(16));
        Mob best=null;
        double nearest=257;
        for(var m:p.level().getEntitiesOfClass(Mob.class,new AABB(eye,end).inflate(.22))){
            if(!m.isAlive() || m.isInvisibleTo(p) || !m.isPickable())continue;
            var hit=m.getBoundingBox().inflate(m.getUUID().equals(focus)?.20:.035).clip(eye,end);
            if(hit.isEmpty())continue;
            double d=hit.get().distanceToSqr(eye);
            if(d<nearest && p.hasLineOfSight(m)){best=m;nearest=d;}
        }
        return best!=null && FieldNotes.allowed(p,best.blockPosition())?best:null;
    }

    private static String shortText(String s){return s.substring(0,Math.min(96,s.length()));}
    private static int exceptional(Mob mob,double attack){
        // Entity.getType erases the type parameter, but the instance here is a Mob.
        @SuppressWarnings("unchecked")
        var type=(EntityType<? extends LivingEntity>)mob.getType();
        var base=DefaultAttributes.getSupplier(type);
        if(base==null)return 0;
        int flags=0;
        if(mob.getMaxHealth()>base.getValue(Attributes.MAX_HEALTH)*1.2)flags|=1;
        if(mob.getArmorValue()>base.getValue(Attributes.ARMOR)+1)flags|=2;
        if(attack>=0 && base.hasAttribute(Attributes.ATTACK_DAMAGE)
                && attack>base.getValue(Attributes.ATTACK_DAMAGE)*1.2)flags|=4;
        return flags;
    }
    void tick(ServerPlayer p,boolean active,boolean hidden){
        if(outgoing!=null){
            if(Visors.installed(Visors.equipped(p)).contains(APP))page(p);
            else stopListing();
        }
        scanEntity=-1;
        Mob m=active && p.isAlive() && !p.isSpectator()?target(p):null;
        if(m==null){focus=null;return;}
        String id=id(m);
        Profile r=profiles.get(id);
        Map<String,String> variants=ThreatMutations.applied(m);
        if(!m.getUUID().equals(focus) || !scanning.equals(variants.keySet())){
            focus=m.getUUID();started=p.tickCount;
            scanning=Set.copyOf(variants.keySet());
        }
        boolean known=r!=null && r.variants.keySet().containsAll(scanning);
        int elapsed=p.tickCount-started;
        if(!known && elapsed<40){
            scanEntity=m.getId();
            if(!hidden)WearPacket.send(p,"threat",JSON.toJson(new Live(m.getId(),elapsed,"",0,0,0,-1,"",false,"","",0)));
            return;
        }
        if(r==null){
            r=new Profile();r.id=id;r.name=shortText(m.getType().getDescription().getString());
            r.slot=profiles.size();
            profiles.put(id,r);
        }
        if(!known){
            if(!variants.isEmpty())ThreatMutations.discover(p,m);
            r.variants.putAll(variants);
        }
        double attack=attack(m);
        if(r.observe(m,attack) || !known)save(p,r);
        if(hidden)return;
        String kind=m instanceof NeutralMob?"neutral":m.getType().getCategory()==MobCategory.MONSTER?"hostile":
                m instanceof AgeableMob && attack<0?"passive":"";
        String effects=m.getActiveEffects().stream().limit(8)
                .map(e->e.getEffect().value().getDisplayName().getString()+(e.getAmplifier()>0?" "+(e.getAmplifier()+1):""))
                .collect(java.util.stream.Collectors.joining(", "));
        String details=variants.values().stream().limit(8).collect(java.util.stream.Collectors.joining(", "));
        String extra=Visors.extraObservation(m).trim();
        if(!extra.isEmpty())details+=(details.isEmpty()?"":", ")+shortText(extra);
        WearPacket.send(p,"threat",JSON.toJson(new Live(m.getId(),40,shortText(m.getName().getString()),
                m.getHealth(),m.getMaxHealth(),m.getArmorValue(),attack,kind,m.getTarget()==p,
                shortText(effects),details,exceptional(m,attack))));
    }
}
