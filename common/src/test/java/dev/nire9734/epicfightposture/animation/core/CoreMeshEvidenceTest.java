package dev.nire9734.epicfightposture.animation.core;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.core.CoreRigPoseTest.*;
import static dev.nire9734.epicfightposture.animation.core.CoreMathTest.*;

class CoreMeshEvidenceTest {
    private static Mesh.Vertex vertex(Vec3 p,Mesh.Skin skin) {
        return new Mesh.Vertex(p,Evidence.Observation.present(new Vec3(0,0,1),AUTH),
                Evidence.Observation.present(List.of(new Mesh.Uv(p.x(),p.y()),new Mesh.Uv(0.5,0.5)),AUTH),
                Evidence.Observation.absent(AUTH),skin,AUTH);
    }
    private static Mesh.Skin weighted() {
        return new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,List.of(new Mesh.Influence("body",0.25),new Mesh.Influence("right-12",0.75)),AUTH);
    }
    private static Mesh.Face face(List<Integer> indices,String owner) {
        return new Mesh.Face(indices,Evidence.Observation.present(owner,AUTH),
                Evidence.Observation.present("material-A",AUTH),Evidence.Observation.unknown(UNKNOWN),AUTH);
    }
    @Test void meshRetainsPolygonOrderAttributesAndAuthoredWeights() {
        Rig rig=fixture();
        Mesh mesh=new Mesh(rig,List.of(vertex(Vec3.ZERO,weighted()),vertex(new Vec3(1,0,0),weighted()),
                vertex(new Vec3(1,1,0),weighted()),vertex(new Vec3(0,1,0),weighted())),
                List.of(face(List.of(3,2,1,0),"body")),AUTH);
        assertEquals(List.of(3,2,1,0),mesh.faces().get(0).indices());
        assertEquals("material-A",mesh.faces().get(0).material().value().orElseThrow());
        assertEquals(Evidence.Observation.State.UNKNOWN,mesh.faces().get(0).textureLayer().state());
        assertEquals(2,mesh.vertices().get(1).uvSets().value().orElseThrow().size());
        assertEquals(0.75,mesh.vertices().get(0).skin().influences().get(1).weight(),EPS);
        // Bind skinning identity; this is an analytical check, not a mesh deformation engine.
        Pose bind=Pose.bind(rig);
        for(Mesh.Vertex v:mesh.vertices()) {
            Vec3 p=Vec3.ZERO;
            for(Mesh.Influence w:v.skin().influences())
                p=p.add(bind.model().get(w.jointId()).multiply(rig.inverseModelBind().get(w.jointId())).transformPoint(v.position()).scale(w.weight()));
            vector(v.position(),p);
        }
    }
    @Test void absentUnknownAndObservedEmptyGeometryAreDistinct() {
        Rig rig=fixture();
        var unknown=new ModelSnapshot("fixture","mob",Evidence.Observation.unknown(UNKNOWN),2,
                Evidence.Observation.unknown(UNKNOWN),rig,Evidence.Observation.unknown(UNKNOWN),AUTH);
        var absent=new ModelSnapshot("fixture","mob",Evidence.Observation.absent(AUTH),2,
                Evidence.Observation.present(CoordinateFrame.CANONICAL,AUTH),rig,Evidence.Observation.absent(AUTH),AUTH);
        var empty=new ModelSnapshot("fixture","mob",Evidence.Observation.present("variant-A",AUTH),2,
                Evidence.Observation.present(CoordinateFrame.CANONICAL,AUTH),rig,
                Evidence.Observation.present(new Mesh(rig,List.of(),List.of(),AUTH),AUTH),AUTH);
        assertEquals(Evidence.Observation.State.UNKNOWN,unknown.mesh().state());
        assertEquals(Evidence.Observation.State.ABSENT,absent.mesh().state());
        assertTrue(empty.mesh().value().orElseThrow().vertices().isEmpty());
    }
    @Test void rigidAndUnknownSkinAreNotConflated() {
        Mesh.Skin rigid=new Mesh.Skin(Mesh.Skin.Kind.RIGID,List.of(new Mesh.Influence("body",1)),AUTH);
        Mesh.Skin unknown=new Mesh.Skin(Mesh.Skin.Kind.UNKNOWN,List.of(),UNKNOWN);
        Mesh.Skin unskinned=new Mesh.Skin(Mesh.Skin.Kind.UNSKINNED,List.of(),AUTH);
        assertEquals(1,rigid.influences().size());
        assertNotEquals(unknown.kind(),unskinned.kind());
        assertThrows(IllegalArgumentException.class,()->new Mesh.Skin(Mesh.Skin.Kind.UNKNOWN,rigid.influences(),UNKNOWN));
        assertThrows(IllegalArgumentException.class,()->new Mesh.Skin(Mesh.Skin.Kind.RIGID,weighted().influences(),AUTH));
    }
    @Test void invalidWeightsAndReferencesFailClosed() {
        assertThrows(IllegalArgumentException.class,()->new Mesh.Influence("body",-0.01));
        assertThrows(IllegalArgumentException.class,()->new Mesh.Influence("body",Double.NaN));
        assertThrows(IllegalArgumentException.class,()->new Mesh.Influence("body",1.01));
        assertThrows(IllegalArgumentException.class,()->new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,List.of(new Mesh.Influence("body",0.5)),AUTH));
        assertThrows(IllegalArgumentException.class,()->new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,List.of(new Mesh.Influence("body",0.5),new Mesh.Influence("body",0.5)),AUTH));
        Rig rig=fixture();
        Mesh.Skin wrong=new Mesh.Skin(Mesh.Skin.Kind.RIGID,List.of(new Mesh.Influence("absent",1)),AUTH);
        assertThrows(IllegalArgumentException.class,()->new Mesh(rig,List.of(vertex(Vec3.ZERO,wrong)),List.of(),AUTH));
        assertThrows(IllegalArgumentException.class,()->new Mesh(rig,List.of(vertex(Vec3.ZERO,weighted())),List.of(face(List.of(0,0,1),"body")),AUTH));
        assertThrows(IllegalArgumentException.class,()->new Mesh(rig,List.of(vertex(Vec3.ZERO,weighted())),List.of(face(List.of(0,0,-1),"body")),AUTH));
        assertThrows(IllegalArgumentException.class,()->new Mesh(rig,List.of(vertex(Vec3.ZERO,weighted())),List.of(face(List.of(0,0,0),"absent")),AUTH));
        assertThrows(IllegalArgumentException.class,()->face(List.of(0,1),"body"));
        assertThrows(IllegalArgumentException.class,()->new Mesh.Uv(Double.NaN,0));
        assertThrows(IllegalArgumentException.class,()->new Mesh.Color(0,0,0,Double.POSITIVE_INFINITY));
    }
    @Test void noGpuInfluenceLimitOrSilentRenormalization() {
        Rig rig=new Rig(List.of(joint("a","",null,Vec3.ZERO),joint("b","","a",Vec3.ZERO),
                joint("c","","a",Vec3.ZERO),joint("d","","a",Vec3.ZERO),joint("e","","a",Vec3.ZERO)));
        var influences=List.of(new Mesh.Influence("a",0.2),new Mesh.Influence("b",0.2),
                new Mesh.Influence("c",0.2),new Mesh.Influence("d",0.2),new Mesh.Influence("e",0.2000001));
        Mesh.Skin skin=new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,influences,AUTH);
        Mesh mesh=new Mesh(rig,List.of(vertex(Vec3.ZERO,skin)),List.of(),AUTH);
        assertEquals(influences,mesh.vertices().get(0).skin().influences());
    }
    @Test void meshAndNestedCollectionsAreDefensivelyCopied() {
        List<Mesh.Uv> uv=new ArrayList<>(List.of(new Mesh.Uv(1,2)));
        List<Mesh.Influence> weights=new ArrayList<>(weighted().influences());
        Mesh.Skin skin=new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,weights,AUTH);
        Mesh.Vertex v=new Mesh.Vertex(Vec3.ZERO,Evidence.Observation.unknown(UNKNOWN),
                Evidence.Observation.present(uv,AUTH),Evidence.Observation.unknown(UNKNOWN),skin,AUTH);
        List<Integer> indices=new ArrayList<>(List.of(0,0,0));
        List<Mesh.Face> faces=new ArrayList<>(List.of(face(indices,"body")));
        List<Mesh.Vertex> vertices=new ArrayList<>(List.of(v));
        Mesh mesh=new Mesh(fixture(),vertices,faces,AUTH);
        uv.clear(); weights.clear(); indices.clear(); faces.clear(); vertices.clear();
        assertEquals(1,mesh.vertices().size());
        assertEquals(1,v.uvSets().value().orElseThrow().size());
        assertEquals(2,skin.influences().size());
        assertEquals(3,mesh.faces().get(0).indices().size());
        assertThrows(UnsupportedOperationException.class,()->mesh.faces().clear());
        assertThrows(UnsupportedOperationException.class,()->v.uvSets().value().orElseThrow().clear());
        assertThrows(UnsupportedOperationException.class,()->skin.influences().clear());
    }
    @Test void observationsAndSnapshotRejectInconsistentReferences() {
        assertThrows(IllegalArgumentException.class,()->new Evidence.Observation<>(Evidence.Observation.State.PRESENT,Optional.empty(),AUTH));
        assertThrows(IllegalArgumentException.class,()->new Evidence.Observation<>(Evidence.Observation.State.UNKNOWN,Optional.of("fake"),UNKNOWN));
        assertEquals(Evidence.Origin.UNKNOWN,Evidence.Observation.present("known value, unclear origin",UNKNOWN).evidence().origin());
        Rig r=fixture();
        assertThrows(IllegalArgumentException.class,()->new ModelSnapshot("fixture","mob",Evidence.Observation.unknown(UNKNOWN),1,
                Evidence.Observation.unknown(UNKNOWN),r,Evidence.Observation.present(new Mesh(fixture(),List.of(),List.of(),AUTH),AUTH),AUTH));
        assertThrows(IllegalArgumentException.class,()->new ModelSnapshot("fixture","mob",Evidence.Observation.unknown(UNKNOWN),-1,
                Evidence.Observation.unknown(UNKNOWN),r,Evidence.Observation.absent(AUTH),AUTH));
    }
}
