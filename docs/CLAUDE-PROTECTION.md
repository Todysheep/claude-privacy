# Claude 采集监测、环境保护与诊断台账

本功能参考 ClaudeWilson 的分层思路，按本项目的配置、桥接和出口租约重新实现，只在 `com.anthropic.claude` 中安装。Claude Duet 保留原有功能，不引入 ChatGPT 支持。

## 验收契约

- 原有公网 IPv4 白名单、国家校验、IPv6 拒绝和 8 秒放行租约继续生效，采集保镖不能自行放行网络。
- 采集保镖有关闭、观察、熔断三种模式。默认观察。未知系统设置、属性、遥测元数据键和动态 DEX 加载先记录；熔断模式在未信任的未知读取执行前收回联网并结束当前进程。信任只针对单个信号，可撤销。
- 不记录设置值、属性值、坐标、IP、设备标识、聊天、令牌或 HTTP 正文。未知信号名使用摘要；已知遥测元数据只保存摘要用于本地漂移比较，导出不含摘要。
- 新配置统一存放在 `claudeProtection`。已安装版本的配置和备份缺少该对象时，补入默认值并保留已有设置；显式非法对象不能回退成默认值。
- 环境保护按项启用，只影响 Claude 进程；定位、周边 Wi-Fi / 蓝牙、传感器和 VPN 视图默认关闭。关闭并重启 Claude 后恢复系统读取，不修改设备全局状态。
- 开启定位时，系统定位调用返回配置点；仅粗略定位权限时采用至少 3 km 网格和精度。未授予定位权限时不绕过权限。一次性回调遵守取消信号，持续监听不订阅真实位置。
- 周边保护隐藏真实扫描、配对与连接设备，Wi-Fi 连接身份由已保存 Android ID 稳定派生。传感器保护不返回真实设备列表或采样。
- 应用列表、使用情况与热状态保护在 Android API 边界处理，减少设备诊断工具独立于 Sift / Plaid / CCT 的采集；不伪造权限授予状态。
- 地区预设在保存前提供草稿，同时设置定位、时区、语言和运营商资料；保存与取消均不会更改全局系统。
- 台账在 Hook 伴随应用的私有 SQLite 中保存，跨 Claude 重启保留；信号最多 512 条、历史会话最多 20 次。UI 区分已安装的保护与真实观察记录，没有运行记录时显示空状态，不声称已验证。
- 报表可刷新、过滤未知信号、信任或撤销信任，并可用系统文件选择器导出 Markdown。浏览器预览明确表示原生台账不可用。
- 清除采集记录会保留会话安装状态；卸载 Hook 伴随应用或清除其应用数据才会删除整个台账。模块的白名单和替身配置在 Root 模块数据目录中独立保存。

## 覆盖边界

Android API Hook 不覆盖应用直接执行的原生 syscall、直接 Binder 调用和服务端判定。设备工具的 API 保护不是禁用所有工具执行；没有运行记录时不能把静态适配视为真机验证。保镖基线只描述本项目明确保护的 API / 元数据键，不把目标版本号等同于完整审计。

本版环境保护在 Java / Android API 层实现，没有引入 ClaudeWilson 的 C 原生库。定位 PendingIntent 订阅会被拒绝，不回落到真实 GPS；监听器路径提供固定点回调。周边与传感器保护侧重减少可见信息，不模拟一整套持续变化的物理环境。地区预设不会修改代理节点，使用者仍需让实际出口与所选地区一致。

## 参考

- [ClaudeWilson](https://github.com/dontflashatnight/ClaudeWilson/tree/ca1fafeac652cee79e8282aa87fb7df2d673ac8c)：参考采集门禁、进程内环境、外部台账的职责划分；未移植其实现或目录数据。
- [Android LocationManager](https://developer.android.com/reference/android/location/LocationManager)
- [Android SQLiteOpenHelper](https://developer.android.com/reference/android/database/sqlite/SQLiteOpenHelper)
