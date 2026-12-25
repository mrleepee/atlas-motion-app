package dev.three2four.atlas;
import java.util.*;

/** Finds long jumps between recorded fixes and works out the shape of a flight. Plain Java, no Android. */
final class Journeys {
 static final double GAP_M=100*1609.344; // 100 miles, as the crow flies
 /** Faster than any train: a fix caught through a plane window, so not where a journey starts or ends. */
 static final double AIRBORNE_MPS=100;
 /** Faster than any airliner over the ground: one of the two fixes is wrong. */
 static final double IMPOSSIBLE_MPS=360;

 static final class Point{final long t;final double lat,lon;Point(long t,double lat,double lon){this.t=t;this.lat=lat;this.lon=lon;}}
 static final class Gap{final Point a,b;final double metres;Airports.Airport from,to;
  Gap(Point a,Point b,double metres){this.a=a;this.b=b;this.metres=metres;}
  String key(){return a.t+"-"+b.t;}
  /** Both ends are at airports, and not the same one. */
  boolean flight(){return from!=null&&to!=null&&from!=to;}}

 /** Jumps of more than 100 miles between consecutive points, which must be in time order. */
 static ArrayList<Gap> gaps(List<Point> points,Airports airports){ArrayList<Gap> out=new ArrayList<>();Point prev=null;
  for(Point p:points){if(prev!=null){double m=metres(prev.lat,prev.lon,p.lat,p.lon);
    if(m>GAP_M&&p.t>prev.t&&m/((p.t-prev.t)/1000.0)<IMPOSSIBLE_MPS){Gap g=new Gap(prev,p,m);
     if(airports!=null){g.from=airports.near(prev.lat,prev.lon,Airports.NEAR_M);g.to=airports.near(p.lat,p.lon,Airports.NEAR_M);}out.add(g);}}
   prev=p;}
  return out;}

 static double metres(double lat1,double lon1,double lat2,double lon2){double p1=Math.toRadians(lat1),p2=Math.toRadians(lat2),dp=p2-p1,dl=Math.toRadians(lon2-lon1);
  double h=Math.sin(dp/2)*Math.sin(dp/2)+Math.cos(p1)*Math.cos(p2)*Math.sin(dl/2)*Math.sin(dl/2);return 2*6371008.8*Math.asin(Math.min(1,Math.sqrt(h)));}

 /** Shortest route over the globe as lat,lon pairs, both ends included. */
 static double[] greatCircle(double lat1,double lon1,double lat2,double lon2){
  double d=metres(lat1,lon1,lat2,lon2)/6371008.8;int n=Math.max(1,(int)Math.ceil(d*6371/50)); // a point every 50 km or so
  if(Math.sin(d)<1e-9)n=1;
  double[] out=new double[2*(n+1)];double p1=Math.toRadians(lat1),l1=Math.toRadians(lon1),p2=Math.toRadians(lat2),l2=Math.toRadians(lon2);
  for(int i=1;i<n;i++){double f=(double)i/n,a=Math.sin((1-f)*d)/Math.sin(d),b=Math.sin(f*d)/Math.sin(d);
   double x=a*Math.cos(p1)*Math.cos(l1)+b*Math.cos(p2)*Math.cos(l2),y=a*Math.cos(p1)*Math.sin(l1)+b*Math.cos(p2)*Math.sin(l2),z=a*Math.sin(p1)+b*Math.sin(p2);
   out[2*i]=Math.toDegrees(Math.atan2(z,Math.sqrt(x*x+y*y)));out[2*i+1]=Math.toDegrees(Math.atan2(y,x));}
  out[0]=lat1;out[1]=lon1;out[2*n]=lat2;out[2*n+1]=lon2;return out;}
}
