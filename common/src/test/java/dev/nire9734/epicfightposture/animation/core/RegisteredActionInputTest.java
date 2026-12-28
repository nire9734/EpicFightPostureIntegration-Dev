package dev.nire9734.epicfightposture.animation.core;

import dev.nire9734.epicfightposture.animation.registry.RegisteredActionReader;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import yesman.epicfight.api.animation.AnimationManager;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.core.ActionAssetIndex.*;
import static dev.nire9734.epicfightposture.animation.core.RigAugmenter.Action;

class RegisteredActionInputTest {
    @Test void realMinecraftSpiderThreeSyntheticClips(){
        var target=RigMatchInputTest.spider();
        String root=target.rig().joints().stream().filter(j->j.parentId().isEmpty()).findFirst().orElseThrow().id();
        String leg=target.rig().joints().stream().filter(j->j.name().contains("leg")).findFirst().orElseThrow().id();
        var assets=List.of(CommonActionPlannerTest.asset("victim",target,leg),CommonActionPlannerTest.asset("actor",target,root));
        var choices=Arrays.stream(Action.values()).map(a->CommonActionPlannerTest.choice(a.name(),a,"victim",leg,"actual-leg")).toList();
        var i=new ActionAssetIndex(1,assets,choices,List.of(),true);
        var r=CommonActionPlanner.search(i,target,CommonActionPlannerTest.policy(choices),CommonActionPlanner.Budget.defaults());
        var c=CommonActionPlannerTest.success(r);assertEquals(3,c.motions().size());assertEquals(264,c.mesh().mesh().orElseThrow().vertices().size());
        assertTrue(c.motions().values().stream().allMatch(m->m.maxDisplacement()>0));
        System.out.println("F8_ACTUAL Spider synthetic clips vertexSamples="+r.vertexSamples()+" bind="+c.mesh().metrics().orElseThrow().maxBindPositionError());
    }
    @Test void nativeRegisteredInventoryReadOnly(){
        // JUnit is not a loaded Minecraft client/server: retain actual empty/unavailable
        // observations, rather than inventing registrations or booting side-effectful resolvers.
        Set<String> before=efKeys();Set<String> executions=ceKeys(false),assassinations=ceKeys(true);
        var index=RegisteredActionReader.capture(17);
        assertEquals(17L,index.generation());
        if(before!=null){
            assertEquals(before,efKeys());
            for(var key:index.assets().keySet())assertTrue(before.contains(key.id()));
            if(before.isEmpty())assertFalse(index.complete());
        }else assertFalse(index.complete());
        if(executions!=null)assertEquals(executions,ceKeys(false));
        if(assassinations!=null)assertEquals(assassinations,ceKeys(true));
        for(var c:index.choices(Action.ASSASSINATION)){
            assertNotNull(assassinations);assertTrue(assassinations.contains(c.key().id()));
            assertTrue(c.missing().contains(Fact.REUSE));
        }
        for(var c:index.choices(Action.EXECUTION)){
            assertNotNull(executions);assertTrue(executions.contains(c.key().id()));
            assertFalse(assassinations!=null&&assassinations.contains(c.key().id()));
            assertTrue(c.missing().contains(Fact.SELECTION));
        }
        if(executions!=null&&assassinations!=null){
            var normal=new HashSet<>(executions);normal.removeAll(assassinations);
            for(Action a:List.of(Action.EXECUTION,Action.ASSASSINATION)){
                var actual=new HashSet<String>();
                for(var p:index.pending(a)){assertTrue(actual.add(p.key().id()));assertEquals(Role.CE_REGISTERED_PAIR,p.role());}
                for(var c:index.choices(a))assertTrue(actual.add(c.key().id()));
                assertEquals(a==Action.EXECUTION?normal:assassinations,actual);
            }
        }
        System.out.println("F8_NATIVE EF keys="+count(before)+" CE normal keys="+count(executions)+" CE rear keys="+count(assassinations)
                +" captured="+index.assets().size()+" guard="+index.choices(Action.GUARD_BREAK).size()
                +" execution="+index.choices(Action.EXECUTION).size()+" assassination="+index.choices(Action.ASSASSINATION).size()
                +" pending normal="+index.pending(Action.EXECUTION).size()+" pending rear="+index.pending(Action.ASSASSINATION).size()
                +" observed pending timings="+Arrays.stream(Action.values()).flatMap(a->index.pending(a).stream()).filter(p->p.timing().isPresent()).count()
                +" complete="+index.complete()+" issues="+index.issues());
    }
    @Test void preparationInventoryUsesActualRegistryWithoutTargetOrResolver(){
        var before=efKeys();var normal=ceKeys(false);var rear=ceKeys(true);
        var index=RegisteredActionReader.captureForPreparation(29);
        assertEquals(29,index.generation());
        if(before!=null){assertEquals(before,efKeys());assertTrue(index.assets().keySet().stream().allMatch(k->before.contains(k.id())));}
        if(normal!=null)assertEquals(normal,ceKeys(false));
        if(rear!=null)assertEquals(rear,ceKeys(true));
        assertTrue(index.assets().values().stream().noneMatch(a->a.canonical().isPresent()));
        assertTrue(index.assets().values().stream().filter(a->a.rawClip().isPresent()).count()<=128);
        for(Action action:Action.values())for(var choice:index.choices(action)){
            assertTrue(choice.missing().contains(Fact.SELECTION));
            assertTrue(choice.missing().contains(Fact.REUSE));
            assertEquals(Evidence.Observation.State.UNKNOWN,choice.fact(Fact.SOURCE_DEATH).state());
        }
        if(normal!=null&&rear!=null){
            var n=new HashSet<>(normal);n.removeAll(rear);
            for(Action action:List.of(Action.EXECUTION,Action.ASSASSINATION)){
                var actual=new HashSet<String>();
                for(var choice:index.choices(action))assertTrue(actual.add(choice.key().id()));
                for(var pending:index.pending(action))assertTrue(actual.add(pending.key().id()));
                assertEquals(action==Action.EXECUTION?n:rear,actual);
            }
        }
        var lines=RegisteredActionReader.preparationSummary(index);
        assertEquals(4,lines.size());assertTrue(lines.get(0).contains("publication=NOT_AUTHORIZED"));
        assertTrue(lines.stream().skip(1).allMatch(l->l.contains("runtimeSelection=NOT_EVALUATED")));
        assertEquals(lines,RegisteredActionReader.preparationSummary(index));
        System.out.println("I1_PREP "+lines);
    }
    @Test void preparationReportSeparatesTechnicalCandidateFromRuntimeSelection(){
        var target=MeshSkinnerTest.box(0,2);
        var index=CommonActionPlannerTest.index(target,CommonActionPlannerTest.choices());
        var lines=RegisteredActionReader.preparationSummary(index);
        assertEquals(4,lines.size());assertTrue(lines.get(0).contains("publication=NOT_AUTHORIZED"));
        for(var l:lines.subList(1,4)){
            assertTrue(l.contains("canonicalVictims=1"));
            assertTrue(l.contains("completeFacts=1"));
            assertTrue(l.contains("runtimeSelection=NOT_EVALUATED"));
        }
    }
    @Test void actualAuditCommandExposesPatchFreeInventoryAndPreservesTargetBranch(){
        var dispatcher=new com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack>();
        dev.nire9734.epicfightposture.animation.registry.AnimationAuditCommand.register(dispatcher);
        var audit=dispatcher.getRoot().getChild("efpi_animation_audit");
        assertNotNull(audit);
        assertNotNull(audit.getChild("inventory").getCommand());
        assertNotNull(audit.getChild("target").getCommand());
    }
    @Test void preparationNativeSourceIsDetachedAndNotRuntimeTime(){
        var joint=new yesman.epicfight.api.animation.Joint("a",0,new yesman.epicfight.api.utils.math.OpenMatrix4f());
        var arm=new yesman.epicfight.api.model.Armature("fixture",1,joint,Map.of("a",joint));
        arm.bakeOriginMatrices();
        var clip=EpicFightCoreClipReaderTest.nativeClip();
        var key=new Key("fixture","fixture:raw");
        var source=RegisteredActionReader.inspectNativeSource(key,29,arm,clip);
        assertEquals(29,source.model().generation());assertEquals(1,source.model().rig().joints().size());
        assertEquals(1,source.rawSeconds(),0);assertEquals(1,source.tracks());assertEquals(2,source.keys());
        assertTrue(source.model().mesh().value().isEmpty());
        var asset=new Asset(key,Optional.of(source.rawRig()),Optional.of(source.rawClip()),Optional.empty(),"detached EF fixture");
        var index=new ActionAssetIndex(29,List.of(asset),List.of(),List.of(),true);
        var evidence=new RegisteredActionReader.PreparationEvidence(index,Map.of(key,source));
        var lines=RegisteredActionReader.preparationDetails(evidence,1);
        assertEquals(1,lines.size());assertTrue(lines.get(0).contains("runtimeTime=UNKNOWN"));
        assertEquals(lines,RegisteredActionReader.preparationDetails(evidence,1));
        assertTrue(RegisteredActionReader.preparationDetails(evidence,0).isEmpty());
        assertThrows(IllegalArgumentException.class,()->new RegisteredActionReader.PreparationEvidence(
                new ActionAssetIndex(30,List.of(asset),List.of(),List.of(),true),Map.of(key,source)));
        assertEquals(2,clip.getJointTransforms().get("a").getKeyframes().length);
    }
    @Test void preparationActualInventoryWithRealModelRemainsPendingWithoutAuthority(){
        var evidence=RegisteredActionReader.capturePreparationEvidence(29);
        var result=evidence.assessWithoutAuthority(RigMatchInputTest.spider(),false);
        assertEquals(CommonActionPlanner.Status.PENDING,result.status());assertTrue(result.composition().isEmpty());
        assertEquals(0,result.combinations());
        var detail=RegisteredActionReader.preparationDetails(evidence,64);
        assertTrue(detail.size()<=64);assertEquals(detail,RegisteredActionReader.preparationDetails(evidence,64));
        System.out.println("I1_PREP_DETAIL "+detail);
        System.out.println("I1_PREP_ADMISSION "+result.status()+" combinations="+result.combinations()+" "+result.failures());
    }
    @Test void completeSyntheticContractsCannotReplaceMissingProviderAuthority(){
        var target=MeshSkinnerTest.box(0,2);
        var i=CommonActionPlannerTest.index(target,CommonActionPlannerTest.choices());
        var evidence=new RegisteredActionReader.PreparationEvidence(i,Map.of());
        assertEquals(CommonActionPlanner.Status.PENDING,evidence.assessWithoutAuthority(target,false).status());
        assertEquals(CommonActionPlanner.Status.PROTECTED,evidence.assessWithoutAuthority(target,true).status());
        assertTrue(evidence.assessWithoutAuthority(target,false).composition().isEmpty());
    }
    private static String count(Set<String> s){return s==null?"UNAVAILABLE":Integer.toString(s.size());}
    private static Set<String> efKeys(){
        try{return AnimationManager.getInstance().getAnimations(a->true).keySet().stream().map(Object::toString).collect(java.util.stream.Collectors.toSet());}
        catch(RuntimeException|LinkageError e){return null;}
    }
    private static Set<String> ceKeys(boolean assassination){
        try{return (assassination?ExecutionTypeManager.getAssassinationTypeKeys():ExecutionTypeManager.getExecutionTypeKeys())
                .stream().map(Object::toString).collect(java.util.stream.Collectors.toSet());}
        catch(RuntimeException|LinkageError e){return null;}
    }
    @Test void actualCeTypeGettersOnDetachedFixture(){
        var raw=new ExecutionTypeManager.Type(null,null,new net.minecraft.world.phys.Vec3(.5,1,-2),15,40);
        var t=RegisteredActionReader.timing(raw);
        assertEquals(new Vec3(.5,1,-2),t.offset());assertEquals(15,t.rotationOffset(),0);assertEquals(40,t.totalTicks());
        assertNull(raw.executionAnimation());assertNull(raw.executedAnimation());assertNull(raw.getDeathAnimation(null));
        System.out.println("F8_NATIVE detached CE Type getters "+t+"; no registration or runtime resolver");
    }
}
