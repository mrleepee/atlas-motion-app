package dev.three2four.atlas;
import java.util.*; import org.json.*;

/** A trip the person confirmed or added by hand. An estimate, never recorded GPS. Stored as an encrypted "journey" record. */
final class Journey {
 static final String KIND="journey",DISMISSED="gapDismissed";
 static final String FLIGHT="flight",DRIVE="drive",TRAIN="train",OTHER="other";
 long row; String mode,from,to,fromCode="",toCode="",gap=""; double lat1,lon1,lat2,lon2,metres; long departMs,arriveMs; boolean dateOnly; double[] path;

 private void shape(){metres=Journeys.metres(lat1,lon1,lat2,lon2);path=FLIGHT.equals(mode)?Journeys.greatCircle(lat1,lon1,lat2,lon2):new double[]{lat1,lon1,lat2,lon2};}

 static Journey flight(Airports.Airport a,Airports.Airport b,long departMs,long arriveMs,boolean dateOnly,String gap){Journey j=new Journey();j.mode=FLIGHT;
  j.from=a.name;j.fromCode=a.code;j.lat1=a.lat;j.lon1=a.lon;j.to=b.name;j.toCode=b.code;j.lat2=b.lat;j.lon2=b.lon;j.departMs=departMs;j.arriveMs=arriveMs;j.dateOnly=dateOnly;j.gap=gap;j.shape();return j;}
 /** Any other trip joins the two fixes either side of the gap. */
 static Journey ground(String mode,Journeys.Gap g,String from,String to){Journey j=new Journey();j.mode=mode;j.from=from;j.to=to;
  j.lat1=g.a.lat;j.lon1=g.a.lon;j.lat2=g.b.lat;j.lon2=g.b.lon;j.departMs=g.a.t;j.arriveMs=g.b.t;j.gap=g.key();j.shape();return j;}

 JSONObject json()throws JSONException{return new JSONObject().put("schema",1).put("kind",KIND).put("timeMs",System.currentTimeMillis()).put("estimated",true).put("mode",mode)
  .put("from",from).put("fromCode",fromCode).put("fromLat",lat1).put("fromLon",lon1).put("to",to).put("toCode",toCode).put("toLat",lat2).put("toLon",lon2)
  .put("departMs",departMs).put("arriveMs",arriveMs).put("dateOnly",dateOnly).put("gap",gap);}
 static JSONObject dismissed(Journeys.Gap g)throws JSONException{return new JSONObject().put("schema",1).put("kind",DISMISSED).put("timeMs",System.currentTimeMillis()).put("gap",g.key());}
 static Journey of(JSONObject o){Journey j=new Journey();j.row=o.optLong("_id");j.mode=o.optString("mode",OTHER);j.from=o.optString("from");j.to=o.optString("to");j.fromCode=o.optString("fromCode");j.toCode=o.optString("toCode");
  j.lat1=o.optDouble("fromLat");j.lon1=o.optDouble("fromLon");j.lat2=o.optDouble("toLat");j.lon2=o.optDouble("toLon");j.departMs=o.optLong("departMs");j.arriveMs=o.optLong("arriveMs");j.dateOnly=o.optBoolean("dateOnly");j.gap=o.optString("gap");j.shape();return j;}
 static boolean about(String kind){return KIND.equals(kind)||DISMISSED.equals(kind);}

 static String modeName(String mode){return FLIGHT.equals(mode)?"Flight":DRIVE.equals(mode)?"Drive":TRAIN.equals(mode)?"Train":"Trip";}
 String title(){return modeName(mode)+": "+from+(fromCode.isEmpty()?"":" ("+fromCode+")")+" → "+to+(toCode.isEmpty()?"":" ("+toCode+")");}

 /** What the history says about journeys: the confirmed ones, and the gaps still waiting for an answer. */
 static final class Summary{final ArrayList<Journey> journeys=new ArrayList<>();final ArrayList<Journeys.Gap> open=new ArrayList<>();
  /** A flight added by hand already covers this gap: same day, give or take one, and airports near both ends. */
  private boolean explains(Journeys.Gap g){for(Journey j:journeys)if(j.gap.isEmpty()&&j.departMs>=g.a.t-Journal.DAY&&j.departMs<=g.b.t+Journal.DAY
    &&Journeys.metres(j.lat1,j.lon1,g.a.lat,g.a.lon)<80000&&Journeys.metres(j.lat2,j.lon2,g.b.lat,g.b.lon)<80000)return true;return false;}}
 static Summary summarise(List<JSONObject> records,Airports airports){Summary s=new Summary();HashSet<String> answered=new HashSet<>();ArrayList<Journeys.Point> points=new ArrayList<>();
  for(JSONObject o:records){String k=o.optString("kind");
   if(KIND.equals(k)){Journey j=of(o);s.journeys.add(j);answered.add(j.gap);}
   else if(DISMISSED.equals(k))answered.add(o.optString("gap"));
   else if("fix".equals(k)&&o.optDouble("accuracyM",999)<=TrackMap.MAX_ACC&&!(o.optDouble("speedMps",0)>Journeys.AIRBORNE_MPS)){
    double lat=o.optDouble("lat"),lon=o.optDouble("lon");if(Double.isFinite(lat)&&Double.isFinite(lon))points.add(new Journeys.Point(o.optLong("timeMs"),lat,lon));}}
  points.sort((a,b)->Long.compare(a.t,b.t));
  for(Journeys.Gap g:Journeys.gaps(points,airports))if(!answered.contains(g.key())&&!s.explains(g))s.open.add(g);
  s.journeys.sort((a,b)->Long.compare(b.departMs,a.departMs));Collections.reverse(s.open);return s;}
}
