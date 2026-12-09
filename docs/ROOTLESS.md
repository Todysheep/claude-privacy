# 免 Root 可行性分析

## 结论

保留官方未修改的 Claude APK 并直接运行在真机系统，仅安装普通伴随应用，无法实现当前全部功能。免真机 Root 有两条可争取保留更多功能的路线：修改 APK 并加入进程内代码，或把原包放进支持 Hook 的容器／虚拟 Android。后者若能在内部提供可用 Root 和网络管理能力，可能复用更多现有实现；实际覆盖范围仍需验证。本次只分析方案，未实现或验证免 Root 容器版本。

Android 的应用沙箱按 UID 隔离进程和资源，普通应用不能任意修改另一个应用的内存、读取其私有配置或插入 Hook。[Android 应用沙箱](https://source.android.com/docs/security/app-sandbox)

## 当前项目的依赖位置

| 层               | 当前实现                                                      | 免 Root 改造                                                             |
| ---------------- | ------------------------------------------------------------- | ------------------------------------------------------------------------ |
| 进程注入         | `HookEntry` 通过 LSPosed 在目标进程安装 Hook                  | 在修改版 APK 内提前加载代码；普通伴随应用无此能力                        |
| 设备替身         | Android API、Sift／Plaid 编码、WebView 的进程内替换           | 可争取复用策略，需验证加载时机、混淆接口及多进程                         |
| 设备报告与统计头 | `WirePrivacyHooks` 修改配置和编码边界                         | 需要进程内代码；外置网络工具不能等价完成                                 |
| 联网强制控制     | `firewall.sh` 按 UID 安装 IPv4／IPv6 规则，内核使临时放行到期 | 改用 VpnService 默认丢弃、核验后转发；需要系统常开与锁定模式补足掉线保护 |
| 配置与桥接       | `BridgeProvider` 调用 `su`，读写 `/data/adb/claude_privacy`   | 改为伴随应用私有存储及受控 Binder／Provider 接口                         |
| 安装与设置       | SukiSU WebUI、模块启动脚本、Root 守护                         | 独立 Android 设置应用、前台服务、开机与 VPN 生命周期                     |
| 日志与迁移       | Root 日志、应用日志、JSON 导入导出                            | 普通应用日志和配置迁移可保留，无法取得同样的 Root 状态                   |

Root 在这里承担两件不同的工作：帮助代码进入 Claude 进程，以及在进程之外强制控制联网。移除 `su` 检查只会使后续桥接与防火墙调用失败。

## 不改 Claude APK：可以做网络保护子集

独立应用可以在用户授权后通过 VpnService 接管指定应用流量，实施地址／域名规则、IPv6 拒绝与出口核验。但 VPN 不能改写 Claude 内部的 Android ID、机型、时区、语言、设备报告配置和加密请求里的统计许可头。VPN 接管也不代表能读取 HTTPS 明文；安装用户 CA 并不使现代 Android 应用默认信任该证书。[VPN 官方说明](https://developer.android.com/develop/connectivity/vpn)、[网络安全配置](https://developer.android.com/privacy-and-security/security-config)

核验探测和 Claude 实际流量必须使用同一受控上游。仅由伴随应用单独查询出口 IP，不能证明 Claude 在分流条件下使用相同出口；也不能证明不同服务域名的出口相同。

## 容器／虚拟 Android：有机会保留 Claude 原包

容器可以把未经重打包的目标 APK 加载到自身控制的进程或虚拟系统中，再安装 Hook。因此它是重签 APK 之外的一条路线，保护只作用于容器内部运行的 Claude，不覆盖直接运行在真机系统里的 Claude。

| 类型                                   | 可能保留的能力                            | 本项目的主要障碍                                                             |
| -------------------------------------- | ----------------------------------------- | ---------------------------------------------------------------------------- |
| 应用虚拟化、支持 Xposed 的分身容器     | 进程内设备替身、编码替换、报告入口控制    | Android／原生库兼容、跨进程桥接、实际 UID 与虚拟 UID 的对应、原生网络约束    |
| 内部带 Root 与 Hook 框架的虚拟 Android | 进程内 Hook，以及内部配置、守护和网络规则 | Root 管理器与 SukiSU WebUI 的差异、内核网络权限、iptables 功能、后台生命周期 |

VirtualApp 将自身定位为进程级沙箱；VirtualXposed 基于该类技术在容器中安装应用与 Xposed 模块。但 VirtualXposed 原仓库声明支持 Android 5–10，并不证明兼容本次需要 API 32 的 Claude，也不提供完整系统修改能力。[VirtualApp 说明](https://github.com/asLody/VirtualApp/blob/master/README_eng.md)、[VirtualXposed 说明](https://github.com/android-hacker/VirtualXposed)

另一类产品提供虚拟 Android 系统。例如 VPhoneOS 官方说明 Root／Magisk 运行于虚拟手机内部，无需给真实手机解锁或 Root；可用 Android 镜像与应用架构取决于设备和版本。这是厂商能力说明，本项目尚未对其进行实测。[内部 Root 说明](https://www.vphoneos.com/help/android/privacy-security/)、[系统与架构选择](https://www.vphoneos.com/help/android/download/)

本项目不能仅凭容器中的 `su` 返回 UID 0 判定兼容，至少需要实际检查：

1. **运行条件。** 当前 Claude 样本与 Hook 均要求 API ≥ 32，Claude 原生库为 arm64-v8a。“Android 12”镜像可能只有 API 31，需要读取实际 SDK 和 ABI。
2. **注入与桥接。** 在容器内安装 Claude 和 Hook，验证注入、Binder 调用者识别、配置读写和多进程；虚拟 UID 不能未经确认直接用于内核按 UID 的规则。
3. **模块环境。** 当前安装、设置页面与 Root 命令通道以 SukiSU 为目标。容器提供 Magisk 不代表当前模块 WebUI、开机脚本和守护可原样运行。
4. **联网强制控制。** 实测 `iptables`／`ip6tables`、owner 匹配、`time` 匹配、原子规则更新及 8 秒放行到期。必须证明拦截的是内部 Claude 的实际 TCP／UDP 流量，而非只改变容器返回的命令结果；若不可用，仍需改用受控网络转发。
5. **完整业务和恢复。** 验证 Google 服务、登录、推送、语音、后台／锁屏、宿主强停和切网；公网核验必须从内部 Claude 的实际路径进行。

容器厂商也进入数据的信任范围。容器内部字段替身不能被理解为宿主容器无法接触内部应用数据。Google Play 的完整性接受结果由相应服务端决定，保留 APK 原签名也不保证虚拟环境通过设备完整性检查。[Integrity 判定](https://developer.android.com/google/play/integrity/verdicts)

如果目标是“真实手机不 Root、尽量保留原包和现有 Hook”，应优先做满足 API／ABI 条件的虚拟系统小样：先证明注入与一个字段替换，再证明实际联网拦截和到期回收；两者都通过后才考虑迁移完整模块。本次未据厂商宣传认定任何具体容器已经兼容。

## 修改 Claude APK：最接近当前功能的方案

可将加载器和隐私策略注入 APK，保留现有按协议字段识别的思路，再将 Root 配置桥接换成应用内存储／受控 IPC。LSPatch 证明了向 APK 插入 DEX 与原生加载库来实现免 Root Xposed 的技术路线，但原仓库已归档，不能直接视为适配当前 Android 和 Claude 的可维护依赖。[LSPatch 原仓库](https://github.com/LSPosed/LSPatch)

首个验证切片应只包含：在目标应用联网前加载代码、替换一个字段、关闭 DeviceReport、读取伴随应用配置，然后验证主进程、子进程、后台组件和原生网络启动顺序。通过之后再迁移其余替身、WebView 与网络生命周期；需要真机证明每一条链路实际生效。

若要求连原生网络也遵守“核验失败就断网”，应在独立 VpnService 的 TUN 转发层控制 TCP／UDP 和 IPv4／IPv6，默认关闭转发，仅在出口合格时放行。只 Hook Java DNS、URL 或显示启动阻断页，不能保证原生 SDK 没有先联网。

### 两个主要代价

1. **签名与更新。** 修改 APK 后需要重新签名，无法保留厂商私钥生成的签名，也不能直接覆盖官方同包名安装。后续需用同一自有密钥对每个新版本重新打补丁。Google 登录、购买、应用链接等依赖签名的流程需要逐项验证；Play Integrity 对证书或包名不匹配可返回 `UNRECOGNIZED_VERSION`，服务端是否接受无法由本地保证。[应用签名](https://developer.android.com/studio/publish/app-signing)、[Integrity 判定](https://developer.android.com/google/play/integrity/verdicts)
2. **VPN 位置。** 同一 Android 用户／工作资料同时只有一个活动 VPN 服务。独立防火墙 VPN 不能与当前手机代理 VPN 直接叠加；需要整合代理转发到同一服务，或使用外部路由器提供上游。系统常开 VPN 加“阻止不使用 VPN 的连接”能在 VPN 不可用时阻断流量，但与按应用允许列表结合时，未列入的应用也会失去网络，需要明确设计作用范围。[VPN 生命周期与锁定模式](https://developer.android.com/develop/connectivity/vpn)

## Shizuku 不能直接替代这两层

Shizuku 可以让应用通过 ADB 或 Root 身份调用允许的系统 API。免 Root 启动时提供的是 ADB 权限，不会自动获得任意进程注入能力或当前防火墙所需的内核网络管理权限。它可以辅助安装、启动和某些设置操作，但不能把本项目的 `su` 调用原样替换后就实现相同保护。[Shizuku 工作原理](https://shizuku.rikka.app/introduction/)

如果目标是完整设备替身和采集入口控制，可先验证虚拟系统内的原包与 Hook，或验证“修改版 APK + 独立配置应用”。若必须让官方原包直接运行在真实系统，并保持现有手机 VPN，普通免 Root 伴随应用应明确定位为网络规则或权限管理子集。
