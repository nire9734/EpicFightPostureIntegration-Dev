package dev.nire9734.epicfightposture.animation.core;

import java.util.*;
import static dev.nire9734.epicfightposture.animation.core.ActionAssetIndex.Key;

/** Detached, opt-in trace of the actual offline search. No logging, playback or admission authority. */
public final class FoundationDiagnostics {
    private FoundationDiagnostics(){}
    public static final String SCHEMA="efpi.foundation.v1";
    public enum Section { MODEL, ASSET, MATCH, AUGMENT, CLIP, MESH, ADMISSION, BUDGET, GENERATION }
    public enum State { OBSERVED, UNKNOWN, PASS, PENDING, REJECTED, BUDGET, PROTECTED }
    /** Bounded scalar data only: never exposes a partially constructed Rig, Mesh or Clip. */
    public record Entry(Section section,String stage,State state,int attempt,List<Key> candidates,Map<String,String> fields) {
        public Entry {
            Objects.requireNonNull(section);Objects.requireNonNull(stage);Objects.requireNonNull(state);
            candidates=List.copyOf(candidates);fields=Collections.unmodifiableMap(new TreeMap<>(fields));
        }
    }
    public record Report(String schema,long assetGeneration,long selectionGeneration,long modelGeneration,
                         SnapshotFingerprint model,CommonActionPlanner.Status status,int combinations,long vertexSamples,
                         List<CommonActionPlanner.Failure> failures,List<Entry> details,int omitted) {
        public Report {failures=List.copyOf(failures);details=List.copyOf(details);}
    }
    public record Inspection(CommonActionPlanner.Result result,Report report) {}
    static final class Trace {
        private final int limit;
        private final List<Entry> entries=new ArrayList<>();
        private int omitted;
        Trace(int limit){if(limit<0||limit>4096)throw new IllegalArgumentException("diagnostic limit 0..4096");this.limit=limit;}
        void add(Section section,String stage,State state,int attempt,List<Key> candidates,Map<String,String> fields){
            if(entries.size()<limit)entries.add(new Entry(section,stage,state,attempt,candidates,fields));else omitted++;
        }
        Report report(CommonActionPlanner.Result r,ModelSnapshot model,CommonActionPlanner.Policy policy){
            return new Report(SCHEMA,r.index().generation(),policy.generation(),model.generation(),r.target(),
                    r.status(),r.combinations(),r.vertexSamples(),r.failures(),entries,omitted);
        }
    }
    static Map<String,String> fields(Object... pairs){
        var m=new TreeMap<String,String>();for(int i=0;i<pairs.length;i+=2)m.put((String)pairs[i],String.valueOf(pairs[i+1]));return m;
    }
    static State state(CommonActionPlanner.Status s){return switch(s){
        case TECHNICAL_SUCCESS->State.PASS;case PROTECTED->State.PROTECTED;case PENDING->State.PENDING;
        case REJECTED->State.REJECTED;case BUDGET->State.BUDGET;
    };}
    static Section section(String stage){
        if(stage.equals("GENERATION"))return Section.GENERATION;
        if(stage.equals("INDEX")||stage.equals("CONTRACT")||stage.equals("SELECTION"))return Section.ASSET;
        if(stage.equals("RIG"))return Section.AUGMENT;
        if(stage.equals("MESH")||stage.endsWith("/CPU"))return Section.MESH;
        if(stage.endsWith("/POSE")||stage.endsWith("/CLIP")||stage.endsWith("/TIME"))return Section.CLIP;
        if(stage.equals("SEARCH"))return Section.BUDGET;
        return Section.ADMISSION;
    }
}
