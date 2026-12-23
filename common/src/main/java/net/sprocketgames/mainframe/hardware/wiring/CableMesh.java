package net.sprocketgames.mainframe.hardware.wiring;

import java.util.List;
import java.util.ArrayList;
import java.util.BitSet;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Shared octagonal insulation mesh for placed and provisional routes. */
final class CableMesh {
    private static final int SIDES=8;
    private static final Vec3 BASIS=new Vec3(.267261, .534522, .801784);
    private static final Vec3 LIGHT=new Vec3(-.30,.85,-.43);

    static void draft(List<WirePicture.PlugFace> mesh, List<WirePicture.Segment> markers,
            CablePreview.View view, ClientLevel world, Vec3 camera) {
        var plan=view.plan();
        var points=plan.points();
        if(!plan.visible().isEmpty()){
            for(var run:plan.visible())body(mesh,run,null,null,view.kind(),null,camera);
            return;
        }
        var block=plan.blocked();
        if(block==null || plan.blockedSegment()<0 || !world.hasChunkAt(block)){
            body(mesh,points,null,null,view.kind(),null,camera);
            return;
        }
        var marked=new ArrayList<Vec3>();
        var blocked=new BitSet();
        var shape=world.getBlockState(block).getCollisionShape(world,block);
        var boxes=shape.toAabbs().stream().map(b->b.move(block).inflate(view.kind().radius)).toList();
        if(points.isEmpty())return;
        marked.add(points.getFirst());
        for(int i=1;i<points.size();i++){
            var a=points.get(i-1);var b=points.get(i);
            if(i-1>=plan.blockedSegment()){
                // A single saved straight may span an entire room. Colour only the
                // distance through the obstruction, preserving the clear approach.
                var delta=b.subtract(a);
                double first=1,last=0,length=delta.lengthSqr();
                for(AABB box:boxes){
                    var in=box.contains(a)?a:box.clip(a,b).orElse(null);
                    var out=box.contains(b)?b:box.clip(b,a).orElse(null);
                    if(in==null || out==null || length<=1e-14)continue;
                    first=Math.min(first,Math.clamp(in.subtract(a).dot(delta)/length,0,1));
                    last=Math.max(last,Math.clamp(out.subtract(a).dot(delta)/length,0,1));
                }
                if(last>first+1e-7){
                    var in=a.lerp(b,first);var out=a.lerp(b,last);
                    if(first>1e-7)marked.add(in);
                    blocked.set(marked.size()-1);marked.add(out);
                    markers.add(new WirePicture.Segment(in,out,0xffed4b39));
                    if(last>1-1e-7)continue;
                }
            }
            marked.add(b);
        }
        body(mesh,marked,null,null,view.kind(),blocked,camera);
    }

    static void body(List<WirePicture.PlugFace> mesh, List<Vec3> points, Vec3 before, Vec3 after,
            CableKind kind, BitSet blocked, Vec3 camera) {
        if(points.size()<2)return;
        int base=switch(kind) {
            case NETWORK_PATCH, NETWORK -> 0xffcb834b;
            case DISPLAY_PATCH, DISPLAY -> 0xff49a89d;
            case FIBRE -> 0xffab9dbb;
            case LEGACY_FIBRE_DISPLAY -> 0xff72c9c4;
            case POWER, POWER_PATCH -> 0xffb9534e;
        };
        // Split sections need the same reference frame at their shared ring.
        boolean transportFrame=kind.patch() && before==null && after==null;
        Vec3[] previous=null;
        Vec3 previousAxis=null, previousRight=null;
        for(int i=0;i<points.size();i++) {
            Vec3 p=points.get(i);
            // Drafts can extend far behind the player. Skip geometry outside the view
            // while preserving a segment that crosses the view with both ends outside.
            if(camera!=null && (i==0 || !near(camera,points.get(i-1),p))
                    && (i+1==points.size() || !near(camera,p,points.get(i+1)))) {
                previous=null;
                previousAxis=null;
                previousRight=null;
                continue;
            }
            Vec3 incoming=i==0?before:points.get(i-1), outgoing=i+1==points.size()?after:points.get(i+1);
            Vec3 axis=incoming==null?outgoing.subtract(p).normalize():p.subtract(incoming).normalize();
            if(outgoing!=null){
                var forward=outgoing.subtract(p).normalize();
                var average=axis.add(forward);
                axis=average.lengthSqr()>1e-10?average.normalize():forward;
            }
            if(axis.lengthSqr()<1e-10)continue;
            Vec3 right=axis.cross(BASIS);
            if(right.lengthSqr()<1e-7)right=axis.cross(new Vec3(1,0,0));
            right=right.normalize();
            boolean transported=false;
            if(transportFrame && previousAxis!=null){
                double rotation=1+previousAxis.dot(axis);
                if(rotation>1e-5){
                    // Carry the jacket around the bend without resetting its roll
                    // when the tangent passes the reference vector.
                    right=previousRight.subtract(previousAxis.add(axis).scale(previousRight.dot(axis)/rotation)).normalize();
                    transported=true;
                }
            }
            var up=axis.cross(right);
            var ring=new Vec3[SIDES];
            for(int j=0;j<SIDES;j++) {
                double phase=2*Math.PI*j/SIDES;
                ring[j]=p.add(right.scale(kind.radius*Math.cos(phase))).add(up.scale(kind.radius*Math.sin(phase)));
            }
            if(previous!=null){
                int color=blocked!=null && blocked.get(i-1)?0xffed4b39:base;
                // Match the nearest corners of successive rings, including vertical turns.
                Vec3 from=points.get(i-1);
                Vec3 first=previous[0].subtract(from);
                int shift=0;double best=-Double.MAX_VALUE;
                for(int j=0;!transported && j<SIDES;j++){
                    double alignment=first.dot(ring[j].subtract(p));
                    if(alignment>best){best=alignment;shift=j;}
                }
                for(int j=0;j<SIDES;j++) {
                    int next=(j+1)%SIDES, a=(shift+j)%SIDES, b=(a+1)%SIDES;
                    var normal=ring[a].subtract(p).add(ring[b].subtract(p)).normalize();
                    int lit=WirePicture.shade(color,.83+.20*normal.dot(LIGHT));
                    mesh.add(new WirePicture.PlugFace(previous[j],previous[next],ring[b],ring[a],lit));
                }
            }
            previous=ring;
            previousAxis=axis;
            previousRight=right;
        }
    }

    private static boolean near(Vec3 eye,Vec3 from,Vec3 to) {
        var delta=to.subtract(from);
        double t=Math.clamp(eye.subtract(from).dot(delta)/Math.max(1e-10,delta.lengthSqr()),0,1);
        return eye.distanceToSqr(from.add(delta.scale(t)))<=48*48;
    }
}
