package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** Pure, transactional rig completion. No animation, mesh or runtime mutation. */
public final class RigAugmenter {
    private RigAugmenter() {}
    public enum Action { GUARD_BREAK, EXECUTION, ASSASSINATION }
    public enum Status { SUCCESS, PENDING, CONFLICT, REJECTED }
    public record Required(String sourceId,String slot) {
        public Required { Evidence.requireId(sourceId,"source joint"); Evidence.requireId(slot,"shared slot"); }
    }
    public record Request(Action action,String candidate,ModelSnapshot source,RigMatch match,List<Required> required) {
        public Request {
            Objects.requireNonNull(action); Evidence.requireId(candidate,"candidate");
            Objects.requireNonNull(source); Objects.requireNonNull(match); required=List.copyOf(required);
        }
    }
    public record Binding(Action action,String candidate,String sourceId,String slot,String targetId) {}
    public record Virtual(String id,String parent,String child,double fraction,Vec3 position,String geometryOwner,List<Integer> faceIndices,Optional<Vec3> terminalEnd) {
        public Virtual { faceIndices=List.copyOf(faceIndices);Objects.requireNonNull(terminalEnd); }
        public Virtual(String id,String parent,String child,double fraction,Vec3 position,String geometryOwner,List<Integer> faces){
            this(id,parent,child,fraction,position,geometryOwner,faces,Optional.empty());
        }
        public boolean terminal(){return terminalEnd.isPresent();}
    }
    public record Result(Status status,ModelSnapshot original,Optional<Rig> rig,List<Binding> bindings,
                         List<Virtual> virtuals,String reason) {
        public Result {
            Objects.requireNonNull(status); Objects.requireNonNull(original); Objects.requireNonNull(rig);
            bindings=List.copyOf(bindings); virtuals=List.copyOf(virtuals); Objects.requireNonNull(reason);
            if ((status==Status.SUCCESS)!=rig.isPresent() || (status!=Status.SUCCESS && (!bindings.isEmpty()||!virtuals.isEmpty())))
                throw new IllegalArgumentException("non-atomic result");
        }
    }
    private static final double EPS=1e-8;
    private record Edge(String parent,String child) {}
    private record Location(String existing,Edge edge,double fraction,Vec3 point,SegmentGeometry.Witness witness,Optional<Vec3> terminalEnd) {}
    private record Choice(Request request,Required required,Location location) {}
    private static final class Stop extends RuntimeException {
        final Status status;
        Stop(Status status,String reason) { super(reason); this.status=status; }
    }
    private static void require(boolean ok,Status status,String message) { if(!ok) throw new Stop(status,message); }

    public static Result augment(ModelSnapshot target,List<Request> input) {
        Objects.requireNonNull(target);
        return augment(target,input,false);
    }
    /** Opt-in; requires independently confirmed proximal pairing, not a global hypothesis. */
    public static Result augmentTerminal(ModelSnapshot target,List<Request> input){return augment(target,input,true);}
    private static Result augment(ModelSnapshot target,List<Request> input,boolean terminal){
        try { return compute(target,List.copyOf(input),terminal); }
        catch(Stop s) { return new Result(s.status,target,Optional.empty(),List.of(),List.of(),s.getMessage()); }
        catch(IllegalArgumentException|ArithmeticException e) {
            return new Result(Status.REJECTED,target,Optional.empty(),List.of(),List.of(),String.valueOf(e.getMessage()));
        }
    }
    private static Result compute(ModelSnapshot target,List<Request> input,boolean terminal) {
        require(!input.isEmpty(),Status.PENDING,"no candidate demands");
        List<Request> requests=input.stream().sorted(Comparator.comparing(Request::action).thenComparing(Request::candidate)).toList();
        Set<Action> actions=EnumSet.noneOf(Action.class);
        List<Choice> choices=new ArrayList<>();
        Map<String,Location> slots=new TreeMap<>();
        Rig tr=target.rig();
        for(Request r:requests) {
            require(actions.add(r.action()),Status.CONFLICT,"multiple candidates for action "+r.action());
            Map<String,String> pairs=validate(r,target);
            Map<String,RigMatch.State> states=states(r.match().sourceNodes(),r.source().rig());
            Set<String> used=new HashSet<>();
            for(Required q:r.required().stream().sorted(Comparator.comparing(Required::sourceId).thenComparing(Required::slot)).distinct().toList()) {
                require(used.add(q.sourceId()),Status.CONFLICT,"multiple slots for source joint "+q.sourceId());
                require(states.containsKey(q.sourceId()),Status.REJECTED,"unknown required joint "+q.sourceId());
                Location loc;
                if(states.get(q.sourceId())==RigMatch.State.MATCHED)
                    loc=new Location(pairs.get(q.sourceId()),null,0,null,null,Optional.empty());
                else {
                    require(states.get(q.sourceId())==RigMatch.State.SOURCE_ONLY,Status.PENDING,"unresolved source joint "+q.sourceId()+": "+states.get(q.sourceId()));
                    loc=project(r.source(),target,q.sourceId(),pairs,states,states(r.match().targetNodes(),tr),terminal);
                }
                Location previous=slots.putIfAbsent(q.slot(),loc);
                require(previous==null || equivalent(previous,loc),Status.CONFLICT,"incompatible shared slot "+q.slot());
                choices.add(new Choice(r,q,loc));
            }
        }
        // Canonical representatives, never average two positions. Preserve input rig order.
        List<Location> canonical=new ArrayList<>();
        List<Binding> bindings=new ArrayList<>();
        Map<Location,String> ids=new HashMap<>();
        List<Virtual> virtuals=new ArrayList<>();
        Map<Edge,List<Virtual>> byEdge=new HashMap<>();
        Map<Action,Set<String>> claimed=new EnumMap<>(Action.class);
        for(Choice c:choices) {
            Location l=c.location();
            List<Location> equivalents=canonical.stream().filter(x->equivalent(x,l)).toList();
            require(equivalents.size()<=1,Status.CONFLICT,"non-unique coincident demand");
            Location key=equivalents.isEmpty()?l:equivalents.get(0);
            // Prevent a chain of approximate equivalences from collapsing distinguishable slots.
            require(equivalent(slots.get(c.required().slot()),key),Status.CONFLICT,"non-transitive shared slot");
            if(equivalents.isEmpty()) {
                canonical.add(key);
                String id=key.existing();
                if(id==null) {
                    Edge e=key.edge();
                    id="efpi:virtual:"+e.parent().length()+":"+e.parent()+":"+e.child().length()+":"+e.child()+":"+Double.toHexString(key.fraction());
                    require(!tr.byId().containsKey(id)&&!ids.containsValue(id),Status.CONFLICT,"virtual ID collision");
                    var v=new Virtual(id,e.parent(),e.child(),key.fraction(),key.point(),key.witness().owner(),key.witness().faces(),key.terminalEnd());
                    virtuals.add(v); byEdge.computeIfAbsent(e,k->new ArrayList<>()).add(v);
                }
                ids.put(key,id);
            }
            String id=ids.get(key);
            require(claimed.computeIfAbsent(c.request().action(),k->new HashSet<>()).add(id),Status.CONFLICT,"two required joints collapse in one candidate");
            bindings.add(new Binding(c.request().action(),c.request().candidate(),c.required().sourceId(),c.required().slot(),id));
        }
        List<Rig.Joint> joints=new ArrayList<>();
        Map<String,AffineTransform> expected=new HashMap<>(tr.modelBind());
        for(Rig.Joint original:tr.joints()) {
            List<Virtual> insert=original.parentId().map(p->byEdge.getOrDefault(new Edge(p,original.id()),List.of())).orElse(List.of());
            if(insert.isEmpty()) { joints.add(original); continue; }
            String parent=original.parentId().orElseThrow();
            AffineTransform oldParent=tr.modelBind().get(parent);
            for(Virtual v:insert.stream().sorted(Comparator.comparingDouble(Virtual::fraction)).toList()) {
                AffineTransform global=AffineTransform.fromColumns(oldParent.columnX(),oldParent.columnY(),oldParent.columnZ(),v.position());
                AffineTransform local=expected.get(parent).inverse().multiply(global);
                Evidence ev=new Evidence(Evidence.Origin.VIRTUAL,"efpi:augmentation","projected between "+v.parent()+" and "+v.child()+"; observed geometry "+v.geometryOwner());
                joints.add(new Rig.Joint(v.id(),"",Optional.of(parent),Rig.Role.JOINT,local,
                        Evidence.Observation.present(local.translation(),ev),ev));
                expected.put(v.id(),global); parent=v.id();
            }
            AffineTransform inverse=expected.get(parent).inverse();
            var pivot=original.pivot();
            var moved=new Evidence.Observation<>(pivot.state(),pivot.value().map(p->inverse.transformPoint(oldParent.transformPoint(p))),pivot.evidence());
            joints.add(new Rig.Joint(original.id(),original.name(),Optional.of(parent),original.role(),
                    inverse.multiply(expected.get(original.id())),moved,original.evidence()));
        }
        for(var e:byEdge.entrySet().stream().filter(x->x.getKey().parent().equals(x.getKey().child())).sorted(Comparator.comparing(x->x.getKey().parent())).toList()){
            String owner=e.getKey().parent(),parent=owner;
            AffineTransform basis=tr.modelBind().get(owner);
            for(Virtual v:e.getValue().stream().sorted(Comparator.comparingDouble(Virtual::fraction)).toList()){
                require(v.terminal(),Status.REJECTED,"missing terminal evidence");
                AffineTransform global=AffineTransform.fromColumns(basis.columnX(),basis.columnY(),basis.columnZ(),v.position());
                AffineTransform local=expected.get(parent).inverse().multiply(global);
                Evidence ev=new Evidence(Evidence.Origin.VIRTUAL,"efpi:terminal","observed leaf solid; distal "+v.terminalEnd().orElseThrow());
                joints.add(new Rig.Joint(v.id(),"",Optional.of(parent),Rig.Role.JOINT,local,Evidence.Observation.present(local.translation(),ev),ev));
                expected.put(v.id(),global);parent=v.id();
            }
        }
        Rig expanded=virtuals.isEmpty()?tr:new Rig(joints);
        expected.forEach((id,m)->require(close(m,expanded.modelBind().get(id)),Status.REJECTED,"model bind drift: "+id));
        // Preserve ancestor order for all confirmed and newly required source joints.
        for(Request r:requests) {
            Map<String,String> all=new HashMap<>();
            r.match().mapping().forEach(p->all.put(p.sourceId(),p.targetId()));
            bindings.stream().filter(b->b.action()==r.action()).forEach(b->all.put(b.sourceId(),b.targetId()));
            require(new HashSet<>(all.values()).size()==all.size(),Status.CONFLICT,"non-injective expanded mapping");
            for(String a:all.keySet()) for(String b:all.keySet()) if(!a.equals(b))
                require(ancestor(r.source().rig(),a,b)==ancestor(expanded,all.get(a),all.get(b)),Status.CONFLICT,"expanded hierarchy mismatch");
        }
        return new Result(Status.SUCCESS,target,Optional.of(expanded),bindings,virtuals,"bind verified; not runtime admission");
    }
    private static boolean equivalent(Location a,Location b) {
        if(a.existing()!=null||b.existing()!=null) return a.existing()!=null&&a.existing().equals(b.existing());
        return a.edge().equals(b.edge())&&a.terminalEnd().equals(b.terminalEnd())&&Math.abs(a.fraction()-b.fraction())<=EPS&&a.point().subtract(b.point()).length()<=EPS;
    }
    private static boolean close(AffineTransform a,AffineTransform b) {
        return close(a.columnX(),b.columnX())&&close(a.columnY(),b.columnY())&&close(a.columnZ(),b.columnZ())&&close(a.translation(),b.translation());
    }
    private static boolean close(Vec3 a,Vec3 b) {
        return Math.abs(a.x()-b.x())<=EPS*Math.max(1,Math.abs(a.x()))
            &&Math.abs(a.y()-b.y())<=EPS*Math.max(1,Math.abs(a.y()))
            &&Math.abs(a.z()-b.z())<=EPS*Math.max(1,Math.abs(a.z()));
    }
    private static Map<String,RigMatch.State> states(List<RigMatch.Node> nodes,Rig rig) {
        Map<String,RigMatch.State> out=new HashMap<>();
        for(var n:nodes) require(rig.byId().containsKey(n.id())&&out.putIfAbsent(n.id(),n.state())==null,Status.REJECTED,"invalid match node");
        require(out.keySet().equals(rig.byId().keySet()),Status.REJECTED,"incomplete match nodes");
        return out;
    }
    private static Map<String,String> validate(Request r,ModelSnapshot target) {
        require(r.match().source().equals(SnapshotFingerprint.of(r.source()))&&r.match().target().equals(SnapshotFingerprint.of(target)),Status.REJECTED,"stale match fingerprint");
        var s=states(r.match().sourceNodes(),r.source().rig());
        var t=states(r.match().targetNodes(),target.rig());
        Map<String,String> pairs=new HashMap<>(); Set<String> seen=new HashSet<>();
        Map<String,RigMatch.Node> sn=new HashMap<>(),tn=new HashMap<>();
        r.match().sourceNodes().forEach(n->sn.put(n.id(),n));r.match().targetNodes().forEach(n->tn.put(n.id(),n));
        for(var p:r.match().mapping()) {
            require(s.get(p.sourceId())==RigMatch.State.MATCHED&&t.get(p.targetId())==RigMatch.State.MATCHED
                    &&sn.get(p.sourceId()).candidates().equals(List.of(p.targetId()))&&!sn.get(p.sourceId()).unmatchedPossible()
                    &&tn.get(p.targetId()).candidates().equals(List.of(p.sourceId()))&&!tn.get(p.targetId()).unmatchedPossible()
                    &&r.source().rig().byId().get(p.sourceId()).role()!=Rig.Role.MANAGEMENT_ROOT
                    &&target.rig().byId().get(p.targetId()).role()!=Rig.Role.MANAGEMENT_ROOT
                    &&pairs.putIfAbsent(p.sourceId(),p.targetId())==null&&seen.add(p.targetId()),Status.REJECTED,"invalid confirmed mapping");
        }
        require(s.entrySet().stream().allMatch(e->(e.getValue()==RigMatch.State.MATCHED)==pairs.containsKey(e.getKey()))
                &&t.entrySet().stream().allMatch(e->(e.getValue()==RigMatch.State.MATCHED)==seen.contains(e.getKey())),Status.REJECTED,"missing confirmed pair");
        for(String a:pairs.keySet()) for(String b:pairs.keySet()) if(!a.equals(b))
            require(ancestor(r.source().rig(),a,b)==ancestor(target.rig(),pairs.get(a),pairs.get(b)),Status.CONFLICT,"anchor hierarchy mismatch");
        return pairs;
    }
    private static boolean ancestor(Rig r,String a,String b) {
        for(String p=r.byId().get(b).parentId().orElse(null);p!=null;p=r.byId().get(p).parentId().orElse(null)) if(p.equals(a))return true;
        return false;
    }
    private static List<String> path(Rig r,String a,String b) {
        List<String> result=new ArrayList<>();
        for(String p=b;p!=null;p=r.byId().get(p).parentId().orElse(null)) {
            result.add(p); if(p.equals(a)){Collections.reverse(result);return result;}
        }
        throw new Stop(Status.CONFLICT,"no anchor path");
    }
    private static double distance(Rig r,String a,String b) {
        return r.modelBind().get(a).translation().subtract(r.modelBind().get(b).translation()).length();
    }
    private static double length(Rig r,List<String> p) {
        double total=0; for(int i=1;i<p.size();i++)total=Vec3.finite(total+distance(r,p.get(i-1),p.get(i))); return total;
    }
    private static Location terminalProject(ModelSnapshot source,ModelSnapshot target,String id,String upper,Map<String,String> pairs,Map<String,RigMatch.State> states){
        String owner=pairs.get(upper);var sr=source.rig();
        var o=TerminalGeometry.inspect(target,owner);
        require(o.independent()&&o.candidate().isPresent(),Status.PENDING,"terminal witness "+owner+": "+o.reason());
        var w=o.candidate().orElseThrow();
        // A single straight, authored chain from a confirmed proximal joint to
        // a genuine source leaf; no fork, helper guessing, coincident endpoint or tool role inference.
        List<String> chain=new ArrayList<>();chain.add(upper);String at=upper;
        while(!sr.children().get(at).isEmpty()){
            require(sr.children().get(at).size()==1,Status.PENDING,"terminal source branch ambiguous");
            at=sr.children().get(at).get(0);
            require(states.get(at)==RigMatch.State.SOURCE_ONLY&&sr.byId().get(at).evidence().origin()==Evidence.Origin.AUTHORED,Status.PENDING,"terminal source chain unresolved");
            chain.add(at);
        }
        require(chain.contains(id)&&chain.size()>=3&&!at.equals(id),Status.PENDING,"terminal source interior required; endpoint role unproven");
        Vec3 sp=sr.modelBind().get(upper).translation(),end=sr.modelBind().get(at).translation(),d=end.subtract(sp),td=w.end().subtract(w.start());
        require(d.length()>EPS&&td.length()>EPS&&d.normalized().dot(td.normalized())>.95,Status.PENDING,"terminal axis correspondence unresolved");
        double previous=0,f=0;
        for(String n:chain.subList(1,chain.size())){
            Vec3 offset=sr.modelBind().get(n).translation().subtract(sp);double k=offset.dot(d)/d.dot(d);
            require(k>previous+EPS&&offset.subtract(d.scale(k)).length()<=EPS*Math.max(1,d.length()),Status.PENDING,"nonstraight or degenerate terminal source chain");
            if(n.equals(id))f=k;previous=k;
        }
        require(f>EPS&&f<1-EPS,Status.PENDING,"terminal fraction unresolved");
        return new Location(null,new Edge(owner,owner),f,w.start().add(td.scale(f)),new SegmentGeometry.Witness(owner,w.faces()),Optional.of(w.end()));
    }
    private static Location project(ModelSnapshot source,ModelSnapshot target,String id,Map<String,String> pairs,Map<String,RigMatch.State> states,Map<String,RigMatch.State> targetStates,boolean terminal) {
        Rig sr=source.rig(),tr=target.rig();
        require(source.sourceFrame().value().isPresent()&&target.sourceFrame().value().isPresent(),Status.PENDING,"unknown coordinate frame");
        String upper=sr.byId().get(id).parentId().orElse(null);
        while(upper!=null&&!pairs.containsKey(upper)) {
            require(states.get(upper)==RigMatch.State.SOURCE_ONLY,Status.PENDING,"unresolved ancestor "+upper);
            upper=sr.byId().get(upper).parentId().orElse(null);
        }
        require(upper!=null,Status.PENDING,"no confirmed ancestor for "+id);
        List<String> lower=new ArrayList<>();
        Deque<String> pending=new ArrayDeque<>(sr.children().get(id));
        while(!pending.isEmpty()) {
            String n=pending.removeFirst();
            if(pairs.containsKey(n))lower.add(n);
            else {
                require(states.get(n)==RigMatch.State.SOURCE_ONLY,Status.PENDING,"unresolved descendant "+n);
                pending.addAll(sr.children().get(n));
            }
        }
        if(lower.isEmpty()&&terminal)return terminalProject(source,target,id,upper,pairs,states);
        require(lower.size()==1,Status.PENDING,"missing or ambiguous distal anchor for "+id);
        List<String> sp=path(sr,upper,lower.get(0)),tp=path(tr,pairs.get(upper),pairs.get(lower.get(0)));
        require(tp.stream().allMatch(n->targetStates.get(n)==RigMatch.State.MATCHED||targetStates.get(n)==RigMatch.State.TARGET_ONLY),Status.PENDING,"unresolved target path");
        require(sp.stream().allMatch(n->sr.byId().get(n).evidence().origin()!=Evidence.Origin.UNKNOWN)
                &&tp.stream().allMatch(n->tr.byId().get(n).evidence().origin()!=Evidence.Origin.UNKNOWN),Status.PENDING,"unknown path bind");
        double sl=length(sr,sp),tl=length(tr,tp);
        require(sl>EPS&&tl>EPS,Status.PENDING,"degenerate segment");
        double fraction=length(sr,path(sr,upper,id))/sl;
        require(fraction>EPS&&fraction<1-EPS,Status.PENDING,"not an interior source joint");
        double d=fraction*tl;
        for(int i=1;i<tp.size();i++) {
            String a=tp.get(i-1),b=tp.get(i); double len=distance(tr,a,b);
            if(d>EPS&&d<len-EPS) {
                double f=d/len; Vec3 p=tr.modelBind().get(a).translation(),q=tr.modelBind().get(b).translation();
                Vec3 point=p.add(q.subtract(p).scale(f));
                var witness=SegmentGeometry.witness(target,a,b,point);
                require(witness.isPresent(),Status.PENDING,"no observed closed segment geometry for "+id);
                return new Location(null,new Edge(a,b),f,point,witness.orElseThrow(),Optional.empty());
            }
            require(Math.abs(d-len)>EPS,Status.PENDING,"projection coincides with existing joint; correspondence unresolved");
            d-=len;
        }
        throw new Stop(Status.REJECTED,"projection outside target path");
    }
}

