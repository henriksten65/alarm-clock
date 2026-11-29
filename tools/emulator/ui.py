#!/usr/bin/env python3
"""Tiny emulator UI driver for manual testing.

  ui.py dump                      list visible texts / content-descs
  ui.py tap TEXT [--near TEXT2]   tap the node whose text or content-desc == TEXT
                                  (closest one vertically to TEXT2 if several); if it isn't
                                  on screen, scroll down a few times to look for it
  ui.py has TEXT                  exit 0 if a node with that text/desc is visible
"""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

ADB = os.path.join(os.environ.get('ANDROID_HOME') or os.path.expanduser('~/Android/Sdk'), 'platform-tools', 'adb')


def nodes():
    subprocess.run([ADB, 'shell', 'uiautomator', 'dump', '/sdcard/ui.xml'], capture_output=True)
    xml = subprocess.run([ADB, 'shell', 'cat', '/sdcard/ui.xml'], capture_output=True, text=True).stdout
    out = []
    if '<' not in xml:  # The dump failed (e.g. the screen was changing): nothing seen this time.
        return out

    def walk(node, parent_bounds):
        b = list(map(int, re.findall(r'\d+', node.get('bounds', '[0,0][0,0]'))))
        # Android 12 reports some Compose texts (e.g. the tab labels) with zero bounds: use the
        # nearest ancestor that has a size, which is the clickable item around them.
        if b[2] <= b[0] or b[3] <= b[1]:
            b = parent_bounds
        if node.tag == 'node':
            out.append((node.get('text', ''), node.get('content-desc', ''), b))
        for child in node:
            walk(child, b)

    walk(ET.fromstring(xml[xml.index('<'):]), [0, 0, 0, 0])
    return out


def find(label, near=None):
    all_nodes = nodes()
    matches = [n for n in all_nodes if label in (n[0], n[1])]
    if not matches:
        return None
    if near:
        ref = [n for n in all_nodes if near in (n[0], n[1])]
        if ref:
            y = (ref[0][2][1] + ref[0][2][3]) / 2
            matches.sort(key=lambda n: abs((n[2][1] + n[2][3]) / 2 - y))
    return matches[0]


cmd = sys.argv[1]
if cmd == 'dump':
    for t, d, b in nodes():
        if t or d:
            print(repr(t) if t else f'[{d}]', b)
elif cmd == 'tap':
    near = sys.argv[sys.argv.index('--near') + 1] if '--near' in sys.argv else None
    n = find(sys.argv[2], near)
    for _ in range(3):
        if n:
            break
        # Small screens: the button may be below the visible part (e.g. Start under the keypad).
        w, h = map(int, re.findall(r'\d+', subprocess.run([ADB, 'shell', 'wm', 'size'], capture_output=True, text=True).stdout.splitlines()[-1]))
        subprocess.run([ADB, 'shell', 'input', 'swipe', str(w // 2), str(h * 6 // 10), str(w // 2), str(h * 3 // 10), '300'])
        time.sleep(1)
        n = find(sys.argv[2], near)
    if not n:
        sys.exit(f'not found: {sys.argv[2]}')
    b = n[2]
    subprocess.run([ADB, 'shell', 'input', 'tap', str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2)])
elif cmd == 'has':
    sys.exit(0 if find(sys.argv[2]) else 1)
