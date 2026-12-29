package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Local-only, bounded diagnostic input. No native objects, execution contracts, or Java serialization.
 * The fixture stores actual geometry and sampled poses; never commit or distribute it. */
public final class LocalReplay {
    private static final String MAGIC = "EFPI-SEGMENT-INPUT-1";
    private static final long MAX_BYTES = 16L * 1024 * 1024;
    private static final int MAX_JOINTS = 256, MAX_VERTICES = 20000, MAX_FACES = 20000, MAX_SAMPLES = 64;
    record Input(String label, ModelSnapshot source, ModelSnapshot target, List<SegmentMotion.Sample> samples) {}
    private interface Write<T> { void put(DataOutputStream o, T x) throws IOException; }
    private interface Read<T> { T get(DataInputStream i) throws IOException; }
    private static void count(DataOutputStream o, int n, int max) throws IOException {
        if(n < 0 || n > max) throw new IOException("fixture count exceeds budget"); o.writeInt(n);
    }
    private static int count(DataInputStream i, int max) throws IOException {
        int n=i.readInt(); if(n<0||n>max) throw new IOException("invalid fixture count"); return n;
    }
    private static <T> void list(DataOutputStream o,List<T> xs,int max,Write<T> w) throws IOException {
        count(o,xs.size(),max); for(T x:xs)w.put(o,x);
    }
    private static <T> List<T> list(DataInputStream i,int max,Read<T> r) throws IOException {
        int n=count(i,max); var xs=new ArrayList<T>(n); for(int j=0;j<n;j++)xs.add(r.get(i)); return List.copyOf(xs);
    }
    private static void evidence(DataOutputStream o,Evidence e) throws IOException {
        o.writeUTF(e.origin().name());o.writeUTF(e.provider());o.writeUTF(e.detail());
    }
    private static Evidence evidence(DataInputStream i) throws IOException {
        return new Evidence(Evidence.Origin.valueOf(i.readUTF()),i.readUTF(),i.readUTF());
    }
    private static <T> void obs(DataOutputStream o,Evidence.Observation<T> a,Write<T> w) throws IOException {
        o.writeUTF(a.state().name());evidence(o,a.evidence());if(a.value().isPresent())w.put(o,a.value().orElseThrow());
    }
    private static <T> Evidence.Observation<T> obs(DataInputStream i,Read<T> r) throws IOException {
        var s=Evidence.Observation.State.valueOf(i.readUTF());var e=evidence(i);
        return new Evidence.Observation<>(s,s==Evidence.Observation.State.PRESENT?Optional.of(r.get(i)):Optional.empty(),e);
    }
    private static void vec(DataOutputStream o,Vec3 v) throws IOException {o.writeDouble(v.x());o.writeDouble(v.y());o.writeDouble(v.z());}
    private static Vec3 vec(DataInputStream i) throws IOException {return new Vec3(i.readDouble(),i.readDouble(),i.readDouble());}
    private static void affine(DataOutputStream o,AffineTransform m) throws IOException {
        vec(o,m.columnX());vec(o,m.columnY());vec(o,m.columnZ());vec(o,m.translation());
    }
    private static AffineTransform affine(DataInputStream i) throws IOException {return AffineTransform.fromColumns(vec(i),vec(i),vec(i),vec(i));}
    private static void frame(DataOutputStream o,CoordinateFrame f) throws IOException {
        o.writeUTF(f.sourceX().name());o.writeUTF(f.sourceY().name());o.writeUTF(f.sourceZ().name());o.writeDouble(f.blocksPerUnit());vec(o,f.sourceOrigin());
    }
    private static CoordinateFrame frame(DataInputStream i) throws IOException {
        return new CoordinateFrame(CoordinateFrame.Axis.valueOf(i.readUTF()),CoordinateFrame.Axis.valueOf(i.readUTF()),CoordinateFrame.Axis.valueOf(i.readUTF()),i.readDouble(),vec(i));
    }
    private static void joint(DataOutputStream o,Rig.Joint j) throws IOException {
        o.writeUTF(j.id());o.writeUTF(j.name());o.writeBoolean(j.parentId().isPresent());if(j.parentId().isPresent())o.writeUTF(j.parentId().orElseThrow());
        o.writeUTF(j.role().name());affine(o,j.localBind());obs(o,j.pivot(),LocalReplay::vec);evidence(o,j.evidence());
    }
    private static Rig.Joint joint(DataInputStream i) throws IOException {
        return new Rig.Joint(i.readUTF(),i.readUTF(),i.readBoolean()?Optional.of(i.readUTF()):Optional.empty(),Rig.Role.valueOf(i.readUTF()),affine(i),obs(i,LocalReplay::vec),evidence(i));
    }
    private static void vertex(DataOutputStream o,Mesh.Vertex v) throws IOException {
        vec(o,v.position());obs(o,v.normal(),LocalReplay::vec);
        obs(o,v.uvSets(),(a,b)->list(a,b,16,(c,d)->{c.writeDouble(d.u());c.writeDouble(d.v());}));
        obs(o,v.color(),(a,b)->{a.writeDouble(b.r());a.writeDouble(b.g());a.writeDouble(b.b());a.writeDouble(b.a());});
        o.writeUTF(v.skin().kind().name());
        list(o,v.skin().influences(),64,(a,b)->{a.writeUTF(b.jointId());a.writeDouble(b.weight());});
        evidence(o,v.skin().evidence());evidence(o,v.evidence());
    }
    private static Mesh.Vertex vertex(DataInputStream i) throws IOException {
        var p=vec(i);var n=obs(i,LocalReplay::vec);
        var u=obs(i,a->list(a,16,b->new Mesh.Uv(b.readDouble(),b.readDouble())));
        var c=obs(i,a->new Mesh.Color(a.readDouble(),a.readDouble(),a.readDouble(),a.readDouble()));
        var kind=Mesh.Skin.Kind.valueOf(i.readUTF());
        var weights=list(i,64,a->new Mesh.Influence(a.readUTF(),a.readDouble()));
        return new Mesh.Vertex(p,n,u,c,new Mesh.Skin(kind,weights,evidence(i)),evidence(i));
    }
    private static void face(DataOutputStream o,Mesh.Face f) throws IOException {
        list(o,f.indices(),64,DataOutputStream::writeInt);obs(o,f.ownerJoint(),DataOutputStream::writeUTF);
        obs(o,f.material(),DataOutputStream::writeUTF);obs(o,f.textureLayer(),DataOutputStream::writeUTF);evidence(o,f.evidence());
    }
    private static Mesh.Face face(DataInputStream i) throws IOException {
        return new Mesh.Face(list(i,64,DataInputStream::readInt),obs(i,a -> a.readUTF()),obs(i,a -> a.readUTF()),obs(i,a -> a.readUTF()),evidence(i));
    }
    private static void snapshot(DataOutputStream o,ModelSnapshot s) throws IOException {
        o.writeUTF(s.provider());o.writeUTF(s.modelId());obs(o,s.variant(),DataOutputStream::writeUTF);o.writeLong(s.generation());
        obs(o,s.sourceFrame(),LocalReplay::frame);list(o,s.rig().joints(),MAX_JOINTS,LocalReplay::joint);
        obs(o,s.mesh(),(a,m)->{list(a,m.vertices(),MAX_VERTICES,LocalReplay::vertex);list(a,m.faces(),MAX_FACES,LocalReplay::face);evidence(a,m.evidence());});
        evidence(o,s.evidence());o.writeUTF(SnapshotFingerprint.of(s).instance());
    }
    private static ModelSnapshot snapshot(DataInputStream i) throws IOException {
        String provider=i.readUTF(),id=i.readUTF();var variant=obs(i,a -> a.readUTF());long generation=i.readLong();
        var f=obs(i,LocalReplay::frame);var rig=new Rig(list(i,MAX_JOINTS,LocalReplay::joint));
        var mesh=obs(i,a->new Mesh(rig,list(a,MAX_VERTICES,LocalReplay::vertex),list(a,MAX_FACES,LocalReplay::face),evidence(a)));
        var s=new ModelSnapshot(provider,id,variant,generation,f,rig,mesh,evidence(i));
        if(!SnapshotFingerprint.of(s).instance().equals(i.readUTF()))throw new IOException("fixture fingerprint mismatch");
        return s;
    }
    static void write(Path path,Input in) throws IOException {
        // Bound output before creating the file; no partial input is published.
        var bytes=new ByteArrayOutputStream();
        try(var o=new DataOutputStream(new FilterOutputStream(bytes) {
            long size=0;
            private void reserve(int n)throws IOException {if(size+n>MAX_BYTES)throw new IOException("fixture byte budget");size+=n;}
            @Override public void write(int b)throws IOException {reserve(1);out.write(b);}
            @Override public void write(byte[] b,int p,int n)throws IOException {reserve(n);out.write(b,p,n);}
        })) {
            o.writeUTF(MAGIC);o.writeUTF(in.label());snapshot(o,in.source());snapshot(o,in.target());
            list(o,in.samples(),MAX_SAMPLES,(a,s)->{
                if(!SnapshotFingerprint.rigOf(s.pose().rig()).equals(SnapshotFingerprint.rigOf(in.source().rig())))throw new IOException("sample rig mismatch");
                a.writeDouble(s.time());a.writeDouble(s.matrixUncertainty());
                for(var j:in.source().rig().joints())affine(a,s.pose().local().get(j.id()));
            });
        }
        Files.write(path,bytes.toByteArray(),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
    }
    static Input read(Path path) throws IOException {
        if(!Files.isRegularFile(path)||Files.size(path)>MAX_BYTES)throw new IOException("fixture file budget");
        byte[] data;
        try(var raw=Files.newInputStream(path)){data=raw.readNBytes((int)MAX_BYTES+1);}
        if(data.length>MAX_BYTES)throw new IOException("fixture file budget");
        try(var i=new DataInputStream(new ByteArrayInputStream(data))){
            if(!MAGIC.equals(i.readUTF()))throw new IOException("unknown fixture schema");
            String label=i.readUTF();var source=snapshot(i);var target=snapshot(i);
            var samples=list(i,MAX_SAMPLES,a->{
                double time=a.readDouble(),uncertainty=a.readDouble();var local=new LinkedHashMap<String,AffineTransform>();
                for(var j:source.rig().joints())local.put(j.id(),affine(a));
                return new SegmentMotion.Sample(time,new Pose(source.rig(),local),uncertainty);
            });
            if(i.read()!=-1)throw new IOException("fixture trailing data");
            return new Input(label,source,target,samples);
        } catch(IllegalArgumentException e){throw new IOException("invalid fixture",e);}
    }
    static void capture(String label,ModelSnapshot source,ModelSnapshot target,List<SegmentMotion.Sample> samples) {
        String dir=System.getProperty("efpi.localReplayDir");
        if(dir==null)return;
        try {
            Path root=Path.of(dir);Files.createDirectories(root);
            // A session is bounded to 64 fixtures (<=1 GiB even for hostile inputs).
            try(var entries=Files.list(root)){if(entries.limit(64).count()>=64)throw new IOException("fixture session budget");}
            Path file=root.resolve(UUID.randomUUID()+".efpireplay");
            write(file,new Input(label,source,target,samples));
            System.out.println("[EFPI-LOCAL] captured "+file.getFileName()+" "+label);
        }catch(IOException|RuntimeException e){System.err.println("[EFPI-LOCAL] capture PENDING "+e);}
    }
    public static void main(String[] args)throws IOException {
        if(args.length!=1)throw new IllegalArgumentException("one local fixture required");
        if(System.getProperty("efpi.localReplayDir")!=null)throw new IllegalArgumentException("capture prohibited during replay");
        var in=read(Path.of(args[0]));
        System.out.println("[EFPI-LOCAL] REPLAY sampled input only; no native registration, admission or playback proof");
        SegmentDiagnostic.run(in.label(),in.source(),in.target(),in.samples(),RigMatcher.compare(in.source(),in.target()));
    }
}
