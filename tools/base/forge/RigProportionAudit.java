package dev.nire9734.epicfightposture.base;

import com.github.L_Ender.lionfishapi.client.model.tools.AdvancedEntityModel;
import com.google.gson.GsonBuilder;
import dev.nire9734.epicfightposture.compat.humanoid.client.LionfishSourceRigAdapter;
import dev.nire9734.epicfightposture.compat.humanoid.client.ModelPartSourceRigAdapter;
import dev.nire9734.epicfightposture.compat.humanoid.rig.SourceRigSnapshot;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.BodyBounds;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.BodyMetrics;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidJoint;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidSkeletonDescriptor;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import dev.nire9734.epicfightposture.compat.profile.BodyProfilePipeline;
import dev.nire9734.epicfightposture.compat.profile.HumanoidBodyProfileDetector;
import dev.nire9734.epicfightposture.compat.profile.ModelBackendKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.SpiderModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.EntityType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only diagnostic audit dumping exact bind-space proportions for every
 * HierarchicalModel / AdvancedEntityModel accepted by BodyProfilePipeline.
 */
final class RigProportionAudit {
    private static boolean done;

    private RigProportionAudit() {}

    static void dumpOnce(Minecraft mc, String outputDir) {
        if (done) return;
        done = true;
        List<Map<String, Object>> rows = new ArrayList<>();
        List<Map<String, Object>> rejected = new ArrayList<>();
        List<Map<String, Object>> otherModels = new ArrayList<>();
        BodyProfilePipeline pipeline = BodyProfilePipeline.defaultHumanoidPipeline();

        mc.getEntityRenderDispatcher().renderers.entrySet().stream()
                .sorted(Comparator.comparing(e -> String.valueOf(EntityType.getKey(e.getKey()))))
                .forEach(entry -> {
                    var type = entry.getKey();
                    var id = EntityType.getKey(type);
                    if (id == null || !(entry.getValue() instanceof LivingEntityRenderer<?, ?> living)) return;
                    Object model = living.getModel();
                    if (model == null) return;
                    ModelBackendKind backend;
                    SourceRigSnapshot snapshot;
                    try {
                        SkeletonKey key = new SkeletonKey(id.toString(), model.getClass().getName());
                        if (model instanceof HierarchicalModel<?> hm) {
                            backend = ModelBackendKind.MODEL_PART;
                            snapshot = ModelPartSourceRigAdapter.capture(hm, key).snapshot();
                        } else if (model instanceof AdvancedEntityModel<?> am) {
                            backend = ModelBackendKind.LIONFISH;
                            snapshot = LionfishSourceRigAdapter.capture(am, key).snapshot();
                        } else {
                            if (!(model instanceof HumanoidModel<?>) && !(model instanceof SpiderModel<?>)) {
                                Map<String, Object> om = new LinkedHashMap<>();
                                om.put("id", id.toString());
                                om.put("modelClass", model.getClass().getName());
                                om.put("superClass", model.getClass().getSuperclass() == null ? "null" : model.getClass().getSuperclass().getName());
                                om.put("isAgeableListModel", model instanceof AgeableListModel<?>);
                                otherModels.add(om);
                            }
                            return;
                        }
                    } catch (Throwable ignored) {
                        Map<String, Object> rej = new LinkedHashMap<>();
                        rej.put("id", id.toString());
                        rej.put("modelClass", model.getClass().getSimpleName());
                        rej.put("reason", "capture_failed:" + ignored.getClass().getSimpleName() + ":" + ignored.getMessage());
                        rejected.add(rej);
                        return;
                    }

                    var outcome = pipeline.evaluate(backend, snapshot);
                    if (!outcome.accepted() || !(outcome.artifact() instanceof HumanoidBodyProfileDetector.HumanoidRigArtifact art)) {
                        Map<String, Object> rej = new LinkedHashMap<>();
                        rej.put("id", id.toString());
                        rej.put("backend", backend.id());
                        rej.put("modelClass", model.getClass().getSimpleName());
                        rej.put("reason", outcome.reason());
                        rejected.add(rej);
                        return;
                    }
                    HumanoidSkeletonDescriptor d = art.descriptor();
                    BodyMetrics m = d.metrics();
                    BodyBounds b = d.bounds();
                    SkeletonVec3 root = d.bindModelPosition(HumanoidJoint.ROOT);
                    SkeletonVec3 chest = d.bindModelPosition(HumanoidJoint.CHEST);
                    SkeletonVec3 head = d.bindModelPosition(HumanoidJoint.HEAD);
                    SkeletonVec3 sL = d.bindModelPosition(HumanoidJoint.SHOULDER_LEFT);
                    SkeletonVec3 sR = d.bindModelPosition(HumanoidJoint.SHOULDER_RIGHT);
                    SkeletonVec3 wL = d.bindModelPosition(HumanoidJoint.WRIST_LEFT);
                    SkeletonVec3 wR = d.bindModelPosition(HumanoidJoint.WRIST_RIGHT);
                    SkeletonVec3 hL = d.bindModelPosition(HumanoidJoint.HIP_LEFT);
                    SkeletonVec3 hR = d.bindModelPosition(HumanoidJoint.HIP_RIGHT);
                    SkeletonVec3 aL = d.bindModelPosition(HumanoidJoint.ANKLE_LEFT);
                    SkeletonVec3 aR = d.bindModelPosition(HumanoidJoint.ANKLE_RIGHT);

                    float headRise = head.y() - root.y();
                    float headHoriz = (float) Math.hypot(head.x() - root.x(), head.z() - root.z());
                    float chestRise = chest.y() - root.y();
                    float chestHoriz = (float) Math.hypot(chest.x() - root.x(), chest.z() - root.z());
                    float hSpan = Math.max(b.width(), b.depth());
                    float hOverHoriz = hSpan > 1e-5f ? b.height() / hSpan : 0f;
                    float legDrop = 0.5f * ((hL.y() - aL.y()) + (hR.y() - aR.y()));
                    float legSpan = 0.5f * (hL.distanceTo(aL) + hR.distanceTo(aR));
                    float legVerticality = legSpan > 1e-5f ? legDrop / legSpan : 0f;
                    float headRiseOverHoriz = headHoriz > 1e-4f ? headRise / headHoriz : 99f;
                    float headRiseOverHeight = b.height() > 1e-5f ? headRise / b.height() : 0f;
                    float chestRiseOverHeight = b.height() > 1e-5f ? chestRise / b.height() : 0f;
                    float torsoTiltDeg = (float) Math.toDegrees(Math.atan2(chestHoriz, chestRise));
                    float headTiltDeg = (float) Math.toDegrees(Math.atan2(headHoriz, headRise));
                    float legAvgY = 0.5f * (hL.y() + hR.y());
                    float armAvgY = 0.5f * (sL.y() + sR.y());
                    float shoulderHipRise = (armAvgY - legAvgY) / Math.max(b.height(), 1e-5f);
                    float armDrop = 0.5f * ((sL.y() - wL.y()) + (sR.y() - wR.y()));
                    float armSpan = 0.5f * (sL.distanceTo(wL) + sR.distanceTo(wR));
                    float armVert = armSpan > 1e-5f ? armDrop / armSpan : 0f;
                    float headZ = head.z() - root.z();
                    float shoulderWidthRatio = b.height() > 1e-5f ? m.shoulderWidth() / b.height() : 0f;

                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", id.toString());
                    row.put("backend", backend.id());
                    row.put("modelClass", model.getClass().getSimpleName());
                    row.put("boundsW", round(b.width()));
                    row.put("boundsH", round(b.height()));
                    row.put("boundsD", round(b.depth()));
                    row.put("hOverMaxHoriz", round(hOverHoriz));
                    row.put("headRise", round(headRise));
                    row.put("headHoriz", round(headHoriz));
                    row.put("headRiseOverHeight", round(headRiseOverHeight));
                    row.put("headRiseOverHoriz", round(headRiseOverHoriz));
                    row.put("headTiltDeg", round(headTiltDeg));
                    row.put("torsoTiltDeg", round(torsoTiltDeg));
                    row.put("chestRiseOverHeight", round(chestRiseOverHeight));
                    row.put("shoulderHipRise", round(shoulderHipRise));
                    row.put("legVerticality", round(legVerticality));
                    row.put("armVerticality", round(armVert));
                    row.put("shoulderWidthRatio", round(shoulderWidthRatio));
                    row.put("headMinusRootZ", round(headZ));
                    row.put("root", vec(root));
                    row.put("chest", vec(chest));
                    row.put("head", vec(head));
                    row.put("sL", vec(sL));
                    row.put("sR", vec(sR));
                    row.put("hL", vec(hL));
                    row.put("hR", vec(hR));
                    row.put("aL", vec(aL));
                    row.put("aR", vec(aR));
                    row.put("wL", vec(wL));
                    row.put("wR", vec(wR));
                    rows.add(row);

                    System.out.printf(
                            "[EFPI-RIG-AUDIT] %-32s %-9s W=%.2f H=%.2f D=%.2f H/HD=%.2f headRise/H=%.2f headTilt=%.0f torsoTilt=%.0f shHipRise=%.2f legVert=%.2f armVert=%.2f shW/H=%.2f headZ=%.2f%n",
                            id, backend.id(), b.width(), b.height(), b.depth(), hOverHoriz,
                            headRiseOverHeight, headTiltDeg, torsoTiltDeg, shoulderHipRise,
                            legVerticality, armVert, shoulderWidthRatio, headZ);
                });

        try {
            Path out = Path.of(outputDir).resolve("rig_proportion_audit.json");
            Files.createDirectories(out.getParent());
            Files.writeString(out, new GsonBuilder().setPrettyPrinting().create().toJson(rows));
            Path rejOut = Path.of(outputDir).resolve("rig_rejected_and_other_audit.json");
            Map<String, Object> extra = new LinkedHashMap<>();
            extra.put("rejectedExtendedCount", rejected.size());
            extra.put("rejectedExtended", rejected);
            extra.put("otherNonStandardCount", otherModels.size());
            extra.put("otherNonStandard", otherModels);
            Files.writeString(rejOut, new GsonBuilder().setPrettyPrinting().create().toJson(extra));
            System.out.println("[EFPI-RIG-AUDIT] wrote " + rows.size() + " accepted, "
                    + rejected.size() + " rejected, " + otherModels.size() + " other non-standard models");
        } catch (Throwable t) {
            System.out.println("[EFPI-RIG-AUDIT] write failed: " + t);
        }
    }

    private static List<Double> vec(SkeletonVec3 v) {
        return List.of(round(v.x()), round(v.y()), round(v.z()));
    }

    private static double round(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}
