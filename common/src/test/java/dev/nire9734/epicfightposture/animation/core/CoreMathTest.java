package dev.nire9734.epicfightposture.animation.core;

import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

class CoreMathTest {
    static final double EPS=1e-9;
    static void vector(Vec3 expected,Vec3 actual) {
        assertEquals(expected.x(),actual.x(),EPS);
        assertEquals(expected.y(),actual.y(),EPS);
        assertEquals(expected.z(),actual.z(),EPS);
    }
    static void matrix(AffineTransform expected,AffineTransform actual) {
        vector(expected.columnX(),actual.columnX()); vector(expected.columnY(),actual.columnY());
        vector(expected.columnZ(),actual.columnZ()); vector(expected.translation(),actual.translation());
    }

    @Test void vectorMagnitudeAndDirection() {
        vector(new Vec3(0,0,1),new Vec3(1,0,0).cross(new Vec3(0,1,0)));
        assertEquals(5,new Vec3(3,4,0).length(),EPS);
        vector(new Vec3(1,0,0),new Vec3(Double.MIN_VALUE,0,0).normalized());
        vector(new Vec3(1,0,0),new Vec3(Double.MAX_VALUE,0,0).normalized());
        assertThrows(IllegalArgumentException.class,Vec3.ZERO::normalized);
    }
    @Test void rejectNonfiniteInputsAndArithmeticOverflow() {
        assertThrows(IllegalArgumentException.class,()->new Vec3(Double.NaN,0,0));
        assertThrows(IllegalArgumentException.class,()->new Vec3(0,0,Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class,()->new Vec3(Double.MAX_VALUE,0,0).scale(2));
        assertThrows(IllegalArgumentException.class,()->new Quaternion(0,0,0,0));
        assertThrows(IllegalArgumentException.class,()->new Quaternion(0,0,0,Double.NaN));
        assertThrows(IllegalArgumentException.class,()->new AffineTransform(1,0,0,0,0,1,0,0,0,0,1,Double.NEGATIVE_INFINITY));
    }
    @Test void quaternionHandednessCompositionAndInverse() {
        Quaternion z=Quaternion.axisAngle(new Vec3(0,0,1),Math.PI/2);
        Quaternion x=Quaternion.axisAngle(new Vec3(1,0,0),Math.PI/2);
        Vec3 v=new Vec3(2,0,1);
        vector(new Vec3(0,1,0),z.rotate(new Vec3(1,0,0)));
        vector(z.rotate(x.rotate(v)),z.multiply(x).rotate(v));
        vector(v,z.inverse().rotate(z.rotate(v)));
        vector(z.rotate(v),new Quaternion(-z.x(),-z.y(),-z.z(),-z.w()).rotate(v));
        vector(v,new Quaternion(0,0,0,Double.MIN_VALUE).rotate(v));
        vector(v,new Quaternion(0,0,0,Double.MAX_VALUE).rotate(v));
    }
    @Test void trsOrderAndAffineComposition() {
        Trs t=new Trs(new Vec3(10,20,30),Quaternion.axisAngle(new Vec3(0,0,1),Math.PI/2),new Vec3(2,3,4));
        vector(new Vec3(10,22,30),t.matrix().transformPoint(new Vec3(1,0,0)));
        vector(new Vec3(0,2,0),t.matrix().transformDirection(new Vec3(1,0,0)));
        AffineTransform child=AffineTransform.translation(new Vec3(0,1,0));
        vector(new Vec3(7,20,30),t.matrix().multiply(child).translation());
        matrix(AffineTransform.IDENTITY,t.matrix().multiply(t.matrix().inverse()));
        matrix(AffineTransform.IDENTITY,t.matrix().inverse().multiply(t.matrix()));
    }
    @Test void signedScaleAndShearAreHandledWithoutSilentlyDiscarding() {
        AffineTransform m=new Trs(new Vec3(1,2,3),Quaternion.axisAngle(new Vec3(1,3,2),2.4),new Vec3(2,-3,4)).matrix();
        matrix(m,Trs.fromMatrix(m).matrix());
        assertTrue(Trs.fromMatrix(m).scale().x()<0);
        AffineTransform shear=new AffineTransform(1,0.5,0,2, 0,1,0,3, 0,0,1,4);
        matrix(AffineTransform.IDENTITY,shear.inverse().multiply(shear));
        assertThrows(IllegalArgumentException.class,()->Trs.fromMatrix(shear));
    }
    @Test void singularAndUnrepresentableInversesFail() {
        assertThrows(IllegalArgumentException.class,()->new Trs(Vec3.ZERO,Quaternion.IDENTITY,new Vec3(0,1,1)));
        assertThrows(IllegalArgumentException.class,()->new AffineTransform(1,2,3,0, 2,4,6,0, 0,0,1,0).inverse());
        assertThrows(IllegalArgumentException.class,()->new AffineTransform(1,1,0,0, 1,1+1e-14,0,0, 0,0,1,0).inverse());
        assertThrows(IllegalArgumentException.class,()->new AffineTransform(Double.MIN_VALUE,0,0,0, 0,1,0,0, 0,0,1,0).inverse());
        // Uniform tiny scale is not rejected merely for its absolute dimensions.
        AffineTransform tiny=new Trs(Vec3.ZERO,Quaternion.IDENTITY,new Vec3(1e-20,1e-20,1e-20)).matrix();
        matrix(AffineTransform.IDENTITY,tiny.inverse().multiply(tiny));
    }
    @Test void normalsUseInverseTranspose() {
        AffineTransform m=new Trs(new Vec3(5,6,7),Quaternion.axisAngle(new Vec3(0,1,0),0.4),new Vec3(2,3,4)).matrix();
        Vec3 tangent=new Vec3(1,1,0);
        Vec3 normal=new Vec3(1,-1,0);
        Vec3 transformed=m.transformNormal(normal);
        assertEquals(0,transformed.dot(m.transformDirection(tangent)),EPS);
        assertEquals(1,transformed.length(),EPS);
    }
    @Test void coordinateAxisUnitAndOriginRoundTrip() {
        CoordinateFrame f=new CoordinateFrame(CoordinateFrame.Axis.POS_Z,CoordinateFrame.Axis.NEG_X,
                CoordinateFrame.Axis.POS_Y,1.0/16,new Vec3(16,32,48));
        Vec3 p=new Vec3(32,48,64);
        vector(new Vec3(-1,1,1),f.toCanonicalPoint(p));
        vector(p,f.fromCanonicalPoint(f.toCanonicalPoint(p)));
        assertTrue(f.reversesHandedness());
        assertFalse(CoordinateFrame.CANONICAL.reversesHandedness());
        assertThrows(IllegalArgumentException.class,()->new CoordinateFrame(CoordinateFrame.Axis.POS_X,
                CoordinateFrame.Axis.NEG_X,CoordinateFrame.Axis.POS_Y,1,Vec3.ZERO));
        assertThrows(IllegalArgumentException.class,()->new CoordinateFrame(CoordinateFrame.Axis.POS_X,
                CoordinateFrame.Axis.POS_Y,CoordinateFrame.Axis.POS_Z,0,Vec3.ZERO));
    }
    @Test void modelOriginAppliedOnceAcrossHierarchy() {
        CoordinateFrame f=new CoordinateFrame(CoordinateFrame.Axis.NEG_Z,CoordinateFrame.Axis.POS_Y,
                CoordinateFrame.Axis.POS_X,0.25,new Vec3(1,2,3));
        AffineTransform root=new Trs(new Vec3(4,3,2),Quaternion.axisAngle(new Vec3(0,1,0),0.7),Vec3.ONE).matrix();
        AffineTransform child=AffineTransform.translation(new Vec3(7,8,9));
        matrix(f.toCanonicalModel(root.multiply(child)),f.toCanonicalModel(root).multiply(f.toCanonicalLocal(child)));
        Vec3 p=new Vec3(2,3,4);
        vector(f.toCanonicalPoint(root.transformPoint(p)),f.toCanonicalModel(root).transformPoint(f.basis().transformDirection(p)));
    }
    @Test void deterministicRandomTrsRoundTripsIncludingNearHalfTurn() {
        Random r=new Random(0xEF4100L);
        for(int i=0;i<300;i++) {
            Vec3 axis=new Vec3(r.nextDouble()+0.01,r.nextDouble()-0.5,r.nextDouble()-0.5);
            double angle=i%5==0?Math.PI:2*Math.PI*r.nextDouble();
            Vec3 scale=new Vec3((i%2==0?-1:1)*(0.2+4*r.nextDouble()),0.2+3*r.nextDouble(),0.2+2*r.nextDouble());
            AffineTransform m=new Trs(new Vec3(r.nextDouble(),r.nextDouble(),r.nextDouble()),Quaternion.axisAngle(axis,angle),scale).matrix();
            matrix(m,Trs.fromMatrix(m).matrix());
            matrix(AffineTransform.IDENTITY,m.multiply(m.inverse()));
        }
    }
}
