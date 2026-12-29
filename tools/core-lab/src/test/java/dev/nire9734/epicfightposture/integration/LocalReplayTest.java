package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LocalReplayTest {
    static LocalReplay.Input fixture() {
        var e=new Evidence(Evidence.Origin.AUTHORED,"synthetic","roundtrip");
        var rig=new Rig(List.of(new Rig.Joint("r","root",Optional.empty(),Rig.Role.COMPONENT_ROOT,
                AffineTransform.IDENTITY,Evidence.Observation.present(Vec3.ZERO,e),e)));
        var v=new ArrayList<Mesh.Vertex>();
        for(var p:List.of(Vec3.ZERO,new Vec3(1,0,0),new Vec3(0,1,0)))
            v.add(new Mesh.Vertex(p,Evidence.Observation.present(new Vec3(0,0,1),e),
                    Evidence.Observation.present(List.of(new Mesh.Uv(p.x(),p.y())),e),Evidence.Observation.unknown(e),
                    new Mesh.Skin(Mesh.Skin.Kind.RIGID,List.of(new Mesh.Influence("r",1)),e),e));
        var mesh=new Mesh(rig,v,List.of(new Mesh.Face(List.of(0,1,2),Evidence.Observation.present("r",e),
                Evidence.Observation.unknown(e),Evidence.Observation.absent(e),e)),e);
        var model=new ModelSnapshot("synthetic","test",Evidence.Observation.unknown(e),2,
                Evidence.Observation.present(CoordinateFrame.CANONICAL,e),rig,Evidence.Observation.present(mesh,e),e);
        return new LocalReplay.Input("test",model,model,List.of(new SegmentMotion.Sample(0,Pose.bind(rig),0),
                new SegmentMotion.Sample(1,new Pose(rig,Map.of("r",AffineTransform.translation(new Vec3(.2,.3,.4)))),1e-8)));
    }
    @Test void roundtripAndCorruption() throws IOException {
        var folder=Files.createTempDirectory("efpi-replay-test");
        var file=folder.resolve("fixture.efpireplay");
        try {
            var expected=fixture();LocalReplay.write(file,expected);var actual=LocalReplay.read(file);
            assertEquals(SnapshotFingerprint.of(expected.source()),SnapshotFingerprint.of(actual.source()));
            assertEquals(SnapshotFingerprint.of(expected.target()),SnapshotFingerprint.of(actual.target()));
            assertEquals(expected.samples().get(1).pose().local(),actual.samples().get(1).pose().local());
            assertEquals(expected.samples().get(1).matrixUncertainty(),actual.samples().get(1).matrixUncertainty());
            assertThrows(IOException.class,()->LocalReplay.write(file,expected));
            var bytes=Files.readAllBytes(file);
            Files.write(file,Arrays.copyOf(bytes,bytes.length-1));
            assertThrows(IOException.class,()->LocalReplay.read(file));
            Files.write(file,Arrays.copyOf(bytes,bytes.length+1));
            assertThrows(IOException.class,()->LocalReplay.read(file));
            bytes[2]^=1;Files.write(file,bytes);
            assertThrows(IOException.class,()->LocalReplay.read(file));
        } finally {Files.deleteIfExists(file);Files.deleteIfExists(folder);}
    }
}
