package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.nio.file.*;
import java.util.*;

/** Independently test whether a close surface and the hierarchy imply the same carrier.
 * Coordinates of recorded translations are raw provider units, not model bind units. */
public final class AnchorEvidence {
    private record Patch(String owner,Vec3 center,Vec3 normal) {}
    private static double distance(Vec3 a,Vec3 b) { return a.subtract(b).length(); }

    private static void inspect(String key,ModelSnapshot target,AttachmentTrial.Series series) {
        var mesh=target.mesh().value().orElseThrow();
        var rig=target.rig();
        var byOwner=new TreeMap<String,List<Patch>>();
        for (var f:mesh.faces()) {
            String id=f.ownerJoint().value().orElseThrow();
            var v=f.indices().stream().map(i->mesh.vertices().get(i).position()).toList();
            var n=v.get(1).subtract(v.get(0)).cross(v.get(2).subtract(v.get(0)));
            if (n.length()<1e-8) continue;
            var center=v.stream().reduce(Vec3.ZERO,Vec3::add).scale(1.0/v.size());
            byOwner.computeIfAbsent(id,k->new ArrayList<>()).add(new Patch(id,center,n.normalized()));
        }
        var poses=new ArrayList<Map<String,AffineTransform>>();
        for (var row:series.samples.values()) {
            var model=new HashMap<String,AffineTransform>();
            for (var id:rig.parentFirst()) {
                if (!row.containsKey(id) || series.nonRigid.contains(id)) continue;
                String parent=rig.byId().get(id).parentId().orElse(null);
                if (parent==null) model.put(id,row.get(id));
                else if (model.containsKey(parent)) model.put(id,model.get(parent).multiply(row.get(id)));
            }
            poses.add(model);
        }
        int links=0,disagree=0,ambiguous=0,conflict=0,missing=0;
        for (var id:byOwner.keySet()) {
            String parent=rig.byId().get(id).parentId().orElse(null);
            while (parent!=null && !byOwner.containsKey(parent))
                parent=rig.byId().get(parent).parentId().orElse(null);
            if (parent==null) continue;
            var nearest=new TreeMap<String,Double>();
            var normals=new HashMap<String,Vec3>();
            for (var child:byOwner.get(id)) for (var entry:byOwner.entrySet()) {
                if (entry.getKey().equals(id)) continue;
                for (var other:entry.getValue()) {
                    double d=distance(child.center,other.center);
                    if (d<nearest.getOrDefault(other.owner,Double.POSITIVE_INFINITY)) {
                        nearest.put(other.owner,d);
                        normals.put(other.owner,child.normal);
                    }
                }
            }
            var candidates=new LinkedHashSet<String>();
            nearest.entrySet().stream().sorted(Map.Entry.comparingByValue()).limit(3)
                .forEach(e->candidates.add(e.getKey()));
            String first=candidates.iterator().next();
            candidates.add(parent);
            links++;
            if (!first.equals(parent)) disagree++;
            var stable=new HashSet<String>();
            var observed=new HashSet<String>();
            for (String host:candidates) {
                Vec3 normal=rig.inverseModelBind().get(id).transformDirection(normals.get(host)).normalized();
                AffineTransform initial=null;
                double pos=0,turn=0,tilt=0;
                int count=0;
                for (var pose:poses) {
                    if (!pose.containsKey(id) || !pose.containsKey(host)) continue;
                    var m=pose.get(host).inverse().multiply(pose.get(id));
                    if (initial==null) initial=m;
                    pos=Math.max(pos,distance(initial.translation(),m.translation()));
                    turn=Math.max(turn,Math.max(distance(initial.columnX(),m.columnX()),
                        Math.max(distance(initial.columnY(),m.columnY()),distance(initial.columnZ(),m.columnZ()))));
                    tilt=Math.max(tilt,distance(initial.transformDirection(normal),m.transformDirection(normal)));
                    count++;
                }
                if (count>=16) {
                    observed.add(host);
                    if (pos<=.05 && turn<=.02) stable.add(host);
                }
                System.out.printf(Locale.ROOT,"HOST %s %s %s parent=%b closest=%b n=%d pos=%.6f turn=%.6f tilt=%.6f%n",
                    key,id,host,parent.equals(host),first.equals(host),count,pos,turn,tilt);
            }
            if (stable.size()>1) ambiguous++;
            if (!observed.contains(parent) || !observed.contains(first)) missing++;
            else if (stable.contains(parent) && !stable.contains(first)) conflict++;
        }
        System.out.printf("EVIDENCE %s links=%d different=%d multiple=%d parentOnlyVsNearest=%d missing=%d%n",
            key,links,disagree,ambiguous,conflict,missing);
    }
    public static void main(String[] args) throws Exception {
        for (int i=1;i<args.length;i+=2) {
            var replay=Path.of(args[i]);
            var key=args[i+1];
            var obs=Path.of(args[0],"observe-"+key+".tsv");
            inspect(key,LocalReplay.read(replay).target(),new AttachmentTrial.Series(obs));
        }
    }
}
