package net.sprocketgames.mainframe.core;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static net.sprocketgames.mainframe.core.BridgeTopology.State.*;

/** Point-to-point frequency admission and physical segment validation. */
public final class WirelessBridgeTest {
    private static BridgeTopology.Segment<String> segment(String key,int hosts,String... ports){
        return new BridgeTopology.Segment<>(key,List.of(ports),hosts,CONNECTED);
    }
    private static void expect(Object expected,Object actual){
        if(!expected.equals(actual))throw new AssertionError("Expected "+expected+" but got "+actual);
    }
    public static void main(String[] args){
        var owner=UUID.randomUUID();
        var channel=new BridgeTopology.Channel<>("overworld",owner,73);
        expect(false,channel.equals(new BridgeTopology.Channel<>("nether",owner,73)));
        expect(false,channel.equals(new BridgeTopology.Channel<>("overworld",UUID.randomUUID(),73)));
        expect(false,channel.equals(new BridgeTopology.Channel<>("overworld",owner,74)));
        var tuned=new BridgeTopology.ChannelMembers<String>();
        tuned.add("a",-1,0,0);
        expect(WAITING,tuned.match("a").state());
        tuned.add("b",1023,0,0);
        expect("b",tuned.match("a").peer());
        tuned.add("b",1024,0,0);
        expect(RANGE,tuned.match("a").state());
        tuned.add("b",1023,0,0);
        tuned.add("c",2047,0,0);
        expect(AMBIGUOUS,tuned.match("a").state());
        expect(AMBIGUOUS,tuned.match("b").state());
        expect(AMBIGUOUS,tuned.match("c").state());
        tuned.add("c",2050,0,0);
        tuned.add("d",3000,0,0);
        expect("b",tuned.match("a").peer());
        expect("c",tuned.match("d").peer());
        tuned.remove("b");
        expect(RANGE,tuned.match("a").state());

        var links=Map.of("a","b","b","a","c","d","d","c");
        var local=segment("local",1,"a");
        var mid=segment("middle",0,"b","c");
        var tail=segment("tail",0,"d");
        var tree=Map.of("a",local,"b",mid,"c",mid,"d",tail);
        expect(CONNECTED,BridgeTopology.verify("a",tree::get,links::get));
        expect(CONNECTED,BridgeTopology.verify("c",tree::get,links::get));
        var doubled=Map.of("a",local,"b",mid,"c",mid,"d",segment("other computer",1,"d"));
        expect(COMPUTERS,BridgeTopology.verify("a",doubled::get,links::get));
        var wiredBack=segment("local",1,"a","d");
        var loop=Map.of("a",wiredBack,"b",mid,"c",mid,"d",wiredBack);
        expect(LOOP,BridgeTopology.verify("a",loop::get,links::get));
        var same=segment("same cable",1,"a","b");
        expect(LOOP,BridgeTopology.verify("a",key->same,links::get));
        var unplugged=new BridgeTopology.Segment<>("far",List.of("b"),0,UNCABLED);
        expect(UNCABLED,BridgeTopology.verify("a",key->key.equals("a")?local:unplugged,links::get));
        System.out.println("PASS Wireless Bridge channel isolation, range, ambiguity, chains, independent computers, loops and uncabled endpoints");
    }
}
