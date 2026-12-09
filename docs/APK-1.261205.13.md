# Claude 1.261205.13：Play Integrity SDK 适配

样本为项目根目录的 `Claude_1.261205.13_apks.apk`：包名 `com.anthropic.claude`，versionCode `26120513`，versionName `1.261205.13`，最低 API 32，目标 API 37，包含 arm64-v8a 原生库。

SHA-256：`dfa78cc9feea5434a4d94167951920fe1922b817b48c4b36274a5cd59b9e5326`。

## 必须更新 Hook 的原因

旧生产识别器在默认保护路径可以定位目标；启用 Play Integrity 拦截时，实际 APK 回归报错 `Play Integrity interface missing or ambiguous: PREPARE`。新版 SDK 的内部预热方法从单参数变为 `(long, int)`；Classic 和预热均返回抽象 Task `n96.m`，无法继续直接构造返回类型并调用失败完成方法。

v0.1.25 / Hook versionCode 21 根据日志协议标记与返回签名定位入口，不再限制预热参数数量。参数来自实际 DEX，并在反射时解析为 JVM 基本类型或引用类型。对具有无参构造器及唯一实例 `(Exception) -> void` 方法的类型建立索引：此前已验证的具体 Task 继续使用其直接完成契约；抽象 Task 则从入口的构造与调用指令唯一定位完成源和 Task 读取方法。缺失或歧义时拒绝安装该保护路径。当前构建使用[固定发布签名](SIGNING.md)。

本样本的 Classic 与预热均创建 `n96.n`；其无参构造器只创建内部 Task，`C(Exception)` 将任务标为失败，`B()` 返回 `n96.m`。Hook 创建独立完成源、完成 `SecurityException`，再返回 Task，不进入 SDK 的 Binder 发送路径。Standard 请求仍通过请求对象的完成源字段，以唯一 `(Exception) -> boolean` 方法完成失败后跳过原方法。

Play Integrity 开关仍默认关闭。开启时继续省略对应 token 字段，服务端决定是否接受缺少证明的请求，登录／支付结果需真机验证。

## 生产识别结果

| 保护目标                     | 1.261201.19 的既有记录       | 1.261205.13               |
| ---------------------------- | ---------------------------- | ------------------------- |
| Sift 设备属性                | `j55.f`                      | `j60.g`                   |
| Sift 应用状态                | `j55.b`                      | `j60.c`                   |
| Plaid 设备元数据             | `DeviceMetadata$$serializer` | 同左                      |
| CCT 事件编码                 | `n17.k`                      | `n27.k`                   |
| DeviceReport 配置            | `h12.j`                      | `h13.k`                   |
| 统计许可头写入               | `i10.m.H(String, String)`    | `i14.n.H(String, String)` |
| Play Integrity Classic       | `o15.f.B`                    | `o30.b1.C(o30.d)`         |
| Play Integrity Standard 预热 | `o15.p.B`                    | `o30.bt.F(long, int)`     |
| Play Integrity Standard 请求 | `o15.t.C`                    | `o30.bm.C()`              |

四个 wire 目标的序列化单例、descriptor 字段名称／数量接口、结构编码入口，以及 CCT 上下文与字段描述符通过实际 DEX 契约检查。Sift 设备属性的 15 个字段、应用状态的 7 个字段、Plaid 的 9 个字段与上一版记录一致。

可选 token 载体为 `d08.c5`（VerifyGoogleMobileRequest）、`d08.c7`（VerifyGoogleRequest）、`d08.cb`（VerifyMagicLinkRequest）、`d08.k`（ClientAttestation）、`d23.bg`（PurchaseAttestation）。ClientAttestation 含两种 Integrity token，其余四个载体含 Classic token。

## 设备报告和其他边界

`h13.f` 的 DeviceFacts 保留既有记录的全部 26 个字段。`h13.k.deserialize` 返回 `h13.l`，实例字段仍为两个布尔值和一个字符串，分别对应 `sign_up`、`sign_in`、`purchase`。Hook 继续固定为 `false / off / false`。

报告入口 `h13.s.F` 初次执行在偏移 `0x007d` 与 `0x0083` 调用 `C()`、`B(moment, hasToken)`；任一检查为 false 即跳到结束位置 `0x0261`。挑战请求、采集、`device-report/v1:` 报告组装和 `device_report_one_off` 密钥证明位于门禁之后。

`c99.r.B` 在 `organizations/discoverable` 请求调用 `i14.n.H` 写入 `Anthropic-Client-Analytics`，继续被固定为 `refused`。本次未改变 KYC、SMS 验证、时区、语言和公网 IPv4 核验策略。

`aapt2 dump badging` 列出 68 条 `uses-permission`，包括定位、日历、健康数据和音频相关权限；这些条目不等于用户已经授权。由于工作区没有上一版原始 APK，本次未声称完成逐项权限或全部字符串的版本差分。

`device_app_settings_v0`、`device_app_usage_v0`、`device_status_v0` 三个设备诊断工具仍存在，其独立采集路径不属于现有 Sift／Plaid／CCT 编码边界的完整覆盖范围。

## 证据和复现

当前样本可独立触发实际 APK 契约测试；也可通过 `CLAUDE_PREVIOUS_APK`、`CLAUDE_DUET_APK` 追加其他原始样本。下列 release 命令需要发布密钥；只复核接口时可改为运行 `:app:testDebugUnitTest`，不需要发布密钥。

```powershell
$env:CLAUDE_CURRENT_APK = (Resolve-Path ./Claude_1.261205.13_apks.apk).Path
cd hook
./gradlew.bat :app:testReleaseUnitTest :app:assembleRelease --console=plain
```

项目内检查产物：

- `artifacts/claude-26120513-badging.txt`：包名、版本、SDK 与权限。
- `artifacts/claude-26120513-production-targets.txt`：当前生产识别器与实际 APK 契约测试的输出。
- `artifacts/claude-26120513-contracts-dex.txt`：原始 DEX 的字段、方法、指令与引用。
- `artifacts/claude-26120513-task-dex.txt`、`claude-26120513-report-gate-dex.txt`：Task 与设备报告门禁。
- `artifacts/integrity-regression-red.txt`：抽象 Task 与基本类型参数的修复前失败记录。
- `artifacts/hook-validation.txt`、`artifacts/release-validation.txt`：25 项 JVM 测试及 debug／release Hook APK 构建结果。

ADB 未连接手机。静态识别与 JVM 验证不能代替 LSPosed 实际注入、可选 SDK 拦截、登录／支付、冷启动、后台恢复和切网验收。
