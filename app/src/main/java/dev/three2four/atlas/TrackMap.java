package dev.three2four.atlas;
import android.content.Context; import android.graphics.*; import android.view.*; import java.util.*; import org.json.*;

/**
 * Offline track map. Draws recorded GPS fixes to true scale (metres, north up) over the built-in
 * Natural Earth overview map. No tiles, no network. Consecutive good fixes in one motion burst are
 * joined into a line.
 */
final class TrackMap extends View {
 static final double MAX_ACC=50; static final long GAP_MS=120000; static final double M_PER_DEG=111320;
 static final class Fix{final long t;final double lat,lon,acc;final String session;
  Fix(long t,double lat,double lon,double acc,String session){this.t=t;this.lat=lat;this.lon=lon;this.acc=acc;this.session=session;}}

 final ArrayList<ArrayList<Fix>> segments=new ArrayList<>(); final ArrayList<Fix> poor=new ArrayList<>();
 final ArrayList<Journey> journeys=new ArrayList<>(); double distanceM; int goodCount; long first,last;
 private double lat0,lon0,kx=M_PER_DEG; private float minX,maxX,minY,maxY; private boolean hasData;
 private float scale=1,offX,offY; // pixels per metre; screen position of the origin
 private final float d;
 private final Paint bg=new Paint(),grid=new Paint(),line=new Paint(Paint.ANTI_ALIAS_FLAG),dot=new Paint(Paint.ANTI_ALIAS_FLAG),
  ring=new Paint(Paint.ANTI_ALIAS_FLAG),hollow=new Paint(Paint.ANTI_ALIAS_FLAG),text=new Paint(Paint.ANTI_ALIAS_FLAG),label=new Paint(Paint.ANTI_ALIAS_FLAG),
  halo=new Paint(Paint.ANTI_ALIAS_FLAG),mark=new Paint(Paint.ANTI_ALIAS_FLAG),trip=new Paint(Paint.ANTI_ALIAS_FLAG),tripEdge=new Paint(Paint.ANTI_ALIAS_FLAG),edge=new Paint(Paint.ANTI_ALIAS_FLAG),bar=new Paint(Paint.ANTI_ALIAS_FLAG),town=new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Paint[] base=new Paint[Basemap.CLASSES]; private final Path[] basePath=new Path[Basemap.CLASSES];
 private final Path path=new Path(),arrow=new Path(); private final ArrayList<RectF> taken=new ArrayList<>(); private final Rect tb=new Rect();
 private final ArrayList<Tag> tags=new ArrayList<>(); private int reserved; // airport codes, placed before town names
 private static final class Tag{final String code;final float px,py,tx,ty;Tag(String code,float px,float py,float tx,float ty){this.code=code;this.px=px;this.py=py;this.tx=tx;this.ty=ty;}}
 private final ScaleGestureDetector pinch; private final GestureDetector pan;

 TrackMap(Context c){super(c);d=getResources().getDisplayMetrics().density;
  bg.setColor(0xff132a2d);grid.setColor(0x22a7bfbb);grid.setStrokeWidth(1);
  line.setColor(0xff79decb);line.setStyle(Paint.Style.STROKE);line.setStrokeWidth(3*d);line.setStrokeJoin(Paint.Join.ROUND);line.setStrokeCap(Paint.Cap.ROUND);
  dot.setColor(0xff79decb);ring.setColor(0x1879decb);hollow.setColor(0x88a7bfbb);hollow.setStyle(Paint.Style.STROKE);hollow.setStrokeWidth(1.2f*d);
  text.setColor(0xffe6f4f1);text.setTextSize(12*d);edge.setColor(0xffe6f4f1);edge.setStyle(Paint.Style.STROKE);edge.setStrokeWidth(2*d);
  bar.setColor(0xffe6f4f1);bar.setStrokeWidth(2*d);mark.setColor(0xffe6f4f1);town.setColor(0xffcfdedb);
  label.setColor(0xffcfdedb);label.setTextSize(11*d);halo.set(label);halo.setColor(0xcc132a2d);halo.setStyle(Paint.Style.STROKE);halo.setStrokeWidth(3*d);
  trip.setStyle(Paint.Style.STROKE);trip.setStrokeWidth(2.4f*d);trip.setStrokeCap(Paint.Cap.ROUND);trip.setPathEffect(new DashPathEffect(new float[]{7*d,6*d},0));
  tripEdge.set(trip);tripEdge.setColor(0xcc132a2d);tripEdge.setStrokeWidth(5*d);
  int[] colour={0xff6f9a94,0xffb5916a,0x556f9a94,0xff3d7fa3,0xaa3d7fa3,0xffc9a25e,0x88a48a5c};float[] width={1.3f,1.1f,0.8f,1f,0.9f,1.4f,1f};
  for(int i=0;i<base.length;i++){Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setStyle(Paint.Style.STROKE);p.setColor(colour[i]);p.setStrokeWidth(width[i]*d);p.setStrokeJoin(Paint.Join.ROUND);base[i]=p;basePath[i]=new Path();}
  base[Basemap.BORDER].setPathEffect(new DashPathEffect(new float[]{5*d,3*d},0));
  setContentDescription("Map of recorded GPS fixes");
  pinch=new ScaleGestureDetector(c,new ScaleGestureDetector.SimpleOnScaleGestureListener(){public boolean onScale(ScaleGestureDetector g){
   float f=g.getScaleFactor(),next=Math.max(0.00002f,Math.min(60f,scale*f));f=next/scale;
   offX=g.getFocusX()-(g.getFocusX()-offX)*f;offY=g.getFocusY()-(g.getFocusY()-offY)*f;scale=next;invalidate();return true;}});
  pan=new GestureDetector(c,new GestureDetector.SimpleOnGestureListener(){
   public boolean onDown(MotionEvent e){return true;}
   public boolean onScroll(MotionEvent a,MotionEvent b,float dx,float dy){offX-=dx;offY-=dy;invalidate();return true;}
   public boolean onDoubleTap(MotionEvent e){fit();invalidate();return true;}});
  Basemap.load(c,this::postInvalidate);}

 /** Shows the fixes whose time falls in [from,to), and journeys that overlap it. Records may arrive in any order. */
 void show(List<JSONObject> records,List<Journey> trips,long from,long to){
  ArrayList<JSONObject> list=new ArrayList<>();for(JSONObject o:records){long t=o.optLong("timeMs");if(t>=from&&t<to)list.add(o);}
  list.sort((a,b)->Long.compare(a.optLong("timeMs"),b.optLong("timeMs")));
  segments.clear();poor.clear();journeys.clear();distanceM=0;goodCount=0;first=last=0;hasData=false;
  ArrayList<Fix> cur=null;Fix prev=null;
  for(JSONObject o:list){String k=o.optString("kind");
   if(!"fix".equals(k)){if(k.startsWith("session")||"motionStart".equals(k)||"motionEnd".equals(k)||"motionInterrupted".equals(k))cur=null;continue;}
   double lat=o.optDouble("lat"),lon=o.optDouble("lon");if(!Double.isFinite(lat)||!Double.isFinite(lon))continue;
   Fix f=new Fix(o.optLong("timeMs"),lat,lon,o.optDouble("accuracyM",999),o.optString("session"));
   if(first==0)first=f.t;last=f.t;
   if(!hasData)origin(lat,lon);
   if(!(f.acc<=MAX_ACC)){poor.add(f);continue;}
   if(cur==null||prev==null||f.t-prev.t>GAP_MS||!f.session.equals(prev.session)){cur=new ArrayList<>();segments.add(cur);}
   else distanceM+=metres(prev,f);
   cur.add(f);prev=f;goodCount++;}
  // Frame the good fixes; fall back to the poor ones when there is nothing better.
  boolean any=false;for(ArrayList<Fix> s:segments)for(Fix f:s)any=include(f,any);
  if(!any)for(Fix f:poor)any=include(f,any);
  for(Journey j:trips){if(j.arriveMs<from||j.departMs>=to)continue;if(!hasData)origin(j.lat1,j.lon1);journeys.add(j);for(int i=0;i<j.path.length;i+=2)any=include(j.path[i],j.path[i+1],any);}
  if(!any){minX=maxX=minY=maxY=0;}
  fit();
  setContentDescription(goodCount==0?"Map: no GPS fixes in this period":"Map of "+goodCount+" GPS fixes, "+Math.round(distanceM)+" metres");
  invalidate();}

 private void origin(double lat,double lon){lat0=lat;lon0=lon;kx=M_PER_DEG*Math.cos(Math.toRadians(lat0));hasData=true;}
 private boolean include(Fix f,boolean any){return include(f.lat,f.lon,any);}
 private boolean include(double lat,double lon,boolean any){float x=x(lon),y=y(lat);
  if(!any){minX=maxX=x;minY=maxY=y;}else{minX=Math.min(minX,x);maxX=Math.max(maxX,x);minY=Math.min(minY,y);maxY=Math.max(maxY,y);}return true;}
 static double metres(Fix a,Fix b){double p1=Math.toRadians(a.lat),p2=Math.toRadians(b.lat),dp=p2-p1,dl=Math.toRadians(b.lon-a.lon);
  double h=Math.sin(dp/2)*Math.sin(dp/2)+Math.cos(p1)*Math.cos(p2)*Math.sin(dl/2)*Math.sin(dl/2);return 2*6371008.8*Math.asin(Math.min(1,Math.sqrt(h)));}
 private float x(double lon){return (float)((((lon-lon0+540)%360)-180)*kx);}
 private float y(double lat){return (float)((lat-lat0)*M_PER_DEG);}
 private float sx(double lon){return offX+x(lon)*scale;}
 private float sy(double lat){return offY-y(lat)*scale;}

 void fit(){int w=getWidth(),h=getHeight();if(w==0||h==0)return;float pad=28*d;
  float spanX=Math.max(300,maxX-minX),spanY=Math.max(300,maxY-minY);
  scale=Math.min((w-2*pad)/spanX,(h-2*pad)/spanY);
  offX=w/2f-(minX+maxX)/2f*scale;offY=h/2f+(minY+maxY)/2f*scale;}
 protected void onSizeChanged(int w,int h,int ow,int oh){super.onSizeChanged(w,h,ow,oh);fit();}

 public boolean onTouchEvent(MotionEvent e){
  if(e.getActionMasked()==MotionEvent.ACTION_DOWN&&getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
  pinch.onTouchEvent(e);if(!pinch.isInProgress())pan.onTouchEvent(e);
  if((e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL)&&getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
  return true;}

 /** 1, 2 or 5 times a power of ten, closest to the wanted length. */
 static double niceStep(double want){double p=Math.pow(10,Math.floor(Math.log10(want))),m=want/p;return (m<1.5?1:m<3.5?2:m<7.5?5:10)*p;}
 static String length(double m){return m>=1000?(m%1000==0?String.valueOf((long)(m/1000)):String.format(Locale.US,"%.1f",m/1000))+" km":Math.round(m)+" m";}

 /** Which base layers to draw at this many metres per pixel. */
 private static boolean visible(int cls,float mpp){
  switch(cls){case Basemap.STATE:return mpp<3000;case Basemap.RIVER:return mpp<1500;case Basemap.ROAD:return mpp<2500;case Basemap.MINOR_ROAD:return mpp<600;default:return true;}}

 private void drawBase(Canvas c,Basemap b,int w,int h){
  float mpp=1/scale;
  // Visible area in degrees x 10^4, with a margin.
  double lonA=lon0+(-offX/scale)/kx,lonB=lon0+((w-offX)/scale)/kx,latA=lat0+((offY-h)/scale)/M_PER_DEG,latB=lat0+(offY/scale)/M_PER_DEG;
  double mlon=(lonB-lonA)*0.1,mlat=(latB-latA)*0.1;
  long qLonA=(long)Math.floor((lonA-mlon)*1e4),qLonB=(long)Math.ceil((lonB+mlon)*1e4),qLatA=(long)Math.floor((latA-mlat)*1e4),qLatB=(long)Math.ceil((latB+mlat)*1e4);
  boolean wraps=lonB-lonA>=300;
  for(Path p:basePath)p.reset();
  float skip=1.5f*d;
  for(int i=0;i<b.pts.length;i++){int cls=b.cls[i];if(!visible(cls,mpp))continue;int[] bx=b.box[i];
   if(bx[2]<qLatA||bx[0]>qLatB)continue;if(!wraps&&(bx[3]<qLonA||bx[1]>qLonB))continue;
   int[] p=b.pts[i];Path out=basePath[cls];float lx=0,ly=0;int n=p.length/2;
   for(int j=0;j<n;j++){float px=sx(p[2*j+1]/1e4),py=sy(p[2*j]/1e4);
    if(j==0){out.moveTo(px,py);lx=px;ly=py;continue;}
    if(j<n-1&&Math.abs(px-lx)<skip&&Math.abs(py-ly)<skip)continue;
    if(Math.abs(px-lx)>w*4)out.moveTo(px,py);else out.lineTo(px,py); // no line across the date line
    lx=px;ly=py;}}
  int[] order={Basemap.STATE,Basemap.RIVER,Basemap.LAKE,Basemap.MINOR_ROAD,Basemap.ROAD,Basemap.BORDER,Basemap.COAST};
  for(int cls:order)c.drawPath(basePath[cls],base[cls]);
  // Town names: bigger places first, skipping any label that would overlap one already drawn.
  int maxRank=mpp>20000?0:mpp>8000?2:mpp>3000?4:mpp>1200?6:mpp>400?8:11;int shown=0;
  for(int i=0;i<b.names.length&&shown<60;i++){if(b.rank[i]>maxRank)break;
   float px=sx(b.plon[i]/1e4),py=sy(b.plat[i]/1e4);if(px<0||py<0||px>w||py>h)continue;
   String s=b.names[i];label.getTextBounds(s,0,s.length(),tb);RectF r=new RectF(px+4*d,py-tb.height()-2*d,px+6*d+tb.width(),py+3*d);
   float tx=px+5*d;
   if(clash(r,0,reserved)){ // an airport code is in the way: write the name on the other side of the dot
    r.offset(-10*d-tb.width(),0);tx-=10*d+tb.width();if(r.left<0||covered(px,py))continue;}
   if(clash(r,0,taken.size()))continue;
   taken.add(r);c.drawCircle(px,py,2*d,town);c.drawText(s,tx,py,halo);c.drawText(s,tx,py,label);shown++;}}
 private boolean clash(RectF r,int from,int to){for(int i=from;i<to;i++)if(RectF.intersects(taken.get(i),r))return true;return false;}
 private boolean covered(float x,float y){for(int i=0;i<reserved;i++)if(taken.get(i).contains(x,y))return true;return false;}

 /** Picks a free spot around each airport for its code, and keeps town names out of it. */
 private void placeCodes(int w,int h){taken.clear();tags.clear();
  for(Journey j:journeys)if(Journey.FLIGHT.equals(j.mode)){placeCode(j.lat1,j.lon1,j.fromCode,w,h);placeCode(j.lat2,j.lon2,j.toCode,w,h);}
  reserved=taken.size();}
 private void placeCode(double lat,double lon,String code,int w,int h){float px=sx(lon),py=sy(lat);if(px<0||py<0||px>w||py>h)return;
  for(Tag t:tags)if(t.code.equals(code))return;
  label.getTextBounds(code,0,code.length(),tb);float wide=tb.width(),high=tb.height();
  for(int i=0;i<4;i++){float tx=i<2?px+6*d:px-6*d-wide,ty=i%2==0?py+13*d:py-6*d;RectF r=new RectF(tx-2*d,ty-high-2*d,tx+wide+2*d,ty+3*d);
   if(r.left<0||r.top<0||r.right>w||r.bottom>h||clash(r,0,taken.size()))continue;
   taken.add(r);taken.add(new RectF(px-4*d,py-4*d,px+4*d,py+4*d));tags.add(new Tag(code,px,py,tx,ty));return;}
  tags.add(new Tag("",px,py,px,py));} // no room for the code: the dot alone

 protected void onDraw(Canvas c){int w=getWidth(),h=getHeight();c.drawRect(0,0,w,h,bg);
  if(!hasData){text.setTextSize(14*d);text.setColor(0xffa7bfbb);c.drawText("No GPS fixes in this period",16*d,h/2f,text);text.setTextSize(12*d);text.setColor(0xffe6f4f1);return;}
  double step=niceStep(90*d/scale);float g=(float)(step*scale);
  placeCodes(w,h);Basemap b=Basemap.get();
  if(b!=null)drawBase(c,b,w,h);
  else if(g>6){float gx=((offX%g)+g)%g,gy=((offY%g)+g)%g;for(float v=gx;v<w;v+=g)c.drawLine(v,0,v,h,grid);for(float v=gy;v<h;v+=g)c.drawLine(0,v,w,v,grid);}
  for(Journey j:journeys)drawJourney(c,j);
  mark.setColor(0xffd9b3ff);for(Tag t:tags){c.drawCircle(t.px,t.py,3.5f*d,mark);c.drawText(t.code,t.tx,t.ty,halo);c.drawText(t.code,t.tx,t.ty,label);}mark.setColor(0xffe6f4f1);
  for(Fix f:poor)c.drawCircle(sx(f.lon),sy(f.lat),3*d,hollow);
  boolean many=goodCount>3000;
  if(!many)for(ArrayList<Fix> s:segments)for(Fix f:s){float r=(float)(f.acc*scale);if(r>4*d&&r<Math.max(w,h))c.drawCircle(sx(f.lon),sy(f.lat),r,ring);}
  path.reset();
  for(ArrayList<Fix> s:segments){boolean startSeg=true;for(Fix f:s){float px=sx(f.lon),py=sy(f.lat);if(startSeg){path.moveTo(px,py);startSeg=false;}else path.lineTo(px,py);}}
  c.drawPath(path,line);
  if(!many)for(ArrayList<Fix> s:segments)for(Fix f:s)c.drawCircle(sx(f.lon),sy(f.lat),2.2f*d,dot);
  else for(ArrayList<Fix> s:segments)if(s.size()==1){Fix f=s.get(0);c.drawCircle(sx(f.lon),sy(f.lat),2.2f*d,dot);}
  Fix start=null,end=null;for(ArrayList<Fix> s:segments){if(start==null)start=s.get(0);end=s.get(s.size()-1);}
  if(start!=null){marker(c,start,0xff6fd36f);marker(c,end,0xffffca84);}
  // Scale bar, bottom left.
  float bx=14*d,by=h-14*d;c.drawLine(bx,by,bx+g,by,bar);c.drawLine(bx,by-5*d,bx,by,bar);c.drawLine(bx+g,by-5*d,bx+g,by,bar);
  c.drawText(length(step),bx,by-8*d,text);
  // North arrow, top right.
  float nx=w-20*d,ny=16*d;arrow.reset();arrow.moveTo(nx,ny);arrow.lineTo(nx-6*d,ny+14*d);arrow.lineTo(nx+6*d,ny+14*d);arrow.close();c.drawPath(arrow,mark);
  text.setTextAlign(Paint.Align.CENTER);c.drawText("N",nx,ny+28*d,text);text.setTextAlign(Paint.Align.LEFT);
  if(b!=null){label.setTextSize(9*d);label.setTextAlign(Paint.Align.RIGHT);c.drawText("Natural Earth",w-6*d,h-6*d,label);label.setTextAlign(Paint.Align.LEFT);label.setTextSize(11*d);}}
 /** Dashed, because it is an estimate: a great circle between airports for a flight, a straight line for the rest. */
 private void drawJourney(Canvas c,Journey j){trip.setColor(Journey.FLIGHT.equals(j.mode)?0xffd9b3ff:0xffff7f9f);double[] p=j.path;path.reset();float lx=0;
  for(int i=0;i<p.length;i+=2){float px=sx(p[i+1]),py=sy(p[i]);if(i==0||Math.abs(px-lx)>180*kx*scale)path.moveTo(px,py);else path.lineTo(px,py);lx=px;} // no line across the date line
  c.drawPath(path,tripEdge);c.drawPath(path,trip);}
 private void marker(Canvas c,Fix f,int color){mark.setColor(color);float px=sx(f.lon),py=sy(f.lat);c.drawCircle(px,py,6*d,mark);c.drawCircle(px,py,6*d,edge);mark.setColor(0xffe6f4f1);}
}
