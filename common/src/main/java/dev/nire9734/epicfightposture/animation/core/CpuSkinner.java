package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** Pure LBS on canonical bind-model geometry. No renderer state or GPU assumptions. */
public final class CpuSkinner {
    private CpuSkinner() {}
    public record Vertex(Vec3 position,Evidence.Observation<Vec3> normal) {}
    public record Result(List<Vertex> vertices,double maxDisplacement,double maxRawWeightError) {
        public Result { vertices=List.copyOf(vertices); }
    }
    public static Result deform(Mesh mesh,Pose pose) {
        if(mesh.rig()!=pose.rig())throw new IllegalArgumentException("mesh/pose rig identity mismatch");
        Map<String,AffineTransform> matrices=new HashMap<>(),inverses=new HashMap<>();
        List<Vertex> output=new ArrayList<>();double max=0,weightError=0;
        for(var v:mesh.vertices()){
            var skin=v.skin();
            if(skin.kind()!=Mesh.Skin.Kind.RIGID&&skin.kind()!=Mesh.Skin.Kind.WEIGHTED)
                throw new IllegalArgumentException("unresolved skin");
            Vec3 p=Vec3.ZERO,n=Vec3.ZERO;double sum=0;
            for(var inf:skin.influences()){
                if(inf.weight()==0)continue;
                var m=matrices.computeIfAbsent(inf.jointId(),id->pose.model().get(id).multiply(mesh.rig().inverseModelBind().get(id)));
                p=p.add(m.transformPoint(v.position()).scale(inf.weight()));
                if(v.normal().value().isPresent()){
                    Vec3 raw=v.normal().value().orElseThrow();
                    var i=inverses.computeIfAbsent(inf.jointId(),id->m.inverse());
                    n=n.add(new Vec3(i.columnX().dot(raw),i.columnY().dot(raw),i.columnZ().dot(raw)).scale(inf.weight()));
                }
                sum+=inf.weight();
            }
            if(Math.abs(sum-1)>1e-6||sum<=0)throw new IllegalArgumentException("unresolved weight sum");
            // Imported normalized float weights may have rounding residual; preserve the
            // source list, divide only the evaluated blend by its total.
            p=p.scale(1/sum);weightError=Math.max(weightError,Math.abs(sum-1));
            var normal=v.normal();
            if(normal.value().isPresent()){
                double length=normal.value().orElseThrow().length();
                if(length==0||n.length()<=1e-12*length)throw new IllegalArgumentException("unresolved skinned normal");
                normal=Evidence.Observation.present(n.normalized().scale(length),normal.evidence());
            }
            max=Math.max(max,p.subtract(v.position()).length());
            output.add(new Vertex(p,normal));
        }
        return new Result(output,max,weightError);
    }
}
