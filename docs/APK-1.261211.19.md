# Claude Android 1.261211.19 与 1.261210.19 对比

**使用新增 Wi-Fi 限制请升级到 v0.2.3 / Hook 25。** 两份本地 APK 均通过默认配置的静态接口检查。Hook 23 已能识别这两份样本，设置和备份导入提示从 Hook 24 起覆盖新版。请保持「Sift 指纹」开启、「阻止 Play Integrity」关闭。

本次值得注意的变化是 Wi-Fi 能力查询和位置说明。新版还增加了自管通话和用户发起任务的权限。以下结果来自安装包，无法确定功能是否对具体账号开放，也无法确认查询结果是否上传。

## 新增权限与实际代码

| 新增声明                                                                                                                 | 两版 DEX 的差异                                                                                                                   |
| ------------------------------------------------------------------------------------------------------------------------ | --------------------------------------------------------------------------------------------------------------------------------- |
| [`ACCESS_WIFI_STATE`](https://developer.android.com/reference/android/Manifest.permission#ACCESS_WIFI_STATE)             | 新增 Wi-Fi 开关、5 / 6 / 60 GHz 频段、无线标准和 WPA3 等能力查询。上版已包含读取信号强度、频率、链路速度和当前 Wi-Fi 标准的调用。 |
| [`MANAGE_OWN_CALLS`](https://developer.android.com/reference/android/Manifest.permission#MANAGE_OWN_CALLS)               | 新增 Android Telecom 注册通话账户、加入通话、切换音频端点和断开通话的调用。该权限用于应用管理自己的通话。                         |
| [`RUN_USER_INITIATED_JOBS`](https://developer.android.com/reference/android/Manifest.permission#RUN_USER_INITIATED_JOBS) | 新增 `JobInfo.Builder.setUserInitiated` 和 `JobService.setNotification` 调用。清单中新增不对外导出的下载服务 `DownloadJob`。      |

新版将 Wi-Fi 硬件标为可选。Hook 23 和 24 的「隐藏 Wi-Fi 与蓝牙」主要处理扫描结果与连接身份。Hook 25 将其扩展到本次新增的 15 项 Wi-Fi 查询、另一种开关状态读取和 4 项已有连接参数。该开关默认关闭。自管通话、下载任务和手机实际网络设置不受这项限制。详见[保护范围](CLAUDE-PROTECTION.md)。

## 用户可见的隐私变化

- **位置说明**保留了本地推荐和上下文用途，删去了上版的「您的位置数据绝不会被共享」。两版都声明了粗略和精确定位权限。仅凭文案变化无法判断数据共享行为是否改变。
- **语音数据共享**新增了设置更改未保存、共享仍开启、已分享录音删除失败及在设置中重试的提示。
- **云端浏览器**新增「始终允许」的网站列表。文案说明，从列表移除网站后，已单独授予某次对话或任务的许可仍然有效。组织版另有列表仅限当前组织的说明。
- **Claude Code** 新增删除 Anthropic 保存的会话副本、共享时显示姓名、查看共享会话需要仓库权限等提示。删除说明区分服务器副本、本机记录和另行管理的云端会话。自动修复拉取请求的说明还提示 Claude 可能以用户的名义发言。

按 `aapt2 dump resources` 中非空的默认字符串原文去重，上版有 8,074 条，新版有 8,033 条。仅新版出现 104 条，仅上版出现 145 条。资源名大多已混淆，改写也会产生一增一减。位置说明的资源 ID 从 `0x7f141909` 变为 `0x7f1418f8`。

## 对现有保护的影响

| 检查项                      | 两版结果                                                                                                   |
| --------------------------- | ---------------------------------------------------------------------------------------------------------- |
| Sift                        | 都是 15 项设备属性、7 项应用状态的紧凑字段表。模块只能在 Java 层阻断已知上报域名，无法替换其中的单个字段。 |
| Plaid、Google CCT、统计许可 | 现有识别器均能定位，接口检查通过。                                                                         |
| DeviceReport                | 两版均未找到旧报告配置和字段表。独立的新账户设备信息请求仍含组织标识、平台、时区和网络国家。               |
| 设备工具                    | 均有应用设置、应用使用情况和设备状态三类工具标记。                                                         |
| 可选 Play Integrity 拦截    | 两版均不兼容。启用时会锁定启动，升级和导入备份保留原有选择。                                               |

静态测试验证了缺少所需 Sift 域名阻断时的拒绝行为。它无法验证真机注入、实际网络流量、原生代码或本地暂存。仅凭接口匹配也无法判断登录、支付、语音和后台恢复是否正常。

## 安装包与清单

包名均为 `com.anthropic.claude`，最低 API 32，目标及编译 API 37。两版均含 7 个 DEX 和 16 个 `arm64-v8a` 原生库，库名相同，其中 6 个库的 SHA-256 有变化。

| 项目               | 1.261210.19 | 1.261211.19 |
| ------------------ | ----------: | ----------: |
| versionCode        |    26121019 |    26121119 |
| APK 字节数         |  77,130,599 |  77,355,797 |
| 显式权限声明       |          69 |          72 |
| 应用组件（含别名） |          99 |         100 |

权限按清单声明统计，未计入两版由 `aapt2` 推导出的 `READ_EXTERNAL_STORAGE`（最高 API 28）。组件只计入 `<application>` 下的 Activity、别名、Service、Receiver 和 Provider。

除 `DownloadJob` 外，新增了默认禁用且不导出的 `AnswerSendingService`。主 Activity 增加多实例系统界面支持声明。清单移除了 `BringToFrontActivity`、`/dispatch` 前缀及两个关联机构回跳路径。仅凭清单不能断定相关业务已下线。

## 样本与复查

| 文件                          | SHA-256                                                            |
| ----------------------------- | ------------------------------------------------------------------ |
| `Claude_1.261210.19_apks.apk` | `145f3d4e3887fe2ed0a900fb9c000407b383d85c047d737cbaf1eafd9e2d1b47` |
| `Claude_1.261211.19_apks.apk` | `c82e1cd60995c3e748a4561850bb1e3023a6359848b2fe619e1f10e6126ac450` |

两份样本均通过 `apksigner` 的 v3 签名验证，证书 SHA-256 均为 `a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc`。两者均无已验证的 SourceStamp，证书一致只能确认这两份本地样本的签名关系。

将两份 APK 放在仓库根目录，从该目录执行以下命令可复查静态接口，无需发布密钥。

```powershell
$env:CLAUDE_PREVIOUS_APK = (Resolve-Path ./Claude_1.261210.19_apks.apk).Path
$env:CLAUDE_CURRENT_APK = (Resolve-Path ./Claude_1.261211.19_apks.apk).Path
cd hook
./gradlew.bat :app:testDebugUnitTest --tests '*WireTargetsTest*' --rerun --console=plain
```

本地清单、签名与库摘要见 `artifacts/manifest-26121119-*`。权限相关调用和协议标记见 `artifacts/claude-26121119-privacy-diff.txt`，中英文资源差异见 `artifacts/claude-26121119-resources-diff.txt`。构建和测试结果见[验证记录](VERIFICATION.md)。
