package net.sprocketgames.mainframe.core;

import java.util.ArrayDeque;

/** Complete batch matching with shared capacities and overlapping ingredient alternatives. */
public final class SupplyAllocation {
    private SupplyAllocation() {}

    public static int[][] plan(int[] available,int[] required,boolean[][] accepts){
        int slots=available.length,ingredients=required.length,sink=slots+ingredients+1,n=sink+1;
        int[][] residual=new int[n][n];
        for(int s=0;s<slots;s++)residual[0][1+s]=available[s];
        int total=0;
        for(int i=0;i<ingredients;i++){
            int node=1+slots+i;
            residual[node][sink]=required[i];total+=required[i];
            for(int s=0;s<slots;s++)if(accepts[i][s])residual[1+s][node]=available[s];
        }
        int matched=0;
        while(matched<total){
            int[] parent=new int[n];java.util.Arrays.fill(parent,-1);parent[0]=0;
            var queue=new ArrayDeque<Integer>();queue.add(0);
            while(!queue.isEmpty() && parent[sink]<0){
                int a=queue.remove();
                for(int b=1;b<n;b++)if(parent[b]<0 && residual[a][b]>0){parent[b]=a;queue.add(b);}
            }
            if(parent[sink]<0)return null;
            int amount=total-matched;
            for(int b=sink;b!=0;b=parent[b])amount=Math.min(amount,residual[parent[b]][b]);
            for(int b=sink;b!=0;b=parent[b]){int a=parent[b];residual[a][b]-=amount;residual[b][a]+=amount;}
            matched+=amount;
        }
        int[][] result=new int[ingredients][slots];
        for(int i=0;i<ingredients;i++)for(int s=0;s<slots;s++)result[i][s]=residual[1+slots+i][1+s];
        return result;
    }
}
