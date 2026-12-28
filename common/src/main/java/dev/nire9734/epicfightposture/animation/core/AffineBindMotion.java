package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** Opt-in source-only affine bind observation. Full affine FK/inverse remains authoritative.
 * The polar rotation is a bounded orientation witness, never a replacement bind matrix.
 * No target, virtual-basis, animated-scale, time or runtime eligibility change. */
final class AffineBindMotion {
    // Dimensionless local stretch/shear budget for native near-similarity matrices.
    // 16 float eps; empirical observed local residual below this on both EF builds.
    // This is a separate explicit approximation contract, not a general TRS tolerance
    // or a claim of single-cast error. Larger, singular or reflected inputs fail closed.
    static final double LOCAL_BUDGET=16.0*Math.ulp(1.0f);
    private static final double NUMERIC=1e-10;
    record Factor(Quaternion rotation,AffineTransform remainder,double scale,double distortion,double reconstruction){}
    private final Rig rig;
    private final boolean measuredMotion;
    // Separate opt-in diagnostic budget: local scale error <= 16 float eps,
    // cumulative WORLD deformation <= 2e-5 (dimensionless Frobenius norm).
    // This never rewrites the input delta or the source FK.
    static final double MOTION_BUDGET=2e-5;
    private final Map<String,Double> budget=new HashMap<>();
    private final Map<String,Factor> factors=new HashMap<>();
    AffineBindMotion(Rig rig){this(rig,false);}
    AffineBindMotion(Rig rig,boolean measuredMotion){
        this.rig=rig;this.measuredMotion=measuredMotion;
        Map<String,Double> upper=new HashMap<>(),lower=new HashMap<>();
        for(String id:rig.parentFirst()){
            var j=rig.byId().get(id);
            if(j.evidence().origin()!=Evidence.Origin.AUTHORED)throw new IllegalArgumentException("affine source bind evidence unavailable: "+id);
            Factor f=factor(j.localBind());
            if(f.distortion()>LOCAL_BUDGET)throw new IllegalArgumentException("affine source local residual exceeds budget: "+id+" "+f.distortion());
            factors.put(id,f);
            String par=j.parentId().orElse(null);
            double u=(par==null?1:upper.get(par))*(1+f.distortion());
            double l=(par==null?1:lower.get(par))*(1-f.distortion());
            upper.put(id,u);lower.put(id,l);
            double bound=Math.sqrt(3)*(u/l-1)+NUMERIC;
            if(bound>2e-5)throw new IllegalArgumentException("cumulative affine source budget: "+id);
            budget.put(id,bound);
            // Independent model bind polar check; source bind matrices themselves remain untouched.
            if(factor(rig.modelBind().get(id)).distortion()>bound)
                throw new IllegalArgumentException("affine model bind residual: "+id);
        }
    }
    static Factor factor(AffineTransform input){
        var m=linear(input);m.inverse();
        double det=m.columnX().cross(m.columnY()).dot(m.columnZ());
        if(!(det>0))throw new IllegalArgumentException("affine reflected or singular basis");
        double scale=(m.columnX().length()+m.columnY().length()+m.columnZ().length())/3;
        var q=times(m,1/scale);
        for(int i=0;i<12;i++){
            var inv=transpose(q.inverse());
            var next=AffineTransform.fromColumns(q.columnX().add(inv.columnX()).scale(.5),
                q.columnY().add(inv.columnY()).scale(.5),q.columnZ().add(inv.columnZ()).scale(.5),Vec3.ZERO);
            double change=distance(q,next);q=next;
            if(change<1e-14)break;
        }
        Quaternion rotation=Trs.fromMatrix(q).rotation();
        var rot=rotation.rotationMatrix();var rem=transpose(rot).multiply(m);
        double s=(rem.m00()+rem.m11()+rem.m22())/3;
        if(!(s>0))throw new IllegalArgumentException("affine nonpositive residual scale");
        double distortion=distance(times(rem,1/s),AffineTransform.IDENTITY);
        double reconstruction=distance(rot.multiply(rem),m)/s;
        if(reconstruction>NUMERIC||distance(rem,transpose(rem))/s>NUMERIC)
            throw new IllegalArgumentException("affine polar reconstruction/ symmetry failed");
        return new Factor(rotation,rem,s,distortion,reconstruction);
    }
    Quaternion delta(Pose pose,String id){
        if(pose.rig()!=rig)throw new IllegalArgumentException("affine source pose identity");
        // B^-1 * L: the native authored delta is bind-post, not pre-bind.
        var local=rig.byId().get(id).localBind().inverse().multiply(pose.local().get(id));
        if(measuredMotion){
            // The native interpolated float matrix may include very small
            // non-orthogonal residuals as well as non-unit scale. Factor it
            // without rewriting it, require a proper nonsingular orientation,
            // and bound the actual local linear error against that orientation.
            var d=factor(local);
            if(distance(linear(local),d.rotation().rotationMatrix())>LOCAL_BUDGET)
                throw new IllegalArgumentException("measured affine local motion exceeds budget: "+id);
        }else{
            var d=Trs.fromMatrix(local);
            if(d.scale().subtract(Vec3.ONE).length()>1e-8)
                throw new IllegalArgumentException("affine source animated scale not certified: "+id);
        }
        // Actual world-space affine motion. No projected matrices used for FK, positions,
        // inverse bind, skinning or source identity. Extract only proper rotation for transport.
        var motion=pose.model().get(id).multiply(rig.inverseModelBind().get(id));
        Factor f=factor(motion);
        double b=budget.get(id);
        // Actual accumulated world motion, not an assumption about authored intent.
        if(measuredMotion?distance(linear(motion),f.rotation().rotationMatrix())>MOTION_BUDGET:f.distortion()>b||Math.abs(f.scale()-1)>b)
            throw new IllegalArgumentException("affine source dynamic residual exceeds propagated budget: "+id);
        return f.rotation();
    }
    private static AffineTransform linear(AffineTransform m){return AffineTransform.fromColumns(m.columnX(),m.columnY(),m.columnZ(),Vec3.ZERO);}
    private static AffineTransform times(AffineTransform m,double k){return AffineTransform.fromColumns(m.columnX().scale(k),m.columnY().scale(k),m.columnZ().scale(k),Vec3.ZERO);}
    private static AffineTransform transpose(AffineTransform m){return new AffineTransform(m.m00(),m.m10(),m.m20(),0,m.m01(),m.m11(),m.m21(),0,m.m02(),m.m12(),m.m22(),0);}
    private static double distance(AffineTransform a,AffineTransform b){
        return Math.hypot(Math.hypot(a.columnX().subtract(b.columnX()).length(),a.columnY().subtract(b.columnY()).length()),a.columnZ().subtract(b.columnZ()).length());
    }
}

