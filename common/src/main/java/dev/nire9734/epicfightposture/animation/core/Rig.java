package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/**
 * Immutable canonical rig forest. IDs are source-stable identities, not display names
 * or EF joint indices. Input order preserves sibling/root ordering. All transforms
 * are in canonical block units; pivot, when captured, is in parent-local coordinates.
 */
public final class Rig {
    public enum Role { JOINT, COMPONENT_ROOT, MANAGEMENT_ROOT, UNKNOWN }

    public record Joint(String id, String name, Optional<String> parentId, Role role,
                        AffineTransform localBind, Evidence.Observation<Vec3> pivot, Evidence evidence) {
        public Joint {
            Evidence.requireId(id,"joint id");
            Objects.requireNonNull(name); Objects.requireNonNull(parentId); Objects.requireNonNull(role);
            Objects.requireNonNull(localBind); Objects.requireNonNull(pivot); Objects.requireNonNull(evidence);
            parentId.ifPresent(p -> Evidence.requireId(p,"parent id"));
            if (parentId.filter(id::equals).isPresent()) throw new IllegalArgumentException("self parent: "+id);
            if (parentId.isPresent() && role==Role.MANAGEMENT_ROOT)
                throw new IllegalArgumentException("management root has parent: "+id);
            localBind.inverse();
        }
    }

    private final List<Joint> joints;
    private final Map<String,Joint> byId;
    private final List<String> roots;
    private final Map<String,List<String>> children;
    private final List<String> parentFirst;
    private final Map<String,AffineTransform> modelBind;
    private final Map<String,AffineTransform> inverseModelBind;

    public Rig(List<Joint> input) {
        joints=List.copyOf(input);
        if(joints.isEmpty()) throw new IllegalArgumentException("empty rig");
        Map<String,Joint> nodes=new LinkedHashMap<>();
        Map<String,List<String>> childLists=new LinkedHashMap<>();
        for(Joint j:joints) {
            if(nodes.putIfAbsent(j.id(),j)!=null) throw new IllegalArgumentException("duplicate joint id: "+j.id());
            childLists.put(j.id(),new ArrayList<>());
        }
        List<String> rootList=new ArrayList<>();
        for(Joint j:joints) {
            if(j.parentId().isEmpty()) rootList.add(j.id());
            else {
                String parent=j.parentId().orElseThrow();
                List<String> siblings=childLists.get(parent);
                if(siblings==null) throw new IllegalArgumentException("missing parent: "+parent);
                siblings.add(j.id());
            }
        }
        byId=Collections.unmodifiableMap(nodes);
        childLists.replaceAll((id,list)->List.copyOf(list));
        children=Collections.unmodifiableMap(childLists);
        roots=List.copyOf(rootList);
        // Iterative, deterministic traversal; rootless/disconnected cycles fail.
        Deque<String> pending=new ArrayDeque<>(roots);
        List<String> ordered=new ArrayList<>();
        while(!pending.isEmpty()) {
            String id=pending.removeFirst();
            ordered.add(id);
            pending.addAll(children.get(id));
        }
        if(ordered.size()!=joints.size()) throw new IllegalArgumentException("cycle in rig");
        parentFirst=List.copyOf(ordered);
        Map<String,AffineTransform> local=new LinkedHashMap<>();
        for(Joint j:joints) local.put(j.id(),j.localBind());
        modelBind=evaluate(local);
        Map<String,AffineTransform> inverses=new LinkedHashMap<>();
        modelBind.forEach((id,m)->inverses.put(id,m.inverse()));
        inverseModelBind=Collections.unmodifiableMap(inverses);
    }

    public List<Joint> joints() { return joints; }
    public Map<String,Joint> byId() { return byId; }
    public List<String> roots() { return roots; }
    public Map<String,List<String>> children() { return children; }
    public List<String> parentFirst() { return parentFirst; }
    public Map<String,AffineTransform> modelBind() { return modelBind; }
    public Map<String,AffineTransform> inverseModelBind() { return inverseModelBind; }

    /** Exact and complete absolute local transforms, never an implicit bind fallback. */
    Map<String,AffineTransform> evaluate(Map<String,AffineTransform> local) {
        if(!local.keySet().equals(byId.keySet())) throw new IllegalArgumentException("pose joint set mismatch");
        Map<String,AffineTransform> model=new LinkedHashMap<>();
        for(String id:parentFirst) {
            AffineTransform l=Objects.requireNonNull(local.get(id),"local transform");
            l.inverse();
            Optional<String> parent=byId.get(id).parentId();
            AffineTransform m=parent.isPresent()?model.get(parent.orElseThrow()).multiply(l):l;
            m.inverse();
            model.put(id,m);
        }
        return Collections.unmodifiableMap(model);
    }
}
