# 梦话 · Android

一个只在本机运行的睡眠声音记录 App：整夜监听、自动抓取梦话与鼾声/咳嗽/磨牙等声音、生成睡眠评分与趋势。所有音频与数据保存在手机私有目录，不上传服务器。

当前版本：**1.2.0**（versionCode 3）

## 直接安装

安装包：`梦话-1.2.0.apk`（Debug 签名，可直接覆盖安装到 1.0.0 / 1.1.0 上，数据保留）

要求：Android 8.0（API 26）及以上，需要麦克风。

首次打开后：

1. 点「开始睡眠」，授予麦克风权限；Android 13 及以上再授予通知权限（锁屏能看到监测状态）。
2. 首次点「开始睡眠」会询问是否开启「自动熄屏」：同意后跳到系统设备管理页，点“激活”。之后每次开始监测会立即锁屏，录音在后台继续。
3. 手机放床头、屏幕朝下，不要遮挡麦克风，息屏即可整夜记录。
4. 早上点「结束监测」，自动生成报告。

> 自动熄屏用的是 Android 官方的“设备管理 · 强制锁屏”能力。普通应用没有系统权限直接熄屏，必须由你手动激活一次；只申请锁屏策略，不会清除数据、不会修改密码，可随时在系统设置里取消。

## 功能

| 模块 | 内容 |
| --- | --- |
| 监测 | 前台服务 + 唤醒锁，息屏持续录音；定时自动开始/结束 |
| 熄屏 | 点“开始监测”后自动锁屏，麦克风与识别在后台继续，省电且不亮屏打扰 |
| 捕捉 | 能量触发，保留事件前 3 秒、后 2 秒上下文，写成 WAV 片段 |
| 分类 | 梦话、鼾声、咳嗽、磨牙、环境噪音（时域特征规则分类） |
| 报告 | 0–100 评分（时长 45%、质量 35%、规律 20%）、三支柱分值、整夜时间轴、五类声音统计 |
| 片段 | 按时间列表、筛选、逐条回放、系统分享 |
| 趋势 | 周/月评分折线与梦话柱状图、平均评分/时长/梦话 |
| 更新 | 每日后台检查更新 → 自动下载 → 通知/弹窗确认安装；支持手动检查与更新通道配置 |
| 设置 | 灵敏度、自动熄屏、自动开始与结束、保留天数、已用空间、更新通道、一键清除 |
| 隐私 | 纯本地 SQLite + 私有目录；录音不上传，只有更新检查会访问你配置的清单地址 |

## 自动更新

App 通过一个 `update.json` 清单判断是否有新版本，流程为：

1. 启动时（12 小时节流）与每天一次（JobScheduler，联网时执行）读取清单。
2. 发现 `versionCode` 大于当前版本：后台静默下载 APK；下载过程校验大小、SHA-256、包名、版本号、签名证书（必须与已安装版本一致）。
3. 下载完成发通知；打开 App 时弹窗，点“立即安装”拉起系统安装确认。
4. 在设置里也可以手动“检查更新”，下载后直接拉起安装。

**清单格式**（放在任意 HTTPS 静态服务器/对象存储）：

```json
{
  "versionCode": 3,
  "versionName": "1.2.0",
  "apkUrl": "https://your-host.com/menghua/menghua-1.2.0.apk",
  "sha256": "64 位十六进制，可省略",
  "size": 5662310,
  "notes": "修复若干问题",
  "mandatory": false
}
```

发布新版本：

```bash
./gradlew assembleDebug
python3 tools/make_update_manifest.py \
  --apk app/build/outputs/apk/debug/app-debug.apk \
  --apk-url https://your-host.com/menghua/menghua-1.2.0.apk \
  --version-code 3 --version-name 1.2.0 \
  --notes "本次更新内容" \
  --out update.json
```

把 APK 与 `update.json` 上传到同一目录，然后在 App「设置 → 应用更新 → 更新通道」填入 `update.json` 的地址即可。以后每次发版只替换这两个文件（地址保持不变），已安装的设备会在一天内自动发现并下载。

### 用 GitHub Releases 当更新通道（推荐）

工程里已经带好 `.github/workflows/release.yml`，不需要再维护 `update.json`：

1. 在 GitHub 新建一个 **public** 仓库，把本工程推上去。
2. 签名必须先解决（否则 Actions 生成的 APK 装不上旧版本）：
   - **最省事**：不用 Actions，直接用我们打好的 APK 手动发 Release（签名与旧版一致）。
   - **自动构建**：在仓库 Settings → Secrets and variables → Actions 新增 Secret，名称 `ANDROID_DEBUG_KEYSTORE_BASE64`，值为 `签名密钥-base64.txt` 里的整行内容。工作流会恢复同一把 key 再构建。
3. 每次发版前改 `app/build.gradle.kts`：`versionCode` +1、`versionName` 改成新版本号，提交。
4. 打 tag 并推送：`git tag v1.2.0 && git push origin v1.2.0`。
5. Actions 会自动构建 debug APK，创建 Release 并上传 `menghua-v1.2.0.apk`；手动发版则在 GitHub 网页新建同 tag 的 Release，上传 APK。
6. App「设置 → 应用更新 → 更新通道」填：`github:你的用户名/仓库名`，例如 `github:silence/menghua`。
7. App 会请求 `https://api.github.com/repos/用户名/仓库名/releases/latest`，用 tag 判断版本、取 Release 里的 `.apk` 附件下载，签名/包名/版本号校验照旧。
8. Release 说明里可以写 `versionCode: 4`；不写就按“已安装 versionCode + 1”做最低校验。

注意：GitHub 在国内访问可能不稳定（api.github.com 与下载域名都可能被墙/限速）；仓库必须是 public；未登录 API 限每小时 60 次，App 每天检查一次足够。若下载经常失败，换成国内对象存储或自建 https 静态目录更稳。

**能力边界**：Android 不允许普通应用“零点击静默安装”，下载完成后必须由用户在系统弹窗里点一次“安装”。要做到完全静默，需要系统签名、设备所有者（Device Owner/MDM）或 Root 权限；这类方案不适合个人侧载 App。

签名必须保持一致：本包使用 Debug 证书。若换成新的 release keystore 重新签名，旧版本无法覆盖安装，只能卸载重装（数据会丢失）。正式分发时请固定一个 release keystore，并妥善保管。


## 睡眠评分口径

- 时长分：有效监测时长 ÷ 7.5 小时，封顶 100。
- 质量分：声音事件累计时长占整夜比例，10% 干扰约 70 分，20% 约 40 分。
- 规律分：当晚入睡时间与前 7 夜平均入睡时间的偏差，每分钟扣 1.2 分。
- 总分 = 时长 × 0.45 + 质量 × 0.35 + 规律 × 0.20。

报告中的「安静/有声」时间轴来自每 30 秒平均分贝，属于声音估算，**不是医学睡眠分期**。

## 工程结构

```
app/src/main/java/com/menghua/app/
├── MainActivity.kt            首页
├── NightReportActivity.kt     夜间报告
├── ClipsActivity.kt           梦话片段与回放/分享
├── TrendActivity.kt           周/月趋势
├── SettingsActivity.kt        设置
├── audio/
│   ├── RecordingService.kt    前台录音、事件检测、评分落库
│   ├── SoundClassifier.kt     能量/过零率/低频占比/周期性特征
│   ├── WavWriter.kt           流式 WAV 写入与文件头回填
│   └── AlarmScheduler.kt      定时开始/结束、开机恢复
├── power/
│   └── ScreenLockAdmin.kt     设备管理锁屏，开始监测后自动熄屏
├── update/
│   ├── UpdateManifest.kt      更新清单模型与校验
│   ├── UpdateChecker.kt       拉取清单、比较版本
│   ├── ApkDownloader.kt       下载与进度、SHA-256
│   ├── ApkVerifier.kt         包名/版本/签名校验
│   ├── ApkInstaller.kt        PackageInstaller 安装会话
│   ├── InstallResultReceiver.kt 安装结果回调
│   ├── UpdateManager.kt       检查/下载/后台自动更新编排
│   └── UpdateJobService.kt    每日 JobScheduler 检查
├── data/                      SQLite、模型、评分
├── view/                      评分环、时间轴、波形、趋势图
└── util/                      偏好、格式化、通知
```

## 本地构建

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleDebug        # 或使用系统 gradle 8.7
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

单元测试：`gradle testDebugUnitTest`（WAV 头、评分公式共 5 项）

## 已知限制

- 自动熄屏需要一次性激活设备管理权限；未激活时开始监测不会锁屏，App 会弹窗引导。
- Android 不允许普通应用零点击静默安装更新：下载可以全自动，最后一步系统安装确认必须由用户点一次。
- 部分国产 ROM 会清理后台麦克风；若整夜记录被中断，请在系统电池设置里把「梦话」设为“不限制/允许后台活动”，并允许自启动。
- Android 14 起，后台启动麦克风前台服务受系统限制；定时自动开始若被拦截，会发通知提示手动打开 App。可在设置中允许「精确闹钟」提高准时率。
- 整夜录音耗电明显，建议插电或保持 30% 以上电量。
- 声音分类是轻量规则模型，不是神经网络；对环境噪音、轻声梦话的边界判断会有误差。灵敏度可在设置中调整。
- 睡眠分期与评分为声音估算，仅供个人参考，不构成医疗诊断。
