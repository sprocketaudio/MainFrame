package net.sprocketgames.mainframe.core;

import java.util.Arrays;
import java.util.Comparator;
import java.util.function.BiPredicate;

/** Unit-resistance pressure solve, built once for a connected set of pipe segments. */
public final class PipeFlow {
    public final int[] order;
    public final double[] fraction;
    final double[][] shares;
    public PipeFlow(int[][] neighborsByNode,int start,int end,int[] component) {
        this(neighborsByNode,start,end,component,(from,to)->true);
    }
    PipeFlow(int[][] neighborsByNode,int start,int end,int[] component,BiPredicate<Integer,Integer> allows) {
        int size=neighborsByNode.length;
        double[] heads=new double[size];
        fraction=new double[size];shares=new double[size][];
        // Ground the return. Solve the graph Laplacian for a unit injection at the supply.
        double[] residual=new double[size],direction=new double[size],product=new double[size];
        residual[start]=direction[start]=1;
        double norm=1;
        int degreeSum=0;
        for(int node:component)degreeSum+=neighborsByNode[node].length;
        boolean tree=degreeSum==2*(component.length-1);
        int limit=tree?0:Math.min(component.length,Math.max(8,1000000/Math.max(1,degreeSum)));
        for(int step=0;start!=end && step<limit && norm>1e-18;step++){
            double dot=0;
            for(int i:component)if(i!=end){
                double value=neighborsByNode[i].length*direction[i];
                for(int j:neighborsByNode[i])value-=direction[j];
                product[i]=value;dot+=direction[i]*value;
            }
            if(dot<=1e-20)break;
            double rate=norm/dot,updated=0;
            for(int i:component)if(i!=end){
                heads[i]+=rate*direction[i];residual[i]-=rate*product[i];
                updated+=residual[i]*residual[i];
            }
            for(int i:component)if(i!=end)direction[i]=residual[i]+updated/norm*direction[i];
            norm=updated;
        }
        if(tree || norm>1e-10){
            // On a tree the unique driven route carries the full flow. On oversized meshes
            // use hop-distance gradients if the pressure solve exhausted its work budget.
            int[] toReturn=distances(neighborsByNode,end);
            int[] fromSupply=tree?null:distances(neighborsByNode,start);
            for(int node:component)heads[node]=tree?toReturn[node]:
                    (double)toReturn[node]/Math.max(1,toReturn[node]+fromSupply[node]);
        }
        int[] sorted=order(component,heads);
        if(!project(neighborsByNode,start,end,heads,sorted,allows)){
            // A check valve can block the pressure path while a longer directed route remains open.
            int[] distance=distances(neighborsByNode,end,allows);
            for(int i:component)heads[i]=distance[i]<0?Double.POSITIVE_INFINITY:distance[i];
            sorted=order(component,heads);
            project(neighborsByNode,start,end,heads,sorted,allows);
        }
        order=sorted;
        fraction[start]=1;
        for(int i:order)for(int n=0;n<shares[i].length;n++)fraction[neighborsByNode[i][n]]+=fraction[i]*shares[i][n];
    }
    private static int[] order(int[] component,double[] heads){
        return Arrays.stream(component).boxed().sorted(Comparator.comparingDouble((Integer i)->heads[i]).reversed())
                .mapToInt(Integer::intValue).toArray();
    }
    private boolean project(int[][] neighborsByNode,int start,int end,double[] heads,int[] order,
                            BiPredicate<Integer,Integer> allows){
        // Project only downhill links that actually reach the return, discarding solver noise at dead ends.
        boolean[] reaches=new boolean[neighborsByNode.length];
        reaches[end]=true;
        for(int k=order.length-1;k>=0;k--){
            int i=order[k];
            int[] neighbors=neighborsByNode[i];
            shares[i]=new double[neighbors.length];
            double sum=0;
            if(i==end)continue;
            for(int n=0;n<neighbors.length;n++){
                int j=neighbors[n];
                double drop=heads[i]-heads[j];
                if(reaches[j] && drop>1e-7 && Double.isFinite(drop) && allows.test(i,j)){shares[i][n]=drop;sum+=drop;}
            }
            if(sum>0){
                reaches[i]=true;
                for(int n=0;n<neighbors.length;n++)shares[i][n]/=sum;
            }
        }
        return reaches[start];
    }
    private static int[] distances(int[][] neighbors,int start){
        return distances(neighbors,start,(from,to)->true);
    }
    private static int[] distances(int[][] neighbors,int start,BiPredicate<Integer,Integer> allows){
        int[] result=new int[neighbors.length],queue=new int[neighbors.length];
        Arrays.fill(result,-1);
        int head=0,tail=0;queue[tail++]=start;result[start]=0;
        while(head<tail){
            int from=queue[head++];
            for(int to:neighbors[from])if(result[to]<0 && allows.test(to,from)){
                result[to]=result[from]+1;queue[tail++]=to;
            }
        }
        return result;
    }
}
