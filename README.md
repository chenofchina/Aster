# Aster

Aster 是一个基于嵌入式 [Mihomo](https://github.com/MetaCubeX/mihomo) 内核的 Android 代理客户端原型，使用 Kotlin + Jetpack Compose 构建，界面遵循 Material 3 Expressive，强调青绿色强调色与深色/浅色主题。

> **AI 辅助开发说明**：本项目的 PRD 与验收由项目作者完成；HTML UI Demo 使用 Claude 辅助生成；Kotlin 业务逻辑使用 DeepSeek 辅助生成和整合；代理核心使用现成的开源 Mihomo，不重复实现代理协议。项目作者负责实际运行、订阅测试与发布决策。

## 截图

截图为模拟器上的真实运行画面，使用仓库内的演示配置（示例节点、TEST-NET 地址），不包含任何真实订阅或节点凭据。

| 首页 | 代理 | 配置 |
| --- | --- | --- |
| ![首页](docs/screenshots/01-home.png) | ![代理](docs/screenshots/02-proxies.png) | ![配置](docs/screenshots/04-profiles.png) |

| 设置 | 资源与内存 | 连接 |
| --- | --- | --- |
| ![设置](docs/screenshots/05-settings.png) | ![资源](docs/screenshots/06-resources.png) | ![连接](docs/screenshots/03-connections.png) |

HTML 交互原型保存在 [`design/aster-ui-demo.html`](design/aster-ui-demo.html)，仅作为视觉参考（图标字体从 CDN 加载）。

## 功能

- **真实内核**：Mihomo v1.19.33 通过 AndroidLibClashLite 以 JNI 嵌入应用进程，TUN 由 Android `VpnService` 创建并把 fd 交给内核。
- **首页**：连接状态、当前节点、上下行速率、活动连接、进程内存、模式切换。
- **状态栏**：前台通知显示当前节点、实时上下行、本次流量、活动连接、进程内存和模式，并提供「打开」「断开」操作。
- **代理**：读取内核代理组/节点，Selector 手动切换，URLTest/Fallback 只读，分组延迟测速。
- **连接**：真实 TCP/UDP 连接、规则、链路、上下行、时长；支持单条/全部断开。
- **配置**：订阅 URL、SAF 文件、`clash://` 导入；更新、切换、删除；订阅流量/到期信息。
- **订阅兼容层**：App 侧下载和重试，兼容非标准 Clash/Mihomo YAML、Surge/Shadowrocket 配置、base64 节点列表和常见分享链接。
- **应用分流**：PackageManager 读取已安装应用，写入 VpnService 的 allowed/disallowed 列表，重连生效。
- **设置**：规则/全局/直连、IPv6、DNS 模式、TUN 栈、订阅 UA、日志级别、主题。
- **内存监控**：区分 RSS / VSS / PSS / Java Heap / Native PSS；无法从 libclash 获取的 Go Heap/GC 指标明确显示“不可用”。

## 技术栈

| 层 | 技术 |
| --- | --- |
| UI | Kotlin、Jetpack Compose、Material 3、自绘 VectorDrawable |
| 状态 | Kotlin 协程 + Compose `mutableStateOf` |
| 内核 | Mihomo v1.19.33（GPL-3.0），通过 [AndroidLibClashLite](https://github.com/Asterisk4Magisk/AndroidLibClashLite) v1.19.33（LGPL-3.0）JNI 调用 |
| 网络 | Android `VpnService` + TUN（gVisor 默认）、OkHttp（订阅下载） |
| 配置 | SnakeYAML + 文本级运行时配置覆盖；订阅内容先交内核校验 |
| 构建 | AGP 8.13.2、Kotlin 2.2.21、Gradle 8.14.3、JDK 17、compileSdk 36、minSdk 26 |

### Mihomo 集成

```
Compose UI
  │  state / actions
  ▼
AsterState ── JNI ──► libclash (Mihomo v1.19.33)
  │                    ├─ queryProxies / queryConnections / queryTrafficNow
  │                    ├─ queryMemory / queryGroupDelay / patchSelector
  │                    └─ loadFromBytes（热重载）
AsterVpnService (VpnService, foreground, specialUse)
  └─ TUN fd ──► Libclash.startTun(...)，每个出站 socket 通过 protect(fd) 避开回环
```

- 内核与应用同进程，`queryMemory()` 返回的是整个进程的 RSS，包含 UI/JVM/native；详见 [`docs/MEMORY.md`](docs/MEMORY.md)。
- 内核只负责代理协议、DNS、规则和 TUN 转发；Aster 不实现任何代理协议。

## 安装

发布构建按 ABI 拆分为两个 APK：

- `arm64-v8a`：绝大多数 Android 手机。
- `x86_64`：模拟器 / x86 设备。

```bash
adb install -r Aster-<version>-arm64-v8a-release.apk
```

首次连接会请求系统 VPN 授权；Android 13+ 还会请求通知权限（前台服务通知）。1.0.8 的 release APK 使用离线项目 release key 签名；仓库不包含 keystore，没有签名环境变量的本地构建会回退到 debug 签名。

## 构建

要求：JDK 17、Android SDK 36；不需要 NDK（内核 so 已预编译）。

```bash
./gradlew :app:testReleaseUnitTest
./gradlew :app:assembleRelease
# app/build/outputs/apk/release/app-arm64-v8a-release.apk
# app/build/outputs/apk/release/app-x86_64-release.apk
```

`app/libs/libclash.aar` 约 91 MB，已随仓库提供；`app/src/main/assets/geodata/` 包含 `Country.mmdb` 与 `GeoSite.dat`。Gradle 依赖使用阿里云镜像，发行包使用华为云镜像。

发布签名通过环境变量提供，keystore 不进入仓库：

```bash
export ASTER_KEYSTORE=/secure/path/aster-release.jks
export ASTER_STORE_PASSWORD='...'
export ASTER_KEY_ALIAS=aster
export ASTER_KEY_PASSWORD='...'
./gradlew :app:assembleRelease --no-daemon
```

未设置这些变量时，`assembleRelease` 仍可构建，但会使用 debug 签名，仅适合本地测试。

## 使用

1. 打开「配置」，通过订阅 URL 或本地 YAML 导入配置。
2. 点选配置行切换，内核热重载；失败会显示内核返回的具体错误。
3. 回到首页点「连接」，授权 VPN 后开始接管流量。
4. 在「代理」选择节点/分组；在「连接」查看或断开活动连接。
5. 在「设置 → 应用分流」选择哪些应用走代理。

### 订阅兼容性

- 标准 Clash/Mihomo YAML（包括 rules-only、DNS-only、只含 provider 的配置）原样交给内核。
- 空内容、HTML 登录页、错误 JSON、其他内核的 `outbounds` 配置会明确报错，不静默改写。
- Surge/Shadowrocket `[Proxy]` 配置、base64 节点列表、`ss/ssr/vmess/trojan/vless/hysteria/hysteria2/hy2/tuic/anytls/socks5/http(s)` 分享链接会转换为 Mihomo 配置。
- 下载支持 HTTP/HTTPS、重定向、gzip/deflate、charset/UTF-8/GB18030 解码、`subscription-userinfo`、`profile-update-interval`。
- 下载内容先通过 `ImportFileProvider` 交内核 `fetchAndValid` 校验；校验失败不会覆盖已有可用配置。
- 详细规则与测试见 [`docs/SUBSCRIPTIONS.md`](docs/SUBSCRIPTIONS.md)。

## 当前状态

**已验证（x86_64 模拟器，Android 13）**

- `assembleRelease` 成功，ABI 拆分产物包含 `arm64-v8a` 与 `x86_64`。
- 单元测试通过：标准 YAML、空内容、HTML、错误 JSON、重复键、大配置、Surge、base64 SS、ANYTLS、日志级别归一化。
- 真实订阅文件（脱敏后）导入：46/57 节点配置通过内核校验。
- VPN TUN 建立、节点切换、连接列表、模式切换、应用分流、代理刷新、配置切换。
- 32 分钟内存采样无持续增长（RSS 197–206 MiB，PSS 120–128 MiB）。

**未验证 / 需要作者确认**

- arm64 真机上的网络、功耗、厂商 ROM 兼容性未由发布者逐项验收。
- 所有机场/所有非标准 YAML 变体不可能穷举；未覆盖的格式会由内核校验拒绝并报错。
- 发布 APK 使用离线 release key 签名；keystore 不在仓库中，作者需自行备份。
- Go Heap/GC 指标当前无法从 libclash 获取，UI 显示“不可用”。

## 已知限制

- 只实现 VpnService 模式，没有 root/TPROXY 路径。
- 没有订阅自动更新调度、二维码扫描、开机自启。
- 按当前兼容策略，不对 XML/HTML 包装做特殊拆解；遇到网页会直接报错。
- 不提供“忽略证书错误”开关；TLS 兼容通过 HTTP/1.1 与 421 重试处理。
- 不支持 AGE 加密订阅。
- geo 数据是内置快照，需要更新时替换 assets。

## 隐私与权限

- `INTERNET`：下载订阅、内核出站。
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`：VPN 前台服务。
- `POST_NOTIFICATIONS`：显示 VPN 状态通知。
- `QUERY_ALL_PACKAGES`：应用分流列表；不会上传应用列表。
- 订阅 URL、节点信息和流量统计只保存在本机；项目不包含分析 SDK 或遥测。
- 为兼容 HTTP 订阅，Manifest 允许 cleartext；建议优先使用 HTTPS 订阅。
- 应用使用 `allowBackup="false"`，避免配置被系统备份带走。

## 免责声明

Aster 是用于学习 Android VPNService、Compose 与 Mihomo 集成的开源原型。使用者应遵守所在国家/地区的法律法规以及所连接服务提供商的服务条款。项目作者不对因使用本软件造成的网络中断、数据损失、账号封禁或其他后果负责。请勿将本项目用于任何违法用途。

## 许可证

除另有说明外，本项目代码以 **GNU General Public License v3.0** 发布，见 [`LICENSE`](LICENSE)。选择 GPL-3.0 是因为分发的 APK 嵌入了 GPL-3.0 的 Mihomo；分发二进制时必须同时满足上游许可证的源码提供义务。

第三方组件：

- [Mihomo](https://github.com/MetaCubeX/mihomo) — GPL-3.0
- [AndroidLibClashLite](https://github.com/Asterisk4Magisk/AndroidLibClashLite) — LGPL-3.0
- [meta-rules-dat](https://github.com/MetaCubeX/meta-rules-dat) — GPL-3.0（`Country.mmdb`、`GeoSite.dat`）
- AndroidX / Jetpack Compose — Apache-2.0
- SnakeYAML — Apache-2.0
- OkHttp — Apache-2.0

完整声明见 [`NOTICE.md`](NOTICE.md)。

## 参与贡献

见 [`CONTRIBUTING.md`](CONTRIBUTING.md)。安全问题请按 [`SECURITY.md`](SECURITY.md) 私下报告，不要在公开 Issue 中贴订阅链接或凭据。

## 致谢

感谢 MetaCubeX/Mihomo、AndroidLibClashLite、meta-rules-dat 以及 Jetpack Compose 社区。也感谢项目作者在需求、验收和真实网络环境中投入的时间。