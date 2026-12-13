[English](README.en.md)

# Muse 北海道定位（MuseHokkaidoGeo）

[![Build APK](https://github.com/chuzhihang0215-ops/MuseHokkaidoGeo/actions/workflows/build.yml/badge.svg)](https://github.com/chuzhihang0215-ops/MuseHokkaidoGeo/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)

一个 LSPosed 模块，把 **Muse（Meta AI，`com.facebook.aura`）** 的定位固定到日本北海道。

> 仅供学习 Xposed / LSPosed hook 技术使用。请遵守当地法律法规与应用服务条款。

## 功能

- 预设 10 个北海道地点，也支持任意自定义经纬度
- 可调精度、速度、朝向、海拔
- 时间戳恒为「刚刚」，绕过 Muse 的「位置太旧就不用」门槛
- 反向地理编码也回传北海道地址（否则提示词里坐标是北海道、地址是真实所在地，模型会自相矛盾）
- 隐藏 `isFromMockProvider` 标记

## 原理（Muse 19.0.0.18.147 实测）

Muse 的定位链路：

```
HatchLocationProvider.getLocation()            ← 定位中枢
  └─ locationCandidates()
       └─ X.FQN（LocationCache）
            ├─ LocationManager.getLastKnownLocation("gps"/"network")
            └─ GMS 融合定位 requestFreshLocation()
                 └─ LocationResult → Location
```

模块在 **三个层次** 拦截，越往下越稳定：

| 层 | 目标 | 说明 |
|---|---|---|
| 系统类（主力） | `android.location.Location` 的 getter | `getLatitude` / `getLongitude` / `getAltitude` / `getAccuracy` / `getSpeed` / `getBearing` / `getTime` / `getElapsedRealtimeNanos` / `isFromMockProvider`。系统类跨 Muse 版本不变 |
| 系统类（主力） | `LocationManager` | `getLastKnownLocation` 直接返回北海道对象；`isProviderEnabled` / `getAllProviders` / `getBestProvider` 让「GPS 关闭」不触发降级；`requestLocationUpdates` 主动投递一条。这些用 *before* hook：没权限时系统先抛异常，after hook 根本不会执行 |
| 系统类 | `Context.checkCallingOrSelfPermission` / `checkPermission` | 只放行定位三件套（精确/粗略/后台）。Muse 拿不到权限时连取位置那步都不走，光改坐标没用 |
| 系统类 | `Geocoder.getFromLocation` | 地址换成北海道 |
| Muse 混淆类（加固） | `HatchLocationProvider`、`X.Hyv` | 清静态缓存、纠正返回的位置壳、让 provider 状态判断始终「可用」。类名变了会自动跳过 |

为什么主要 hook 系统类：Muse 的业务类是混淆过的（`X.FQN`、`X.Hzw` 这种），一更新就可能改名；而 `android.location.Location` 是系统 API，签名稳定。三层叠加后，就算 Muse 全改了类名，坐标仍然是北海道的。

## 安装

1. 安装 APK
2. 打开 **LSPosed** → 模块 → 启用「Muse 北海道定位」
3. 作用域勾选 **Muse**（模块已声明推荐作用域，默认会勾上）
4. 打开模块 App 选地点（默认札幌）
5. **强制停止 Muse**，重新打开

改设置后都要强制停止 Muse 再打开才生效（模块读设置带 1 秒缓存，但已缓存的旧定位要重启进程才刷新）。

## 验证

在 LSPosed 日志或 logcat 里过滤 `MuseHokkaido`：

```
adb logcat -s MuseHokkaido
```

正常会看到：

```
模块已注入：com.facebook.aura
已 hook Location.getLatitude
已 hook LocationManager.getLastKnownLocation
...
Muse 北海道定位模块加载完成
```

然后在 Muse 里问「我现在在哪」，应该回答北海道相关地点。

## 关于 LSPosed 的「已废弃功能」警告

如果 LSPosed 模块页显示：

> 此模块使用了已废弃且即将移除的功能，请联系作者或考虑替代方案

**v1.3.1 已处理，需要先装新版、打开一次模块 App，再重启 LSPosed 管理器。**

### 判定条件

LSPosed 2.2.0+ 的判定是**两条同时成立**才标记为废弃模块：

1. 模块声明了 `xposedminversion`（即 nsp，旧式模块）
2. 模块 data 目录存在 **others 可读** 的 xml 文件

对应的是旧 `XSharedPreferences` 方案：为了跨进程读设置，模块必须声明 `xposedsharedprefs`
并用 `MODE_WORLD_READABLE` 写 `shared_prefs/settings.xml`。

### 为什么 v1.3.0 修了但警告还在

v1.3.0 改了**代码**（移除声明、改用 ContentProvider），但**设备上那个旧的
`shared_prefs/settings.xml` 还在，权限仍是 664（others 可读）**。
LSPosed 扫的是磁盘上的文件，不是代码，所以警告照旧。

### v1.3.1 的两处修正

| 修正 | 做法 |
|---|---|
| 清掉历史文件权限 | 新增 `PrefsFixer`，模块 App 启动时把 `shared_prefs/*.xml` 收紧为 owner-only（600） |
| 降低 nsp 门槛 | `xposedminversion` 93 → **82**（LSPosed 官方建议值）。本模块只用 `IXposedHookLoadPackage` / `XC_MethodHook` / `XposedBridge.hook*` / `XposedHelpers.find*`，这些 api 54 就存在，82 完全够用 |

### 你现在要做

1. 安装 v1.3.1
2. **打开一次模块 App**（触发 `PrefsFixer` 收紧权限）
3. 强制停止 LSPosed 管理器再打开（管理器有模块信息缓存）

如果还显示，说明你的 LSPosed 版本用了别的判据，把模块页截图发我，我按实际版本适配。

## 运行时发现 hook 点（不猜混淆名）## 运行时发现 hook 点（不猜混淆名）

Muse 的代码是混淆的：19.0.0.18.147 里定位缓存叫 `X.FQN`、可用性判断叫 `X.Hyv`。
把这些名字**写死**进模块是坏做法——Muse 一更新，R8 重新分配短名，全废。

所以 v1.2 起加了一层**运行时发现**，不依赖任何混淆名：

| 手段 | 做法 | 抗更新 |
|---|---|---|
| **调用栈发现**（主力） | 在 `LocationManager` 的 hook 里抓 `Thread.getStackTrace()`，从栈帧挑出 `com.facebook.*` / `X.*` 的类和方法——那就是 Muse 真正调定位的代码位置 | ✅ 完全免疫改名 |
| **类加载器收集** | hook `ClassLoader.loadClass`，把宿主加载过的类名攒起来 | ✅ |
| **候选类筛选** | 在收集到的类里找「持有 `Location` 字段」或「方法签名涉及 `Location`」的类 | ✅ |
| **自动补装** | 对调用栈里发现的「返回 `Location` 的宿主方法」自动挂 hook，把坐标换掉 | ✅ |

抓到的结果直接显示在诊断页最下面「运行时发现的 hook 点」，形如：

```
发现的调用点（宿主真实代码位置）：
  com.facebook.aura.location.HatchLocationProvider#locationCandidates  ×3
  com.facebook.aura.location.HatchLocationProvider#getRecentLocation  ×1
  X.FQN#<init>  ×2
```

这样即使 Muse 大版本更新、混淆名全变，模块也能在你第一次问位置时重新发现真实的 hook 点并自动补装。

调用栈只在**前 60 次命中**时采样（抓栈有开销），稳态后停止，不影响性能。

## 怎么确认真的生效了

logcat 只能证明 hook 挂上了，**不能**证明坐标被换了。真机上完全可能「hook 全装成功、Muse 压根没调定位」。所以 v1.1 起模块自带诊断页：

**打开模块 App → 滑到最底「运行状态」**，它会显示：

| 字段 | 含义 |
|---|---|
| hook 安装 | 各层 hook 挂上了多少处、失败多少处 |
| Location 层命中 N 次 | Muse **真的来取过位置** N 次 ← 这是关键 |
| LocationManager 命中 | Muse 走的是 LocationManager 通道 |
| 改写前（真实） | 你手机的实际坐标 |
| 改写后（北海道） | 模块塞给 Muse 的坐标 |

**判定标准：**

- `Location 层命中 > 0` 且 **改写前 ≠ 改写后** → ✅ 真的生效了
- `Location 层命中 = 0` → ❌ Muse 还没触发定位，去问它「我现在在哪」再刷新
- 页面显示「还没有收到数据」 → 模块没启用 / 作用域没勾 Muse / 装完没重开 Muse

诊断数据只存在模块自己的 `data` 目录，不联网、不外发，页面有「清除诊断数据」按钮。

### 辅助手段：logcat

```bash
adb logcat -s MuseHokkaido
```

看到 `已 hook Location.getLatitude（带诊断）`、`定位权限 hook 完成，共 N 处`、`Muse 北海道定位模块加载完成` 说明装载正常——但**仍以诊断页的命中计数为准**。

## 签名说明

CI 产物用 AGP 默认的 **Android Debug 签名**（`CN=Android Debug`），
`local-build.sh` 用 `/tmp/musehokkaido.jks`，**两者签名不同**，互相覆盖安装会失败。

有 root 时直接强推覆盖：

```bash
su -c "pm install -r -d /sdcard/Download/DSH-Go/MuseHokkaidoGeo-v1.0.5.apk"
```

没 root 就先卸载再装。

## 构建

### 云端（推荐）

推到 GitHub 后 Actions 自动构建：

```bash
git init && git add . && git commit -m "init"
gh repo create MuseHokkaidoGeo --private --source=. --push
gh run watch
```

产物在 Actions artifacts 里。

### 本地（无需 Android SDK）

```bash
./local-build.sh 1.0.0 1
```

需要 `/tmp/android.jar`（系统 API 的 android.jar）、`/tmp/r8.jar`（D8）、以及 Android build-tools 里的 `aapt2` / `zipalign` / `apksigner`。

## 注意

- 这是给 **Muse 19.0.0.18.147** 验证过的。Muse 大版本更新后，Muse 专属加固层可能失效，但 Location 层仍然有效。
- 模块只注入 `com.facebook.aura`，其它应用不受影响。
- 依赖 LSPosed（`xposedminversion` 93），KernelSU / Magisk 均可，需要 LSPosed 框架。

## 目录

```
app/src/main/java/com/chuzhihang/musehokkaido/
├── XposedInit.java              入口，按层安装 hook，每层独立 try/catch
├── core/
│   ├── Target.java              目标包名 + 混淆类名
│   ├── Places.java              10 个北海道坐标
│   ├── Store.java               设置读写（设置页用）
│   ├── Settings.java            hook 进程读设置（XSharedPreferences）
│   └── Log.java                 日志
├── hook/
│   ├── LocationHooks.java       Location getter 层（主力）
│   ├── LocationManagerHooks.java LocationManager 层
│   ├── GeocoderHooks.java       反向地理编码
│   ├── MuseHooks.java           Muse 混淆类加固（可选）
│   └── SettingsCache.java       设置缓存（1 秒 TTL）
└── app/
    └── SettingsActivity.java    设置页
```

## License

[MIT](LICENSE)
