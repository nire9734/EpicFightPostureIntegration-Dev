package dev.nire9734.epicfightposture.compat.humanoid.client;

import dev.nire9734.epicfightposture.animation.core.*;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.lang.reflect.*;
import java.util.*;

/** Read-only cube schema bridge. Uses the verified EF-supported Mojang/SRG schema, not structural field order;
 * unknown UV names remain unknown. */
final class RawCubeGeometry {
    static Vec3 vec(Vector3f v) { return new Vec3(v.x(),v.y(),v.z()); }
    static AffineTransform affine(Matrix4f m) {
        return new AffineTransform(m.m00(),m.m10(),m.m20(),m.m30(),
                m.m01(),m.m11(),m.m21(),m.m31(),m.m02(),m.m12(),m.m22(),m.m32());
    }
    static Evidence evidence(String provider,String detail) {
        return new Evidence(Evidence.Origin.AUTHORED,provider,detail);
    }
    static <T> Evidence.Observation<T> unknown(String provider,String detail) {
        return Evidence.Observation.unknown(new Evidence(Evidence.Origin.UNKNOWN,provider,detail));
    }
    static void emit(SnapshotCapture capture,String owner,List<SnapshotCapture.Corner> corners,Evidence e) {
        capture.face(owner,corners,unknown(e.provider(),"material is renderer-owned"),
                unknown(e.provider(),"texture layer is renderer-owned"),e);
    }
    static SnapshotCapture.Corner corner(AffineTransform pose,Vec3 position,Vector3f normal,
                                          Evidence.Observation<List<Mesh.Uv>> uv,Evidence e) {
        var n=normal==null||normal.lengthSquared()==0
                ?RawCubeGeometry.<Vec3>unknown(e.provider(),"normal unavailable or degenerate")
                :Evidence.Observation.present(pose.transformNormal(vec(normal)),e);
        return new SnapshotCapture.Corner(pose.transformPoint(position),n,uv);
    }
    static void cube(SnapshotCapture capture,String owner,Object cube,AffineTransform pose,
                     boolean lionfish,Evidence e) throws ReflectiveOperationException {
        Objects.requireNonNull(cube,"null cube");
        Field faces=lionfish?named(cube.getClass(),"quads"):mapped(cube.getClass(),"polygons","f_104341_",Class::isArray);
        Object array=Objects.requireNonNull(faces.get(cube),"missing cube faces");
        for(int i=0;i<Array.getLength(array);i++) {
            Object face=Array.get(array,i);
            if(face==null) continue; // providers omit unused cube sides
            Field vf=lionfish?named(face.getClass(),"vertexPositions"):mapped(face.getClass(),"vertices","f_104359_",Class::isArray);
            Field nf=lionfish?named(face.getClass(),"normal"):mapped(face.getClass(),"normal","f_104360_",Vector3f.class::isAssignableFrom);
            Object corners=Objects.requireNonNull(vf.get(face),"missing face corners");
            Vector3f normal=(Vector3f)nf.get(face);
            List<SnapshotCapture.Corner> result=new ArrayList<>();
            for(int j=0;j<Array.getLength(corners);j++) {
                Object v=Objects.requireNonNull(Array.get(corners,j),"null vertex");
                Field pos=lionfish?named(v.getClass(),"position"):mapped(v.getClass(),"pos","f_104371_",Vector3f.class::isAssignableFrom);
                var uv=RawCubeGeometry.<List<Mesh.Uv>>unknown(e.provider(),"UV field mapping unavailable");
                try {
                    Field u=lionfish?named(v.getClass(),"textureU"):mapped(v.getClass(),"u","f_104372_",t->t==float.class);
                    Field t=lionfish?named(v.getClass(),"textureV"):mapped(v.getClass(),"v","f_104373_",c->c==float.class);
                    uv=Evidence.Observation.present(List.of(new Mesh.Uv(u.getFloat(v),t.getFloat(v))),e);
                } catch(NoSuchFieldException unavailable) { /* no speculative float order */ }
                result.add(corner(pose,vec((Vector3f)pos.get(v)),normal,uv,e));
            }
            emit(capture,owner,result,e);
        }
    }
    // Names verified against the actual EF 20.15.5 / 21.18.0 access transformers
    // and VanillaModelTransformer bytecode. Never choose an injected field by type/order.
    static Field mapped(Class<?> type,String mojang,String srg,java.util.function.Predicate<Class<?>> expected)
            throws NoSuchFieldException {
        Field result=null;
        for(String name:List.of(mojang,srg)) {
            Field candidate;
            try { candidate=type.getDeclaredField(name); }
            catch(NoSuchFieldException absent){continue;}
            if(Modifier.isStatic(candidate.getModifiers())||!expected.test(candidate.getType()))
                throw new NoSuchFieldException("wrong mapped field shape: "+type.getName()+"."+name);
            if(result!=null)throw new NoSuchFieldException("ambiguous mapped aliases: "+type.getName()+"."+mojang);
            result=candidate;
        }
        if(result==null)throw new NoSuchFieldException("missing mapped field: "+type.getName()+"."+mojang+"/"+srg);
        result.setAccessible(true);return result;
    }
    static Field named(Class<?> type,String name) throws NoSuchFieldException {
        Field f=type.getDeclaredField(name);f.setAccessible(true);return f;
    }
    private RawCubeGeometry() {}
}
