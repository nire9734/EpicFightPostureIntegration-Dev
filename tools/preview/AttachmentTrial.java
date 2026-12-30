package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import dev.nire9734.epicfightposture.animation.core.ReferenceRigFitter.FittedArtifact;
import java.util.*;
import java.nio.file.*;
import java.io.IOException;
import static dev.nire9734.epicfightposture.integration.AttachmentCheck.*;

/** Fixed correspondence interventions. No model labels in attachment inference. */
final class AttachmentTrial {
    record Frame(String clip,Pose pose,boolean train) {}
    record Result(double score,int failures) {}
    private final String key;
    private final FittedArtifact fit;
    private final Mesh mesh;
    private final JointTrial graph;
    private final Vec3[] rest;
    private final Map<String,List<Integer>> branches=new TreeMap<>();
    private final Map<String,Anchor> anchors=new TreeMap<>();
    private final List<int[]> triangles=new ArrayList<>();
    private record Anchor(JointTrial.Link link,List<List<Integer>> patches,boolean independent) {}

    private static Vec3 center(Vec3[] v,List<Integer> face) {
        Vec3 sum=Vec3.ZERO;
        for (int i:face) sum=sum.add(v[i]);
        return sum.scale(1.0/face.size());
    }
    private static Vec3[] polygon(Vec3[] v,List<Integer> face) {
        var a=new Vec3[face.size()];
        for (int i=0;i<a.length;i++) a[i]=v[face.get(i)];
        return a;
    }
    private static AffineTransform frame(Vec3[] v,List<Integer> face) {
        var a=v[face.get(0)];
        var b=v[face.get(1)].subtract(a);
        var n=b.cross(v[face.get(2)].subtract(a));
        if (n.length()<1e-9) return null;
        var x=b.normalized();
        var z=n.normalized();
        return AffineTransform.fromColumns(x,z.cross(x),z,center(v,face));
    }

    // Recorded local ZYX orientation and translation in provider units.
    private static AffineTransform local(String[] p) {
        double x=Double.parseDouble(p[5]),y=Double.parseDouble(p[6]),z=Double.parseDouble(p[7]);
        double a=Math.cos(x),b=Math.sin(x),c=Math.cos(y),d=Math.sin(y),e=Math.cos(z),f=Math.sin(z);
        return new AffineTransform(e*c,e*d*b-f*a,e*d*a+f*b,Double.parseDouble(p[8]),
            f*c,f*d*b+e*a,f*d*a-e*b,Double.parseDouble(p[9]),-d,c*b,c*a,Double.parseDouble(p[10]));
    }

    static final class Series {
        final Map<String,Map<String,AffineTransform>> samples=new TreeMap<>();
        final Set<String> nonRigid=new HashSet<>();
        Series(Path file) throws IOException {
            if (file==null) return;
            for (String row:Files.readAllLines(file)) {
                var p=row.split("\t");
                if (!Boolean.parseBoolean(p[3])) continue;
                for (int i=11;i<14;i++) if (Math.abs(Double.parseDouble(p[i])-1)>1e-5) nonRigid.add(p[2]);
                samples.computeIfAbsent(p[0]+":"+p[1],k->new HashMap<>()).put(p[2],local(p));
            }
        }
        boolean independent(String key,String id,String host,Rig rig) {
            var chain=new ArrayList<String>();
            String cur=id;
            while (cur!=null && !cur.equals(host) && rig.byId().containsKey(cur)) {
                chain.add(cur);
                cur=rig.byId().get(cur).parentId().orElse(null);
            }
            if (cur==null || !cur.equals(host) || chain.isEmpty()) return true;
            AffineTransform first=null;
            int n=0;
            double rot=0,pos=0;
            var states=new HashSet<String>();
            for (var entry:samples.entrySet()) {
                var row=entry.getValue();
                if (!row.containsKey(host) || !row.keySet().containsAll(chain)) continue;
                var m=AffineTransform.IDENTITY;
                for (var node:chain) m=row.get(node).multiply(m);
                if (first==null) first=m;
                rot=Math.max(rot,Math.max(length(first.columnX(),m.columnX()),
                    Math.max(length(first.columnY(),m.columnY()),length(first.columnZ(),m.columnZ()))));
                pos=Math.max(pos,length(first.translation(),m.translation()));
                states.add(entry.getKey().split(":")[0]);
                n++;
            }
            boolean uncertain=states.size()<2 || n<16 || !Collections.disjoint(chain,nonRigid);
            boolean moves=rot>.02 || pos>.05;
            System.out.printf(Locale.ROOT,"REL %s %s n=%d states=%d pos=%.5f rot=%.5f %s%n",
                key,id,n,states.size(),pos,rot,uncertain?"unknown":moves?"mobile":"stable");
            return uncertain || moves;
        }
    }

    AttachmentTrial(String key,FittedArtifact fit,ModelSnapshot target,Rig source,Series series) {
        this.key=key;
        this.fit=fit;
        mesh=fit.fittedMesh();
        rest=mesh.vertices().stream().map(Mesh.Vertex::position).toArray(Vec3[]::new);
        graph=new JointTrial(key,fit,source);
        var byOwner=new HashMap<String,List<List<Integer>>>();
        for (var f:mesh.faces()) {
            var id=f.ownerJoint().value().orElseThrow();
            byOwner.computeIfAbsent(id,k->new ArrayList<>()).add(f.indices());
            if (graph.group.containsKey(id)) branches.computeIfAbsent(graph.group.get(id),k->new ArrayList<>()).addAll(f.indices());
            for (int j=2;j<f.indices().size();j++)
                triangles.add(new int[]{f.indices().get(0),f.indices().get(j-1),f.indices().get(j)});
        }
        for (var l:graph.links) {
            var g=graph.group.get(l.child());
            if (g==null || graph.group.containsKey(l.parent())) continue;
            var host=fit.sourceToTargetPart().get(l.parent());
            String id=l.child().startsWith("ext:")?l.child().substring(4):l.child();
            boolean independent=series.independent(key,id,host,target.rig());
            var origin=center(rest,l.face());
            var patches=byOwner.get(l.parent()).stream().filter(f->frame(rest,f)!=null)
                .sorted(Comparator.comparingDouble(f->length(center(rest,f),origin))).limit(3).toList();
            if (!patches.isEmpty()) anchors.putIfAbsent(g,new Anchor(l,patches,independent));
        }
        System.out.println("ANCHORS "+key+" count="+anchors.size()+" stable="+
            anchors.values().stream().filter(a->!a.independent).count());
    }

    // A common rigid correction transports the whole branch, not each child separately.
    private void transport(Vec3[] old,Vec3[] v,boolean joint) {
        for (var entry:anchors.entrySet()) {
            var anchor=entry.getValue();
            var l=anchor.link;
            AffineTransform correction;
            if (joint) {
                var delta=center(v,l.surface()).subtract(center(rest,l.surface()))
                    .subtract(center(v,l.face()).subtract(center(rest,l.face())));
                correction=AffineTransform.translation(delta.scale(.25));
            } else {
                if (anchor.independent) continue;
                Vec3 x=Vec3.ZERO,z=Vec3.ZERO,p=Vec3.ZERO,q=Vec3.ZERO;
                int n=0;
                for (var face:anchor.patches) {
                    var a=frame(old,face);
                    var b=frame(v,face);
                    if (a==null || b==null) continue;
                    var r=b.multiply(a.inverse());
                    x=x.add(r.columnX()); z=z.add(r.columnZ());
                    p=p.add(a.translation()); q=q.add(b.translation()); n++;
                }
                if (n==0 || x.length()<1e-8 || z.cross(x).length()<1e-8) continue;
                x=x.normalized();
                var y=z.cross(x).normalized();
                correction=AffineTransform.fromColumns(x,y,x.cross(y),q.scale(1.0/n))
                    .multiply(AffineTransform.translation(p.scale(-1.0/n)));
            }
            for (int i:branches.get(entry.getKey())) v[i]=correction.transformPoint(old[i]);
        }
    }

    private final class Stats {
        final Map<String,Double> gaps=new TreeMap<>();
        final Map<String,Track> tracks=new TreeMap<>();
        final Set<String> bad=new TreeSet<>();
        double edge,areaError,skew;
        String clip="";
        int frames;
        void sample(String name,Vec3[] old,Vec3[] v) {
            if (!name.equals(clip)) {
                for (var track:tracks.values()) track.current=0;
                clip=name;
            }
            frames++;
            for (var l:graph.links) {
                int i=l.x(),j=l.y();
                gaps.merge(l.child(),Math.max(0,length(v[i],v[j])-length(rest[i],rest[j])),Math::max);
                var expected=old[i].subtract(rest[i]);
                var actual=v[i].subtract(rest[i]);
                String mode=motion(expected,actual);
                if (!mode.equals("moving") && !mode.equals("quiet")) bad.add(l.child()+"/"+mode);
                var a=polygon(v,l.face());
                var b=polygon(v,l.surface());
                var track=tracks.computeIfAbsent(l.child(),k->new Track());
                track.add(depth(polygon(old,l.face()),polygon(old,l.surface())),depth(a,b));
            }
            for (var t:triangles) {
                var a=new Vec3[]{rest[t[0]],rest[t[1]],rest[t[2]]};
                var b=new Vec3[]{v[t[0]],v[t[1]],v[t[2]]};
                for (int i=0;i<3;i++) {
                    double d=length(a[i],a[(i+1)%3]);
                    if (d>1e-7) edge=Math.max(edge,Math.abs(length(b[i],b[(i+1)%3])/d-1));
                }
                if (area(a)>1e-9) {
                    areaError=Math.max(areaError,Math.abs(area(b)/area(a)-1));
                    skew=Math.max(skew,shear(a,b));
                }
            }
        }
        double total(boolean extra) {
            return gaps.entrySet().stream().filter(e->graph.group.containsKey(e.getKey())==extra)
                .mapToDouble(Map.Entry::getValue).sum();
        }
        Result report(String label,Stats base) {
            double depth=tracks.values().stream().mapToDouble(t->t.worst).max().orElse(0);
            int duration=tracks.values().stream().mapToInt(t->t.longest).max().orElse(0);
            int worse=0;
            for (var e:gaps.entrySet()) {
                double delta=e.getValue()-base.gaps.get(e.getKey());
                if (delta>.01) worse++;
                if (Math.abs(delta)>1e-5) System.out.printf(Locale.ROOT,"PART %s %s %s %.6f%n",key,label,e.getKey(),delta);
            }
            System.out.printf(Locale.ROOT,"ATT %s %s n=%d body=%.6f extra=%.6f edge=%.5f area=%.5f shear=%.5f depth=%.6f duration=%d bad=%d worse=%d%n",
                key,label,frames,total(false),total(true),edge,areaError,skew,depth,duration,bad.size(),worse);
            int failures=worse+bad.size()+(depth>.001?1:0)+(edge>.25 || areaError>.25 || skew>.25?1:0);
            return new Result((total(false)+total(true))/Math.max(1,gaps.size()),failures);
        }
    }
    private static Vec3[] skin(Mesh mesh,Pose pose) {
        return CpuSkinner.deform(mesh,pose).vertices().stream().map(CpuSkinner.Vertex::position).toArray(Vec3[]::new);
    }
    Result run(ModelSnapshot target,List<Frame> frames,boolean train) {
        var mix=new SurfaceRebuild(key,target,fit).mixed(.25);
        var pivot=PivotSelection.withMesh(fit,AuthoredPivotExperiment.moveOneToOnePivots(target,fit));
        var rows=new LinkedHashMap<String,Stats>();
        for (String mode:List.of("old","pivot","mix","joint","surface")) rows.put(mode,new Stats());
        for (var f:frames) {
            if (f.train!=train) continue;
            var pose=MotionQualityReport.transfer(fit,f.pose);
            var old=skin(mesh,pose);
            var changed=skin(mix.fittedMesh(),pose);
            rows.get("old").sample(f.clip,old,old);
            rows.get("pivot").sample(f.clip,old,skin(pivot.fittedMesh(),MotionQualityReport.transfer(pivot,f.pose)));
            rows.get("mix").sample(f.clip,old,changed);
            var joint=changed.clone();
            transport(old,joint,true);
            rows.get("joint").sample(f.clip,old,joint);
            transport(old,changed,false);
            rows.get("surface").sample(f.clip,old,changed);
        }
        Result result=null;
        for (var e:rows.entrySet()) result=e.getValue().report((train?"train-":"test-")+e.getKey(),rows.get("old"));
        return result;
    }
}
