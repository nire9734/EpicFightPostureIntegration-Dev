package dev.nire9734.epicfightposture.compat.humanoid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidSkeletonDescriptor;
import dev.nire9734.epicfightposture.mixin.client.LivingEntityRendererLayersAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.model.Armature;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Capture-only bridge (lives under {@code tools/base/forge/}, never packaged into
 * production JARs) that replays every source {@link RenderLayer} individually at
 * Bind Pose using EFPI's real {@link LivingRenderLayerReplay},
 * {@link LionfishPrimaryModelLayerBridge}, {@link LionfishSecondaryModelLayerBridge},
 * and {@link LayerPoseOverrideContext}.
 */
public final class ExtraLayerCaptureBridge {
    private static final Pattern TEX_ID_PATTERN = Pattern.compile("texture\\[id=([^\\],\\s]+)");
    private static final Pattern ANY_PNG_PATTERN = Pattern.compile("([a-z0-9_.-]+:[a-z0-9_./-]+\\.png)");
    // Sentinel non-fullbright light (block=8, sky=8) so fullbright emissive overrides stand out unambiguously.
    private static final int SENTINEL_LIGHT = 0x00800080;
    private static final int MAX_STATIC_LAYER_VERTS = 24_000;

    private ExtraLayerCaptureBridge() {}

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List<Map<String, Object>> captureLayers(
            Minecraft mc,
            Path outputDir,
            String stem,
            LivingEntity entity,
            EntityRenderer<?> renderer,
            Armature armature,
            SkinnedMesh primaryMesh,
            HumanoidSkeletonDescriptor primaryDescriptor,
            ResourceLocation primaryTexture,
            List<float[]> bindDrawVertices) {
        List<Map<String, Object>> results = new ArrayList<>();
        if (!(renderer instanceof LivingEntityRenderer living)
                || !(living instanceof LivingEntityRendererLayersAccessor accessor)
                || armature == null
                || primaryMesh == null) {
            return results;
        }
        List<RenderLayer<?, ?>> layers = accessor.efpi$getLayers();
        if (layers == null || layers.isEmpty()) {
            return results;
        }
        EntityModel model = living.getModel();
        if (model == null) {
            return results;
        }

        // Ensure armature holds Bind Pose matrices before layer replay.
        armature.setPose(new Pose());

        try (SourceModelPreparation.Scope ignored =
                     SourceModelPreparation.open(entity, (EntityRenderer<LivingEntity>) renderer, 0.0F)) {
            SpecialRenderHooks.beginLayerReplay();
            try {
                for (int i = 0; i < layers.size(); i++) {
                    RenderLayer layer = layers.get(i);
                    if (layer == null) continue;
                    String layerClass = layer.getClass().getName();
                    String shortName = layer.getClass().getSimpleName();
                    if (shortName.isEmpty()) shortName = layerClass;

                    LayerBufferSource captureBuf = new LayerBufferSource();
                    Throwable error = null;
                    try {
                        LivingRenderLayerReplay.render(
                                entity, model, List.of(layer), captureBuf,
                                new PoseStack(), SENTINEL_LIGHT, 0.0F,
                                armature, primaryMesh, primaryDescriptor);
                    } catch (Throwable t) {
                        error = t;
                    }

                    List<Map<String, Object>> emittedDraws = new ArrayList<>();
                    for (Map.Entry<RenderType, LayerVertexCapture> de : captureBuf.buffers.entrySet()) {
                        LayerVertexCapture vc = de.getValue();
                        if (vc.vertices.isEmpty()) continue;
                        RenderType rt = de.getKey();
                        emittedDraws.add(describeDraw(
                                mc, outputDir, stem, i, shortName, layerClass,
                                rt, vc, primaryTexture, bindDrawVertices));
                    }

                    if (!emittedDraws.isEmpty()) {
                        results.addAll(emittedDraws);
                    } else if (error != null) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("layerIndex", i);
                        row.put("layerName", shortName);
                        row.put("layerClass", layerClass);
                        row.put("mode", "capture_error");
                        row.put("visibleAtCapture", false);
                        row.put("retargetFollow", "unavailable");
                        row.put("reason", error.getClass().getSimpleName() + ": " + String.valueOf(error.getMessage()));
                        results.add(row);
                    } else {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("layerIndex", i);
                        row.put("layerName", shortName);
                        row.put("layerClass", layerClass);
                        row.put("mode", "conditional_not_emitted");
                        row.put("visibleAtCapture", false);
                        row.put("retargetFollow", "unavailable");
                        row.put("reason", captureBuf.seenTypes.isEmpty()
                                ? "0 vertices emitted at capture entity state (e.g. HP/phase/shield/rider condition)"
                                : "RenderType requested (" + captureBuf.seenTypes.get(0) + ") but 0 vertices emitted");
                        results.add(row);
                    }
                }
            } finally {
                SpecialRenderHooks.endLayerReplay();
            }
        }
        return results;
    }

    private static Map<String, Object> describeDraw(
            Minecraft mc,
            Path outputDir,
            String stem,
            int layerIndex,
            String shortName,
            String layerClass,
            RenderType rt,
            LayerVertexCapture vc,
            ResourceLocation primaryTexture,
            List<float[]> bindDrawVertices) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("layerIndex", layerIndex);
        row.put("layerName", shortName);
        row.put("layerClass", layerClass);
        row.put("visibleAtCapture", true);
        String rtStr = rt.toString();
        row.put("renderType", rtStr.length() > 260 ? rtStr.substring(0, 260) : rtStr);
        int arity = rt.mode() == VertexFormat.Mode.QUADS ? 4
                : (rt.mode() == VertexFormat.Mode.TRIANGLES ? 3 : 0);
        row.put("arity", arity);
        row.put("vertexCount", vc.vertices.size());

        // Color & emissive detection from actual emitted vertices + RenderType attributes.
        double sr = 0, sg = 0, sb = 0, sa = 0;
        int fullbrightCount = 0;
        for (float[] v : vc.vertices) {
            sr += v[5]; sg += v[6]; sb += v[7]; sa += v[8];
            if (v[9] >= 224 && v[10] >= 224) fullbrightCount++;
        }
        int cnt = vc.vertices.size();
        float[] avgColor = new float[]{
                (float) (sr / cnt), (float) (sg / cnt), (float) (sb / cnt), (float) (sa / cnt)
        };
        row.put("color", avgColor);

        String low = rtStr.toLowerCase(Locale.ROOT);
        boolean rtEmissive = low.contains("eyes") || low.contains("emissive") || low.contains("glow")
                || low.contains("fullbright") || low.contains("energy") || low.contains("lightning");
        boolean vertexEmissive = fullbrightCount > cnt / 2;
        boolean emissive = rtEmissive || vertexEmissive;
        boolean ghost = low.contains("ghost");
        boolean additive = low.contains("additive") || low.contains("eyes") || low.contains("lightning");
        boolean translucent = ghost || additive || low.contains("translucent")
                || low.contains("entity_alpha") || low.contains("glow") || avgColor[3] < 0.99F;
        boolean noCull = low.contains("no_cull") || low.contains("cull[false]") || low.contains("cullstate=no_cull");
        row.put("emissive", emissive);
        row.put("ghost", ghost);
        row.put("additive", additive);
        row.put("translucent", translucent);
        row.put("noCull", noCull);

        // Texture extraction & PNG export.
        ResourceLocation texId = extractTextureId(rt, rtStr);
        if (texId != null) {
            row.put("textureId", texId.toString());
            if (primaryTexture != null && texId.equals(primaryTexture)) {
                row.put("texture", stem + ".png");
            } else {
                String safeFile = "layer_" + texId.toString()
                        .replace(':', '_')
                        .replace('/', '_')
                        .replaceAll("[^a-zA-Z0-9._-]", "_");
                if (!safeFile.endsWith(".png")) safeFile += ".png";
                try {
                    if (saveTexture(mc, outputDir, texId, safeFile)) {
                        row.put("texture", safeFile);
                    } else {
                        row.put("textureMissing", true);
                    }
                } catch (IOException e) {
                    row.put("textureMissing", true);
                    row.put("textureError", e.toString());
                }
            }
        } else {
            row.put("textureMissing", true);
        }

        // Honest classification: check if emitted triangle stream matches primary Bind-Pose mesh exactly.
        boolean matchesPrimary = arity == 3 && matchesPrimaryMesh(vc.vertices, bindDrawVertices);
        if (matchesPrimary) {
            row.put("mode", "primary_mesh_reuse");
            row.put("retargetFollow", "full_skinned_abcd");
        } else if (arity == 3 || arity == 4) {
            row.put("mode", "static_bind_geometry");
            row.put("retargetFollow", "bind_only_missing_skin_weights");
            row.put("reason", "non-primary layer geometry (secondary model, procedural effect, or rigid ModelPart); skin weights not captured for A/B/C/D deformation");
            if (vc.vertices.size() <= MAX_STATIC_LAYER_VERTS) {
                List<float[]> packed = new ArrayList<>(vc.vertices.size());
                for (float[] v : vc.vertices) {
                    packed.add(new float[]{v[0], v[1], v[2], v[3], v[4]});
                }
                row.put("vertices", packed);
            } else {
                row.put("geometryTruncated", true);
                row.put("reason", "non-primary layer geometry exceeds vertex budget (" + vc.vertices.size() + " > " + MAX_STATIC_LAYER_VERTS + ")");
            }
        } else {
            row.put("mode", "unsupported_primitive");
            row.put("retargetFollow", "unavailable");
            row.put("reason", "unsupported VertexFormat.Mode: " + rt.mode());
        }
        return row;
    }

    private static boolean matchesPrimaryMesh(List<float[]> layerVerts, List<float[]> bindDrawVerts) {
        if (bindDrawVerts == null || bindDrawVerts.isEmpty() || layerVerts.size() != bindDrawVerts.size()) {
            return false;
        }
        int step = Math.max(1, layerVerts.size() / 512);
        for (int i = 0; i < layerVerts.size(); i += step) {
            float[] a = layerVerts.get(i);
            float[] b = bindDrawVerts.get(i);
            float dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
            float du = a[3] - b[3], dv = a[4] - b[4];
            if (dx * dx + dy * dy + dz * dz > 1.0E-4F || du * du + dv * dv > 1.0E-4F) {
                return false;
            }
        }
        // Check last vertex as well.
        float[] a = layerVerts.get(layerVerts.size() - 1);
        float[] b = bindDrawVerts.get(bindDrawVerts.size() - 1);
        float dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return dx * dx + dy * dy + dz * dz <= 1.0E-4F;
    }

    private static ResourceLocation extractTextureId(RenderType rt, String rtStr) {
        // 1. Try reflective RenderType.CompositeRenderType.state.textureState.cutoutTexture()
        try {
            Method stateMethod = findNoArgMethod(rt.getClass(), "state");
            Object state = stateMethod != null ? stateMethod.invoke(rt) : null;
            if (state == null) {
                Field sf = findField(rt.getClass(), "state");
                if (sf != null) {
                    sf.setAccessible(true);
                    state = sf.get(rt);
                }
            }
            if (state != null) {
                Field tf = findField(state.getClass(), "textureState");
                if (tf != null) {
                    tf.setAccessible(true);
                    Object ts = tf.get(state);
                    if (ts != null) {
                        Method cutout = findNoArgMethod(ts.getClass(), "cutoutTexture");
                        if (cutout != null) {
                            Object opt = cutout.invoke(ts);
                            if (opt instanceof Optional<?> o && o.isPresent() && o.get() instanceof ResourceLocation rl) {
                                return rl;
                            }
                        }
                        Field texField = findField(ts.getClass(), "texture");
                        if (texField != null) {
                            texField.setAccessible(true);
                            Object v = texField.get(ts);
                            if (v instanceof Optional<?> o && o.isPresent() && o.get() instanceof ResourceLocation rl) {
                                return rl;
                            }
                            if (v instanceof ResourceLocation rl) {
                                return rl;
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
            // Fall through to string extraction.
        }
        // 2. Fallback string extraction on CompositeRenderType.toString().
        Matcher m1 = TEX_ID_PATTERN.matcher(rtStr);
        if (m1.find()) {
            return ResourceLocation.tryParse(m1.group(1));
        }
        Matcher m2 = ANY_PNG_PATTERN.matcher(rtStr);
        if (m2.find()) {
            return ResourceLocation.tryParse(m2.group(1));
        }
        return null;
    }

    private static boolean saveTexture(Minecraft mc, Path output, ResourceLocation texture, String file) throws IOException {
        Path destination = output.resolve(file);
        if (Files.exists(destination)) return true;
        var resource = mc.getResourceManager().getResource(texture);
        if (resource.isEmpty()) return false;
        try (var input = resource.orElseThrow().open()) {
            byte[] bytes = input.readNBytes(8 * 1024 * 1024 + 1);
            if (bytes.length > 8 * 1024 * 1024) throw new IOException("layer texture exceeds capture budget");
            Files.write(destination, bytes);
        }
        return true;
    }

    private static Method findNoArgMethod(Class<?> type, String name) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterCount() == 0) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    private static Field findField(Class<?> type, String name) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                return c.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {}
        }
        return null;
    }

    private static final class LayerBufferSource implements MultiBufferSource {
        final Map<RenderType, LayerVertexCapture> buffers = new LinkedHashMap<>();
        final List<String> seenTypes = new ArrayList<>();

        @Override
        public VertexConsumer getBuffer(RenderType renderType) {
            if (seenTypes.size() < 8) seenTypes.add(renderType.toString());
            LayerVertexCapture vc = buffers.computeIfAbsent(renderType, k -> new LayerVertexCapture());
            LionfishLayerRenderTargetCapture.record(this, renderType, vc);
            return vc;
        }
    }

    private static final class LayerVertexCapture implements VertexConsumer {
        final List<float[]> vertices = new ArrayList<>();
        float x, y, z, u, v;
        float r = 1, g = 1, b = 1, a = 1;
        int lu, lv;

        @Override public VertexConsumer vertex(double x, double y, double z) {
            this.x = (float) x; this.y = (float) y; this.z = (float) z;
            this.u = this.v = 0;
            this.r = this.g = this.b = this.a = 1;
            this.lu = this.lv = 0;
            return this;
        }
        @Override public VertexConsumer color(int red, int green, int blue, int alpha) {
            this.r = red / 255.0F; this.g = green / 255.0F; this.b = blue / 255.0F; this.a = alpha / 255.0F;
            return this;
        }
        @Override public VertexConsumer uv(float u, float v) { this.u = u; this.v = v; return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
        @Override public VertexConsumer uv2(int u, int v) { this.lu = u; this.lv = v; return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { return this; }
        @Override public void endVertex() {
            if (vertices.size() >= 120_000) return;
            vertices.add(new float[]{x, y, z, u, v, r, g, b, a, lu, lv});
        }
        @Override public void defaultColor(int red, int green, int blue, int alpha) {}
        @Override public void unsetDefaultColor() {}
    }
}
