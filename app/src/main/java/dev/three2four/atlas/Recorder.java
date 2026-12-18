package dev.three2four.atlas;
import android.Manifest; import android.app.*; import android.content.*; import android.content.pm.*; import android.hardware.*; import android.location.*; import android.os.*; import java.util.UUID; import org.json.*;
public final class Recorder extends Service implements SensorEventListener,LocationListener {
 static final String CHANNEL="recording",STOP="stop";
 static volatile String status="Stopped"; static volatile boolean running=false;
 static void channel(Context c){NotificationManager nm=c.getSystemService(NotificationManager.class);NotificationChannel ch=new NotificationChannel(CHANNEL,"Visible recording",NotificationManager.IMPORTANCE_LOW);ch.setShowBadge(false);nm.createNotificationChannel(ch);}
 static boolean ready(Context c){NotificationManager nm=c.getSystemService(NotificationManager.class);NotificationChannel ch=nm.getNotificationChannel(CHANNEL);
 return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED && nm.areNotificationsEnabled() && ch!=null && ch.getImportance()!=NotificationManager.IMPORTANCE_NONE && c.getSystemService(LocationManager.class).isProviderEnabled(LocationManager.GPS_PROVIDER);}
 HandlerThread thread; Handler h; SensorManager sm; LocationManager lm; Sensor trigger,acc; boolean linear,wake,monitoringAcc,armed,gps=false,motionWithoutFix;volatile boolean closed; MotionGate gate=new MotionGate();
 long lastSample=-12000,lastFixNs=-1,sessionStartNs,lastExpire, burstStart; double peak; float lastX,lastY,lastZ; String run=UUID.randomUUID().toString();
 public IBinder onBind(Intent i){return null;}
 public void onCreate(){super.onCreate();channel(this);sm=getSystemService(SensorManager.class);lm=getSystemService(LocationManager.class);thread=new HandlerThread("atlas-events");thread.start();h=new Handler(thread.getLooper());}
 // No PendingIntent ever starts the recorder. Control actions target just this in-memory session.
 static final String START="dev.three2four.atlas.START",DISMISS="dev.three2four.atlas.DISMISS";
 static final int NOTICE=17;
 static volatile Recorder active;
 static volatile long revision;
 private volatile String terminalReason="Session ended";
 PendingIntent control(String action,int request){
   Intent i=new Intent(this,RecordingControl.class).setAction(action)
       .setData(android.net.Uri.parse("atlas-local://session/"+run));
   return PendingIntent.getBroadcast(this,request,i,PendingIntent.FLAG_IMMUTABLE);
 }
 Notification note(){PendingIntent ui=PendingIntent.getActivity(this,0,new Intent(this,Home.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
 return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentTitle("Atlas Motion • recording enabled")
 .setContentText("Swipe away or tap Stop to end this session.").setContentIntent(ui)
 .setDeleteIntent(control(DISMISS,2)).setOngoing(false).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_SECRET)
 .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
 .addAction(new Notification.Action.Builder(null,"Stop",control(STOP,1)).build()).build();}
 boolean noticePresent(){
   try{if(!ready(this))return false;
   for(android.service.notification.StatusBarNotification n:getSystemService(NotificationManager.class).getActiveNotifications())
    if(n.getId()==NOTICE&&n.getNotification().getChannelId().equals(CHANNEL))return true;
   }catch(RuntimeException ignored){}return false;
 }
 boolean visibleOrStop(){if(closed)return false;if(noticePresent())return true;finish("Stopped: recording notice or permission lost.");return false;}
 public int onStartCommand(Intent i,int flags,int id){
   if(i==null||!START.equals(i.getAction())){finish("Stopped: no explicit start.");return START_NOT_STICKY;}
   if(closed||running)return START_NOT_STICKY;
   try{if(!ready(this)){finish("Stopped: allow notifications, precise location, and GPS.");return START_NOT_STICKY;}
   active=this;running=true;status="Waiting for recording notice…";
   startForeground(NOTICE,note(),ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
   sessionStartNs=SystemClock.elapsedRealtimeNanos();h.post(awaitNotice);
   }catch(RuntimeException x){finish("Stopped: system denied recording.");}return START_NOT_STICKY;}
 final Runnable awaitNotice=new Runnable(){public void run(){try{
   if(closed)return;
   if(!noticePresent()){
     if(SystemClock.elapsedRealtimeNanos()-sessionStartNs>5000000000L)finish("Stopped: recording notice not confirmed.");
     else h.postDelayed(this,150);return;}
   Journal.get(Recorder.this).expire();lastExpire=SystemClock.elapsedRealtime();
   trigger=sm.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION);acc=sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);linear=acc!=null;if(acc==null)acc=sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
   if(trigger!=null)armed=sm.requestTriggerSensor(tl,trigger);wake=armed;
   if(!armed&&!startAcc()){finish("Stopped: no usable motion sensor.");return;}
   idleStatus();save(record("sessionStart").put("idleDetector",wake?"significantMotion":"accelerometer"));h.post(tick);
 }catch(Exception x){finish("Stopped: sensor or storage error.");}}};
 synchronized void finish(String msg){if(closed)return;closed=true;terminalReason=msg;status=msg;running=false;
   stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
 // The system notification stays static; never resurrect a swiped-away notice.
 void update(String s){if(!closed)status=s;}
 void idleStatus(){update(wake?"Armed • GPS idle":"Armed • fallback sensor (sleep gaps possible)");}
 boolean startAcc(){if(acc!=null&&!monitoringAcc){monitoringAcc=sm.registerListener(this,acc,200000,1000000,h);}return monitoringAcc;}
 void stopAcc(){if(monitoringAcc){sm.unregisterListener(this);monitoringAcc=false;}}
 final TriggerEventListener tl=new TriggerEventListener(){public void onTrigger(TriggerEvent e){if(!closed)h.post(()->{if(closed)return;armed=false;begin("significantMotion");});}};
 void begin(String why){if(closed||(!gps&&!visibleOrStop()))return;long t=SystemClock.elapsedRealtime();gate.trigger(t);
 if(!gps){try{burstStart=t;motionWithoutFix=true;peak=0;lastSample=t-12000;lastX=lastY=lastZ=0;gps=true;
 lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,10000L,0f,this,h.getLooper());
 startAcc();update("Moving • requesting GPS");save(record("motionStart").put("detector",why));
 }catch(Exception e){finish("Stopped: could not start a motion burst.");}}}
 JSONObject record(String kind)throws JSONException{return new JSONObject().put("schema",1).put("kind",kind).put("session",run).put("timeMs",System.currentTimeMillis()).put("elapsedNs",SystemClock.elapsedRealtimeNanos());}
 synchronized void save(JSONObject o)throws Exception{if(visibleOrStop()){Journal.get(this).add(o);revision++;}}
 final Runnable tick=new Runnable(){public void run(){if(closed)return;try{
 long now=SystemClock.elapsedRealtime(); if(!visibleOrStop())return;
 if(now-lastExpire>3600000){Journal.get(Recorder.this).expire();lastExpire=now;}
 if(gps&&!gate.active(now)){lm.removeUpdates(Recorder.this);gps=false;save(record("motionEnd").put("noGpsFix",motionWithoutFix).put("durationMs",now-burstStart));
 if(wake&&!armed){armed=sm.requestTriggerSensor(tl,trigger);wake=armed;}if(wake)stopAcc();else if(!startAcc()){finish("Stopped: motion sensor unavailable.");return;}idleStatus();}
 h.postDelayed(this,2000);}catch(Exception e){finish("Stopped: recording unavailable.");}}};
 public void onSensorChanged(SensorEvent event){if(closed)return;float x=event.values[0],y=event.values[1],z=event.values[2];double mag=MotionGate.amplitude(x,y,z); if(!linear)mag=Math.abs(mag-SensorManager.GRAVITY_EARTH);
 if(MotionGate.walking(mag))begin(linear?"linearAcceleration":"accelerationDeviation");if(!gps||closed)return;
 if(mag>=peak){peak=mag;lastX=x;lastY=y;lastZ=z;}
 long now=SystemClock.elapsedRealtime();if(now-lastSample>=10000){try{save(record("motionSample").put("sensor",linear?"linearAcceleration":"accelerometer").put("peakMps2",peak).put("xMps2",lastX).put("yMps2",lastY).put("zMps2",lastZ).put("sensorTimeNs",event.timestamp));peak=0;lastSample=now;}catch(Exception e){finish("Stopped: motion write failed.");}}}
 public void onAccuracyChanged(Sensor s,int a){}
 public void onLocationChanged(Location l){if(closed||!gps)return;long ns=l.getElapsedRealtimeNanos();if(ns<sessionStartNs||ns<=lastFixNs||SystemClock.elapsedRealtimeNanos()-ns>30000000000L)return;
 try{JSONObject o=record("fix").put("timeMs",l.getTime()).put("fixElapsedNs",ns).put("lat",l.getLatitude()).put("lon",l.getLongitude()).put("provider",l.getProvider()).put("mock",l.isMock());
 if(l.hasAccuracy())o.put("accuracyM",l.getAccuracy());if(l.hasAltitude())o.put("altitudeM",l.getAltitude());if(l.hasBearing())o.put("bearingDeg",l.getBearing());
 if(l.hasSpeed()){o.put("speedMps",l.getSpeed());if(l.hasSpeedAccuracy()){o.put("speedAccuracyMps",l.getSpeedAccuracyMetersPerSecond());if(l.hasAccuracy()&&l.getAccuracy()<35&&MotionGate.speed(l.getSpeed(),l.getSpeedAccuracyMetersPerSecond()))gate.trigger(SystemClock.elapsedRealtime());}}
 save(o);if(closed)return;lastFixNs=ns;motionWithoutFix=false;update("Moving • GPS fix received");}catch(Exception e){finish("Stopped: GPS write failed.");}}
 public void onProviderDisabled(String provider){if(LocationManager.GPS_PROVIDER.equals(provider))finish("Stopped: GPS disabled.");}
 public void onDestroy(){synchronized(this){if(!closed){terminalReason="Stopped by Android or user";status=terminalReason;}closed=true;running=false;if(active==this)active=null;}
 Handler keep=h;if(keep!=null){keep.removeCallbacksAndMessages(null);keep.post(()->{
   try{lm.removeUpdates(this);}catch(RuntimeException ignored){}
   try{sm.unregisterListener(this);if(trigger!=null)sm.cancelTriggerSensor(tl,trigger);}catch(RuntimeException ignored){}
   try{Journal j=Journal.get(this); synchronized(j){java.util.ArrayList<JSONObject> previous=j.latest(1);
     // Never recreate erased history or append metadata to a newer session.
     if(!previous.isEmpty()&&run.equals(previous.get(0).optString("session"))){
       if(gps)j.add(record("motionInterrupted").put("noGpsFix",motionWithoutFix)
          .put("durationMs",Math.max(0,SystemClock.elapsedRealtime()-burstStart)).put("reason",terminalReason));
       j.add(record("sessionEnd").put("reason",terminalReason));revision++;
     }}
   }catch(Exception e){/* A missing end marker is shown as unknown, never synthesized later. */}
   finally{thread.quitSafely();}});}
 stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
}
