# 字体守护 · FontGuard

一个**轻量、开源、不联网**的 HyperOS / MIUI 字体防还原工具。导入字体使用Font3。


> 小米主题管理器默认每 8 小时检查一次主题/字体试用是否到期。到期后，第三方字体会被自动还原成系统默认字体。FontGuard 用无障碍服务常驻一个高优先级广播接收器，在系统发出 `miui.intent.action.CHECK_TIME_UP` 时调用 `abortBroadcast()`，让系统收不到这条有序广播，从而保住你的字体。

## 下载

[下载最新 APK](https://github.com/Komeiji6/FontGuard/releases/latest)

## 特点

- **很小**：纯 Java + 原生 Android API，不依赖 AndroidX 运行时，无 Kotlin；唯一的第三方库是 Shizuku API（可选），APK 通常小于 100 KB。
- **不联网**：没有 `INTERNET` 权限，不采集、不上传任何数据。
- **不读屏**：无障碍服务配置为 `canRetrieveWindowContent=false`，只作为常驻载体，不读取屏幕内容。
- **不 Root**：可以用 Shizuku 一键开启无障碍；没有 Shizuku 也能手动开启。
- **跟随系统深浅色**：自动匹配系统的深色 / 浅色模式。
- **开源**：MIT License，随意修改、分发。

## 工作原理

```text
HyperOS 每 8 小时发一次
miui.intent.action.CHECK_TIME_UP（有序广播）
        │
        ├── FontGuard 的 receiver（priority 999）先收到
        │       └── abortBroadcast()
        │
        └── system_server 的 receiver（priority 0）收不到
                └── 主题管理器不执行字体还原
```

关键点：

1. 广播必须是**有序广播**，`abortBroadcast()` 才有效。
2. FontGuard 的动态 receiver 优先级设为 **999**，高于系统 receiver 的默认优先级 0。
3. 接收器必须一直活着，所以用**无障碍服务 + 前台服务 + 常驻通知**保活。
4. 当前版本监听：
   - `miui.intent.action.CHECK_TIME_UP`
   - `miui.intent.action.CHECK_THEME_UPDATE`

更详细的分析见 [`docs/HOW_IT_WORKS.md`](docs/HOW_IT_WORKS.md)。

## 使用

1. 安装 APK。
2. 开启无障碍，二选一：
   - **有 Shizuku（推荐）**：点「授权 Shizuku」→ 在 Shizuku 弹窗点「允许」→ 回到 App 点「Shizuku 一键开启」。
   - **没有 Shizuku**：点「开启无障碍」，在系统列表里点「字体守护」并打开开关。
3. 建议同时：
   - 允许通知（Android 13+）；
   - 点击「关闭电池优化」；
   - 点击「自启动」，允许自启动 / 后台运行；
   - 在最近任务里给 App 加锁（如果系统支持）。
4. 重新应用你的第三方字体。之后每 8 小时的系统校验会被拦截，字体不再被还原。

## Shizuku（可选，推荐）

Shizuku 只用于**一键写入无障碍和保活设置**，不参与日常拦截：

1. 确保 Shizuku 已启动（无线调试或 Root 启动都可以）。
2. 在 App 里点「授权 Shizuku」，在 Shizuku 弹窗点「允许」。
3. 点「Shizuku 一键开启」，App 会以 shell 身份执行：

   ```sh
   settings put secure enabled_accessibility_services "<原有服务>:io.github.fontguard/io.github.fontguard.GuardAccessibilityService"
   settings put secure accessibility_turn_off_skip_package "<原有值>:io.github.fontguard"
   settings put secure accessibility_enabled 1
   cmd deviceidle whitelist +io.github.fontguard
   ```

不需要电脑，也不需要 ADB。没有 Shizuku 时，随时可以走上面的手动开启。

## 构建

### 方式一：Android Studio

用 Android Studio 打开项目，直接 Run / Build APK 即可。项目使用：

- `compileSdk 35`
- `minSdk 26`
- `targetSdk 35`
- Java 8 兼容

### 方式二：命令行（不依赖 Gradle）

仓库自带 `build.ps1`，只需要 JDK 17 + Android SDK（platform 35 + build-tools 35.0.0）：

```powershell
.\build.ps1 -Jdk "C:\path\to\jdk-17" -Sdk "C:\path\to\android-sdk"
```

脚本会依次执行 `aapt2 → javac → d8 → zipalign → apksigner`，输出：

```text
FontGuard-1.0.0.apk
```

如果你已经设置好 `JAVA_HOME` 和 `ANDROID_SDK_ROOT`，也可以直接：

```powershell
.\build.ps1
```

Shizuku API 13.1.5 由 Gradle 从 Maven Central 获取；`build.ps1` 首次运行会自动下载并解包到 `app/libs/shizuku/`。该目录下的 jar 是构建缓存，不提交到仓库。第三方许可证见 [`THIRD-PARTY-NOTICES.md`](THIRD-PARTY-NOTICES.md)。

## 限制

- 只适用于 **MIUI / HyperOS**，其它 ROM 没有这条广播。
- 依赖系统的广播是**有序广播**；如果未来系统改成普通广播，`abortBroadcast()` 会失效。
- 如果 App 被强行停止、无障碍被关闭、或进程被系统杀死，下一次校验仍会还原字体。
- Android 16+ 不保证跨进程广播顺序；不同机型/版本可能需要调整优先级。
- Shizuku 一键开启使用 Shizuku 13.x 的私有 `newProcess`；如果未来 Shizuku 改了实现，可能失效，届时手动开启无障碍即可。
- 本项目不修改系统字体文件，也不提供字体；它只负责阻止系统还原。

## 隐私

- 没有 `INTERNET` 权限。
- 不读取屏幕内容，不收集应用列表、位置、联系人、设备标识等任何数据。
- 启用开关只保存在本机 `SharedPreferences`。

## 许可证

MIT License，详见 [`LICENSE`](LICENSE)。
