package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.animation.core.*;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import java.util.*;

/** EF boundary: canonical block coordinates, distinct EF-only management root,
 * stable joint identity mapping, independent mutable armatures. No registry writes. */
public final class GenericArmatureAdapter {
    private GenericArmatureAdapter() {}
    private static final int LIMIT=512;
    private static final double EPS=2e-5;
    public enum Owner { UNOWNED, LEGACY_EFPI, PROTECTED, UNKNOWN }
    public record Binding(int index,String name) {}
    public record Built(Armature armature,Rig rig,Map<String,Binding> bindings,double maxBindError,double maxInverseError) {
        public Built { bindings=Map.copyOf(bindings); }
    }
    public static Built create(String name,ModelSnapshot snapshot) {
        return create(name,snapshot,null);
    }
    public static Built create(String name,ModelSnapshot snapshot,RigAugmenter.Result augmentation) {
        if(snapshot.sourceFrame().value().isEmpty())throw new IllegalArgumentException("unknown source frame");
        Rig rig=snapshot.rig();
        if(augmentation!=null) {
            if(augmentation.original()!=snapshot||augmentation.status()!=RigAugmenter.Status.SUCCESS||
                    MeshSkinner.build(snapshot,augmentation).status()!=MeshSkinner.Status.SUCCESS)
                throw new IllegalArgumentException("unverified augmentation");
            rig=augmentation.rig().orElseThrow();
        } else if(rig.joints().stream().anyMatch(j->j.evidence().origin()==Evidence.Origin.VIRTUAL))
            throw new IllegalArgumentException("virtual joint requires augmentation witness");
        if(rig.joints().size()>=LIMIT)throw new IllegalArgumentException("EF joint budget");
        Map<String,Joint> byCore=new LinkedHashMap<>(),byName=new LinkedHashMap<>();
        Map<String,Binding> bindings=new LinkedHashMap<>();
        // EF expects a single root. It has no physical-motion authority here.
        Joint root=new Joint("Root",0,new OpenMatrix4f());
        byName.put(root.getName(),root);
        int index=1;
        for(String id:rig.parentFirst()) {
            Rig.Joint j=rig.byId().get(id);
            if(j.evidence().origin()==Evidence.Origin.UNKNOWN)
                throw new IllegalArgumentException("unknown bind: "+id);
            String jointName="efpi_joint_"+index;
            Joint ef=new Joint(jointName,index,write(j.localBind()));
            byCore.put(id,ef);byName.put(jointName,ef);bindings.put(id,new Binding(index++,jointName));
            Joint parent=j.parentId().map(byCore::get).orElse(root);
            parent.addSubJoints(ef);
        }
        Armature armature=new Armature(name,index,root,byName);
        armature.bakeOriginMatrices();
        return verify(armature,rig,bindings);
    }
    /** Validate the actual EF FK/inverse bind results and the complete hierarchy. */
    private static Built verify(Armature a,Rig rig,Map<String,Binding> bindings) {
        if(a.getJointNumber()!=bindings.size()+1||a.rootJoint.getId()!=0||
                !a.rootJoint.getName().equals("Root"))throw new IllegalArgumentException("EF root/index contract");
        var plain=a.getPoseAsTransformMatrix(new yesman.epicfight.api.animation.Pose(),false);
        var skinned=a.getPoseAsTransformMatrix(new yesman.epicfight.api.animation.Pose(),true);
        double bind=check(AffineTransform.IDENTITY,read(plain[0]));
        double inv=check(AffineTransform.IDENTITY,read(skinned[0]));
        for(var entry:bindings.entrySet()) {
            String id=entry.getKey();Binding b=entry.getValue();
            Joint j=a.searchJointById(b.index());
            if(j==null||j!=a.searchJointByName(b.name())||!j.getName().equals(b.name()))
                throw new IllegalArgumentException("EF joint lookup mismatch");
            var parent=rig.byId().get(id).parentId().map(p->a.searchJointById(bindings.get(p).index())).orElse(a.rootJoint);
            if(!parent.getSubJoints().contains(j))throw new IllegalArgumentException("EF hierarchy mismatch");
            bind=Math.max(bind,check(rig.modelBind().get(id),read(plain[b.index()])));
            inv=Math.max(inv,check(rig.inverseModelBind().get(id),read(j.getToOrigin())));
            inv=Math.max(inv,check(AffineTransform.IDENTITY,read(skinned[b.index()])));
        }
        return new Built(a,rig,bindings,bind,inv);
    }
    /** Absolute local canonical Pose -> EF bind-post-delta. Verify actual EF FK
     * before returning; this is not an animation/task execution contract. */
    public static yesman.epicfight.api.animation.Pose nativePose(Built built,Pose pose) {
        if(pose.rig()!=built.rig())throw new IllegalArgumentException("pose rig mismatch");
        var result=new yesman.epicfight.api.animation.Pose();
        for(var entry:built.bindings().entrySet()){
            String id=entry.getKey();
            Trs d=Trs.fromMatrix(pose.rig().byId().get(id).localBind().inverse().multiply(pose.local().get(id)));
            Vec3 t=d.translation(),s=d.scale();Quaternion q=d.rotation();
            if(s.x()<=0||s.y()<=0||s.z()<=0)throw new IllegalArgumentException("unsupported native delta scale");
            // Inverse of F6 native quaternion convention.
            var transform=yesman.epicfight.api.animation.JointTransform.fromPrimitives(
                    (float)t.x(),(float)t.y(),(float)t.z(),-(float)q.x(),-(float)q.y(),-(float)q.z(),(float)q.w(),
                    (float)s.x(),(float)s.y(),(float)s.z());
            check(d.matrix(),read(transform.toMatrix()));
            result.putJointData(entry.getValue().name(),transform);
        }
        var matrices=built.armature().getPoseAsTransformMatrix(result,false);
        for(var entry:built.bindings().entrySet())
            check(pose.model().get(entry.getKey()),read(matrices[entry.getValue().index()]));
        return result;
    }
    /** Read an existing EF armature without modifying its joints or inventing mesh. */
    public static ModelSnapshot captureNative(Armature armature,String id,long generation) {
        Objects.requireNonNull(armature);
        int n=armature.getJointNumber();
        if(n<1||n>LIMIT)throw new IllegalArgumentException("EF joint count");
        Evidence e=new Evidence(Evidence.Origin.AUTHORED,"epicfight","registered EF local bind; blocks");
        Evidence unknown=new Evidence(Evidence.Origin.UNKNOWN,"epicfight","native mesh not obtained from Armature");
        record Node(Joint joint,String parent) {}
        Deque<Node> q=new ArrayDeque<>();q.add(new Node(armature.rootJoint,null));
        List<Rig.Joint> joints=new ArrayList<>();Set<Integer> ids=new HashSet<>();Set<String> names=new HashSet<>();
        while(!q.isEmpty()){
            Node node=q.remove();Joint j=node.joint();
            if(j==null||j.getId()<0||j.getId()>=n||!ids.add(j.getId())||!names.add(j.getName())||
                    armature.searchJointById(j.getId())!=j||armature.searchJointByName(j.getName())!=j)
                throw new IllegalArgumentException("invalid native EF hierarchy");
            String key="ef:"+j.getId();AffineTransform local=readNative(j.getLocalTransform(),key+" local");
            joints.add(new Rig.Joint(key,j.getName(),Optional.ofNullable(node.parent()),
                    node.parent()==null?Rig.Role.COMPONENT_ROOT:Rig.Role.JOINT,local,
                    Evidence.Observation.present(local.translation(),e),e));
            for(Joint child:j.getSubJoints())q.add(new Node(child,key));
        }
        if(joints.size()!=n)throw new IllegalArgumentException("incomplete native EF hierarchy");
        Rig rig=new Rig(joints);
        for(int i=0;i<n;i++)check(rig.inverseModelBind().get("ef:"+i),readNativeInverse(armature.searchJointById(i).getToOrigin(),"ef:"+i+" inverse"));
        return new ModelSnapshot("epicfight",id,Evidence.Observation.unknown(unknown),generation,
                Evidence.Observation.present(CoordinateFrame.CANONICAL,e),rig,Evidence.Observation.unknown(unknown),e);
    }
    private static AffineTransform readNative(OpenMatrix4f m,String phase) {
        try{return read(m);}catch(IllegalArgumentException ex){throw new IllegalArgumentException(phase+": "+ex.getMessage(),ex);}
    }
    /**
     * Native inverse-bind matrices are float inversion results, not authored local binds.
     * Forge runtime observed m33=0.99999994 while the perspective terms were exactly zero.
     * Accept at most one ULP about 1 only here, retain the original 3x4 coefficients,
     * and require the caller's independent model-bind inverse residual check.
     * Never alter the shared EF matrix or relax the authored/animated matrix reader.
     */
    private static AffineTransform readNativeInverse(OpenMatrix4f m,String phase) {
        if(m!=null&&m.m03==0&&m.m13==0&&m.m23==0&&Float.isFinite(m.m33)
                &&Math.abs(m.m33-1.0f)<=Math.ulp(1.0f)) {
            try{return affineCoefficients(m);}
            catch(IllegalArgumentException ex){throw new IllegalArgumentException(phase+": "+ex.getMessage(),ex);}
        }
        return readNative(m,phase);
    }
    public static AffineTransform read(OpenMatrix4f m) {
        if(m==null)throw new IllegalArgumentException("null EF matrix");
        if(m.m03!=0||m.m13!=0||m.m23!=0||m.m33!=1)throw new IllegalArgumentException("non-affine EF matrix row=["+m.m03+","+m.m13+","+m.m23+","+m.m33+"]");
        return affineCoefficients(m);
    }
    private static AffineTransform affineCoefficients(OpenMatrix4f m) {
        return new AffineTransform(m.m00,m.m10,m.m20,m.m30,m.m01,m.m11,m.m21,m.m31,m.m02,m.m12,m.m22,m.m32);
    }
    private static OpenMatrix4f write(AffineTransform a) {
        OpenMatrix4f m=new OpenMatrix4f();
        m.m00=(float)a.m00();m.m10=(float)a.m01();m.m20=(float)a.m02();m.m30=(float)a.tx();
        m.m01=(float)a.m10();m.m11=(float)a.m11();m.m21=(float)a.m12();m.m31=(float)a.ty();
        m.m02=(float)a.m20();m.m12=(float)a.m21();m.m22=(float)a.m22();m.m32=(float)a.tz();
        check(a,read(m));read(m).inverse();return m;
    }
    private static double check(AffineTransform expected,AffineTransform actual) {
        double max=0;
        List<Vec3> a=List.of(expected.columnX(),expected.columnY(),expected.columnZ(),expected.translation());
        List<Vec3> b=List.of(actual.columnX(),actual.columnY(),actual.columnZ(),actual.translation());
        for(int i=0;i<a.size();i++){
            double d=a.get(i).subtract(b.get(i)).length();
            if(d>EPS*Math.max(1,a.get(i).length()))throw new IllegalArgumentException("EF float matrix residual: "+d);
            max=Math.max(max,d);
        }
        return max;
    }
}
