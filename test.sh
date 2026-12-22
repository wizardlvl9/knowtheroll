#!/bin/bash
# Runs in the emulator: installs the app, opens pages, saves screenshots and a log.
set -x; mkdir -p out/shots; P=org.knowtheroll.app
shot(){ adb exec-out screencap -p > out/shots/$1.png; }
act(){ adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" | tee -a out/result.txt; }
find_xy(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml out/u.xml >/dev/null
 python3 - "$1" > /tmp/xy <<'P'
import re,sys
t=open('out/u.xml',encoding='utf8').read()
for m in re.finditer(r'<node [^>]*>',t):
    n=m.group(0)
    if re.search(r' (text|content-desc)="[^"]*'+re.escape(sys.argv[1]),n):
        a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups()))
        if a[3]-a[1]>10 and a[1]>140 and a[3]<2330: print((a[0]+a[2])//2,(a[1]+a[3])//2); break
P
}
tap(){ for n in 1 2 3; do find_xy "$1"; [ -s /tmp/xy ] && break; sleep 3; done
 [ -s /tmp/xy ] || echo "${2:-}" > /tmp/xy
 echo "tap '$1' at $(cat /tmp/xy)" >> out/result.txt; [ -n "$(cat /tmp/xy)" ] && adb shell input tap $(cat /tmp/xy); }
back(){ adb shell input keyevent BACK; sleep 3; }
up(){ adb shell input swipe 540 1700 540 ${1:-700} 600; sleep 2; }
adb install app/build/outputs/apk/debug/app-debug.apk
adb shell settings put global window_animation_scale 0
adb logcat -c
adb shell am start -W -n $P/.MainActivity | tee -a out/result.txt; sleep 25; shot 1-home; act
tap "Impactful legislation" "282 1144"; sleep 6; shot 2-laws; act; up; shot 2b-laws; tap "One Big"; sleep 3; up; shot 2c-law-open
back; shot 3-back; act
tap "Upcoming candidates" "798 1144"; sleep 6; shot 4-candidates; tap "TX"; sleep 5; shot 4b-candidates-state; back; back
echo "home after back:" >> out/result.txt; act
adb shell input tap 159 1970; sleep 7; shot 5-state
for n in 1 2 3; do find_xy "202-224"; [ -s /tmp/xy ] && break; up 1000; done; shot 5b-contact; tap "202-224"; sleep 6; shot 8-dialer; echo "after phone tap:" >> out/result.txt; act
adb shell am start -n $P/.MainActivity; sleep 3; echo "back in app:" >> out/result.txt; act
tap "Send a message"; sleep 8; shot 8b-browser; echo "after message link:" >> out/result.txt; act
adb shell am start -n $P/.MainActivity; sleep 3; act
for n in 1 2 3 4; do up 500; shot 6-member$n; done
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 4; shot 9-landscape
adb shell settings put system user_rotation 0; sleep 2
adb shell am force-stop $P; adb shell svc wifi disable; adb shell svc data disable; sleep 4
adb shell am start -W -n $P/.MainActivity; sleep 12; shot 10-offline-saved
adb shell pm clear $P; adb shell am start -W -n $P/.MainActivity; sleep 10; shot 11-offline-empty
adb shell svc wifi enable; adb shell svc data enable; sleep 15; tap "Try again"; sleep 20; shot 12-retry
echo "BACK from first page:" >> out/result.txt; adb shell input keyevent BACK; sleep 3; act
adb logcat -d | grep -E "AndroidRuntime|FATAL|ANR in|chromium.*(ERROR|Uncaught)|$P.*(crash|died)" > out/log.txt; exit 0
