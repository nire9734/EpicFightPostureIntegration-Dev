package dev.nire9734.epicfightposture.base;

import com.mojang.blaze3d.vertex.VertexConsumer;

import java.util.ArrayList;
import java.util.List;

/** A mesh-draw witness. This sink never sends vertices to the GPU. */
final class VertexCapture implements VertexConsumer {
    private final List<float[]> vertices = new ArrayList<>();
    private float x, y, z, u, v;

    List<float[]> vertices() {
        return vertices;
    }

    @Override public VertexConsumer vertex(double x, double y, double z) {
        this.x = (float) x;
        this.y = (float) y;
        this.z = (float) z;
        this.u = this.v = 0;
        return this;
    }

    @Override public VertexConsumer uv(float u, float v) {
        this.u = u;
        this.v = v;
        return this;
    }

    @Override public void endVertex() {
        if (vertices.size() >= 120_000) throw new IllegalStateException("draw vertex budget exceeded");
        vertices.add(new float[]{x, y, z, u, v});
    }

    @Override public VertexConsumer color(int red, int green, int blue, int alpha) { return this; }
    @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
    @Override public VertexConsumer uv2(int u, int v) { return this; }
    @Override public VertexConsumer normal(float x, float y, float z) { return this; }
    @Override public void defaultColor(int red, int green, int blue, int alpha) {}
    @Override public void unsetDefaultColor() {}
}
