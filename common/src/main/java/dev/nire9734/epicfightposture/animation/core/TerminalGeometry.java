package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** A finite observed terminal witness, not an anatomical or action-role certificate.
 * Only an independently owned, rigid, closed rectangular solid with a unique
 * longitudinal axis and a centered proximal pivot is supported initially. */
public final class TerminalGeometry {
    private TerminalGeometry(){}
    private static final double EPS=1e-8;
    public record Witness(String owner,Vec3 start,Vec3 end,List<Integer> faces){
        public Witness { faces=List.copyOf(faces); }
    }
    public record Observation(Optional<Witness> candidate,boolean independent,String reason){}
    private static Observation pending(String why){return new Observation(Optional.empty(),false,why);}
    private static double axis(Vec3 p,int n){return n==0?p.x():n==1?p.y():p.z();}
    private static Vec3 point(double[] a){return new Vec3(a[0],a[1],a[2]);}
    private static final class Box{
        final double[] lo={Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY};
        final double[] hi={Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY};
        void add(Vec3 p){for(int i=0;i<3;i++){lo[i]=Math.min(lo[i],axis(p,i));hi[i]=Math.max(hi[i],axis(p,i));}}
        double extent(int i){return hi[i]-lo[i];}
        double center(int i){return (lo[i]+hi[i])*.5;}
    }
    public static Observation inspect(ModelSnapshot model,String owner){
        var rig=model.rig();var j=rig.byId().get(owner);
        if(j==null||!rig.children().get(owner).isEmpty()||j.role()!=Rig.Role.JOINT
                ||j.evidence().origin()!=Evidence.Origin.AUTHORED)return pending("not an observed leaf joint");
        if(model.sourceFrame().value().isEmpty()||model.mesh().value().isEmpty())return pending("missing frame or mesh");
        Mesh mesh=model.mesh().value().orElseThrow();
        if(mesh.evidence().origin()!=Evidence.Origin.AUTHORED||mesh.faces().size()>100000)return pending("mesh evidence or budget");
        var faces=new ArrayList<Integer>();var vertices=new HashSet<Vec3>();
        Map<String,Box> boxes=new TreeMap<>();
        for(int f=0;f<mesh.faces().size();f++){
            var face=mesh.faces().get(f);
            if(face.ownerJoint().value().isEmpty()||face.ownerJoint().evidence().origin()!=Evidence.Origin.AUTHORED
                    ||face.evidence().origin()!=Evidence.Origin.AUTHORED)return pending("unresolved face ownership");
            String id=face.ownerJoint().value().orElseThrow();
            Box b=boxes.computeIfAbsent(id,k->new Box());
            for(int v:face.indices()){
                var vert=mesh.vertices().get(v);
                if(vert.evidence().origin()!=Evidence.Origin.AUTHORED)return pending("unobserved vertex");
                Vec3 pos=vert.position();b.add(pos);
                if(id.equals(owner)){
                    if(vert.skin().kind()!=Mesh.Skin.Kind.RIGID||vert.skin().evidence().origin()==Evidence.Origin.UNKNOWN
                            ||!vert.skin().influences().get(0).jointId().equals(owner))return pending("non-rigid terminal component");
                    vertices.add(new Vec3(pos.x()==0?0:pos.x(),pos.y()==0?0:pos.y(),pos.z()==0?0:pos.z()));
                }
            }
            if(id.equals(owner))faces.add(f);
        }
        Box b=boxes.get(owner);
        if(b==null||faces.size()!=6||vertices.size()!=8)return pending("not one six-face/eight-corner solid");
        for(int i=0;i<3;i++)if(b.extent(i)<=EPS)return pending("degenerate cross section");
        int longitudinal=0;for(int k=1;k<3;k++)if(b.extent(k)>b.extent(longitudinal))longitudinal=k;
        for(int k=0;k<3;k++)if(k!=longitudinal&&b.extent(longitudinal)<2*b.extent(k))return pending("no unique elongated axis");
        // Require all eight actual box corners and six distinct planar boundary faces.
        for(Vec3 p:vertices)for(int k=0;k<3;k++)if(Math.min(Math.abs(axis(p,k)-b.lo[k]),Math.abs(axis(p,k)-b.hi[k]))>EPS)
            return pending("nonrectangular solid");
        Set<Integer> planes=new HashSet<>();
        for(int f:faces){
            var face=mesh.faces().get(f);
            if(face.indices().size()!=4)return pending("non-quad terminal face");
            int count=0,plane=-1;
            for(int k=0;k<3;k++)for(int side=0;side<2;side++){
                final int a=k;final double bound=side==0?b.lo[k]:b.hi[k];
                if(face.indices().stream().allMatch(v->Math.abs(axis(mesh.vertices().get(v).position(),a)-bound)<=EPS)){count++;plane=2*k+side;}
            }
            if(count!=1||!planes.add(plane))return pending("duplicate or ambiguous boundary");
        }
        Vec3 pivot=rig.modelBind().get(owner).translation();double[] end=new double[3];
        for(int k=0;k<3;k++){
            end[k]=b.center(k);
            if(k!=longitudinal&&Math.abs(axis(pivot,k)-end[k])>EPS)return pending("pivot not centered on cross section");
        }
        int a=longitudinal;double p=axis(pivot,a),span=b.extent(a);
        if(p<b.lo[a]-EPS||p>b.hi[a]+EPS)return pending("pivot outside closed segment");
        double nearLow=p-b.lo[a],nearHigh=b.hi[a]-p;
        if(Math.min(nearLow,nearHigh)>.25*span)return pending("proximal end not unique");
        end[a]=nearLow<nearHigh?b.hi[a]:b.lo[a];
        Vec3 distal=point(end);
        var solid=SegmentGeometry.witness(model,owner,owner,pivot.add(distal.subtract(pivot).scale(.5)));
        if(solid.isEmpty()||!solid.orElseThrow().faces().equals(faces))return pending("closed convex topology not reproduced");
        Witness w=new Witness(owner,pivot,distal,faces);
        // Disallow competing independently authored geometry in the distal half.
        // Bounds overlap is conservative: it does not infer visibility/role.
        double half=(p+end[a])*.5;
        for(var e:boxes.entrySet())if(!e.getKey().equals(owner)){
            boolean overlap=true;
            for(int k=0;k<3;k++){
                double lo=k==a?Math.min(half,end[a]):b.lo[k],hi=k==a?Math.max(half,end[a]):b.hi[k];
                if(Math.min(hi,e.getValue().hi[k])-Math.max(lo,e.getValue().lo[k])<=EPS){overlap=false;break;}
            }
            if(overlap)return new Observation(Optional.of(w),false,"distal volume ownership/visibility conflict: "+e.getKey());
        }
        return new Observation(Optional.of(w),true,"closed rectangular cross section, unique axis/proximal end, independent distal bounds; role not certified");
    }
}
