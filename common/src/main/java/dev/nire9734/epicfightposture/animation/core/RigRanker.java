package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** Deterministic partial ranking. Scores from different scale/evidence modes are
 * not silently compared. Pending and low scores both remain candidates. */
public final class RigRanker {
    public record Candidate(String id,ModelSnapshot snapshot) {
        public Candidate {Evidence.requireId(id,"candidate id");Objects.requireNonNull(snapshot);}
    }
    public record Entry(String id,RigMatch match,int groupRank) {}
    public record Tier(boolean exactRig,RigMatch.ScaleKind scaleKind,boolean comparable,List<Entry> entries) {
        public Tier {entries=List.copyOf(entries);}
    }
    /** Exact-rig tiers precede non-exact tiers. Distinct scale groups have no
     * ordering relative to one another; list order is stable presentation only. */
    public static List<Tier> rank(ModelSnapshot target,List<Candidate> candidates) {
        Set<String> unique=new HashSet<>();
        Map<Key,List<Entry>> groups=new TreeMap<>(Comparator.comparing(Key::exact).reversed()
                .thenComparing(Key::comparable,Comparator.reverseOrder()).thenComparing(Key::scale));
        for(Candidate c:candidates){
            if(!unique.add(c.id()))throw new IllegalArgumentException("duplicate candidate id "+c.id());
            RigMatch m=RigMatcher.compare(c.snapshot(),target);
            Key key=new Key(m.exactRig(),m.total().isPresent(),m.scale().kind());
            groups.computeIfAbsent(key,k->new ArrayList<>()).add(new Entry(c.id(),m,0));
        }
        List<Tier> result=new ArrayList<>();
        for(var g:groups.entrySet()){
            Key k=g.getKey();List<Entry> rows=g.getValue();
            if(k.comparable)rows.sort(Comparator.<Entry>comparingDouble(e->e.match().total().orElseThrow()).reversed().thenComparing(Entry::id));
            else rows.sort(Comparator.comparing(Entry::id));
            List<Entry> ordered=new ArrayList<>();
            for(int i=0;i<rows.size();i++){Entry e=rows.get(i);ordered.add(new Entry(e.id,e.match,k.comparable?i+1:0));}
            result.add(new Tier(k.exact,k.scale,k.comparable,ordered));
        }
        return List.copyOf(result);
    }
    private record Key(boolean exact,boolean comparable,RigMatch.ScaleKind scale){}
    private RigRanker(){}
}
