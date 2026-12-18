package dev.three2four.atlas;
import android.content.*;
/** Non-exported receiver: only signals an already-running matching recorder. */
public final class RecordingControl extends BroadcastReceiver {
 public void onReceive(Context c,Intent i){Recorder r=Recorder.active;
   if(r==null||i==null||i.getData()==null||!r.run.equals(i.getData().getLastPathSegment()))return;
   if(Recorder.DISMISS.equals(i.getAction()))r.finish("Stopped: notification dismissed.");
   else if(Recorder.STOP.equals(i.getAction()))r.finish("Stopped: notification Stop.");
 }
}
