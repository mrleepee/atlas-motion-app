#!/bin/bash
set -eu
T="$1"; cd "$T"; sdk="$HOME/Library/Android/sdk"; adb="$sdk/platform-tools/adb"
if pgrep -f '/emulator/qemu/|/emulator/emulator -avd' >/dev/null || /usr/sbin/lsof -nP -iTCP:5049 -iTCP:5588 -iTCP:5589 -sTCP:LISTEN -F c | grep -q '^c'; then echo 'Emulator busy; skipped';exit 11;fi
export ANDROID_HOME="$sdk" ANDROID_SDK_ROOT="$sdk" ANDROID_USER_HOME="$T/android" ANDROID_AVD_HOME="$T/avds" ANDROID_EMULATOR_HOME="$T/android" ANDROID_ADB_SERVER_PORT=5049 ANDROID_ADB_LOCAL_TRANSPORT_MAX_PORT=5589 ADB_SERVER_SOCKET=tcp:localhost:5049 ADB_MDNS_AUTO_CONNECT=0
export HOME="$T/home" TMPDIR="$T/tmp";mkdir -p "$HOME/.android" "$ANDROID_USER_HOME" "$ANDROID_AVD_HOME/AtlasQA.avd" "$TMPDIR"
printf 'avd.ini.encoding=UTF-8\npath=%s\ntarget=android-36\n' "$ANDROID_AVD_HOME/AtlasQA.avd" > "$ANDROID_AVD_HOME/AtlasQA.ini"
cat > "$ANDROID_AVD_HOME/AtlasQA.avd/config.ini" <<'EOS'
AvdId=AtlasQA
avd.ini.displayname=Atlas synthetic only
PlayStore.enabled=false
abi.type=arm64-v8a
hw.cpu.arch=arm64
hw.cpu.ncore=2
hw.ramSize=2048
hw.accelerometer=yes
hw.gps=yes
hw.keyboard=yes
hw.lcd.width=720
hw.lcd.height=1280
hw.lcd.density=280
hw.sensors.orientation=yes
hw.camera.back=none
hw.camera.front=none
image.sysdir.1=system-images/android-36/google_apis/arm64-v8a/
disk.dataPartition.size=2G
showDeviceFrame=no
EOS
"$adb" -P 5049 --one-device ATLAS-NO-USB start-server
"$sdk/emulator/emulator" -avd AtlasQA -port 5588 -no-window -no-snapshot -no-boot-anim -no-audio -no-metrics -camera-back none -camera-front none -gpu swiftshader_indirect -http-proxy http://127.0.0.1:9 >"$T/emu.log" 2>&1 & ep=$!
D(){ "$adb" -P 5049 -s emulator-5588 "$@"; }
cleanup(){ kill "$ep" 2>/dev/null||true;wait "$ep" 2>/dev/null||true;"$adb" -P 5049 kill-server >/dev/null 2>&1||true; }
trap cleanup EXIT
for ((i=0;i<80;i++));do if ! kill -0 "$ep" 2>/dev/null;then tail -6 "$T/emu.log";exit 3;fi; if [ "$(D shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; then break;fi;sleep 2;done
test "$(D shell getprop sys.boot_completed | tr -d '\r')" = 1
D shell cmd connectivity airplane-mode enable
D shell input keyevent KEYCODE_WAKEUP
D shell wm dismiss-keyguard
D shell settings put secure user_setup_complete 1
D shell settings put global device_provisioned 1
D install -r app.apk
D shell pm grant dev.three2four.atlas android.permission.ACCESS_COARSE_LOCATION
D shell pm grant dev.three2four.atlas android.permission.ACCESS_FINE_LOCATION
D shell pm grant dev.three2four.atlas android.permission.POST_NOTIFICATIONS
D shell cmd location set-location-enabled true
D shell am start -W -n dev.three2four.atlas/.Home
dump(){ D shell uiautomator dump /data/local/tmp/aq.xml >/dev/null;D exec-out cat /data/local/tmp/aq.xml > "$T/u.xml"; }
xy(){ /usr/bin/python3 - "$1" <<'PY'
import sys,re,xml.etree.ElementTree as E
for n in E.parse('u.xml').iter('node'):
 if sys.argv[1].lower() in n.get('text','').lower():
  l,t,r,b=map(int,re.findall(r'\d+',n.get('bounds','')));print((l+r)//2,(t+b)//2);break
else:
 print('Missing '+sys.argv[1]+': '+str([n.get('text') for n in E.parse('u.xml').iter('node') if n.get('text')]),file=sys.stderr)
 sys.exit(1)
PY
}
tap(){ dump;loc=$(xy "$1"); D shell input tap $loc; }
start(){ tap 'Start a visible recording session';dump; loc=$(/usr/bin/python3 -c 'import xml.etree.ElementTree as E,re; n=next(n for n in E.parse("u.xml").iter("node") if n.get("text","").upper()=="START");l,t,r,b=map(int,re.findall(r"\d+",n.get("bounds","")));print((l+r)//2,(t+b)//2)');D shell input tap $loc;sleep 2; }
gone(){ D shell dumpsys activity services dev.three2four.atlas | grep '(nothing)'; }
count(){ /usr/bin/python3 -c 'import xml.etree.ElementTree as E,re; print(next(re.match(r"(\d+) encrypted records",n.get("text","")).group(1) for n in E.parse("u.xml").iter("node") if re.match(r"(\d+) encrypted records",n.get("text",""))))'; }
start
D shell dumpsys activity services dev.three2four.atlas |grep -o 'isForeground=true'
D emu sensor set acceleration 2:8:12; sleep 1;D emu sensor set acceleration 9:8:13;sleep 3
D shell cmd statusbar expand-notifications;sleep 1
dump;loc=$(xy 'Swipe away or tap Stop');y=$(echo "$loc"|awk '{print $2}');D shell input swipe 280 "$y" 715 "$y" 180
sleep 3;gone
D shell cmd statusbar collapse;sleep 1
dump;xy 'Stopped: notification dismissed';xy 'sessionEnd';xy 'motionInterrupted';n1=$(count);echo "Count after swipe: $n1"
D emu sensor set acceleration 4:4:14;D emu geo fix 0.0009 0.0008;sleep 4;tap 'Refresh history';sleep 1;dump;n2=$(count);test "$n1" = "$n2";echo 'No post-dismissal growth'
start; D shell dumpsys activity services dev.three2four.atlas | grep -o 'isForeground=true'
D shell pm revoke dev.three2four.atlas android.permission.POST_NOTIFICATIONS;sleep 4;gone
D shell am start -W -n dev.three2four.atlas/.Home;sleep 1;dump;xy 'Stopped'
echo 'Permission revoked: stopped; reopening did not start recording.'
echo 'PASS swipe-stop and post-stop behavior'
