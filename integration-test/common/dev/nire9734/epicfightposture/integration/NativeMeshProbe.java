package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import yesman.epicfight.api.animation.AnimationClip;
import yesman.epicfight.api.client.model.Meshes;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.gameasset.Armatures;
import org.joml.Vector4f;
import java.util.*;

/** Read-only verified built-in accessor pairs. Not a general runtime mesh registry or admission path. */
final class NativeMeshProbe {
    private static final Evidence E=new Evidence(Evidence.Origin.AUTHORED,"epicfight","registered native mesh and armature; read-only bind witness");
    private static final Evidence U=new Evidence(Evidence.Origin.UNKNOWN,"epicfight","material/owner/visibility not established");
    static Optional<ModelSnapshot> run(ModelSnapshot source,ModelSnapshot target,Armature arm,AnimationClip raw){
        try{
            // Only these two built-in accessor pairs have independently verified
            // renderer/asset declarations; do not infer arbitrary meshes by names.
            SkinnedMesh nativeMesh;
            String key;
            if(arm==Armatures.SPIDER.get()){nativeMesh=Meshes.SPIDER.get();key="spider";}
            else if(arm==Armatures.BIPED.get()){nativeMesh=Meshes.BIPED.get();key="biped";}
            else return Optional.empty();
            var frame=source.sourceFrame().value().orElseThrow();
            var positions=nativeMesh.positions();var normals=nativeMesh.normals();var uvs=nativeMesh.uvs();
            var counts=nativeMesh.affectingJointCounts();var joints=nativeMesh.affectingJointIndices();
            var weights=nativeMesh.weights();var wi=nativeMesh.affectingWeightIndices();
            if(positions.length!=3*counts.length||counts.length!=joints.length||counts.length!=wi.length||counts.length>100000)
                throw new IllegalArgumentException("native mesh buffer mismatch/budget");
            var byIndex=new TreeMap<Integer,String>();
            for(var j:source.rig().joints()){
                int id=arm.searchJointByName(j.name()).getId();
                if(byIndex.put(id,j.id())!=null)throw new IllegalArgumentException("duplicate native index");
            }
            var bind=arm.getPoseAsTransformMatrix(new yesman.epicfight.api.animation.Pose(),true);
            var skins=new ArrayList<Mesh.Skin>();
            double bindError=0;
            for(int i=0;i<counts.length;i++){
                if(counts[i]<1||counts[i]>joints[i].length||counts[i]>wi[i].length)throw new IllegalArgumentException("native influence bounds");
                var influences=new ArrayList<Mesh.Influence>();
                for(int j=0;j<counts[i];j++)influences.add(new Mesh.Influence(Objects.requireNonNull(byIndex.get(joints[i][j])),weights[wi[i][j]]));
                boolean rigid=influences.size()==1&&influences.get(0).weight()==1;
                skins.add(new Mesh.Skin(rigid?Mesh.Skin.Kind.RIGID:Mesh.Skin.Kind.WEIGHTED,influences,E));
                var posed=new Vector4f();nativeMesh.getVertexPosition(i,posed,bind);
                var pos=frame.toCanonicalPoint(new Vec3(positions[3*i],positions[3*i+1],positions[3*i+2]));
                var actual=frame.toCanonicalPoint(new Vec3(posed.x,posed.y,posed.z));
                bindError=Math.max(bindError,pos.subtract(actual).length());
            }
            if(bindError>2e-5)throw new IllegalArgumentException("native skin bind error="+bindError);
            var vertices=new ArrayList<Mesh.Vertex>();var faces=new ArrayList<Mesh.Face>();
            int rigidFaces=0,hidden=0;
            var parts=new ArrayList<>(nativeMesh.getPartEntry());parts.sort(Comparator.comparing(Map.Entry::getKey));
            for(var part:parts){
                if(part.getValue().isHidden())hidden++;
                var corners=part.getValue().getVertices();
                if(corners.size()%3!=0||vertices.size()+corners.size()>300000)throw new IllegalArgumentException("native triangle stream/budget");
                for(int i=0;i<corners.size();i+=3){
                    var ids=new ArrayList<Integer>();String owner=null;boolean owned=true;
                    for(int k=0;k<3;k++){
                        var v=corners.get(i+k);var skin=skins.get(v.position);
                        var pos=frame.toCanonicalPoint(new Vec3(positions[3*v.position],positions[3*v.position+1],positions[3*v.position+2]));
                        var normal=frame.basis().transformNormal(new Vec3(normals[3*v.normal],normals[3*v.normal+1],normals[3*v.normal+2]));
                        if(skin.kind()!=Mesh.Skin.Kind.RIGID)owned=false;
                        else if(owner==null)owner=skin.influences().get(0).jointId();
                        else if(!owner.equals(skin.influences().get(0).jointId()))owned=false;
                        ids.add(vertices.size());
                        vertices.add(new Mesh.Vertex(pos,Evidence.Observation.present(normal,E),Evidence.Observation.present(List.of(new Mesh.Uv(uvs[2*v.uv],uvs[2*v.uv+1])),E),Evidence.Observation.unknown(U),skin,E));
                    }
                    if(frame.reversesHandedness())Collections.reverse(ids);
                    if(owned&&owner!=null)rigidFaces++;
                    faces.add(new Mesh.Face(ids,owned&&owner!=null?Evidence.Observation.present(owner,E):Evidence.Observation.unknown(U),Evidence.Observation.unknown(U),Evidence.Observation.unknown(U),E));
                }
            }
            if(faces.isEmpty())throw new IllegalArgumentException("empty native mesh");
            var mesh=new Mesh(source.rig(),vertices,faces,E);
            var observed=new ModelSnapshot(source.provider(),source.modelId(),source.variant(),source.generation(),source.sourceFrame(),source.rig(),Evidence.Observation.present(mesh,E),source.evidence());
            var match=RigMatcher.compare(observed,target);
            double sd=diagonal(mesh),td=diagonal(target.mesh().value().orElseThrow());
            // A known registered mesh is independent structural evidence, not a
            // proof that all modeled segments or motion roles correspond.
            System.out.println("[EFPI-INTEGRATION] SOURCE_MESH "+key+" target="+target.modelId()+" positions="+counts.length+" corners="+vertices.size()+" faces="+faces.size()+" rigidFaces="+rigidFaces+" hiddenParts="+hidden+" bindError="+bindError+" sourceDiagonal="+sd+" targetDiagonal="+td+" meshRatio="+td/sd+" confirmed="+match.mapping().size()+" states="+match.sourceNodes().stream().map(RigMatch.Node::state).toList()+" admission=UNKNOWN");
            compression(source.rig(),raw,match);
            return Optional.of(observed);
        }catch(RuntimeException|LinkageError e){System.out.println("[EFPI-INTEGRATION] SOURCE_MESH PENDING "+target.modelId()+" "+e);return Optional.empty();}
    }
    private static double diagonal(Mesh mesh){
        double x=Double.POSITIVE_INFINITY,y=x,z=x,X=-x,Y=-y,Z=-z;
        for(var v:mesh.vertices()){var p=v.position();x=Math.min(x,p.x());y=Math.min(y,p.y());z=Math.min(z,p.z());X=Math.max(X,p.x());Y=Math.max(Y,p.y());Z=Math.max(Z,p.z());}
        double d=new Vec3(X-x,Y-y,Z-z).length();if(d<=0)throw new IllegalArgumentException("degenerate mesh extent");return d;
    }
    /** Independent source channels on a confirmed compressed chain cannot be
     * discarded. A static sampled channel alone never proves provider passivity. */
    private static void compression(Rig rig,AnimationClip raw,RigMatch match){
        int chains=0,active=0,missing=0,keys=0;
        double max=0;
        for(var pair:match.mapping())if(!pair.sourceSkipped().isEmpty()){
            chains++;
            for(String id:pair.sourceSkipped()){
                var tr=raw.getJointTransforms().get(rig.byId().get(id).name());
                if(tr==null){missing++;continue;}
                double residual=0;
                for(var k:tr.getKeyframes()){
                    if(++keys>200000)throw new IllegalArgumentException("compression key budget");
                    var m=k.transform().toMatrix();
                    residual=Math.max(residual,Math.max(Math.max(Math.abs(m.m00-1),Math.abs(m.m11-1)),Math.max(Math.abs(m.m22-1),Math.max(Math.abs(m.m30),Math.max(Math.abs(m.m31),Math.abs(m.m32))))));
                    for(float v:new float[]{m.m01,m.m02,m.m10,m.m12,m.m20,m.m21})residual=Math.max(residual,Math.abs(v));
                }
                if(residual>1e-8)active++;
                max=Math.max(max,residual);
            }
        }
        System.out.println("[EFPI-INTEGRATION] COMPRESSION chains="+chains+" activeSkipped="+active+" missing="+missing+" keys="+keys+" maxLocalResidual="+max+" result=PENDING provider/segment deformation not proved");
    }
}
