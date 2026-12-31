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
        for _ in range(3):  # wait for a moving control to settle before tapping it
            if not at:
                break
            time.sleep(0.5)
            again = find(label)
            if again == at:
                break
            at = again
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
    if b"FATAL EXCEPTION" in adb("logcat", "-d", "-s", "AndroidRuntime:E"):
        print(adb("logcat", "-d", "-s", "AndroidRuntime:E").decode(errors="replace")[-4000:])
        raise SystemExit("the app crashed")
    adb("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity")
    time.sleep(3)


def expect(label):
    if not find(label):
        shot("failure")
        raise SystemExit(f"expected on screen: {label}")


def screen(name):
    open(f"{OUT}/{name}.png", "wb").write(adb("exec-out", "screencap", "-p"))


def save():
    hide_keyboard()
    for _ in range(3):
        if tap("Save", required=False):
            return
        adb("shell", "input", "swipe", "500", "1800", "500", "700")
    shot("failure")
    raise SystemExit("no Save button")


def scroll_to(label, tries=8):
    for _ in range(tries):
        if find(label):
            return tap(label)
        adb("shell", "input", "swipe", "500", "1700", "500", "700")
        time.sleep(1)
    shot("failure")
    raise SystemExit(f"not found by scrolling: {label}")


def setting(namespace, key, value):
    adb("shell", "settings", "put", namespace, key, value)


def restart():
    adb("shell", "am", "force-stop", PKG)
    launch()
    time.sleep(2)


def check_crash():
    log = adb("logcat", "-d").decode(errors="replace")
    if "FATAL EXCEPTION" in log or "ANR in " + PKG in log:
        print(log[-5000:])
        shot("failure")
        raise SystemExit("the app crashed")


# Upgrade from the previous release, keeping its data.
adb("uninstall", PKG, check=False)
adb("install", "-r", "before.apk")
launch()
time.sleep(5)
tap("Skip setup")
tap("New task"); tap("What needs doing?"); type_text("Upgrade check"); save()
adb("install", "-r", "Sunslate.apk")
adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
adb("logcat", "-c")
launch()
expect("Upgrade check")
shot("01-today")

tap("Add"); time.sleep(1)
type_text("Call mom tomorrow 5pm"); shot("02-quick-add")
save()
tap("Start focus"); shot("03-focus")
tap("Start"); time.sleep(3); shot("04-focus-running")
tap("Close"); shot("05-today-focusing")
tap("Open timer"); tap("I finished it"); time.sleep(2); shot("06-finished")
for name in ("Plan", "Habits", "Today"):
    tap(name); shot("07-" + name)
tap("Today"); tap("Your profile"); shot("10-profile")
scroll_to("Long hair"); tap("Long hair"); tap("Violet background"); shot("11-profile-chosen")
for n, look in enumerate(("Beard and glasses", "Headphones", "Afro", "Braids", "Turban", "Ponytail")):
    scroll_to(look); adb("shell", "input", "swipe", "500", "700", "500", "1900"); time.sleep(1); shot(f"11b-look-{n}")
scroll_to("Surprise me"); time.sleep(1); shot("11c-surprise")
adb("shell", "input", "swipe", "500", "900", "500", "1900"); adb("shell", "input", "swipe", "500", "900", "500", "1900"); time.sleep(1)
tap("Your name"); type_text("Thor"); shot("11d-typing"); hide_keyboard()
shot("12-greeting")
setting("system", "font_scale", "1.3"); restart(); shot("12b-greeting-large-text")
tap("Add"); time.sleep(1); type_text("8 Hours Study Focus In Focus Pill"); save(); shot("12c-long-task")
setting("system", "font_scale", "1.0"); restart()
tap("Your profile"); scroll_to("Use my photo"); time.sleep(2); shot("13-photo-picker")
adb("shell", "input", "keyevent", "4"); time.sleep(2)
check_crash()

# The same screens with animation on, which is how a phone runs them.
for key in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
    setting("global", key, "1")
restart()
shot("08-animated-today")
spots = {t: find(t) for t in ("Today", "Plan", "Habits", "Add")}
for name in ("Plan", "Habits", "Today", "Add"):
    if spots[name]:
        adb("shell", "input", "tap", str(spots[name][0]), str(spots[name][1]))
        time.sleep(3)
        screen("09-animated-" + name)
check_crash()
print("PASS")
