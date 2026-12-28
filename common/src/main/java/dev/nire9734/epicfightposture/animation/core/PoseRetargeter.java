package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** Single sample, canonical absolute-local input/output. No time, clip, movement or renderer contract. */
public final class PoseRetargeter {
    private PoseRetargeter() {}
    private static final double EPS=1e-8;
    public enum Status { SUCCESS, PENDING, REJECTED }
    /** World-space transport for a virtual joint; two independently observed bind frames. */
    public record VirtualBasis(String sourceId,String targetId,Vec3 sourceTangent,Vec3 targetTangent,
                               Quaternion sourceFrame,Quaternion targetFrame,List<Integer> faceIndices,String owner) {
        public VirtualBasis { faceIndices=List.copyOf(faceIndices); }
        Quaternion transport(){return targetFrame.multiply(sourceFrame.inverse());}
    }
    private record Anchor(String sourceParent,String sourceChild,String targetParent,String targetChild,
                          Vec3 sourceBind,Vec3 targetBind) {}
    public static final class Plan {
        private final Rig source,target;
        private final Map<String,String> mapping,reverse;
        private final Set<String> passive;
        private final Map<String,VirtualBasis> bases;
        private final List<Anchor> anchors;
        private final Map<String,String> root;
        private final Map<String,Double> sourceSpan,targetSpan;
        private final boolean identity;
        private final AffineBindMotion affineSource;
        private Plan(Rig s,Rig t,Map<String,String> m,Set<String> passive,Map<String,VirtualBasis> bases,
                     List<Anchor> anchors,Map<String,String> root,Map<String,Double> ss,Map<String,Double> ts,boolean identity,AffineBindMotion affineSource) {
            source=s;target=t;mapping=Map.copyOf(m);this.passive=Set.copyOf(passive);this.bases=Map.copyOf(bases);
            this.anchors=List.copyOf(anchors);this.root=Map.copyOf(root);sourceSpan=Map.copyOf(ss);targetSpan=Map.copyOf(ts);
            this.identity=identity;this.affineSource=affineSource;
            Map<String,String> rev=new HashMap<>();m.forEach((a,b)->rev.put(b,a));reverse=Map.copyOf(rev);
        }
        public Rig source(){return source;} public Rig target(){return target;}
        public Map<String,String> mapping(){return mapping;}
        public Map<String,VirtualBasis> virtualBases(){return bases;}
        public Set<String> passiveSource(){return passive;}
        public boolean usesAffineSource(){return affineSource!=null;}
    }
    public record Preparation(Status status,Optional<Plan> plan,String reason) {}
    /** Angles in radians, lengths in canonical blocks, normalized position RMS is dimensionless.
     * Direction metrics exclude zero length anchors; position uses per-component bind chord sum. */
    public record Metrics(int directionSamples,int positionSamples,double meanDirectionError,
                          double meanTransportedDirectionError,double normalizedPositionRms,
                          double maxTargetSegmentDrift,double maxRotationCorrection,
                          int translatedSourceJoints,double maxSourceSegmentDrift) {}
    public record Output(Status status,Optional<Pose> pose,Optional<Metrics> metrics,String reason) {}
    public record Continuity(double maxModelTranslation,double maxModelRotation,double maxLocalRotation) {}
    private static final class Stop extends RuntimeException {
        final Status status;
        Stop(Status status,String reason){super(reason);this.status=status;}
    }
    private static void require(boolean b,Status status,String reason){if(!b)throw new Stop(status,reason);}
    private static void pending(boolean b,String reason){require(b,Status.PENDING,reason);}
    private static void valid(boolean b,String reason){require(b,Status.REJECTED,reason);}
    private static Vec3 point(Rig r,String id){return r.modelBind().get(id).translation();}
    private static Vec3 point(Pose p,String id){return p.model().get(id).translation();}
    private static String parent(Rig r,String id){return r.byId().get(id).parentId().orElse(null);}
    private static boolean near(Vec3 a,Vec3 b){return a.subtract(b).length()<=EPS*Math.max(1,Math.max(a.length(),b.length()));}
    private static boolean near(AffineTransform a,AffineTransform b){
        return near(a.columnX(),b.columnX())&&near(a.columnY(),b.columnY())&&near(a.columnZ(),b.columnZ())&&near(a.translation(),b.translation());
    }
    private static boolean nearRotation(Quaternion a,Quaternion b){return near(a.rotationMatrix(),b.rotationMatrix());}
    private static double angle(Quaternion a,Quaternion b){
        Quaternion q=a.inverse().multiply(b);
        return 2*Math.atan2(new Vec3(q.x(),q.y(),q.z()).length(),Math.abs(q.w()));
    }
    private static double directionAngle(Vec3 a,Vec3 b){
        Vec3 x=a.normalized(),y=b.normalized();
        return Math.atan2(x.cross(y).length(),x.dot(y));
    }
    private static Trs uniform(AffineTransform m){
        Trs t=Trs.fromMatrix(m);Vec3 s=t.scale();
        pending(s.x()>0&&s.y()>0&&s.z()>0&&Math.abs(s.x()-s.y())<=EPS*s.x()&&Math.abs(s.x()-s.z())<=EPS*s.x(),
                "nonuniform/reflected scale not certified");
        return t;
    }
    private static Quaternion rotation(AffineTransform m){return uniform(m).rotation();}
    private static Quaternion swing(Vec3 from,Vec3 to){
        Vec3 a=from.normalized(),b=to.normalized(),axis=a.cross(b);
        double d=a.dot(b);
        if(axis.length()<=EPS){
            pending(d>0,"antiparallel direction has no unique swing axis");
            return Quaternion.IDENTITY;
        }
        return Quaternion.axisAngle(axis,Math.atan2(axis.length(),d));
    }
    private static String nearest(Rig r,String id,Set<String> mapped){
        for(String p=parent(r,id);p!=null;p=parent(r,p))if(mapped.contains(p))return p;
        return null;
    }
    private static void add(Map<String,String> m,String a,String b){
        String previous=m.putIfAbsent(a,b);valid(previous==null||previous.equals(b),"contradictory binding");
    }

    /** Reuse F4's validation with this action's demands, then check the common rig still represents
     * the same physical insertions. Explicit passive IDs must remain at bind in each sample. */
    public static Preparation prepare(RigAugmenter.Request request,RigAugmenter.Result common,Set<String> passiveSource){
        try {return new Preparation(Status.SUCCESS,Optional.of(build(request,common,Set.copyOf(passiveSource),false,false)),"single-sample plan, not clip admission");}
        catch(Stop s){return new Preparation(s.status,Optional.empty(),s.getMessage());}
        catch(IllegalArgumentException|ArithmeticException e){return new Preparation(Status.REJECTED,Optional.empty(),String.valueOf(e.getMessage()));}
    }
    /** Explicit native bind-post geometry audit only. Existing F5 and F6 callers
     * keep strict preparation; no runtime or clip-admission authority is supplied here. */
    public static Preparation prepareBindPostAffine(RigAugmenter.Request request,RigAugmenter.Result common,Set<String> passiveSource){
        var strict=prepare(request,common,passiveSource);
        if(strict.status()==Status.SUCCESS)return strict;
        try {
            if(!request.source().provider().equals("epicfight"))throw new IllegalArgumentException("affine source requires captured EF bind");
            return new Preparation(Status.SUCCESS,Optional.of(build(request,common,Set.copyOf(passiveSource),true,false)),"bounded source affine bind-post geometry only");
        }catch(Stop s){return new Preparation(s.status,Optional.empty(),s.getMessage());}
        catch(IllegalArgumentException|ArithmeticException e){return new Preparation(Status.REJECTED,Optional.empty(),String.valueOf(e.getMessage()));}
    }
    /** Explicit measured near-similarity source motion, for read-only diagnostics
     * only. Full source affine FK stays authoritative; every sample must satisfy
     * both local and accumulated world distortion budgets. Not a clip contract. */
    public static Preparation prepareMeasuredBindPostAffine(RigAugmenter.Request request,RigAugmenter.Result common,Set<String> passiveSource){
        try {
            if(!request.source().provider().equals("epicfight"))throw new IllegalArgumentException("measured affine source requires captured EF bind");
            return new Preparation(Status.SUCCESS,Optional.of(build(request,common,Set.copyOf(passiveSource),true,true)),"measured source affine motion diagnostic only");
        }catch(Stop s){return new Preparation(s.status,Optional.empty(),s.getMessage());}
        catch(IllegalArgumentException|ArithmeticException e){return new Preparation(Status.REJECTED,Optional.empty(),String.valueOf(e.getMessage()));}
    }
    private static Plan build(RigAugmenter.Request req,RigAugmenter.Result common,Set<String> passive,boolean affine,boolean measuredMotion){
        pending(common.status()==RigAugmenter.Status.SUCCESS,"common rig unresolved");
        ModelSnapshot raw=common.original();Rig s=req.source().rig(),t=common.rig().orElseThrow(),original=raw.rig();
        pending(req.source().sourceFrame().value().isPresent()&&raw.sourceFrame().value().isPresent(),"unknown coordinate frame");
        var single=RigAugmenter.augment(raw,List.of(req));
        require(single.status()==RigAugmenter.Status.SUCCESS,single.status()==RigAugmenter.Status.REJECTED?Status.REJECTED:Status.PENDING,"request: "+single.reason());
        Map<String,RigAugmenter.Virtual> virtuals=new HashMap<>();
        for(var v:common.virtuals()){
            pending(!v.terminal(),"terminal virtual orientation contract unresolved");
            valid(virtuals.putIfAbsent(v.id(),v)==null&&t.byId().containsKey(v.id())&&!original.byId().containsKey(v.id()),"invalid virtual ID");
            valid(original.byId().containsKey(v.parent())&&original.byId().containsKey(v.child())
                    &&Objects.equals(parent(original,v.child()),v.parent()),"invalid original virtual edge");
            valid(v.fraction()>0&&v.fraction()<1&&near(v.position(),point(original,v.parent()).add(point(original,v.child()).subtract(point(original,v.parent())).scale(v.fraction())))
                    &&near(v.position(),point(t,v.id())),"virtual position mismatch");
            var w=SegmentGeometry.witness(raw,v.parent(),v.child(),v.position());
            pending(w.isPresent()&&w.get().owner().equals(v.geometryOwner())&&w.get().faces().equals(v.faceIndices()),"virtual geometry witness unresolved");
        }
        Set<String> all=new HashSet<>(original.byId().keySet());all.addAll(virtuals.keySet());
        valid(all.equals(t.byId().keySet()),"expanded joint set mismatch");
        for(var old:original.joints()){
            var joint=t.byId().get(old.id());
            valid(joint.name().equals(old.name())&&joint.role()==old.role()&&joint.evidence().equals(old.evidence())
                    &&near(original.modelBind().get(old.id()),t.modelBind().get(old.id())),"original bind changed");
            String p=parent(t,old.id());double last=1;
            while(p!=null&&virtuals.containsKey(p)){
                var v=virtuals.get(p);
                valid(v.child().equals(old.id())&&Objects.equals(v.parent(),old.parentId().orElse(null))&&v.fraction()<last,"invalid virtual chain");
                last=v.fraction();p=parent(t,p);
            }
            valid(Objects.equals(p,old.parentId().orElse(null)),"original hierarchy changed");
        }
        for(var v:virtuals.values()){
            valid(t.byId().get(v.id()).evidence().origin()==Evidence.Origin.VIRTUAL,"virtual provenance mismatch");
            String p=parent(t,v.id());valid(p!=null&&(p.equals(v.parent())||virtuals.containsKey(p)),"orphan virtual");
            valid(t.children().get(v.id()).size()==1,"virtual branches unsupported");
        }
        Map<String,String> m=new LinkedHashMap<>();
        for(var pair:req.match().mapping())add(m,pair.sourceId(),pair.targetId());
        var chosen=common.bindings().stream().filter(b->b.action()==req.action()&&b.candidate().equals(req.candidate())).toList();
        valid(chosen.size()==single.bindings().size(),"common action binding count mismatch");
        for(var b:single.bindings()){
            var matches=chosen.stream().filter(c->c.sourceId().equals(b.sourceId())&&c.slot().equals(b.slot())).toList();
            valid(matches.size()==1,"common action binding missing or duplicate");
            String id=matches.get(0).targetId();
            valid(t.byId().containsKey(id),"invalid common target");
            if(original.byId().containsKey(b.targetId()))valid(id.equals(b.targetId()),"changed original correspondence");
            else {
                var expected=single.virtuals().stream().filter(v->v.id().equals(b.targetId())).findFirst().orElseThrow();
                var actual=virtuals.get(id);
                valid(actual!=null&&actual.parent().equals(expected.parent())&&actual.child().equals(expected.child())
                        &&Math.abs(actual.fraction()-expected.fraction())<=EPS&&near(actual.position(),expected.position()),"changed virtual correspondence");
            }
            add(m,b.sourceId(),id);
        }
        valid(new HashSet<>(m.values()).size()==m.size(),"non-injective mapping");
        pending(!m.isEmpty(),"no mapped joints");
        valid(Collections.disjoint(passive,m.keySet())&&s.byId().keySet().containsAll(passive),"invalid passive source set");
        Set<String> omitted=new HashSet<>(s.byId().keySet());omitted.removeAll(m.keySet());
        pending(omitted.equals(passive),"unmapped source requires explicit passive proof");
        for(var n:req.match().targetNodes())if(!m.containsValue(n.id()))
            pending(n.state()==RigMatch.State.TARGET_ONLY||n.state()==RigMatch.State.MANAGEMENT_ROOT,"ambiguous or unknown target cannot be assumed passive");
        for(var n:req.match().sourceNodes())if(passive.contains(n.id()))
            pending(n.state()==RigMatch.State.SOURCE_ONLY||n.state()==RigMatch.State.MANAGEMENT_ROOT,"ambiguous or unknown source cannot be omitted");
        for(var pair:m.entrySet()){
            pending(s.byId().get(pair.getKey()).evidence().origin()!=Evidence.Origin.UNKNOWN
                    &&t.byId().get(pair.getValue()).evidence().origin()!=Evidence.Origin.UNKNOWN,"unknown bind basis");
            pending(s.byId().get(pair.getKey()).role()!=Rig.Role.UNKNOWN&&t.byId().get(pair.getValue()).role()!=Rig.Role.UNKNOWN,"unknown mapped role");
        }
        // Initial finite scope: positive uniform static scales, no shear/reflection.
        AffineBindMotion affineSource=null;
        if(affine){
            pending(virtuals.isEmpty(),"affine source virtual orientation contract unresolved");
            affineSource=new AffineBindMotion(s,measuredMotion);
        }else for(var j:s.joints()){uniform(j.localBind());uniform(s.modelBind().get(j.id()));}
        for(var j:t.joints()){
            pending(j.evidence().origin()!=Evidence.Origin.UNKNOWN,"unknown target bind");
            uniform(j.localBind());uniform(t.modelBind().get(j.id()));
        }
        Set<String> targetIds=new HashSet<>(m.values());List<Anchor> anchors=new ArrayList<>();
        Map<String,String> roots=new HashMap<>();Map<String,Double> ss=new HashMap<>(),ts=new HashMap<>();
        for(String id:s.parentFirst())if(m.containsKey(id)){
            String p=nearest(s,id,m.keySet()),q=nearest(t,m.get(id),targetIds);
            pending(Objects.equals(p==null?null:m.get(p),q),"mapped ancestor mismatch");
            if(p==null){roots.put(id,id);ss.put(id,0.0);ts.put(id,0.0);}
            else {
                String root=roots.get(p);roots.put(id,root);
                Vec3 u=point(s,id).subtract(point(s,p)),v=point(t,m.get(id)).subtract(point(t,q));
                anchors.add(new Anchor(p,id,q,m.get(id),u,v));
                ss.put(root,Vec3.finite(ss.get(root)+u.length()));ts.put(root,Vec3.finite(ts.get(root)+v.length()));
            }
        }
        Map<String,VirtualBasis> bases=new LinkedHashMap<>();
        for(var e:m.entrySet())if(virtuals.containsKey(e.getValue())){
            var v=virtuals.get(e.getValue());
            var distal=anchors.stream().filter(a->a.sourceParent().equals(e.getKey())).toList();
            pending(distal.size()==1,"virtual source distal axis not unique");
            bases.put(e.getKey(),basis(s,raw,e.getKey(),v,distal.get(0).sourceBind()));
        }
        boolean identity=!measuredMotion&&s.joints().equals(t.joints())&&m.size()==s.joints().size()
                &&m.entrySet().stream().allMatch(e->e.getKey().equals(e.getValue()));
        return new Plan(s,t,m,passive,bases,anchors,roots,ss,ts,identity,affineSource);
    }

    /** Only transport consistent with authored source axes, the observed target owner basis,
     * edge tangent and an actual supporting face normal. Multiple inequivalent transports are unresolved. */
    private static VirtualBasis basis(Rig s,ModelSnapshot raw,String sid,RigAugmenter.Virtual v,Vec3 sourceDirection){
        pending(sourceDirection.length()>EPS,"zero virtual source direction");
        Rig r=raw.rig();
        pending(s.byId().get(sid).evidence().origin()==Evidence.Origin.AUTHORED
                &&r.byId().get(v.geometryOwner()).evidence().origin()==Evidence.Origin.AUTHORED,"virtual reference axes not authored");
        Vec3 u=sourceDirection.normalized(),w=point(r,v.child()).subtract(point(r,v.parent())).normalized();
        AffineTransform sr=rotation(s.modelBind().get(sid)).rotationMatrix(),tr=rotation(r.modelBind().get(v.geometryOwner())).rotationMatrix();
        Vec3[] sa={sr.columnX(),sr.columnY(),sr.columnZ()},ta={tr.columnX(),tr.columnY(),tr.columnZ()};
        Mesh mesh=raw.mesh().value().orElseThrow();List<Vec3> normals=new ArrayList<>();
        for(int index:v.faceIndices()){
            var f=mesh.faces().get(index);Vec3 p=mesh.vertices().get(f.indices().get(0)).position();
            for(int i=1;i+1<f.indices().size();i++){
                Vec3 n=mesh.vertices().get(f.indices().get(i)).position().subtract(p)
                        .cross(mesh.vertices().get(f.indices().get(i+1)).position().subtract(p));
                if(n.length()>EPS*EPS){normals.add(n.normalized());break;}
            }
        }
        VirtualBasis answer=null;
        for(int i=0;i<3;i++){
            Vec3 y=sa[i].subtract(u.scale(sa[i].dot(u))),z=ta[i].subtract(w.scale(ta[i].dot(w)));
            if(y.length()<=EPS||z.length()<=EPS)continue;
            y=y.normalized();z=z.normalized();final Vec3 ref=z;
            if(normals.stream().noneMatch(n->Math.abs(n.dot(ref))>=1-EPS))continue;
            Quaternion a=Quaternion.fromBasis(u,y,u.cross(y)),b=Quaternion.fromBasis(w,z,w.cross(z));
            VirtualBasis next=new VirtualBasis(sid,v.id(),u,w,a,b,v.faceIndices(),v.geometryOwner());
            pending(answer==null||nearRotation(answer.transport(),next.transport()),"ambiguous virtual transverse basis");
            if(answer==null)answer=next;
        }
        pending(answer!=null,"no geometry-supported virtual transverse axis");
        return answer;
    }

    /** UNKNOWN is deliberately fail-closed for nonidentity moving roots.
     * Both comparison policies are geometry witnesses, never movement authority. */
    public enum RootPolicy { UNKNOWN, LEGACY_CHORD_DIAGNOSTIC, BODY_FRAME_DIAGNOSTIC }
    public record BodyFrame(Vec3 center,Vec3 extent,double diagonal,int jointCount) {}
    public record RootComparison(String sourceRoot,String targetRoot,BodyFrame sourceBody,BodyFrame targetBody,
                                 double legacyScale,double bodyScale) {}
    /** Canonical non-root pivot envelope, NOT mesh dimensions or evidence of
     * anatomical equivalence. Management and component root offsets are excluded. */
    private static BodyFrame bodyFrame(Rig rig){
        double minX=Double.POSITIVE_INFINITY,minY=minX,minZ=minX,maxX=-minX,maxY=maxX,maxZ=maxX;
        int count=0;
        for(var j:rig.joints()){
            if(j.parentId().isEmpty()||j.role()!=Rig.Role.JOINT)continue;
            pending(j.evidence().origin()==Evidence.Origin.AUTHORED,"non-authored body pivot");
            Vec3 v=point(rig,j.id());count++;
            minX=Math.min(minX,v.x());minY=Math.min(minY,v.y());minZ=Math.min(minZ,v.z());
            maxX=Math.max(maxX,v.x());maxY=Math.max(maxY,v.y());maxZ=Math.max(maxZ,v.z());
        }
        pending(count>=2,"body extent not observed");
        Vec3 min=new Vec3(minX,minY,minZ),max=new Vec3(maxX,maxY,maxZ),extent=max.subtract(min);
        pending(extent.length()>EPS,"degenerate body extent");
        return new BodyFrame(min.add(extent.scale(.5)),extent,extent.length(),count);
    }
    public static Optional<RootComparison> rootComparison(Plan p){
        try{
            var roots=p.root.entrySet().stream().filter(e->e.getKey().equals(e.getValue())).toList();
            pending(roots.size()==1&&p.source.roots().size()==1&&p.target.roots().size()==1,"multiple motion components");
            String s=roots.get(0).getKey(),t=p.mapping.get(s);
            pending(p.source.roots().contains(s)&&p.target.roots().contains(t),"mapped root is not component root");
            BodyFrame sb=bodyFrame(p.source),tb=bodyFrame(p.target);
            double sl=p.sourceSpan.get(s),tl=p.targetSpan.get(s);
            pending(sl>EPS&&tl>EPS,"legacy chord scale unresolved");
            return Optional.of(new RootComparison(s,t,sb,tb,Vec3.finite(tl/sl),Vec3.finite(tb.diagonal()/sb.diagonal())));
        }catch(Stop|IllegalArgumentException|ArithmeticException e){return Optional.empty();}
    }
    /** Body reference carried by the full observed root transform; not a center of mass. */
    public static Vec3 carriedBodyCenter(Pose pose,String root,BodyFrame body){
        return pose.model().get(root).multiply(pose.rig().inverseModelBind().get(root)).transformPoint(body.center());
    }
    public static Output transform(Plan plan,Pose source){return transform(plan,source,RootPolicy.UNKNOWN);}
    public static Output transform(Plan plan,Pose source,RootPolicy policy){
        try{return solve(plan,source,Objects.requireNonNull(policy));}
        catch(Stop s){return new Output(s.status,Optional.empty(),Optional.empty(),s.getMessage());}
        catch(IllegalArgumentException|ArithmeticException e){return new Output(Status.REJECTED,Optional.empty(),Optional.empty(),String.valueOf(e.getMessage()));}
    }
    private static Output solve(Plan p,Pose source,RootPolicy policy){
        valid(source.rig()==p.source,"pose is not bound to plan source");
        int translated=0;
        boolean bind=true;
        double sourceDrift=0;
        for(var j:p.source.joints()){
            AffineTransform local=source.local().get(j.id());
            if(p.affineSource==null){
                Trs a=uniform(j.localBind()),b=uniform(local);
                pending(near(a.scale(),b.scale()),"animated scale not certified");
                uniform(source.model().get(j.id()));
            }else p.affineSource.delta(source,j.id());
            if(!near(j.localBind().translation(),local.translation()))translated++;
            if(!near(local,j.localBind()))bind=false;
            if(p.passive.contains(j.id()))pending(near(local,j.localBind()),"unmapped source has pose action: "+j.id());
            String parent=parent(p.source,j.id());
            if(parent!=null)sourceDrift=Math.max(sourceDrift,Math.abs(point(source,j.id()).subtract(point(source,parent)).length()
                    -point(p.source,j.id()).subtract(point(p.source,parent)).length()));
        }
        Map<String,Quaternion> sourceDelta=new HashMap<>(),targetDelta=new HashMap<>(),desired=new HashMap<>();
        Map<String,Quaternion> inheritedSource=new HashMap<>(),inheritedTarget=new HashMap<>();
        for(String id:p.source.parentFirst())if(p.mapping.containsKey(id)){
            String t=p.mapping.get(id);
            Quaternion delta=p.affineSource==null?rotation(source.model().get(id)).multiply(rotation(p.source.modelBind().get(id)).inverse()):p.affineSource.delta(source,id);
            sourceDelta.put(id,delta);
            Quaternion td=delta;
            if(p.bases.containsKey(id)){
                String prev=nearest(p.source,id,p.mapping.keySet());pending(prev!=null,"virtual has no mapped ancestor");
                Quaternion sd=sourceDelta.get(prev),inherit=targetDelta.get(prev);
                inheritedSource.put(id,sd);inheritedTarget.put(id,inherit);
                // Transport only the virtual joint's own relative model delta. Inherited source
                // rotation is already represented by the mapped ancestor, and must not be conjugated twice.
                td=inherit.multiply(transport(p,id,sd.inverse().multiply(delta)));
            }
            targetDelta.put(id,td);
            desired.put(t,td.multiply(rotation(p.target.modelBind().get(t))));
        }
        Map<Anchor,Vec3> directions=new LinkedHashMap<>();
        Map<String,List<Anchor>> byParent=new HashMap<>();
        for(Anchor a:p.anchors){
            if(a.sourceBind().length()<=EPS||a.targetBind().length()<=EPS)continue;
            Vec3 live=point(source,a.sourceChild()).subtract(point(source,a.sourceParent()));
            pending(live.length()>EPS,"posed anchor direction collapsed");
            if(p.identity){directions.put(a,live.normalized());continue;}
            Quaternion delta=sourceDelta.get(a.sourceParent());
            // Source FK may differ from parent-only prediction, e.g. translated child or skipped chain.
            Quaternion fix=swing(delta.rotate(a.sourceBind()),live);
            String sid=a.sourceParent();Quaternion corrected=fix.multiply(delta);
            if(p.bases.containsKey(sid)){
                Quaternion sd=inheritedSource.get(sid),td=inheritedTarget.get(sid);
                corrected=td.multiply(transport(p,sid,sd.inverse().multiply(corrected)));
            }
            directions.put(a,corrected.rotate(a.targetBind()).normalized());
            byParent.computeIfAbsent(a.targetParent(),k->new ArrayList<>()).add(a);
        }
        double correction=0;
        // A single rigid orientation per branch, preserving the nominal rotation/twist as far as
        // the selected longest observed chord permits. Other branches are measured, never individually dragged.
        for(var e:byParent.entrySet()){
            Anchor a=e.getValue().stream().sorted(Comparator.<Anchor>comparingDouble(x->-x.targetBind().length())
                    .thenComparing(Anchor::targetChild)).findFirst().orElseThrow();
            String id=e.getKey();Quaternion nominal=desired.get(id);
            Vec3 predicted=nominal.rotate(rotation(p.target.modelBind().get(id)).inverse().rotate(a.targetBind()));
            Quaternion fix=swing(predicted,directions.get(a));
            desired.put(id,fix.multiply(nominal));correction=Math.max(correction,angle(Quaternion.IDENTITY,fix));
        }
        Pose target;
        if(bind)target=Pose.bind(p.target);
        else if(p.identity){target=new Pose(p.target,source.local());correction=0;}
        else {
            Map<String,AffineTransform> local=new LinkedHashMap<>(),model=new LinkedHashMap<>();
            for(String id:p.target.parentFirst()){
                var joint=p.target.byId().get(id);String parent=parent(p.target,id);
                AffineTransform pm=parent==null?AffineTransform.IDENTITY:model.get(parent);
                AffineTransform l=joint.localBind();String sid=p.reverse.get(id);
                if(sid!=null){
                    Trs b=uniform(l);
                    Quaternion q=rotation(pm).inverse().multiply(desired.get(id));
                    Vec3 translation=b.translation();
                    if(p.root.get(sid).equals(sid)){
                        Vec3 delta=point(source,sid).subtract(point(p.source,sid));
                        if(policy==RootPolicy.BODY_FRAME_DIAGNOSTIC){
                            var cmp=rootComparison(p).orElseThrow(()->new Stop(Status.PENDING,"body reference unresolved"));
                            Vec3 bodyDelta=carriedBodyCenter(source,sid,cmp.sourceBody()).subtract(cmp.sourceBody().center());
                            Vec3 desiredCenter=cmp.targetBody().center().add(bodyDelta.scale(cmp.bodyScale()));
                            // Preserve target bind dimensions while accounting for the
                            // rotated offset from its own management origin to body reference.
                            var localCenter=p.target.inverseModelBind().get(id).transformPoint(cmp.targetBody().center());
                            var offset=pm.transformDirection(new Trs(Vec3.ZERO,q,b.scale()).matrix().transformDirection(localCenter));
                            translation=pm.inverse().transformPoint(desiredCenter.subtract(offset));
                        }else if(delta.length()>EPS){
                            pending(policy==RootPolicy.LEGACY_CHORD_DIAGNOSTIC,"root motion responsibility unresolved (model/entity/pair)");
                            double sl=p.sourceSpan.get(sid),tl=p.targetSpan.get(sid);
                            pending(sl>EPS&&tl>EPS,"legacy root translation scale unresolved");
                            translation=pm.inverse().transformPoint(point(p.target,id).add(delta.scale(tl/sl)));
                        }else translation=pm.inverse().transformPoint(point(p.target,id));
                    }
                    l=new Trs(translation,q,b.scale()).matrix();
                }
                local.put(id,l);model.put(id,pm.multiply(l));
            }
            target=new Pose(p.target,local);
            for(String id:p.target.parentFirst())valid(near(target.model().get(id),model.get(id)),"target FK reconstruction drift");
        }
        double drift=0;
        for(var j:p.target.joints()){
            String par=parent(p.target,j.id());
            if(par==null||p.target.byId().get(par).role()==Rig.Role.MANAGEMENT_ROOT)continue;
            double length=point(p.target,j.id()).subtract(point(p.target,par)).length();
            double actual=point(target,j.id()).subtract(point(target,par)).length();
            double change=Math.abs(actual-length);drift=Math.max(drift,change);
            pending(change<=EPS*Math.max(1,length),"target segment length changed: "+j.id());
        }
        double dir=0,transported=0,positions=0;int dc=0,pc=0;
        for(var e:directions.entrySet()){
            Anchor a=e.getKey();Vec3 actual=point(target,a.targetChild()).subtract(point(target,a.targetParent()));
            pending(actual.length()>EPS,"target anchor direction collapsed");
            dir+=directionAngle(point(source,a.sourceChild()).subtract(point(source,a.sourceParent())),actual);
            transported+=directionAngle(e.getValue(),actual);dc++;
        }
        for(String sid:p.source.parentFirst())if(p.mapping.containsKey(sid)){
            String root=p.root.get(sid);double sl=p.sourceSpan.get(root),tl=p.targetSpan.get(root);
            if(sid.equals(root)||sl<=EPS||tl<=EPS)continue;
            Vec3 a=point(source,sid).subtract(point(source,root)).scale(1/sl);
            Vec3 b=point(target,p.mapping.get(sid)).subtract(point(target,p.mapping.get(root))).scale(1/tl);
            double error=a.subtract(b).length();positions=Vec3.finite(positions+error*error);pc++;
        }
        Metrics metrics=new Metrics(dc,pc,dc==0?0:dir/dc,dc==0?0:transported/dc,
                pc==0?0:Math.sqrt(positions/pc),drift,correction,translated,sourceDrift);
        return new Output(Status.SUCCESS,Optional.of(target),Optional.of(metrics),policy==RootPolicy.UNKNOWN?"single pose reconstructed; no visual quality admission":"root-motion diagnostic only; no world/pair motion authority");
    }
    private static Quaternion transport(Plan p,String id,Quaternion delta){
        VirtualBasis b=p.bases.get(id);if(b==null)return delta;
        Quaternion c=b.transport();return c.multiply(delta).multiply(c.inverse());
    }
    /** Pairwise change only; no time or interpolation assumption. */
    public static Continuity continuity(Pose previous,Pose next){
        valid(previous.rig()==next.rig(),"continuity requires the same rig");
        double d=0,r=0,l=0;
        for(String id:previous.rig().parentFirst()){
            d=Math.max(d,point(previous,id).subtract(point(next,id)).length());
            r=Math.max(r,angle(rotation(previous.model().get(id)),rotation(next.model().get(id))));
            l=Math.max(l,angle(rotation(previous.local().get(id)),rotation(next.local().get(id))));
        }
        return new Continuity(d,r,l);
    }
}

