#!/usr/bin/env python3
"""Tiny uiautomator helper: find a node by text and tap its centre."""
import re, subprocess, sys, time
import xml.etree.ElementTree as ET

def sh(*a):
    return subprocess.run(["adb", *a], capture_output=True, text=True).stdout

def dump():
    for _ in range(3):
        sh("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        x = sh("shell", "cat", "/sdcard/ui.xml")
        if "<hierarchy" in x:
            return ET.fromstring(x[x.index("<?xml") if "<?xml" in x else x.index("<hierarchy"):])
        time.sleep(1)
    return None

def find(root, label, mode):
    best = None
    for n in root.iter("node"):
        for key in ("text", "content-desc"):
            v = (n.get(key) or "").strip()
            if not v:
                continue
            ok = v == label if mode == "exact" else label.lower() in v.lower()
            if ok and (best is None):
                best = n
    return best

def center(n):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
    return (x1 + x2) // 2, (y1 + y2) // 2

def tap(label, mode="exact", timeout=20, required=True):
    end = time.time() + timeout
    while time.time() < end:
        r = dump()
        n = find(r, label, mode) if r is not None else None
        if n is not None:
            x, y = center(n)
            sh("shell", "input", "tap", str(x), str(y))
            print(f"tapped '{label}' at {x},{y}", flush=True)
            return True
        time.sleep(1.5)
    print(f"NOT FOUND '{label}'", flush=True)
    if required:
        sys.exit(3)
    return False

def wait(label, mode="contains", timeout=40):
    end = time.time() + timeout
    while time.time() < end:
        r = dump()
        if r is not None and find(r, label, mode) is not None:
            print(f"saw '{label}'", flush=True)
            return True
        time.sleep(2)
    print(f"timeout waiting '{label}'", flush=True)
    return False

def approve(rounds=8):
    """Tap through wallet chooser / Fake Wallet approval screens."""
    words = ["Authorize", "AUTHORIZE", "Approve", "APPROVE", "Sign", "SIGN", "Fake Wallet", "fakewallet",
             "Continue", "Allow", "OK", "Confirm", "Accept"]
    import os, shutil
    for i in range(rounds):
        r = dump()
        try:
            subprocess.run(["adb", "pull", "/sdcard/ui.xml", f"out/approve-{int(time.time())}-{i}.xml"], capture_output=True)
        except Exception:
            pass
        if r is None:
            time.sleep(2); continue
        pkg = next((n.get("package") for n in r.iter("node") if n.get("package")), "")
        hit = None
        good = {"AUTHORIZE", "SIGN", "APPROVE", "OK", "CONTINUE", "ALLOW", "CONFIRM", "ACCEPT", "SEND", "SIGN PAYLOADS", "SIGN MESSAGES"}
        for n in r.iter("node"):
            if n.get("clickable") != "true":
                continue
            v = (n.get("text") or n.get("content-desc") or "").strip()
            rid = (n.get("resource-id") or "").lower()
            bad = any(b in (v.lower() + rid) for b in ("decline", "simulate", "x3", "reject", "cancel"))
            if bad:
                continue
            if v.upper() in good or rid.endswith("btn_authorize") or rid.endswith("btn_sign") or "btn_sign" in rid or "approve" in rid:
                hit = n; break
        if hit is None:
            if pkg == "com.seekerscan":
                print("back in seekerscan", flush=True); return True
            time.sleep(2); continue
        x, y = center(hit)
        print(f"approve: tapping '{hit.get('text') or hit.get('content-desc')}' in {pkg}", flush=True)
        sh("shell", "input", "tap", str(x), str(y))
        time.sleep(3)
    return False

def text_of(prefix_len=40):
    r = dump()
    return [ (n.get("text") or "") for n in r.iter("node") if n.get("text") ] if r is not None else []

if __name__ == "__main__":
    cmd = sys.argv[1]
    if cmd == "tap": tap(sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else "exact", required=False)
    elif cmd == "tapc": tap(sys.argv[2], "contains", required=False)
    elif cmd == "wait": wait(sys.argv[2])
    elif cmd == "approve": approve()
    elif cmd == "texts": print("\n".join(text_of()))
