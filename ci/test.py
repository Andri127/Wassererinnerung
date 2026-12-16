"""Ende-zu-Ende-Test im Emulator: Aufzeichnung, gelesen, weggewischt, Widget, Bilder."""
import os, re, sqlite3, subprocess, sys, time
OUT = "out"; APP = "ch.andri.nochoffen"; os.makedirs(OUT, exist_ok=True); bad = []; log = open(OUT + "/test.txt", "w")
def say(*a):
    print(*a, flush=True); print(*a, file=log, flush=True)
def sh(c, t=60): return subprocess.run(["adb", "shell", c], capture_output=True, text=True, timeout=t).stdout
def shot(n):
    time.sleep(2); open(f"{OUT}/{n}.png", "wb").write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
def send(do, **k): sh(f"am broadcast -n com.whatsapp/ch.andri.testsender.Cmd --es do {do} " + " ".join(f"--es {a} {b}" for a, b in k.items())); time.sleep(3)
def rows(q):
    for s in ("", "-wal", "-shm"):
        if os.path.exists("v.db" + s): os.remove("v.db" + s)
        subprocess.run(["adb", "pull", f"/data/data/{APP}/databases/verlauf.db{s}", "v.db" + s], capture_output=True)
    c = sqlite3.connect("v.db"); r = c.execute(q).fetchall(); c.close(); return r
def opened(): return sorted((t, n) for t, n in rows("select title,count(*) from log where open=1 group by nkey"))
def check(name, got, want):
    ok = got == want; say("OK  " if ok else "FAIL", name, "" if ok else f"ist {got!r}, soll {want!r}"); ok or bad.append(name)
def nodes():
    sh("uiautomator dump /sdcard/u.xml"); x = sh("cat /sdcard/u.xml"); r = []
    for n in re.findall(r"<node [^>]*>", x):
        a = dict(re.findall(r'([\w-]+)="([^"]*)"', n)); b = list(map(int, re.findall(r"\d+", a.get("bounds", "[0,0][0,0]"))))
        r.append((a.get("text", ""), a.get("content-desc", ""), (b[0] + b[2]) // 2, (b[1] + b[3]) // 2))
    return r
def tap(s, i=0):
    for _ in range(4):
        h = [n for n in nodes() if s in (n[0], n[1])]
        if len(h) > i: sh(f"input tap {h[i][2]} {h[i][3]}"); time.sleep(2); return True
        time.sleep(1)
    say("nicht gefunden:", s); return False

subprocess.run(["adb", "root"]); time.sleep(4); subprocess.run(["adb", "wait-for-device"])
sh("settings put system time_12_24 24"); sh("settings put global hide_error_dialogs 1"); time.sleep(20); tap("Wait")
sh("logcat -c")
sh(f"am start -n {APP}/.MainActivity"); time.sleep(3); shot("1_start_ohne_zugriff")
sh(f"cmd notification allow_listener {APP}/{APP}.Listener"); sh("pm grant com.whatsapp android.permission.POST_NOTIFICATIONS")
sh("appwidget grantbind --package com.whatsapp --user 0"); time.sleep(3)
sh("am start -n com.whatsapp/ch.andri.testsender.Host"); time.sleep(5); shot("2_widget_leer")
send("post")
check("3 Chats offen, Gruppe mit 2", opened(), [("Lena", 1), ("Tom", 1), ("Trainerteam", 2)])
send("post"); check("erneut gepostet, nichts doppelt", opened(), [("Lena", 1), ("Tom", 1), ("Trainerteam", 2)])
send("more"); check("zweite Nachricht zählt dazu", opened(), [("Lena", 1), ("Tom", 2), ("Trainerteam", 2)])
send("backup"); send("progress")
check("Backup nur im Verlauf, Fortschritt nirgends", rows("select title,open from log where title in ('Backup','Sichern')"), [("Backup", 0)])
say(sh("su 2000 cmd notification post -t Paket t1 'Dein Paket kommt morgen zwischen 8 und 12 Uhr' 2>&1").strip()); time.sleep(2)
check("andere App im Verlauf, nicht offen", rows("select text,open from log where title='Paket'"), [("Dein Paket kommt morgen zwischen 8 und 12 Uhr", 0)])
shot("3_widget_hell"); sh("cmd uimode night yes"); time.sleep(2); sh("am start --activity-clear-task -f 0x10008000 -n com.whatsapp/ch.andri.testsender.Host"); time.sleep(5); shot("4_widget_dunkel")
sh("cmd uimode night no"); time.sleep(2)
sh(f"am start -n {APP}/.MainActivity"); time.sleep(2); shot("5_offen")
tap("Verlauf"); shot("6_verlauf"); tap("Backup"); shot("7_detail"); tap("ANPINNEN") or tap("Anpinnen")
check("Eintrag angepinnt", rows("select count(*) from log where pinned=1 and title='Backup'"), [(1,)])
tap("Apps"); shot("8_apps"); tap("Offen"); shot("9_offen_mit_pin")
send("read", tag="team"); check("im Chat gelesen: verschwindet", opened(), [("Lena", 1), ("Tom", 2)])
sh("cmd statusbar expand-notifications"); time.sleep(3)
tap("Clear all") or (sh("input swipe 500 1800 500 400"), time.sleep(1), tap("Clear all")); time.sleep(3); sh("cmd statusbar collapse")
left = sh("dumpsys notification --noredact | grep -c 'NotificationRecord.*com.whatsapp'").strip(); say("Benachrichtigungen übrig:", left)
check("weggewischt: bleibt offen", opened(), [("Lena", 1), ("Tom", 2)])
send("reply"); check("beantwortet: verschwindet", opened(), [("Lena", 1)])
sh("am start --activity-clear-task -f 0x10008000 -n com.whatsapp/ch.andri.testsender.Host"); time.sleep(5); shot("a_widget_eins")
check("Haken im Widget gefunden", tap("Lena erledigt"), True); time.sleep(2); check("Haken im Widget hakt ab", opened(), [])
shot("b_widget_fertig")
send("post"); check("Abgehaktes geht nicht wieder auf", opened(), [])
sh("pm clear com.whatsapp"); sh("pm grant com.whatsapp android.permission.POST_NOTIFICATIONS"); sh("appwidget grantbind --package com.whatsapp --user 0")
send("post"); sh("am start --activity-clear-task -f 0x10008000 -n com.whatsapp/ch.andri.testsender.Host"); time.sleep(5)
tap("Lena"); time.sleep(2); check("Tipp im Widget öffnet den Chat", any(n[0] == "Chat lena" for n in nodes()), True)
check("und gilt danach als gelesen", "Lena" in dict(opened()), False)
old = "strftime('%s','now')*1000-31*86400000"
subprocess.run(["adb", "shell", f"am force-stop {APP}"]); sh(f"""sqlite3 /data/data/{APP}/databases/verlauf.db "update log set time={old} where title='Backup' or title='Paket'" """)
sh(f"am start -n {APP}/.MainActivity"); time.sleep(4)
check("nach 30 Tagen weg, Angepinntes bleibt", rows("select title from log where title in ('Backup','Paket')"), [("Backup",)])
crash = sh("logcat -d -b crash"); check("kein Absturz", APP in crash, False)
open(OUT + "/crash.txt", "w").write(crash)
p = sh(f"dumpsys package {APP}"); check("keine Internet-Berechtigung", "android.permission.INTERNET" in p, False)
say("Fehler:", bad or "keine"); sys.exit(1 if bad else 0)
