package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** Rectangular maximum-weight assignment, with one dummy per row. Alternative optima
 * are checked by forcing each real edge and the unmatched choice, not by ID tie-break. */
final class BranchAssignment {
    static final double TIE=1e-9;
    static final int MAX_WIDTH=32;
    static final class Budget {
        private long remaining=40_000_000L;
        void spend(long work){if(work>remaining)throw new Exhausted();remaining-=work;}
    }
    static final class Exhausted extends RuntimeException {}
    record Choices(List<Integer> targets,boolean unmatched) {
        Choices {targets=List.copyOf(targets);}
    }
    record Result(List<Choices> rows,List<Boolean> targetUnmatched) {
        Result { rows=List.copyOf(rows);targetUnmatched=List.copyOf(targetUnmatched); }
    }
    static Result solve(double[][] weights,int targets,Budget budget) {
        int rows=weights.length;
        if(rows>MAX_WIDTH||targets>MAX_WIDTH)throw new Exhausted();
        if(rows==0)return new Result(List.of(),Collections.nCopies(targets,true));
        double best=optimum(weights,targets,-1,-2,budget);
        List<Choices> result=new ArrayList<>();
        for(int i=0;i<rows;i++) {
            List<Integer> candidates=new ArrayList<>();
            for(int j=0;j<targets;j++) if(weights[i][j]>0&&
                    best-optimum(weights,targets,i,j,budget)<=TIE)candidates.add(j);
            boolean unmatched=best-optimum(weights,targets,i,-1,budget)<=TIE;
            result.add(new Choices(candidates,unmatched));
        }
        List<Boolean> unused=new ArrayList<>();
        for(int j=0;j<targets;j++)unused.add(best-optimum(weights,targets,-1,j,budget)<=TIE);
        return new Result(result,unused);
    }
    // Forcing removes the row and, for a real match, its column, then solves remaining rows.
    private static double optimum(double[][] w,int columns,int forcedRow,int forcedColumn,Budget budget) {
        int n=w.length-(forcedRow>=0?1:0), real=columns-(forcedColumn>=0?1:0), m=real+n;
        double offset=forcedColumn>=0&&forcedRow>=0?w[forcedRow][forcedColumn]:0;
        if(n==0)return offset;
        budget.spend((long)n*n*m);
        int[] ri=new int[n],ci=new int[real];
        for(int i=0,k=0;i<w.length;i++)if(i!=forcedRow)ri[k++]=i;
        for(int j=0,k=0;j<columns;j++)if(j!=forcedColumn)ci[k++]=j;
        // Hungarian minimization of negative weights. Dummies guarantee feasibility.
        double[] u=new double[n+1],v=new double[m+1];
        int[] p=new int[m+1],way=new int[m+1];
        for(int i=1;i<=n;i++) {
            p[0]=i; double[] min=new double[m+1];Arrays.fill(min,Double.POSITIVE_INFINITY);
            boolean[] used=new boolean[m+1];int j0=0;
            do {
                used[j0]=true;int i0=p[j0],j1=0;double delta=Double.POSITIVE_INFINITY;
                for(int j=1;j<=m;j++)if(!used[j]){
                    double weight=j<=real?w[ri[i0-1]][ci[j-1]]:0;
                    // Negative/non-positive real edges are not usable; dummy has zero cost.
                    double cost=j<=real&&weight<=0?1e6:-weight;
                    double cur=cost-u[i0]-v[j];
                    if(cur<min[j]){min[j]=cur;way[j]=j0;}
                    if(min[j]<delta){delta=min[j];j1=j;}
                }
                for(int j=0;j<=m;j++)if(used[j]){u[p[j]]+=delta;v[j]-=delta;}else min[j]-=delta;
                j0=j1;
            }while(p[j0]!=0);
            do{int j1=way[j0];p[j0]=p[j1];j0=j1;}while(j0!=0);
        }
        double sum=offset;
        for(int j=1;j<=real;j++)if(p[j]>0)sum+=w[ri[p[j]-1]][ci[j-1]];
        return sum;
    }
    private BranchAssignment(){}
}
