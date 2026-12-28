package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.util.*;

/** Read-only numerical evidence, not a tolerance change or a correction. */
final class BindResidualProbe {
    static void run(String label,Rig source,Rig target){
        inspect(label,"source",source);
        inspect(label,"target",target);
    }
    private static void inspect(String label,String side,Rig rig){
        String first="NONE";
        for(var j:rig.joints()){
            for(String space:List.of("local","model")){
                var m=space.equals("local")?j.localBind():rig.modelBind().get(j.id());
                var x=m.columnX();var y=m.columnY();var z=m.columnZ();
                double sx=x.length(),sy=y.length(),sz=z.length();
                var a=x.normalized();var b=y.normalized();var c=z.normalized();
                double ab=a.dot(b),ac=a.dot(c),bc=b.dot(c),det=x.cross(y).dot(z);
                double orth=Math.max(Math.abs(ab),Math.max(Math.abs(ac),Math.abs(bc)));
                // If a float matrix were obtained solely by rounding an exactly
                // orthogonal double basis, each component lies in its float rounding
                // interval. Bound the possible unnormalized dot error conservatively
                // by one full ULP per coefficient (larger than half-ULP).
                if(side.equals("source")&&space.equals("local")){
                    double dxy=Math.abs(x.dot(y)),dxz=Math.abs(x.dot(z)),dyz=Math.abs(y.dot(z));
                    double bxy=dotBound(x,y),bxz=dotBound(x,z),byz=dotBound(y,z);
                    System.out.println("[EFPI-INTEGRATION] BIND_ROUNDING "+label+" "+j.id()+" dots="+dxy+","+dxz+","+dyz+
                        " oneUlpBounds="+bxy+","+bxz+","+byz+" singleCastConsistent="+(dxy<=bxy&&dxz<=bxz&&dyz<=byz));
                }
                String verdict="SUCCESS";
                try{Trs.fromMatrix(m);}catch(IllegalArgumentException e){verdict=e.getMessage();if(first.equals("NONE"))first=j.id()+"/"+space;}
                // A diagnostic proper orthogonal basis; retain original lengths only
                // to measure residual. Do not feed the reconstruction into a pose.
                var v=b.subtract(a.scale(ab)).normalized();
                var w=a.cross(v).normalized();
                double sign=w.dot(c)<0?-1:1;
                double residual=Math.max(x.subtract(a.scale(sx)).length(),
                    Math.max(y.subtract(v.scale(sy)).length(),z.subtract(w.scale(sign*sz)).length()));
                System.out.println("[EFPI-INTEGRATION] BIND_RESIDUAL "+label+" "+side+" "+j.id()+" name="+j.name()+" "+space+
                    " matrix="+m+" lengths="+sx+","+sy+","+sz+" dots="+ab+","+ac+","+bc+" determinant="+det+
                    " orth="+orth+" reconstructedColumnError="+residual+" scaleSpread="+(Math.max(sx,Math.max(sy,sz))-Math.min(sx,Math.min(sy,sz)))+" strict="+verdict);
            }
        }
        System.out.println("[EFPI-INTEGRATION] BIND_FIRST "+label+" "+side+" "+first);
    }
    private static double dotBound(Vec3 a,Vec3 b){
        double[] x={a.x(),a.y(),a.z()},y={b.x(),b.y(),b.z()};double bound=0;
        for(int i=0;i<3;i++){
            double u=Math.ulp((float)x[i]),v=Math.ulp((float)y[i]);
            bound+=Math.abs(x[i])*v+Math.abs(y[i])*u+u*v;
        }
        return bound+1e-15; // double evaluation slack
    }
    static void channels(String label,PoseClip clip,RigMatch match){
        Set<String> mapped=new HashSet<>();match.mapping().forEach(p->mapped.add(p.sourceId()));
        for(var entry:clip.tracks().entrySet()){
            String id=entry.getKey();double max=0;
            for(var k:entry.getValue().keys()){
                for(var t:List.of(k.left(),k.right())){
                    var m=t.matrix();var baseline=clip.convention()==PoseClip.Convention.BIND_POST_DELTA?AffineTransform.IDENTITY:clip.rig().byId().get(id).localBind();
                    max=Math.max(max,Math.max(m.translation().subtract(baseline.translation()).length(),
                       Math.max(m.columnX().subtract(baseline.columnX()).length(),Math.max(m.columnY().subtract(baseline.columnY()).length(),m.columnZ().subtract(baseline.columnZ()).length()))));
                }
            }
            System.out.println("[EFPI-INTEGRATION] TRACK_ACTION "+label+" "+id+" name="+clip.rig().byId().get(id).name()+" mapped="+mapped.contains(id)+" maxFromBind="+max+" required=UNKNOWN");
        }
    }
}
