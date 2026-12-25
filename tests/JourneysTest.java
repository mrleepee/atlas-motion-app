package dev.three2four.atlas;
import java.io.*; import java.util.*;
/** Gap detection, airport matching and flight paths, with made-up fixes. Run with -ea and the path of airports.bin. */
public final class JourneysTest {
 static final long H=3600000L;
 static Journeys.Point p(double hours,double lat,double lon){return new Journeys.Point((long)(hours*H),lat,lon);}
 static ArrayList<Journeys.Gap> gaps(Airports a,Journeys.Point... p){return Journeys.gaps(Arrays.asList(p),a);}
 public static void main(String[] args)throws Exception{Airports a;try(InputStream in=new FileInputStream(args[0])){a=Airports.read(in);}
  Journeys.Point man=p(10,53.362,-2.272),lis=p(15,38.770,-9.128),leeds=p(9,53.80,-1.55),bristol=p(14,51.45,-2.59);
  // Airport to airport: one gap, recognised as a flight.
  List<Journeys.Gap> g=gaps(a,leeds,man,lis,p(16,38.72,-9.14));
  assert g.size()==1&&g.get(0).flight()&&g.get(0).from.code.equals("MAN")&&g.get(0).to.code.equals("LIS");
  assert Math.abs(g.get(0).metres-1.72e6)<4e4:g.get(0).metres;
  // City to city over 100 miles: a gap, but not assumed to be a flight.
  g=gaps(a,leeds,bristol);assert g.size()==1&&!g.get(0).flight();
  // Under 100 miles, or faster than any plane (a bad fix): nothing to ask.
  assert gaps(a,leeds,man).isEmpty();
  assert gaps(a,man,p(10.1,38.77,-9.128)).isEmpty();
  // The 100 mile limit itself, due north along a meridian.
  double deg=100*1609.344/Math.toRadians(1)/6371008.8;
  assert gaps(a,p(0,10,20),p(9,10+deg*0.999,20)).isEmpty()&&gaps(a,p(0,10,20),p(9,10+deg*1.001,20)).size()==1;
  // Search: codes first, accents ignored, words in any order.
  assert a.search("man",5).get(0).code.equals("MAN")&&a.search("malaga",5).get(0).code.equals("AGP");
  assert a.search("heathrow london",5).get(0).code.equals("LHR")&&a.search("zzzzz",5).isEmpty()&&a.search(" ",5).isEmpty();
  assert a.near(0,-30,Airports.NEAR_M)==null;
  // A great circle keeps its ends, bows north of both, and is as long as the straight-line distance.
  double[] c=Journeys.greatCircle(51.47,-0.46,40.64,-73.78);int n=c.length;double north=0,len=0;
  for(int i=0;i<n;i+=2){north=Math.max(north,c[i]);if(i>0)len+=Journeys.metres(c[i-2],c[i-1],c[i],c[i+1]);}
  assert c[0]==51.47&&c[n-1]==-73.78&&north>52&&Math.abs(len-Journeys.metres(51.47,-0.46,40.64,-73.78))<100;
  for(double v:Journeys.greatCircle(10,20,10,20))assert Double.isFinite(v);
  System.out.println("Journeys checks passed ("+a.all.size()+" airports)");}
}
