package dev.nire9734.epicfightposture.animation.core;

import com.github.L_Ender.lionfishapi.client.model.tools.AdvancedEntityModel;
import com.github.L_Ender.lionfishapi.client.model.tools.AdvancedModelBox;
import com.github.L_Ender.lionfishapi.client.model.tools.BasicModelPart;
import dev.nire9734.epicfightposture.compat.humanoid.client.LionfishSnapshotAdapter;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import software.bernie.geckolib.cache.object.*;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ProviderSnapshotInputTest {
    private static final Evidence E=new Evidence(Evidence.Origin.AUTHORED,"test","provider input fixture");

    @Test void realLionfishCubeAndHierarchy() {
        LionfishFixture model=new LionfishFixture();
        var snapshot=LionfishSnapshotAdapter.capture(model,"test:lionfish",Evidence.Observation.present("v",E),0);
        assertEquals(2,snapshot.rig().joints().size());
        var mesh=snapshot.mesh().value().orElseThrow();
        assertEquals(6,mesh.faces().size());
        assertEquals(24,mesh.vertices().size());
        assertTrue(mesh.vertices().stream().allMatch(v->v.uvSets().value().isPresent()));
        assertEquals(new Vec3(-.5,1.25,0),snapshot.rig().modelBind().get("r0/0").translation());
        assertEquals(SnapshotFingerprint.of(snapshot),SnapshotFingerprint.of(LionfishSnapshotAdapter.capture(
                new LionfishFixture(),"test:lionfish",Evidence.Observation.present("v",E),0)));
    }
    static final class LionfishFixture extends AdvancedEntityModel<LivingEntity> {
        final AdvancedModelBox root=new AdvancedModelBox(this,"root"), child=new AdvancedModelBox(this,"asym");
        LionfishFixture() {
            root.addChild(child);
            child.setRotationPoint(8,4,0);
            child.setTextureOffset(0,0).addBox(0,0,0,4,6,2,0,false);
            updateDefaultPose();
        }
        public Iterable<BasicModelPart> parts(){return List.of(root);}
        public AdvancedModelBox root(){return root;}
        @Override public Iterable<AdvancedModelBox> getAllParts(){return List.of(root,child);}
        @Override public void setupAnim(LivingEntity entity,float swing,float amount,float age,float yaw,float pitch){}
    }

    @Test void realGeckoBakedBoneAndQuad() throws Exception {
        // The two supported GeckoLib generations expose the same bone and record
        // contracts but the loader-specific initial-snapshot type differs.
        GeoBone root=bone(null,"root"), child=bone(root,"asym");
        if(!root.getChildBones().contains(child))root.getChildBones().add(child);
        child.setPosX(4);child.setPosY(8);
        GeoBone.class.getMethod("saveInitialSnapshot").invoke(root);
        GeoBone.class.getMethod("saveInitialSnapshot").invoke(child);
        GeoVertex[] vertices={
                new GeoVertex(new Vector3f(0,0,0),0,0),
                new GeoVertex(new Vector3f(1,0,0),1,0),
                new GeoVertex(new Vector3f(1,1,0),1,1),
                new GeoVertex(new Vector3f(0,1,0),0,1)};
        GeoQuad quad=record(GeoQuad.class,Map.of("vertices",vertices,"normal",new Vector3f(0,0,1)));
        GeoCube cube=record(GeoCube.class,Map.of("quads",new GeoQuad[]{quad}));
        child.getCubes().add(cube);
        BakedGeoModel model=record(BakedGeoModel.class,Map.of("topLevelBones",List.of(root)));
        Class<?> bridge;
        try {bridge=Class.forName("dev.nire9734.epicfightposture.neoforge.compat.models.GeckoBindPoseTransforms");}
        catch(ClassNotFoundException forge){bridge=Class.forName("dev.nire9734.epicfightposture.compat.humanoid.client.GeckoBindPoseTransforms");}
        Method capture=bridge.getMethod("captureSnapshot",BakedGeoModel.class,String.class,Evidence.Observation.class,long.class);
        child.setPosX(99);
        var snapshot=(ModelSnapshot)capture.invoke(null,model,"test:gecko",Evidence.Observation.present("v",E),2L);
        assertEquals(2,snapshot.rig().joints().size());
        assertEquals(1,snapshot.mesh().value().orElseThrow().faces().size());
        assertEquals(4,snapshot.mesh().value().orElseThrow().vertices().size());
        assertEquals(-.25,snapshot.rig().modelBind().get("r0/0").translation().x(),1e-6);
        assertEquals(.5,snapshot.rig().modelBind().get("r0/0").translation().y(),1e-6);
        assertEquals(99f,child.getPosX());
    }
    private static GeoBone bone(GeoBone parent,String name) throws Exception {
        for(Constructor<?> c:GeoBone.class.getConstructors()) {
            Class<?>[] types=c.getParameterTypes();
            if(types.length<2||types[0]!=GeoBone.class||types[1]!=String.class)continue;
            Object[] args=new Object[types.length];args[0]=parent;args[1]=name;
            for(int i=2;i<args.length;i++) {
                if(types[i]==Boolean.class||types[i]==boolean.class)args[i]=false;
                else if(types[i]==Double.class||types[i]==double.class)args[i]=0d;
                else throw new IllegalStateException("unknown Gecko bone constructor parameter "+types[i]);
            }
            return (GeoBone)c.newInstance(args);
        }
        throw new IllegalStateException("missing Gecko bone constructor");
    }
    private static <T> T record(Class<T> type,Map<String,?> supplied) throws Exception {
        RecordComponent[] components=type.getRecordComponents();
        Class<?>[] types=new Class<?>[components.length];Object[] args=new Object[types.length];
        for(int i=0;i<types.length;i++) {
            types[i]=components[i].getType();String name=components[i].getName();
            if(supplied.containsKey(name))args[i]=supplied.get(name);
            else if(types[i]==boolean.class)args[i]=false;
            else if(types[i]==double.class)args[i]=0d;
            else if(types[i]==float.class)args[i]=0f;
            else if(types[i]==Vector3f.class)args[i]=new Vector3f();
            else if(types[i]==net.minecraft.world.phys.Vec3.class)args[i]=net.minecraft.world.phys.Vec3.ZERO;
            else if(types[i].isEnum())args[i]=types[i].getEnumConstants()[0];
        }
        return type.getDeclaredConstructor(types).newInstance(args);
    }
}
