# Claude 1.261201.19：现有 Hook 兼容与采集变化

对比样本：Claude `1.261127.19`（`26112719`）→ `1.261201.19`（`26120119`），包名均为 `com.anthropic.claude`。

## Hook versionCode 19 继续兼容

当前生产识别器 `findPrivacyTargets` 在默认配置与启用可选 Play Integrity 拦截时，均唯一定位所需保护目标。原始 DEX 的方法签名、字段和编码接口满足现有契约。模块 **v0.1.24** 发布本次兼容性记录与构建包；Hook 沿用 **v0.1.23 / versionCode 19**，已安装该版本可直接使用。

| 保护目标                     | 26112719                     | 26120119                  |
| ---------------------------- | ---------------------------- | ------------------------- |
| Sift 设备属性                | `j21.f`                      | `j55.f`                   |
| Sift 应用状态                | `j21.b`                      | `j55.b`                   |
| Plaid 设备元数据             | `DeviceMetadata$$serializer` | 同左                      |
| CCT 事件编码                 | `m80.k`                      | `n17.k`                   |
| DeviceReport 配置            | `h02.h`                      | `h12.j`                   |
| 统计许可头写入               | `h85.l.H(String, String)`    | `i10.m.H(String, String)` |
| Play Integrity Classic       | `n78.f.B`                    | `o15.f.B`                 |
| Play Integrity Standard 预热 | `n78.p.B`                    | `o15.p.B`                 |
| Play Integrity Standard 请求 | `n78.s.C`                    | `o15.t.C`                 |

Sift 设备属性的 15 个字段、应用状态的 7 个字段，以及 Plaid 的 9 个字段保持一致。序列化器保留静态自类型单例、`getDescriptor()` 和 `serialize(encoder, Object)`。descriptor 的字段名／数量读取方法、结构编码入口、CCT 上下文及字段描述符继续满足适配条件。

## 硬件报告与统计许可保持现有策略

`h12.d` 的 DeviceFacts 保留上一版全部 26 个字段，包括 CPU、GPU、传感器和编解码器摘要、内存、显示模式、系统构建及设备属性。

配置序列化器 `h12.j` 返回 `h12.k`，三个实例字段仍对应 `sign_up`、`sign_in`、`purchase`。现有 Hook 在反序列化后将其固定为 `false / off / false`。报告入口 `h12.r.F` 首次执行时先检查 `C()` 与 `B(moment, hasToken)`；配置门禁为 false 时返回，随后才进入 `device_check_token` 挑战、采集和报告路径。

`c98.r.B` 继续在 `organizations/discoverable` 请求中调用 `i10.m.H` 写入 `Anthropic-Client-Analytics`。现有 Hook 将该头固定为 `refused`，其余头和值保持原样。

## 新增变化集中在联系人选择、小组件与 SMS 验证

- **联系人邮箱选择**：新增 `contact_pick`／`contact-pick` 协议与选择事件。`c67.c4.invokeSuspend` 的对应分支读取传入的 `content://com.android.contacts/...` URI，只取 `data1` 与 `mimetype`，当类型为邮箱时返回邮箱值。Manifest 权限声明与上一版相同，联系人选择功能沿用应用原流程。
- **小组件状态统计**：`c71.m9.M` 增加 `device_widgets`、`location_copies` 和 `location_allowed_for_widgets` 等键。本样本对应分支写入组件数量、`location_copies = 0` 与 `location_allowed_for_widgets = false`。这些字段记录组件状态。
- **无障碍服务本地读取**：`h67.b7.invoke` 的小组件相关分支查询已启用无障碍服务和 `Settings.Secure.enabled_accessibility_services`，按服务数量、系统应用标志和 `isAccessibilityTool()` 返回布尔值；`n69.z.C` 监听该设置变化并调度 `NewColorsJob`。保留小组件的本地判断与刷新行为。
- **SMS 多因素验证**：新增短信注册发送／验证协议及 `auth/mfa/sms/enroll/send`、`auth/mfa/sms/enroll/verify` 路径。发送载体 `d12.k` 使用既有 `ClientAttestation`，其 token 字段仍经现有序列化目标处理。KYC 与多因素验证业务保持原流程，Play Integrity 拦截继续默认关闭。

时区、语言替身、公网 IPv4 白名单核验、IPv6 拒绝和后台恢复逻辑沿用 v0.1.23。

### Play Integrity token 载体

| 协议                        | 新版序列化器 |
| --------------------------- | ------------ |
| `VerifyGoogleMobileRequest` | `d07.c2`     |
| `VerifyGoogleRequest`       | `d07.c4`     |
| `VerifyMagicLinkRequest`    | `d07.c7`     |
| `ClientAttestation`         | `d07.k`      |
| `PurchaseAttestation`       | `d22.bf`     |

Classic 和预热返回 `n83.q`，保留无参构造器及唯一 `(Exception) -> void` 失败完成方法。Standard 请求类 `o15.t` 保留完成源字段 `n83.k`，该类有唯一 `(Exception) -> boolean` 完成方法。现有可选拦截继续按字段名省略 token，保留 OAuth token 与错误字段。

## 证据

- 原始样本：`D:/project/apk-filter/Claude_1.261201.19_apks.apk`。
- 当前 Hook 生产识别器输出：`D:/project/apk-filter/artifacts/claude-26120119-production-targets.txt`、`claude-26120119-default-targets.txt`。
- 原始 DEX 与适配接口：`D:/project/apk-filter/artifacts/claude-26120119-contracts-dex.txt`、`claude-26120119-adapter-contracts-dex.txt`。
- 报告门禁与字段：`D:/project/apk-filter/artifacts/claude-26120119-report-gate-dex.txt`、`claude-26120119-field-comparison.txt`。
- 权限、Integrity 与新增路径：`D:/project/apk-filter/artifacts/claude-26120119-permissions.txt`、`claude-26120119-integrity-targets.txt`、`claude-26120119-markers.txt`、`claude-26120119-followup-markers.txt`。
- 逐项 DEX 字符串差异：`D:/project/apk-filter/artifacts/claude-1201-added-strings.txt`、`claude-1201-removed-strings.txt`，隐私相关候选另存于同目录 `claude-1201-*-privacy.txt`。
- 可读源码：`D:/project/apk-filter/artifacts/claude-26120119/sources/` 中上述类的 Java 输出。

## 验收状态

完成原始 APK 静态检查、当前生产识别器扫描、构建与文档改动审查，未运行自动化测试。ADB 当前无设备；目标机上的 LSPosed 注入、设备报告关闭与统计头日志、时区读回、后台恢复、切网及登录／支付流程待验收。

既有 `device_app_settings_v0`、`device_app_usage_v0`、`device_status_v0` 三个设备诊断工具继续存在，其独立采集路径仍按[既有覆盖记录](APK-1.261124.19.md)保留。
