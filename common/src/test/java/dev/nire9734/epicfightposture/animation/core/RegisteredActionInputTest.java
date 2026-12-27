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
