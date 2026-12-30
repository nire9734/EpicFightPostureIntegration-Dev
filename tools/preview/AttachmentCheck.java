package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.util.*;

/** Open surface probes. Depth means normal excursion of a crossing edge, not solid thickness. */
public final class AttachmentCheck {
    static final double EPS=1e-6;
    static double length(Vec3 a,Vec3 b) { return a.subtract(b).length(); }
    private static double oneWay(Vec3[] edge,Vec3[] face) {
        double depth=0;
        for (int k=2;k<face.length;k++) {
            var a=face[0];
            var b=face[k-1].subtract(a);
            var c=face[k].subtract(a);
            var n=b.cross(c);
            if (n.length()<1e-10) continue;
            var unit=n.normalized();
            var prev=edge[edge.length-1].subtract(a);
            for (var point:edge) {
                var next=point.subtract(a);
                double x=prev.dot(unit),y=next.dot(unit);
                if (Math.min(x,y)<-EPS && Math.max(x,y)>EPS) {
                    var p=prev.add(next.subtract(prev).scale(x/(x-y)));
                    double u=p.cross(c).dot(n)/n.dot(n),v=b.cross(p).dot(n)/n.dot(n);
                    if (u>=-EPS && v>=-EPS && u+v<=1+EPS)
                        depth=Math.max(depth,Math.min(Math.abs(x),Math.abs(y)));
                }
                prev=next;
            }
        }
        return depth;
    }
    static double depth(Vec3[] a,Vec3[] b) { return Math.max(oneWay(a,b),oneWay(b,a)); }
    static double cosine(Vec3 a,Vec3 b) { return a.dot(b)/Math.max(1e-15,a.length()*b.length()); }
    static String motion(Vec3 expected,Vec3 actual) {
        if (expected.length()<=EPS) return actual.length()>EPS?"leak":"quiet";
        if (actual.length()<.1*expected.length()) return "loss";
        return expected.dot(actual)<0?"reverse":"moving";
    }
    static double shear(Vec3[] a,Vec3[] b) {
        return Math.abs(cosine(a[1].subtract(a[0]),a[2].subtract(a[0]))-
            cosine(b[1].subtract(b[0]),b[2].subtract(b[0])));
    }
    static double area(Vec3[] a) { return a[1].subtract(a[0]).cross(a[2].subtract(a[0])).length()/2; }
    static final class Track {
        int current,longest;
        double worst;
        void add(double reference,double actual) {
            current=actual>reference+EPS?current+1:0;
            longest=Math.max(longest,current);
            worst=Math.max(worst,actual-reference);
        }
    }
    private static void require(boolean ok,String name) {
        if (!ok) throw new AssertionError(name);
        System.out.println("PASS "+name);
    }
    private static void articulatedSequence() {
        // A rotating link carries a plate. Inject faults in a second, local channel
        // while the entire assembly moves much farther than the link.
        Vec3 x=new Vec3(1,0,0),zero=Vec3.ZERO;
        int reverse=0,lost=0,leak=0,detached=0;
        for (int i=1;i<=24;i++) {
            double theta=i*Math.PI/48;
            var root=new Vec3(i*3,0,0);
            var tip=new Vec3(Math.cos(theta),Math.sin(theta),0);
            var opposite=new Vec3(Math.cos(theta),-Math.sin(theta),0);
            var attached=root.add(tip);
            var frozen=root.add(x);
            var expected=attached.subtract(root).subtract(x);
            var actual=frozen.subtract(root).subtract(x);
            if (motion(x.cross(tip),x.cross(opposite)).equals("reverse")) reverse++;
            if (motion(expected,actual).equals("loss")) lost++;
            if (motion(zero,expected).equals("leak")) leak++;
            if (length(attached,frozen)>EPS) detached++;
        }
        require(reverse==24 && lost==24 && leak==24 && detached==24,"articulated-sequence");
        // Demonstrate why displacement-only evidence can miss a frozen local joint.
        var travel=x.scale(50);
        require(motion(travel.add(x),travel).equals("moving") && motion(x,zero).equals("loss"),
            "global-motion-blind-spot");
    }

    public static void main(String[] args) {
        articulatedSequence();
        var a=new Vec3[]{new Vec3(-2,-2,0),new Vec3(2,-2,0),new Vec3(0,2,0)};
        var b=new Vec3[]{new Vec3(0,0,0),new Vec3(.1,0,1),new Vec3(0,.1,1)};
        require(depth(a,b)==0,"touch");
        require(depth(a,a)==0,"coplanar-contact");
        b[0]=new Vec3(0,0,-EPS/2);
        require(depth(b,a)==0,"noise");
        var existing=new Track();
        var newHit=new Track();
        for (double z:new double[]{0,-.1,-.4,-.2,0}) {
            b[0]=new Vec3(0,0,z);
            double d=depth(a,b);
            if (d!=depth(b,a) || Math.abs(d+z)>EPS) throw new AssertionError("asymmetry");
            existing.add(d,d);
            newHit.add(0,d);
        }
        require(existing.longest==0,"existing-overlap");
        require(newHit.longest==3 && Math.abs(newHit.worst-.4)<EPS,"bidirectional-depth-duration");
        var x=new Vec3(1,0,0);
        var y=new Vec3(0,1,0);
        var z=Vec3.ZERO;
        require(length(z,x)-length(z,z)>.9,"opening");
        var angular=x.cross(y);
        require(motion(angular,y.cross(x)).equals("reverse"),"reverse-axis");
        require(motion(angular,z).equals("loss"),"missing-joint");
        require(motion(x,z).equals("loss") && motion(x,x).equals("moving"),"missing-dependent");
        require(motion(z,x).equals("leak"),"unintended");
        var rest=new Vec3[]{z,x,y};
        var skew=new Vec3[]{z,x,x.add(y)};
        require(shear(rest,skew)>.7 && area(rest)==area(skew),"pure-shear");
        var stretched=new Vec3[]{z,x.scale(2),y};
        require(area(stretched)/area(rest)==2 && length(z,stretched[1])==2,"stretch-area");
    }
}
