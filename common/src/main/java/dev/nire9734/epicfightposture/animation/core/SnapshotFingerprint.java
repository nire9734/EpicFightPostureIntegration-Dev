package dev.nire9734.epicfightposture.animation.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.function.Consumer;

/** Versioned SHA-256 over explicit length-delimited fields; no JVM hashCode/toString/map ordering.
 * Structural hashes exclude generation and top-level model identity (field provenance is included); model identity incorporates both
 * content hashes and source/variant, while instance hash also incorporates generation. */
public record SnapshotFingerprint(String rig, String mesh, String model, String instance) {
    /** Exact F2 structural digest, also usable for the expanded rig without a mesh snapshot. */
    public static String rigOf(Rig rig) {
        return hash("rig",w->{
            w.i(rig.joints().size());
            for(Rig.Joint j:rig.joints()) {
                w.s(j.id()); w.s(j.name()); w.b(j.parentId().isPresent()); j.parentId().ifPresent(w::s);
                w.s(j.role().name()); w.affine(j.localBind()); w.obs(j.pivot(),w::vec); w.evidence(j.evidence());
            }
        });
    }
    public static SnapshotFingerprint of(ModelSnapshot s) {
        String rig=rigOf(s.rig());
        String mesh=hash("mesh",w->w.obs(s.mesh(),m->{
            w.evidence(m.evidence()); w.i(m.vertices().size());
            for(Mesh.Vertex v:m.vertices()) {
                w.vec(v.position()); w.obs(v.normal(),w::vec);
                w.obs(v.uvSets(),uv->{w.i(uv.size());for(Mesh.Uv p:uv){w.d(p.u());w.d(p.v());}});
                w.obs(v.color(),c->{w.d(c.r());w.d(c.g());w.d(c.b());w.d(c.a());});
                w.s(v.skin().kind().name()); w.evidence(v.skin().evidence());
                // Influence order is not geometric topology. Joint identity defines its meaning.
                var weights=v.skin().influences().stream().sorted(Comparator.comparing(Mesh.Influence::jointId)).toList();
                w.i(weights.size()); for(var i:weights){w.s(i.jointId());w.d(i.weight());}
                w.evidence(v.evidence());
            }
            w.i(m.faces().size()); for(Mesh.Face f:m.faces()) {
                w.i(f.indices().size()); f.indices().forEach(w::i); w.obs(f.ownerJoint(),w::s);
                w.obs(f.material(),w::s); w.obs(f.textureLayer(),w::s); w.evidence(f.evidence());
            }
        }));
        String model=hash("model",w->{
            w.s(s.provider());w.s(s.modelId());w.obs(s.variant(),w::s);w.obs(s.sourceFrame(),f->{
                w.s(f.sourceX().name());w.s(f.sourceY().name());w.s(f.sourceZ().name());w.d(f.blocksPerUnit());w.vec(f.sourceOrigin());
            });w.s(rig);w.s(mesh);w.evidence(s.evidence());
        });
        return new SnapshotFingerprint(rig,mesh,model,hash("instance",w->{w.s(model);w.l(s.generation());}));
    }

    private static String hash(String domain,Consumer<Writer> consumer) {
        try {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            try(DataOutputStream stream=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),digest))) {
                Writer w=new Writer(stream); w.s("efpi.snapshot.v1");w.s(domain);consumer.accept(w);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch(NoSuchAlgorithmException|IOException e) { throw new IllegalStateException(e); }
    }
    private record Writer(DataOutputStream out) {
        void i(int v){try{out.writeInt(v);}catch(IOException e){throw new UncheckedIOException(e);}}
        void l(long v){try{out.writeLong(v);}catch(IOException e){throw new UncheckedIOException(e);}}
        void b(boolean v){i(v?1:0);}
        void d(double v){l(Double.doubleToLongBits(v==0?0:v));}
        void s(String v){byte[] bytes=v.getBytes(StandardCharsets.UTF_8);i(bytes.length);try{out.write(bytes);}catch(IOException e){throw new UncheckedIOException(e);}}
        void vec(Vec3 v){d(v.x());d(v.y());d(v.z());}
        void affine(AffineTransform a){vec(a.columnX());vec(a.columnY());vec(a.columnZ());vec(a.translation());}
        void evidence(Evidence e){s(e.origin().name());s(e.provider());s(e.detail());}
        <T> void obs(Evidence.Observation<T> o,Consumer<T> value){s(o.state().name());evidence(o.evidence());o.value().ifPresent(value);}
    }
}
