package dev.three2four.atlas;
/** Elapsed-time state only, independent of changes to the handset's wall clock. */
final class MotionGate {
 static final long HOLD=75000; long until=-1; boolean active(long t){return t<until;}
 void trigger(long t){until=t+HOLD;}
 static double amplitude(float x,float y,float z){return Math.sqrt((double)x*x+(double)y*y+(double)z*z);}
 static boolean walking(double m){return Double.isFinite(m)&&m>=1.15;}
 static boolean speed(double speed,double speedError){return Double.isFinite(speed)&&speedError>=0 && speed-speedError>0.85;}
}
