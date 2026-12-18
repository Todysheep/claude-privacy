# Claude Android 1.261215.19 与 1.261211.19 对比

**Claude 1.261215.19 通过了 Hook 25 和 Hook 26 的默认配置静态检查。** v0.2.4 更新了设置页和备份导入提示，保护逻辑不变。请保持「Sift 指纹」开启、「阻止 Play Integrity」关闭。

两版均声明 72 项权限，集合相同。新版最值得复核的是小组件使用已有权限的范围。以下结论来自本地安装包，不能确认具体账号已开放哪些功能，也不能证明实际发生了读取或上传。

## 小组件和保存的登录信息

| 新版提示     | 授权前值得核对的内容                                                                                                                                                    |
| ------------ | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 大致位置     | 文案称位置会模糊到约 2 公里，在使用应用或轻点小组件时更新。另有提示称应用关闭后，小组件仍可将位置发给 Claude 或列出的外部服务。更新位置和发送已有位置是两个不同的动作。 |
| 后台日历     | 授权提示提到可免于每次询问，读取可访问的日历名称、活动标题、时间、地点和邀请回复。Android 日历与位置权限均适用于整个应用，包括对话。                                    |
| Claude 数据  | 提示列出了对话、项目与会话的标题和日期，Code 仓库、分支、状态和讨论串预览，以及用量与重置时间。请按小组件显示的授权项目核对可读范围。                                   |
| 保存登录信息 | 「始终允许」的说明提到，服务器使用 Anthropic 持有的密钥加密密码，可为自动登录解密。另有每次询问并使用设备解锁的选项。                                                   |

模块不单独拦截日历或账户内容，也无法撤回已经提供给服务的数据。不需要后台使用时，可拒绝对应小组件的持续授权。Claude 文案中的约 2 公里与模块仅有粗略定位权限时使用的至少 3 公里网格是两套独立规则。详见[保护范围](CLAUDE-PROTECTION.md)。

按非空默认字符串去重，两版分别有 8,033 和 8,208 条。新版独有 303 条，上版独有 128 条，改写文案也会产生差异。小组件相关资源包括 `0x7f141619` 至 `0x7f141644` 中的多条提示，保存登录信息的说明见 `0x7f141f25` 和 `0x7f141f41` 至 `0x7f141f44`。

## 读取接口与现有保护

- **Wi-Fi** 保留了 `ACCESS_WIFI_STATE` 权限和 Wi-Fi 锁。上版 15 项状态及能力查询、4 项连接参数读取，以及 `NetworkCapabilities.getTransportInfo` 均未在新版 DEX 指令中找到直接调用。两版均未找到另一种开关查询 `getWifiState`。已有 Wi-Fi 保护和本地计数继续按实际调用生效，开关默认关闭。
- **锁屏和屏幕检测** 保留了锁屏复杂度权限，新版未找到 `getPasswordComplexity` 直接调用。两版仍有截图和录屏回调注册代码。注册回调的代码本身无法说明回调是否执行或数据如何使用。
- **静态复核** 逐项解压并搜索了上版 1,387 个和新版 1,391 个 APK 条目，包括 DEX、资源和原生库。上述 19 项 Wi-Fi 查询、`getTransportInfo` 和 `getPasswordComplexity` 的方法名在上版均可找到，在新版均未找到 ASCII 或 UTF-16 明文。这不能排除动态构造名称、其他 API 或原生实现。
- **Sift** 两版均为 15 项设备属性和 7 项应用状态的紧凑字段表。模块在 Java 层阻断已知上报域名，无法逐字段替换。可选的 Play Integrity 拦截仍不兼容，开启会锁定启动。
- **其他接口** 两版均通过 Plaid、Google CCT 和统计许可接口检查。均未找到旧版 DeviceReport 配置，仍有包含组织标识、平台、时区和网络国家的新账户设备信息请求，以及应用设置、使用情况和设备状态三类工具标记。

## 安装包与组件

| 项目               | 1.261211.19 | 1.261215.19 |
| ------------------ | ----------: | ----------: |
| versionCode        |    26121119 |    26121519 |
| APK 字节数         |  77,355,797 |  80,948,308 |
| 显式权限声明       |          72 |          72 |
| 应用组件（含别名） |         100 |         104 |
| DEX 文件           |           7 |           7 |
| arm64-v8a 原生库   |          16 |          11 |

包名均为 `com.anthropic.claude`，最低 API 32，目标及编译 API 37。权限统计不含 `aapt2` 推导出的 `READ_EXTERNAL_STORAGE`。组件只统计应用节点下的 Activity、别名、Service、Receiver 和 Provider。

新版新增三个不导出的小组件接收器 `CameraWidgetReceiver`、`ChatBarWidgetReceiver` 和 `VoiceWidgetReceiver`。新增的耳机语音命令入口 `HeadsetAssistantOverlay` 是一个可导出、默认禁用的别名，指向已有的 `AssistantOverlayActivity`。包可见性查询新增邮件应用和文本转语音服务两个意图。

新版未再单独打包 `libvoicespeaker.so`、`libanthropic_apm_rust.so`、`libvoiceclient_rust.so`、`libvoice_io_rust.so` 和 `libanthropic_opus_rust.so`。同名库中，`libvoiceclient.so`、`librust_services.so` 和 `libvoice_io.so` 的内容发生变化。库文件变化无法证明语音功能已移除。

## 样本与复查

| 文件                          | SHA-256                                                            |
| ----------------------------- | ------------------------------------------------------------------ |
| `Claude_1.261211.19_apks.apk` | `c82e1cd60995c3e748a4561850bb1e3023a6359848b2fe619e1f10e6126ac450` |
| `Claude_1.261215.19_apks.apk` | `f317d7da0e8e4bebe6c4404f3342e63c174f26afc9d18130b356390a93e48cfc` |

两份样本均通过 `apksigner` 的 v3 验证，证书 SHA-256 同为 `a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc`。两者均无已验证的 SourceStamp，证书相同只能确认这两份样本的签名关系。

把两份样本放在仓库根目录后，可在该目录运行以下命令复查接口和 Wi-Fi 保护测试，无需发布密钥。

```powershell
$env:CLAUDE_PREVIOUS_APK = (Resolve-Path ./Claude_1.261211.19_apks.apk).Path
$env:CLAUDE_CURRENT_APK = (Resolve-Path ./Claude_1.261215.19_apks.apk).Path
Set-Location hook
./gradlew.bat :app:testDebugUnitTest --tests '*WireTargetsTest*' --tests '*WifiPrivacyTest*' --rerun --console=plain
```

本地清单和签名摘要见 `artifacts/manifest-26121519-*`，API、明文及资源对比见 `artifacts/claude-26121519-privacy-diff.txt`、`artifacts/claude-26121519-plaintext.txt` 和 `artifacts/claude-26121519-resources-diff.txt`。构建与实测范围见[验证记录](VERIFICATION.md)。
