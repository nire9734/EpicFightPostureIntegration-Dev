package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import dev.nire9734.epicfightposture.animation.core.ReferenceRigFitter.FittedArtifact;
import java.util.*;

/** Offline discrete search. All contact probes live in the original material domain. */
final class JointTrial {
    private record Link(String child,String parent,int x,int y,List<Integer> face,List<Integer> surface) {}
    private final FittedArtifact original;
    private final Mesh mesh;
    private final List<Link> links=new ArrayList<>();
    private final Map<String,String> group=new TreeMap<>();

    private final Set<Integer> probes=new TreeSet<>();
    private final String key;
    private final List<Pose> train=new ArrayList<>(),test=new ArrayList<>();

    JointTrial(String key,FittedArtifact fit,Rig source) {
        this.key=key;
        original=fit;
        mesh=fit.fittedMesh();
        var faces=new TreeMap<String,List<List<Integer>>>();
        for (var f:mesh.faces()) faces.computeIfAbsent(f.ownerJoint().value().orElseThrow(),
            k->new ArrayList<>()).add(f.indices());
        for (String id:mesh.rig().parentFirst()) {
            String p=mesh.rig().byId().get(id).parentId().orElse(null);
            if (!source.byId().containsKey(id)) group.put(id,p==null?id:group.getOrDefault(p,id));
            if (!faces.containsKey(id)) continue;
            while (p!=null && !faces.containsKey(p)) p=mesh.rig().byId().get(p).parentId().orElse(null);
            if (p==null) continue;
            double best=Double.POSITIVE_INFINITY;
            Link l=null;
            for (var a:faces.get(id)) for (var b:faces.get(p)) for (int i:a) for (int j:b) {
                double d=dist(bind(i),bind(j));
                if (d<best) { best=d; l=new Link(id,p,i,j,a,b); }
            }
            if (l!=null) {
                links.add(l);
                probes.addAll(l.face);
                probes.addAll(l.surface);
            }
        }

    }

    void frame(Pose p,boolean training) { (training?train:test).add(p); }
    private Vec3 bind(int i) { return mesh.vertices().get(i).position(); }
    private static double dist(Vec3 a,Vec3 b) { return a.subtract(b).length(); }
    private static Vec3 mean(Vec3[] v,List<Integer> ids) {
        Vec3 sum=Vec3.ZERO;
        for (int i:ids) sum=sum.add(v[i]);
        return sum.scale(1.0/ids.size());
    }
    private static double area(Vec3 a,Vec3 b,Vec3 c) { return b.subtract(a).cross(c.subtract(a)).length(); }

    // Strict segment versus fan triangle. Open planes are valid, coplanar overlap is not counted.
    private static boolean crosses(Vec3[] v,Link l) {
        var s=l.surface;
        var a=v[s.get(0)];
        for (int k=2;k<s.size();k++) {
            var b=v[s.get(k-1)].subtract(a);
            var c=v[s.get(k)].subtract(a);
            var n=b.cross(c);
            var prev=v[l.face.get(l.face.size()-1)].subtract(a);
            for (int i:l.face) {
                var next=v[i].subtract(a);
                double x=prev.dot(n),y=next.dot(n);
                if (x*y<0) {
                    var q=prev.add(next.subtract(prev).scale(x/(x-y)));
                    double u=q.cross(c).dot(n),w=b.cross(q).dot(n);
                    if (u>1e-14 && w>1e-14 && u+w<n.dot(n)-1e-14) return true;
                }
                prev=next;
            }
        }
        return false;
    }

    private static final class Score {
        final Map<String,Double> peaks=new TreeMap<>();
        final TransferAudit audit;
        double face,edge,area,shift,energy,reference,error,seam;
        int hits,frames;
        Score(Rig source,FittedArtifact f) { audit=new TransferAudit(source,f); }
        double sum() { return peaks.values().stream().mapToDouble(x->x).sum(); }
        double motion() { return Math.sqrt(energy/Math.max(1e-15,reference)); }
        double residual() { return Math.sqrt(error/Math.max(1e-15,reference)); }
        double value() { return sum()+face+seam; }
        boolean safe(Score base) {
            return edge<=base.edge+.25 && area<=base.area+.25 && Math.abs(motion()-1)<=.1 &&
                residual()<=.2 && hits<=base.hits && face<=base.face+.01 && seam<=base.seam+.01 &&
                audit.rms()<=base.audit.rms()+.01 &&
                peaks.entrySet().stream().allMatch(e->e.getValue()<=base.peaks.get(e.getKey())+.01);
        }
    }

    private void shape(Score score,Mesh m,Vec3[] v) {
        for (var f:m.faces()) {
            var ids=f.indices();
            int a=ids.get(0),prev=ids.get(ids.size()-1);
            for (int i:ids) {
                var p=m.vertices().get(prev).position();
                var q=m.vertices().get(i).position();
                var x=v[prev];
                var y=v[i];
                double length=dist(p,q),size=area(m.vertices().get(a).position(),p,q);
                if (length>1e-7) score.edge=Math.max(score.edge,Math.abs(dist(x,y)/length-1));
                if (size>1e-9) score.area=Math.max(score.area,Math.abs(area(v[a],x,y)/size-1));
                prev=i;
            }
        }
    }

    private Score evaluate(String method,FittedArtifact fit,List<Pose> poses,double follow) {
        var m=fit.fittedMesh();
        var fixed=new FixedContact(mesh,m,original.sourceToTargetPart());
        var points=new HashMap<Integer,FixedContact.Point>();
        for (var f:mesh.faces()) for (int i:f.indices()) if (probes.contains(i) && !points.containsKey(i)) {
            var p=fixed.find(f.ownerJoint().value().orElseThrow(),bind(i),original.sourceToTargetPart());
            if (p==null) throw new IllegalStateException("unmatched surface "+key+" "+i);
            points.put(i,p);
        }
        var attached=new HashMap<Integer,String>();
        for (var face:m.faces()) {
            var g=group.get(face.ownerJoint().value().orElseThrow());
            if (g!=null) for (int i:face.indices()) attached.put(i,g);
        }
        var score=new Score(poses.get(0).rig(),fit);
        var rest=mesh.vertices().stream().map(Mesh.Vertex::position).toArray(Vec3[]::new);
        for (var source:poses) {
            var pose=MotionQualityReport.transfer(fit,source);
            score.audit.sample(source,pose);
            var v=CpuSkinner.deform(m,pose).vertices();
            var old=original==fit?v:CpuSkinner.deform(mesh,MotionQualityReport.transfer(original,source)).vertices();
            var now=new Vec3[rest.length];
            for (int i:probes) now[i]=points.get(i).position(v);

            var corrections=new HashMap<String,Vec3>();
            var counts=new HashMap<String,Integer>();
            for (var l:links) {
                var g=group.get(l.child);
                if (g==null || group.containsKey(l.parent)) continue;
                // Least squares translation fitting all surface corner displacements.
                var delta=mean(now,l.surface).subtract(mean(rest,l.surface))
                    .subtract(mean(now,l.face).subtract(mean(rest,l.face)));
                if (follow<0) {
                    // Preserve the original rotating offset and independent branch motion.
                    Vec3 parent=Vec3.ZERO,child=Vec3.ZERO;
                    for (int i:l.surface) parent=parent.add(old.get(i).position());
                    for (int i:l.face) child=child.add(old.get(i).position());
                    delta=mean(now,l.surface).subtract(parent.scale(1.0/l.surface.size()))
                        .subtract(mean(now,l.face).subtract(child.scale(1.0/l.face.size())));
                }
                corrections.merge(g,delta,Vec3::add);
                counts.merge(g,1,Integer::sum);
            }
            var deformed=v.stream().map(CpuSkinner.Vertex::position).toArray(Vec3[]::new);
            for (var e:attached.entrySet()) {
                var g=e.getValue();
                if (!counts.containsKey(g)) continue;
                var offset=corrections.get(g).scale(Math.abs(follow)/counts.get(g));
                score.shift=Math.max(score.shift,offset.length());
                int i=e.getKey();
                deformed[i]=deformed[i].add(offset);
            }
            shape(score,m,deformed);
            for (int i:probes) {
                var p=points.get(i);
                now[i]=deformed[p.a()].scale(1-p.u()-p.v()).add(deformed[p.b()].scale(p.u())).add(deformed[p.c()].scale(p.v()));
            }
            for (int i:probes) {
                var x=old.get(i).position().subtract(rest[i]);
                var y=now[i].subtract(rest[i]);
                var z=x.subtract(y);
                score.energy+=y.dot(y);
                score.reference+=x.dot(x);
                score.error+=z.dot(z);
            }
            for (var l:links) {
                double gap=Math.max(0,dist(now[l.x],now[l.y])-dist(rest[l.x],rest[l.y]));
                score.peaks.merge(l.child,gap,Math::max);
                String part=original.sourceToTargetPart().get(l.child);
                if (part!=null && part.equals(original.sourceToTargetPart().get(l.parent)))
                    score.seam=Math.max(score.seam,gap);
                if (group.containsKey(l.child) && !group.containsKey(l.parent)) {
                    score.face=Math.max(score.face,dist(mean(now,l.face),mean(now,l.surface))-
                        dist(mean(rest,l.face),mean(rest,l.surface)));
                    if (crosses(now,l) && !crosses(rest,l)) score.hits++;
                }
            }
            score.frames++;
        }
        String label=key+" "+(poses==train?"train":"test")+" "+method+"@"+follow;
        score.audit.print(label);
        System.out.printf(Locale.ROOT,"JOINT %s n=%d links=%d extras=%d sum=%.5f seam=%.5f face=%.5f edge=%.5f area=%.5f motion=%.5f error=%.5f shift=%.5f hits=%d%n",
            label,score.frames,links.size(),links.stream().filter(l->group.containsKey(l.child)&&!group.containsKey(l.parent)).count(),
            score.sum(),score.seam,score.face,score.edge,score.area,score.motion(),score.residual(),score.shift,score.hits);
        if (poses==test && (method.equals("selected") || method.equals("base") || method.equals("residual")))
            for (var l:links) System.out.printf(Locale.ROOT,"LINK %s %s %s %.7f%n",key,method,l.child,score.peaks.get(l.child));
        return score;
    }

    void run(ModelSnapshot target,boolean rebuild) {
        long start=System.nanoTime();
        var pools=java.lang.management.ManagementFactory.getMemoryPoolMXBeans();
        for (var pool:pools) pool.resetPeakUsage();
        if (train.isEmpty() || test.isEmpty()) throw new IllegalArgumentException("empty split");
        var fits=new LinkedHashMap<String,FittedArtifact>();
        fits.put("base",original);
        if (rebuild) {
            var patch=new SurfaceRebuild(key,target,original);
            fits.put("split",patch.assembled());
            patch.optimize(train.stream().map(p->MotionQualityReport.transfer(original,p)).toList());
            fits.put("local",patch.assembled());
        }
        for (var name:List.copyOf(fits.keySet())) {
            var check=new FixedContact(mesh,fits.get(name).fittedMesh(),original.sourceToTargetPart());
            boolean ok=check.complete();
            for (var face:mesh.faces()) for (int i:face.indices()) if (probes.contains(i) &&
                check.find(face.ownerJoint().value().orElseThrow(),bind(i),original.sourceToTargetPart())==null) ok=false;
            if (!ok && !name.equals("base")) {
                System.out.println("UNTRACEABLE "+key+" "+name);
                fits.remove(name);
                continue;
            }
            var f=fits.get(name);
            fits.put(name+"Pivot",PivotSelection.withMesh(f,AuthoredPivotExperiment.moveOneToOnePivots(target,f)));
        }
        Score base=null,winner=null;
        String choice=null;
        double amount=0;
        for (var e:fits.entrySet()) for (double t:new double[]{0,.25,1,-1}) {
            var s=evaluate(e.getKey(),e.getValue(),train,t);
            if (base==null) base=s;
            if (winner==null || (s.safe(base) && s.value()<winner.value()-1e-6)) {
                winner=s;
                choice=e.getKey();
                amount=t;
            }
        }
        System.out.println("SEARCH "+key+" fits="+fits.size()+" train="+train.size()+" test="+test.size());
        var ref=evaluate("base",original,test,0);
        if (fits.containsKey("local")) evaluate("local",fits.get("local"),test,0);
        evaluate("follow",original,test,.25);
        if (fits.containsKey("local")) evaluate("coupled",fits.get("local"),test,.25);
        if (fits.containsKey("local")) evaluate("residual",fits.get("local"),test,-1);
        var held=evaluate("selected",fits.get(choice),test,amount);
        long heap=pools.stream().filter(p->p.getType()==java.lang.management.MemoryType.HEAP)
            .mapToLong(p->p.getPeakUsage().getUsed()).sum();
        System.out.println("HEAP "+key+" "+heap);
        System.out.printf(Locale.ROOT,"RESULT %s %s@%.2f safe=%s seconds=%.2f%n",
            key,choice,amount,held.safe(ref),(System.nanoTime()-start)/1e9);
    }
}
