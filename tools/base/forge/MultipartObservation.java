package dev.nire9734.epicfightposture.base;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.entity.PartEntity;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.EntityPatch;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Read-only, post-construction evidence for a visual-only preview. */
final class MultipartObservation {
    private static final int MAX_PARTS = 64;

    record Part(int id, String implementation, boolean sameType, List<Double> bounds) {}
    record Snapshot(String result, List<Part> parts) {
        boolean verified() {
            return result.equals("observed");
        }

        boolean matchesTopology(Snapshot other) {
            if (other == null || !verified() || !other.verified() || parts.size() != other.parts.size()) return false;
            for (int i = 0; i < parts.size(); i++) {
                Part a = parts.get(i), b = other.parts.get(i);
                if (a.id != b.id || a.sameType != b.sameType || !a.implementation.equals(b.implementation)) return false;
            }
            return true;
        }
    }

    private MultipartObservation() {}

    static Snapshot capture(LivingEntity parent) {
        try {
            if (!parent.isMultipartEntity()) return rejected("not_multipart");
            var children = parent.getParts();
            if (children == null || children.length == 0 || children.length > MAX_PARTS) {
                return rejected("part_count_unresolved");
            }
            var parts = new ArrayList<Part>(children.length);
            var ids = new HashSet<Integer>();
            ids.add(parent.getId());
            for (PartEntity<?> child : children) {
                if (child == null) return rejected("null_child");
                Entity entity = child;
                if (entity instanceof LivingEntity || child.getParent() != parent || child.level() != parent.level()
                        || child.isRemoved() || child.isMultipartEntity() || !ids.add(child.getId())) {
                    return rejected("child_ownership_or_lifecycle_unresolved");
                }
                if (EpicFightCapabilities.getEntityPatch(child, EntityPatch.class) != null) {
                    return rejected("child_patch_present");
                }
                var box = child.getBoundingBox().move(-parent.getX(), -parent.getY(), -parent.getZ());
                var bounds = List.of(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
                if (bounds.stream().anyMatch(value -> !Double.isFinite(value))
                        || box.getXsize() <= 0 || box.getYsize() <= 0 || box.getZsize() <= 0) {
                    return rejected("invalid_child_bounds");
                }
                parts.add(new Part(child.getId(), child.getClass().getName(), child.getType() == parent.getType(), bounds));
            }
            return new Snapshot("observed", List.copyOf(parts));
        } catch (RuntimeException | LinkageError failure) {
            return rejected("part_query_failed");
        }
    }

    private static Snapshot rejected(String reason) {
        return new Snapshot(reason, List.of());
    }
}
