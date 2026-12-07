import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE = "io.github.marukon.imeauto"
OUT = Path("ui-check")
OUT.mkdir(exist_ok=True)


def adb(*args):
    return subprocess.check_output(["adb", *args], timeout=30)


def launch():
    adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.ui.MainActivity")


def shot(name):
    (OUT / (name + ".png")).write_bytes(adb("exec-out", "screencap", "-p"))


def locate(test):
    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
        raw = adb("exec-out", "cat", "/sdcard/window.xml")
        tree = ET.fromstring(raw)
        for node in tree.iter("node"):
            a = node.attrib
            if a["package"] == PACKAGE and test(a):
                return a
        time.sleep(0.4)
    (OUT / "last-window.xml").write_bytes(raw)
    raise AssertionError("Expected control not visible")


def find(label):
    print("Looking for:", label, flush=True)
    return locate(lambda a: label in a["text"] or label in a["content-desc"])


def tap(node):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node["bounds"]))
    adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))


def check():
    adb("install", "-r", "apk/ImeAutoSwitcher-debug.apk")
    launch()
    find("应用规则")
    package_pattern = re.compile(r"\b[a-z]\w*(?:\.\w+){2,}\b")
    first = locate(lambda a: package_pattern.search(a["text"]) is not None)
    app_package = package_pattern.search(first["text"]).group()
    shot("01-rules")
    tap(find("更多设置"))
    find("已关闭 · 使用系统剪贴板通知")
    tap(find("同步剪贴板"))
    find("已开启 · 切换后通知当前键盘")
    adb("shell", "am", "force-stop", PACKAGE)
    launch()
    tap(find("更多设置"))
    find("已开启 · 切换后通知当前键盘")
    tap(find("同步剪贴板"))
    find("已关闭 · 使用系统剪贴板通知")
    adb("shell", "input", "keyevent", "4")
    tap(locate(lambda a: a["text"] == "自动切换"))
    find("已暂停 · 已保存的规则会保留")
    adb("shell", "am", "force-stop", PACKAGE)
    launch()
    find("已暂停 · 已保存的规则会保留")
    tap(locate(lambda a: a["text"] == "自动切换"))
    tap(find(app_package))
    find("使用默认规则")
    shot("02-app-rule")
    tap(find("管理分组"))
    tap(find("完成"))
    find("使用默认规则")
    tap(find("保持当前输入法"))
    tap(find("已设规则"))
    find(app_package)
    find("保持当前输入法")
    tap(find(app_package))
    tap(find("使用默认规则"))
    find("还没有为应用设置规则")
    tap(find("回退输入法"))
    find("切换前的输入法")
    shot("03-fallback")
    tap(find("取消"))
    tap(find("应用分组"))
    tap(find("新建分组"))
    tap(locate(lambda a: a["class"] == "android.widget.EditText"))
    adb("shell", "input", "text", "Office")
    adb("shell", "input", "keyevent", "66")
    tap(locate(lambda a: a["text"] == "创建"))
    tap(find("Office"))
    tap(find("保持当前输入法"))
    find("Office")
    find("保持当前输入法")
    shot("04-groups")
    tap(find("删除"))
    tap(find("取消"))
    find("Office")
    tap(find("删除"))
    tap(find("删除分组"))
    find("暂无自定义分组")
    print("Verified pause persistence, app rules, filters, fallback picker and group edit/delete.")


try:
    check()
except Exception:
    shot("failure")
    raise
