"""Drives the app on an emulator: upgrades from the previous version, uses the features, saves screenshots."""
import re, subprocess, sys, time, os, xml.etree.ElementTree as ET

PKG = "app.sunslate.planner"
OUT = "screens"
os.makedirs(OUT, exist_ok=True)


def adb(*args, check=True):
    return subprocess.run(["adb", *args], capture_output=True, check=check).stdout


def shot(name):
    time.sleep(1.5)
    open(f"{OUT}/{name}.png", "wb").write(adb("exec-out", "screencap", "-p"))


def nodes():
    for _ in range(6):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
        try:
            return list(ET.fromstring(adb("exec-out", "cat", "/sdcard/ui.xml")).iter("node"))
        except ET.ParseError:
            time.sleep(1)
    raise SystemExit("could not read the screen")


def find(label):
    for n in nodes():
        if n.get("text") == label or n.get("content-desc") == label:
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
            return (x1 + x2) // 2, (y1 + y2) // 2
    return None


def tap(label, required=True):
    for _ in range(4):
        at = find(label)
        if at:
            adb("shell", "input", "tap", str(at[0]), str(at[1]))
            time.sleep(1)
            return True
        time.sleep(1)
    if required:
        shot("failure")
        raise SystemExit(f"not on screen: {label}")
    return False


def type_text(text):
    adb("shell", "input", "text", text.replace(" ", "%s"))
    time.sleep(0.5)


def hide_keyboard():
    if b"mInputShown=true" in adb("shell", "dumpsys", "input_method"):
        adb("shell", "input", "keyevent", "4")  # Back closes the keyboard only
        time.sleep(1)


def launch():
    adb("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity")
    time.sleep(3)


def expect(label):
    if not find(label):
        shot("failure")
        raise SystemExit(f"expected on screen: {label}")


# Before: the previous release, with one task created through its own UI.
adb("install", "-r", "before.apk")
launch()
tap("+ Add"); tap("Task"); tap("What needs doing?"); type_text("Upgrade check"); hide_keyboard()
tap("SAVE", required=False) or tap("Save")
shot("before-1-home")
tap("Calendar"); shot("before-2-calendar")

# After: install the new build over it, so existing data has to survive.
adb("install", "-r", "Sunslate.apk")
adb("logcat", "-c")
launch()
time.sleep(5)  # onboarding waves settle before the screen can be read
shot("01-onboarding")
tap("Continue"); shot("02-onboarding-week")
tap("Continue"); shot("03-onboarding-tips")
tap("Start planning")
expect("Upgrade check")
shot("04-today")
tap("Add"); shot("05-quick-menu")
tap("New task"); tap("What needs doing?"); type_text("Write the weekly report"); hide_keyboard()
shot("06-new-task")
tap("More options", required=False); shot("07-task-options")
for _ in range(3):
    if tap("Save", required=False):
        break
    adb("shell", "input", "swipe", "500", "1800", "500", "700")
expect("Write the weekly report")
tap("Mark complete: Upgrade check"); shot("08-completed")
tap("Undo", required=False)
tap("Add"); tap("New habit"); tap("Habit name"); type_text("Read ten pages"); hide_keyboard(); tap("Save")
tap("Plan"); shot("09-plan-day")
tap("Suggest a plan"); shot("10-suggestion")
tap("Apply plan")
shot("11-planned")
tap("Month"); shot("12-plan-month")
tap("Habits"); tap("Mark complete: Read ten pages"); shot("13-habits")
tap("Progress"); shot("14-progress")
tap("Today"); tap("Settings"); shot("15-settings")
tap("Today"); tap("Notes"); shot("16-notes-empty")

adb("shell", "cmd", "uimode", "night", "yes")
time.sleep(2)
tap("Today"); shot("17-dark-today")
tap("Plan"); shot("18-dark-plan")

# Slow the animations down to catch the gooey navigation between two tabs.
adb("shell", "cmd", "uimode", "night", "no")
time.sleep(2)
tap("Today")
target = find("Progress")
adb("shell", "settings", "put", "global", "animator_duration_scale", "10")
adb("shell", "am", "force-stop", PKG)
launch()
time.sleep(4)
adb("shell", "input", "tap", str(target[0]), str(target[1]))
time.sleep(0.6)
open(f"{OUT}/20-gooey-mid.png", "wb").write(adb("exec-out", "screencap", "-p"))
adb("shell", "cmd", "uimode", "night", "yes")

# Reduced motion, large text and rapid tab switching.
adb("shell", "settings", "put", "global", "animator_duration_scale", "0")
adb("shell", "settings", "put", "system", "font_scale", "1.3")
adb("shell", "am", "force-stop", PKG)
launch()
tabs = [find(t) for t in ("Today", "Plan", "Habits", "Progress")]
for _ in range(10):
    for x, y in tabs:
        adb("shell", "input", "tap", str(x), str(y))
tap("Today"); shot("19-large-text-reduced-motion")

log = adb("logcat", "-d").decode(errors="replace")
open(f"{OUT}/logcat.txt", "w").write(log)
open(f"{OUT}/gfxinfo.txt", "wb").write(adb("shell", "dumpsys", "gfxinfo", PKG))
if "FATAL EXCEPTION" in log:
    print(log[log.index("FATAL EXCEPTION"):][:4000])
    sys.exit(1)
print("PASS")
