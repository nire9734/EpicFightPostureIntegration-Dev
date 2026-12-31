package dev.nire9734.epicfightposture.quality;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.nire9734.epicfightposture.compat.humanoid.client.SkinningSubdivision;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.AffineMat3x4;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.HumanoidBindRefiner;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.HumanoidSkinWeightResolver;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.PoseRetargeting;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.BindRig;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.RetargetOptions;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.RetargetPose;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.RootTransferMode;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidJoint;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure Java 4-way (A/B/C/D) replay data exporter driven directly by the real
 * {@link PoseRetargeting}, {@link HumanoidBindRefiner}, {@link AffineMat3x4},
 * and {@link SkinningSubdivision} classes (zero Python/JS re-implementation).
 *
 * <p>Reads a real {@code tools/base} capture directory and writes per-mob
 * 4-way variant payloads plus {@code summary.json} (parity check of
 * {@code PoseRetargeting.CURRENT} against real captured EF frames, Q-01/Q-05/Q-06).
 * Generated data stays under {@code .efpi-local/} and is never committed.</p>
 */
public final class FourWayExporter {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final double EPS = 1.0E-5;

    private FourWayExporter() {}

    public static void main(String[] args) throws IOException {
        if (args.length < 2) {
            throw new IllegalArgumentException("Usage: FourWayExporter <captureDir> <outputDir> [scaleMode: root|torso|shoulder]");
        }
        Path captureDir = Path.of(args[0]).toAbsolutePath().normalize();
        Path outputDir = Path.of(args[1]).toAbsolutePath().normalize();
        String scaleMode = args.length >= 3 ? args[2] : "root";
        Files.createDirectories(outputDir);

        JsonObject inventory;
        try (Reader r = Files.newBufferedReader(captureDir.resolve("inventory.json"), StandardCharsets.UTF_8)) {
            inventory = JsonParser.parseReader(r).getAsJsonObject();
        }

        JsonObject summary = new JsonObject();
        summary.addProperty("scaleMode", scaleMode);
        summary.addProperty("captureDir", captureDir.getFileName().toString());
        JsonObject mobSummaries = new JsonObject();
        JsonObject outInventory = new JsonObject();

        for (Map.Entry<String, JsonElement> entry : inventory.entrySet()) {
            String targetId = entry.getKey();
            JsonObject row = entry.getValue().getAsJsonObject();
            if (!row.has("file")) {
                continue;
            }
            Path modelFile = captureDir.resolve(row.get("file").getAsString());
            if (!Files.isRegularFile(modelFile)) {
                continue;
            }
            JsonObject capture;
            try (Reader r = Files.newBufferedReader(modelFile, StandardCharsets.UTF_8)) {
                capture = JsonParser.parseReader(r).getAsJsonObject();
            }
            if (!capture.has("mesh") || !capture.has("joints") || !capture.has("clips")) {
                continue;
            }
            String outFileName = targetId.replace(':', '_') + "_4way.json";
            JsonObject exported = exportMob(targetId, row, capture, scaleMode);
            try (Writer w = Files.newBufferedWriter(outputDir.resolve(outFileName), StandardCharsets.UTF_8)) {
                GSON.toJson(exported.getAsJsonObject("payload"), w);
            }
            JsonObject invRow = row.deepCopy();
            invRow.addProperty("fourWayFile", outFileName);
            outInventory.add(targetId, invRow);
            mobSummaries.add(targetId, exported.getAsJsonObject("summary"));
        }

        summary.add("mobs", mobSummaries);
        try (Writer w = Files.newBufferedWriter(outputDir.resolve("inventory_4way.json"), StandardCharsets.UTF_8)) {
            PRETTY.toJson(outInventory, w);
        }
        try (Writer w = Files.newBufferedWriter(outputDir.resolve("summary.json"), StandardCharsets.UTF_8)) {
            PRETTY.toJson(summary, w);
        }
        System.out.println("[FourWayExporter] Exported " + outInventory.size() + " mobs to " + outputDir);
    }

    private static JsonObject exportMob(String targetId, JsonObject invRow, JsonObject capture, String scaleMode) {
        BindRig targetBindA = parseBindRig(targetId + ":bindA", capture.getAsJsonArray("joints"));
        JsonObject refs = capture.getAsJsonObject("references");
        JsonObject clips = capture.getAsJsonObject("clips");
        JsonObject meshA = capture.getAsJsonObject("mesh").deepCopy();
        JsonObject bindFrameA = capture.getAsJsonObject("bind");

        boolean isBiped = hasJoints(targetBindA, "Root", "Torso", "Chest", "Head",
                "Arm_R", "Arm_L", "Thigh_R", "Leg_R", "Thigh_L", "Leg_L");

        // Build BIND C (pure geometric rules, zero Mob IDs).
        BindCResult bindC = buildBindC(targetId, targetBindA, meshA, isBiped);

        JsonObject variantsPayload = new JsonObject();
        JsonObject mobSummary = new JsonObject();
        mobSummary.addProperty("captureMode", capture.has("captureMode") ? capture.get("captureMode").getAsString() : "attached");
        mobSummary.addProperty("isBiped", isBiped);
        JsonArray bindCNotes = new JsonArray();
        for (String n : bindC.notes) bindCNotes.add(n);
        mobSummary.add("bindCNotes", bindCNotes);
        mobSummary.add("subdivisionDetail", bindC.subdivisionDetail);
        mobSummary.addProperty("pivotShiftNote", bindC.pivotShiftNote);

        // Variant metadata (availability + honest labels; never substitutes another variant).
        JsonObject variantDefs = new JsonObject();
        variantDefs.add("A", variantMeta("A", "現行 BIND + 現行 RETARGET（実EF出力）", true, "実キャプチャ基準（A）", targetBindA, meshA, bindFrameA));
        variantDefs.add("B", variantMeta("B", "現行 BIND + 新 RETARGET（REFERENCE_FIT）", true, "Java PoseRetargeting.REFERENCE_FIT", targetBindA, meshA, bindFrameA));
        variantDefs.add("C", variantMeta("C", "新 BIND + 現行 RETARGET", true,
                bindC.notes.isEmpty() ? "変更なし（対照/非BIPED保護）" : String.join("; ", bindC.notes),
                bindC.rig, bindC.mesh, identityBindFrame(bindC.rig)));
        variantDefs.add("D", variantMeta("D", "新 BIND + 新 RETARGET（統合）", true,
                bindC.notes.isEmpty() ? "REFERENCE_FIT 単独適用相当" : String.join("; ", bindC.notes) + " + REFERENCE_FIT",
                bindC.rig, bindC.mesh, identityBindFrame(bindC.rig)));

        // Evaluate every captured clip with the exact Java retargeters.
        JsonObject clipsOut = new JsonObject();
        JsonObject clipsSummary = new JsonObject();

        for (Map.Entry<String, JsonElement> ce : clips.entrySet()) {
            String clipKey = ce.getKey();
            JsonObject clipObj = ce.getValue().getAsJsonObject();
            JsonArray efFrames = clipObj.has("frames") ? clipObj.getAsJsonArray("frames") : null;
            JsonArray srcFrames = clipObj.has("sourceFrames") ? clipObj.getAsJsonArray("sourceFrames") : null;
            if (efFrames == null || efFrames.isEmpty()) {
                continue;
            }
            String refKey = clipObj.has("source") ? clipObj.get("source").getAsString()
                    : (refs.has("biped") ? "biped" : refs.keySet().iterator().next());
            JsonObject refObj = refs.getAsJsonObject(refKey);
            BindRig sourceBind = parseBindRig(refKey, refObj.getAsJsonArray("joints"));
            boolean eligible = clipObj.has("selectionEligible") && clipObj.get("selectionEligible").getAsBoolean();

            double rootRatio = PoseRetargeting.rootHeightRatio(sourceBind, targetBindA);
            double torsoRatio = PoseRetargeting.torsoHeightRatio(sourceBind, targetBindA);
            double shoulderRatio = PoseRetargeting.shoulderSpanRatio(sourceBind, targetBindA);
            double chosenScale = switch (scaleMode) {
                case "torso" -> torsoRatio;
                case "shoulder" -> shoulderRatio;
                default -> rootRatio;
            };
            // Q-01: real EF frames lock horizontal Root X/Z to bind (entity velocity drives locomotion)
            // while preserving unscaled vertical Root Y visual offset (knockdown/crouch/bounce).
            RetargetOptions opts = RetargetOptions.uniformScale(RootTransferMode.ROTATION_AND_VERTICAL_OFFSET, chosenScale);
            RetargetOptions optsC = RetargetOptions.uniformScale(RootTransferMode.ROTATION_AND_VERTICAL_OFFSET, switch (scaleMode) {
                case "torso" -> PoseRetargeting.torsoHeightRatio(sourceBind, bindC.rig);
                case "shoulder" -> PoseRetargeting.shoulderSpanRatio(sourceBind, bindC.rig);
                default -> PoseRetargeting.rootHeightRatio(sourceBind, bindC.rig);
            });

            // Collect per-variant frames.
            JsonArray framesA = new JsonArray();
            JsonArray framesB = new JsonArray();
            JsonArray framesC = new JsonArray();
            JsonArray framesD = new JsonArray();

            double maxParityModel = 0.0;
            double maxParitySkin = 0.0;
            double maxAvsCModel = 0.0;
            double maxAvsCSkin = 0.0;
            double maxPolarDistB = 0.0;
            double maxPolarDistD = 0.0;
            double maxAbJointDelta = 0.0;
            double maxUpperTorsoErrA = 0.0, maxUpperTorsoErrC = 0.0;
            double maxEdgeRatioA = 1.0, maxEdgeRatioC = 1.0;

            List<double[]> posA = readPositions(meshA);
            List<int[]> jtsA = readJointIds(meshA);
            List<double[]> posC = readPositions(bindC.mesh);
            List<int[]> jtsC = readJointIds(bindC.mesh);
            double[] weightsPoolA = readDoubleArray(meshA.getAsJsonArray("weights"));
            double[] weightsPoolC = readDoubleArray(bindC.mesh.getAsJsonArray("weights"));
            List<int[]> wIdxA = readJointIds(meshA.getAsJsonArray("weightIndices"));
            List<int[]> wIdxC = readJointIds(bindC.mesh.getAsJsonArray("weightIndices"));
            int[] countsA = readIntArray(meshA.getAsJsonArray("counts"));
            int[] countsC = readIntArray(bindC.mesh.getAsJsonArray("counts"));

            int origVertCount = posA.size();
            boolean hasSharedOrigVerts = posC.size() >= origVertCount;
            double[][] origEdgeData = extractCommonEdges(meshA, posA, 0.05, 4000);
            int sliverEdgeCount = countSliverEdges(meshA, posA, 0.05);
            int[][] origTris = extractOriginalTriangles(meshA, posA, 1.0E-4, 4000);
            double[] origTriAreas = computeTriangleAreas(posA, origTris);
            int[][] seamPairs = extractSeamPairs(posA, jtsA, wIdxA, weightsPoolA, countsA, 2000);

            double[] commonEdgeP95 = new double[]{1, 1, 1, 1};
            double[] commonEdgeMax = new double[]{1, 1, 1, 1};
            double[] areaDistP95 = new double[4];
            double[] areaDistMax = new double[4];
            double[] seamGapMax = new double[4];
            double[] vertDispSum = new double[4];
            double[] vertDispMax = new double[4];
            int vertDispSamples = 0;

            double midShoulderY = isBiped
                    ? 0.5 * (targetBindA.bindModel().get(targetBindA.indexOf("Arm_R")).ty()
                    + targetBindA.bindModel().get(targetBindA.indexOf("Arm_L")).ty())
                    : Double.POSITIVE_INFINITY;
            int chestIdx = targetBindA.indexOf("Chest");
            int torsoIdx = targetBindA.indexOf("Torso");
            List<Integer> upperTorsoVertsA = findUpperTorsoVerts(posA, jtsA, countsA, torsoIdx, chestIdx, midShoulderY);
            List<Integer> upperTorsoVertsC = findUpperTorsoVerts(posC, jtsC, countsC, torsoIdx, chestIdx, midShoulderY);

            int[][] edgesA = extractSampledEdges(meshA, posA, 4000);
            int[][] edgesC = extractSampledEdges(bindC.mesh, posC, 4000);

            int nFrames = efFrames.size();
            boolean hasSourceFrames = srcFrames != null && srcFrames.size() == nFrames;

            for (int fi = 0; fi < nFrames; fi++) {
                JsonObject efFrame = efFrames.get(fi).getAsJsonObject();
                double time = efFrame.get("time").getAsDouble();
                // Variant A uses the EXACT real captured EF matrices (never substituted).
                framesA.add(stripDraw(efFrame));

                if (!hasSourceFrames) {
                    continue;
                }
                List<AffineMat3x4> srcPose = parseMatrixList(srcFrames.get(fi).getAsJsonObject().getAsJsonArray("model"));

                // Q-01 / PARITY-01 check: compare dev-tool BaselineCurrentRetargeter vs real captured EF output (by canonical joint ID).
                RetargetPose curA = BaselineCurrentRetargeter.INSTANCE.retarget(sourceBind, srcPose, targetBindA, opts);
                List<AffineMat3x4> efModel = parseMatrixList(efFrame.getAsJsonArray("model"));
                List<AffineMat3x4> efSkin = parseMatrixList(efFrame.getAsJsonArray("skin"));
                for (int j = 0; j < targetBindA.jointCount(); j++) {
                    maxParityModel = Math.max(maxParityModel, matDiff(curA.modelTransforms().get(j), efModel.get(j)));
                    maxParitySkin = Math.max(maxParitySkin, matDiff(curA.skinMatrices().get(j), efSkin.get(j)));
                }

                // Variant B: current BIND + Java REFERENCE_FIT
                RetargetPose poseB = PoseRetargeting.REFERENCE_FIT.retarget(sourceBind, srcPose, targetBindA, opts);
                maxPolarDistB = Math.max(maxPolarDistB, poseB.maxPolarDistortion());
                for (int j = 0; j < targetBindA.jointCount(); j++) {
                    maxAbJointDelta = Math.max(maxAbJointDelta, posDist(efModel.get(j), poseB.modelTransforms().get(j)));
                }
                framesB.add(frameJson(time, poseB));

                // Variant C: new BIND + BaselineCurrentRetargeter
                RetargetPose poseC = BaselineCurrentRetargeter.INSTANCE.retarget(sourceBind, srcPose, bindC.rig, optsC);
                for (int j = 0; j < targetBindA.jointCount(); j++) {
                    maxAvsCModel = Math.max(maxAvsCModel, matDiff(efModel.get(j), poseC.modelTransforms().get(j)));
                    maxAvsCSkin = Math.max(maxAvsCSkin, matDiff(efSkin.get(j), poseC.skinMatrices().get(j)));
                }
                framesC.add(frameJson(time, poseC));

                // Variant D: new BIND + Java REFERENCE_FIT
                RetargetPose poseD = PoseRetargeting.REFERENCE_FIT.retarget(sourceBind, srcPose, bindC.rig, optsC);
                maxPolarDistD = Math.max(maxPolarDistD, poseD.maxPolarDistortion());
                framesD.add(frameJson(time, poseD));

                // Evaluate geometric & METRIC-01 common-reference-point metrics every 4th frame.
                if (fi % 4 == 0) {
                    if (!upperTorsoVertsA.isEmpty() && chestIdx >= 0) {
                        maxUpperTorsoErrA = Math.max(maxUpperTorsoErrA,
                                maxVertexVsJointErr(posA, jtsA, wIdxA, weightsPoolA, countsA, upperTorsoVertsA, efSkin, chestIdx));
                    }
                    if (!upperTorsoVertsC.isEmpty() && chestIdx >= 0) {
                        maxUpperTorsoErrC = Math.max(maxUpperTorsoErrC,
                                maxVertexVsJointErr(posC, jtsC, wIdxC, weightsPoolC, countsC, upperTorsoVertsC, poseC.skinMatrices(), chestIdx));
                    }
                    maxEdgeRatioA = Math.max(maxEdgeRatioA, maxEdgeStretch(posA, jtsA, wIdxA, weightsPoolA, countsA, edgesA, efSkin));
                    maxEdgeRatioC = Math.max(maxEdgeRatioC, maxEdgeStretch(posC, jtsC, wIdxC, weightsPoolC, countsC, edgesC, poseC.skinMatrices()));

                    if (hasSharedOrigVerts) {
                        double[][] pA = skinFirstN(posA, jtsA, wIdxA, weightsPoolA, countsA, origVertCount, efSkin);
                        double[][] pB = skinFirstN(posA, jtsA, wIdxA, weightsPoolA, countsA, origVertCount, poseB.skinMatrices());
                        double[][] pC = skinFirstN(posC, jtsC, wIdxC, weightsPoolC, countsC, origVertCount, poseC.skinMatrices());
                        double[][] pD = skinFirstN(posC, jtsC, wIdxC, weightsPoolC, countsC, origVertCount, poseD.skinMatrices());
                        double[][][] allP = new double[][][]{pA, pB, pC, pD};
                        for (int vi = 0; vi < 4; vi++) {
                            double[] es = evalCommonEdgeStretch(allP[vi], origEdgeData);
                            commonEdgeP95[vi] = Math.max(commonEdgeP95[vi], es[0]);
                            commonEdgeMax[vi] = Math.max(commonEdgeMax[vi], es[1]);
                            double[] ad = evalAreaDistortion(allP[vi], origTris, origTriAreas);
                            areaDistP95[vi] = Math.max(areaDistP95[vi], ad[0]);
                            areaDistMax[vi] = Math.max(areaDistMax[vi], ad[1]);
                            seamGapMax[vi] = Math.max(seamGapMax[vi], evalSeamGap(allP[vi], seamPairs));
                        }
                        for (int u = 0; u < origVertCount; u++) {
                            for (int vi = 1; vi < 4; vi++) {
                                double d = dist3(allP[vi][u], pA[u]);
                                vertDispSum[vi] += d;
                                vertDispMax[vi] = Math.max(vertDispMax[vi], d);
                            }
                        }
                        vertDispSamples += origVertCount;
                    }
                }
            }

            boolean parityOk = hasSourceFrames && maxParityModel <= 1.0E-4 && maxParitySkin <= 1.0E-4;
            boolean bindUnchanged = bindC.notes.isEmpty();
            boolean aEqualsCOk = !bindUnchanged || (hasSourceFrames && maxAvsCModel <= 1.0E-4 && maxAvsCSkin <= 1.0E-4);
            boolean baseAssetsOk = capture.has("texture") && capture.has("mesh");
            JsonObject variantStatuses = new JsonObject();
            variantStatuses.addProperty("A", !baseAssetsOk ? "MISSING_RENDER_ASSETS"
                    : (!hasSourceFrames ? "PARITY_UNVERIFIED"
                    : (parityOk ? "VERIFIED_BASELINE" : "PARITY_MISMATCH")));
            variantStatuses.addProperty("B", !baseAssetsOk ? "MISSING_RENDER_ASSETS"
                    : (!hasSourceFrames ? "UNAVAILABLE"
                    : (parityOk ? "GENERATED" : "PARITY_MISMATCH")));
            variantStatuses.addProperty("C", !baseAssetsOk ? "MISSING_RENDER_ASSETS"
                    : (!hasSourceFrames ? "UNAVAILABLE"
                    : ((!parityOk || !aEqualsCOk) ? "PARITY_MISMATCH" : "GENERATED")));
            variantStatuses.addProperty("D", !baseAssetsOk ? "MISSING_RENDER_ASSETS"
                    : (!hasSourceFrames ? "UNAVAILABLE"
                    : ((!parityOk || !aEqualsCOk) ? "PARITY_MISMATCH" : "GENERATED")));

            JsonObject clipEntry = new JsonObject();
            clipEntry.addProperty("animation", clipObj.has("animation") ? clipObj.get("animation").getAsString() : clipKey);
            clipEntry.addProperty("selectionEligible", eligible);
            clipEntry.addProperty("source", refKey);
            clipEntry.addProperty("duration", efFrames.get(nFrames - 1).getAsJsonObject().get("time").getAsDouble());
            clipEntry.addProperty("frameCount", nFrames);
            if (hasSourceFrames) {
                clipEntry.add("sourceFrames", srcFrames);
            }
            JsonObject vf = new JsonObject();
            vf.add("A", framesA);
            vf.add("B", hasSourceFrames ? framesB : null);
            vf.add("C", hasSourceFrames ? framesC : null);
            vf.add("D", hasSourceFrames ? framesD : null);
            clipEntry.add("variants", vf);
            clipEntry.add("variantStatuses", variantStatuses);
            if (!hasSourceFrames) {
                clipEntry.addProperty("unavailableReason", "sourceFrames missing or length mismatch; B/C/D not substituted");
            } else if (!parityOk) {
                clipEntry.addProperty("parityHeldReason", String.format(
                        "基準不一致 (model=%.6f, skin=%.6f > 1e-4) のため比較保留", maxParityModel, maxParitySkin));
            } else if (!aEqualsCOk) {
                clipEntry.addProperty("parityHeldReason", String.format(
                        "BIND未変更時にA≠C (model=%.6f, skin=%.6f)", maxAvsCModel, maxAvsCSkin));
            }
            clipsOut.add(clipKey, clipEntry);

            JsonObject cs = new JsonObject();
            cs.addProperty("eligible", eligible);
            cs.addProperty("frames", nFrames);
            cs.addProperty("reference", refKey);
            cs.addProperty("hasSourceFrames", hasSourceFrames);
            cs.addProperty("bindUnchanged", bindUnchanged);
            cs.addProperty("parityOk", parityOk);
            cs.addProperty("aEqualsCOk", aEqualsCOk);
            cs.add("variantStatuses", variantStatuses);
            cs.addProperty("rootHeightRatio", round(rootRatio, 4));
            cs.addProperty("torsoHeightRatio", round(torsoRatio, 4));
            cs.addProperty("shoulderSpanRatio", round(shoulderRatio, 4));
            cs.addProperty("chosenScale", round(chosenScale, 4));
            cs.addProperty("parityCurrentVsEfModel", round(maxParityModel, 6));
            cs.addProperty("parityCurrentVsEfSkin", round(maxParitySkin, 6));
            cs.addProperty("aVsCModelDiff", round(maxAvsCModel, 6));
            cs.addProperty("aVsCSkinDiff", round(maxAvsCSkin, 6));
            cs.addProperty("maxPolarDistortionB", round(maxPolarDistB, 6));
            cs.addProperty("maxPolarDistortionD", round(maxPolarDistD, 6));
            cs.addProperty("maxAvsBJointDelta", round(maxAbJointDelta, 5));
            cs.addProperty("upperTorsoVsChestA", round(maxUpperTorsoErrA, 4));
            cs.addProperty("upperTorsoVsChestC", round(maxUpperTorsoErrC, 4));
            cs.addProperty("maxEdgeStretchRatioA", round(maxEdgeRatioA, 4));
            cs.addProperty("maxEdgeStretchRatioC", round(maxEdgeRatioC, 4));
            // METRIC-01: common reference-point metrics evaluated identically on original mesh vertices/edges/tris.
            cs.addProperty("origEdgeCount", origEdgeData.length);
            cs.addProperty("sliverEdgeCount", sliverEdgeCount);
            cs.addProperty("origTriCount", origTris.length);
            cs.addProperty("seamPairCount", seamPairs.length);
            JsonObject commonMetrics = new JsonObject();
            String[] vk = new String[]{"A", "B", "C", "D"};
            for (int vi = 0; vi < 4; vi++) {
                JsonObject m = new JsonObject();
                m.addProperty("edgeStretchP95", round(commonEdgeP95[vi], 4));
                m.addProperty("edgeStretchMax", round(commonEdgeMax[vi], 4));
                m.addProperty("areaDistP95", round(areaDistP95[vi], 4));
                m.addProperty("areaDistMax", round(areaDistMax[vi], 4));
                m.addProperty("seamGapMax", round(seamGapMax[vi], 4));
                if (vi > 0 && vertDispSamples > 0) {
                    m.addProperty("vertDispVsAMean", round(vertDispSum[vi] / vertDispSamples, 4));
                    m.addProperty("vertDispVsAMax", round(vertDispMax[vi], 4));
                }
                commonMetrics.add(vk[vi], m);
            }
            cs.add("commonMetrics", commonMetrics);
            clipsSummary.add(clipKey, cs);
        }

        mobSummary.add("clips", clipsSummary);
        JsonObject layerSummary = summarizeExtraLayers(capture);
        mobSummary.add("layers", layerSummary);

        JsonObject payload = new JsonObject();
        payload.addProperty("schema", 3);
        payload.addProperty("id", targetId);
        payload.addProperty("captureMode", capture.has("captureMode") ? capture.get("captureMode").getAsString() : "attached");
        payload.addProperty("scaleMode", scaleMode);
        if (capture.has("texture")) payload.add("texture", capture.get("texture"));
        if (capture.has("sourceDraw")) payload.add("sourceDraw", capture.get("sourceDraw"));
        if (capture.has("extraLayers")) payload.add("extraLayers", capture.get("extraLayers"));
        payload.add("references", refs);
        payload.add("variants", variantDefs);
        payload.add("clips", clipsOut);
        payload.add("summary", mobSummary);

        JsonObject result = new JsonObject();
        result.add("payload", payload);
        result.add("summary", mobSummary);
        return result;
    }

    private record BindCResult(
            BindRig rig,
            JsonObject mesh,
            List<String> notes,
            JsonObject subdivisionDetail,
            String pivotShiftNote
    ) {}

    private static BindCResult buildBindC(String targetId, BindRig rigA, JsonObject meshA, boolean isBiped) {
        List<String> notes = new ArrayList<>();
        JsonObject meshC = meshA.deepCopy();
        JsonObject subDetail = new JsonObject();
        String pivotNote = "unchanged";
        if (!isBiped) {
            return new BindCResult(rigA, meshC, notes, subDetail, pivotNote);
        }

        int iRoot = rigA.indexOf("Root"), iTorso = rigA.indexOf("Torso"), iChest = rigA.indexOf("Chest");
        int iHead = rigA.indexOf("Head"), iArmR = rigA.indexOf("Arm_R"), iArmL = rigA.indexOf("Arm_L");
        int iThighR = rigA.indexOf("Thigh_R"), iLegR = rigA.indexOf("Leg_R");
        int iThighL = rigA.indexOf("Thigh_L"), iLegL = rigA.indexOf("Leg_L");

        EnumMap<HumanoidJoint, SkeletonVec3> pos = new EnumMap<>(HumanoidJoint.class);
        pos.put(HumanoidJoint.ROOT, toVec(rigA.bindModel().get(iRoot)));
        pos.put(HumanoidJoint.SPINE, toVec(rigA.bindModel().get(iTorso)));
        pos.put(HumanoidJoint.CHEST, toVec(rigA.bindModel().get(iChest)));
        pos.put(HumanoidJoint.HEAD, toVec(rigA.bindModel().get(iHead)));
        pos.put(HumanoidJoint.SHOULDER_RIGHT, toVec(rigA.bindModel().get(iArmR)));
        pos.put(HumanoidJoint.SHOULDER_LEFT, toVec(rigA.bindModel().get(iArmL)));

        List<AffineMat3x4> newModel = new ArrayList<>(rigA.bindModel());
        HumanoidBindRefiner.TorsoCorrection tc = HumanoidBindRefiner.correctInvertedTorsoAxis(pos);
        if (tc.corrected()) {
            SkeletonVec3 nc = tc.positions().get(HumanoidJoint.CHEST);
            SkeletonVec3 ns = tc.positions().get(HumanoidJoint.SPINE);
            newModel.set(iChest, newModel.get(iChest).withTranslation(nc.x(), nc.y(), nc.z()));
            newModel.set(iTorso, newModel.get(iTorso).withTranslation(ns.x(), ns.y(), ns.z()));
            reweightTorsoUpward(meshC, pos.get(HumanoidJoint.ROOT), ns, nc, iTorso, iChest);
            notes.add(String.format("TORSO_AXIS_RECOVERED(%.3f->%.3f)",
                    pos.get(HumanoidJoint.CHEST).y(), nc.y()));
        }

        // Q-02 multi-factor horizontal non-leg guard (uses torsoSpan so splayed legs stay legs).
        float torsoSpan = Math.max(0.1F, Math.abs(
                newModel.get(iChest).ty() > newModel.get(iRoot).ty()
                        ? (float) (newModel.get(iChest).ty() - newModel.get(iRoot).ty())
                        : (float) (newModel.get(iHead).ty() - newModel.get(iRoot).ty()) * 0.5F));
        boolean rHoriz = HumanoidBindRefiner.isHorizontalNonLegBranch(
                toVec(newModel.get(iThighR)), toVec(newModel.get(iLegR)), torsoSpan);
        boolean lHoriz = HumanoidBindRefiner.isHorizontalNonLegBranch(
                toVec(newModel.get(iThighL)), toVec(newModel.get(iLegL)), torsoSpan);
        if (rHoriz || lHoriz) {
            int rerouted = rerouteHorizontalLegs(meshC, rHoriz, lHoriz, iThighR, iLegR, iThighL, iLegL, iTorso);
            if (rerouted > 0) {
                notes.add("HORIZONTAL_NON_LEG_REROUTED(" + rerouted + "_verts)");
            }
        }

        // Adaptive subdivision using existing common SkinningSubdivision for giant unsubdivided leg quads.
        int addedTris = subdivideVaryingQuads(meshC, iThighR, iLegR, iThighL, iLegL);
        subDetail.addProperty("addedSubdividedTriangles", addedTris);
        if (addedTris > 0) {
            notes.add("SKINNING_SUBDIVIDED(+" + addedTris + "_tris)");
        }

        // Rebuild local/invModel cleanly from newModel (Q-04 validates consistency automatically!).
        int n = rigA.jointCount();
        int[] parents = rigA.parentIndices();
        List<AffineMat3x4> newLocal = new ArrayList<>(n);
        List<AffineMat3x4> newInv = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int p = parents[i];
            newLocal.add(p < 0 ? newModel.get(i) : newModel.get(p).inverse().multiply(newModel.get(i)));
            newInv.add(newModel.get(i).inverse());
        }
        BindRig rigC = new BindRig(targetId + ":bindC", rigA.jointNames(), parents,
                newLocal, newModel, newInv, rigA.motionRootIndex());
        return new BindCResult(rigC, meshC, notes, subDetail, pivotNote);
    }

    private static void reweightTorsoUpward(
            JsonObject mesh, SkeletonVec3 root, SkeletonVec3 spine, SkeletonVec3 chest,
            int iTorso, int iChest) {
        List<double[]> positions = readPositions(mesh);
        JsonArray joints = mesh.getAsJsonArray("joints");
        JsonArray counts = mesh.getAsJsonArray("counts");
        JsonArray wIdx = mesh.getAsJsonArray("weightIndices");
        JsonArray weights = mesh.getAsJsonArray("weights");
        for (int i = 0; i < positions.size(); i++) {
            int cnt = counts.get(i).getAsInt();
            JsonArray ji = joints.get(i).getAsJsonArray();
            boolean onlyTorso = cnt > 0;
            for (int k = 0; k < cnt; k++) {
                int j = ji.get(k).getAsInt();
                if (j != iTorso && j != iChest) { onlyTorso = false; break; }
            }
            if (!onlyTorso) continue;
            double[] p = positions.get(i);
            HumanoidSkinWeightResolver.SkinWeights sw = HumanoidBindRefiner.safeTorsoWeights(
                    new SkeletonVec3((float) p[0], (float) p[1], (float) p[2]), root, spine, chest);
            setVertexWeights(joints, counts, wIdx, weights, i, sw);
        }
    }

    private static int rerouteHorizontalLegs(
            JsonObject mesh, boolean rHoriz, boolean lHoriz,
            int iThighR, int iLegR, int iThighL, int iLegL, int iTorso) {
        JsonArray joints = mesh.getAsJsonArray("joints");
        JsonArray counts = mesh.getAsJsonArray("counts");
        JsonArray wIdx = mesh.getAsJsonArray("weightIndices");
        JsonArray weights = mesh.getAsJsonArray("weights");
        int changed = 0;
        for (int i = 0; i < counts.size(); i++) {
            int cnt = counts.get(i).getAsInt();
            JsonArray ji = joints.get(i).getAsJsonArray();
            boolean allHoriz = cnt > 0;
            for (int k = 0; k < cnt; k++) {
                int j = ji.get(k).getAsInt();
                boolean bad = (rHoriz && (j == iThighR || j == iLegR))
                        || (lHoriz && (j == iThighL || j == iLegL));
                if (!bad) { allHoriz = false; break; }
            }
            if (!allHoriz) continue;
            setVertexWeights(joints, counts, wIdx, weights, i,
                    HumanoidSkinWeightResolver.SkinWeights.rigid(iTorso));
            changed++;
        }
        return changed;
    }

    /**
     * Subdivides long unsubdivided triangles whose vertices span different leg
     * joints (e.g., giant ModelPart leg boxes where top=Thigh and bottom=Leg)
     * along their vertical axis using {@link SkinningSubdivision}.
     */
    private static int subdivideVaryingQuads(
            JsonObject mesh, int iThighR, int iLegR, int iThighL, int iLegL) {
        JsonArray posArr = mesh.getAsJsonArray("positions");
        JsonArray normArr = mesh.getAsJsonArray("normals");
        JsonArray uvArr = mesh.getAsJsonArray("uv");
        JsonArray jointsArr = mesh.getAsJsonArray("joints");
        JsonArray countsArr = mesh.getAsJsonArray("counts");
        JsonArray wIdxArr = mesh.getAsJsonArray("weightIndices");
        JsonArray weightsArr = mesh.getAsJsonArray("weights");
        JsonObject parts = mesh.getAsJsonObject("parts");

        int addedTris = 0;
        for (Map.Entry<String, JsonElement> pe : parts.entrySet()) {
            JsonObject part = pe.getValue().getAsJsonObject();
            if (part.get("hidden").getAsBoolean()) continue;
            JsonArray corners = part.getAsJsonArray("corners");
            JsonArray outCorners = new JsonArray();
            for (int i = 0; i + 2 < corners.size(); i += 3) {
                JsonArray c0 = corners.get(i).getAsJsonArray();
                JsonArray c1 = corners.get(i + 1).getAsJsonArray();
                JsonArray c2 = corners.get(i + 2).getAsJsonArray();
                int v0 = c0.get(0).getAsInt(), v1 = c1.get(0).getAsInt(), v2 = c2.get(0).getAsInt();
                int j0 = jointsArr.get(v0).getAsJsonArray().get(0).getAsInt();
                int j1 = jointsArr.get(v1).getAsJsonArray().get(0).getAsInt();
                int j2 = jointsArr.get(v2).getAsJsonArray().get(0).getAsInt();
                boolean rightLegPair = isPair(j0, j1, j2, iThighR, iLegR);
                boolean leftLegPair = isPair(j0, j1, j2, iThighL, iLegL);
                if (!rightLegPair && !leftLegPair) {
                    outCorners.add(c0); outCorners.add(c1); outCorners.add(c2);
                    continue;
                }
                int thighJ = rightLegPair ? iThighR : iThighL;
                int legJ = rightLegPair ? iLegR : iLegL;
                double yMin = Math.min(posArr.get(v0 * 3 + 1).getAsDouble(),
                        Math.min(posArr.get(v1 * 3 + 1).getAsDouble(), posArr.get(v2 * 3 + 1).getAsDouble()));
                double yMax = Math.max(posArr.get(v0 * 3 + 1).getAsDouble(),
                        Math.max(posArr.get(v1 * 3 + 1).getAsDouble(), posArr.get(v2 * 3 + 1).getAsDouble()));
                int segs = SkinningSubdivision.segmentCount((float) ((yMax - yMin) * 16.0), true);
                if (segs <= 2) {
                    outCorners.add(c0); outCorners.add(c1); outCorners.add(c2);
                    continue;
                }
                // Identify apex (isolated joint) vs base pair (shared joint) for clean ring slicing.
                JsonArray apex, baseA, baseB;
                if (j0 != j1 && j0 != j2) { apex = c0; baseA = c1; baseB = c2; }
                else if (j1 != j0 && j1 != j2) { apex = c1; baseA = c0; baseB = c2; }
                else { apex = c2; baseA = c0; baseB = c1; }
                int slices = Math.min(segs, 16);
                int prevL = -1, prevR = -1;
                int prevUvL = -1, prevUvR = -1;
                int nIdx = apex.get(1).getAsInt();
                for (int s = 0; s <= slices; s++) {
                    double t = (double) s / slices; // 0 = apex, 1 = base
                    int vL = lerpVertex(posArr, normArr, uvArr, jointsArr, countsArr, wIdxArr, weightsArr,
                            apex, baseA, t, thighJ, legJ, yMin, yMax);
                    int vR = lerpVertex(posArr, normArr, uvArr, jointsArr, countsArr, wIdxArr, weightsArr,
                            apex, baseB, t, thighJ, legJ, yMin, yMax);
                    int uvL = (uvArr.size() / 2) - 2;
                    int uvR = (uvArr.size() / 2) - 1;
                    if (s > 0) {
                        addCorner(outCorners, prevL, nIdx, prevUvL);
                        addCorner(outCorners, vL, nIdx, uvL);
                        addCorner(outCorners, vR, nIdx, uvR);
                        if (s > 1) {
                            addCorner(outCorners, prevL, nIdx, prevUvL);
                            addCorner(outCorners, vR, nIdx, uvR);
                            addCorner(outCorners, prevR, nIdx, prevUvR);
                            addedTris++;
                        }
                        addedTris++;
                    }
                    prevL = vL; prevR = vR; prevUvL = uvL; prevUvR = uvR;
                }
                addedTris--; // subtract original 1 tri
            }
            part.add("corners", outCorners);
        }
        return addedTris;
    }

    private static boolean isPair(int j0, int j1, int j2, int a, int b) {
        boolean hasA = j0 == a || j1 == a || j2 == a;
        boolean hasB = j0 == b || j1 == b || j2 == b;
        boolean onlyAB = (j0 == a || j0 == b) && (j1 == a || j1 == b) && (j2 == a || j2 == b);
        return hasA && hasB && onlyAB;
    }

    private static int lerpVertex(
            JsonArray posArr, JsonArray normArr, JsonArray uvArr,
            JsonArray jointsArr, JsonArray countsArr, JsonArray wIdxArr, JsonArray weightsArr,
            JsonArray a, JsonArray b, double t, int thighJ, int legJ, double yMin, double yMax) {
        int va = a.get(0).getAsInt(), vb = b.get(0).getAsInt();
        int na = a.get(1).getAsInt(), nb = b.get(1).getAsInt();
        int ua = a.get(2).getAsInt(), ub = b.get(2).getAsInt();
        double x = posArr.get(va * 3).getAsDouble() * (1 - t) + posArr.get(vb * 3).getAsDouble() * t;
        double y = posArr.get(va * 3 + 1).getAsDouble() * (1 - t) + posArr.get(vb * 3 + 1).getAsDouble() * t;
        double z = posArr.get(va * 3 + 2).getAsDouble() * (1 - t) + posArr.get(vb * 3 + 2).getAsDouble() * t;
        double nx = normArr.get(na * 3).getAsDouble();
        double ny = normArr.get(na * 3 + 1).getAsDouble();
        double nz = normArr.get(na * 3 + 2).getAsDouble();
        double u = uvArr.get(ua * 2).getAsDouble() * (1 - t) + uvArr.get(ub * 2).getAsDouble() * t;
        double v = uvArr.get(ua * 2 + 1).getAsDouble() * (1 - t) + uvArr.get(ub * 2 + 1).getAsDouble() * t;
        int idx = countsArr.size();
        posArr.add(x); posArr.add(y); posArr.add(z);
        normArr.add(nx); normArr.add(ny); normArr.add(nz);
        uvArr.add(u); uvArr.add(v);
        // Smooth bend blend across middle of leg [yMin, yMax] (0=leg, 1=thigh).
        double alpha = (yMax - yMin) > EPS ? (y - yMin) / (yMax - yMin) : 0.5;
        double thighW = Math.max(0.0, Math.min(1.0, (alpha - 0.34) / 0.32));
        JsonArray ji = new JsonArray();
        JsonArray wi = new JsonArray();
        if (thighW <= 1.0E-5) {
            ji.add(legJ); wi.add(addWeight(weightsArr, 1.0)); countsArr.add(1);
        } else if (thighW >= 1.0 - 1.0E-5) {
            ji.add(thighJ); wi.add(addWeight(weightsArr, 1.0)); countsArr.add(1);
        } else {
            ji.add(thighJ); ji.add(legJ);
            wi.add(addWeight(weightsArr, thighW)); wi.add(addWeight(weightsArr, 1.0 - thighW));
            countsArr.add(2);
        }
        jointsArr.add(ji);
        wIdxArr.add(wi);
        return idx;
    }

    private static int addWeight(JsonArray weightsArr, double w) {
        int idx = weightsArr.size();
        weightsArr.add(w);
        return idx;
    }

    private static void addCorner(JsonArray arr, int v, int n, int uv) {
        JsonArray c = new JsonArray();
        c.add(v); c.add(n); c.add(uv);
        arr.add(c);
    }

    private static void setVertexWeights(
            JsonArray joints, JsonArray counts, JsonArray wIdx, JsonArray weights,
            int i, HumanoidSkinWeightResolver.SkinWeights sw) {
        JsonArray ji = new JsonArray();
        JsonArray wi = new JsonArray();
        if (sw.count() == 1) {
            ji.add(sw.firstJoint());
            wi.add(addWeight(weights, 1.0));
            counts.set(i, new com.google.gson.JsonPrimitive(1));
        } else {
            ji.add(sw.firstJoint()); ji.add(sw.secondJoint());
            wi.add(addWeight(weights, sw.firstWeight())); wi.add(addWeight(weights, sw.secondWeight()));
            counts.set(i, new com.google.gson.JsonPrimitive(2));
        }
        joints.set(i, ji);
        wIdx.set(i, wi);
    }

    private static JsonObject variantMeta(
            String key, String label, boolean available, String note,
            BindRig rig, JsonObject mesh, JsonObject bindFrame) {
        JsonObject o = new JsonObject();
        o.addProperty("key", key);
        o.addProperty("label", label);
        o.addProperty("available", available);
        o.addProperty("note", note);
        JsonArray joints = new JsonArray();
        for (int i = 0; i < rig.jointCount(); i++) {
            JsonObject j = new JsonObject();
            j.addProperty("id", i);
            j.addProperty("name", rig.jointNames().get(i));
            j.addProperty("parent", rig.parentOf(i));
            j.add("local", toJsonArray(rig.bindLocal().get(i)));
            joints.add(j);
        }
        o.add("joints", joints);
        o.add("mesh", mesh);
        o.add("bind", bindFrame);
        return o;
    }

    private static JsonObject identityBindFrame(BindRig rig) {
        JsonObject f = new JsonObject();
        JsonArray m = new JsonArray();
        JsonArray s = new JsonArray();
        for (int i = 0; i < rig.jointCount(); i++) {
            m.add(toJsonArray(rig.bindModel().get(i)));
            s.add(toJsonArray(AffineMat3x4.IDENTITY));
        }
        f.add("model", m);
        f.add("skin", s);
        return f;
    }

    private static JsonObject frameJson(double time, RetargetPose pose) {
        JsonObject f = new JsonObject();
        f.addProperty("time", time);
        JsonArray m = new JsonArray();
        JsonArray s = new JsonArray();
        for (int i = 0; i < pose.modelTransforms().size(); i++) {
            m.add(toJsonArray(pose.modelTransforms().get(i)));
            s.add(toJsonArray(pose.skinMatrices().get(i)));
        }
        f.add("model", m);
        f.add("skin", s);
        return f;
    }

    private static JsonObject stripDraw(JsonObject frame) {
        JsonObject o = new JsonObject();
        o.addProperty("time", frame.get("time").getAsDouble());
        o.add("model", frame.get("model"));
        o.add("skin", frame.get("skin"));
        return o;
    }

    /**
     * PARITY-01: Index joints strictly by their canonical runtime {@code joint.getId()}
     * (0..n-1) rather than DFS traversal order. Native rigs such as Enderman emit
     * DFS-ordered joint arrays while model/skin matrices and mesh vertex weights are
     * always indexed by {@code joint.getId()}. Fails closed on duplicate, negative,
     * or non-contiguous IDs.
     */
    private static BindRig parseBindRig(String id, JsonArray jointsArr) {
        int n = jointsArr.size();
        String[] namesArr = new String[n];
        int[] parents = new int[n];
        AffineMat3x4[] localsArr = new AffineMat3x4[n];
        boolean[] seen = new boolean[n];
        int root = -1;
        for (int i = 0; i < n; i++) {
            JsonObject j = jointsArr.get(i).getAsJsonObject();
            int jid = j.get("id").getAsInt();
            if (jid < 0 || jid >= n || seen[jid]) {
                throw new IllegalArgumentException(
                        "Non-contiguous or duplicate joint ID " + jid + " in rig " + id + " (count=" + n + ")");
            }
            seen[jid] = true;
            namesArr[jid] = j.get("name").getAsString();
            int p = j.get("parent").getAsInt();
            if (p >= n || p < -1 || p == jid) {
                throw new IllegalArgumentException(
                        "Invalid parent ID " + p + " for joint " + jid + " in rig " + id);
            }
            parents[jid] = p;
            localsArr[jid] = parseMatrix(j.getAsJsonArray("local"));
            if (p < 0) {
                if (root >= 0) {
                    throw new IllegalArgumentException("Multiple root joints in rig " + id);
                }
                root = jid;
            }
        }
        if (root < 0) {
            throw new IllegalArgumentException("No root joint found in rig " + id);
        }
        return BindRig.fromLocal(id, List.of(namesArr), parents, List.of(localsArr), root);
    }

    private static boolean hasJoints(BindRig rig, String... required) {
        for (String name : required) {
            if (rig.indexOf(name) < 0) return false;
        }
        return true;
    }

    private static SkeletonVec3 toVec(AffineMat3x4 m) {
        return new SkeletonVec3((float) m.tx(), (float) m.ty(), (float) m.tz());
    }

    private static AffineMat3x4 parseMatrix(JsonArray arr) {
        double[] d = new double[12];
        for (int i = 0; i < 12; i++) d[i] = arr.get(i).getAsDouble();
        return AffineMat3x4.fromArray(d);
    }

    private static List<AffineMat3x4> parseMatrixList(JsonArray arr) {
        List<AffineMat3x4> out = new ArrayList<>(arr.size());
        for (int i = 0; i < arr.size(); i++) out.add(parseMatrix(arr.get(i).getAsJsonArray()));
        return out;
    }

    private static JsonArray toJsonArray(AffineMat3x4 m) {
        JsonArray a = new JsonArray();
        for (double v : m.toArray()) a.add(v);
        return a;
    }

    private static double matDiff(AffineMat3x4 a, AffineMat3x4 b) {
        double lin = a.linearFrobeniusDistance(b);
        return Math.max(lin, posDist(a, b));
    }

    private static double posDist(AffineMat3x4 a, AffineMat3x4 b) {
        double dx = a.tx() - b.tx(), dy = a.ty() - b.ty(), dz = a.tz() - b.tz();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static double round(double v, int digits) {
        double s = Math.pow(10, digits);
        return Math.round(v * s) / s;
    }

    private static List<double[]> readPositions(JsonObject mesh) {
        JsonArray p = mesh.getAsJsonArray("positions");
        int n = p.size() / 3;
        List<double[]> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            out.add(new double[]{p.get(i * 3).getAsDouble(), p.get(i * 3 + 1).getAsDouble(), p.get(i * 3 + 2).getAsDouble()});
        }
        return out;
    }

    private static List<int[]> readJointIds(JsonObject mesh) {
        return readJointIds(mesh.getAsJsonArray("joints"));
    }

    private static List<int[]> readJointIds(JsonArray arr) {
        List<int[]> out = new ArrayList<>(arr.size());
        for (int i = 0; i < arr.size(); i++) {
            JsonArray sub = arr.get(i).getAsJsonArray();
            int[] a = new int[sub.size()];
            for (int k = 0; k < sub.size(); k++) a[k] = sub.get(k).getAsInt();
            out.add(a);
        }
        return out;
    }

    private static int[] readIntArray(JsonArray arr) {
        int[] a = new int[arr.size()];
        for (int i = 0; i < arr.size(); i++) a[i] = arr.get(i).getAsInt();
        return a;
    }

    private static double[] readDoubleArray(JsonArray arr) {
        double[] a = new double[arr.size()];
        for (int i = 0; i < arr.size(); i++) a[i] = arr.get(i).getAsDouble();
        return a;
    }

    private static List<Integer> findUpperTorsoVerts(
            List<double[]> pos, List<int[]> jts, int[] counts, int torsoIdx, int chestIdx, double midShoulderY) {
        List<Integer> out = new ArrayList<>();
        if (torsoIdx < 0 || chestIdx < 0) return out;
        for (int i = 0; i < pos.size(); i++) {
            if (pos.get(i)[1] < midShoulderY) continue;
            boolean ok = counts[i] > 0;
            for (int k = 0; k < counts[i]; k++) {
                int j = jts.get(i)[k];
                if (j != torsoIdx && j != chestIdx) { ok = false; break; }
            }
            if (ok) out.add(i);
        }
        return out;
    }

    private static int[][] extractSampledEdges(JsonObject mesh, List<double[]> pos, int maxEdges) {
        Set<Long> seen = new HashSet<>();
        List<int[]> list = new ArrayList<>();
        for (Map.Entry<String, JsonElement> pe : mesh.getAsJsonObject("parts").entrySet()) {
            JsonObject part = pe.getValue().getAsJsonObject();
            if (part.get("hidden").getAsBoolean()) continue;
            JsonArray corners = part.getAsJsonArray("corners");
            for (int i = 0; i + 2 < corners.size() && list.size() < maxEdges; i += 3) {
                int a = corners.get(i).getAsJsonArray().get(0).getAsInt();
                int b = corners.get(i + 1).getAsJsonArray().get(0).getAsInt();
                int c = corners.get(i + 2).getAsJsonArray().get(0).getAsInt();
                addEdge(seen, list, pos, a, b);
                addEdge(seen, list, pos, b, c);
                addEdge(seen, list, pos, c, a);
            }
        }
        return list.toArray(new int[0][]);
    }

    private static void addEdge(Set<Long> seen, List<int[]> list, List<double[]> pos, int a, int b) {
        int lo = Math.min(a, b), hi = Math.max(a, b);
        long key = (((long) lo) << 32) | (hi & 0xffffffffL);
        if (!seen.add(key)) return;
        double dx = pos.get(lo)[0] - pos.get(hi)[0];
        double dy = pos.get(lo)[1] - pos.get(hi)[1];
        double dz = pos.get(lo)[2] - pos.get(hi)[2];
        if (dx * dx + dy * dy + dz * dz < 1.0E-6) return;
        list.add(new int[]{lo, hi});
    }

    private static double maxEdgeStretch(
            List<double[]> pos, List<int[]> jts, List<int[]> wIdx, double[] wPool, int[] counts,
            int[][] edges, List<AffineMat3x4> skin) {
        double maxR = 1.0;
        for (int[] e : edges) {
            double[] ba = pos.get(e[0]), bb = pos.get(e[1]);
            double bl = dist3(ba, bb);
            if (bl < 1.0E-3) continue;
            double[] pa = skinPoint(ba, jts.get(e[0]), wIdx.get(e[0]), wPool, counts[e[0]], skin);
            double[] pb = skinPoint(bb, jts.get(e[1]), wIdx.get(e[1]), wPool, counts[e[1]], skin);
            maxR = Math.max(maxR, dist3(pa, pb) / bl);
        }
        return maxR;
    }

    private static double maxVertexVsJointErr(
            List<double[]> pos, List<int[]> jts, List<int[]> wIdx, double[] wPool, int[] counts,
            List<Integer> verts, List<AffineMat3x4> skin, int jointIdx) {
        double max = 0.0;
        for (int vi : verts) {
            double[] p = pos.get(vi);
            double[] sk = skinPoint(p, jts.get(vi), wIdx.get(vi), wPool, counts[vi], skin);
            double[] exp = skin.get(jointIdx).transformPoint(p[0], p[1], p[2]);
            max = Math.max(max, dist3(sk, exp));
        }
        return max;
    }

    private static double[] skinPoint(
            double[] p, int[] js, int[] ws, double[] pool, int cnt, List<AffineMat3x4> skin) {
        double x = 0, y = 0, z = 0;
        for (int k = 0; k < cnt; k++) {
            double[] q = skin.get(js[k]).transformPoint(p[0], p[1], p[2]);
            double w = pool[ws[k]];
            x += q[0] * w; y += q[1] * w; z += q[2] * w;
        }
        return new double[]{x, y, z};
    }

    private static double dist3(double[] a, double[] b) {
        double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static JsonObject summarizeExtraLayers(JsonObject capture) {
        JsonObject out = new JsonObject();
        int total = 0, primaryReuse = 0, staticBind = 0, conditionalHidden = 0, errors = 0, missingTex = 0;
        if (capture.has("extraLayers") && capture.get("extraLayers").isJsonArray()) {
            for (JsonElement el : capture.getAsJsonArray("extraLayers")) {
                if (!el.isJsonObject()) continue;
                JsonObject layer = el.getAsJsonObject();
                total++;
                String mode = layer.has("mode") ? layer.get("mode").getAsString() : "";
                switch (mode) {
                    case "primary_mesh_reuse" -> primaryReuse++;
                    case "static_bind_geometry" -> staticBind++;
                    case "conditional_not_emitted" -> conditionalHidden++;
                    case "capture_error" -> errors++;
                    default -> {}
                }
                if (layer.has("textureMissing") && layer.get("textureMissing").getAsBoolean()) {
                    missingTex++;
                }
            }
        }
        out.addProperty("total", total);
        out.addProperty("primaryMeshReuse", primaryReuse);
        out.addProperty("staticBindGeometry", staticBind);
        out.addProperty("conditionalNotEmitted", conditionalHidden);
        out.addProperty("captureErrors", errors);
        out.addProperty("missingTextures", missingTex);
        return out;
    }

    private static double[][] extractCommonEdges(JsonObject mesh, List<double[]> pos, double minLen, int maxEdges) {
        Set<Long> seen = new HashSet<>();
        List<double[]> list = new ArrayList<>();
        double minSq = minLen * minLen;
        for (Map.Entry<String, JsonElement> pe : mesh.getAsJsonObject("parts").entrySet()) {
            JsonObject part = pe.getValue().getAsJsonObject();
            if (part.get("hidden").getAsBoolean()) continue;
            JsonArray corners = part.getAsJsonArray("corners");
            for (int i = 0; i + 2 < corners.size() && list.size() < maxEdges; i += 3) {
                int a = corners.get(i).getAsJsonArray().get(0).getAsInt();
                int b = corners.get(i + 1).getAsJsonArray().get(0).getAsInt();
                int c = corners.get(i + 2).getAsJsonArray().get(0).getAsInt();
                int[][] pairs = new int[][]{{a, b}, {b, c}, {c, a}};
                for (int[] pr : pairs) {
                    int lo = Math.min(pr[0], pr[1]), hi = Math.max(pr[0], pr[1]);
                    long key = (((long) lo) << 32) | (hi & 0xffffffffL);
                    if (!seen.add(key)) continue;
                    double dx = pos.get(lo)[0] - pos.get(hi)[0];
                    double dy = pos.get(lo)[1] - pos.get(hi)[1];
                    double dz = pos.get(lo)[2] - pos.get(hi)[2];
                    double sq = dx * dx + dy * dy + dz * dz;
                    if (sq < minSq) continue;
                    list.add(new double[]{lo, hi, Math.sqrt(sq)});
                }
            }
        }
        return list.toArray(new double[0][]);
    }

    private static int countSliverEdges(JsonObject mesh, List<double[]> pos, double minLen) {
        Set<Long> seen = new HashSet<>();
        int count = 0;
        double minSq = minLen * minLen;
        for (Map.Entry<String, JsonElement> pe : mesh.getAsJsonObject("parts").entrySet()) {
            JsonObject part = pe.getValue().getAsJsonObject();
            if (part.get("hidden").getAsBoolean()) continue;
            JsonArray corners = part.getAsJsonArray("corners");
            for (int i = 0; i + 2 < corners.size(); i += 3) {
                int a = corners.get(i).getAsJsonArray().get(0).getAsInt();
                int b = corners.get(i + 1).getAsJsonArray().get(0).getAsInt();
                int c = corners.get(i + 2).getAsJsonArray().get(0).getAsInt();
                for (int[] pr : new int[][]{{a, b}, {b, c}, {c, a}}) {
                    int lo = Math.min(pr[0], pr[1]), hi = Math.max(pr[0], pr[1]);
                    long key = (((long) lo) << 32) | (hi & 0xffffffffL);
                    if (!seen.add(key)) continue;
                    double dx = pos.get(lo)[0] - pos.get(hi)[0];
                    double dy = pos.get(lo)[1] - pos.get(hi)[1];
                    double dz = pos.get(lo)[2] - pos.get(hi)[2];
                    double sq = dx * dx + dy * dy + dz * dz;
                    if (sq >= 1.0E-6 && sq < minSq) count++;
                }
            }
        }
        return count;
    }

    private static int[][] extractOriginalTriangles(JsonObject mesh, List<double[]> pos, double minArea, int maxTris) {
        List<int[]> list = new ArrayList<>();
        for (Map.Entry<String, JsonElement> pe : mesh.getAsJsonObject("parts").entrySet()) {
            JsonObject part = pe.getValue().getAsJsonObject();
            if (part.get("hidden").getAsBoolean()) continue;
            JsonArray corners = part.getAsJsonArray("corners");
            for (int i = 0; i + 2 < corners.size() && list.size() < maxTris; i += 3) {
                int a = corners.get(i).getAsJsonArray().get(0).getAsInt();
                int b = corners.get(i + 1).getAsJsonArray().get(0).getAsInt();
                int c = corners.get(i + 2).getAsJsonArray().get(0).getAsInt();
                if (triArea(pos.get(a), pos.get(b), pos.get(c)) >= minArea) {
                    list.add(new int[]{a, b, c});
                }
            }
        }
        return list.toArray(new int[0][]);
    }

    private static double[] computeTriangleAreas(List<double[]> pos, int[][] tris) {
        double[] out = new double[tris.length];
        for (int i = 0; i < tris.length; i++) {
            out[i] = triArea(pos.get(tris[i][0]), pos.get(tris[i][1]), pos.get(tris[i][2]));
        }
        return out;
    }

    private static double triArea(double[] a, double[] b, double[] c) {
        double ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
        double vx = c[0] - a[0], vy = c[1] - a[1], vz = c[2] - a[2];
        double cx = uy * vz - uz * vy;
        double cy = uz * vx - ux * vz;
        double cz = ux * vy - uy * vx;
        return 0.5 * Math.sqrt(cx * cx + cy * cy + cz * cz);
    }

    private static int[][] extractSeamPairs(
            List<double[]> pos, List<int[]> jts, List<int[]> wIdx, double[] pool, int[] counts, int maxPairs) {
        // Bucket vertices by 1mm quantized rest position; pair coincident vertices whose weights differ.
        Map<String, List<Integer>> buckets = new HashMap<>();
        for (int i = 0; i < pos.size(); i++) {
            double[] p = pos.get(i);
            String key = Math.round(p[0] * 1000) + "," + Math.round(p[1] * 1000) + "," + Math.round(p[2] * 1000);
            buckets.computeIfAbsent(key, k -> new ArrayList<>()).add(i);
        }
        List<int[]> pairs = new ArrayList<>();
        for (List<Integer> group : buckets.values()) {
            if (group.size() < 2) continue;
            for (int i = 0; i < group.size() && pairs.size() < maxPairs; i++) {
                int a = group.get(i);
                for (int k = i + 1; k < group.size() && pairs.size() < maxPairs; k++) {
                    int b = group.get(k);
                    if (dist3(pos.get(a), pos.get(b)) > 2.0E-3) continue;
                    if (sameWeights(jts.get(a), wIdx.get(a), counts[a], jts.get(b), wIdx.get(b), counts[b], pool)) {
                        continue;
                    }
                    pairs.add(new int[]{a, b});
                }
            }
        }
        return pairs.toArray(new int[0][]);
    }

    private static boolean sameWeights(int[] ja, int[] wa, int ca, int[] jb, int[] wb, int cb, double[] pool) {
        if (ca != cb) return false;
        for (int i = 0; i < ca; i++) {
            if (ja[i] != jb[i] || Math.abs(pool[wa[i]] - pool[wb[i]]) > 1.0E-3) return false;
        }
        return true;
    }

    private static double[][] skinFirstN(
            List<double[]> pos, List<int[]> jts, List<int[]> wIdx, double[] pool, int[] counts,
            int n, List<AffineMat3x4> skin) {
        double[][] out = new double[n][];
        for (int i = 0; i < n; i++) {
            out[i] = skinPoint(pos.get(i), jts.get(i), wIdx.get(i), pool, counts[i], skin);
        }
        return out;
    }

    private static double[] evalCommonEdgeStretch(double[][] posed, double[][] edges) {
        if (edges.length == 0) return new double[]{1.0, 1.0};
        double[] ratios = new double[edges.length];
        for (int i = 0; i < edges.length; i++) {
            int a = (int) edges[i][0], b = (int) edges[i][1];
            ratios[i] = dist3(posed[a], posed[b]) / edges[i][2];
        }
        java.util.Arrays.sort(ratios);
        return new double[]{ratios[Math.min(ratios.length - 1, (int) Math.floor(ratios.length * 0.95))], ratios[ratios.length - 1]};
    }

    private static double[] evalAreaDistortion(double[][] posed, int[][] tris, double[] restAreas) {
        if (tris.length == 0) return new double[]{0.0, 0.0};
        double[] errs = new double[tris.length];
        for (int i = 0; i < tris.length; i++) {
            double area = triArea(posed[tris[i][0]], posed[tris[i][1]], posed[tris[i][2]]);
            errs[i] = Math.abs(area / restAreas[i] - 1.0);
        }
        java.util.Arrays.sort(errs);
        return new double[]{errs[Math.min(errs.length - 1, (int) Math.floor(errs.length * 0.95))], errs[errs.length - 1]};
    }

    private static double evalSeamGap(double[][] posed, int[][] seamPairs) {
        double max = 0.0;
        for (int[] pr : seamPairs) {
            max = Math.max(max, dist3(posed[pr[0]], posed[pr[1]]));
        }
        return max;
    }
}
