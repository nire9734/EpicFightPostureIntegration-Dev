package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.util.*;

/** Read-only evidence from actual source skin and target baked geometry. */
final class SegmentDiagnostic {
    static void run(String label,ModelSnapshot source,ModelSnapshot target,List<SegmentMotion.Sample> samples,RigMatch jointMatch){
        LocalReplay.capture(label,source,target,samples);
        String prefix="[EFPI-INTEGRATION] SEGMENT "+target.modelId()+" "+label+" ";
        var b=SegmentGraph.Budget.diagnostic();
        var s=SegmentGraph.extract(source,b);var t=SegmentGraph.extract(target,b);
        var legacy=SegmentGraph.compareLegacy(s,t,b);
        var search=SegmentGraph.compare(s,t,b);
        var sourceRelations=SegmentGraph.relationships(s);var targetRelations=SegmentGraph.relationships(t);
        System.out.println(prefix+"BASELINE candidates="+legacy.candidates().size()+" proposal="+legacy.proposal().stream().map(c->c.source().chain()+"->"+c.target().chain()).toList());
        for(var r:targetRelations.pairs())if(r.kind()!=SegmentGraph.RelationKind.DISJOINT)
            System.out.println(prefix+"TARGET_RELATION "+r);
        System.out.println(prefix+"RELATIONS sourcePairs="+sourceRelations.pairs().size()+" targetPairs="+targetRelations.pairs().size()+" exhausted="+(sourceRelations.exhausted()||targetRelations.exhausted()));
        for(var r:SegmentMotion.relative(s,samples))System.out.println(prefix+"SOURCE_RELATIVE "+r);
        var attribution=SegmentMotion.attribute(s,samples);
        for(var a:attribution.joints())System.out.println(prefix+"SOURCE_CONTRIBUTION "+a);
        System.out.println(prefix+"ATTRIBUTION joints="+attribution.joints().size()+" work="+attribution.work()+" reason="+attribution.reason());
        System.out.println(prefix+"GRAPH sourceRegions="+s.regions().size()+" targetRegions="+t.regions().size()
                +" sourceUnsupported="+s.unsupportedJoints()+" targetUnsupported="+t.unsupportedJoints()
                +" sourceUnknownArea="+s.unknownArea()+" targetUnknownArea="+t.unknownArea()
                +" sourceInferredArea="+s.inferredRigidArea()+" targetInferredArea="+t.inferredRigidArea()+" sourceReason="+s.reason()+" targetReason="+t.reason()+" comparisons="+search.comparisons()+" exhausted="+search.exhausted()+" proposalStates="+search.proposalStates()+" proposalExhausted="+search.proposalExhausted()+" proposal="+search.proposal().stream().map(c->c.source().chain()+"->"+c.target().chain()).toList()+" proposalReason="+search.reason());
        int inferred=0,ambiguous=0,conflict=0,geometry=0,rigid=0,rejected=0,pending=0,preview=0,examined=0,recovered=0,recoveredExamined=0,gatePending=0,branchFitAttempts=0;
        long work=0;
        // Explicit shared evaluation budget. Rank is diagnostic only, no automatic
        // fallback or destructive promotion of the top group.
        var rows=new TreeMap<String,List<SegmentGraph.Candidate>>();
        for(var c:search.candidates())rows.computeIfAbsent(c.target().chain().get(0),k->new ArrayList<>()).add(c);
        var contributions=new HashMap<String,SegmentMotion.Contribution>();
        for(var a:attribution.joints())contributions.put(a.joint(),a);
        double uncertainty=samples.stream().mapToDouble(SegmentMotion.Sample::matrixUncertainty).max().orElse(0);
        // Only evaluation order, not a passivity or independent motion certificate.
        for(var row:rows.values())row.sort(Comparator.<SegmentGraph.Candidate>comparingInt(c->search.proposal().contains(c)?0:
                SegmentGraph.recoveredVertices(s,c.source())>0&&c.source().chain().stream().anyMatch(id->{
                    var a=contributions.get(id);return a!=null&&a.maxLocalDelta()>uncertainty+1e-8;
                })?1:2)
            .thenComparingDouble(SegmentGraph.Candidate::cost));
        var ordered=new ArrayList<SegmentGraph.Candidate>();
        for(int rank=0;rank<rows.values().stream().mapToInt(List::size).max().orElse(0);rank++)
            for(var row:rows.values())if(rank<row.size())ordered.add(row.get(rank));
        for(var c:ordered){
            switch(c.state()){
                case INFERRED -> inferred++;
                case AMBIGUOUS -> ambiguous++;
                case CONFLICT -> conflict++;
                case CONFIRMED_GEOMETRY -> geometry++;
                default -> {}
            }
            int gain=SegmentGraph.recoveredVertices(s,c.source());if(gain>0)recovered++;
            System.out.println(prefix+"CANDIDATE source="+c.source().chain()+" target="+c.target().chain()+" state="+c.state()+" cost="+c.cost()
                    +" recoveredVertices="+gain+" externalChildren="+c.source().externalChildren()+" areaMass="+c.source().areaMass()+" mixedMass="+c.source().mixedMass()+" full="+c.source().fullySupported()+"/"+c.source().vertices().size());
            long candidateWork=(long)samples.size()*(source.mesh().value().orElseThrow().vertices().size()+target.mesh().value().orElseThrow().vertices().size()+4096);
            if(examined>=24||work+candidateWork>2_000_000){pending++;continue;}
            work+=candidateWork;examined++;if(gain>0)recoveredExamined++;
            var motion=SegmentMotion.evaluate(search,c,samples);
            switch(motion.status()){
                case REJECT_RIGID -> rejected++;
                case RIGID_WITNESS -> rigid++;
                case PREVIEW -> preview++;
                case PENDING -> pending++;
            }
            System.out.println(prefix+"MOTION source="+c.source().chain()+" target="+c.target().chain()+" "+motion);
            if(c.source().chain().size()>1&&motion.status()==SegmentMotion.Status.REJECT_RIGID&&motion.anchor().contains("ANCHOR_HYPOTHESIS_ONLY")){
                // Audit the existing F4 preconditions; never construct a MATCHED
                // entry from a SegmentGraph hypothesis or drop off-path joints.
                String proximal=c.source().chain().get(0),owner=c.target().chain().get(0);
                boolean confirmed=jointMatch.mapping().stream().anyMatch(p->p.sourceId().equals(proximal)&&p.targetId().equals(owner));
                var off=c.source().externalChildren().stream().map(contributions::get).filter(Objects::nonNull).toList();
                var skin=off.stream().filter(a->a.directVertices()+a.mixedVertices()+a.descendantVertices()>0).map(SegmentMotion.Contribution::joint).toList();
                gatePending++;
                if(branchFitAttempts<4&&search.proposal().contains(c)&&!c.source().externalChildren().isEmpty()){
                    branchFitAttempts++;
                    System.out.println(prefix+"BRANCH_REGION source="+c.source().chain()+" target="+c.target().chain()+" "+BranchRegionMotion.inspect(search,c,jointMatch,samples));
                    System.out.println(prefix+"SURFACE_TRANSFER source="+c.source().chain()+" target="+c.target().chain()+" "+RegionSurfaceTransfer.inspect(search,c,jointMatch,samples));
                    for(var fit:SegmentMotion.branchFits(s,c.source(),samples))
                        System.out.println(prefix+"BRANCH_FIT source="+c.source().chain()+" target="+c.target().chain()+" "+fit);
                }
                System.out.println(prefix+"AUGMENT_GATE source="+c.source().chain()+" target="+c.target().chain()+
                    " confirmedProximal="+confirmed+" offPath="+c.source().externalChildren()+" offPathSkin="+skin+
                    " state=PENDING reason=segment hypothesis is not a confirmed F4 binding; terminal branch and independent rotation basis unresolved");
            }
        }
        System.out.println(prefix+"SUMMARY inferred="+inferred+" ambiguous="+ambiguous+" conflict="+conflict+" geometry="+geometry+
                " examined="+examined+" work="+work+" rigid="+rigid+" rejectedCarrier="+rejected+" preview="+preview+" pending="+pending+
                " recovered="+recovered+" recoveredExamined="+recoveredExamined+" gatePending="+gatePending+" branchFitAttempts="+branchFitAttempts+" virtuals=0 composition=false admission=PENDING");
    }
}

