package net.sprocketgames.mainframe.hardware.power;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.core.ThermalBalance;
import net.sprocketgames.mainframe.core.ThermalJunction;
import net.sprocketgames.mainframe.core.ThermalPlant;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.LoadedWorld;
import net.sprocketgames.mainframe.runtime.NetworkConfig;

/** Bounded thermal contacts from a connected conductor bank to pipes and ambient surfaces. */
final class ThermalConductors {
    private static final int LIMIT=128;
    private static final Direction[] FACES=Direction.values();

    // Keep one representative per chunk, but always recheck loading and permissions.
    static boolean claimsAllowed(ServerLevel world,List<BlockPos> claims,UUID owner){
        for(int i=0;i<claims.size();i++){
            var pos=claims.get(i);
            if(!LoadedWorld.loaded(world,pos) || !AccessPolicy.allowed(world,pos,owner))return false;
        }
        return true;
    }

    static final class Bank {
        final Set<BlockPos> pipes;
        final List<BlockPos> claims;
        final int air,fins;
        double temperature=Double.NaN,received,returned,rejected;
        int flowing;
        UUID owner;
        Bank(Set<BlockPos> pipes,List<BlockPos> claims,int air,int fins){
            this.pipes=pipes;this.claims=claims;this.air=air;this.fins=fins;
        }
        int fins(){return fins;}
        Set<BlockPos> pipes(){return pipes;}
        boolean allowed(ServerLevel world,UUID owner){
            return claimsAllowed(world,claims,owner);
        }
    }
    private record Exchange(Bank bank,List<CoolingPlumbing.Segment> contacts,ThermalJunction junction){}
    private final ServerLevel world;
    private final Map<BlockPos,Bank> cache=new HashMap<>();
    private final Set<BlockPos> internal=new HashSet<>(), exterior=new TreeSet<>();
    private final List<Exchange> exchanges=new ArrayList<>();
    private final Map<CoolingPlumbing.Segment,Integer> contactsPerPipe=new HashMap<>();
    private final Map<CoolingPlumbing.Link,Integer> contactsPerLoop=new HashMap<>();
    private final Map<CoolingPlumbing.Segment,Double> passiveContact=new HashMap<>();
    // Segments are canonical objects from the current topology. Keep scratch storage with it.
    private final Map<CoolingPlumbing.Segment,Integer> converters=new IdentityHashMap<>();
    private final it.unimi.dsi.fastutil.objects.Object2DoubleLinkedOpenHashMap<ReservoirNetwork.Group> changed=
            new it.unimi.dsi.fastutil.objects.Object2DoubleLinkedOpenHashMap<>();
    private final it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet<CoolingPlumbing.Link> affected=
            new it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet<>();

    ThermalConductors(ServerLevel world){this.world=world;}
    void internal(BlockPos pos){internal.add(pos);}
    void external(BlockPos pos){exterior.add(pos);}
    void resetConverters(){converters.clear();}
    void addConverter(CoolingPlumbing.Segment pipe){converters.merge(pipe,1,Integer::sum);}

    double converterContact(CoolingPlumbing.Segment pipe,double nominal,double film){
        return Math.min(nominal,(film-passiveFilm(pipe,film))/Math.max(1,converters.getOrDefault(pipe,0)));
    }

    private double passiveFilm(CoolingPlumbing.Segment pipe,double film){
        if(!converters.containsKey(pipe))return film;
        var passive=passiveContact.get(pipe);
        return passive==null?0:film*passive/(passive+converters.get(pipe)*ThermalPlant.CELL_CONTACT);
    }

    void prepare(Map<BlockPos,CoolingPlumbing.Segment> pipes){
        if(exterior.isEmpty())return;
        var balance=NetworkConfig.thermals();
        Set<Bank> unique=Collections.newSetFromMap(new IdentityHashMap<>());
        for(var pipe:exterior)for(var face:FACES){
            var next=pipe.relative(face);
            ReservoirNetwork.watchThermal(world,next);
            var bank=bank(next);
            if(bank==null || !unique.add(bank))continue;
            var contacts=bank.pipes.stream().filter(exterior::contains).map(pipes::get).toList();
            if(contacts.isEmpty() || contacts.size()==1 && bank.air==0 && bank.fins==0)continue;
            exchanges.add(new Exchange(bank,contacts,new ThermalJunction(contacts.size())));
            double nominal=ThermalPlant.bankSurface(balance,bank.air,bank.fins)/contacts.size();
            if(contacts.size()>1)nominal+=balance.contact();
            for(var contact:contacts){
                contactsPerPipe.merge(contact,1,Integer::sum);
                contactsPerLoop.merge(contact.link(),1,Integer::sum);
                passiveContact.merge(contact,nominal,Double::sum);
            }
        }
    }

    void exchange(ThermalBalance balance){
        changed.clear();
        affected.clear();
        for(var exchange:exchanges){
            var bank=exchange.bank;
            bank.temperature=Double.NaN;
            bank.received=bank.returned=bank.rejected=0;
            bank.flowing=0;
            bank.owner=null;
            UUID owner=null;
            boolean allowed=true;
            int count=exchange.contacts.size();
            for(int i=0;i<count;i++){
                var contact=exchange.contacts.get(i);
                var link=contact.link();
                if(link.flow<=0 || !link.group.valid){
                    exchange.junction.sample(i,balance.ambient(),0,0);
                    continue;
                }
                UUID next=link.group.members.getFirst().owner;
                if(owner==null || !owner.equals(next)){
                    if(!exchange.bank.allowed(world,next) || owner!=null && !AccessPolicy.teammate(owner,next)){
                        allowed=false;
                        break;
                    }
                    if(owner==null)owner=next;
                }
                bank.flowing++;
                var fluid=link.group.tank.fluid();
                double mass=link.flow*contact.fraction()*fluid.specificHeat();
                // Split one pipe film across its banks. Bound simultaneous post-pass corrections by path mass.
                double film=Math.min(passiveFilm(contact,ThermalPlant.bankFilm(balance))*fluid.conductivity()/contactsPerPipe.get(contact),
                        mass/contactsPerLoop.get(link));
                exchange.junction.sample(i,link.loop.temperature(contact.index()),mass,film,
                        link.loop.receivingCapacity(contact.index(),fluid)/contactsPerLoop.get(link),
                        link.loop.availableHeat(contact.index(),fluid)/contactsPerLoop.get(link));
            }
            if(!allowed || owner==null)continue;
            double surface=ThermalPlant.bankSurface(balance,exchange.bank.air,exchange.bank.fins);
            exchange.junction.solve(balance.ambient(),surface);
            bank.temperature=exchange.junction.temperature();
            bank.owner=owner;
            for(int i=0;i<count;i++){
                var contact=exchange.contacts.get(i);
                var link=contact.link();
                double heat=exchange.junction.heat(i);
                double rejected=exchange.junction.rejected(i);
                bank.received+=Math.max(0,-heat);
                bank.returned+=Math.max(0,heat);
                bank.rejected+=rejected;
                if(heat==0 && rejected==0)continue;
                link.loop.queueContactHeat(contact.index(),heat);
                link.rejected+=rejected;
                link.exchanged+=heat+rejected;
                link.group.rejected+=rejected;
                changed.addTo(link.group,heat);
                affected.add(link);
            }
        }
        for(var link:affected){
            link.loop.flushContactHeat();
            link.returnTemperature=link.loop.returnTemperature();
        }
        var changes=changed.object2DoubleEntrySet().fastIterator();
        while(changes.hasNext()){
            var entry=changes.next();
            double heat=entry.getDoubleValue();
            if(heat==0)continue;
            var group=entry.getKey();
            group.tank.adjustHeat(heat);
            group.absorbed+=heat;
            group.dirty();
        }
    }

    // Inspection must never start a component survey.
    Bank cached(BlockPos pos){return cache.get(pos);}

    Bank bank(BlockPos start){
        if(cache.containsKey(start))return cache.get(start);
        if(internal.contains(start))return null;
        if(!ReservoirNetwork.loaded(world,start) || HardwareBlocks.part(world.getBlockState(start))!=Part.THERMAL_CONDUCTOR)return null;
        var conductors=new LinkedHashSet<BlockPos>();
        var queue=new ArrayDeque<BlockPos>();
        var pipes=new TreeSet<BlockPos>();
        var claims=new HashMap<Long,BlockPos>();
        queue.add(start);conductors.add(start);
        int air=0,fins=0;
        boolean complete=true;
        while(!queue.isEmpty() && complete){
            var pos=queue.remove();
            claim(claims,pos);
            for(var face:FACES){
                var next=pos.relative(face);
                ReservoirNetwork.watchThermal(world,next);
                if(!ReservoirNetwork.loaded(world,next)){complete=false;break;}
                var state=world.getBlockState(next);
                var part=HardwareBlocks.part(state);
                if(part==Part.THERMAL_CONDUCTOR && !internal.contains(next) && conductors.add(next)){
                    if(conductors.size()>LIMIT){complete=false;break;}
                    queue.add(next);
                }else if(part==Part.COOLANT_PIPE && exterior.contains(next)){
                    pipes.add(next);claim(claims,next);
                }else if(state.isAir())air++;
                else if(state.getBlock() instanceof SupplyBlock.CoolingFin && state.getValue(BlockStateProperties.FACING)==face){
                    var tip=next.relative(face);
                    ReservoirNetwork.watchThermal(world,tip);
                    if(ReservoirNetwork.loaded(world,tip) && world.getBlockState(tip).isAir()){
                        fins++;claim(claims,next);
                    }
                }
            }
        }
        var result=complete?new Bank(Collections.unmodifiableSet(pipes),List.copyOf(claims.values()),air,fins):null;
        for(var pos:conductors)cache.put(pos,result);
        return result;
    }

    private static void claim(Map<Long,BlockPos> claims,BlockPos pos){
        claims.putIfAbsent(ReservoirNetwork.chunkKey(pos.getX()>>4,pos.getZ()>>4),pos);
    }
}
