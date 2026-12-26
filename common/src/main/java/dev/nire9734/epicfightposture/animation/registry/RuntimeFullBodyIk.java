package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import java.util.function.Function;

/** Bounded multi-chain, normal-direction IK. Parameters are a normalized
 * vertical root translation followed by 3D rotation vectors for each joint.
 * Evaluator supplies actual posed surface heights; no skeleton-specific lengths
 * or entity motion are assumed. Tangential locks and absolute joint limits
 * require separate evidence. */
final class RuntimeFullBodyIk {
    static final int MAX_JOINTS=24,MAX_GOALS=32,ITERATIONS=2;
    static final int MAX_PARAMETERS=1+3*MAX_JOINTS;
    record Goal(double height,double weight,boolean floorOnly) {
        Goal {
            if(!Double.isFinite(height)||!Double.isFinite(weight)||weight<=0||weight>8)
                throw new IllegalArgumentException("invalid IK goal");
        }
        double residual(double y){return floorOnly?Math.max(0,height-y):height-y;}
    }
    record Fit(double[] parameters,double before,double after,int evaluations) {}
    private RuntimeFullBodyIk(){}

    static Optional<Fit> solve(int joints,List<Goal> goals,Function<double[],double[]> evaluate){
        if(joints<0||joints>MAX_JOINTS||goals.isEmpty()||goals.size()>MAX_GOALS)return Optional.empty();
        int n=1+3*joints,m=goals.size(),evaluations=1;
        double[] x=new double[n],y=evaluate.apply(x.clone());
        if(!valid(y,m))return Optional.empty();
        double before=loss(goals,y),best=before;
        if(before<1e-6)return Optional.empty();
        // Damped least-squares in constraint space (at most 32x32), not a
        // sequential bone correction. All active supports compete in one solve.
        for(int iteration=0;iteration<ITERATIONS;iteration++){
            double[][] j=new double[m][n];double[] residual=new double[m];
            for(int k=0;k<m;k++)residual[k]=Math.sqrt(goals.get(k).weight())*goals.get(k).residual(y[k]);
            for(int d=0;d<n;d++){
                double[] perturbed=x.clone();double delta=x[d]>.95?-.02:.02;perturbed[d]+=delta;
                // Jacobian probes can be just outside the accepted sphere;
                // accepted candidate vectors are always projected.
                double[] sample=evaluate.apply(perturbed);evaluations++;
                if(!valid(sample,m))return Optional.empty();
                for(int k=0;k<m;k++){
                    var g=goals.get(k);
                    if(!g.floorOnly()||y[k]<g.height()+.08)
                        j[k][d]=Math.sqrt(g.weight())*(sample[k]-y[k])/delta;
                }
            }
            double[][] a=new double[m][m];
            for(int k=0;k<m;k++)for(int l=0;l<m;l++){
                for(int d=0;d<n;d++)a[k][l]+=j[k][d]*j[l][d];
                if(k==l)a[k][l]+=.025;
            }
            double[] z=linear(a,residual);
            if(z==null)break;
            double[] step=new double[n];
            for(int d=0;d<n;d++)for(int k=0;k<m;k++)step[d]+=j[k][d]*z[k];
            boolean accepted=false;
            for(double scale:new double[]{1,.5,.25}){
                double[] trial=x.clone();
                for(int d=0;d<n;d++)trial[d]+=step[d]*scale;
                project(trial);
                double[] sample=evaluate.apply(trial);evaluations++;
                if(!valid(sample,m))return Optional.empty();
                double score=loss(goals,sample);
                // A trial may not worsen another active constraint substantially.
                if(score+1e-7<best&&safe(goals,y,sample)){
                    x=trial;y=sample;best=score;accepted=true;break;
                }
            }
            if(!accepted||best<1e-5)break;
        }
        return best<before*.98?Optional.of(new Fit(x,before,best,evaluations)):Optional.empty();
    }
    static double loss(List<Goal> goals,double[] y){
        double score=0;
        for(int i=0;i<goals.size();i++){var g=goals.get(i);double r=g.residual(y[i]);score+=g.weight()*r*r;}
        return score;
    }
    static boolean safe(List<Goal> goals,double[] a,double[] b){
        for(int i=0;i<goals.size();i++){
            var g=goals.get(i);
            if(g.floorOnly()&&b[i]<Math.min(a[i],-.025)-.003)return false;
        }
        return true;
    }
    private static boolean valid(double[] y,int n){
        if(y==null||y.length!=n)return false;
        for(double v:y)if(!Double.isFinite(v)||Math.abs(v)>64)return false;
        return true;
    }
    static void project(double[] x){
        x[0]=Math.max(-1,Math.min(1,x[0]));
        for(int i=1;i<x.length;i+=3){
            double norm=Math.hypot(Math.hypot(x[i],x[i+1]),x[i+2]);
            if(norm>1)for(int j=i;j<i+3;j++)x[j]/=norm;
        }
    }
    private static double[] linear(double[][] a,double[] v){
        int n=v.length;double[] b=v.clone();
        for(int i=0;i<n;i++){
            int pivot=i;
            for(int k=i+1;k<n;k++)if(Math.abs(a[k][i])>Math.abs(a[pivot][i]))pivot=k;
            if(!Double.isFinite(a[pivot][i])||Math.abs(a[pivot][i])<1e-10)return null;
            var row=a[i];a[i]=a[pivot];a[pivot]=row;double bv=b[i];b[i]=b[pivot];b[pivot]=bv;
            for(int k=i+1;k<n;k++){
                double factor=a[k][i]/a[i][i];
                for(int j=i;j<n;j++)a[k][j]-=factor*a[i][j];
                b[k]-=factor*b[i];
            }
        }
        double[] x=new double[n];
        for(int i=n-1;i>=0;i--){
            double value=b[i];for(int j=i+1;j<n;j++)value-=a[i][j]*x[j];
            x[i]=value/a[i][i];if(!Double.isFinite(x[i]))return null;
        }
        return x;
    }
    /** Region key is dominant skin influence. Only cross an unbranched
     * correspondence when the exact target region is absent; never guess a side. */
    static Optional<String> mapRegion(SkeletonFeatures source,SkeletonFeatures target,String name,Set<String> regions){
        var a=source.node(name);var b=target.node(name);
        if(a==null||b==null||!Objects.equals(a.parent(),b.parent()))return Optional.empty();
        if(regions.contains(name))return Optional.of(name);
        String current=name;
        for(int i=0;i<2;i++){
            var s=source.node(current);var t=target.node(current);
            if(s.children().size()!=1||!s.children().equals(t.children()))break;
            current=s.children().get(0);
            if(regions.contains(current))return Optional.of(current);
        }
        current=name;
        for(int i=0;i<2;i++){
            var s=source.node(current);var t=target.node(current);
            if(s.parent()==null||!Objects.equals(s.parent(),t.parent()))break;
            var ps=source.node(s.parent());var pt=target.node(s.parent());
            if(ps==null||pt==null||ps.children().size()!=1||!ps.children().equals(pt.children()))break;
            current=s.parent();
            if(regions.contains(current))return Optional.of(current);
        }
        return Optional.empty();
    }
}
