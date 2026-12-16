package net.sprocketgames.mainframe.hardware.power;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.core.StarterRule.Input;
import net.sprocketgames.mainframe.core.StarterRule.Reading;
import net.sprocketgames.mainframe.core.CoolantReservoir;
import net.sprocketgames.mainframe.core.ThermalPlant;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.LoadedWorld;

/** One server sample format for inspection packets, Jade and paid sensor readings.
 * Temperatures and HU are in thousandths, percentages in hundredths. */
final class ThermalMeasurements {
    private ThermalMeasurements(){}
    static final int INVALID=0, CHAMBER=1, ARRAY=2, CELL=3, BANK=4;
    static final long NA=Long.MIN_VALUE;
    static final List<String> STATUS=List.of("forming","incomplete","disabled","two_loops","difference","full",
            "generating","no_flow","no_fuel","hot","burning","no_fluid","heating","vaporising","needs_salts",
            "unsafe_loop","commissioning","signal","duplicate_output");
    static final int KIND=0, STATE=1;
    static final int HOT=2,COLD=3,GENERATION=4,EFFICIENCY=5,DRAWN=6,REJECTED=7,
            ACTIVE=8,INSTALLED=9,DELIVERY=10,OUTPUT=11,STORED=12,OUTPUT_LIMIT=13,BUFFER_LIMIT=14,
            HOT_MEDIUM=15,COLD_MEDIUM=16,MEASURED=17,COMMISSIONING=18,POTENTIAL=19;
    static final int FUEL=2,SECONDS=3,INTERNAL=4,INLET=5,OUTLET=6,FLOW=7,HEAT=8,FIRED=9,
            MEDIUM=10,PROGRESS=11,QUEUED=12,BUFFERED=13,SPACE=14,PRODUCED=15,FEED_POWER=16,
            NEXT=17,REGULATED=18,USABLE=19,FEED=20,LIMIT=21,CONNECTED=22,QUEUED_COUNT=23,TANK_CAPACITY=24;
    static final int TANK_TEMPERATURE=25,CONDENSATION=26,PHASE_CHANGE=27,TRANSITION=28,VAPORISING=29;
    static final int TANK_PROGRESS=11,TANK_CONDENSATION=12,TANK_CHANGE=13,TANK_VAPORISING=14;
    static final int PIPE_PROGRESS=4;
    static final int JUNCTION=2,RECEIVED=3,RETURNED=4,AMBIENT=5,CONTACTS=6,FINS=7,OBSTRUCTED=8;

    static long value(double x){return Double.isFinite(x)?Math.round(x*1000):NA;}
    static final long VAPORISATION_TARGET=value(CoolantReservoir.STEAM.minimum());
    static boolean vaporising(long[] v){
        return v[KIND]==CHAMBER && v[MEDIUM]==1 && v[PROGRESS]!=NA &&
                (v.length>VAPORISING?v[VAPORISING]==1:STATUS.get((int)v[STATE]).equals("vaporising"));
    }
    static long displayedWater(long actual,long progress){
        if(actual==NA)return NA;
        // Round once to tenths before computing the displayed delta. Even a sample rounded
        // to 100% is incomplete while the medium is Water.
        long weighted=actual*(10000-progress)+VAPORISATION_TARGET*progress;
        return Math.min(VAPORISATION_TARGET-100,Math.round(weighted/1_000_000.0)*100);
    }
    static long tankTemperature(long[] v,long actual){
        return v.length>TANK_VAPORISING && v[TANK_VAPORISING]==1 && v[7]==0 && v[TANK_PROGRESS]!=NA
                ?displayedWater(actual,v[TANK_PROGRESS]):actual;
    }

    static long boilerTemperature(long[] sample,int index){
        return vaporising(sample)?displayedWater(sample[index],sample[PROGRESS]):sample[index];
    }
    static double observable(ReservoirNetwork.Group group,double actual){
        return group.commissioning && !group.tank.fluid().steam() && Double.isFinite(actual)
                ?displayedWater(value(actual),vaporisation(group.tank))/1000.0:actual;
    }
    static long tenths(long milli){
        if(milli==NA)return NA;
        return milli<0?-Math.round(-milli/100.0):Math.round(milli/100.0);
    }
    static Reading thermometer(ReservoirNetwork.Group group,double actual,long now){
        long temperature=value(observable(group,actual));
        return temperature==NA?Reading.missing():Reading.of(tenths(temperature),now);
    }

    static long efficiency(int generated,double drawn){
        return drawn>0?Math.round(10000*generated*ThermalPlant.HU_PER_FE/drawn):NA;
    }
    static long[] inspect(ServerLevel world,BlockPos pos,UUID viewer){
        if(!LoadedWorld.loaded(world,pos) || !AccessPolicy.allowed(world,pos,viewer))return new long[0];
        var state=world.getBlockState(pos);
        var part=HardwareBlocks.part(state);
        if(part==Part.THERMAL_CONDUCTOR || state.getBlock() instanceof SupplyBlock.CoolingFin){
            var banks=ReservoirNetwork.conductors(world);
            if(banks==null || !ReservoirNetwork.measured(world))return new long[0];
            var anchor=pos;
            int blocked=-1;
            if(state.getBlock() instanceof SupplyBlock.CoolingFin){
                var face=state.getValue(BlockStateProperties.FACING);
                anchor=pos.relative(face.getOpposite());
                var tip=pos.relative(face);
                if(!LoadedWorld.loaded(world,tip))return new long[0];
                blocked=world.getBlockState(tip).isAir()?0:1;
            }
            var bank=banks.cached(anchor);
            if(bank==null || !bank.allowed(world,viewer))return new long[0];
            if(bank.owner==null)return new long[]{BANK,0,NA,NA,NA,NA,0,bank.fins,blocked};
            if(!AccessPolicy.canUse(bank.owner,viewer))return new long[0];
            return new long[]{BANK,1,value(bank.temperature),value(bank.received),value(bank.returned),
                    value(bank.rejected),bank.flowing,bank.fins,blocked};
        }
        if(!(state.getBlock() instanceof ThermalStationBlock block))return new long[0];
        var cell=block.kind==ThermalStationBlock.Kind.CELL?ThermalStations.cell(world,pos):null;
        ThermalStationNode node;
        if(cell!=null)node=cell.controller;
        else if(LoadedWorld.blockEntity(world,pos) instanceof ThermalStationNode target && target.permitted(viewer)){
            if(target.kind()==ThermalStationBlock.Kind.WATER_FEED){
                node=target.controller;
                if(node==null || node.assembly==null || node.assembly.feed()!=target)return new long[]{INVALID,1};
            }else if(target.kind()==ThermalStationBlock.Kind.ARRAY || target.kind()==ThermalStationBlock.Kind.CHAMBER)node=target;
            else return new long[0];
        }else return new long[0];
        if(!node.permitted(viewer))return new long[0];
        var assembly=node.assembly;
        if(assembly==null && node.duplicateOutput)return new long[]{INVALID,STATUS.indexOf("duplicate_output")};
        if(assembly==null || !ThermalStations.current(world,assembly) || !assembly.allowed(world,node.owner)
                || !assembly.allowed(world,viewer) || node.sampleRevision!=assembly.revision())return new long[]{INVALID,1};
        int status=Math.max(0,STATUS.indexOf(node.status));
        if(cell!=null){
            var result=cell.conversion;
            return new long[]{CELL,status,value(cell.hot),value(cell.cold),result.electricity(),
                    efficiency(result.electricity(),result.drawn()),value(result.drawn()),value(result.rejected())};
        }
        if(node.kind()==ThermalStationBlock.Kind.ARRAY)
            return new long[]{ARRAY,status,value(node.fluidTemperature),value(node.coldTemperature),node.generated,
                    efficiency(node.generated,node.extracted),value(node.extracted),value(node.rejected),
                    node.activeCells,assembly.cells().size(),node.delivered,ThermalPlant.OUTPUT_RATE,
                    node.stored,node.outputLimited?1:0,node.storageLimited?1:0,node.hotMedium,node.coldMedium,
                    node.measuredCells,node.commissioning?1:0,node.availableConversion};

        var route=node.route;
        var group=route!=null && route.group.permitted() && route.allowed()?route.group:null;
        var tank=group==null?null:group.tank;
        var fuel=node.remaining>0?node.burning:null;
        var queued=ThermalStationNode.fuel(assembly.fuel().inventory.getItem(0));
        var available=fuel!=null?fuel:queued;
        boolean filled=tank!=null && tank.volume()>0;
        boolean steam=filled && tank.fluid().steam();
        boolean feed=assembly.feed()!=null;
        boolean flowing=filled && route.flow>0 && node.circulation>0;
        boolean canBurn=available!=null && (!steam || available==ThermalPlant.Fuel.SALTS);
        return new long[]{CHAMBER,status,fuel==null?-1:fuel.ordinal(),value(node.remaining/20),
                value(node.chamberTemperature),flowing?value(node.fluidTemperature):NA,flowing?value(node.coldTemperature):NA,
                value(flowing?node.circulation:0),value(node.heat),value(node.fired),!filled?0:steam?2:1,
                filled && (steam || available==ThermalPlant.Fuel.SALTS || group.vaporising())?vaporisation(tank):NA,
                queued==null?-1:queued.ordinal(),node.feedWater,steam?tank.capacity()-tank.volume():NA,
                node.feedProduced,value(node.feedPower),steam?Math.round(10000*node.feedHeat/tank.feedCost()):NA,
                node.regulated?1:0,canBurn?1:0,feed?1:0,
                filled?value(steam?ThermalPlant.SALTS_STEAM_LIMIT:tank.fluid().limit()):NA,tank==null?0:1,
                assembly.fuel().queuedCount(),steam?tank.capacity():0,
                filled?value(tank.temperature()):NA,filled?condensation(tank):NA,
                filled?(long)Math.signum(group.phaseChange):0,filled?transition(group):NA,filled && group.commissioning?1:0};
    }

    // Reserve 100% for a completed conversion. The smallest visible change is one hundredth.
    static long vaporisation(CoolantReservoir tank){
        return tank.fluid().steam()?10000:Math.min(9999,Math.round(tank.progress()*10000));
    }
    private static long condensation(CoolantReservoir tank){
        double progress=tank.condensation();
        return progress>0?Math.clamp(Math.round(progress*10000),1,9999):0;
    }
    private static long transition(ReservoirNetwork.Group group){
        return group.vaporising() || group.tank.condensation()>0?1:0;
    }
    static void reservoirPhase(ReservoirNetwork.Group group,long[] result){
        result[TANK_PROGRESS]=group.vaporising()?vaporisation(group.tank):NA;
        result[TANK_CONDENSATION]=condensation(group.tank);
        result[TANK_CHANGE]=(long)Math.signum(group.phaseChange);
        // A paused circuit can retain phase energy without actively heating Water.
        result[TANK_VAPORISING]=group.commissioning?1:0;
    }
    static void discoverPhase(Set<Input> inputs){
        inputs.add(Input.STEAM_PROGRESS);
        inputs.add(Input.CONDENSATION_PROGRESS);
        inputs.add(Input.PHASE_TRANSITION);
    }
    static Reading phaseReading(ReservoirNetwork.Group group,Input input,long now){
        var tank=group.tank;
        if(tank.volume()==0)return Reading.missing();
        return switch(input){
            case STEAM_PROGRESS -> Reading.storage(input,tank.fluid().steam() || group.vaporising()?vaporisation(tank):0,10000,now);
            case CONDENSATION_PROGRESS -> Reading.storage(input,condensation(tank),10000,now);
            case PHASE_TRANSITION -> Reading.of(transition(group),now);
            default -> Reading.missing();
        };
    }

    // Keep inspection (Jade and block panels) local. Sensor channels with
    // assembly names always sample the controller, even on a Cell.
    private static long[] sensorSample(ServerLevel world,BlockPos pos,UUID viewer){
        if(!LoadedWorld.loaded(world,pos) || !AccessPolicy.allowed(world,pos,viewer))return new long[0];
        var node=ThermalStations.member(world,pos);
        if(node==null)return inspect(world,pos,viewer);
        if(LoadedWorld.blockEntity(world,pos) instanceof ThermalStationNode port && !port.permitted(viewer))return new long[0];
        return inspect(world,node.getBlockPos(),viewer);
    }
    static void discover(ServerLevel world,BlockPos pos,UUID viewer,Set<Input> inputs){
        var sample=sensorSample(world,pos,viewer);
        if(sample.length==0)return;
        switch((int)sample[KIND]){
            case CHAMBER -> {
                inputs.addAll(EnumSet.range(Input.CHAMBER_TEMPERATURE,Input.STEAM_PROGRESS));
                inputs.add(Input.COMBUSTION_HEAT);
                inputs.add(Input.COOLANT_CIRCULATION);
                inputs.add(Input.COOLANT_STEAM);
                inputs.add(Input.COOLANT_TEMPERATURE);
                discoverPhase(inputs);
                if(sample[FEED]!=0)inputs.addAll(EnumSet.range(Input.FEED_WATER,Input.FEED_ACTIVE));
            }
            case ARRAY -> {
                inputs.add(Input.THERMAL_GENERATION);
                inputs.addAll(EnumSet.range(Input.THERMAL_HOT,Input.ARRAY_STORAGE));
                inputs.add(Input.THERMAL_ENABLED);
                if(ThermalStations.cell(world,pos)!=null)
                    inputs.addAll(EnumSet.range(Input.CELL_GENERATION,Input.CELL_REJECTED));
            }
            case BANK -> inputs.addAll(EnumSet.range(Input.BANK_TEMPERATURE,Input.BANK_REJECTION));
        }
    }
    private static long whole(long milli){return milli==NA?NA:Math.round(milli/1000.0);}
    static Reading read(ServerLevel world,BlockPos pos,UUID viewer,Input input){
        boolean local=input.ordinal()>=Input.CELL_GENERATION.ordinal() && input.ordinal()<=Input.CELL_REJECTED.ordinal();
        var v=local?inspect(world,pos,viewer):sensorSample(world,pos,viewer);
        if(v.length==0 || v[KIND]==INVALID || local!=(v[KIND]==CELL))return Reading.missing();
        long n=switch((int)v[KIND]){
            case CHAMBER -> switch(input){
                case CHAMBER_TEMPERATURE -> whole(v[INTERNAL]);
                case CHAMBER_INLET -> tenths(boilerTemperature(v,INLET));
                case CHAMBER_OUTLET -> tenths(boilerTemperature(v,OUTLET));
                case COOLANT_CIRCULATION -> v[CONNECTED]==0?NA:whole(v[FLOW]);
                case COOLANT_STEAM -> v[MEDIUM]==0?NA:v[MEDIUM]-1;
                case COMBUSTION_HEAT -> v[HEAT];
                case COMBUSTION_FIRED -> v[FIRED];
                case FUEL_AVAILABLE -> v[USABLE];
                case FUEL_REMAINING -> whole(v[SECONDS]);
                case COOLANT_TEMPERATURE -> tenths(boilerTemperature(v,TANK_TEMPERATURE));
                case STEAM_PROGRESS -> v[MEDIUM]==1 && v[TRANSITION]==0?0:v[PROGRESS];
                case CONDENSATION_PROGRESS -> v[CONDENSATION];
                case PHASE_TRANSITION -> v[TRANSITION];
                case FEED_WATER -> v[FEED]==0?NA:v[BUFFERED];
                case FEED_ROOM -> v[FEED]==0?NA:v[SPACE];
                case STEAM_PRODUCTION -> v[FEED]==0?NA:v[PRODUCED];
                case FEED_ACTIVE -> v[FEED]==0?NA:v[FEED_POWER]>0?1:0;
                default -> NA;
            };
            case ARRAY,CELL -> switch(input){
                case THERMAL_HOT,CELL_HOT -> tenths(v[HOT]);
                case THERMAL_COLD,CELL_COLD -> tenths(v[COLD]);
                case THERMAL_DELTA,CELL_DELTA -> v[HOT]==NA || v[COLD]==NA?NA:tenths(v[HOT]-v[COLD]);
                case THERMAL_GENERATION,CELL_GENERATION -> v[GENERATION];
                case THERMAL_EFFICIENCY,CELL_EFFICIENCY -> v[EFFICIENCY];
                case THERMAL_EXTRACTED,CELL_EXTRACTED -> v[DRAWN];
                case THERMAL_REJECTED,CELL_REJECTED -> v[REJECTED];
                case THERMAL_DELIVERY -> v[KIND]==ARRAY?v[DELIVERY]:NA;
                case ACTIVE_CELLS -> v[KIND]==ARRAY?v[ACTIVE]:NA;
                case ARRAY_STORAGE -> v[KIND]==ARRAY?v[STORED]:NA;
                default -> NA;
            };
            case BANK -> switch(input){
                case BANK_TEMPERATURE -> whole(v[JUNCTION]);
                case BANK_RECEIVED -> v[RECEIVED];
                case BANK_RETURNED -> v[RETURNED];
                case BANK_REJECTION -> v[AMBIENT];
                default -> NA;
            };
            default -> NA;
        };
        if(v[KIND]==CELL && v[HOT]==NA)return Reading.missing();
        if(input==Input.THERMAL_ENABLED && (v[KIND]==ARRAY || v[KIND]==CHAMBER))
            n=paused(v)?0:1;
        if(n==NA)return Reading.missing();
        if(input==Input.STEAM_PROGRESS || input==Input.CONDENSATION_PROGRESS)
            return Reading.storage(input,n,10000,world.getGameTime());
        return Reading.of(n,world.getGameTime());
    }
    static boolean paused(long[] v){
        String state=STATUS.get((int)v[STATE]);
        return state.equals("disabled") || state.equals("signal");
    }
}
