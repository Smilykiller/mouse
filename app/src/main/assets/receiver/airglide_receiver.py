#!/usr/bin/env python3
"""
AirGlide Desktop Receiver
=========================
Turns incoming UDP packets from the AirGlide phone app into real mouse / keyboard input.

  Windows : full support, no extra packages (uses the Win32 SendInput API)
  macOS / Linux : install "pynput" (pip install pynput) for mouse + keyboard support

Run:
    python airglide_receiver.py            # window (falls back to console if no GUI available)
    python airglide_receiver.py --nogui    # console only
    python airglide_receiver.py --dry-run  # no real input, just prints what would happen (testing)

Wire protocol (UTF-8 text, one command per UDP datagram):
    M:<dx>,<dy>:<dev>     relative mouse move          C:<L|R|M>:<dev>   click
    D:<L|R|M>:<dev>       button down                  U:<L|R|M>:<dev>   button up
    S:<notches>:<dev>     scroll wheel (+ = up)        K:<KEY>:<dev>     special key
    T:<text>:<dev>        type text (\\ \\: \\n escaped)  P:<dev>:<name>    presence / heartbeat
    AIRGLIDE_DISCOVERY_PING  -> we answer AIRGLIDE_SERVER_OFFER:<host>:<ip>:<port>
    P packets are answered with AIRGLIDE_ACK:<host>:<port> so the phone can show a real "Live" state.
We broadcast AIRGLIDE_BEACON:<host>:<ip>:<port> to UDP port 5056 (NEVER to our own port 5055).
"""

import argparse
import base64
import collections
import ctypes
import io
import json
import os
import platform
import queue
import shutil
import socket
import subprocess
import sys
import threading
import time
import urllib.parse
import uuid

DEFAULT_PORT = 5055
DISCOVERY_PORT = 5056
VALID_COMMANDS = frozenset("MCDUSKTPXAJBWNOQ")
CONTROLLER_TIMEOUT = 10.0      # seconds of silence before another phone may take over
SYSTEM_NAME = platform.system()
IS_WINDOWS = SYSTEM_NAME == "Windows"
IS_MACOS = SYSTEM_NAME == "Darwin"
IS_LINUX = SYSTEM_NAME == "Linux"


# --------------------------------------------------------------------------------------
# Protocol parsing (pure functions - unit tested in tests/test_protocol.py)
# --------------------------------------------------------------------------------------
Packet = collections.namedtuple("Packet", "cmd payload dev_id name")


def sanitize_name(name):
    return (name or "").replace(":", "-").strip() or "Laptop"


def unescape_text(s):
    """Reverse the phone's escaping:  \\\\ -> \\   \\: -> :   \\n -> newline."""
    out = []
    i = 0
    while i < len(s):
        c = s[i]
        if c == "\\" and i + 1 < len(s):
            n = s[i + 1]
            out.append("\n" if n == "n" else n)
            i += 2
        else:
            out.append(c)
            i += 1
    return "".join(out)


def parse_packet(msg):
    """
    Returns a Packet, or None for anything that is not a valid phone command.
    Discovery traffic (AIRGLIDE_*) is handled separately and is NEVER input, which is the
    exact bug the old receiver had: it treated its own beacon as a controller called "5055".
    """
    msg = msg.strip()
    if not msg or msg.startswith("AIRGLIDE_"):
        return None
    cmd, sep, rest = msg.partition(":")
    if not sep or cmd not in VALID_COMMANDS:
        return None
    if cmd == "P":
        dev_id, _, name = rest.partition(":")
        if not dev_id:
            return None
        return Packet("P", "", dev_id, name or "Phone")
    payload, sep, dev_id = rest.rpartition(":")
    if not sep or not dev_id:
        return None
    return Packet(cmd, payload, dev_id, "")


class ControllerLock:
    """
    Only one phone may control the PC at a time (so a stranger's phone on the same Wi-Fi can't
    type on your laptop). The lock is released automatically after CONTROLLER_TIMEOUT seconds
    of silence, or manually with the "Release" button.
    """

    def __init__(self, timeout=CONTROLLER_TIMEOUT):
        self.timeout = timeout
        self.dev_id = None
        self.name = ""
        self.ip = ""
        self.last_seen = 0.0
        self.packets = 0

    def accept(self, dev_id, ip, now=None):
        now = time.time() if now is None else now
        if self.dev_id is None or dev_id == self.dev_id or now - self.last_seen > self.timeout:
            if dev_id != self.dev_id:
                self.dev_id = dev_id
                self.packets = 0
                self.name = ""
            self.ip = ip
            self.last_seen = now
            self.packets += 1
            return True
        return False

    def release(self):
        self.dev_id = None
        self.name = ""
        self.ip = ""
        self.packets = 0


# --------------------------------------------------------------------------------------
# Network helpers
# --------------------------------------------------------------------------------------
def _usable(ip):
    return bool(ip) and not ip.startswith("127.") and not ip.startswith("169.254.") and ip != "0.0.0.0"


def primary_ip(peer=None):
    """
    The address of the adapter that really reaches the network (the one with the default route),
    NOT the first adapter Windows lists - that is often a VirtualBox / VMware / WSL / VPN adapter,
    which was one reason the phone connected to an unreachable address.
    """
    targets = ([peer] if peer else []) + ["8.8.8.8", "192.168.0.1", "192.168.43.1", "10.0.0.1", "172.20.10.1"]
    for target in targets:
        try:
            s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            s.connect((target, 9))      # UDP connect sends nothing; it only selects the route
            ip = s.getsockname()[0]
            s.close()
            if _usable(ip):
                return ip
        except OSError:
            pass
    return "127.0.0.1"


def all_local_ips():
    ips = []
    first = primary_ip()
    if _usable(first):
        ips.append(first)
    try:
        for info in socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET):
            ip = info[4][0]
            if _usable(ip) and ip not in ips:
                ips.append(ip)
    except OSError:
        pass
    return ips


# --------------------------------------------------------------------------------------
# Input back-ends
# --------------------------------------------------------------------------------------
class DryRunInput:
    """Records / prints actions instead of performing them (testing, unsupported OS)."""

    def __init__(self, echo=False):
        self.calls = []
        self.echo = echo

    def _rec(self, *call):
        self.calls.append(call)
        if self.echo:
            print("[dry-run]", *call)

    def move(self, dx, dy): self._rec("move", dx, dy)
    def button(self, btn, down): self._rec("down" if down else "up", btn)
    def click(self, btn): self._rec("click", btn)
    def scroll(self, notches): self._rec("scroll", notches)
    def key(self, name): self._rec("key", name)
    def text(self, text): self._rec("text", text)
    def action(self, act): self._rec("action", act)
    def display_jump(self, target="next"): self._rec("display_jump", target)
    def clipboard(self, b64): self._rec("clipboard", b64)
    def get_clipboard(self): return ""
    def tab_switch(self, direction): self._rec("tab_switch", direction)
    def move_abs(self, u, v, display=1): self._rec("move_abs", u, v) if display == 1 else self._rec("move_abs", u, v, display)
    def click_abs(self, u, v, btn="L", display=1): self._rec("click_abs", u, v, btn) if display == 1 else self._rec("click_abs", u, v, btn, display)
    def release_all(self): self._rec("release_all")
    def screen_count(self): return 1
    def screen_resolution(self, display=1): return (1920, 1080)
    def capture_screen_jpeg(self, quality=55, max_dim=1280, display=1): return None


# ---- Windows SendInput structures (defined everywhere so they can be unit-tested) ----
ULONG_PTR = ctypes.c_ulonglong if ctypes.sizeof(ctypes.c_void_p) == 8 else ctypes.c_ulong


# Fixed-width types: LONG = 32-bit, DWORD = 32-bit, WORD = 16-bit on Windows, and identical on every OS.
LONG, DWORD, WORD = ctypes.c_int32, ctypes.c_uint32, ctypes.c_uint16


class MOUSEINPUT(ctypes.Structure):
    _fields_ = [("dx", LONG), ("dy", LONG), ("mouseData", DWORD),
                ("dwFlags", DWORD), ("time", DWORD), ("dwExtraInfo", ULONG_PTR)]


class KEYBDINPUT(ctypes.Structure):
    _fields_ = [("wVk", WORD), ("wScan", WORD), ("dwFlags", DWORD),
                ("time", DWORD), ("dwExtraInfo", ULONG_PTR)]


class HARDWAREINPUT(ctypes.Structure):
    _fields_ = [("uMsg", DWORD), ("wParamL", WORD), ("wParamH", WORD)]


class _INPUT_UNION(ctypes.Union):
    _fields_ = [("mi", MOUSEINPUT), ("ki", KEYBDINPUT), ("hi", HARDWAREINPUT)]


class INPUT(ctypes.Structure):
    _fields_ = [("type", DWORD), ("u", _INPUT_UNION)]


class WindowsInput:
    MOVE, LEFTDOWN, LEFTUP, RIGHTDOWN, RIGHTUP = 0x0001, 0x0002, 0x0004, 0x0008, 0x0010
    MIDDLEDOWN, MIDDLEUP, WHEEL = 0x0020, 0x0040, 0x0800
    KEYUP, UNICODE, EXTENDED = 0x0002, 0x0004, 0x0001
    BUTTONS = {"L": (0x0002, 0x0004), "R": (0x0008, 0x0010), "M": (0x0020, 0x0040)}
    VK = {"ENTER": 0x0D, "RETURN": 0x0D, "BACKSPACE": 0x08, "BKSP": 0x08, "TAB": 0x09, "SPACE": 0x20,
          "ESC": 0x1B, "ESCAPE": 0x1B, "SHIFT": 0x10, "LSHIFT": 0xA0, "RSHIFT": 0xA1,
          "CTRL": 0x11, "CONTROL": 0x11, "ALT": 0x12, "WIN": 0x5B, "WINDOWS": 0x5B, "SUPER": 0x5B,
          "UP": 0x26, "DOWN": 0x28, "LEFT": 0x25, "RIGHT": 0x27,
          "HOME": 0x24, "END": 0x23, "PAGE_UP": 0x21, "PAGEUP": 0x21, "PGUP": 0x21,
          "PAGE_DOWN": 0x22, "PAGEDOWN": 0x22, "PGDN": 0x22, "DELETE": 0x2E, "DEL": 0x2E,
          "INSERT": 0x2D, "INS": 0x2D, "CAPSLOCK": 0x14, "CAPS": 0x14,
          "PRINTSCREEN": 0x2C, "PRTSC": 0x2C,
          "F1": 0x70, "F2": 0x71, "F3": 0x72, "F4": 0x73, "F5": 0x74, "F6": 0x75,
          "F7": 0x76, "F8": 0x77, "F9": 0x78, "F10": 0x79, "F11": 0x7A, "F12": 0x7B}
    EXTENDED_KEYS = {0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27, 0x28, 0x2D, 0x2E, 0x5B, 0x5C}

    def __init__(self):
        self.user32 = ctypes.windll.user32
        self.user32.SendInput.argtypes = (ctypes.c_uint, ctypes.POINTER(INPUT), ctypes.c_int)
        self.user32.SendInput.restype = ctypes.c_uint
        self._ensure_desktop()

    def _ensure_desktop(self):
        try:
            h_desk = self.user32.OpenInputDesktop(0, False, 0x01FF)
            if h_desk:
                self.user32.SetThreadDesktop(h_desk)
                self.user32.CloseDesktop(h_desk)
        except Exception:
            pass

    def _send(self, *items):
        arr = (INPUT * len(items))(*items)
        ret = self.user32.SendInput(len(items), arr, ctypes.sizeof(INPUT))
        if ret == 0:
            self._ensure_desktop()
            ret = self.user32.SendInput(len(items), arr, ctypes.sizeof(INPUT))
        return ret

    @staticmethod
    def _mouse(flags, dx=0, dy=0, data=0):
        i = INPUT()
        i.type = 0
        i.u.mi = MOUSEINPUT(dx, dy, data & 0xFFFFFFFF, flags, 0, 0)
        return i

    @staticmethod
    def _key(vk=0, scan=0, flags=0):
        i = INPUT()
        i.type = 1
        i.u.ki = KEYBDINPUT(vk, scan, flags, 0, 0)
        return i

    def move(self, dx, dy):
        if self._send(self._mouse(self.MOVE, int(dx), int(dy))) == 0:
            try:
                self.user32.mouse_event(self.MOVE, int(dx), int(dy), 0, 0)
            except Exception:
                pass

    def button(self, btn, down):
        d, u = self.BUTTONS.get(btn, self.BUTTONS["L"])
        self._send(self._mouse(d if down else u))

    def click(self, btn):
        d, u = self.BUTTONS.get(btn, self.BUTTONS["L"])
        self._send(self._mouse(d), self._mouse(u))

    def scroll(self, notches):
        self._send(self._mouse(self.WHEEL, data=int(notches) * 120))

    def move_abs(self, u, v):
        try:
            w = self.user32.GetSystemMetrics(0)
            h = self.user32.GetSystemMetrics(1)
            u = max(0.0, min(1.0, float(u)))
            v = max(0.0, min(1.0, float(v)))
            x = int(round(u * (w - 1)))
            y = int(round(v * (h - 1)))
            self.user32.SetCursorPos(x, y)
        except Exception:
            pass

    def click_abs(self, u, v, btn="L"):
        self.move_abs(u, v)
        self.click(btn)

    def release_all(self):
        try:
            self.button("L", False)
            self.button("R", False)
            self.button("M", False)
            for vk in (0x10, 0x11, 0x12, 0x5B):
                self.user32.keybd_event(vk, 0, self.KEYUP, 0)
        except Exception:
            pass

    def key(self, name):
        name = name.upper().strip()
        vk = self.VK.get(name)
        if vk is not None:
            flags = self.EXTENDED if vk in self.EXTENDED_KEYS else 0
            if self._send(self._key(vk, 0, flags), self._key(vk, 0, flags | self.KEYUP)) == 0:
                try:
                    self.user32.keybd_event(vk, 0, flags, 0)
                    self.user32.keybd_event(vk, 0, flags | self.KEYUP, 0)
                except Exception:
                    pass
        elif len(name) == 1:
            self.text(name.lower())

    def text(self, text):
        for ch in text:
            if ch == "\n":
                self.key("ENTER")
            elif ch == "\t":
                self.key("TAB")
            else:
                data = ch.encode("utf-16-le")
                for i in range(0, len(data), 2):
                    unit = data[i] | (data[i + 1] << 8)
                    if self._send(self._key(0, unit, self.UNICODE),
                                  self._key(0, unit, self.UNICODE | self.KEYUP)) == 0:
                        try:
                            scan = self.user32.VkKeyScanW(ord(ch))
                            if scan != -1:
                                vk = scan & 0xFF
                                shift = bool(scan & 0x0100)
                                if shift: self.user32.keybd_event(0x10, 0, 0, 0)
                                self.user32.keybd_event(vk, 0, 0, 0)
                                self.user32.keybd_event(vk, 0, self.KEYUP, 0)
                                if shift: self.user32.keybd_event(0x10, 0, self.KEYUP, 0)
                        except Exception:
                            pass

    def action(self, act):
        act = (act or "").upper().strip()
        u = self.user32
        if act == "WIN_TAB":
            u.keybd_event(0x5B, 0, 0, 0); u.keybd_event(0x09, 0, 0, 0)
            u.keybd_event(0x09, 0, 2, 0); u.keybd_event(0x5B, 0, 2, 0)
        elif act in ("WIN_D", "DESKTOP"):
            u.keybd_event(0x5B, 0, 0, 0); u.keybd_event(0x44, 0, 0, 0)
            u.keybd_event(0x44, 0, 2, 0); u.keybd_event(0x5B, 0, 2, 0)
        elif act == "ALT_TAB":
            u.keybd_event(0x12, 0, 0, 0); u.keybd_event(0x09, 0, 0, 0)
            u.keybd_event(0x09, 0, 2, 0); u.keybd_event(0x12, 0, 2, 0)
        elif act == "WIN_A":
            u.keybd_event(0x5B, 0, 0, 0); u.keybd_event(0x41, 0, 0, 0)
            u.keybd_event(0x41, 0, 2, 0); u.keybd_event(0x5B, 0, 2, 0)
        elif act == "LOCK":
            try: u.LockWorkStation()
            except Exception: pass
        elif act == "SCREENSHOT":
            u.keybd_event(0x5B, 0, 0, 0); u.keybd_event(0x10, 0, 0, 0); u.keybd_event(0x53, 0, 0, 0)
            u.keybd_event(0x53, 0, 2, 0); u.keybd_event(0x10, 0, 2, 0); u.keybd_event(0x5B, 0, 2, 0)
        elif act == "TASKMGR":
            u.keybd_event(0x11, 0, 0, 0); u.keybd_event(0x10, 0, 0, 0); u.keybd_event(0x1B, 0, 0, 0)
            u.keybd_event(0x1B, 0, 2, 0); u.keybd_event(0x10, 0, 2, 0); u.keybd_event(0x11, 0, 2, 0)
        elif act == "MEDIA_PLAY_PAUSE":
            u.keybd_event(0xB3, 0, 0, 0); u.keybd_event(0xB3, 0, 2, 0)
        elif act == "MEDIA_NEXT":
            u.keybd_event(0xB0, 0, 0, 0); u.keybd_event(0xB0, 0, 2, 0)
        elif act == "MEDIA_PREV":
            u.keybd_event(0xB1, 0, 0, 0); u.keybd_event(0xB1, 0, 2, 0)
        elif act == "VOLUME_MUTE":
            u.keybd_event(0xAD, 0, 0, 0); u.keybd_event(0xAD, 0, 2, 0)
        elif act == "VOLUME_UP":
            u.keybd_event(0xAF, 0, 0, 0); u.keybd_event(0xAF, 0, 2, 0)
        elif act == "VOLUME_DOWN":
            u.keybd_event(0xAE, 0, 0, 0); u.keybd_event(0xAE, 0, 2, 0)
        elif act == "CLOSE_APP":
            u.keybd_event(0x12, 0, 0, 0); u.keybd_event(0x73, 0, 0, 0)
            u.keybd_event(0x73, 0, 2, 0); u.keybd_event(0x12, 0, 2, 0)
        elif act == "SLIDE_NEXT":
            u.keybd_event(0x22, 0, 0, 0); u.keybd_event(0x22, 0, 2, 0)
        elif act == "SLIDE_PREV":
            u.keybd_event(0x21, 0, 0, 0); u.keybd_event(0x21, 0, 2, 0)
        elif act == "SLIDE_START":
            u.keybd_event(0x74, 0, 0, 0); u.keybd_event(0x74, 0, 2, 0)
        elif act == "SLIDE_END":
            u.keybd_event(0x1B, 0, 0, 0); u.keybd_event(0x1B, 0, 2, 0)
        elif act in ("ZOOM_IN",):
            u.keybd_event(0x11, 0, 0, 0); self.scroll(1); u.keybd_event(0x11, 0, 2, 0)
        elif act in ("ZOOM_OUT",):
            u.keybd_event(0x11, 0, 0, 0); self.scroll(-1); u.keybd_event(0x11, 0, 2, 0)
        elif act in ("MAGNIFIER", "MAGNIFIER_IN", "ZOOM_IN_MAG"):
            u.keybd_event(0x5B, 0, 0, 0); u.keybd_event(0xBB, 0, 0, 0)
            u.keybd_event(0xBB, 0, 2, 0); u.keybd_event(0x5B, 0, 2, 0)
        elif act in ("MAGNIFIER_OUT", "ZOOM_OUT_MAG"):
            u.keybd_event(0x5B, 0, 0, 0); u.keybd_event(0xBD, 0, 0, 0)
            u.keybd_event(0xBD, 0, 2, 0); u.keybd_event(0x5B, 0, 2, 0)
        elif act in ("MAGNIFIER_CLOSE", "MAGNIFIER_RESET"):
            u.keybd_event(0x5B, 0, 0, 0); u.keybd_event(0x1B, 0, 0, 0)
            u.keybd_event(0x1B, 0, 2, 0); u.keybd_event(0x5B, 0, 2, 0)
        elif act in ("BROWSER", "CHROME"):
            try:
                import webbrowser
                webbrowser.open("https://www.google.com")
            except Exception:
                try: os.system("start https://www.google.com")
                except Exception: pass
        elif act == "SPOTIFY":
            try:
                os.system("start spotify:")
            except Exception:
                try:
                    import webbrowser
                    webbrowser.open("https://open.spotify.com")
                except Exception: pass

    def display_jump(self, target="next"):
        u = self.user32
        u.keybd_event(0x5B, 0, 0, 0); u.keybd_event(0x10, 0, 0, 0); u.keybd_event(0x27, 0, 1, 0)
        u.keybd_event(0x27, 0, 3, 0); u.keybd_event(0x10, 0, 2, 0); u.keybd_event(0x5B, 0, 2, 0)

    def tab_switch(self, direction):
        u = self.user32
        if int(direction) > 0:
            u.keybd_event(0x11, 0, 0, 0); u.keybd_event(0x09, 0, 0, 0)
            u.keybd_event(0x09, 0, 2, 0); u.keybd_event(0x11, 0, 2, 0)
        else:
            u.keybd_event(0x11, 0, 0, 0); u.keybd_event(0x10, 0, 0, 0); u.keybd_event(0x09, 0, 0, 0)
            u.keybd_event(0x09, 0, 2, 0); u.keybd_event(0x10, 0, 2, 0); u.keybd_event(0x11, 0, 2, 0)

    def clipboard(self, b64):
        try:
            raw = base64.b64decode(b64).decode("utf-8", "ignore")
            if raw:
                u, k = self.user32, ctypes.windll.kernel32
                if u.OpenClipboard(0):
                    try:
                        u.EmptyClipboard()
                        data = raw.encode("utf-16-le") + b"\x00\x00"
                        h_mem = k.GlobalAlloc(0x0002, len(data))
                        if h_mem:
                            p_mem = k.GlobalLock(h_mem)
                            if p_mem:
                                ctypes.memmove(p_mem, data, len(data))
                                k.GlobalUnlock(h_mem)
                                u.SetClipboardData(13, h_mem)
                    finally:
                        u.CloseClipboard()
        except Exception:
            pass

    def get_clipboard(self):
        try:
            u, k = self.user32, ctypes.windll.kernel32
            if not u.OpenClipboard(0):
                return ""
            try:
                h_mem = u.GetClipboardData(13)
                if not h_mem:
                    return ""
                p_mem = k.GlobalLock(h_mem)
                if not p_mem:
                    return ""
                try:
                    return ctypes.wstring_at(p_mem) or ""
                finally:
                    k.GlobalUnlock(h_mem)
            finally:
                u.CloseClipboard()
        except Exception:
            return ""

    def release_all(self):
        for btn in ("L", "R", "M"):
            self.button(btn, False)

    def _monitors(self):
        mons = []
        try:
            class RECT(ctypes.Structure):
                _fields_ = [("left", LONG), ("top", LONG), ("right", LONG), ("bottom", LONG)]
            MonitorEnumProc = ctypes.WINFUNCTYPE(ctypes.c_int, ctypes.c_void_p, ctypes.c_void_p, ctypes.POINTER(RECT), ctypes.c_void_p)
            def cb(hm, hdc, lprc, data):
                r = lprc.contents
                mons.append((r.left, r.top, max(1, r.right - r.left), max(1, r.bottom - r.top)))
                return 1
            self.user32.EnumDisplayMonitors(0, 0, MonitorEnumProc(cb), 0)
        except Exception:
            pass
        if not mons:
            w = max(1, self.user32.GetSystemMetrics(0))
            h = max(1, self.user32.GetSystemMetrics(1))
            mons = [(0, 0, w, h)]
        return mons

    def _target_bounds(self, display=1):
        mons = self._monitors()
        if display == 0:
            x0 = min(m[0] for m in mons)
            y0 = min(m[1] for m in mons)
            x1 = max(m[0] + m[2] for m in mons)
            y1 = max(m[1] + m[3] for m in mons)
            return (x0, y0, max(1, x1 - x0), max(1, y1 - y0))
        idx = display - 1
        return mons[idx] if 0 <= idx < len(mons) else mons[0]

    def screen_count(self):
        return max(1, len(self._monitors()))

    def screen_resolution(self, display=1):
        _, _, w, h = self._target_bounds(display)
        return (w, h)

    def move_abs(self, u, v, display=1):
        bx, by, bw, bh = self._target_bounds(display)
        u = max(0.0, min(1.0, float(u)))
        v = max(0.0, min(1.0, float(v)))
        tx = bx + int(round(u * max(1, bw - 1)))
        ty = by + int(round(v * max(1, bh - 1)))
        self.user32.SetCursorPos(tx, ty)

    def click_abs(self, u, v, btn="L", display=1):
        self.move_abs(u, v, display)
        self.click(btn)

    def capture_screen_jpeg(self, quality=55, max_dim=1280, display=1):
        return capture_screen_jpeg_cross_platform(self._target_bounds(display), quality, max_dim)


def _resize_and_encode_jpeg(img, quality, max_dim):
    w, h = img.size
    if w > max_dim or h > max_dim:
        scale = min(float(max_dim) / w, float(max_dim) / h)
        img = img.resize((max(1, int(w * scale)), max(1, int(h * scale))))
    buf = io.BytesIO()
    img.convert("RGB").save(buf, format="JPEG", quality=int(quality), optimize=False)
    return buf.getvalue()


def capture_screen_jpeg_cross_platform(bounds=None, quality=55, max_dim=1280):
    try:
        import mss
        from PIL import Image
        with mss.mss() as sct:
            if bounds is not None:
                mon = {"left": int(bounds[0]), "top": int(bounds[1]), "width": int(bounds[2]), "height": int(bounds[3])}
            else:
                mon = sct.monitors[1] if len(sct.monitors) > 1 else sct.monitors[0]
            raw = sct.grab(mon)
            img = Image.frombytes("RGB", raw.size, raw.bgra, "raw", "BGRX")
            return _resize_and_encode_jpeg(img, quality, max_dim)
    except Exception:
        pass

    try:
        from PIL import ImageGrab
        bbox = None if bounds is None else (bounds[0], bounds[1], bounds[0] + bounds[2], bounds[1] + bounds[3])
        img = ImageGrab.grab(bbox=bbox, all_screens=True)
        return _resize_and_encode_jpeg(img, quality, max_dim)
    except Exception:
        pass

    if IS_MACOS and shutil.which("screencapture"):
        try:
            tmp = os.path.join("/tmp", "airglide_cap_%d.jpg" % threading.get_ident())
            subprocess.run(["screencapture", "-x", "-t", "jpg", tmp], check=True, timeout=2)
            with open(tmp, "rb") as f:
                return f.read()
        except Exception:
            pass
    return None


class PynputInput:
    """Full cross-platform macOS & Linux back-end (pip install pynput pillow mss)."""

    def __init__(self):
        from pynput import keyboard, mouse  # imported lazily: optional dependency
        self.m = mouse.Controller()
        self.k = keyboard.Controller()
        self.Button = mouse.Button
        self.Key = keyboard.Key
        self.map = {
            "ENTER": self.Key.enter, "RETURN": self.Key.enter,
            "BACKSPACE": self.Key.backspace, "BKSP": self.Key.backspace,
            "TAB": self.Key.tab, "SPACE": self.Key.space,
            "ESC": self.Key.esc, "ESCAPE": self.Key.esc,
            "SHIFT": self.Key.shift, "CTRL": self.Key.ctrl, "CONTROL": self.Key.ctrl,
            "ALT": self.Key.alt, "WIN": self.Key.cmd, "SUPER": self.Key.cmd,
            "UP": self.Key.up, "DOWN": self.Key.down, "LEFT": self.Key.left, "RIGHT": self.Key.right,
            "HOME": self.Key.home, "END": self.Key.end,
            "PAGE_UP": self.Key.page_up, "PAGEUP": self.Key.page_up, "PGUP": self.Key.page_up,
            "PAGE_DOWN": self.Key.page_down, "PAGEDOWN": self.Key.page_down, "PGDN": self.Key.page_down,
            "DELETE": self.Key.delete, "DEL": self.Key.delete, "CAPSLOCK": self.Key.caps_lock,
        }
        for i in range(1, 13):
            fk = getattr(self.Key, "f%d" % i, None)
            if fk is not None:
                self.map["F%d" % i] = fk

    def _btn(self, b):
        return {"L": self.Button.left, "R": self.Button.right, "M": self.Button.middle}.get(b, self.Button.left)

    def _monitors(self):
        try:
            import mss
            with mss.mss() as sct:
                mons = [(m["left"], m["top"], m["width"], m["height"]) for m in sct.monitors[1:]]
                if mons:
                    return mons
        except Exception:
            pass
        return [(0, 0, 1920, 1080)]

    def _target_bounds(self, display=1):
        mons = self._monitors()
        if display == 0:
            x0 = min(m[0] for m in mons)
            y0 = min(m[1] for m in mons)
            x1 = max(m[0] + m[2] for m in mons)
            y1 = max(m[1] + m[3] for m in mons)
            return (x0, y0, max(1, x1 - x0), max(1, y1 - y0))
        idx = display - 1
        return mons[idx] if 0 <= idx < len(mons) else mons[0]

    def screen_count(self):
        return max(1, len(self._monitors()))

    def screen_resolution(self, display=1):
        _, _, w, h = self._target_bounds(display)
        return (w, h)

    def capture_screen_jpeg(self, quality=55, max_dim=1280, display=1):
        return capture_screen_jpeg_cross_platform(self._target_bounds(display), quality, max_dim)

    def move(self, dx, dy): self.m.move(int(dx), int(dy))
    def button(self, btn, down): (self.m.press if down else self.m.release)(self._btn(btn))
    def click(self, btn): self.m.click(self._btn(btn))
    def scroll(self, notches): self.m.scroll(0, int(notches))

    def move_abs(self, u, v, display=1):
        bx, by, bw, bh = self._target_bounds(display)
        u = max(0.0, min(1.0, float(u)))
        v = max(0.0, min(1.0, float(v)))
        self.m.position = (bx + int(round(u * max(1, bw - 1))), by + int(round(v * max(1, bh - 1))))

    def click_abs(self, u, v, btn="L", display=1):
        self.move_abs(u, v, display)
        self.click(btn)

    def release_all(self):
        for b in ("L", "R", "M"):
            try: self.button(b, False)
            except Exception: pass
        for mod in (self.Key.shift, self.Key.ctrl, self.Key.alt, self.Key.cmd):
            try: self.k.release(mod)
            except Exception: pass

    def _hotkey(self, *keys):
        for k in keys:
            self.k.press(k)
        for k in reversed(keys):
            self.k.release(k)

    def key(self, name):
        n = name.upper().strip()
        k = self.map.get(n)
        if k is not None:
            self.k.press(k)
            self.k.release(k)
        elif len(name.strip()) == 1:
            ch = name.strip().lower()
            self.k.press(ch)
            self.k.release(ch)

    def text(self, text): self.k.type(text)

    def action(self, act):
        a = act.upper().strip()
        mod_main = self.Key.cmd if IS_MACOS else self.Key.ctrl
        if a in ("MEDIA_PLAY_PAUSE",):
            if hasattr(self.Key, "media_play_pause"): self._hotkey(self.Key.media_play_pause)
        elif a == "MEDIA_NEXT":
            if hasattr(self.Key, "media_next"): self._hotkey(self.Key.media_next)
        elif a == "MEDIA_PREV":
            if hasattr(self.Key, "media_previous"): self._hotkey(self.Key.media_previous)
        elif a == "VOLUME_MUTE":
            if hasattr(self.Key, "media_volume_mute"): self._hotkey(self.Key.media_volume_mute)
        elif a == "VOLUME_UP":
            if hasattr(self.Key, "media_volume_up"): self._hotkey(self.Key.media_volume_up)
        elif a == "VOLUME_DOWN":
            if hasattr(self.Key, "media_volume_down"): self._hotkey(self.Key.media_volume_down)
        elif a in ("WIN_TAB",):
            self._hotkey(self.Key.ctrl, self.Key.up) if IS_MACOS else self._hotkey(self.Key.cmd)
        elif a in ("WIN_D", "DESKTOP"):
            self._hotkey(self.Key.f11) if IS_MACOS else self._hotkey(self.Key.ctrl, self.Key.alt, "d")
        elif a == "ALT_TAB":
            self._hotkey(self.Key.cmd, self.Key.tab) if IS_MACOS else self._hotkey(self.Key.alt, self.Key.tab)
        elif a == "CLOSE_APP":
            self._hotkey(self.Key.cmd, "q") if IS_MACOS else self._hotkey(self.Key.alt, self.Key.f4)
        elif a == "LOCK":
            if IS_MACOS:
                self._hotkey(self.Key.ctrl, self.Key.cmd, "q")
            else:
                for cmd in (["loginctl", "lock-session"], ["gnome-screensaver-command", "-l"]):
                    if shutil.which(cmd[0]):
                        subprocess.Popen(cmd); break
        elif a == "SCREENSHOT":
            if IS_MACOS: self._hotkey(self.Key.cmd, self.Key.shift, "4")
            else: self._hotkey(self.Key.print_screen) if hasattr(self.Key, "print_screen") else None
        elif a == "SLIDE_NEXT":
            self.key("PAGE_DOWN")
        elif a == "SLIDE_PREV":
            self.key("PAGE_UP")
        elif a == "SLIDE_START":
            self.key("F5")
        elif a == "SLIDE_END":
            self.key("ESC")
        elif a == "SLIDE_BLANK_B":
            self.key("b")
        elif a == "SLIDE_BLANK_W":
            self.key("w")
        elif a in ("ZOOM_IN",):
            self.k.press(mod_main); self.scroll(1); self.k.release(mod_main)
        elif a in ("ZOOM_OUT",):
            self.k.press(mod_main); self.scroll(-1); self.k.release(mod_main)
        elif a in ("BROWSER", "CHROME"):
            import webbrowser
            webbrowser.open("https://www.google.com")
        elif a == "SPOTIFY":
            opener = "open" if IS_MACOS else "xdg-open"
            if shutil.which(opener):
                subprocess.Popen([opener, "spotify:"])
        elif a == "EXPLORER":
            home = os.path.expanduser("~")
            subprocess.Popen(["open" if IS_MACOS else "xdg-open", home])
        elif a == "TERMINAL":
            if IS_MACOS:
                subprocess.Popen(["open", "-a", "Terminal"])
            elif shutil.which("x-terminal-emulator"):
                subprocess.Popen(["x-terminal-emulator"])
        elif a.startswith("HOTKEY:"):
            parts = [p.strip() for p in a[7:].replace("-", "+").split("+") if p.strip()]
            keys = []
            for p in parts:
                up = p.upper()
                if up in self.map:
                    keys.append(self.map[up])
                elif len(p) == 1:
                    keys.append(p.lower())
            if keys:
                self._hotkey(*keys)

    def display_jump(self, target="next"):
        mons = self._monitors()
        if len(mons) <= 1:
            return
        cx, cy = self.m.position
        cur = 0
        for i, (bx, by, bw, bh) in enumerate(mons):
            if bx <= cx < bx + bw and by <= cy < by + bh:
                cur = i
                break
        nxt = mons[(cur + 1) % len(mons)]
        self.m.position = (nxt[0] + nxt[2] // 2, nxt[1] + nxt[3] // 2)

    def tab_switch(self, direction):
        if int(direction) > 0:
            self._hotkey(self.Key.ctrl, self.Key.tab)
        else:
            self._hotkey(self.Key.ctrl, self.Key.shift, self.Key.tab)

    def clipboard(self, b64):
        try:
            text = base64.b64decode(b64).decode("utf-8", "ignore")
            if IS_MACOS and shutil.which("pbcopy"):
                subprocess.run(["pbcopy"], input=text.encode("utf-8"), check=False)
            elif shutil.which("wl-copy"):
                subprocess.run(["wl-copy"], input=text.encode("utf-8"), check=False)
            elif shutil.which("xclip"):
                subprocess.run(["xclip", "-selection", "clipboard"], input=text.encode("utf-8"), check=False)
        except Exception:
            pass

    def get_clipboard(self):
        try:
            if IS_MACOS and shutil.which("pbpaste"):
                return subprocess.check_output(["pbpaste"], timeout=1).decode("utf-8", "ignore")
            if shutil.which("wl-paste"):
                return subprocess.check_output(["wl-paste"], timeout=1).decode("utf-8", "ignore")
            if shutil.which("xclip"):
                return subprocess.check_output(["xclip", "-o", "-selection", "clipboard"], timeout=1).decode("utf-8", "ignore")
        except Exception:
            pass
        return ""


def make_input_backend(dry_run=False):
    if dry_run:
        return DryRunInput(echo=True), "dry-run (no real input)"
    if IS_WINDOWS:
        return WindowsInput(), "Windows SendInput"
    try:
        return PynputInput(), "pynput"
    except Exception as exc:  # ImportError or no display server
        return DryRunInput(echo=True), "NO INPUT BACKEND (%s) - run: pip install pynput" % exc


# --------------------------------------------------------------------------------------
# Receiver engine
# --------------------------------------------------------------------------------------
def classify_app_context(name):
    low = (name or "").lower()
    if any(k in low for k in ("chrome", "msedge", "firefox", "brave", "opera", "vivaldi", "safari", "arc")):
        return "BROWSER"
    if any(k in low for k in ("powerpnt", "powerpoint", "keynote", "soffice", "impress", "wps")):
        return "SLIDES"
    if any(k in low for k in ("vlc", "spotify", "wmplayer", "mpc-hc", "potplayer", "music", "quicktime")):
        return "MEDIA"
    if any(k in low for k in ("code", "pycharm", "idea", "studio", "devenv", "xcode", "sublime", "notepad++")):
        return "EDITOR"
    return "GENERAL"


def get_platform_tag():
    if IS_WINDOWS:
        return "WIN"
    if IS_MACOS:
        return "MAC"
    return "LINUX"


def get_lan_mac():
    try:
        node = uuid.getnode()
        if (node >> 40) & 1 == 0 and node != 0:
            return "%012X" % node
    except Exception:
        pass
    return ""


def get_active_app_context():
    try:
        if IS_WINDOWS:
            hwnd = ctypes.windll.user32.GetForegroundWindow()
            if hwnd:
                pid = ctypes.c_ulong()
                ctypes.windll.user32.GetWindowThreadProcessId(hwnd, ctypes.byref(pid))
                buf = ctypes.create_unicode_buffer(512)
                n = ctypes.windll.user32.GetWindowTextW(hwnd, buf, 512)
                title = buf.value if n > 0 else ""
                ctx = classify_app_context(title)
                if ctx != "GENERAL":
                    return ctx
        elif IS_MACOS:
            out = subprocess.check_output(
                ["osascript", "-e", 'tell application "System Events" to get name of first application process whose frontmost is true'],
                stderr=subprocess.DEVNULL, timeout=0.3
            ).decode("utf-8", "ignore").strip()
            return classify_app_context(out)
        else:
            out = subprocess.check_output(["xdotool", "getactivewindow", "getwindowname"], stderr=subprocess.DEVNULL, timeout=0.3).decode("utf-8", "ignore").strip()
            return classify_app_context(out)
    except Exception:
        pass
    return "GENERAL"


class ReceiverEngine:
    def __init__(self, backend, port=DEFAULT_PORT, log=print):
        self.backend = backend
        self.port = port
        self.http_port = port + 1
        self.log = log
        self.host = sanitize_name(socket.gethostname())
        self.lock = ControllerLock()
        self.total_packets = 0
        self.blocked_packets = 0
        self.running = False
        self.sock = None
        self.http_sock = None
        self._threads = []
        self._last_block_log = 0.0
        self._outgoing_files = {}
        self._bt_uploads = {}

    def add_outgoing_file(self, path):
        if path and os.path.isfile(path):
            fid = uuid.uuid4().hex[:10]
            self._outgoing_files[fid] = path
            self.log("Queued file for phone: %s" % os.path.basename(path))
            return fid
        return ""

    def get_outgoing_files_json(self):
        items = []
        for fid, path in list(self._outgoing_files.items()):
            if not os.path.isfile(path):
                self._outgoing_files.pop(fid, None)
                continue
            items.append({"id": fid, "name": os.path.basename(path), "size": os.path.getsize(path)})
        return json.dumps(items)

    # ---- lifecycle ----
    def start(self):
        if self.running:
            return
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sock.bind(("0.0.0.0", self.port))      # raises OSError if the port is already taken
        sock.settimeout(0.5)
        self.sock = sock
        try:
            hs = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
            hs.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            hs.bind(("0.0.0.0", self.http_port))
            hs.listen(16)
            hs.settimeout(0.5)
            self.http_sock = hs
        except OSError as exc:
            self.http_sock = None
            self.log("File/Mirror TCP notice: %s" % exc)
        self.running = True
        targets = [self._listen_loop, self._beacon_loop]
        if self.http_sock is not None:
            targets.append(self._http_accept_loop)
        for target in targets:
            t = threading.Thread(target=target, daemon=True)
            t.start()
            self._threads.append(t)
        self.log("Listening on UDP %d / TCP %d  (laptop IP %s)" % (self.port, self.http_port, primary_ip()))

    def stop(self):
        if not self.running:
            return
        self.running = False
        for s in (self.sock, self.http_sock):
            if s is not None:
                try:
                    s.close()
                except OSError:
                    pass
        self.sock = None
        self.http_sock = None
        self._threads = []
        self.log("Receiver stopped.")

    def _is_http_authorized(self, ip):
        if ip.startswith("::ffff:"):
            ip = ip[7:]
        if ip in ("127.0.0.1", "::1"):
            return True
        return bool(self.lock.ip and self.lock.ip == ip and (time.time() - self.lock.last_seen) <= CONTROLLER_TIMEOUT * 3)

    def _http_accept_loop(self):
        while self.running and self.http_sock is not None:
            try:
                conn, addr = self.http_sock.accept()
                threading.Thread(target=self._handle_http_client, args=(conn, addr), daemon=True).start()
            except socket.timeout:
                continue
            except OSError:
                break

    @staticmethod
    def _parse_display_param(target):
        if "?" not in target:
            return 1
        qs = target.split("?", 1)[1]
        for pair in qs.split("&"):
            if pair.lower().startswith("display="):
                try:
                    return int(pair.split("=", 1)[1])
                except ValueError:
                    pass
        return 1

    def _handle_http_client(self, conn, addr):
        try:
            conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            conn.settimeout(30)
            buf = bytearray()
            while b"\r\n\r\n" not in buf and len(buf) < 16384:
                chunk = conn.recv(1024)
                if not chunk:
                    return
                buf.extend(chunk)
            sep = buf.find(b"\r\n\r\n")
            header_text = bytes(buf[:sep]).decode("utf-8", "ignore")
            leftover = bytes(buf[sep + 4:])
            lines = header_text.split("\r\n")
            req_parts = lines[0].split(" ")
            if len(req_parts) < 2:
                return
            method, target = req_parts[0].upper(), req_parts[1]
            if not self._is_http_authorized(addr[0]):
                conn.sendall(b"HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                return

            if method == "GET" and target.lower().startswith("/screen/stream"):
                disp = self._parse_display_param(target)
                conn.sendall(
                    b"HTTP/1.1 200 OK\r\nContent-Type: multipart/x-mixed-replace; boundary=frame\r\n"
                    b"Cache-Control: no-store\r\nConnection: keep-alive\r\n\r\n"
                )
                while self.running:
                    t0 = time.time()
                    frame = self.backend.capture_screen_jpeg(55, 1280, disp)
                    if not frame:
                        time.sleep(0.1)
                        continue
                    hdr = ("--frame\r\nContent-Type: image/jpeg\r\nContent-Length: %d\r\n\r\n" % len(frame)).encode()
                    conn.sendall(hdr + frame + b"\r\n")
                    dt = time.time() - t0
                    if dt < 0.024:
                        time.sleep(0.024 - dt)
                return

            if method == "GET" and target.lower().startswith("/screen"):
                disp = self._parse_display_param(target)
                frame = self.backend.capture_screen_jpeg(60, 1280, disp)
                if frame:
                    hdr = ("HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\nContent-Length: %d\r\nConnection: close\r\n\r\n" % len(frame)).encode()
                    conn.sendall(hdr + frame)
                else:
                    conn.sendall(b"HTTP/1.1 500 Internal Server Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                return

            if method == "GET" and target.lower().startswith("/clipboard"):
                data = self.backend.get_clipboard().encode("utf-8", "ignore")
                hdr = ("HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: %d\r\nConnection: close\r\n\r\n" % len(data)).encode()
                conn.sendall(hdr + data)
                return

            if method == "GET" and target.lower().startswith("/outgoing/list"):
                data = self.get_outgoing_files_json().encode("utf-8")
                hdr = ("HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: %d\r\nConnection: close\r\n\r\n" % len(data)).encode()
                conn.sendall(hdr + data)
                return

            if method == "GET" and target.lower().startswith("/outgoing/file?"):
                qs = target.split("?", 1)[1]
                fid = urllib.parse.unquote(qs.split("id=", 1)[1].split("&")[0]) if "id=" in qs else ""
                path = self._outgoing_files.get(fid)
                if not path or not os.path.isfile(path):
                    conn.sendall(b"HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                    return
                size = os.path.getsize(path)
                hdr = ("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: %d\r\nConnection: close\r\n\r\n" % size).encode()
                conn.sendall(hdr)
                with open(path, "rb") as f:
                    while True:
                        blk = f.read(65536)
                        if not blk:
                            break
                        conn.sendall(blk)
                return

            if method == "POST" and target.lower().startswith("/upload?"):
                cl = -1
                for ln in lines[1:]:
                    if ln.lower().startswith("content-length:"):
                        cl = int(ln.split(":", 1)[1].strip())
                        break
                if cl < 0:
                    conn.sendall(b"HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                    return
                raw_name = target.split("filename=", 1)[1].split("&")[0] if "filename=" in target else "upload.bin"
                safe_name = os.path.basename(urllib.parse.unquote_plus(raw_name)).strip() or "AirGlide_Drop.bin"
                drop_dir = os.path.join(os.path.expanduser("~"), "Downloads", "AirGlide_Drop")
                os.makedirs(drop_dir, exist_ok=True)
                dest = os.path.join(drop_dir, safe_name)
                if os.path.exists(dest):
                    stem, ext = os.path.splitext(safe_name)
                    dest = os.path.join(drop_dir, "%s_%s%s" % (stem, uuid.uuid4().hex[:6], ext))
                rem = cl
                with open(dest, "wb") as f:
                    if leftover:
                        take = leftover[:rem]
                        f.write(take)
                        rem -= len(take)
                    while rem > 0:
                        part = conn.recv(min(65536, rem))
                        if not part:
                            raise EOFError("Truncated upload")
                        f.write(part)
                        rem -= len(part)
                conn.sendall(b"HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nOK")
                self.log("Saved uploaded file: %s" % os.path.basename(dest))
                return
        except Exception:
            pass
        finally:
            try:
                conn.close()
            except OSError:
                pass

    # ---- loops ----
    def _listen_loop(self):
        while self.running:
            sock = self.sock
            if sock is None:
                break
            try:
                data, addr = sock.recvfrom(2048)
            except socket.timeout:
                continue
            except OSError:
                if not self.running:
                    break
                continue
            try:
                self.handle_datagram(data.decode("utf-8", "ignore"), addr)
            except Exception as exc:  # never let one bad packet kill the loop
                self.log("Error handling packet: %s" % exc)

    def _beacon_loop(self):
        while self.running:
            for ip in all_local_ips():
                msg = ("AIRGLIDE_BEACON:%s:%s:%d" % (self.host, ip, self.port)).encode()
                destinations = {"255.255.255.255", ip.rsplit(".", 1)[0] + ".255"}
                try:
                    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
                    s.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
                    s.bind((ip, 0))     # send out of THIS adapter, so every network gets a beacon
                    for dest in destinations:
                        try:
                            s.sendto(msg, (dest, DISCOVERY_PORT))   # discovery port only!
                        except OSError:
                            pass
                    s.close()
                except OSError:
                    pass
            for _ in range(15):          # 1.5 s, but stop quickly
                if not self.running:
                    return
                time.sleep(0.1)

    # ---- packet handling ----
    def handle_datagram(self, text, addr, now=None):
        text = text.strip()
        if text.startswith("AIRGLIDE_DISCOVERY_PING"):
            offer = "AIRGLIDE_SERVER_OFFER:%s:%s:%d:O%s:M%s" % (
                self.host, primary_ip(addr[0]), self.port, get_platform_tag(), get_lan_mac()
            )
            self._reply(offer, addr)
            self.log("Discovery ping from %s answered" % addr[0])
            return

        pkt = parse_packet(text)
        if pkt is None:
            return
        self.total_packets += 1

        if not self.lock.accept(pkt.dev_id, addr[0], now):
            self.blocked_packets += 1
            t = time.time()
            if t - self._last_block_log > 5:
                self._last_block_log = t
                self.log("Ignored phone %s (%s): locked to %s. Press 'Release phone' to switch."
                         % (pkt.dev_id, addr[0], self.lock.dev_id))
            return

        if pkt.cmd == "P":
            if self.lock.name != pkt.name:
                self.lock.name = pkt.name
                self.log("Phone connected: %s (%s)" % (pkt.name, addr[0]))
            rw, rh = self.backend.screen_resolution(1)
            sc = self.backend.screen_count()
            ctx = get_active_app_context()
            self._reply(
                "AIRGLIDE_ACK:%s:%d:100:1:0:0:%dx%d:S%d:C%s:O%s:M%s"
                % (self.host, self.port, rw, rh, sc, ctx, get_platform_tag(), get_lan_mac()),
                addr,
            )
            return

        if pkt.cmd == "X":
            old_name = self.lock.name or pkt.dev_id
            self.lock.release()
            self._reply("AIRGLIDE_DISCONNECTED:%s:%d" % (self.host, self.port), addr)
            self.log("Phone disconnected: %s (%s)" % (old_name, addr[0]))
            return

        self.dispatch(pkt)

    def _reply(self, text, addr):
        try:
            if self.sock is not None:
                self.sock.sendto(text.encode(), addr)
        except OSError:
            pass

    def dispatch(self, pkt):
        b, cmd, p = self.backend, pkt.cmd, pkt.payload
        try:
            if cmd == "M":
                dx, dy = p.split(",")
                b.move(round(float(dx)), round(float(dy)))
            elif cmd == "C":
                b.click(p)
            elif cmd == "D":
                b.button(p, True)
            elif cmd == "U":
                b.button(p, False)
            elif cmd == "S":
                n = round(float(p))
                if n:
                    b.scroll(n)
            elif cmd == "K":
                b.key(p)
            elif cmd == "T":
                b.text(unescape_text(p))
            elif cmd == "A":
                b.action(p)
            elif cmd == "J":
                b.display_jump(p)
            elif cmd == "N":
                parts = p.split(",")
                disp = int(parts[2]) if len(parts) >= 3 else 1
                b.move_abs(float(parts[0]), float(parts[1]), disp)
            elif cmd == "O":
                parts = p.split(",")
                btn = parts[2] if len(parts) > 2 else "L"
                disp = int(parts[3]) if len(parts) >= 4 else 1
                b.click_abs(float(parts[0]), float(parts[1]), btn, disp)
            elif cmd == "Q":
                b.release_all()
            elif cmd == "B":
                b.clipboard(p)
            elif cmd == "W":
                try:
                    b.tab_switch(int(p))
                except ValueError:
                    pass
        except ValueError:
            pass    # malformed numbers: ignore the packet


# --------------------------------------------------------------------------------------
# GUI
# --------------------------------------------------------------------------------------
def run_gui(engine, backend_name):
    import tkinter as tk
    from tkinter import filedialog, messagebox

    log_queue = queue.Queue()
    engine.log = lambda msg: log_queue.put("[%s] %s" % (time.strftime("%H:%M:%S"), msg))

    bg, card, border = "#09090B", "#18181B", "#2E2E33"
    root = tk.Tk()
    root.title("AirGlide Remote")
    root.geometry("640x560")
    root.minsize(540, 480)
    root.configure(bg=bg)

    ico_path = os.path.join(os.path.dirname(__file__), "Resources", "app_icon.ico")
    if os.path.exists(ico_path):
        try:
            root.iconbitmap(ico_path)
        except Exception:
            pass

    header = tk.Frame(root, bg=bg)
    header.pack(fill="x", padx=18, pady=(16, 8))
    tk.Label(header, text="AirGlide Desktop", font=("Segoe UI", 16, "bold"), fg="#FAFAFA", bg=bg).pack(side="left")
    status = tk.Label(header, text="", font=("Segoe UI", 9, "bold"), bg=card, padx=10, pady=4)
    status.pack(side="right")

    ip_card = tk.Frame(root, bg=card, highlightbackground=border, highlightthickness=1, padx=16, pady=12)
    ip_card.pack(fill="x", padx=18, pady=6)
    tk.Label(ip_card, text="TYPE THIS IN THE PHONE APP IF IT IS NOT FOUND AUTOMATICALLY",
             font=("Segoe UI", 8, "bold"), fg="#71717A", bg=card).pack(anchor="w")
    row = tk.Frame(ip_card, bg=card)
    row.pack(fill="x", pady=(4, 2))
    ip_label = tk.Label(row, text=primary_ip(), font=("Consolas", 22, "bold"), fg="#FAFAFA", bg=card)
    ip_label.pack(side="left")
    tk.Label(row, text=":%d" % engine.port, font=("Consolas", 15), fg="#A1A1AA", bg=card).pack(side="left", padx=(4, 12))

    def copy_ip():
        root.clipboard_clear()
        root.clipboard_append(ip_label.cget("text"))

    tk.Button(row, text="Copy IP", relief="flat", bg=border, fg="#FAFAFA", padx=10, command=copy_ip).pack(side="left")
    others = tk.Label(ip_card, text="", font=("Segoe UI", 8), fg="#71717A", bg=card)
    others.pack(anchor="w")
    tk.Label(ip_card, text="Phone and laptop must be on the SAME Wi-Fi (or the phone's hotspot).",
             font=("Segoe UI", 8), fg="#22C55E", bg=card).pack(anchor="w", pady=(4, 0))

    dev_card = tk.Frame(root, bg=card, highlightbackground=border, highlightthickness=1, padx=16, pady=10)
    dev_card.pack(fill="x", padx=18, pady=6)
    tk.Label(dev_card, text="ACTIVE PHONE", font=("Segoe UI", 8, "bold"), fg="#71717A", bg=card).pack(anchor="w")
    dev_label = tk.Label(dev_card, text="Waiting for the phone...", font=("Segoe UI", 11, "bold"), fg="#A1A1AA", bg=card)
    dev_label.pack(anchor="w", pady=(2, 0))
    stats = tk.Label(dev_card, text="", font=("Segoe UI", 9), fg="#71717A", bg=card)
    stats.pack(anchor="w")
    tk.Label(dev_card, text="Input: " + backend_name, font=("Segoe UI", 8), fg="#71717A", bg=card).pack(anchor="w")

    log_frame = tk.Frame(root, bg=card, highlightbackground=border, highlightthickness=1)
    log_frame.pack(fill="both", expand=True, padx=18, pady=6)
    log_list = tk.Listbox(log_frame, bg=card, fg="#A1A1AA", font=("Consolas", 9), borderwidth=0, highlightthickness=0)
    log_list.pack(fill="both", expand=True, padx=8, pady=8)

    bottom = tk.Frame(root, bg=bg)
    bottom.pack(fill="x", padx=18, pady=(4, 14))
    toggle_btn = tk.Button(bottom, text="Stop", relief="flat", bg=border, fg="#FAFAFA", padx=14, pady=4)
    toggle_btn.pack(side="left")

    def toggle():
        if engine.running:
            engine.stop()
        else:
            try:
                engine.start()
            except OSError as exc:
                messagebox.showerror("AirGlide", "Cannot listen on UDP port %d:\n%s" % (engine.port, exc))

    def queue_files():
        paths = filedialog.askopenfilenames(title="Select files to send to your phone")
        for path in paths:
            engine.add_outgoing_file(path)

    def copy_pair_link():
        ip = primary_ip()
        link = "airglide://pair?ip=%s&port=%d&name=%s&os=%s&mac=%s" % (ip, engine.port, engine.host, get_platform_tag(), get_lan_mac())
        root.clipboard_clear()
        root.clipboard_append(link)
        engine.log("Pair link copied to clipboard")

    toggle_btn.configure(command=toggle)
    tk.Button(bottom, text="Send Files", relief="flat", bg="#0EA5E9", fg="#FFFFFF", padx=10, pady=4,
              font=("Segoe UI", 9, "bold"), command=queue_files).pack(side="left", padx=6)
    tk.Button(bottom, text="Copy Pair Link", relief="flat", bg="#6366F1", fg="#FFFFFF", padx=10, pady=4,
              font=("Segoe UI", 9, "bold"), command=copy_pair_link).pack(side="left", padx=2)
    tk.Button(bottom, text="Release Phone", relief="flat", bg="#2D1414", fg="#F87171", padx=10, pady=4,
              font=("Segoe UI", 9, "bold"), command=engine.lock.release).pack(side="left", padx=6)
    tk.Button(bottom, text="Clear log", relief="flat", bg=card, fg="#A1A1AA", padx=10, pady=4,
              command=lambda: log_list.delete(0, tk.END)).pack(side="left")

    ticks = [0]

    def refresh():
        while True:
            try:
                log_list.insert(0, log_queue.get_nowait())
            except queue.Empty:
                break
        if log_list.size() > 80:
            log_list.delete(80, tk.END)
        if engine.running:
            status.configure(text="● LISTENING (%d)" % engine.port, fg="#22C55E")
            toggle_btn.configure(text="Stop")
        else:
            status.configure(text="● STOPPED", fg="#EF4444")
            toggle_btn.configure(text="Start")
        ticks[0] += 1
        if ticks[0] % 10 == 1:      # network lookups are slowish: refresh every ~5 s
            ip = primary_ip()
            ip_label.configure(text=ip)
            extra = [x for x in all_local_ips() if x != ip]
            others.configure(text=("Other adapters: " + ", ".join(extra)) if extra else "")
        lock = engine.lock
        if lock.dev_id and time.time() - lock.last_seen < CONTROLLER_TIMEOUT:
            dev_label.configure(text="Connected: %s" % (lock.name or lock.dev_id), fg="#22C55E")
            stats.configure(text="%d packets  •  IP %s  •  ignored from other phones: %d"
                            % (lock.packets, lock.ip, engine.blocked_packets))
        else:
            dev_label.configure(text="Waiting for the phone...", fg="#A1A1AA")
            stats.configure(text="%d packets received in total" % engine.total_packets)
        root.after(500, refresh)

    def on_close():
        engine.stop()
        root.destroy()

    root.protocol("WM_DELETE_WINDOW", on_close)
    refresh()
    root.mainloop()


def run_console(engine):
    print("AirGlide receiver is running. Press Ctrl+C to quit.")
    try:
        while True:
            time.sleep(1)
    except KeyboardInterrupt:
        engine.stop()


def main():
    parser = argparse.ArgumentParser(description="AirGlide desktop receiver")
    parser.add_argument("--port", type=int, default=DEFAULT_PORT)
    parser.add_argument("--nogui", action="store_true", help="console mode")
    parser.add_argument("--dry-run", action="store_true", help="do not move the real mouse; print actions")
    args = parser.parse_args()

    backend, backend_name = make_input_backend(args.dry_run)
    engine = ReceiverEngine(backend, port=args.port)
    try:
        engine.start()
    except OSError as exc:
        sys.exit("Cannot listen on UDP port %d: %s\n(Is another AirGlide receiver already running?)" % (args.port, exc))

    print("Input back-end:", backend_name)
    if args.nogui:
        run_console(engine)
        return
    try:
        import tkinter  # noqa: F401
        run_gui(engine, backend_name)
    except ImportError:
        print("tkinter not available - running in console mode.")
        run_console(engine)


if __name__ == "__main__":
    main()
