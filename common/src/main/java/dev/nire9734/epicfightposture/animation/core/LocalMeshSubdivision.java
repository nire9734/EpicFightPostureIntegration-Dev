package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** Bounded conforming axial refinement of an independently witnessed terminal
 * solid. Each original face retains its own UV/normal/color seam. No runtime
 * publication, and no modification of the supplied mesh. */
public final class LocalMeshSubdivision {
    private LocalMeshSubdivision(){}
    private static final Evidence E=new Evidence(Evidence.Origin.INFERRED,"efpi:local-refinement","interpolated original face attributes");
    public record Result(Mesh mesh,List<Integer> regionFaces,Set<Integer> regionVertices,int uniquePositions,int addedVertices,double areaError){
        public Result {regionFaces=List.copyOf(regionFaces);regionVertices=Set.copyOf(regionVertices);}
    }
    private static double coordinate(Vec3 p,int axis){return axis==0?p.x():axis==1?p.y():p.z();}
    private static <T> Evidence.Observation<T> mix(Evidence.Observation<T> a,Evidence.Observation<T> b,java.util.function.BinaryOperator<T> f){
        if(a.state()!=b.state())throw new IllegalArgumentException("attribute discontinuity on edge");
        if(a.value().isEmpty())return a.state()==Evidence.Observation.State.ABSENT?Evidence.Observation.absent(E):Evidence.Observation.unknown(E);
        return Evidence.Observation.present(f.apply(a.value().orElseThrow(),b.value().orElseThrow()),E);
    }
    private static double lerp(double a,double b,double f){return a+(b-a)*f;}
    private static Mesh.Vertex interpolate(Mesh.Vertex a,Mesh.Vertex b,double f){
        if(f==0)return a;if(f==1)return b;
        if(!a.skin().equals(b.skin()))throw new IllegalArgumentException("nonuniform original edge skin");
        return new Mesh.Vertex(a.position().add(b.position().subtract(a.position()).scale(f)),
            mix(a.normal(),b.normal(),(x,y)->x.add(y.subtract(x).scale(f))),
            mix(a.uvSets(),b.uvSets(),(x,y)->{if(x.size()!=y.size())throw new IllegalArgumentException("UV arity");var out=new ArrayList<Mesh.Uv>();for(int i=0;i<x.size();i++)out.add(new Mesh.Uv(lerp(x.get(i).u(),y.get(i).u(),f),lerp(x.get(i).v(),y.get(i).v(),f)));return List.copyOf(out);}),
            mix(a.color(),b.color(),(x,y)->new Mesh.Color(lerp(x.r(),y.r(),f),lerp(x.g(),y.g(),f),lerp(x.b(),y.b(),f),lerp(x.a(),y.a(),f))),a.skin(),E);
    }
    private static double area(Mesh m,Mesh.Face f){
        var a=m.vertices().get(f.indices().get(0)).position();double sum=0;
        for(int i=1;i+1<f.indices().size();i++)sum+=m.vertices().get(f.indices().get(i)).position().subtract(a).cross(m.vertices().get(f.indices().get(i+1)).position().subtract(a)).length()/2;
        return sum;
    }
    public static Result split(ModelSnapshot snapshot,String owner,int bands){
        if(bands<1||bands>8)throw new IllegalArgumentException("subdivision budget");
        var cuts=new ArrayList<Double>();for(int j=1;j<bands;j++)cuts.add(j/(double)bands);
        return split(snapshot,owner,cuts);
    }
    public static Result split(ModelSnapshot snapshot,String owner,List<Double> inputCuts){
        var cuts=List.copyOf(inputCuts);int bands=cuts.size()+1;
        if(bands>8)throw new IllegalArgumentException("subdivision budget");
        double last=0;for(double cut:cuts){if(!Double.isFinite(cut)||cut<=last||cut>=1)throw new IllegalArgumentException("invalid split fractions");last=cut;}
        var obs=TerminalGeometry.inspect(snapshot,owner);
        if(!obs.independent()||obs.candidate().isEmpty())throw new IllegalArgumentException("no independent terminal solid");
        var term=obs.candidate().orElseThrow();var mesh=snapshot.mesh().value().orElseThrow();
        var selected=new HashSet<>(term.faces());var dir=term.end().subtract(term.start());int axis=0;
        for(int k=1;k<3;k++)if(Math.abs(coordinate(dir,k))>Math.abs(coordinate(dir,axis)))axis=k;
        var vs=new ArrayList<>(mesh.vertices());var fs=new ArrayList<Mesh.Face>();var region=new ArrayList<Integer>();var ids=new TreeSet<Integer>();
        double before=0,after=0;
        for(int i=0;i<mesh.faces().size();i++){
            var face=mesh.faces().get(i);if(!selected.contains(i)){fs.add(face);continue;}
            before+=area(mesh,face);var q=face.indices();if(q.size()!=4)throw new IllegalArgumentException("not quad");
            int start=-1;
            for(int j=0;j<4;j++)if(coordinate(vs.get(q.get(j)).position(),axis)==coordinate(vs.get(q.get((j+1)%4)).position(),axis)&&
                coordinate(vs.get(q.get(j)).position(),axis)!=coordinate(vs.get(q.get((j+2)%4)).position(),axis)){start=j;break;}
            if(start<0||bands==1){region.add(fs.size());fs.add(face);ids.addAll(q);continue;}
            int a=q.get(start),b=q.get((start+1)%4),c=q.get((start+2)%4),d=q.get((start+3)%4);
            // Canonical ascending interpolation gives bit-identical positions
            // along shared geometric edges, even at oppositely wound seams.
            int[] left=new int[bands+1],right=new int[bands+1];left[0]=a;right[0]=b;left[bands]=d;right[bands]=c;
            for(int j=1;j<bands;j++){
                boolean asc=coordinate(vs.get(a).position(),axis)<coordinate(vs.get(d).position(),axis);
                double f=cuts.get((asc?j:bands-j)-1);
                left[j]=vs.size();vs.add(interpolate(vs.get(asc?a:d),vs.get(asc?d:a),f));
                right[j]=vs.size();vs.add(interpolate(vs.get(asc?b:c),vs.get(asc?c:b),f));
            }
            for(int j=0;j<bands;j++){
                var ix=List.of(left[j],right[j],right[j+1],left[j+1]);region.add(fs.size());ids.addAll(ix);
                fs.add(new Mesh.Face(ix,face.ownerJoint(),face.material(),face.textureLayer(),E));
            }
        }
        for(int i=0;i<fs.size();i++)if(!region.contains(i)&&fs.get(i).indices().stream().anyMatch(ids::contains))
            throw new IllegalArgumentException("shared vertex index outside terminal");
        var out=new Mesh(mesh.rig(),vs,fs,E);
        for(int i:region)after+=area(out,fs.get(i));
        if(Math.abs(before-after)>1e-8*Math.max(1,before))throw new IllegalArgumentException("bind surface area changed");
        return new Result(out,region,ids,(int)ids.stream().map(i->vs.get(i).position()).distinct().count(),vs.size()-mesh.vertices().size(),Math.abs(before-after));
    }
}
