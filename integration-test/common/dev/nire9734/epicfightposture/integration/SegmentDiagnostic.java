package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.util.*;

/** Read-only evidence from actual source skin and target baked geometry. */
final class SegmentDiagnostic {
    static void run(String label,ModelSnapshot source,ModelSnapshot target,List<SegmentMotion.Sample> samples){
        String prefix="[EFPI-INTEGRATION] SEGMENT "+target.modelId()+" "+label+" ";
        var b=SegmentGraph.Budget.diagnostic();
        var s=SegmentGraph.extract(source,b);var t=SegmentGraph.extract(target,b);
        var search=SegmentGraph.compare(s,t,b);
        System.out.println(prefix+"GRAPH sourceRegions="+s.regions().size()+" targetRegions="+t.regions().size()
                +" sourceUnsupported="+s.unsupportedJoints()+" targetUnsupported="+t.unsupportedJoints()
                +" sourceUnknownArea="+s.unknownArea()+" targetUnknownArea="+t.unknownArea()
                +" sourceInferredArea="+s.inferredRigidArea()+" targetInferredArea="+t.inferredRigidArea()+" sourceReason="+s.reason()+" targetReason="+t.reason()+" comparisons="+search.comparisons()+" exhausted="+search.exhausted()+" proposalStates="+search.proposalStates()+" proposalExhausted="+search.proposalExhausted()+" proposal="+search.proposal().stream().map(c->c.source().chain()+"->"+c.target().chain()).toList()+" proposalReason="+search.reason());
        int inferred=0,ambiguous=0,conflict=0,geometry=0,rigid=0,rejected=0,pending=0,preview=0,examined=0;
        long work=0;
        // Explicit shared evaluation budget. Rank is diagnostic only, no automatic
        // fallback or destructive promotion of the top group.
        for(var c:search.candidates()){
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
