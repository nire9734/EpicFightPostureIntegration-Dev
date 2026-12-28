package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.util.*;

/** Read-only evidence from actual source skin and target baked geometry. */
final class SegmentDiagnostic {
    static void run(String label,ModelSnapshot source,ModelSnapshot target,List<SegmentMotion.Sample> samples){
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
        int inferred=0,ambiguous=0,conflict=0,geometry=0,rigid=0,rejected=0,pending=0,preview=0,examined=0;
        long work=0;
        // Explicit shared evaluation budget. Rank is diagnostic only, no automatic
        // fallback or destructive promotion of the top group.
        var rows=new TreeMap<String,List<SegmentGraph.Candidate>>();
        for(var c:search.candidates())rows.computeIfAbsent(c.target().chain().get(0),k->new ArrayList<>()).add(c);
        for(var row:rows.values())row.sort(Comparator.<SegmentGraph.Candidate>comparingInt(c->search.proposal().contains(c)?0:1)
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
            System.out.println(prefix+"CANDIDATE source="+c.source().chain()+" target="+c.target().chain()+" state="+c.state()+" cost="+c.cost()
                    +" externalChildren="+c.source().externalChildren()+" areaMass="+c.source().areaMass()+" mixedMass="+c.source().mixedMass()+" full="+c.source().fullySupported()+"/"+c.source().vertices().size());
            long candidateWork=(long)samples.size()*(source.mesh().value().orElseThrow().vertices().size()+target.mesh().value().orElseThrow().vertices().size()+4096);
            if(examined>=24||work+candidateWork>2_000_000){pending++;continue;}
            work+=candidateWork;examined++;
            var motion=SegmentMotion.evaluate(search,c,samples);
            switch(motion.status()){
                case REJECT_RIGID -> rejected++;
                case RIGID_WITNESS -> rigid++;
                case PREVIEW -> preview++;
                case PENDING -> pending++;
            }
            System.out.println(prefix+"MOTION source="+c.source().chain()+" target="+c.target().chain()+" "+motion);
        }
        System.out.println(prefix+"SUMMARY inferred="+inferred+" ambiguous="+ambiguous+" conflict="+conflict+" geometry="+geometry+
                " examined="+examined+" work="+work+" rigid="+rigid+" rejectedCarrier="+rejected+" preview="+preview+" pending="+pending+
                " virtuals=0 composition=false admission=PENDING");
    }
}
