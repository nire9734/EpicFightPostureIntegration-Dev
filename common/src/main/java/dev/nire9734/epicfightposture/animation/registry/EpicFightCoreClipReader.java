package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.animation.core.*;
import yesman.epicfight.api.animation.AnimationClip;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.animation.JointTransform;
import yesman.epicfight.api.animation.Keyframe;
import yesman.epicfight.api.animation.TransformSheet;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import java.util.*;

/** Raw EF channel boundary only. The caller supplies verified frame, joint identity and
 * time metadata; runtime modifications, links, root motion and events are not inspected here. */
public final class EpicFightCoreClipReader {
    private EpicFightCoreClipReader(){}
    public record Result(Optional<PoseClip> clip,String reason){}
    private record Node(Joint joint,String parent){}
    public static Result read(ModelSnapshot snapshot,Joint root,Map<String,String> nativeToCore,
                              String identity,AnimationClip nativeClip,PoseClip.TimeContract time){
        return readInternal(snapshot,root,nativeToCore,identity,nativeClip,time,false);
    }
    /** Geometry-only audit. The returned clip is deliberately unsupported: the
     * raw key clock is not a runtime timing/event contract and missing tracks
     * cannot be assumed to follow bind. Never install it into a binding. */
    public static Result inspectRawChannels(ModelSnapshot snapshot,Joint root,Map<String,String> nativeToCore,
                                            String identity,AnimationClip nativeClip){
        if(nativeClip==null)return new Result(Optional.empty(),"missing raw clip");
        try {
            var time=new PoseClip.TimeContract(PoseClip.Clock.SECONDS,nativeClip.getClipTime(),
                    "EF_RAW_KEY_SECONDS_ONLY","UNKNOWN","UNKNOWN",false,List.of(),false);
            return readInternal(snapshot,root,nativeToCore,identity,nativeClip,time,true);
        }catch(RuntimeException|LinkageError e){return new Result(Optional.empty(),"unsupported raw EF clip: "+e.getMessage());}
    }
    private static Result readInternal(ModelSnapshot snapshot,Joint root,Map<String,String> nativeToCore,
                                       String identity,AnimationClip nativeClip,PoseClip.TimeContract time,boolean auditOnly){
        try {
            if(nativeClip.getClass()!=AnimationClip.class||(!auditOnly&&!time.established())||
                    time.clock()!=PoseClip.Clock.SECONDS||time.duration()!=(double)nativeClip.getClipTime())
                throw new IllegalArgumentException("unestablished raw clip/time");
            CoordinateFrame frame=snapshot.sourceFrame().value().orElseThrow();
            Rig rig=snapshot.rig();
            if(nativeToCore.size()!=rig.joints().size()||!new HashSet<>(nativeToCore.values()).equals(rig.byId().keySet()))
                throw new IllegalArgumentException("incomplete native joint mapping");
            Map<String,Joint> joints=new HashMap<>();
            Set<Joint> seen=Collections.newSetFromMap(new IdentityHashMap<>());
            Set<Integer> ids=new HashSet<>();
            Deque<Node> queue=new ArrayDeque<>();queue.add(new Node(root,null));
            while(!queue.isEmpty()){
                Node n=queue.remove();Joint j=n.joint();
                if(j.getClass()!=Joint.class||!seen.add(j)||!ids.add(j.getId())||joints.put(j.getName(),j)!=null)
                    throw new IllegalArgumentException("ambiguous native hierarchy");
                String id=nativeToCore.get(j.getName());var core=rig.byId().get(id);
                if(core==null||!core.parentId().equals(Optional.ofNullable(n.parent())))
                    throw new IllegalArgumentException("native/core hierarchy mismatch");
                check(core.localBind(),canonical(frame,matrix(j.getLocalTransform()),n.parent()==null),"bind "+id);
                for(Joint child:j.getSubJoints())queue.add(new Node(child,id));
            }
            if(!joints.keySet().equals(nativeToCore.keySet()))throw new IllegalArgumentException("native mapping mismatch");
            var tracks=new TreeMap<String,PoseClip.Track>();long count=0;
            for(var entry:nativeClip.getJointTransforms().entrySet()){
                Joint j=joints.get(entry.getKey());TransformSheet sheet=entry.getValue();
                if(j==null||sheet==null||sheet.getClass()!=TransformSheet.class)throw new IllegalArgumentException("unknown native track");
                Keyframe[] raw=sheet.getKeyframes();
                // Single-key and off-end behavior are not assumed equivalent to EF interpolation.
                if(raw==null||raw.length<2||raw[0].time()!=0||raw[raw.length-1].time()!=nativeClip.getClipTime())
                    throw new IllegalArgumentException("native track does not span entire raw clip");
                count+=raw.length;if(count>1_000_000)throw new IllegalArgumentException("native key budget");
                String id=nativeToCore.get(entry.getKey());var core=rig.byId().get(id);
                List<PoseClip.Key> keys=new ArrayList<>();
                for(Keyframe k:raw){
                    if(k.getClass()!=Keyframe.class||!EpicFightClipAdapter.plain(k.transform()))
                        throw new IllegalArgumentException("unknown native key/auxiliary transform");
                    JointTransform t=k.transform();Trs value=delta(frame,t);
                    check(value.matrix(),frame.toCanonicalLocal(matrix(t.toMatrix())),"delta "+id);
                    check(core.localBind().multiply(value.matrix()),canonical(frame,
                            matrix(t.getAnimationBoundMatrix(j,new OpenMatrix4f())),core.parentId().isEmpty()),"bound "+id);
                    keys.add(new PoseClip.Key(k.time(),value,PoseClip.Interpolation.NLERP));
                }
                tracks.put(id,new PoseClip.Track(keys));
            }
            if(tracks.isEmpty())throw new IllegalArgumentException("empty native clip");
            PoseClip clip=new PoseClip(rig,identity,PoseClip.Convention.BIND_POST_DELTA,auditOnly?PoseClip.Missing.UNKNOWN:PoseClip.Missing.BIND,time,tracks);
            return new Result(Optional.of(clip),auditOnly?"raw geometry only; runtime contract UNKNOWN":"raw plain EF channels; caller time contract only");
        }catch(RuntimeException|LinkageError e){return new Result(Optional.empty(),"unsupported raw EF clip: "+e.getMessage());}
    }
    private static Trs delta(CoordinateFrame f,JointTransform t){
        var p=t.translation();var q=t.rotation();var s=t.scale();
        double norm=(double)q.x()*q.x()+(double)q.y()*q.y()+(double)q.z()*q.z()+(double)q.w()*q.w();
        if(!Double.isFinite(norm)||Math.abs(norm-1)>1e-5||!(s.x>0&&s.y>0&&s.z>0))
            throw new IllegalArgumentException("unsupported native quaternion or scale");
        // Both examined EF OpenMatrix4f.fromQuaternion implementations store
        // m01 = 2(xy-zw), m10 = 2(xy+zw), with m30 the translation.
        // The canonical active column-vector rotation is therefore conjugated.
        // A reflected frame additionally transforms the quaternion axial vector.
        Vec3 axis=f.basis().transformDirection(new Vec3(q.x(),q.y(),q.z())).scale((f.reversesHandedness()?1:-1)/f.blocksPerUnit());
        Vec3 scale=abs(f.sourceX().vector()).scale(s.x).add(abs(f.sourceY().vector()).scale(s.y)).add(abs(f.sourceZ().vector()).scale(s.z));
        return new Trs(f.basis().transformDirection(new Vec3(p.x,p.y,p.z)),new Quaternion(axis.x(),axis.y(),axis.z(),q.w()),scale);
    }
    private static Vec3 abs(Vec3 v){return new Vec3(Math.abs(v.x()),Math.abs(v.y()),Math.abs(v.z()));}
    private static AffineTransform canonical(CoordinateFrame f,AffineTransform m,boolean root){return root?f.toCanonicalModel(m):f.toCanonicalLocal(m);}
    private static AffineTransform matrix(OpenMatrix4f m){
        if(m.m03!=0||m.m13!=0||m.m23!=0||m.m33!=1)throw new IllegalArgumentException("non-affine native matrix");
        return new AffineTransform(m.m00,m.m10,m.m20,m.m30,m.m01,m.m11,m.m21,m.m31,m.m02,m.m12,m.m22,m.m32);
    }
    private static void check(AffineTransform a,AffineTransform b,String where){
        check(a.columnX(),b.columnX(),where);check(a.columnY(),b.columnY(),where);check(a.columnZ(),b.columnZ(),where);check(a.translation(),b.translation(),where);
    }
    private static void check(Vec3 a,Vec3 b,String where){
        if(a.subtract(b).length()>2e-5*Math.max(1,a.length()))throw new IllegalArgumentException("native transform contract mismatch: "+where);
    }
}
