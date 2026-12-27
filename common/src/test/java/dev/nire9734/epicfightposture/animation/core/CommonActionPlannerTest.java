package dev.nire9734.epicfightposture.animation.core;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.core.ActionAssetIndex.*;
import static dev.nire9734.epicfightposture.animation.core.CommonActionPlanner.*;
import static dev.nire9734.epicfightposture.animation.core.RigAugmenter.Action;
import static dev.nire9734.epicfightposture.animation.core.RigMatcherTest.*;

class CommonActionPlannerTest {
    static Key k(String id){return new Key("fixture",id);}
    static Map<Fact,Evidence.Observation<String>> facts(){
        var m=new EnumMap<Fact,Evidence.Observation<String>>(Fact.class);
        for(Fact f:Fact.values())m.put(f,Evidence.Observation.present("fixture "+f,E));return m;
    }
    static Asset asset(String id,ModelSnapshot m,String joint){
        return new Asset(k(id),Optional.empty(),Optional.empty(),Optional.of(new Canonical(m,
                PoseClipTest.clip(m.rig(),joint,PoseClip.Interpolation.SLERP))),"fixture");
    }
    static Choice choice(String id,Action a,String victim,String joint,String slot){
        return new Choice(k(id),a,k(victim),a==Action.GUARD_BREAK?Optional.empty():Optional.of(k("actor")),
                Role.EXPLICIT_PROVIDER,facts(),a==Action.GUARD_BREAK?Optional.empty():Optional.of(new PairTiming(Vec3.ZERO,0,20)),
                List.of(new RigAugmenter.Required(joint,slot)),Set.of());
    }
    static List<Choice> choices(){return List.of(choice("g",Action.GUARD_BREAK,"victim","a","shared"),
            choice("e",Action.EXECUTION,"victim","a","shared"),choice("a",Action.ASSASSINATION,"victim","a","shared"));}
    static List<Asset> assets(ModelSnapshot t){return List.of(asset("victim",t,"a"),asset("actor",t,"a"));}
    static ActionAssetIndex index(ModelSnapshot t,List<Choice> c){return new ActionAssetIndex(1,assets(t),c,List.of(),true);}
    static Policy policy(List<Choice> c){var m=new EnumMap<Action,Set<Key>>(Action.class);
        for(Action a:Action.values())if(a!=Action.GUARD_BREAK){
            var set=new HashSet<Key>();for(var x:c)if(x.action()==a)set.add(x.key());m.put(a,set);}
        return new Policy(1,false,m);
    }
    static Result run(ModelSnapshot t,List<Choice> c){return search(index(t,c),t,policy(c),Budget.defaults());}
    static Composition success(Result r){assertEquals(Status.TECHNICAL_SUCCESS,r.status(),r.failures().toString());return r.composition().orElseThrow();}
    @Test void exactThreeActionsShareOneRigAndMesh(){
        var t=MeshSkinnerTest.box(0,2);var before=SnapshotFingerprint.of(t);var r=run(t,choices());var c=success(r);
        assertEquals(1,r.combinations());assertEquals(3,c.motions().size());
        for(var m:c.motions().values()){
            assertSame(c.rig().rig().orElseThrow(),m.clip().clip().orElseThrow().rig());
            assertTrue(m.match().exactRig());assertTrue(m.cpuSamples()>60);assertTrue(m.maxDisplacement()>0);
        }
        assertSame(c.rig().rig().orElseThrow(),c.mesh().mesh().orElseThrow().rig());
        assertEquals(before,SnapshotFingerprint.of(t));
        System.out.println("F8_NUMERIC exact three actions combinations="+r.combinations()+" vertexSamples="+r.vertexSamples()+" bind="+c.mesh().metrics().orElseThrow().maxBindPositionError());
    }
    @Test void differingRigsShareTarget(){
        var t=MeshSkinnerTest.box(0,2);
        var s1=model("one",j("a",null,0,0,0),j("b","a",3,0,0),j("side","a",0,1,1));
        var s2=model("two",j("a",null,0,0,0),j("b","a",4,0,0),j("side","a",0,2,2));
        var c=List.of(choice("g",Action.GUARD_BREAK,"victim","a","shared"),choice("e",Action.EXECUTION,"s1","a","shared"),choice("a",Action.ASSASSINATION,"s2","a","shared"));
        var assets=new ArrayList<>(assets(t));assets.add(asset("s1",s1,"a"));assets.add(asset("s2",s2,"a"));
        var r=search(new ActionAssetIndex(1,assets,c,List.of(),true),t,policy(c),Budget.defaults());
        var x=success(r);assertTrue(!x.motions().get(Action.EXECUTION).match().exactRig());
        assertTrue(!x.motions().get(Action.ASSASSINATION).match().exactRig());
        System.out.println("F8_NUMERIC three source rigs samples="+r.vertexSamples()+" virtuals="+x.rig().virtuals().size());
    }
    @Test void conflictBacktracksAndKeepsStableOrder(){
        var t=MeshSkinnerTest.box(0,2);var cs=new ArrayList<>(choices());
        cs.add(choice("0bad",Action.GUARD_BREAK,"victim","b","shared"));
        var r=run(t,cs);var c=success(r);assertEquals(2,r.combinations());
        assertEquals(k("g"),c.motions().get(Action.GUARD_BREAK).choice().key());
        assertEquals("RIG",r.failures().get(0).stage());
        Collections.reverse(cs);var r2=run(t,cs);assertEquals(r.failures(),r2.failures());
        for(var a:Action.values())assertEquals(c.motions().get(a).clip().identity(),success(r2).motions().get(a).clip().identity());
    }
    @Test void exactPrecedesLexicallyEarlierNonExact(){
        var t=MeshSkinnerTest.box(0,2);var s=model("other",j("a",null,0,0,0),j("b","a",3,0,0),j("side","a",0,1,1));
        var cs=new ArrayList<>(choices());cs.add(choice("0other",Action.GUARD_BREAK,"other","a","shared"));
        var as=new ArrayList<>(assets(t));as.add(asset("other",s,"a"));
        var r=search(new ActionAssetIndex(1,as,cs,List.of(),true),t,policy(cs),Budget.defaults());
        assertEquals(k("g"),success(r).motions().get(Action.GUARD_BREAK).choice().key());assertEquals(1,r.combinations());
    }
    @Test void providerIdentitySeparateAndDuplicateRejected(){
        var t=MeshSkinnerTest.box(0,2);var a=asset("victim",t,"a");
        var b=new Asset(new Key("another","victim"),a.rawRig(),a.rawClip(),a.canonical(),"other provider");
        var i=new ActionAssetIndex(1,List.of(a,b),List.of(),List.of(),true);
        assertEquals(2,i.assets().size());assertTrue(!a.key().stable().equals(b.key().stable()));
        assertEquals(a.canonical().orElseThrow().clipFingerprint(),b.canonical().orElseThrow().clipFingerprint());
        assertNotEquals(a.canonical().orElseThrow().clipFingerprint(),asset("different",t,"b").canonical().orElseThrow().clipFingerprint());
        assertThrows(IllegalArgumentException.class,()->new ActionAssetIndex(1,List.of(a,a),List.of(),List.of(),true));
    }
    @Test void missingActionPending(){
        var t=MeshSkinnerTest.box(0,2);var r=run(t,choices().subList(0,2));
        assertEquals(Status.PENDING,r.status());assertTrue(r.composition().isEmpty());
    }
    @Test void unknownContractNotScoredAsSuccess(){
        var t=MeshSkinnerTest.box(0,2);var cs=new ArrayList<>(choices());var c=cs.remove(2);
        var fs=facts();fs.remove(Fact.DEATH);
        cs.add(new Choice(c.key(),c.action(),c.victim(),c.actor(),c.role(),fs,c.timing(),c.required(),c.passiveSource()));
        var r=run(t,cs);assertEquals(Status.PENDING,r.status());
        assertTrue(r.failures().stream().anyMatch(f->f.reason().contains("DEATH")));
    }
    @Test void pairScopeNeverSubstitutesUnrelatedAllowedAction(){
        var t=MeshSkinnerTest.box(0,2);var cs=choices();
        var r=search(index(t,cs),t,new Policy(1,false,Map.of(Action.EXECUTION,Set.of(k("a")),Action.ASSASSINATION,Set.of(k("e")))),Budget.defaults());
        assertEquals(Status.PENDING,r.status());assertEquals(0,r.combinations());
    }
    @Test void nativePathProtectedEvenWithIncompleteIndex(){
        var t=MeshSkinnerTest.box(0,2);var i=new ActionAssetIndex(1,List.of(),List.of(),List.of("unknown"),false);
        assertEquals(Status.PROTECTED,search(i,t,new Policy(1,true,Map.of()),Budget.defaults()).status());
    }
    @Test void budgetsAndConflictNoPartial(){
        var t=MeshSkinnerTest.box(0,2);var cs=new ArrayList<>(choices());cs.add(choice("0bad",Action.GUARD_BREAK,"victim","b","shared"));
        var i=index(t,cs);var p=policy(cs);var clip=ClipRetargeter.Options.defaults(60);
        for(var b:List.of(new Budget(1,10,1000000,clip),new Budget(10,1,1000000,clip),new Budget(10,10,1,clip))){
            var r=search(i,t,p,b);assertEquals(Status.BUDGET,r.status(),r.failures().toString());assertTrue(r.composition().isEmpty());
        }
    }
    @Test void reloadInvalidatesOldResultAndSelection(){
        var t=MeshSkinnerTest.box(0,2);var cs=choices();var i=index(t,cs);var cat=new Catalog();cat.publish(i);
        var r=search(i,t,policy(cs),Budget.defaults());success(r);assertTrue(cat.isCurrent(r));
        var next=new ActionAssetIndex(2,assets(t),cs,List.of(),true);cat.publish(next);
        assertTrue(!cat.isCurrent(r));assertTrue(!cat.isCurrent(i));assertEquals(Status.PENDING,search(next,t,policy(cs),Budget.defaults()).status());
        assertThrows(IllegalArgumentException.class,()->cat.publish(i));
    }
    @Test void unresolvedRequiredJointNotInvented(){
        var t=MeshSkinnerTest.box(0,2);var cs=new ArrayList<>(choices());cs.set(0,choice("g",Action.GUARD_BREAK,"victim","missing","shared"));
        var r=run(t,cs);assertEquals(Status.REJECTED,r.status());assertTrue(r.composition().isEmpty());
    }
    @Test void pendingRegisteredPairIsRetainedWithoutInventingParticipant(){
        var t=MeshSkinnerTest.box(0,2);var cs=choices().subList(0,2);
        var pending=new PendingChoice(k("a"),Action.ASSASSINATION,Role.CE_REGISTERED_PAIR,Optional.empty(),Optional.empty(),
                Optional.of(new PairTiming(Vec3.ZERO,0,20)),"unresolved accessor");
        var i=new ActionAssetIndex(1,assets(t),cs,List.of(pending),List.of(),true);
        assertEquals(List.of(pending),i.pending(Action.ASSASSINATION));
        var p=policy(choices());var r=search(i,t,p,Budget.defaults());
        assertEquals(Status.PENDING,r.status());assertTrue(r.failures().stream().anyMatch(f->f.reason().equals("unresolved accessor")));
        assertThrows(IllegalArgumentException.class,()->new ActionAssetIndex(1,assets(t),choices(),List.of(pending),List.of(),true));
    }
    @Test void explicitContractEnrichmentCannotReplaceObservedFacts(){
        var t=MeshSkinnerTest.box(0,2);var cs=new ArrayList<>(choices());var c=cs.remove(2);var f=facts();f.remove(Fact.REUSE);
        var observed=new Choice(c.key(),c.action(),c.victim(),c.actor(),c.role(),f,c.timing(),c.required(),c.passiveSource());cs.add(observed);
        var i=index(t,cs);assertEquals(Status.PENDING,search(i,t,policy(cs),Budget.defaults()).status());
        assertThrows(IllegalArgumentException.class,()->i.withContract(observed,Map.of(Fact.ROLE,Evidence.Observation.present("rewrite",E)),c.required(),Set.of()));
        var next=i.withContract(observed,Map.of(Fact.REUSE,facts().get(Fact.REUSE)),c.required(),Set.of());
        success(search(next,t,policy(cs),Budget.defaults()));
        assertThrows(IllegalArgumentException.class,()->next.withContract(observed,Map.of(),c.required(),Set.of()));
    }

    @Test void nonzeroMissingChainWithoutDecisiveF3AnchorsStaysPending(){
        var t=MeshSkinnerTest.box(0,2);var s=RigAugmenterTest.source(.5);
        var cs=new ArrayList<>(choices());cs.set(0,choice("g",Action.GUARD_BREAK,"missing-chain","mid","bend"));
        var as=new ArrayList<>(assets(t));as.add(asset("missing-chain",s,"mid"));
        var r=search(new ActionAssetIndex(1,as,cs,List.of(),true),t,policy(cs),Budget.defaults());
        assertEquals(Status.PENDING,r.status(),r.failures().toString());assertTrue(r.composition().isEmpty());
        System.out.println("F8_NUMERIC nonzero missing chain "+r.failures());
    }

}
