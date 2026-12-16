# ImeAutoSwitcher

<p align="center">
  <img src="https://raw.githubusercontent.com/Marukon/ImeAutoSwitcher/main/art/logo.png" width="100" height="100" alt="ImeAuto Logo" />
</p>

<p align="center">
  <b>Android 应用感知输入法自动无感切换模块</b><br>
  <sub>Per-app keyboard rules for Android, powered by LSPosed.</sub>
</p>

<p align="center">
  <a href="https://github.com/Xposed-Modules-Repo/io.github.marukon.imeauto/releases"><img src="https://img.shields.io/badge/Release-LSPosed%20Repo-blue?style=flat-square&logo=android" alt="Download Release" /></a>
  <a href="https://github.com/libxposed"><img src="https://img.shields.io/badge/LibXposed-API%20102-brightgreen?style=flat-square" alt="LibXposed API 102" /></a>
  <img src="https://img.shields.io/badge/Android-11--16%20(ColorOS%2016)-orange?style=flat-square" alt="Android Compatibility" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache%202.0-lightgrey?style=flat-square" alt="License" /></a>
</p>

---

### 🔗 快捷导航与入口

> 📥 **下载安装包 (LSPosed 官方仓库)**  
> 所有正式版本与 APK 安装包均在此发布：  
> 👉 [前往 LSPosed 官方 Release 页面下载](https://github.com/Xposed-Modules-Repo/io.github.marukon.imeauto/releases)

> 💬 **问题反馈与开发建议 (原始主仓库)**  
> 遇到兼容性问题、功能建议或提交 PR：  
> 👉 [前往主仓库提交 Issue](https://github.com/Marukon/ImeAutoSwitcher/issues)

> 💻 **项目源码仓库**  
> 主开发仓库：[Marukon/ImeAutoSwitcher](https://github.com/Marukon/ImeAutoSwitcher)  
> 官方分发仓库：[Xposed-Modules-Repo/io.github.marukon.imeauto](https://github.com/Xposed-Modules-Repo/io.github.marukon.imeauto)

---

### 🌟 核心特性

- **为应用分配键盘**：打开指定应用时切换到专属输入法，离开后可以恢复切换前的键盘或指定的回退输入法。
- **保持当前输入法**：进入这类应用时保留当前键盘。输入法应用默认采用此行为，避免打开键盘设置时来回切换。
- **密码输入法**：可单独指定密码类输入框使用的输入法；退出密码框后继续遵循当前应用规则。该功能只负责切换，不能保证所选输入法本身可信或安全。
- **分组管理**：多个应用可以共用一个分组；修改分组的目标键盘，成员应用随之更新。
- **即时调整**：系统框架加载模块后可直接修改规则，无需再次重启。模块由前台应用和输入焦点事件驱动，无需常驻应用服务。

---

### 📱 兼容性与运行环境

- **已实测验证系统**：
  - **OnePlus 12 (一加 12)**：ColorOS 16 (Android 16，SDK 36) + KernelSU + LSPosed，实测功能完整稳定。
- **其他系统说明**：
  - APK 最低支持 Android 11（API 30）。系统服务适配取决于 Android 版本和厂商 ROM；遇到切换问题可在 [Issues](https://github.com/Marukon/ImeAutoSwitcher/issues) 附上机型、系统和模块日志。
- **环境要求**：
  - Root 方案：KernelSU / APatch / Magisk
  - 框架版本：LSPosed（建议使用 LSPosed Modern 或支持 API 102 的版本）

---

### 🚀 安装与使用

1. 前往 [LSPosed 官方 Releases 页面](https://github.com/Xposed-Modules-Repo/io.github.marukon.imeauto/releases) 下载最新的 `app-release.apk` 并安装。
2. 打开 LSPosed 管理器启用模块（推荐作用域为默认的 `系统框架 (android)` 与 `ImeAutoSwitcher`）。
3. 重启设备激活模块（系统服务级 Hook 需在开机初期载入）。
4. 打开 **ImeAutoSwitcher** 应用：
   - 设定全局默认输入法（如常用的日常输入法）；
   - 在应用列表中为目标应用（如微信）分配专属输入法（如豆包输入法）；
   - 可在顶部「密码输入法」中为密码框单独指定键盘；留空时仍按应用规则处理；
   - 在「已设规则」里可找到单独指定键盘、保持当前输入法和使用分组的应用。选回「使用默认规则」即可移除应用规则。

例如：从微信的专属键盘进入采用默认规则的浏览器，会恢复回退键盘。若浏览器设为「保持当前输入法」，则继续使用微信的键盘，直到进入采用默认规则的普通应用。

---

### 可选设置

- **同步剪贴板**（默认关闭）：在右上角「更多设置」中开启后，切换键盘时可向当前输入法补发错过的剪贴板变更通知。关闭此项或暂停自动切换会清空待补发记录；重新开启后仅处理新的复制事件。
- **输入法切换复检**（默认关闭）：如果专属键盘刚切换就被系统改回，可开启此项。模块会在切换后约 250 毫秒检查结果，输入焦点再次变化时也会对专属键盘限频复查。

### 🛠️ 架构设计

```text
[ App 控制台 (Jetpack Compose) ]
             │
             │ 保存规则配置
             ▼
[ Settings.Global / 系统配置管道 ] (io_github_marukon_imeauto_config)
             │
             │ ContentObserver 实时热载入
             ▼
[ system_server (UID 1000) ]
  ├── 内存并发规则表 (ConcurrentHashMap)
  ├── 焦点监听: TaskFragment.setResumedActivity
  ├── 守卫复检: IMMS.startInputOrWindowGainedFocus
  └── 调度生效: Settings.Secure + 反射 IMMS 原生切换
```

---

### 📄 开源协议

本项目基于 [Apache License 2.0](LICENSE) 协议开源。
