package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import dev.nire9734.epicfightposture.animation.core.Mesh.*;
import java.util.*;

/** Offline diagnostic: split original convex faces in the direction of fitted proximal to distal support. */
final class SurfaceRebuild {
    private static final Evidence EV=new Evidence(Evidence.Origin.INFERRED,"preview","axial split experiment");
    private final List<Mesh> replacement=new ArrayList<>();
    private final Set<String> replaced=new HashSet<>();
    private final List<Run> runs=new ArrayList<>();
    private final ReferenceRigFitter.FittedArtifact fit;
    private final String label;

    SurfaceRebuild(String label,ModelSnapshot target,ReferenceRigFitter.FittedArtifact fit) {
        this.fit=fit;
        this.label=label;
        var groups=new TreeMap<String,List<String>>();
        for (var id:fit.fittedRig().parentFirst()) {
            var part=fit.sourceToTargetPart().get(id);
            if (part!=null) groups.computeIfAbsent(part,k->new ArrayList<>()).add(id);
        }
        var original=target.mesh().value().orElseThrow();
        for (var entry:groups.entrySet()) {
            if (entry.getValue().size()!=2) continue;
            String a=entry.getValue().get(0),b=entry.getValue().get(1);
            var before=subset(fit.fittedMesh(),Set.of(a,b));
            var centerA=center(before,a);
            var centerB=center(before,b);
            if (centerA==null || centerB==null || centerB.subtract(centerA).length()<1e-7) {
                System.out.println("NO_PATCH "+label+" "+a+" "+b);
                continue;
            }
            var axis=centerB.subtract(centerA).normalized();
            var raw=subset(original,Set.of(entry.getKey()));
            if (raw.vertices().isEmpty()) continue;
            var span=raw.vertices().stream().mapToDouble(v->v.position().dot(axis)).summaryStatistics();
            double length=span.getMax()-span.getMin();
            if (length<1e-7) continue;
            runs.add(new Run(a,b,"current",before));
            for (double cut:new double[]{.35,.5,.65}) for (double width:new double[]{0,.5,1}) {
                var patch=split(raw,fit.fittedRig(),axis,span.getMin(),length,cut,width,a,b);
                if (Math.abs(area(raw)-area(patch))>1e-6*Math.max(1,area(raw))) throw new AssertionError("surface area");
                if (cut==.5 && width==1) {
                    replacement.add(patch);
                    replaced.add(a);
                    replaced.add(b);
                }
                runs.add(new Run(a,b,cut+"/"+width,patch));
            }
        }
    }

    // Search in isolation, then validate the combined result on dense clips.
    void optimize(List<Pose> train) {
        double limit=Boolean.getBoolean("efpi.strictContacts")?1e-6:.03;
        replacement.clear();
        replaced.clear();
        var selected=new ArrayList<Run>();
        for (var base:runs) {
            if (!base.method.equals("current")) continue;
            var choices=new ArrayList<Run>();
            for (var r:runs) if (r.a.equals(base.a)) choices.add(new Run(r.a,r.b,r.method,r.mesh));
            var control=choices.get(0);
            for (var pose:train) control.sample(pose);
            if (control.gap<1e-6 || control.response<1e-8) continue;
            var pins=new FixedContact(fit.fittedMesh(),fit.fittedMesh(),fit.sourceToTargetPart()).pins(Set.of(base.a,base.b));
            var axis=center(base.mesh,base.b).subtract(center(base.mesh,base.a)).normalized();
            for (double alpha:new double[]{.125,.25,.5,.75,1}) {
                var mesh=blend(base,axis,alpha,Set.of());
                choices.add(new Run(base.a,base.b,"mix"+alpha,mesh));
                if (!pins.isEmpty() && !Boolean.getBoolean("efpi.noPins"))
                    choices.add(new Run(base.a,base.b,"pin"+alpha,blend(base,axis,alpha,pins)));
            }
            double best=control.gap;
            Run winner=null;
            for (var r:choices) {
                if (r==control || r.seams.isEmpty()) continue;
                var check=new FixedContact(fit.fittedMesh(),assemble(List.of(r.mesh),Set.of(r.a,r.b)).fittedMesh(),
                    fit.sourceToTargetPart());
                if (!check.complete() && Boolean.getBoolean("efpi.joint")) {
                    System.out.println("UNTRACEABLE "+label+" "+r.a+" "+r.method);
                    continue;
                }
                for (var pose:train) { r.sample(pose); check.sample(pose); }
                double loss=check.regression(), drift=Math.abs(r.response/control.response-1);
                double cost=r.gap+control.gap*(.5*r.stretch+drift)+loss;
                System.out.printf(Locale.ROOT,"COST %s %s %s gap=%.6f edge=%.6f drift=%.6f loss=%.6f cost=%.6f%n",
                    label,r.a,r.method,r.gap,r.stretch,drift,loss,cost);
                if (loss<=limit && drift<=.15 && r.stretch<=.35 && cost<best) {
                    winner=r;
                    best=cost;
                }
            }
            if (winner!=null) {
                replacement.add(winner.mesh);
                replaced.add(base.a);
                replaced.add(base.b);
                selected.add(new Run(base.a,base.b,"local-"+winner.method,winner.mesh));
            }
            System.out.println("SELECT "+label+" "+base.a+" "+(winner==null?"current":winner.method));
        }
        runs.addAll(selected);
    }

    // Original corners retain their owner-specific discontinuity in proportion to 1-alpha.
    private static Mesh blend(Run base,Vec3 axis,double alpha,Set<Vec3> pins) {
        var range=base.mesh.vertices().stream().mapToDouble(v->v.position().dot(axis)).summaryStatistics();
        var vertices=new ArrayList<Vertex>();
        for (var v:base.mesh.vertices()) {
            if (pins.contains(v.position())) { vertices.add(v); continue; }
            double z=(v.position().dot(axis)-range.getMin())/(range.getMax()-range.getMin());
            double w=lerp(weight(v,base.b),z,alpha);
            var skin=new Skin(Skin.Kind.WEIGHTED,List.of(new Influence(base.a,1-w),new Influence(base.b,w)),EV);
            vertices.add(new Vertex(v.position(),v.normal(),v.uvSets(),v.color(),skin,EV));
        }
        return new Mesh(base.mesh.rig(),vertices,base.mesh.faces(),EV);
    }

    private static double weight(Vertex v,String id) {
        return v.skin().influences().stream().filter(i->id.equals(i.jointId())).mapToDouble(Influence::weight).sum();
    }

    // Keep the original topology for paired material probes.
    ReferenceRigFitter.FittedArtifact mixed(double alpha) {
        var mesh=fit.fittedMesh();
        var vertices=new ArrayList<>(mesh.vertices());
        for (var r:runs) if (r.method.equals("current")) {
            var axis=center(r.mesh,r.b).subtract(center(r.mesh,r.a)).normalized();
            var patch=blend(r,axis,alpha,Set.of());
            var ids=Set.of(r.a,r.b);
            int k=0;
            for (var face:mesh.faces()) if (ids.contains(face.ownerJoint().value().orElseThrow()))
                for (int i:face.indices()) {
                    var v=patch.vertices().get(k++);
                    if (!v.position().equals(vertices.get(i).position())) throw new AssertionError("material order");
                    vertices.set(i,v);
                }
        }
        return PivotSelection.withMesh(fit,new Mesh(mesh.rig(),vertices,mesh.faces(),mesh.evidence()));
    }

    // Defaults to the midpoint/full-width trial unless optimize() was requested.
    ReferenceRigFitter.FittedArtifact assembled() {
        return assemble(replacement,replaced);
    }

    private ReferenceRigFitter.FittedArtifact assemble(List<Mesh> replacement,Set<String> replaced) {
        var vertices=new ArrayList<Vertex>();
        var faces=new ArrayList<Face>();
        var pieces=new ArrayList<>(replacement);
        pieces.add(fit.fittedMesh());
        for (var piece:pieces) {
            var remap=new HashMap<Integer,Integer>();
            for (var face:piece.faces()) {
                if (piece==fit.fittedMesh() && replaced.contains(face.ownerJoint().value().orElse(""))) continue;
                var indices=new ArrayList<Integer>();
                for (int i:face.indices()) {
                    indices.add(remap.computeIfAbsent(i,k->{
                        vertices.add(piece.vertices().get(k));
                        return vertices.size()-1;
                    }));
                }
                faces.add(new Face(indices,face.ownerJoint(),face.material(),face.textureLayer(),face.evidence()));
            }
        }
        var mesh=new Mesh(fit.fittedRig(),vertices,faces,EV);
        double bind=CpuSkinner.deform(mesh,Pose.bind(mesh.rig())).maxDisplacement();
        long uvs=mesh.vertices().stream().filter(v->v.uvSets().value().isPresent()).count();
        if (bind>1e-6) throw new AssertionError("bind deformation");
        System.out.printf(Locale.ROOT,"ASSEMBLED %s groups=%d faces=%d uv=%d/%d bind=%.9f%n",
            label,replacement.size(),faces.size(),uvs,vertices.size(),bind);
        return PivotSelection.withMesh(fit,mesh);
    }

    private static Mesh subset(Mesh mesh,Set<String> owners) {
        var vertices=new ArrayList<Vertex>();
        var faces=new ArrayList<Face>();
        for (var f:mesh.faces()) if (owners.contains(f.ownerJoint().value().orElse(""))) {
            var ids=new ArrayList<Integer>();
            for (int i:f.indices()) { ids.add(vertices.size()); vertices.add(mesh.vertices().get(i)); }
            faces.add(new Face(ids,f.ownerJoint(),f.material(),f.textureLayer(),f.evidence()));
        }
        return new Mesh(mesh.rig(),vertices,faces,EV);
    }

    private static Vec3 center(Mesh mesh,String id) {
        Vec3 sum=Vec3.ZERO;
        int n=0;
        for (var f:mesh.faces()) if (id.equals(f.ownerJoint().value().orElse("")))
            for (int i:f.indices()) { sum=sum.add(mesh.vertices().get(i).position()); n++; }
        return n==0?null:sum.scale(1.0/n);
    }

    private static double area(Mesh mesh) {
        double total=0;
        for (var face:mesh.faces()) {
            var ids=face.indices();
            var a=mesh.vertices().get(ids.get(0)).position();
            for (int k=2;k<ids.size();k++) {
                var b=mesh.vertices().get(ids.get(k-1)).position();
                var c=mesh.vertices().get(ids.get(k)).position();
                total+=b.subtract(a).cross(c.subtract(a)).length()/2;
            }
        }
        return total;
    }

    private static double lerp(double a,double b,double t) { return a+(b-a)*t; }
    private static Vertex interpolate(Vertex a,Vertex b,double t) {
        var pos=a.position().add(b.position().subtract(a.position()).scale(t));
        var uv=a.uvSets();
        var normal=a.normal();
        var color=a.color();
        if (uv.state()!=b.uvSets().state() || normal.state()!=b.normal().state() || color.state()!=b.color().state())
            throw new IllegalArgumentException("inconsistent attributes");
        if (uv.value().isPresent()) {
            var x=uv.value().get(); var y=b.uvSets().value().orElseThrow();
            if (x.size()!=y.size()) throw new IllegalArgumentException("UV count");
            var out=new ArrayList<Uv>();
            for (int i=0;i<x.size();i++) out.add(new Uv(lerp(x.get(i).u(),y.get(i).u(),t),lerp(x.get(i).v(),y.get(i).v(),t)));
            uv=Evidence.Observation.present(List.copyOf(out),EV);
        }
        if (normal.value().isPresent()) {
            var n=normal.value().get().scale(1-t).add(b.normal().value().orElseThrow().scale(t));
            normal=Evidence.Observation.present(n.normalized(),EV);
        }
        if (color.value().isPresent()) {
            var x=color.value().get(); var y=b.color().value().orElseThrow();
            color=Evidence.Observation.present(new Color(lerp(x.r(),y.r(),t),lerp(x.g(),y.g(),t),
                lerp(x.b(),y.b(),t),lerp(x.a(),y.a(),t)),EV);
        }
        return new Vertex(pos,normal,uv,color,a.skin(),EV);
    }

    private static Mesh split(Mesh raw,Rig rig,Vec3 axis,double min,double length,double cut,double width,String a,String b) {
        var vertices=new ArrayList<Vertex>();
        var faces=new ArrayList<Face>();
        double plane=min+length*cut;
        for (var f:raw.faces()) {
            var poly=f.indices().stream().map(raw.vertices()::get).toList();
            boolean coplanar=poly.stream().allMatch(v->Math.abs(v.position().dot(axis)-plane)<1e-9);
            for (int side:new int[]{-1,1}) {
                if (coplanar && side==1) continue;
                var clipped=new ArrayList<Vertex>();
                var prev=poly.get(poly.size()-1);
                for (var v:poly) {
                    double x=side*(prev.position().dot(axis)-plane),y=side*(v.position().dot(axis)-plane);
                    if ((x>1e-9 && y< -1e-9) || (x< -1e-9 && y>1e-9)) clipped.add(interpolate(prev,v,x/(x-y)));
                    if (y>=-1e-9) clipped.add(v);
                    prev=v;
                }
                if (clipped.size()<3) continue;
                var ids=new ArrayList<Integer>();
                for (var v:clipped) {
                    double z=(v.position().dot(axis)-min)/length;
                    double w=width==0?(side>0?1:0):Math.min(1,Math.max(0,.5+(z-cut)/width));
                    var skin=new Skin(Skin.Kind.WEIGHTED,List.of(new Influence(a,1-w),new Influence(b,w)),EV);
                    ids.add(vertices.size());
                    vertices.add(new Vertex(v.position(),v.normal(),v.uvSets(),v.color(),skin,EV));
                }
                faces.add(new Face(ids,Evidence.Observation.present(side<0?a:b,EV),f.material(),f.textureLayer(),EV));
            }
        }
        return new Mesh(rig,vertices,faces,EV);
    }

    private record Pair(int i,int j,double length) {}
    private static final class Run {
        final Mesh mesh;
        final String a,b,method;
        final List<Pair> seams=new ArrayList<>(),edges=new ArrayList<>();
        double gap,stretch,response;
        int frames;
        Run(String a,String b,String method,Mesh mesh) {
            this.a=a; this.b=b; this.method=method; this.mesh=mesh;
            var points=mesh.vertices();
            var owners=new String[points.size()];
            for (var f:mesh.faces()) {
                var ids=f.indices();
                for (int k=0;k<ids.size();k++) {
                    int i=ids.get(k),j=ids.get((k+1)%ids.size());
                    owners[i]=f.ownerJoint().value().orElseThrow();
                    double length=points.get(i).position().subtract(points.get(j).position()).length();
                    if (length>1e-7) edges.add(new Pair(i,j,length));
                }
            }
            for (int i=0;i<points.size();i++) {
                var p=points.get(i);
                double w=p.skin().influences().stream().filter(inf->b.equals(inf.jointId())).mapToDouble(Influence::weight).sum();
                var r=p.position().subtract(mesh.rig().modelBind().get(b).translation());
                response+=w*w*r.dot(r);
                for (int j=0;j<i;j++) if (!owners[i].equals(owners[j]) &&
                    p.position().subtract(points.get(j).position()).length()<1e-7) seams.add(new Pair(i,j,0));
            }
            response=2*Math.sin(Math.PI/12)*Math.sqrt(2*response/(3*points.size()));
        }
        void sample(Pose pose) {
            var vertices=CpuSkinner.deform(mesh,pose).vertices();
            for (var p:seams) gap=Math.max(gap,vertices.get(p.i).position().subtract(vertices.get(p.j).position()).length());
            for (var p:edges) stretch=Math.max(stretch,Math.abs(
                vertices.get(p.i).position().subtract(vertices.get(p.j).position()).length()/p.length-1));
            frames++;
        }
    }
    void sample(Pose source) {
        Pose pose=MotionQualityReport.transfer(fit,source);
        for (var run:runs) run.sample(pose);
    }
    void report() {
        for (var r:runs) System.out.printf(Locale.ROOT,
            "PATCH %s %s %s %s frames=%d seams=%d gap=%.6f edge=%.6f rms=%.6f%n",label,r.a,r.b,r.method,
            r.frames,r.seams.size(),r.seams.isEmpty()?Double.NaN:r.gap,r.stretch,r.response);
    }
}
