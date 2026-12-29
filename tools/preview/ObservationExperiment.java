package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import dev.nire9734.epicfightposture.animation.core.BodyRegionMatcher.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Offline paired interventions; missing samples are not stationary evidence. */
final class ObservationExperiment {
    private record Sample(boolean enabled, boolean draw, double x, double y, double z) {
        // Absolute dot of unit quaternions for ZYX Euler rotations, invariant to sign and wrapping.
        double[] quaternion() {
            double a = Math.cos(x/2), b = Math.sin(x/2), c = Math.cos(y/2), d = Math.sin(y/2);
            double e = Math.cos(z/2), f = Math.sin(z/2);
            return new double[]{b*c*e-a*d*f, a*d*e+b*c*f, a*c*f-b*d*e, a*c*e+b*d*f};
        }
        boolean moves(Sample other) {
            double dot = 0;
            var q = quaternion();
            var r = other.quaternion();
            for (int i=0;i<4;i++) dot += q[i]*r[i];
            return Math.abs(dot) < Math.cos(.02/2);
        }
    }

    private static boolean flag(String value) throws IOException {
        if (!value.equals("true") && !value.equals("false")) throw new IOException("invalid flag");
        return Boolean.parseBoolean(value);
    }

    private static final int FRAMES = 32;
    private final Map<String,Set<String>> active = new TreeMap<>();
    private final List<ObservationExperiment> slices=new ArrayList<>();
    private WindowConsensus consensus;
    private final Map<String,Vec3[]> idle = new TreeMap<>();
    private final Set<String> conditional = new HashSet<>();

    ObservationExperiment(Path path, Rig rig, Set<String> expected) throws IOException {
        this(path,rig,expected,0,FRAMES);
        if (Boolean.getBoolean("efpi.consensus")) {
            consensus=new WindowConsensus();
            // Exclude the full series from voting. The full series is the comparison baseline.
            for (int span:new int[]{16,24}) for (int start=0;start+span<=FRAMES;start+=8) {
                var slice=new ObservationExperiment(path,rig,expected,start,start+span);
                // Faces are supplied once the target snapshot is available.
                slices.add(slice);
            }
        }
    }

    private ObservationExperiment(Path path,Rig rig,Set<String> expected,int start,int end) throws IOException {
        if (start<0 || end>FRAMES || end-start<4) throw new IllegalArgumentException("window");
        if (Files.size(path) > 16L*1024*1024) throw new IOException("observation limit");
        var data = new TreeMap<String,Map<String,Sample[]>>();
        try (var file = Files.newBufferedReader(path)) {
            String line;
            while ((line = file.readLine()) != null) {
                String[] p = line.split("\t",-1);
                if (p.length != 14 || !rig.byId().containsKey(p[2]) ||
                    !Set.of("neutral","look","walk","attack","variant").contains(p[0]))
                    throw new IOException("unexpected observation "+line);
                int t = Integer.parseInt(p[1]);
                var frames = data.computeIfAbsent(p[0],k->new TreeMap<>()).computeIfAbsent(p[2],k->new Sample[FRAMES]);
                if (t<0 || t>=FRAMES || frames[t]!=null) throw new IOException("frame index");
                for (int i=5;i<p.length;i++) if (!Double.isFinite(Double.parseDouble(p[i]))) throw new IOException("nonfinite");
                frames[t] = new Sample(flag(p[3]),flag(p[4]),Double.parseDouble(p[5]),Double.parseDouble(p[6]),Double.parseDouble(p[7]));
            }
        }
        if (!data.keySet().equals(expected)) throw new IOException("unexpected or missing states");
        for (var series : data.values()) {
            if (!series.keySet().equals(rig.byId().keySet())) throw new IOException("joint mismatch");
            for (var frames : series.values()) for (var frame : frames) if (frame==null) throw new IOException("partial series");
        }
        for (var entry : data.get("neutral").entrySet()) {
            var samples = entry.getValue();
            var steps = new Vec3[end-start-1];
            Quaternion last = null;
            for (int t=start;t<end;t++) {
                var q = samples[t].quaternion();
                var cur = new Quaternion(q[0],q[1],q[2],q[3]);
                if (t>start && samples[t-1].enabled && samples[t].enabled)
                    steps[t-start-1] = BranchExperiment.step(last,cur);
                last = cur;
            }
            idle.put(entry.getKey(),steps);
        }
        for (var state : data.keySet()) {
            var moved = new TreeSet<String>();
            for (String id : rig.parentFirst()) {
                int count = 0;
                for (int t=start;t<end;t++) {
                    var a = data.get("neutral").get(id)[state.equals("neutral") ? start : t];
                    var b = data.get(state).get(id)[t];
                    if (a.enabled!=b.enabled || a.draw!=b.draw) conditional.add(id);
                    if (a.enabled && b.enabled && a.moves(b)) count++;
                }
                if (count>=3) moved.add(id);
            }
            active.put(state,moved);
        }
        System.out.print(path.getFileName()+" conditional="+conditional.size());
        active.forEach((state,ids)->System.out.print(" "+state+"="+ids.size()));
        System.out.println();
    }

    static void windows(Path path,Set<String> expected,ModelSnapshot source,ModelSnapshot target,
                        Map<String,String> aliases,List<MatchPair> baseline) throws IOException {
        if (!Boolean.getBoolean("efpi.windows")) return;
        for (int span:new int[]{16,24,32}) for (int start=0;start+span<=FRAMES;start+=8) {
            System.out.printf("WINDOW %s %d %d%n",target.modelId(),start,start+span);
            var slice=new ObservationExperiment(path,target.rig(),expected,start,start+span);
            slice.compare(source,target,aliases,baseline);
            System.out.println("END_WINDOW");
        }
    }

    enum Signal { BASE, IDLE, WALK, ATTACK, MOTION, VISIBILITY, BOTH, LOOK, ALL }
    Map<String,List<MatchPair>> compare(ModelSnapshot source,ModelSnapshot target,Map<String,String> aliases,
                                        List<MatchPair> baseline) {
        var result = new LinkedHashMap<String,List<MatchPair>>();
        var regions = BodyRegionMatcher.extractSourceRegions(source);
        var parts = BodyRegionMatcher.analyzeAggregated(target).parts();
        var branches = Boolean.getBoolean("efpi.branchExperiment")
            ? new BranchExperiment(target,idle,active,conditional) : null;
        if (consensus!=null) {
            for (var s:slices) new BranchExperiment(target,s.idle,s.active,s.conditional).vote(consensus);
            slices.clear();
        }
        var look = active.get("look");
        var reference = new HashMap<String,String>();
        for (var p : baseline) reference.put(p.sourceRoot(),p.targetJoint());
        for (var mode : List.of(StructureExperiment.Mode.SHAPE,StructureExperiment.Mode.NAME)) {
            for (var signal : Signal.values()) {
                boolean motion = signal==Signal.MOTION || signal==Signal.BOTH || signal==Signal.ALL;
                boolean visibility = signal==Signal.VISIBILITY || signal==Signal.BOTH || signal==Signal.ALL;
                boolean gaze = signal==Signal.LOOK || signal==Signal.ALL;
                java.util.function.ToDoubleBiFunction<String,String> adjust = (src,id)->{
                    double cost = 0;
                    if (signal==Signal.IDLE && active.get("neutral").contains(id)) cost -= .10;
                    if ((motion || signal==Signal.WALK) && active.get("walk").contains(id)) cost -= .10;
                    if ((motion || signal==Signal.ATTACK) && active.getOrDefault("attack",Set.of()).contains(id)) cost -= .10;
                    if (visibility && conditional.contains(id)) cost += .4;
                    // Optional reference-side role hint only. Never infer a target role from its label here.
                    if (gaze && look.size()==1 && look.contains(id) &&
                        source.rig().byId().get(src).name().equalsIgnoreCase("head")) cost -= .65;
                    return cost;
                };
                var pairs = StructureExperiment.solve(source.rig(),target.rig(),regions,parts,aliases,mode,adjust);
                String method = mode+"_"+signal;
                long hit = pairs.stream().filter(p->p.targetJoint().equals(reference.get(p.sourceRoot()))).count();
                long toggled = pairs.stream().filter(p->conditional.contains(p.targetJoint())).count();
                long missed = reference.keySet().stream().filter(id->pairs.stream().noneMatch(p->p.sourceRoot().equals(id))).count();
                System.out.printf("COMPARE %s %s agreed=%d/%d omitted=%d conditional=%d total=%d%n",
                    target.modelId(),method,hit,reference.size(),missed,toggled,pairs.size());
                StructureExperiment.log(target.modelId(),method,pairs,source.rig(),target.rig(),aliases,0);
                result.put(method,pairs);
                if (branches!=null && signal==Signal.ALL)
                    branches.compare(source,target,regions,parts,aliases,mode,adjust,reference,result,consensus);
                if (signal==Signal.ALL && mode==StructureExperiment.Mode.SHAPE) {
                    // Keep each evidence vector intact but destroy its relation to target joint identity.
                    var ids = new ArrayList<>(target.rig().parentFirst());
                    var random = new Random(42);
                    long sum = 0, reached = 0;
                    for (int trial=0;trial<100;trial++) {
                        Collections.shuffle(ids,random);
                        var remap = new HashMap<String,String>();
                        int index = 0;
                        for (String id : target.rig().parentFirst()) remap.put(id,ids.get(index++));
                        var control = StructureExperiment.solve(source.rig(),target.rig(),regions,parts,aliases,mode,
                            (src,id)->adjust.applyAsDouble(src,remap.get(id)));
                        long score = control.stream().filter(p->p.targetJoint().equals(reference.get(p.sourceRoot()))).count();
                        sum += score;
                        if (score>=hit) reached++;
                    }
                    System.out.println("SHUFFLE "+target.modelId()+" mean="+sum/100.0+" atLeastObserved="+reached+"/100");
                }
            }
        }
        return result;
    }

    public static void main(String[] args) throws IOException {
        Path dense = Path.of(args[0]);
        for (String key : List.of("spider","vex")) {
            var source = LocalReplay.read(dense.resolve("sources/ref_"+key+".efpireplay")).source();
            var target = LocalReplay.read(dense.resolve("mobs/minecraft_"+key+"_posed.efpireplay")).target();
            var states = new TreeSet<>(Set.of("neutral","look","walk"));
            if (key.equals("vex")) states.add("attack");
            var observation = new ObservationExperiment(Path.of(args[1],"observe-"+key+".tsv"),target.rig(),states);
            var baseline=BodyRegionMatcher.match(source,target).matches();
            observation.compare(source,target,Map.of(),baseline);
            windows(Path.of(args[1],"observe-"+key+".tsv"),states,source,target,Map.of(),baseline);
        }
    }
}
