#!/usr/bin/env python3
"""Emulyatorda sinov: 1.0 versiyaga ma'lumot solinadi, ustiga yangisi o'rnatiladi, hamma ekran ochiladi.
python3 tools/smoke.py eski.apk yangi.apk"""
import os, re, sqlite3, struct, subprocess, sys, time, xml.etree.ElementTree as ET
OLD, NEW = sys.argv[1:3]
P = "uz.lifeos.app"; D = f"/data/data/{P}"
OUT = "smoke"; os.makedirs(OUT, exist_ok=True)

def adb(*a, check=True, binary=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=180)
    if check and r.returncode: raise SystemExit(f"adb {a}: {r.stdout[-400:]} {r.stderr[-400:]}")
    return r.stdout if binary else r.stdout.decode("utf-8", "replace")
def sh(c, **k): return adb("shell", c, **k)
def nodes():
    for _ in range(4):
        sh("uiautomator dump /sdcard/u.xml", check=False)
        x = adb("exec-out", "cat", "/sdcard/u.xml", check=False)
        try: return list(ET.fromstring(x[x.index("<?xml"):]).iter("node"))
        except (ValueError, ET.ParseError): time.sleep(1)
    return []
def texts(): return [n.get("text") or n.get("content-desc") or "" for n in nodes()]
def wait(t, sec=25):
    end = time.time() + sec; seen = []
    while time.time() < end:
        seen = texts()
        if any(t in x for x in seen): return seen
        if "Close app" in seen and not any("LIFE OS" in x for x in seen): tap_node("Wait") # emulyator launcher'i qotsa
        time.sleep(1)
    shot("xato"); raise SystemExit(f"'{t}' chiqmadi. Ekranda: {seen}")
def tap(t, last=False):
    wait(t); tap_node(t, last)
def tap_node(t, last=False):
    f = [n for n in nodes() if (n.get("text") or n.get("content-desc") or "") == t]
    if not f: raise SystemExit(f"'{t}' topilmadi")
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", f[-1 if last else 0].get("bounds")))
    sh(f"input tap {(x1+x2)//2} {(y1+y2)//2}"); time.sleep(1.2)
def shot(n): open(f"{OUT}/{n}.png", "wb").write(adb("exec-out", "screencap", "-p", binary=True))
def crashes():
    log = adb("logcat", "-d", "-v", "brief", "AndroidRuntime:E", "ActivityManager:E", "*:S")
    open(f"{OUT}/logcat.txt", "w").write(adb("logcat", "-d"))
    if "FATAL EXCEPTION" in log or f"ANR in {P}" in log: shot("crash"); print(log[-6000:]); raise SystemExit("ILOVA QULADI")
def go(route=None, name=None, expect=None):
    sh(f"am start -W -n {P}/.MainActivity" + (f" -e route '{route}'" if route else "")); time.sleep(1.5)
    if expect: wait(expect)
    if name: shot(name)
    crashes()

adb("wait-for-device"); adb("root"); time.sleep(3); adb("wait-for-device")
sh("settings put global hide_error_dialogs 1; settings put system screen_off_timeout 1800000", check=False)
# Butun tizim tili: ro'yxatda o'zbekcha birinchi, inglizcha ikkinchi (ikki tilli telefondagidek)
sh("setprop persist.sys.locale uz-Latn-UZ; settings put system system_locales uz-Latn-UZ,en-US; setprop sys.boot_completed 0; stop; sleep 2; start")
for _ in range(60):
    time.sleep(2)
    if sh("getprop sys.boot_completed", check=False).strip() == "1": break
time.sleep(12); print("TIL", sh("getprop persist.sys.locale").strip(), sh("dumpsys activity configuration | grep -m1 -o 'config=.\\{0,80\\}'", check=False).strip())
sh("input keyevent 82; wm dismiss-keyguard; settings put global hide_error_dialogs 1", check=False)
adb("install", "-r", OLD)
sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS", check=False)
sh(f"am start -W -n {P}/.MainActivity"); time.sleep(8); crashes()
sh(f"am force-stop {P}")

# 1.0 bazasiga namuna ma'lumot
for s in ("", "-wal", "-shm"): adb("pull", f"{D}/databases/lifeos.db{s}", f"/tmp/l.db{s}", check=False)
db = sqlite3.connect("/tmp/l.db"); q = db.execute
assert q("PRAGMA user_version").fetchone()[0] == 1, "eski baza v1 emas"
now = int(time.time() * 1000); day = time.strftime("%Y-%m-%d"); due = "2020-01-01"
q("INSERT INTO accounts(id,uuid,name,type,currency,liquid,archived,sortOrder,createdAtMs,updatedAtMs) VALUES(1,'a','Naqd','CASH','UZS',1,0,0,?,?)", (now, now))
food = q("SELECT id FROM categories WHERE systemKey='food'").fetchone()[0]
def tx(i, t, amt, cat=None):
    q("INSERT INTO transactions(id,uuid,type,status,localDate,atMs,zoneId,note,categoryId,revision,createdAtMs,updatedAtMs) VALUES(?,?,?,'POSTED',?,?,'Asia/Tashkent','',?,1,?,?)", (i, f"t{i}", t, day, now, cat, now, now))
    q("INSERT INTO postings(txId,accountId,amountMinor,currency) VALUES(?,1,?,'UZS')", (i, amt))
tx(1, "OPENING", 1_000_000_00); tx(2, "EXPENSE", -45_000_00, food); tx(3, "DEBT_LEND", -200_000_00); tx(4, "DEBT_REPAY_IN", 50_000_00)
q("INSERT INTO people(id,uuid,name,note,createdAtMs) VALUES(1,'p1','Sardor','',?),(2,'p2','Olim','',?)", (now, now))
q("INSERT INTO debts(id,uuid,personId,direction,principalMinor,currency,createdLocalDate,dueLocalDate,note,createdAtMs) VALUES(1,'d1',1,'LENT',20000000,'UZS',?,?,'',?),(2,'d2',2,'BORROWED',7000000,'UZS',?,NULL,'',?)", (day, due, now, day, now))
q("INSERT INTO debt_events(uuid,debtId,type,amountMinor,localDate,txId,note,atMs) VALUES('e1',1,'CREATE',20000000,?,3,'',?),('e2',1,'REPAYMENT',5000000,?,4,'',?),('e3',2,'CREATE',7000000,?,NULL,'',?)", (day, now, day, now + 1, day, now))
db.commit(); q("PRAGMA wal_checkpoint(TRUNCATE)"); db.close()
# sozlamalar: tanishtiruv o'tilgan, skrinshot ruxsat etilgan (rasm olish uchun)
def flag(k, v):
    e = b"\x0a" + bytes([len(k)]) + k.encode() + b"\x12\x02\x08" + bytes([v]); return b"\x0a" + bytes([len(e)]) + e
open("/tmp/s.pb", "wb").write(flag("onboarding_done", 1) + flag("secure_screen", 0))
uid = sh(f"stat -c %u {D}").strip()
sh(f"rm -f {D}/databases/lifeos.db-wal {D}/databases/lifeos.db-shm; mkdir -p {D}/files/datastore")
adb("push", "/tmp/l.db", f"{D}/databases/lifeos.db"); adb("push", "/tmp/s.pb", f"{D}/files/datastore/settings.preferences_pb")
sh(f"chown -R {uid}:{uid} {D}/databases {D}/files; restorecon -R {D}")
adb("logcat", "-c")

print("YANGILASH"); print(adb("install", "-r", NEW)); sys.stdout.flush()
go(None, "00_nima_yangi", "Nima yangi"); tap("OK")
seen = [x.replace("\u00a0", " ") for x in wait("Cho'ntagimda")]; time.sleep(1); shot("01_home")
# 1 000 000 - 45 000 - 200 000 + 50 000; Sardor 150 000, Olim 70 000
for s in ("805 000", "150 000", "70 000", "45 000"): assert any(s in x for x in seen), (s, seen)
for r, n, e in (("debts?f=", "02_debts", "Sardor"), ("person/1", "03_person", "Menga qaytardi"), ("spend?cat=0", "04_spend", "Jami sarf"), ("accounts", "05_accounts", "Naqd"), ("time", "06_time", "Joriy faoliyat")): go(r, n, e)
sh(f"am force-stop {P}"); go(None, None, "Cho'ntagimda")
tap("Naqd"); wait("Aslida bor"); shot("07_actual"); tap("Bekor")
tap("Sarfladim"); wait("Saqlash")
for k in ("1", "5", "000"): tap(k, last=True)
tap("Transport"); shot("08_entry"); tap("Saqlash"); wait("790 000".replace(" ", "\u00a0")); shot("09_saved")
# izoh yozilganda harf klaviaturasi: raqamlar yashirinadi, summa ko'rinib turadi
tap("Sarfladim"); tap("Izoh (shart emas)"); time.sleep(2); shot("10_ime"); sh("input keyevent 4"); sh("input keyevent 4"); time.sleep(1)
for name in ("Hisoblar", "Maosh", "Tezkor tugmalar", "Vaqt", "Reja", "Formulalar", "Zaxira va ko'chirish", "Sozlamalar"):
    sh(f"am force-stop {P}"); go(None, None, "Cho'ntagimda"); tap("Boshqa"); tap(name, last=True); time.sleep(1); shot("m_" + re.sub(r"\W", "", name)); crashes()
# vidjetdan ochiladigan yozish oynasi
for a in ("EXPENSE", "DEBT", "TASK"):
    sh(f"am start -W -n {P}/.QuickEntryActivity -a uz.lifeos.app.quick.{a}"); time.sleep(2); shot("q_" + a); crashes(); sh("input keyevent 4"); sh("input keyevent 4")
crashes(); print("HAMMASI O'TDI")
