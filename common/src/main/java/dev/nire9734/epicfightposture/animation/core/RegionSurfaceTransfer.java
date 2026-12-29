package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/**
 * Read-only heterogeneous exposed-surface experiment. The proposed field is
 * normalized-box surface displacement, not a semantic binding or rigid target
 * rig. A triangle interpolation counterexample applies to ANY corner positions
 * for this field, independent of joint count and weights. No subdivision or
 * runtime admission is performed.
 */
public final class RegionSurfaceTransfer {
    private RegionSurfaceTransfer(){}
    private static final double EPS=1e-8;
    private static final long MAX_WORK=2_000_000;
    public record Fit(String configuration,int train,int holdout,int triangles,
                      double trainCorner,double holdoutCorner,double holdoutSurface,
                      double normalDelta,double areaDelta,double stretchDelta,int opposed,double timeDelta){}
    public record Result(String state,String reason,boolean oldProximal,boolean parentAnchor,
                         boolean unaryAnchor,boolean oriented,boolean sameSide,boolean separated,
                         double axisDot,double bodyOffset,double sourceContact,double targetContact,
                         int sourceEntries,int sourceUnique,int sourceTriangles,int targetEntries,int targetUnique,
                         int targetFaces,int targetInterior,int probes,int ambiguous,int usableTriangles,
                         int train,int holdout,double projectionDistance,double bindError,
                         double trainLowerBound,double holdoutLowerBound,double boundaryLowerBound,
                         double comparisonAllowance,List<Fit> fits,long work,long arrayBytes) {
        public Result {fits=List.copyOf(fits);}
    }
    private static final class Report{
        boolean old,parent,unary,oriented,side,separate;
        double axis,offset,sc,tc,projection,bind,trainBound,holdBound,boundary,allowance;
        int se,su,st,te,tu,tf,ti,probes,ambiguous,usable,train,hold;
        long work,bytes;List<Fit> fits=new ArrayList<>();
        Result result(String state,String reason){return new Result(state,reason,old,parent,unary,oriented,side,separate,axis,offset,sc,tc,se,su,st,te,tu,tf,ti,probes,ambiguous,usable,train,hold,projection,bind,trainBound,holdBound,boundary,allowance,fits,work,bytes);}
    }
    private record Box(Vec3 min,Vec3 size){
        Vec3 norm(Vec3 p){return new Vec3((p.x()-min.x())/size.x(),(p.y()-min.y())/size.y(),(p.z()-min.z())/size.z());}
        Vec3 denorm(Vec3 p){return min.add(new Vec3(p.x()*size.x(),p.y()*size.y(),p.z()*size.z()));}
        AffineTransform to(Box dst){
            var x=new Vec3(dst.size.x()/size.x(),0,0);var y=new Vec3(0,dst.size.y()/size.y(),0);var z=new Vec3(0,0,dst.size.z()/size.z());
            var a=AffineTransform.fromColumns(x,y,z,Vec3.ZERO);
            return AffineTransform.fromColumns(x,y,z,dst.min.subtract(a.transformPoint(min)));
        }
    }
    private record Tri(int a,int b,int c){}
    private record Hit(Tri tri,double a,double b,double c,double distance){}
    private record Probe(Vec3 point,List<Hit> hits){}
    private record Cell(int a,int b,int c,int ab,int bc,int ca,int center,boolean edgeAB,boolean edgeBC,boolean edgeCA,int face,int diagonal){}
    private static Set<String> subtree(Rig rig,String root){
        var out=new LinkedHashSet<String>();var q=new ArrayDeque<String>();q.add(root);
        while(!q.isEmpty()){String j=q.removeFirst();out.add(j);q.addAll(rig.children().get(j));}return out;
    }
    private static Map<String,Double> weights(Mesh.Vertex v){
        var w=new TreeMap<String,Double>();for(var i:v.skin().influences())if(i.weight()>0)w.put(i.jointId(),i.weight());return w;
    }
    private static Box box(Collection<Vec3> points){
        double[] lo={Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY},hi={Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY};
        for(var p:points){double[] v={p.x(),p.y(),p.z()};for(int k=0;k<3;k++){lo[k]=Math.min(lo[k],v[k]);hi[k]=Math.max(hi[k],v[k]);}}
        var b=new Box(new Vec3(lo[0],lo[1],lo[2]),new Vec3(hi[0]-lo[0],hi[1]-lo[1],hi[2]-lo[2]));
        if(Math.min(b.size.x(),Math.min(b.size.y(),b.size.z()))<=EPS)throw new IllegalArgumentException("degenerate region box");
        return b;
    }
    private static Vec3 bary(Vec3 a,Vec3 b,Vec3 c,double u,double v,double w){return a.scale(u).add(b.scale(v)).add(c.scale(w));}
    private static Hit hit(Tri t,Vec3 p,Vec3 a,Vec3 b,Vec3 c,double u,double v,double w){
        return new Hit(t,u,v,w,bary(a,b,c,u,v,w).subtract(p).length());
    }
    /** Closest point on triangle in region-normalized coordinates. */
    private static Hit nearest(Tri t,Vec3 p,Vec3 a,Vec3 b,Vec3 c){
        var x=b.subtract(a);var y=c.subtract(a);var d=p.subtract(a);
        double xx=x.dot(x),xy=x.dot(y),yy=y.dot(y),det=xx*yy-xy*xy;
        if(det<=EPS*EPS) return null;
        double v=(d.dot(x)*yy-d.dot(y)*xy)/det,w=(d.dot(y)*xx-d.dot(x)*xy)/det,u=1-v-w;
        if(u>=0&&v>=0&&w>=0)return hit(t,p,a,b,c,u,v,w);
        var vs=List.of(a,b,c);Hit best=null;
        for(int i=0;i<3;i++){
            int j=(i+1)%3;var e=vs.get(j).subtract(vs.get(i));double f=Math.max(0,Math.min(1,p.subtract(vs.get(i)).dot(e)/e.dot(e)));
            double[] z=new double[3];z[i]=1-f;z[j]=f;var h=hit(t,p,a,b,c,z[0],z[1],z[2]);
            if(best==null||h.distance<best.distance)best=h;
        }
        return best;
    }
    private static int index(Map<Vec3,Integer> points,Vec3 p){return points.computeIfAbsent(p,x->points.size());}
    private static Vec3 mid(Vec3 a,Vec3 b){return a.add(b).scale(.5);}
    private static double component(Vec3 p,int i){return i==0?p.x():i==1?p.y():p.z();}
    private static int dominant(Vec3 p){int a=0;for(int i=1;i<3;i++)if(Math.abs(component(p,i))>Math.abs(component(p,a)))a=i;return a;}
    private static double distanceToBox(Vec3 p,Box box){
        var n=box.norm(p);return new Vec3(Math.max(0,Math.max(-n.x(),n.x()-1)),Math.max(0,Math.max(-n.y(),n.y()-1)),Math.max(0,Math.max(-n.z(),n.z()-1))).length();
    }
    private static double lower(Vec3 goal,Vec3 interpolated){return goal.subtract(interpolated).length()/2;}
    /** Public finite invariant, useful independently of this proposed field. */
    public static double triangleLowerBound(Vec3 a,Vec3 b,Vec3 c,Vec3 goal,double u,double v,double w){
        if(u<0||v<0||w<0||Math.abs(u+v+w-1)>EPS)throw new IllegalArgumentException("invalid barycentric sample");
        return lower(goal,bary(a,b,c,u,v,w));
    }
    private static double[] authored(Probe p,Mesh mesh,Rig rig,List<String> carriers){
        var h=p.hits.get(0);double[] out=new double[carriers.size()];int[] ids={h.tri.a,h.tri.b,h.tri.c};double[] bary={h.a,h.b,h.c};
        for(int i=0;i<3;i++)for(var inf:mesh.vertices().get(ids[i]).skin().influences())if(inf.weight()>0){
            String j=inf.jointId();while(!carriers.contains(j))j=rig.byId().get(j).parentId().orElseThrow();
            out[carriers.indexOf(j)]+=bary[i]*inf.weight();
        }
        double sum=Arrays.stream(out).sum();if(sum<=EPS)throw new IllegalArgumentException("zero reference weights");
        for(int i=0;i<out.length;i++)out[i]/=sum;return out;
    }
    private static Vec3 blend(Vec3[] carriers,double[] w){var p=Vec3.ZERO;for(int i=0;i<w.length;i++)p=p.add(carriers[i].scale(w[i]));return p;}
    /** Convex pair coordinate descent on the simplex, training frames only.
     * Not a proof of the optimal weights or a production weight generator. */
    private static double[] fit(Vec3[][] p,Vec3[] goal,double[] initial){
        var w=initial.clone();
        for(int sweep=0;sweep<12;sweep++)for(int i=0;i<w.length;i++)for(int j=i+1;j<w.length;j++){
            double n=0,d=0;
            for(int k=0;k<goal.length;k+=2){var e=p[k][i].subtract(p[k][j]);n+=e.dot(e);d+=e.dot(goal[k].subtract(blend(p[k],w)));}
            if(n<=EPS*EPS)continue;
            double transfer=Math.max(-w[i],Math.min(w[j],d/n));w[i]+=transfer;w[j]-=transfer;
        }
        return w;
    }
    private static Fit compare(String name,List<String> carriers,boolean fit,List<Probe> probes,List<Cell> cells,Vec3[][] goals,
                               AffineTransform[][] motions,List<String> all,Mesh sm){
        int n=goals.length,m=probes.size();var actual=new Vec3[n][m];
        var corners=new TreeSet<Integer>();for(var c:cells){corners.add(c.a);corners.add(c.b);corners.add(c.c);}
        double train=0,hold=0,surface=0,normal=0,area=0,stretch=0,time=0;int opposed=0;
        for(int i:corners){
            var p=new Vec3[n][carriers.size()];var g=new Vec3[n];
            for(int k=0;k<n;k++){g[k]=goals[k][i];for(int j=0;j<carriers.size();j++)p[k][j]=motions[k][all.indexOf(carriers.get(j))].transformPoint(probes.get(i).point);}
            double[] w=authored(probes.get(i),sm,sm.rig(),carriers);if(fit)w=fit(p,g,w);
            for(int k=0;k<n;k++){actual[k][i]=blend(p[k],w);double e=actual[k][i].subtract(g[k]).length();if(k%2==0)train=Math.max(train,e);else hold=Math.max(hold,e);}
        }
        for(var c:cells)for(int k=1;k<n;k+=2){
            Vec3 a=actual[k][c.a],b=actual[k][c.b],d=actual[k][c.c];
            Vec3[] p={a,b,d,mid(a,b),mid(b,d),mid(d,a),bary(a,b,d,1.0/3,1.0/3,1.0/3)};
            int[] ids={c.a,c.b,c.c,c.ab,c.bc,c.ca,c.center};
            for(int i=0;i<ids.length;i++){
                surface=Math.max(surface,p[i].subtract(goals[k][ids[i]]).length());
                if(i<3)time=Math.max(time,p[i].subtract(actual[k-1][ids[i]]).subtract(goals[k][ids[i]].subtract(goals[k-1][ids[i]])).length());
            }
            // Compare actual draw triangle normal/area against a sampled
            // reference patch with four sub-triangles. No new geometry produced.
            for(int[] sub:new int[][]{{0,3,5},{3,1,4},{5,4,2},{3,4,5}}){
                Vec3 x=p[sub[1]].subtract(p[sub[0]]),y=p[sub[2]].subtract(p[sub[0]]);
                Vec3 gx=goals[k][ids[sub[1]]].subtract(goals[k][ids[sub[0]]]),gy=goals[k][ids[sub[2]]].subtract(goals[k][ids[sub[0]]]);
                var cross=x.cross(y);var gcross=gx.cross(gy);area=Math.max(area,Math.abs(cross.length()-gcross.length())/2);
                if(cross.length()>EPS&&gcross.length()>EPS){normal=Math.max(normal,cross.normalized().subtract(gcross.normalized()).length());if(cross.dot(gcross)<0)opposed++;}
                if(gx.length()>EPS)stretch=Math.max(stretch,Math.abs(x.length()/gx.length()-1));
                if(gy.length()>EPS)stretch=Math.max(stretch,Math.abs(y.length()/gy.length()-1));
            }
        }
        return new Fit(name,(n+1)/2,n/2,cells.size(),train,hold,surface,normal,area,stretch,opposed,time);
    }
    public static Result inspect(SegmentGraph.Search search,SegmentGraph.Candidate candidate,RigMatch match,List<SegmentMotion.Sample> input){
        var r=new Report();
        try{
            var s=search.source();var t=search.target();var samples=List.copyOf(input);
            if(search.exhausted()||!search.candidates().contains(candidate)||!s.complete()||!t.complete()||
                !s.fingerprint().equals(match.source())||!t.fingerprint().equals(match.target())||
                !s.fingerprint().equals(SnapshotFingerprint.of(s.snapshot()))||!t.fingerprint().equals(SnapshotFingerprint.of(t.snapshot()))||
                candidate.source().chain().size()<2||candidate.target().chain().size()!=1||samples.size()<3||samples.size()>64)
                return r.result("PENDING","identity/graph/sample contract");
            var sm=s.snapshot().mesh().value().orElseThrow();
            var tm=t.snapshot().mesh().value().orElseThrow();
            var sr=sm.rig();var tr=tm.rig();String root=candidate.source().chain().get(0),owner=candidate.target().chain().get(0);
            var sp=sr.byId().get(root).parentId();var tp=tr.byId().get(owner).parentId();
            if(sp.isEmpty()||tp.isEmpty())return r.result("PENDING","no proximal parent");
            var term=TerminalGeometry.inspect(t.snapshot(),owner);r.separate=term.independent();
            if(term.candidate().isEmpty()||!r.separate)return r.result("PENDING","no independent target terminal solid");
            var terminal=term.candidate().orElseThrow();
            var region=subtree(sr,root);var support=new TreeSet<Integer>();var all=new ArrayList<String>();
            for(int i=0;i<sm.vertices().size();i++){
                var w=weights(sm.vertices().get(i));
                if(w.keySet().stream().anyMatch(region::contains)){
                    if(!region.containsAll(w.keySet()))return r.result("PENDING","mixed external support");
                    support.add(i);
                }
            }
            for(String j:sr.parentFirst())if(region.contains(j)&&support.stream().anyMatch(i->weights(sm.vertices().get(i)).containsKey(j)))all.add(j);
            if(!all.containsAll(candidate.source().chain())||all.size()>8||all.size()<2||region.size()>32||support.isEmpty())return r.result("PENDING","carrier/support budget or chain gap");
            var st=new ArrayList<Tri>();for(var f:sm.faces()){
                if(!support.containsAll(f.indices())){if(f.indices().stream().anyMatch(support::contains))return r.result("PENDING","source boundary crosses support");continue;}
                for(int k=1;k+1<f.indices().size();k++)st.add(new Tri(f.indices().get(0),f.indices().get(k),f.indices().get(k+1)));
            }
            var srcPts=support.stream().map(i->sm.vertices().get(i).position()).distinct().toList();
            var targetIds=new TreeSet<Integer>();for(int i:terminal.faces())targetIds.addAll(tm.faces().get(i).indices());
            var tgtPts=targetIds.stream().map(i->tm.vertices().get(i).position()).distinct().toList();
            r.se=support.size();r.su=srcPts.size();r.st=st.size();r.te=targetIds.size();r.tu=tgtPts.size();r.tf=terminal.faces().size();
            if(st.isEmpty()||support.size()>2048||targetIds.size()>256)return r.result("PENDING","surface budget");
            var sb=box(srcPts);var tb=box(tgtPts);var map=sb.to(tb);var inv=map.inverse();
            Vec3 sa=sr.modelBind().get(root).translation();Vec3 ta=terminal.start();
            Vec3 sd=sr.modelBind().get(candidate.source().chain().get(1)).translation().subtract(sa);
            Vec3 td=terminal.end().subtract(ta);
            r.axis=sd.normalized().dot(td.normalized());r.oriented=dominant(sd)==dominant(td)&&r.axis>0;
            var sc=s.frame().orElseThrow();var tc=t.frame().orElseThrow();
            var v=sa.subtract(sc.center()).scale(1/sc.diagonal());var w=ta.subtract(tc.center()).scale(1/tc.diagonal());
            r.offset=v.subtract(w).length();int axis=dominant(td);r.side=true;
            for(int i=0;i<3;i++)if(i!=axis&&Math.abs(component(v,i))>EPS&&Math.abs(component(w,i))>EPS&&component(v,i)*component(w,i)<0)r.side=false;
            r.sc=distanceToBox(sa,sb);r.tc=distanceToBox(ta,tb);
            r.old=match.mapping().stream().anyMatch(p->p.sourceId().equals(root)&&p.targetId().equals(owner));
            r.parent=match.mapping().stream().anyMatch(p->p.sourceId().equals(sp.get())&&p.targetId().equals(tp.get()));
            r.unary=r.parent&&sr.children().get(sp.get()).equals(List.of(root))&&tr.children().get(tp.get()).equals(List.of(owner));
            r.ti=(int)tgtPts.stream().filter(p->{double f=p.subtract(ta).dot(td)/td.dot(td);return f>EPS&&f<1-EPS;}).count();
            if(!r.oriented||!r.side||candidate.state()==SegmentGraph.State.AMBIGUOUS||candidate.state()==SegmentGraph.State.CONFLICT)
                return r.result("PENDING","orientation/side/ambiguity conflict; no field");
            // No confirmed root is manufactured from the shortlist. Even a
            // unique anchored topology is evidence only, not semantic proof.
            var positions=new LinkedHashMap<Vec3,Integer>();var cells=new ArrayList<Cell>();
            int faceNumber=0;
            for(int f:terminal.faces()){
                var face=tm.faces().get(f);var ids=face.indices();
                if(ids.size()!=4)return r.result("PENDING","unknown surface triangulation");
                var p=ids.stream().map(i->tm.vertices().get(i).position()).toList();
                // Both diagonals of each quad: include boundary-only invariant
                // independently of the actual renderer's triangulation.
                int triNumber=0;
                for(int[] q:new int[][]{{0,1,2},{0,2,3},{1,2,3},{1,3,0}}){
                    int a=q[0],b=q[1],c=q[2];var x=p.get(a);var y=p.get(b);var z=p.get(c);
                    cells.add(new Cell(index(positions,x),index(positions,y),index(positions,z),index(positions,mid(x,y)),
                        index(positions,mid(y,z)),index(positions,mid(z,x)),index(positions,bary(x,y,z,1.0/3,1.0/3,1.0/3)),
                        Math.abs(a-b)%2==1,Math.abs(b-c)%2==1,Math.abs(c-a)%2==1,faceNumber,triNumber++/2));
                }
                faceNumber++;
            }
            r.probes=positions.size();r.train=(samples.size()+1)/2;r.hold=samples.size()/2;
            r.work=(long)positions.size()*st.size()*(samples.size()+1)+(long)samples.size()*(sm.vertices().size()*8+positions.size()*all.size()*all.size()*24);
            r.bytes=8L*samples.size()*(positions.size()*3L*4+all.size()*12L);
            if(r.work>MAX_WORK)return r.result("PENDING","surface work budget");
            var normalized=sm.vertices().stream().map(x->sb.norm(x.position())).toList();
            var probes=new ArrayList<Probe>();for(var p:positions.keySet()){
                var vnorm=tb.norm(p);var hits=new ArrayList<Hit>();double best=Double.POSITIVE_INFINITY;
                for(var tri:st){var h=nearest(tri,vnorm,normalized.get(tri.a),normalized.get(tri.b),normalized.get(tri.c));if(h==null)continue;
                    if(h.distance<best-EPS){hits.clear();best=h.distance;}
                    if(h.distance<=best+EPS)hits.add(h);}
                if(hits.isEmpty())return r.result("PENDING","no nondegenerate source triangle");
                r.projection=Math.max(r.projection,best);probes.add(new Probe(p,List.copyOf(hits)));
            }
            double last=Double.NEGATIVE_INFINITY;for(var sample:samples){if(sample.pose().rig()!=sr||sample.time()<=last)return r.result("PENDING","foreign pose/time");last=sample.time();}
            double maxScale=Math.max(map.columnX().length(),Math.max(map.columnY().length(),map.columnZ().length()));
            double maxSource=srcPts.stream().mapToDouble(Vec3::length).max().orElseThrow();
            r.allowance=EPS*Math.max(1,tb.size.length())+4*maxScale*samples.stream().mapToDouble(SegmentMotion.Sample::matrixUncertainty).max().orElseThrow()*(1+Math.sqrt(3)*maxSource);
            var goals=new Vec3[samples.size()][probes.size()];var valid=new boolean[probes.size()];Arrays.fill(valid,true);
            var motions=new AffineTransform[samples.size()][all.size()];
            var bind=CpuSkinner.deform(sm,Pose.bind(sr));
            for(int i:support)r.bind=Math.max(r.bind,bind.vertices().get(i).position().subtract(sm.vertices().get(i).position()).length()*maxScale);
            for(int k=0;k<samples.size();k++){
                var pose=samples.get(k).pose();var source=CpuSkinner.deform(sm,pose);
                var isolate=sr.modelBind().get(sp.get()).multiply(pose.model().get(sp.get()).inverse());
                for(int j=0;j<all.size();j++){String id=all.get(j);motions[k][j]=map.multiply(isolate).multiply(pose.model().get(id)).multiply(sr.inverseModelBind().get(id)).multiply(inv);}
                for(int i=0;i<probes.size();i++){
                    var p=probes.get(i);Vec3 reference=null;
                    for(var h:p.hits){
                        var tri=h.tri;var rest=bary(sm.vertices().get(tri.a).position(),sm.vertices().get(tri.b).position(),sm.vertices().get(tri.c).position(),h.a,h.b,h.c);
                        var posed=bary(source.vertices().get(tri.a).position(),source.vertices().get(tri.b).position(),source.vertices().get(tri.c).position(),h.a,h.b,h.c);
                        var goal=p.point.add(map.transformDirection(isolate.transformPoint(posed).subtract(rest)));
                        if(reference==null)reference=goal;else if(reference.subtract(goal).length()>r.allowance)valid[i]=false;
                    }
                    goals[k][i]=reference;
                }
            }
            for(boolean b:valid)if(!b)r.ambiguous++;
            var usable=new ArrayList<Cell>();
            var diagBound=new double[samples.size()][r.tf][2];
            var diagCount=new int[r.tf][2];
            for(var c:cells){
                if(!(valid[c.a]&&valid[c.b]&&valid[c.c]&&valid[c.ab]&&valid[c.bc]&&valid[c.ca]&&valid[c.center]))continue;
                usable.add(c);diagCount[c.face][c.diagonal]++;
                for(int k=0;k<samples.size();k++){
                    var g=goals[k];double ab=lower(g[c.ab],mid(g[c.a],g[c.b])),bc=lower(g[c.bc],mid(g[c.b],g[c.c])),ca=lower(g[c.ca],mid(g[c.c],g[c.a]));
                    double max=Math.max(Math.max(ab,bc),Math.max(ca,triangleLowerBound(g[c.a],g[c.b],g[c.c],g[c.center],1.0/3,1.0/3,1.0/3)));
                    diagBound[k][c.face][c.diagonal]=Math.max(diagBound[k][c.face][c.diagonal],max);
                    if(k%2!=0){
                        if(c.edgeAB)r.boundary=Math.max(r.boundary,ab);if(c.edgeBC)r.boundary=Math.max(r.boundary,bc);if(c.edgeCA)r.boundary=Math.max(r.boundary,ca);
                    }
                }
            }
            for(int k=0;k<samples.size();k++)for(int f=0;f<r.tf;f++){
                // Unknown diagonal: the smaller of two independently proved bounds
                // is valid for either diagonal; incomplete alternative gives zero.
                double min=diagCount[f][0]==2&&diagCount[f][1]==2?Math.min(diagBound[k][f][0],diagBound[k][f][1]):0;
                if(k%2==0)r.trainBound=Math.max(r.trainBound,min);else r.holdBound=Math.max(r.holdBound,min);
            }
            r.holdBound=Math.max(r.holdBound,r.boundary);
            r.usable=usable.size();if(usable.isEmpty())return r.result("PENDING","no unambiguous full triangle probes");
            r.fits.add(compare("main-projected",candidate.source().chain(),false,probes,usable,goals,motions,all,sm));
            r.fits.add(compare("branch-projected",all,false,probes,usable,goals,motions,all,sm));
            r.fits.add(compare("main-training-fit",candidate.source().chain(),true,probes,usable,goals,motions,all,sm));
            r.fits.add(compare("branch-training-fit",all,true,probes,usable,goals,motions,all,sm));
            return r.result("FIELD_DIAGNOSTIC_PENDING","conditional normalized-box projected displacement; both quad diagonals; fits are max over alternatives; affine carriers only, not rigid target pose or correspondence certificate");
        }catch(IllegalArgumentException|ArithmeticException|NoSuchElementException ex){return r.result("PENDING","field refusal: "+ex.getMessage());}
    }
}
