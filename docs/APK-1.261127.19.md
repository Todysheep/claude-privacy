# Claude 1.261127.19：现有 Hook 兼容与采集变化

对比样本：Claude `1.261124.19`（`26112419`）→ `1.261127.19`（`26112719`），包名均为 `com.anthropic.claude`。

## Hook versionCode 18 继续兼容

当前生产识别器 `findPrivacyTargets` 对新版 APK 唯一定位全部保护目标。协议字段与反射接口满足现有契约。模块 **v0.1.22** 发布本次兼容性记录与构建包，Hook 沿用 **v0.1.21 / versionCode 18**；已安装 v0.1.21 的用户可继续使用，升级模块时也无需更新后壳。

| 保护目标                     | 26112419                     | 26112719  |
| ---------------------------- | ---------------------------- | --------- |
| Sift 设备属性                | `j19.d`                      | `j21.f`   |
| Sift 应用状态                | `j19.b`                      | `j21.b`   |
| Plaid 设备元数据             | `DeviceMetadata$$serializer` | 同左      |
| CCT 事件编码                 | `m78.k`                      | `m80.k`   |
| DeviceReport 配置            | `h00.g`                      | `h02.h`   |
| Play Integrity Classic       | `n76.f.B`                    | `n78.f.B` |
| Play Integrity Standard 预热 | `n76.p.B`                    | `n78.p.B` |
| Play Integrity Standard 请求 | `n76.s.C`                    | `n78.s.C` |

适配依据为协议名称、字段键和方法签名，混淆名称随版本移动。Sift 设备属性的 15 个字段、应用状态的 7 个字段及 Plaid 的 9 个字段与上一版逐项相同。原始 DEX 中，静态自类型单例、`serialize(encoder, Object)`、descriptor 的字段名／数量读取接口、结构编码入口及 CCT 字段描述符均满足现有 Hook 的匹配条件。

## 硬件报告仍由原有入口关闭

`h02.d` 的 DeviceFacts 保留上一版全部 26 个字段，CPU、GPU、内存、传感器和编解码器摘要、显示模式、系统构建及设备属性的报告结构保持一致。

配置序列化器 `h02.h` 返回 `h02.j`，实例字段仍为两个布尔值和一个字符串，对应 `sign_up`、`sign_in`、`purchase`。现有 Hook 在反序列化返回时将其固定为 `false / off / false`。

原始 DEX 的 `h02.q.F` 在首次进入协程时先调用配置门禁 `B(moment, hasToken)`；结果为 false 时直接返回，后续才构造 `device_check_token` 挑战请求并启动采集。现有报告拦截继续覆盖硬件采集、一次性设备属性证明和报告上传。

## 新增内容集中在统计许可与 KYC 状态

- **统计许可请求头**：`c94.r.B` 在 `organizations/discoverable` 请求中增加 `Anthropic-Client-Analytics`。其值来自 `c94.b`，为 `allowed` 或 `refused`，用于传递统计许可状态。该请求头沿用应用的许可选择。
- **模块中的许可策略**：v0.1.23 起，Hook versionCode 19 在 `h85.l.H(String, String)` 写入边界将上述请求头固定为 `refused`，其余头与业务请求保留原值。
- **KYC 检查类型**：`KycStatusResponse` 增加可选响应字段 `check_kind`；新增 `KycCheckKind` 枚举值 `identity_verification`、`identity_reverification`，以及含 `variant` 的 `KycChecklistArm` 配置。账号身份验证流程保持原行为。
- **Integrity 迟到事件**：增加 `claudeai.login.attestation.standard_late_answer` 事件名。三个 SDK 入口和既有 token 载体继续满足匹配条件，Play Integrity 开关仍默认关闭并保留「不建议开启」提示。

两版 Manifest 权限声明逐项相同。对比 DEX 字符串及上述关键协议，未发现新增时区、公网 IP 或硬件指纹字段。时区、语言替身、公网 IPv4 白名单核验、IPv6 拒绝与进程租约沿用现有实现。

### Play Integrity token 载体

| 协议                        | 新版序列化器 |
| --------------------------- | ------------ |
| `VerifyGoogleMobileRequest` | `d03.c3`     |
| `VerifyGoogleRequest`       | `d03.c5`     |
| `VerifyMagicLinkRequest`    | `d03.c8`     |
| `ClientAttestation`         | `d03.k`      |
| `PurchaseAttestation`       | `d18.bd`     |

Classic 和预热返回 `n46.r`，保留无参构造器与唯一 `(Exception) -> void` 完成方法。Standard 请求类 `n78.s` 的完成源为 `n46.k`，保留 `(Exception) -> boolean` 完成方法。现有可选拦截继续按字段名省略 token，保留 OAuth token 与错误字段。

## 证据

- 原始样本：`D:/project/apk-filter/Claude_1.261127.19_apks.apk`。
- 当前 Hook 生产识别器输出：`D:/project/apk-filter/artifacts/claude-26112719-production-targets.txt`。
- 协议字段与目标签名：`D:/project/apk-filter/artifacts/claude-26112719-wire-targets.txt`、`claude-26112719-integrity-targets.txt`。
- 原始 DEX 接口与配置对象：`D:/project/apk-filter/artifacts/claude-26112719-contracts-dex.txt`。
- Plaid 与五个 token 载体的原始 DEX：`D:/project/apk-filter/artifacts/claude-26112719-carriers-dex.txt`。
- 原始报告门禁与 CCT 接口：`D:/project/apk-filter/artifacts/claude-26112719-report-gate-dex.txt`；报告入口偏移 147–161 检查门禁并跳转返回，偏移 179 之后建立挑战请求。
- 可读源码：`D:/project/apk-filter/artifacts/claude-26112719/sources/` 中的 `h02/d.java`、`h02/h.java`、`h02/j.java`、`h02/q.java`、`c94/r.java`、`c94/b.java`、`d01/h.java`、`c97/m.java` 与 `i20/h.java`。

## 验收状态

完成原始 APK 静态检查、当前生产识别器扫描、Hook 编译与文档改动审查，未运行自动化测试。当前 ADB 未连接设备；目标机上的 LSPosed 注入、报告关闭日志、时区读回、前后台出口核验及登录／支付流程待验收。

既有 `device_app_settings_v0`、`device_app_usage_v0`、`device_status_v0` 设备诊断工具的覆盖缺口继续保留，详见[上一版审查](APK-1.261124.19.md)。
