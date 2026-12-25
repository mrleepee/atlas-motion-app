package dev.three2four.atlas;
import android.content.Context; import java.io.*; import java.util.zip.GZIPInputStream;

/**
 * Built-in overview map from Natural Earth 1:10m (public domain): coastlines, country and
 * province borders, lakes, rivers, main roads and towns. Read from res/raw/basemap.bin, made by
 * tools/mkbase.py. Coordinates are degrees x 10^4, stored as zigzag varint deltas. No network.
 */
final class Basemap {
 static final int COAST=0,BORDER=1,STATE=2,LAKE=3,RIVER=4,ROAD=5,MINOR_ROAD=6,CLASSES=7;
 final int[] cls; final int[][] pts; /** lat,lon pairs */ final int[][] box; /** minLat,minLon,maxLat,maxLon */
 final String[] names; final int[] rank,plat,plon;
 private static volatile Basemap loaded; private static boolean started;

 static Basemap get(){return loaded;}
 /** Loads once in the background, then runs done on the calling thread's looper owner via the given view. */
 static synchronized void load(Context c,Runnable done){
  if(loaded!=null){done.run();return;} if(started)return; started=true;
  final Context app=c.getApplicationContext();
  new Thread(()->{try(InputStream in=app.getResources().openRawResource(R.raw.basemap)){loaded=read(in);}catch(Exception e){/* the track still draws without a base map */}
   done.run();},"atlas-basemap").start();}

 private Basemap(int[] cls,int[][] pts,int[][] box,String[] names,int[] rank,int[] plat,int[] plon){
  this.cls=cls;this.pts=pts;this.box=box;this.names=names;this.rank=rank;this.plat=plat;this.plon=plon;}

 static Basemap read(InputStream raw)throws IOException{
  DataInputStream in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw,1<<16),1<<16));
  byte[] magic=new byte[4];in.readFully(magic);if(magic[0]!='A'||magic[1]!='T'||magic[2]!='B'||magic[3]!='M'||in.readUnsignedByte()!=1)throw new IOException("Not a base map");
  int layers=(int)uv(in);int[][] lineCls=new int[layers][];int[][][] linePts=new int[layers][][];int total=0;
  for(int l=0;l<layers;l++){int c=in.readUnsignedByte();int n=(int)uv(in);int[][] ls=new int[n][];
   for(int i=0;i<n;i++){int m=(int)uv(in);int[] p=new int[m*2];int y=0,x=0;for(int j=0;j<m;j++){y+=zz(uv(in));x+=zz(uv(in));p[2*j]=y;p[2*j+1]=x;}ls[i]=p;}
   lineCls[l]=new int[]{c};linePts[l]=ls;total+=n;}
  int[] cls=new int[total];int[][] pts=new int[total][];int[][] box=new int[total][];int k=0;
  for(int l=0;l<layers;l++)for(int[] p:linePts[l]){cls[k]=lineCls[l][0];pts[k]=p;
   int a=Integer.MAX_VALUE,b=Integer.MAX_VALUE,cc=Integer.MIN_VALUE,d=Integer.MIN_VALUE;
   for(int j=0;j<p.length;j+=2){a=Math.min(a,p[j]);b=Math.min(b,p[j+1]);cc=Math.max(cc,p[j]);d=Math.max(d,p[j+1]);}
   box[k++]=new int[]{a,b,cc,d};}
  int np=(int)uv(in);String[] names=new String[np];int[] rank=new int[np],plat=new int[np],plon=new int[np];
  for(int i=0;i<np;i++){rank[i]=in.readUnsignedByte();byte[] nb=new byte[(int)uv(in)];in.readFully(nb);names[i]=new String(nb,java.nio.charset.StandardCharsets.UTF_8);plat[i]=zz(uv(in));plon[i]=zz(uv(in));}
  return new Basemap(cls,pts,box,names,rank,plat,plon);}
 /** The closest mapped town within 100 km, or null. */
 String nearestTown(double lat,double lon){String best=null;double limit=100000;
  for(int i=0;i<names.length;i++){if(Math.abs(plat[i]/1e4-lat)>1)continue;double m=Journeys.metres(lat,lon,plat[i]/1e4,plon[i]/1e4);if(m<limit){limit=m;best=names[i];}}
  return best;}
 private static long uv(DataInputStream in)throws IOException{long v=0;int s=0;while(true){int b=in.readUnsignedByte();v|=(long)(b&0x7f)<<s;if((b&0x80)==0)return v;s+=7;}}
 private static int zz(long v){return (int)((v>>>1)^-(v&1));}
}
