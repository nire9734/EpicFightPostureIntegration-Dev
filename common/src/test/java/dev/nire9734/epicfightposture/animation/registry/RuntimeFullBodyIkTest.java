package dev.nire9734.epicfightposture.animation.registry;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RuntimeFullBodyIkTest {
    private static RuntimeFullBodyIk.Goal support(){return new RuntimeFullBodyIk.Goal(0,1.5,false);}
    private static RuntimeFullBodyIk.Goal floor(){return new RuntimeFullBodyIk.Goal(-.025,4,true);}
    @Test void rootAndTwoChainsResolveOpposedSupportErrorsTogether(){
        var goals=List.of(support(),support(),floor(),floor());
        java.util.function.Function<double[],double[]> evaluate=x->{
            double a=.6+x[0]+x[1],b=-.4+x[0]+x[4];
            return new double[]{a,b,a,b};
        };
        var fit=RuntimeFullBodyIk.solve(2,goals,evaluate).orElseThrow();
        var x=fit.parameters();var y=evaluate.apply(x);
        assertTrue(Math.abs(y[0])<.08,Arrays.toString(y));
        assertTrue(Math.abs(y[1])<.08,Arrays.toString(y));
        assertTrue(x[1]<0&&x[4]>0,Arrays.toString(x));
        assertTrue(fit.after()<fit.before()*.1);
        assertTrue(fit.evaluations()<=1+RuntimeFullBodyIk.ITERATIONS*(1+3*2+3));
    }
    @Test void floorConstraintsRejectRootOnlyPenetration(){
        var goals=List.of(support(),floor());
        var fit=RuntimeFullBodyIk.solve(0,goals,x->new double[]{1+x[0],.01+x[0]});
        if(fit.isPresent())assertTrue(.01+fit.get().parameters()[0]>=-.028-1e-8);
        assertFalse(RuntimeFullBodyIk.safe(goals,new double[]{1,.01},new double[]{0,-.99}));
    }
    @Test void projectedParametersNeverExceedIndividualJointRotationVectorBounds(){
        double[] x={-3,2,2,2,-3,4,0};
        RuntimeFullBodyIk.project(x);
        assertEquals(-1,x[0]);
        assertEquals(1,Math.hypot(Math.hypot(x[1],x[2]),x[3]),1e-7);
        assertEquals(1,Math.hypot(Math.hypot(x[4],x[5]),x[6]),1e-7);
        assertTrue(RuntimeFullBodyIk.solve(25,List.of(support()),p->new double[]{1}).isEmpty());
        assertTrue(RuntimeFullBodyIk.solve(1,List.of(support()),p->new double[]{Double.NaN}).isEmpty());
    }
    private static SkeletonProfile.Bone bone(int i,String name,String parent){
        return new SkeletonProfile.Bone(i,name,parent,List.of(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,0f,1f,0f,1f));
    }
    @Test void correspondenceUsesExactRegionOrUnbranchedNeighbourNeverOppositeLimb(){
        var rig=SkeletonProfile.of(List.of(bone(0,"root",null),bone(1,"torso","root"),bone(2,"chest","torso"),
                bone(3,"left","chest"),bone(4,"right","chest")));
        var f=SkeletonFeatures.of(rig);
        assertEquals(Optional.of("torso"),RuntimeFullBodyIk.mapRegion(f,f,"torso",Set.of("torso","chest")));
        assertEquals(Optional.of("chest"),RuntimeFullBodyIk.mapRegion(f,f,"torso",Set.of("chest")));
        assertTrue(RuntimeFullBodyIk.mapRegion(f,f,"left",Set.of("right")).isEmpty());
        assertTrue(RuntimeFullBodyIk.mapRegion(f,f,"chest",Set.of("left","right")).isEmpty());
    }
}
