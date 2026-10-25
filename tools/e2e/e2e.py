#!/usr/bin/env python3
"""End-to-end check with two real PeerChat processes (console mode): pairing, direct and broadcast messages,
encrypted delivery and the permissions of the data folder. Needs the project compiled into /tmp/hh-build/main
(see HANDOFF.md section 12) and sqlite-jdbc and slf4j in /usr/share/java. Run: python3 tools/e2e/e2e.py"""
import subprocess, threading, time, re, sys, shutil, os
CP="/tmp/hh-build/main:/usr/share/java/sqlite-jdbc.jar:/usr/share/java/slf4j-api.jar:/usr/share/java/slf4j-nop.jar"
class Dev:
    def __init__(s,name,port):
        d=f"/tmp/e2e/{name}"; shutil.rmtree(d,ignore_errors=True)
        s.name=name; s.dir=d; s.out=[]
        s.p=subprocess.Popen(["java","--enable-native-access=ALL-UNNAMED","-cp",CP,"peerchat.Main","--console","--port",str(port),"--data-dir",d,"--name",name],
            stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
        threading.Thread(target=s._read,daemon=True).start()
    def _read(s):
        for line in s.p.stdout: s.out.append(line.rstrip("\n"))
    def send(s,t): s.p.stdin.write(t+"\n"); s.p.stdin.flush()
    def wait(s,pat,timeout=15,start=0):
        end=time.time()+timeout
        while time.time()<end:
            for i,l in enumerate(s.out[start:],start):
                m=re.search(pat,l)
                if m: return m
            time.sleep(0.1)
        raise SystemExit(f"FAIL {s.name}: waiting for {pat!r}\n"+"\n".join(s.out[-15:]))
ok=True
def check(c,msg):
    global ok
    print(("PASS " if c else "FAIL ")+msg); ok&=bool(c)
A=Dev("A",18881); B=Dev("B",18882); time.sleep(2)
A.send("pair 127.0.0.1 18882")
code=B.wait(r"Code: (\d{6})").group(1)
A.wait("6-digit code"); A.send(code); A.wait("Paired with")
B.wait("Paired with|paired",10)
check(True,"pairing between two real processes")
marker=len(B.out)
A.send("peers"); time.sleep(0.5); B.send("peers"); time.sleep(0.5)
A.send("send 1 Hej from A: räksmörgås 😀 secret-plan-xyz"); 
B.wait(r"secret-plan-xyz",10,marker); check(True,"B received the decrypted text")
B.send("send 1 reply from B"); A.wait(r"reply from B",10); check(True,"A received the reply")
A.send("send all hello everyone"); B.wait("hello everyone",10,marker); check(True,"broadcast received")
A.send("history 1 10"); time.sleep(1)
check(any("secret-plan-xyz" in l for l in A.out),"sender's own history readable")
# the stored text is plain on the device itself (by design); the network text is covered by a unit test
for d in (A,B): d.send("quit")
time.sleep(1.5)
import stat
for d in ("A","B"):
    base=f"/tmp/e2e/{d}"
    print(d,"dir",oct(os.stat(base).st_mode&0o777),"db",oct(os.stat(base+"/PeerChat.db").st_mode&0o777),"identity",oct(os.stat(base+"/identity").st_mode&0o777))
    check(os.stat(base).st_mode&0o777==0o700 and os.stat(base+"/PeerChat.db").st_mode&0o777==0o600 and os.stat(base+"/identity").st_mode&0o777==0o600,f"{d} permissions 700/600")
sys.exit(0 if ok else 1)
