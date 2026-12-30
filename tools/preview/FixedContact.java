package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.util.*;

/** Follow old bind points on the rebuilt triangle fans. No distance-based snapping. */
final class FixedContact {
    record Point(int a,int b,int c,double u,double v) {
        Vec3 position(List<CpuSkinner.Vertex> verts) {
            return verts.get(a).position().scale(1-u-v).add(verts.get(b).position().scale(u)).add(verts.get(c).position().scale(v));
        }
    }
    private record Link(String region,String parent,int i,int j,double rest,Point x,Point y) {}
    private final List<Link> links=new ArrayList<>();
    private final Mesh before,after;
    private final Map<String,Double> oldPeak=new TreeMap<>(),newPeak=new TreeMap<>();
    private int missing;

    FixedContact(Mesh before,Mesh after,Map<String,String> bindings) {
        this.before=before;
        this.after=after;
        var regions=new TreeMap<String,Set<Integer>>();
        for (var face:before.faces()) regions.computeIfAbsent(face.ownerJoint().value().orElseThrow(),
            k->new LinkedHashSet<>()).addAll(face.indices());
        for (var entry:regions.entrySet()) {
            String child=entry.getKey(),parent=child;
            do { parent=before.rig().byId().get(parent).parentId().orElse(null); }
            while (parent!=null && !regions.containsKey(parent));
            if (parent==null) continue;
            double min=Double.POSITIVE_INFINITY;
            int i=-1,j=-1;
            for (int x:entry.getValue()) for (int y:regions.get(parent)) {
                double gap=bind(before,x).subtract(bind(before,y)).length();
                if (gap<min) { min=gap; i=x; j=y; }
            }
            var a=find(child,bind(before,i),bindings);
            var b=find(parent,bind(before,j),bindings);
            if (a==null || b==null) missing++;
            else links.add(new Link(child,parent,i,j,min,a,b));
        }
    }

    private static Vec3 bind(Mesh mesh,int i) { return mesh.vertices().get(i).position(); }
    Point find(String owner,Vec3 p,Map<String,String> bindings) {
        // Prefer the original region. Cross the cut only inside the very same target part.
        for (int pass=0;pass<2;pass++) for (var face:after.faces()) {
            String id=face.ownerJoint().value().orElseThrow();
            if (pass==0 ? !id.equals(owner) : !bindings.containsKey(owner) ||
                !bindings.get(owner).equals(bindings.get(id))) continue;
            var ids=face.indices();
            for (int i:ids) if (bind(after,i).subtract(p).length()<1e-9) return new Point(i,i,i,0,0);
            for (int k=2;k<ids.size();k++) {
                int a=ids.get(0),b=ids.get(k-1),c=ids.get(k);
                var origin=bind(after,a);
                var x=bind(after,b).subtract(origin);
                var y=bind(after,c).subtract(origin);
                var r=p.subtract(origin);
                double xx=x.dot(x),xy=x.dot(y),yy=y.dot(y),det=xx*yy-xy*xy;
                if (det<=1e-18) continue;
                double u=(r.dot(x)*yy-r.dot(y)*xy)/det,v=(r.dot(y)*xx-r.dot(x)*xy)/det;
                if (u>=-1e-7 && v>=-1e-7 && u+v<=1+1e-7 &&
                    x.scale(u).add(y.scale(v)).subtract(r).length()<1e-7) return new Point(a,b,c,u,v);
            }
        }
        return null;
    }

    void sample(Pose pose) {
        var original=CpuSkinner.deform(before,pose).vertices();
        var current=CpuSkinner.deform(after,pose).vertices();
        for (var l:links) {
            double a=original.get(l.i).position().subtract(original.get(l.j).position()).length();
            double b=l.x.position(current).subtract(l.y.position(current)).length();
            oldPeak.merge(l.region,Math.max(0,a-l.rest),Math::max);
            newPeak.merge(l.region,Math.max(0,b-l.rest),Math::max);
        }
    }

    // Preserve original material points at contacts crossing this patch boundary.
    Set<Vec3> pins(Set<String> patch) {
        var result=new HashSet<Vec3>();
        for (var l:links) {
            boolean inside=patch.contains(l.region);
            if (inside!=patch.contains(l.parent)) result.add(bind(before,inside?l.i:l.j));
        }
        return result;
    }

    boolean complete() { return missing==0 && !links.isEmpty(); }

    double regression() {
        if (missing!=0 || oldPeak.isEmpty()) throw new IllegalStateException("missing contacts");
        return oldPeak.keySet().stream().mapToDouble(k->newPeak.get(k)-oldPeak.get(k)).max().orElseThrow();
    }

    void finish(String label,String clip) {
        int better=0,worse=0;
        double increase=0;
        for (var key:oldPeak.keySet()) {
            double diff=newPeak.get(key)-oldPeak.get(key);
            if (diff>1e-6) {
                worse++;
                System.out.printf(Locale.ROOT,"LOSS %s %s %.6f %.6f %.6f %s%n",label,key,
                    oldPeak.get(key),newPeak.get(key),diff,clip);
            }
            if (diff< -1e-6) better++;
            increase=Math.max(increase,diff);
        }
        System.out.printf(Locale.ROOT,"FIXED %s %d %d %d %d %.6f %.6f %.6f %s%n",label,links.size(),missing,
            better,worse,Collections.max(oldPeak.values()),Collections.max(newPeak.values()),increase,clip);
        oldPeak.clear();
        newPeak.clear();
    }
}
