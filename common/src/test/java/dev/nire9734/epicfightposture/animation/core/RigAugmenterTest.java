package dev.nire9734.epicfightposture.animation.core;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.core.RigAugmenter.*;
import static dev.nire9734.epicfightposture.animation.core.RigMatcherTest.*;

class RigAugmenterTest {
    static ModelSnapshot source(double f) {
        return model("source",j("a",null,0,0,0),j("mid","a",f,0,0),j("b","mid",1-f,0,0));
    }
    static ModelSnapshot target(boolean closed,double offset) {
        var c=new SnapshotCapture("fixture","target",Evidence.Observation.absent(E),0,CoordinateFrame.CANONICAL,E);
        c.joint("a","a",null,AffineTransform.IDENTITY,E);
        c.joint("b","b","a",AffineTransform.translation(new Vec3(2,0,0)),E);
        c.joint("side","side","a",AffineTransform.translation(new Vec3(0,1,1)),E);
        Vec3[] p={new Vec3(0,-.2+offset,-.2),new Vec3(2,-.2+offset,-.2),new Vec3(2,.2+offset,-.2),new Vec3(0,.2+offset,-.2),
                new Vec3(0,-.2+offset,.2),new Vec3(2,-.2+offset,.2),new Vec3(2,.2+offset,.2),new Vec3(0,.2+offset,.2)};
        int[][] faces={{0,1,2,3},{4,5,6,7},{0,1,5,4},{1,2,6,5},{2,3,7,6},{3,0,4,7}};
        for(int i=0;i<(closed?6:5);i++){
            var corners=Arrays.stream(faces[i]).mapToObj(k->new SnapshotCapture.Corner(p[k],Evidence.Observation.unknown(U),Evidence.Observation.unknown(U))).toList();
            c.face("a",corners,Evidence.Observation.unknown(U),Evidence.Observation.unknown(U),E);
        }
        return c.finish();
    }
    // Explicit synthetic anchor certificate; NOT a claim that F3 derives these endpoints.
    static RigMatch anchors(ModelSnapshot s,ModelSnapshot t,Map<String,String> pairs,Set<String> ambiguous) {
        var sn=s.rig().joints().stream().map(j->new RigMatch.Node(j.id(),pairs.containsKey(j.id())?RigMatch.State.MATCHED:
                ambiguous.contains(j.id())?RigMatch.State.AMBIGUOUS:RigMatch.State.SOURCE_ONLY,
                pairs.containsKey(j.id())?List.of(pairs.get(j.id())):List.of(),false,"fixture")).toList();
        var tn=t.rig().joints().stream().map(j->new RigMatch.Node(j.id(),pairs.containsValue(j.id())?RigMatch.State.MATCHED:RigMatch.State.TARGET_ONLY,
                pairs.entrySet().stream().filter(e->e.getValue().equals(j.id())).map(Map.Entry::getKey).toList(),false,"fixture")).toList();
        var mapping=pairs.entrySet().stream().sorted(Map.Entry.comparingByKey()).map(e->new RigMatch.Pair(e.getKey(),e.getValue(),false,List.of(),List.of(),OptionalDouble.empty(),List.of("explicit fixture anchors"))).toList();
        var unknown=new RigMatch.Component(OptionalDouble.empty(),0,0,"fixture");
        return new RigMatch(SnapshotFingerprint.of(s),SnapshotFingerprint.of(t),false,new RigMatch.Scale(RigMatch.ScaleKind.UNKNOWN,OptionalDouble.empty(),OptionalDouble.empty(),"fixture"),
                sn,tn,mapping,unknown,unknown,unknown,unknown,OptionalDouble.empty(),List.of("synthetic anchor input"));
    }
    static Request demand(Action action,ModelSnapshot s,ModelSnapshot t,String slot) {
        return new Request(action,action.name(),s,anchors(s,t,Map.of("a","a","b","b"),Set.of()),List.of(new Required("mid",slot)));
    }
    static Result run(ModelSnapshot s,ModelSnapshot t){return augment(t,List.of(demand(Action.GUARD_BREAK,s,t,"bend")));}
    static void failed(Result r,Status status){assertEquals(status,r.status(),r.reason());assertTrue(r.rig().isEmpty());assertTrue(r.bindings().isEmpty());assertTrue(r.virtuals().isEmpty());}
    @Test void insertPreservesAllOriginalBindAndMesh() {
        var t=target(true,0);var hash=SnapshotFingerprint.of(t);var result=run(source(.25),t);
        assertEquals(Status.SUCCESS,result.status(),result.reason());var v=result.virtuals().get(0);var rig=result.rig().orElseThrow();
        assertEquals(new Vec3(.5,0,0),v.position());assertEquals(6,v.faceIndices().size());
        assertEquals("a",rig.byId().get(v.id()).parentId().orElseThrow());
        assertEquals(v.id(),rig.byId().get("b").parentId().orElseThrow());
        t.rig().modelBind().forEach((id,m)->assertEquals(m,rig.modelBind().get(id)));
        assertSame(t.rig().byId().get("side"),rig.byId().get("side"));
        assertEquals(Evidence.Origin.VIRTUAL,rig.byId().get(v.id()).evidence().origin());
        assertSame(t,result.original());assertEquals(hash,SnapshotFingerprint.of(t));
    }
    @Test void allThreeActionsShareOneVirtualAndOrderIndependent(){
        var t=target(true,0);var s=source(.5);
        var a=demand(Action.GUARD_BREAK,s,t,"bend");var b=demand(Action.EXECUTION,s,t,"bend");var c=demand(Action.ASSASSINATION,s,t,"bend");
        var r=augment(t,List.of(c,a,b));var r2=augment(t,List.of(b,c,a));
        assertEquals(Status.SUCCESS,r.status(),r.reason());assertEquals(1,r.virtuals().size());assertEquals(3,r.bindings().size());
        assertEquals(1,r.bindings().stream().map(Binding::targetId).distinct().count());
        assertEquals(r.virtuals(),r2.virtuals());assertEquals(r.bindings(),r2.bindings());assertEquals(r.rig().orElseThrow().joints(),r2.rig().orElseThrow().joints());
    }
    @Test void distinctSlotsOnSameSegmentAreOrdered(){
        var t=target(true,0);var r=augment(t,List.of(demand(Action.GUARD_BREAK,source(.75),t,"later"),demand(Action.EXECUTION,source(.25),t,"earlier")));
        assertEquals(Status.SUCCESS,r.status(),r.reason());assertEquals(2,r.virtuals().size());
        var v=r.virtuals().stream().sorted(Comparator.comparingDouble(Virtual::fraction)).toList();
        assertEquals(v.get(0).id(),r.rig().orElseThrow().byId().get(v.get(1).id()).parentId().orElseThrow());
    }
    @Test void conflictingSlotIsAtomic(){
        var t=target(true,0);failed(augment(t,List.of(demand(Action.GUARD_BREAK,source(.25),t,"same"),demand(Action.EXECUTION,source(.75),t,"same"))),Status.CONFLICT);
    }
    @Test void openOrDisplacedGeometryDoesNotAuthorize(){
        failed(run(source(.5),target(false,0)),Status.PENDING);
        failed(run(source(.5),target(true,2)),Status.PENDING);
    }
    @Test void missingMeshDoesNotAuthorize(){
        var t=model("target",j("a",null,0,0,0),j("b","a",2,0,0));failed(run(source(.5),t),Status.PENDING);
    }
    @Test void ambiguousRequiredJointIsNotForced(){
        var s=source(.5);var t=target(true,0);failed(augment(t,List.of(new Request(Action.GUARD_BREAK,"candidate",s,
                anchors(s,t,Map.of("a","a","b","b"),Set.of("mid")),List.of(new Required("mid","bend"))))),Status.PENDING);
    }
    @Test void sourceOnlyBranchWithoutAnchorIsNotInvented(){
        var s=model("source",j("a",null,0,0,0),j("b","a",1,0,0),j("mid","a",0,1,0));failed(run(s,target(true,0)),Status.PENDING);
    }
    @Test void degenerateAndZeroLengthSourceRejectedAsUnresolved(){
        failed(run(source(0),target(true,0)),Status.PENDING);failed(run(source(1),target(true,0)),Status.PENDING);
    }
    @Test void staleMatchRejected(){
        var t=target(true,0);var s=source(.5);var req=demand(Action.GUARD_BREAK,s,t,"bend");
        var newer=new ModelSnapshot(t.provider(),t.modelId(),t.variant(),1,t.sourceFrame(),t.rig(),t.mesh(),t.evidence());
        failed(augment(newer,List.of(req)),Status.REJECTED);
    }
    @Test void duplicateCandidateAndDuplicateDemandHandling(){
        var t=target(true,0);var s=source(.5);var req=demand(Action.GUARD_BREAK,s,t,"bend");
        failed(augment(t,List.of(req,req)),Status.CONFLICT);
        var repeated=new Request(req.action(),req.candidate(),s,req.match(),List.of(req.required().get(0),req.required().get(0)));
        assertEquals(1,augment(t,List.of(repeated)).bindings().size());
    }
    @Test void exactExistingMappingNeedsNoGeometry(){
        var s=source(.5);var r=augment(s,List.of(new Request(Action.GUARD_BREAK,"exact",s,RigMatcher.compare(s,s),List.of(new Required("mid","bend")))));
        assertEquals(Status.SUCCESS,r.status(),r.reason());assertSame(s.rig(),r.rig().orElseThrow());assertTrue(r.virtuals().isEmpty());
    }
    @Test void competingDistalAnchorsAreUnresolved(){
        var s=model("fork",j("a",null,0,0,0),j("mid","a",.5,0,0),j("b","mid",.5,0,0),j("c","mid",0,1,0));
        var t=target(true,0);
        var r=new Request(Action.GUARD_BREAK,"fork",s,anchors(s,t,Map.of("a","a","b","b","c","side"),Set.of()),List.of(new Required("mid","bend")));
        failed(augment(t,List.of(r)),Status.PENDING);
    }
}
