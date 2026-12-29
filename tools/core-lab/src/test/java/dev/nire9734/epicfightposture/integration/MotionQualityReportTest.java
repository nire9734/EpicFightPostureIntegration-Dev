package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import org.junit.jupiter.api.Test;

import java.io.StringWriter;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MotionQualityReportTest {
    @Test void singleJointResponseSeparatesReverseMissingLeakedAndDisplacedPivot() {
        var mesh = LocalReplayTest.fixture().source().mesh().value().orElseThrow();
        var baseline = CpuSkinner.deform(mesh, Pose.bind(mesh.rig())).vertices();
        var vertices = List.of(0, 1, 2);
        var axis = new Vec3(0, 0, 1);
        var ideal = MotionQualityReport.rotationAbout(axis, Math.PI / 6, Vec3.ZERO);
        var reverse = MotionQualityReport.rotationAbout(axis, -Math.PI / 6, Vec3.ZERO);
        var displaced = MotionQualityReport.rotationAbout(axis, Math.PI / 6, new Vec3(.25, 0, 0));

        var correct = MotionQualityReport.response(vertices, baseline, skin(mesh, ideal),
            i -> ideal.transformPoint(baseline.get(i).position()));
        var reversed = MotionQualityReport.response(vertices, baseline, skin(mesh, reverse),
            i -> ideal.transformPoint(baseline.get(i).position()));
        var missing = MotionQualityReport.response(vertices, baseline, baseline,
            i -> ideal.transformPoint(baseline.get(i).position()));
        var leaked = MotionQualityReport.response(vertices, baseline, skin(mesh, ideal), i -> baseline.get(i).position());
        var displacedPivot = MotionQualityReport.response(vertices, baseline, skin(mesh, displaced),
            i -> ideal.transformPoint(baseline.get(i).position()));

        assertEquals("within_tolerance", correct.finding());
        assertEquals(1, correct.signedGain(), 1e-12);
        assertEquals("opposed_motion", reversed.finding());
        assertEquals("missing_motion", missing.finding());
        assertEquals("unexpected_motion", leaked.finding());
        assertEquals("axis_or_pivot_residual", displacedPivot.finding());
        assertEquals(.5 * Math.sin(Math.PI / 12), displacedPivot.residualRms(), 1e-12);
    }

    @Test void clipMeasuresScaleAtTheRightFrameWithoutTreatingItAsAnAdmissionFailure() throws Exception {
        var model = LocalReplayTest.fixture().source();
        var mesh = model.mesh().value().orElseThrow();
        var output = new StringWriter();
        var clip = new MotionQualityReport(output, "control", mesh).clip("stretch");
        clip.sample(0, 0, Pose.bind(mesh.rig()));
        var stretch = AffineTransform.fromColumns(new Vec3(2, 0, 0), new Vec3(0, 2, 0), new Vec3(0, 0, 2), Vec3.ZERO);
        clip.sample(1, 0.1, new Pose(mesh.rig(), Map.of("r", stretch)));
        assertThrows(IllegalArgumentException.class, () -> clip.sample(2, .1, Pose.bind(mesh.rig())));
        clip.finish();

        assertTrue(output.toString().contains("\"metric\":\"edgeRatioDeparture\",\"value\":1.0,\"frame\":1"));
        assertTrue(output.toString().contains("\"metric\":\"areaRatioDeparture\",\"value\":3.0,\"frame\":1"));
        assertTrue(output.toString().contains("\"interpretation\":\"review_with_reference\""));
    }

    private static List<CpuSkinner.Vertex> skin(Mesh mesh, AffineTransform root) {
        return CpuSkinner.deform(mesh, new Pose(mesh.rig(), Map.of("r", root))).vertices();
    }
}
