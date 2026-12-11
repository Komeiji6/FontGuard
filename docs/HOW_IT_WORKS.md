# FontGuard 工作原理

## 1. 问题

MIUI / HyperOS 的主题管理器会定期检查第三方主题和字体是否仍然有“使用权”。检查通过一条定时广播触发：

```text
miui.intent.action.CHECK_TIME_UP
```

在 HyperOS 上，它大约每 **8 小时**触发一次（AlarmManager 的 `repeatInterval` 为 `28800000` 毫秒）。如果检查发现试用到期，系统会把 `/data/system/theme/fonts/` 下的第三方字体换回默认字体。

## 2. 关键点：它是有序广播

Android 的有序广播按 receiver 的 `priority` 从高到低依次投递。任何一个 receiver 调用 `abortBroadcast()`，后面的 receiver 就收不到。

HyperOS 的系统 receiver 注册在 `system_server` 里，优先级是默认的 `0`。FontGuard 动态注册一个 receiver，把优先级设为 `999`：

```java
IntentFilter filter = new IntentFilter();
filter.addAction("miui.intent.action.CHECK_TIME_UP");
filter.addAction("miui.intent.action.CHECK_THEME_UPDATE");
filter.setPriority(999);
registerReceiver(receiver, filter);

// onReceive:
if (isOrderedBroadcast()) {
    abortBroadcast();
}
```

投递顺序：

```text
FontGuard（999） -> system_server（0）
        |
        +-- abortBroadcast()
                |
                +-- system_server 收不到，字体不还原
```

## 3. 为什么需要无障碍服务

动态 receiver 只在进程活着的时候有效。普通后台进程很容易被 HyperOS 杀掉，所以 FontGuard 用无障碍服务作为“常驻载体”：

- 系统会绑定无障碍服务，进程优先级较高；
- 服务本身不读取屏幕内容：`canRetrieveWindowContent=false`；
- 只监听 `typeWindowStateChanged`，但实际上 `onAccessibilityEvent` 是空实现；
- 真正的任务是在 `onServiceConnected()` 里启动前台服务并注册 receiver。

这就是为什么“字体保护”工具会要求无障碍权限：它要的不是读屏，而是一个不容易被杀的进程。

## 4. 前台服务与保活

`GuardService` 是一个 `specialUse` 前台服务，通知内容：

```text
字体守护
守护运行中
```

它负责：

- 让进程在最近任务/后台时仍然存活；
- 在服务被系统重启后重新注册 receiver；
- 配合 `BootReceiver`、电池优化白名单使用。

## 5. Shizuku 是可选的

手动在系统设置里开启无障碍即可，不需要 Shizuku、Root 或电脑。

如果设备上已经运行 Shizuku，可以点「授权 Shizuku」→「Shizuku 一键开启」。App 会以 shell 身份执行：

```sh
settings put secure enabled_accessibility_services "<原有服务>:io.github.fontguard/io.github.fontguard.GuardAccessibilityService"
settings put secure accessibility_turn_off_skip_package "<原有值>:io.github.fontguard"
settings put secure accessibility_enabled 1
cmd deviceidle whitelist +io.github.fontguard
```

Shizuku 只用于写入这些设置，不参与日常的广播拦截。授权是 App 内弹出的 Shizuku 权限对话框，不需要 ADB。

## 6. 如何验证

```bash
# 看 FontGuard 注册的 receiver 和优先级
adb shell dumpsys activity broadcasts | grep -A 6 fontguard

# 看系统下一次字体校验时间
adb shell dumpsys alarm | grep -A 6 CHECK_TIME_UP

# 看拦截日志
adb shell logcat -s FontGuard
```

`abortBroadcast()` 只对有序广播有效，而 `am broadcast` 在部分 ROM 上不支持 `--ordered`。观察 logcat 里的 `intercepted` 日志和字体是否被还原，是最直接的验证方式。不要在真机上随手发真实广播，除非你确认有其它拦截器兜底。

## 7. 失效条件

- App 被强行停止 / 无障碍被关闭 / 进程被杀；
- 系统改成普通广播，或调整了 receiver 优先级；
- 系统升级后把广播 action 改名；
- Android 16+ 对跨进程广播顺序的限制发生变化。

## 8. 隐私

- 没有 `INTERNET` 权限；
- 不读取屏幕内容；
- Shizuku 只用于写入无障碍开关，不传输数据；
- 不收集应用列表、位置、联系人、设备标识；
- 只把启用开关保存在本机 `SharedPreferences`。