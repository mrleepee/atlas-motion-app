package dev.three2four.atlas;
import java.io.*; import java.nio.charset.StandardCharsets; import java.text.Normalizer; import java.util.*; import java.util.zip.GZIPInputStream;

/**
 * Built-in list of airports with scheduled flights, from OurAirports (public domain). Read from
 * res/raw/airports.bin, made by tools/mkairports.py. Plain Java and no network.
 */
final class Airports {
 static final class Airport{final String code,name,city,country;final double lat,lon;final int size; /* 0 large, 1 medium, 2 small */ private final String[] words;
  Airport(String code,double lat,double lon,int size,String country,String name,String city){this.code=code;this.lat=lat;this.lon=lon;this.size=size;this.country=country;this.name=name;this.city=city;words=norm(name+" "+city).split(" ");}
  String label(){return name+" ("+code+")";}
  public String toString(){return label()+" · "+(city.isEmpty()?"":city+", ")+country;}
  private boolean matches(String[] query){for(String q:query){boolean hit=norm(code).equals(q);for(int i=0;i<words.length&&!hit;i++)hit=words[i].startsWith(q);if(!hit)return false;}return true;}}

 /** Farthest a last or first fix may be from an airport's midpoint and still count as being there. Wide enough for
  *  the largest airports, but short of most city centres, so a drive between cities isn't taken for a flight. */
 static final double NEAR_M=6000;
 private static final double[] SIZE_PENALTY_M={0,1500,3000};
 final ArrayList<Airport> all=new ArrayList<>();

 static Airports read(InputStream raw)throws IOException{Airports a=new Airports();
  try(BufferedReader in=new BufferedReader(new InputStreamReader(new GZIPInputStream(raw),StandardCharsets.UTF_8))){
   for(String s;(s=in.readLine())!=null;){String[] f=s.split("\t",-1);if(f.length!=7)throw new IOException("Bad airport line");
    a.all.add(new Airport(f[0],Double.parseDouble(f[1]),Double.parseDouble(f[2]),Integer.parseInt(f[3]),f[4],f[5],f[6]));}}
  return a;}

 /** The likeliest airport within limitM, favouring bigger ones when several are close; null if none. */
 Airport near(double lat,double lon,double limitM){Airport best=null;double bestScore=Double.MAX_VALUE;double dLat=limitM/110000;
  for(Airport p:all){if(Math.abs(p.lat-lat)>dLat)continue;double m=Journeys.metres(lat,lon,p.lat,p.lon);if(m>limitM)continue;
   double score=m+SIZE_PENALTY_M[p.size];if(score<bestScore){bestScore=score;best=p;}}
  return best;}

 /** Matches a code, or the start of words in the name or city, ignoring accents. Exact codes first, then bigger airports. */
 List<Airport> search(String text,int limit){String q=norm(text);ArrayList<Airport> hits=new ArrayList<>();if(q.isEmpty())return hits;String[] parts=q.split(" ");
  for(Airport p:all)if(p.matches(parts))hits.add(p);
  hits.sort(Comparator.comparingInt((Airport p)->norm(p.code).equals(q)?-1:p.size).thenComparing(p->p.name));
  return hits.size()>limit?new ArrayList<>(hits.subList(0,limit)):hits;}

 static String norm(String s){return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim();}
}
