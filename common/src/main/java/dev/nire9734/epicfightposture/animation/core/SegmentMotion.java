package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** F4/F5/F9 finite diagnostic evidence. A nonrigid distance witness rejects
 * ONLY the proposed single rigid carrier, never the mob or all augmentation.
 * No candidate is promoted to runtime admission. */
public final class SegmentMotion {
    private SegmentMotion() {}
    public enum Status { PENDING, RIGID_WITNESS, REJECT_RIGID, PREVIEW }
    public record Sample(double time,Pose pose,double matrixUncertainty) {
        public Sample { Vec3.finite(time); Objects.requireNonNull(pose);if(!Double.isFinite(matrixUncertainty)||matrixUncertainty<0)throw new IllegalArgumentException("invalid matrix uncertainty"); }
    }
    public record Result(Status status,int samples,int fullVertices,long distanceChecks,double maxDistanceChange,
                         double maxCarrierResidual,int targetSamples,double maxTargetDisplacement,double maxBindError,
                         double maxTargetReferenceError,String anchor,String reason) {}
    private static Result pending(String why){return new Result(Status.PENDING,0,0,0,0,0,0,0,0,0,"UNKNOWN",why);}
    private static final double EPS=1e-8;
    private static final int MAX_SAMPLES=64,MAX_POINTS=64,MAX_VERTICES=20000;
    private static final long MAX_WORK=2_000_000;
    static double residual(AffineTransform a,AffineTransform b){
        return Math.max(a.translation().subtract(b.translation()).length(),Math.max(a.columnX().subtract(b.columnX()).length(),
                Math.max(a.columnY().subtract(b.columnY()).length(),a.columnZ().subtract(b.columnZ()).length())));
    }
    private static boolean rigid(AffineTransform a){
        var x=a.columnX();var y=a.columnY();var z=a.columnZ();
        return Math.abs(x.length()-1)<=EPS&&Math.abs(y.length()-1)<=EPS&&Math.abs(z.length()-1)<=EPS
            &&Math.abs(x.dot(y))<=EPS&&Math.abs(x.dot(z))<=EPS&&Math.abs(y.dot(z))<=EPS&&Math.abs(x.cross(y).dot(z)-1)<=EPS;
    }
    private static boolean rootTranslation(Pose p){
        for(String id:p.rig().roots()){
            if(p.local().get(id).translation().subtract(p.rig().byId().get(id).localBind().translation()).length()>EPS)return true;
        }
        return false;
    }
    private static boolean full(Mesh.Vertex v,List<String> chain){
        return v.skin().influences().stream().filter(w->chain.contains(w.jointId())).mapToDouble(Mesh.Influence::weight).sum()>=1-1e-6;
    }
    public static Result evaluate(SegmentGraph.Search search,SegmentGraph.Candidate c,List<Sample> samples){
        if(search.exhausted()||!search.candidates().contains(c)||samples.size()<2||samples.size()>MAX_SAMPLES)return pending("candidate or sample budget");
        var sg=search.source();var tg=search.target();var sm=sg.snapshot().mesh().value().orElseThrow();var tm=tg.snapshot().mesh().value().orElseThrow();
        if(!sg.fingerprint().equals(SnapshotFingerprint.of(sg.snapshot()))||!tg.fingerprint().equals(SnapshotFingerprint.of(tg.snapshot())))return pending("stale graph");
        if(sm.vertices().size()>MAX_VERTICES||tm.vertices().size()>MAX_VERTICES)return pending("skin budget");
        double last=Double.NEGATIVE_INFINITY;
        for(var s:samples){if(s.pose.rig()!=sm.rig()||s.time<=last)return pending("pose identity or time order");last=s.time;}
        try{
            var full=c.source().vertices().stream().filter(i->full(sm.vertices().get(i),c.source().chain())).toList();
            if(full.size()<2)return pending("insufficient exclusively supported points");
            // Deterministic even coverage of input vertex order; rejection needs
            // only one genuine distance contradiction, acceptance needs all points.
            var points=new ArrayList<Integer>();
            int n=Math.min(MAX_POINTS,full.size());
            for(int i=0;i<n;i++)points.add(full.get((int)((long)i*(full.size()-1)/(n-1))));
            long work=(long)samples.size()*(sm.vertices().size()+tm.vertices().size()+n*n);
            if(work>MAX_WORK)return pending("motion work budget");
            String carrier=c.source().chain().get(0),target=c.target().chain().get(0);
            var anchor=TerminalGeometry.inspect(tg.snapshot(),target);
            String anchorReason=anchor.independent()?"INDEPENDENT_TERMINAL_WITNESS"+anchorProposal(sm,c.source(),full,anchor):anchor.reason();
            double change=0,carrierError=0,maxTarget=0,bindError=0,targetReference=0;
            long checks=0;int targetSamples=0;boolean allRigid=true,rootUnknown=false;
            double numeric=EPS*Math.max(1,sg.frame().orElseThrow().diagonal());
            double maxPosition=sm.vertices().stream().mapToDouble(v->v.position().length()).max().orElse(0);
            double comparisonBound=2*samples.stream().mapToDouble(Sample::matrixUncertainty).max().orElse(0)*(1+Math.sqrt(3)*maxPosition);
            double distanceBound=numeric+comparisonBound;
            // A pairwise distance change is a counterexample to a single rigid
            // carrier regardless of orientation or translation. This is not a
            // clinical/visual quality threshold; it is a strict numerical test.
            var sourceSkins=new ArrayList<CpuSkinner.Result>();
            for(var s:samples){
                var actual=CpuSkinner.deform(sm,s.pose);sourceSkins.add(actual);
                var motion=s.pose.model().get(carrier).multiply(sm.rig().inverseModelBind().get(carrier));
                allRigid&=rigid(motion);rootUnknown|=rootTranslation(s.pose);
                for(int i:full)carrierError=Math.max(carrierError,motion.transformPoint(sm.vertices().get(i).position()).subtract(actual.vertices().get(i).position()).length());
                for(int i=0;i<n;i++)for(int j=i+1;j<n;j++){
                    int a=points.get(i),b=points.get(j);checks++;
                    double d0=sm.vertices().get(a).position().subtract(sm.vertices().get(b).position()).length();
                    double d1=actual.vertices().get(a).position().subtract(actual.vertices().get(b).position()).length();
                    change=Math.max(change,Math.abs(d1-d0));
                }
            }
            if(change>distanceBound)return new Result(Status.REJECT_RIGID,samples.size(),full.size(),checks,change,carrierError,0,0,0,0,anchorReason,"observed pair distance changes; rigid compression contradicted above observed matrix comparison bound="+distanceBound+"; extra articulation unresolved");
            if(!allRigid||carrierError>numeric||full.size()!=c.source().vertices().size())return new Result(Status.PENDING,samples.size(),full.size(),checks,change,carrierError,0,0,0,0,anchorReason,"mixed external support or nonrigid/uncertain carrier");
            if(c.state()!=SegmentGraph.State.CONFIRMED_GEOMETRY||rootUnknown||!tm.rig().children().get(target).isEmpty()
                ||tm.rig().roots().contains(target)||c.target().fullySupported()!=c.target().vertices().size())
                return new Result(Status.RIGID_WITNESS,samples.size(),full.size(),checks,change,carrierError,0,0,0,0,anchorReason,"finite rigid carrier only; geometry, leaf independence or root motion unresolved");
            // Strict independent, geometrically identical leaf only. Transport
            // conjugates the observed carrier through the measured common frame,
            // not through added joint rotations. No entity or pair motion.
            var sf=sg.frame().orElseThrow();var tf=tg.frame().orElseThrow();
            double scale=tf.diagonal()/sf.diagonal();
            var similarity=AffineTransform.fromColumns(new Vec3(scale,0,0),new Vec3(0,scale,0),new Vec3(0,0,scale),tf.center().subtract(sf.center().scale(scale)));
            var bind=CpuSkinner.deform(tm,Pose.bind(tm.rig()));
            for(int i=0;i<tm.vertices().size();i++)bindError=Math.max(bindError,bind.vertices().get(i).position().subtract(tm.vertices().get(i).position()).length());
            if(bindError>EPS*Math.max(1,tf.diagonal()))return pending("target bind preservation");
            var indices=new TreeMap<Integer,Integer>();
            for(int ti:c.target().vertices()){
                Vec3 p=similarity.inverse().transformPoint(tm.vertices().get(ti).position());
                int si=full.stream().min(Comparator.comparingDouble(i->sm.vertices().get(i).position().subtract(p).length())).orElseThrow();
                if(sm.vertices().get(si).position().subtract(p).length()>numeric)return pending("point correspondence stale");
                indices.put(ti,si);
            }
            for(int k=0;k<samples.size();k++){
                var s=samples.get(k);var motion=s.pose.model().get(carrier).multiply(sm.rig().inverseModelBind().get(carrier));
                var transported=similarity.multiply(motion).multiply(similarity.inverse());
                var model=new LinkedHashMap<>(tm.rig().modelBind());model.put(target,transported.multiply(model.get(target)));
                var posed=CpuSkinner.deform(tm,Pose.fromModel(tm.rig(),model));
                for(int i=0;i<tm.vertices().size();i++){
                    Vec3 p=posed.vertices().get(i).position();
                    if(indices.containsKey(i))targetReference=Math.max(targetReference,p.subtract(similarity.transformPoint(sourceSkins.get(k).vertices().get(indices.get(i)).position())).length());
                    else if(p.subtract(bind.vertices().get(i).position()).length()>EPS*Math.max(1,tf.diagonal()))return pending("unrelated target region moved");
                }
                maxTarget=Math.max(maxTarget,posed.maxDisplacement());targetSamples++;
            }
            if(targetReference>EPS*Math.max(1,tf.diagonal()))return pending("transported reference mismatch");
            return new Result(Status.PREVIEW,samples.size(),full.size(),checks,change,carrierError,targetSamples,maxTarget,bindError,targetReference,anchorReason,"isolated leaf raw-knot CPU preview; no whole rig/clip/admission");
        }catch(IllegalArgumentException|ArithmeticException e){return pending("unresolved geometry or motion: "+e.getMessage());}
    }
    /** Conditional finite ablation: retain all other animated local transforms,
     * and separately animate this joint alone from Bind. The difference between
     * the two displacement vectors measures context dependence, not an additive
     * decomposition of skinning or proof of a permanently passive joint. */
    public record Contribution(String joint,int samples,int directVertices,int descendantVertices,
                               int mixedVertices,int outsideVertices,double maxLocalDelta,
                               double direct,double descendant,double mixed,double outside,
                               double isolated,double interaction) {}
    public record Attribution(List<Contribution> joints,long work,String reason) {
        public Attribution {joints=List.copyOf(joints);}
    }
    public static Attribution attribute(SegmentGraph.Graph source,List<Sample> input){
        var samples=List.copyOf(input);var rig=source.snapshot().rig();
        if(source.frame().isEmpty()||!source.complete()||samples.size()<2||samples.size()>MAX_SAMPLES
            ||!source.fingerprint().equals(SnapshotFingerprint.of(source.snapshot())))
            return new Attribution(List.of(),0,"unresolved graph/sample identity");
        double last=Double.NEGATIVE_INFINITY;
        for(var s:samples){if(s.pose.rig()!=rig||s.time<=last)return new Attribution(List.of(),0,"pose identity or time order");last=s.time;}
        var mesh=source.snapshot().mesh().value().orElseThrow();
        if(mesh.vertices().size()>MAX_VERTICES)return new Attribution(List.of(),0,"skin budget");
        // Count FK and skin influence visits for full/ablated/isolated poses.
        long weightVisits=mesh.vertices().stream().mapToLong(v->v.skin().influences().size()).sum();
        long unit=rig.joints().size()+mesh.vertices().size()+weightVisits;
        long work=(1L+samples.size()*(1L+2L*rig.joints().size()))*unit;
        if(work>MAX_WORK)return new Attribution(List.of(),work,"attribution work budget");
        try {
            var bindPose=Pose.bind(rig);var bind=CpuSkinner.deform(mesh,bindPose);
            var actual=samples.stream().map(s->CpuSkinner.deform(mesh,s.pose)).toList();
            var result=new ArrayList<Contribution>();
            for(String id:rig.parentFirst()){
                var subtree=new HashSet<String>();var queue=new ArrayDeque<String>();
                queue.add(id);while(!queue.isEmpty()){String n=queue.removeFirst();subtree.add(n);queue.addAll(rig.children().get(n));}
                // 0 direct exclusively; 1 descendant-only; 2 mixed direct/descendant/external;
                // 3 outside. We keep actual source influence membership, not face names.
                int[] category=new int[mesh.vertices().size()],counts=new int[4];
                for(int i=0;i<category.length;i++){
                    var influences=mesh.vertices().get(i).skin().influences();
                    boolean direct=false,desc=false,external=false;
                    for(var w:influences)if(w.weight()>0){
                        if(w.jointId().equals(id))direct=true;
                        else if(subtree.contains(w.jointId()))desc=true;else external=true;
                    }
                    int c=!direct&&!desc?3:external||direct&&desc?2:direct?0:1;category[i]=c;counts[c]++;
                }
                double local=0,isolated=0,interaction=0;double[] delta=new double[4];
                for(int k=0;k<samples.size();k++){
                    var s=samples.get(k);var l=s.pose.local().get(id);
                    local=Math.max(local,residual(l,bindPose.local().get(id)));
                    var a=new LinkedHashMap<>(s.pose.local());a.put(id,bindPose.local().get(id));
                    var b=new LinkedHashMap<>(bindPose.local());b.put(id,l);
                    var ablated=CpuSkinner.deform(mesh,new Pose(rig,a));var alone=CpuSkinner.deform(mesh,new Pose(rig,b));
                    for(int v=0;v<category.length;v++){
                        var d=actual.get(k).vertices().get(v).position().subtract(ablated.vertices().get(v).position());
                        var independent=alone.vertices().get(v).position().subtract(bind.vertices().get(v).position());
                        delta[category[v]]=Math.max(delta[category[v]],d.length());
                        isolated=Math.max(isolated,independent.length());interaction=Math.max(interaction,d.subtract(independent).length());
                    }
                }
                result.add(new Contribution(id,samples.size(),counts[0],counts[1],counts[2],counts[3],local,
                    delta[0],delta[1],delta[2],delta[3],isolated,interaction));
            }
            return new Attribution(result,work,"finite source ablation only; no permanent passivity, target role or root-motion authorization");
        }catch(IllegalArgumentException|ArithmeticException e){return new Attribution(List.of(),work,"unresolved source ablation: "+e.getMessage());}
    }
    public record RelativeMotion(String first,String second,int samples,double maxRelativeDelta,String reason) {}
    public static List<RelativeMotion> relative(SegmentGraph.Graph graph,List<Sample> samples){
        var relations=SegmentGraph.relationships(graph);var rig=graph.snapshot().rig();
        if(relations.exhausted()||samples.size()<2||samples.size()>MAX_SAMPLES)return List.of();
        double last=Double.NEGATIVE_INFINITY;for(var s:samples){if(s.pose.rig()!=rig||s.time<=last)return List.of();last=s.time;}
        var relevant=relations.pairs().stream().filter(r->r.kind()==SegmentGraph.RelationKind.NESTED_COINCIDENT||r.sharedWeights()).toList();
        if((long)relevant.size()*samples.size()>MAX_WORK)return List.of();
        var result=new ArrayList<RelativeMotion>();
        try{
            for(var r:relevant){
                var baseline=rig.modelBind().get(r.first()).inverse().multiply(rig.modelBind().get(r.second()));
                double max=0;for(var sample:samples)max=Math.max(max,residual(baseline,
                    sample.pose.model().get(r.first()).inverse().multiply(sample.pose.model().get(r.second()))));
                result.add(new RelativeMotion(r.first(),r.second(),samples.size(),max,"finite relative delta; visibility and future motion unknown"));
            }
            return List.copyOf(result);
        }catch(IllegalArgumentException|ArithmeticException e){return List.of();}
    }
    /** Source-only branch reducibility test. Fit one constant nonnegative two-carrier
     * weight per observed exclusively supported branch point, on even knots only;
     * odd knots are independent holdout. Refutes only this two-carrier hypothesis,
     * not the source joint or target eligibility. No source weights are replaced. */
    public record BranchFit(String branch,int vertices,int training,int holdout,int unidentifiable,int infeasible,
                            double maxTrainingError,double maxHoldoutError,double numericBound,String state) {}
    public static List<BranchFit> branchFits(SegmentGraph.Graph graph,SegmentGraph.Region region,List<Sample> input){
        var samples=List.copyOf(input);
        if(!graph.complete()||region.chain().size()!=2||!graph.regions().contains(region)
            ||samples.size()<3||samples.size()>MAX_SAMPLES)return List.of();
        var mesh=graph.snapshot().mesh().value().orElseThrow();var rig=mesh.rig();
        double last=Double.NEGATIVE_INFINITY;
        for(var s:samples){if(s.pose.rig()!=rig||s.time<=last)return List.of();last=s.time;}
        long work=(long)samples.size()*(mesh.vertices().size()+rig.joints().size()
            +mesh.vertices().stream().mapToLong(v->v.skin().influences().size()).sum()+2L*mesh.vertices().size()*region.externalChildren().size());
        if(work>MAX_WORK)return List.of();
        try{
            String a=region.chain().get(0),b=region.chain().get(1);
            var reference=samples.stream().map(s->CpuSkinner.deform(mesh,s.pose)).toList();
            var am=samples.stream().map(s->s.pose.model().get(a).multiply(rig.inverseModelBind().get(a))).toList();
            var bm=samples.stream().map(s->s.pose.model().get(b).multiply(rig.inverseModelBind().get(b))).toList();
            double bound=EPS*Math.max(1,graph.frame().orElseThrow().diagonal())+
                2*samples.stream().mapToDouble(Sample::matrixUncertainty).max().orElse(0)*
                (1+Math.sqrt(3)*mesh.vertices().stream().mapToDouble(v->v.position().length()).max().orElse(0));
            var out=new ArrayList<BranchFit>();
            for(String branch:region.externalChildren()){
                var subtree=new HashSet<String>();var q=new ArrayDeque<String>();q.add(branch);
                while(!q.isEmpty()){String id=q.removeFirst();subtree.add(id);q.addAll(rig.children().get(id));}
                int vertices=0,unidentified=0,mixed=0,infeasible=0;double train=0,holdout=0;
                for(int v=0;v<mesh.vertices().size();v++){
                    var vertex=mesh.vertices().get(v);
                    boolean internal=false,external=false;
                    for(var influence:vertex.skin().influences())if(influence.weight()>0){
                        if(subtree.contains(influence.jointId()))internal=true;else external=true;
                    }
                    if(!internal)continue;
                    if(external){mixed++;continue;}vertices++;
                    double dot=0,norm=0;
                    var p=vertex.position();var delta=new ArrayList<Vec3>();var observed=new ArrayList<Vec3>();
                    for(int k=0;k<samples.size();k++){
                        var start=am.get(k).transformPoint(p);
                        var d=bm.get(k).transformPoint(p).subtract(start);var e=reference.get(k).vertices().get(v).position().subtract(start);
                        delta.add(d);observed.add(e);
                        if(k%2==0){dot+=d.dot(e);norm+=d.dot(d);}
                    }
                    // Intersect admissible scalar intervals over every actual knot.
                    // This supplies a counterexample independent of train fit.
                    double lo=0,hi=1;
                    for(int k=0;k<samples.size()&&lo<=hi;k++){
                        var d=delta.get(k);var e=observed.get(k);double n=d.dot(d);
                        if(n==0){if(e.length()>bound){lo=1;hi=0;}continue;}
                        double center=d.dot(e)/n;
                        double perpendicular=e.subtract(d.scale(center)).length();
                        if(perpendicular>bound){lo=1;hi=0;continue;}
                        double radius=Math.sqrt(Math.max(0,bound*bound-perpendicular*perpendicular)/n);
                        lo=Math.max(lo,center-radius);hi=Math.min(hi,center+radius);
                    }
                    if(lo>hi)infeasible++;
                    if(norm<=bound*bound){unidentified++;continue;}
                    double w=Math.max(0,Math.min(1,dot/norm));
                    for(int k=0;k<samples.size();k++){
                        double err=delta.get(k).scale(w).subtract(observed.get(k)).length();
                        if(k%2==0)train=Math.max(train,err);else holdout=Math.max(holdout,err);
                    }
                }
                String state=infeasible>0?"REJECT_CONSTANT_TWO_CARRIER":train>bound||holdout>bound?"FIT_RESIDUAL_EXCEEDS_BOUND"
                    :vertices==0||unidentified>0||mixed>0?"PENDING_INCOMPLETE_SUPPORT":"FINITE_TWO_CARRIER_FIT_ONLY";
                out.add(new BranchFit(branch,vertices,(samples.size()+1)/2,samples.size()/2,unidentified,infeasible,train,holdout,bound,state+" mixedExcluded="+mixed));
            }
            return List.copyOf(out);
        }catch(IllegalArgumentException|ArithmeticException e){return List.of();}
    }
    /** Candidate anchor fractions, never a RigAugmenter.Virtual. The actual
     * target witness and source full-support projection must both exist. */
    private static String anchorProposal(Mesh mesh,SegmentGraph.Region source,List<Integer> full,TerminalGeometry.Observation target){
        if(source.chain().size()<2||target.candidate().isEmpty())return "";
        Vec3 origin=mesh.rig().modelBind().get(source.chain().get(0)).translation();
        Vec3 end=mesh.rig().modelBind().get(source.chain().get(source.chain().size()-1)).translation();
        Vec3 chord=end.subtract(origin);
        if(chord.length()<=EPS)return "; ANCHOR_PENDING coincident source pivots";
        Vec3 axis=chord.normalized();double max=Double.NEGATIVE_INFINITY,min=Double.POSITIVE_INFINITY;
        for(int i:full){
            double p=mesh.vertices().get(i).position().subtract(origin).dot(axis);max=Math.max(max,p);min=Math.min(min,p);
        }
        if(min>EPS||max<=chord.length()+EPS)return "; ANCHOR_PENDING source support does not span internal pivots";
        var witness=target.candidate().orElseThrow();var positions=new ArrayList<Vec3>();double prev=0;
        for(int k=1;k<source.chain().size();k++){
            Vec3 p=mesh.rig().modelBind().get(source.chain().get(k)).translation().subtract(origin);
            double along=p.dot(axis);
            if(along<=prev+EPS||p.subtract(axis.scale(along)).length()>EPS*Math.max(1,max))
                return "; ANCHOR_PENDING non-collinear or unordered source path";
            double fraction=along/max;
            positions.add(witness.start().add(witness.end().subtract(witness.start()).scale(fraction)));prev=along;
        }
        return "; ANCHOR_HYPOTHESIS_ONLY "+positions;
    }
}
