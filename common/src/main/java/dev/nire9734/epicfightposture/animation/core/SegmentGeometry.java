package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** Conservative observed solid witness: a closed convex face component with a known owner.
 * Open, ambiguous, non-convex or non-manifold geometry never authorizes an insertion. */
final class SegmentGeometry {
    private SegmentGeometry() {}
    private static final double EPS=1e-8;
    record Witness(String owner,List<Integer> faces) { Witness { faces=List.copyOf(faces); } }
    private record Edge(Vec3 a,Vec3 b) {
        Edge { if(compare(a,b)>0){Vec3 t=a;a=b;b=t;} }
        static int compare(Vec3 a,Vec3 b) {
            int c=Double.compare(a.x(),b.x()); if(c==0)c=Double.compare(a.y(),b.y()); if(c==0)c=Double.compare(a.z(),b.z());return c;
        }
    }
    private record Polygon(int index,List<Vec3> vertices,List<Edge> edges) {}
    static Optional<Witness> witness(ModelSnapshot target,String a,String b,Vec3 point) {
        if(target.mesh().value().isEmpty())return Optional.empty();
        Mesh mesh=target.mesh().value().orElseThrow();
        if(mesh.evidence().origin()!=Evidence.Origin.AUTHORED)return Optional.empty();
        for(String owner:List.of(a,b)) {
            List<Polygon> polygons=new ArrayList<>();
            Map<Edge,List<Integer>> connects=new HashMap<>();
            for(int i=0;i<mesh.faces().size();i++) {
                var face=mesh.faces().get(i);
                if(!face.ownerJoint().value().filter(owner::equals).isPresent()
                        ||face.ownerJoint().evidence().origin()!=Evidence.Origin.AUTHORED
                        ||face.evidence().origin()!=Evidence.Origin.AUTHORED)continue;
                List<Vec3> v=new ArrayList<>();
                boolean observed=true;
                for(int j:face.indices()){
                    var vertex=mesh.vertices().get(j);
                    if(vertex.evidence().origin()!=Evidence.Origin.AUTHORED){observed=false;break;}
                    Vec3 p=vertex.position();v.add(new Vec3(p.x()==0?0:p.x(),p.y()==0?0:p.y(),p.z()==0?0:p.z()));
                }
                if(!observed||new HashSet<>(v).size()!=v.size())continue;
                List<Edge> es=new ArrayList<>();
                int idx=polygons.size();
                for(int j=0;j<v.size();j++){
                    Edge e=new Edge(v.get(j),v.get((j+1)%v.size()));
                    es.add(e);connects.computeIfAbsent(e,k->new ArrayList<>()).add(idx);
                }
                polygons.add(new Polygon(i,List.copyOf(v),List.copyOf(es)));
            }
            Set<Integer> visited=new HashSet<>();
            for(int start=0;start<polygons.size();start++){
                if(!visited.add(start))continue;
                List<Polygon> component=new ArrayList<>();
                Deque<Integer> queue=new ArrayDeque<>();queue.add(start);
                boolean closed=true;
                while(!queue.isEmpty()){
                    var p=polygons.get(queue.removeFirst());component.add(p);
                    for(Edge e:p.edges()){
                        var neighbours=connects.get(e);
                        if(neighbours.size()!=2)closed=false;
                        for(int j:neighbours)if(visited.add(j))queue.add(j);
                    }
                }
                if(closed&&inside(component,point))
                    return Optional.of(new Witness(owner,component.stream().map(Polygon::index).sorted().toList()));
            }
        }
        return Optional.empty();
    }
    private static boolean inside(List<Polygon> polygons,Vec3 point) {
        Set<Vec3> vertices=new LinkedHashSet<>();polygons.forEach(p->vertices.addAll(p.vertices()));
        if(vertices.size()<4||polygons.size()<4)return false;
        Vec3 centroid=Vec3.ZERO;
        for(Vec3 p:vertices)centroid=centroid.add(p.scale(1.0/vertices.size()));
        // All faces must be planar convex supports, with a strict interior witness.
        for(Polygon p:polygons) {
            List<Vec3> v=p.vertices();Vec3 origin=v.get(0),normal=Vec3.ZERO;
            for(int i=1;i+1<v.size();i++){
                normal=v.get(i).subtract(origin).cross(v.get(i+1).subtract(origin));
                if(normal.length()>EPS*EPS)break;
            }
            if(normal.length()<=EPS*EPS)return false;
            normal=normal.normalized();
            double side=normal.dot(centroid.subtract(origin));
            if(Math.abs(side)<=EPS)return false;
            if(side>0)normal=normal.scale(-1);
            for(Vec3 x:v)if(Math.abs(normal.dot(x.subtract(origin)))>EPS)return false;
            // Reject self-crossing/concave face loops by requiring all face vertices on
            // one interior side of every oriented polygon edge.
            for(int i=0;i<v.size();i++) {
                Vec3 edge=v.get((i+1)%v.size()).subtract(v.get(i));
                boolean pos=false,neg=false;
                for(Vec3 x:v){
                    double signed=edge.cross(x.subtract(v.get(i))).dot(normal);
                    pos|=signed>EPS*EPS;neg|=signed< -EPS*EPS;
                }
                if(pos&&neg)return false;
            }
            for(Vec3 x:vertices)if(normal.dot(x.subtract(origin))>EPS)return false;
            if(normal.dot(point.subtract(origin))>EPS)return false;
        }
        return true;
    }
}
