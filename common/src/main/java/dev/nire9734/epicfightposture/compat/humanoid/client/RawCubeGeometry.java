package dev.nire9734.epicfightposture.compat.humanoid.client;

import dev.nire9734.epicfightposture.animation.core.*;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.Predicate;

/** Read-only cube schema bridge. Refuses ambiguous structural fields; unknown UV
 * names are not guessed from reflection declaration order in production mappings. */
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
        Field faces=lionfish?named(cube.getClass(),"quads"):unique(cube.getClass(),f->f.getType().isArray());
        Object array=Objects.requireNonNull(faces.get(cube),"missing cube faces");
        for(int i=0;i<Array.getLength(array);i++) {
            Object face=Array.get(array,i);
            if(face==null) continue; // providers omit unused cube sides
            Field vf=lionfish?named(face.getClass(),"vertexPositions"):unique(face.getClass(),f->f.getType().isArray());
            Field nf=lionfish?named(face.getClass(),"normal"):unique(face.getClass(),f->Vector3f.class.isAssignableFrom(f.getType()));
            Object corners=Objects.requireNonNull(vf.get(face),"missing face corners");
            Vector3f normal=(Vector3f)nf.get(face);
            List<SnapshotCapture.Corner> result=new ArrayList<>();
            for(int j=0;j<Array.getLength(corners);j++) {
                Object v=Objects.requireNonNull(Array.get(corners,j),"null vertex");
                Field pos=lionfish?named(v.getClass(),"position"):unique(v.getClass(),f->Vector3f.class.isAssignableFrom(f.getType()));
                var uv=RawCubeGeometry.<List<Mesh.Uv>>unknown(e.provider(),"UV field mapping unavailable");
                try {
                    Field u=named(v.getClass(),lionfish?"textureU":"u"), t=named(v.getClass(),lionfish?"textureV":"v");
                    uv=Evidence.Observation.present(List.of(new Mesh.Uv(u.getFloat(v),t.getFloat(v))),e);
                } catch(NoSuchFieldException unavailable) { /* no speculative float order */ }
                result.add(corner(pose,vec((Vector3f)pos.get(v)).scale(1.0/16),normal,uv,e));
            }
            emit(capture,owner,result,e);
        }
    }
    static Field unique(Class<?> type,Predicate<Field> predicate) throws NoSuchFieldException {
        Field result=null;
        for(Field f:type.getDeclaredFields()) if(!Modifier.isStatic(f.getModifiers())&&predicate.test(f)) {
            if(result!=null) throw new NoSuchFieldException("ambiguous fields in "+type.getName());
            result=f;
        }
        if(result==null) throw new NoSuchFieldException("missing field in "+type.getName());
        result.setAccessible(true);return result;
    }
    static Field named(Class<?> type,String name) throws NoSuchFieldException {
        Field f=type.getDeclaredField(name);f.setAccessible(true);return f;
    }
    private RawCubeGeometry() {}
}
