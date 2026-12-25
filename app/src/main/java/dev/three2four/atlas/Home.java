package dev.three2four.atlas;
import android.app.*; import android.Manifest; import android.content.*; import android.content.pm.*; import android.graphics.*; import android.net.Uri; import android.os.*; import android.text.InputType; import android.view.*; import android.widget.*;
import java.util.*; import java.text.DateFormat; import java.io.*; import java.util.concurrent.*; import org.json.*;
public final class Home extends Activity {
 static final int EXPORT=41,PERMS=42; LinearLayout shell;TextView state,summary,rows,mapInfo;TrackMap map;JourneyPanel journeys;static volatile Airports airports;final Button[] ranges=new Button[5];int range;volatile int mapRequest;
 static final String[] RANGE_NAMES={"Today","Week","Month","Year","All"};
 /** Fixes and session markers already decrypted, kept for this process so long periods stay quick. */
 static final ArrayList<JSONObject> mapCache=new ArrayList<>(); static long mapCacheId; Button start,stop;char[] exportPass;boolean resumed,busy,loading; long seen=-1,nextLoad;
 final Handler ui=new Handler(Looper.getMainLooper());final ExecutorService io=Executors.newSingleThreadExecutor();
 int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);} final int ink=0xffe6f4f1,soft=0xffa7bfbb,teal=0xff79decb,base=0xff0f2022;
 TextView txt(String s,int size,int color){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setPadding(0,dp(5),0,dp(5));shell.addView(v);return v;}
 void line(String s){txt(s,13,soft);} Button action(String s,Runnable r){Button b=new Button(this);b.setAllCaps(false);b.setText(s);shell.addView(b);b.setOnClickListener(v->r.run());return b;}
 public void onCreate(Bundle b){super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);Recorder.channel(this);
 ScrollView sv=new ScrollView(this);sv.setBackgroundColor(base);shell=new LinearLayout(this);shell.setOrientation(1);int m=dp(18);shell.setPadding(m,m,m,m);sv.addView(shell);setContentView(sv);
 sv.setOnApplyWindowInsetsListener((v,in)->{android.graphics.Insets z=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(z.left,z.top,z.right,z.bottom);return in;});
 txt("FIELD JOURNAL   /   DEVICE ONLY",12,teal);txt("Atlas Motion",34,ink);line("Track movement on your own phone. GPS wakes for motion bursts, not continuously. It can miss brief movement, poor satellite fixes, or periods after a force-stop.");
 state=txt("Stopped",18,teal);start=action("Start a visible recording session",()->new AlertDialog.Builder(this).setTitle("Record this phone’s movements?").setMessage("Location fixes and motion summaries stay encrypted in this app. Swipe the recording notification away or tap Stop to end the session. Recording continues with the screen off but stops on reboot or force-stop.").setNegativeButton("Cancel",null).setPositiveButton("Start",(d,w)->startNow()).show());
 stop=action("Stop recording",()->{Recorder r=Recorder.active;if(r!=null)r.finish("Stopped: in-app Stop.");refresh();});summary=txt("Recent history",19,ink);LinearLayout days=new LinearLayout(this);days.setOrientation(LinearLayout.HORIZONTAL);
 for(int k=0;k<ranges.length;k++){final int r=k;Button bt=new Button(this);bt.setText(RANGE_NAMES[k]);bt.setAllCaps(false);bt.setTextSize(13);bt.setPadding(0,0,0,0);bt.setMinWidth(0);bt.setMinimumWidth(0);
  bt.setOnClickListener(v->{range=r;loadMap();});ranges[k]=bt;days.addView(bt,new LinearLayout.LayoutParams(0,-2,1));}
 shell.addView(days);
 map=new TrackMap(this);shell.addView(map,new LinearLayout.LayoutParams(-1,dp(360)));mapInfo=txt("",14,ink);
 journeys=new JourneyPanel(this,new JourneyPanel.Actions(){
  public void save(Journey j){change(()->Journal.get(Home.this).add(j.json()));}
  public void dismiss(Journeys.Gap g){change(()->Journal.get(Home.this).add(Journey.dismissed(g)));}
  public void remove(Journey j){change(()->{synchronized(mapCache){long top=Journal.get(Home.this).remove(j.row);mapCache.removeIf(o->o.optLong("_id")==j.row);mapCacheId=Math.min(mapCacheId,top);}});}});
 shell.addView(journeys);
 line("Map drawn on this phone from your GPS fixes, true to scale, north up, over a built-in overview map (Natural Earth: coast, borders, main roads, towns). No Internet. Pinch to zoom, drag to move, double-tap to fit. Green = first fix, amber = last. Grey rings = fixes less accurate than ±50 m (not joined). Curved dashes = flights, straight dashes = other journeys you confirmed; both are estimates, not recorded GPS.");action("Refresh history",()->load());rows=txt("",14,soft);
 line("History is kept on this phone until you delete it. Export to keep a copy elsewhere.");
 action("Export encrypted archive…",()->exportAsk());action("Delete all local history…",()->eraseAsk());}
 void startNow(){if(!Recorder.ready(this)){
 if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=0||checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=0){requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.POST_NOTIFICATIONS},PERMS);return;}
 toast("Enable GPS and allow the recording notification, then tap Start.");return;}
 try{startForegroundService(new Intent(this,Recorder.class).setAction(Recorder.START));}catch(RuntimeException e){toast("Start blocked by Android. Keep Atlas visible and try again.");}}
 public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==PERMS)toast(Recorder.ready(this)?"Ready. Tap Start when you want to record.":"Recording requires precise location, GPS and visible notifications.");}
 protected void onResume(){super.onResume();resumed=true;refresh();load();}protected void onPause(){super.onPause();resumed=false;ui.removeCallbacks(ticker);}
 void refresh(){long now=SystemClock.elapsedRealtime();if(resumed&&!loading&&now>=nextLoad&&seen!=Recorder.revision){seen=Recorder.revision;nextLoad=now+3000;load();}state.setText(Recorder.status);start.setEnabled(!Recorder.running&&!busy);stop.setEnabled(Recorder.running);ui.removeCallbacks(ticker);if(resumed)ui.postDelayed(ticker,1000);} final Runnable ticker=()->refresh();
 void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
 void load(){if(loading)return;loading=true;io.execute(()->{try{Journal j=Journal.get(this);ArrayList<JSONObject> rec=j.latest(150);long n=j.count();StringBuilder s=new StringBuilder();DateFormat date=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.MEDIUM);
 JSONObject newest=j.latestRecorded();if(!Recorder.running&&newest!=null&&!"sessionEnd".equals(newest.optString("kind")))s.append("Last session has no end marker (interruption or older preview). End time unknown.\n");
 int k=0;for(JSONObject x:rec){if(k++>=12)break;s.append(date.format(new Date(x.optLong("timeMs")))).append("   ").append(x.optString("kind"));if(x.has("noGpsFix"))s.append(x.optBoolean("noGpsFix")?" • no GPS fix":" • GPS fix acquired");if(Journey.KIND.equals(x.optString("kind")))s.append(" • ").append(Journey.of(x).title());if(x.has("reason"))s.append(" • ").append(x.optString("reason"));if(x.has("lat"))s.append(String.format(Locale.US,"  %.5f, %.5f",x.getDouble("lat"),x.getDouble("lon"))).append(x.has("accuracyM")?" ±"+Math.round(x.getDouble("accuracyM"))+" m":"");s.append("\n");}
 runOnUiThread(()->{loading=false;if(!isDestroyed()){summary.setText(n+" encrypted records");rows.setText(n==0?"Your history is empty.":s.toString());loadMap();}});}catch(Exception e){runOnUiThread(()->{loading=false;if(!isDestroyed())rows.setText("History unavailable: could not read or authenticate an entry.");});}});}
 interface Change{void run()throws Exception;}
 void change(Change c){io.execute(()->{try{c.run();runOnUiThread(()->{if(!isDestroyed())load();});}catch(Exception e){runOnUiThread(()->toast("Could not save that change."));}});}
 void loadMap(){final int req=++mapRequest;final int r=range;
 for(int k=0;k<ranges.length;k++){ranges[k].setTextColor(k==r?base:ink);ranges[k].getBackground().mutate().setTint(k==r?teal:0xff24474b);}
 long now=System.currentTimeMillis();Calendar cal=Calendar.getInstance();cal.set(Calendar.HOUR_OF_DAY,0);cal.set(Calendar.MINUTE,0);cal.set(Calendar.SECOND,0);cal.set(Calendar.MILLISECOND,0);
 final long from=r==0?cal.getTimeInMillis():r==1?now-7*Journal.DAY:r==2?now-30*Journal.DAY:r==3?now-365*Journal.DAY:0;final long to=Long.MAX_VALUE;
 if(mapCacheId==0)mapInfo.setText("Loading history…");
 io.execute(()->{try{if(airports==null)try(InputStream in=getResources().openRawResource(R.raw.airports)){airports=Airports.read(in);}
  ArrayList<JSONObject> snap;synchronized(mapCache){ArrayList<JSONObject> added=Journal.get(this).after(mapCacheId);for(JSONObject o:added){mapCacheId=Math.max(mapCacheId,o.optLong("_id"));String k=o.optString("kind");
    if("fix".equals(k)||Journey.about(k)||k.startsWith("session")||(k.startsWith("motion")&&!"motionSample".equals(k)))mapCache.add(o);}
   snap=new ArrayList<>(mapCache);}
  Journey.Summary trips=Journey.summarise(snap,airports);
  runOnUiThread(()->{if(isDestroyed()||req!=mapRequest)return;map.show(snap,trips.journeys,from,to);journeys.show(trips,airports,from);
   DateFormat t=r==0?DateFormat.getTimeInstance(DateFormat.SHORT):DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT);
   int flights=0;double flown=0;for(Journey x:map.journeys)if(Journey.FLIGHT.equals(x.mode)){flights++;flown+=x.metres;}
   String air=flights==0?"":" • "+flights+(flights==1?" flight, about ":" flights, about ")+JourneyPanel.distance(flown);
   mapInfo.setText((map.goodCount==0?(map.poor.isEmpty()?"No GPS fixes in this period.":map.poor.size()+" rough fixes only (worse than ±50 m).")
    :map.goodCount+" GPS fixes • "+TrackMap.length(Math.round(map.distanceM/10.0)*10.0)+" moved • "+t.format(new Date(map.first))+" – "+t.format(new Date(map.last))+(map.poor.isEmpty()?"":" • "+map.poor.size()+" rough"))+air);});
 }catch(Exception e){runOnUiThread(()->{if(!isDestroyed()&&req==mapRequest)mapInfo.setText("Map unavailable: could not read history.");});}});}
 void eraseAsk(){if(Recorder.running||busy){toast("Stop recording and finish any export first.");return;}new AlertDialog.Builder(this).setTitle("Permanently erase local history?").setMessage("This deletes the encryption key and all records on this phone. Previously exported copies are unaffected.").setNegativeButton("Cancel",null).setPositiveButton("Erase",(d,w)->{busy=true;refresh();io.execute(()->{try{Journal.get(this).erase();synchronized(mapCache){mapCache.clear();mapCacheId=0;}runOnUiThread(()->{busy=false;if(!isDestroyed()){refresh();load();}});}catch(Exception e){runOnUiThread(()->{busy=false;toast("Deletion could not be completed.");});}});}).show();}
 void exportAsk(){if(Recorder.running||busy){toast("Stop recording first, then export.");return;}EditText input=new EditText(this);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);input.setHint("At least 12 characters");
 new AlertDialog.Builder(this).setTitle("Encrypt this archive").setMessage("Choose a strong, unique passphrase. It cannot be recovered. The destination receives only encrypted bytes.").setView(input).setNegativeButton("Cancel",null).setPositiveButton("Choose file",(d,w)->{if(input.length()<12){toast("Choose at least 12 characters.");return;}exportPass=new char[input.length()];input.getText().getChars(0,input.length(),exportPass,0);input.getText().clear();Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_LOCAL_ONLY,true).putExtra(Intent.EXTRA_TITLE,"AtlasMotion-"+System.currentTimeMillis()+".atlas");try{startActivityForResult(i,EXPORT);}catch(ActivityNotFoundException e){wipe();toast("No file picker installed.");}}).show();}
 void wipe(){if(exportPass!=null){Arrays.fill(exportPass,'\0');exportPass=null;}}
 protected void onActivityResult(int r,int code,Intent d){super.onActivityResult(r,code,d);if(r!=EXPORT)return;if(code!=RESULT_OK||d==null||d.getData()==null||exportPass==null){wipe();if(code==RESULT_OK)toast("Export canceled. Please try again.");return;}final Uri uri=d.getData();final char[] pass=exportPass;exportPass=null;busy=true;refresh();io.execute(()->{String msg="Encrypted archive saved.";try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException();Journal.get(this).export(out,pass);}catch(Exception ex){msg="Export failed; delete any incomplete destination file.";}finally{Arrays.fill(pass,'\0');}String result=msg;runOnUiThread(()->{busy=false;if(!isDestroyed()){toast(result);refresh();}});});}
 protected void onDestroy(){wipe();io.shutdown();super.onDestroy();}
}
