# 千鸟物联 Lite：CloudBirds 设备兼容与远程监控架构

## 兼容目标：千鸟物联（CloudBirds）生态

本项目的主要兼容目标调整为：覆盖尽可能多的、能够通过官方「千鸟物联」App（CloudBirds，Android 包名 `com.dayunlinks.cloudbirds`）添加和观看的摄像头，而不只支持标准 ONVIF/RTSP 设备。官方公开介绍包含实时视频、双向语音、远程云台、录像回放、移动侦测/报警推送、设备分享及云存储等能力；官方隐私政策也说明 App 会扫描二维码读取网络摄像机 ID。参考：[官方产品网站](https://www.cloudbirds.cn/)、[官方隐私政策](https://privacy-policy.dayunlinks.cn/PrivacyPolicy_birds_Cn.html)。

### 兼容策略

- 建立 `CloudBirdsProvider` 适配层，将设备发现/绑定、设备列表、在线状态、实时视频、PTZ、回放、告警等能力抽象为统一接口。
- 首选向深圳市千鸟祥云技术有限公司申请正式 Android SDK、设备接入 API、P2P/媒体 SDK、协议说明及测试账号/测试设备；不把官方 App 私有接口当作稳定公开 API。
- 只有获得授权且有正式接口后，才实现 CloudBirds 适配器；其他支持 ONVIF/RTSP 的设备继续由通用适配器接入。
- 对不同设备型号/固件建立能力矩阵，按设备实际能力启用视频、双向语音、PTZ、TF 卡回放、云回放和报警，不宣称所有型号都支持全部功能。
- 二维码 UID/SN 只用于识别设备，不作为身份认证凭据；不能用 UID 猜测或绕过设备云端鉴权。

## 目标

同时支持：
- 4G SIM 摄像头（设备直接通过蜂窝网络联网）。
- Wi-Fi / 有线网络摄像头（位于家庭/办公室路由器后）。
- 手机通过移动数据或任意异地 Wi-Fi 远程观看。
- 同一局域网时优先本地直连，降低延迟和服务器带宽成本。

## 连接拓扑

客户端按以下顺序选择连接路径：

1. **LAN Direct**：同网段时使用 ONVIF 获取设备能力和 RTSP URI，直接播放。
2. **P2P**：异地时通过 HTTPS 信令交换会话信息，STUN 探测公网映射并尝试 UDP 打洞；媒体优先走 DTLS-SRTP/WebRTC。
3. **Relay**：P2P 失败时使用 TURN 或自建媒体中继。设备端和手机端都必须能主动向公网服务建立出站连接。
4. **Unavailable**：没有可用 P2P/Relay 端点时明确提示设备暂不支持远程访问，不把二维码识别成功误报为视频连接成功。

## 两类设备的接入方式

### Wi-Fi / 有线摄像头

- LAN 侧由 ONVIF WS-Discovery 找到设备。
- 通过 ONVIF SOAP GetDeviceInformation、GetProfiles、GetStreamUri 获取准确流地址。
- 若摄像头本身支持标准 ONVIF/RTSP，但不支持远程 P2P，需要在其所在网络部署一个边缘网关（可运行于 OpenWrt、PVE LXC 或小型 Linux 主机）。
- 网关主动连接信令服务，并把媒体转换/转发为 WebRTC；路由器不必开放摄像头入站端口。
- 另一种可选方式是手机与家庭网关使用 WireGuard/Tailscale VPN，但这不是“无需 VPN”的默认方案。

### 4G SIM 摄像头

- 先扫描机身二维码，解析设备型号、UID/SN、厂商、协议版本和可能存在的连接参数。
- 4G 网络常处于运营商 CGNAT，手机不能直接访问摄像头的私网地址，也不能假设 UDP 打洞一定成功。
- 若设备有公开且获授权的 P2P SDK/API，开发对应适配器并由厂商协议完成设备认证和会话建立。
- 若设备可刷写/配置自有代理，则由设备主动向公网信令/中继服务发起 TLS 出站连接。
- 若二维码只有 UID/SN，且没有 SDK、公开协议或设备端代理能力，则无法仅凭 UID 实现独立远程视频；必须向用户显示型号/协议不兼容，而不能绕过厂商鉴权。

## 服务端组成（部署后才能提供真正的远程能力）

- HTTPS/WSS Signaling：设备注册、在线心跳、会话协商、设备授权和短时令牌。
- STUN：发现 NAT 映射。
- TURN / Media Relay：穿透失败时中继媒体。需配置 TLS、鉴权、限速、日志脱敏和带宽监控。
- 可选设备网关 Agent：在摄像头所在 LAN 内拉取 RTSP/ONVIF 流，建立向外的加密 WebRTC 会话。
- 设备身份与用户权限：每台设备独立密钥/凭据，短时访问令牌，分享授权可撤销。

## 安全要求

- 不将摄像头 RTSP 用户名/密码写入日志或二维码明文。
- 所有信令走 HTTPS/WSS；媒体使用 DTLS-SRTP 或等效加密。
- UID/SN 只作为设备查找标识，不作为认证凭据。
- 使用短时令牌、设备绑定校验、速率限制和可撤销分享授权。
- 中继服务不应提供匿名任意 RTSP 代理。

## 当前代码状态（诚实边界）

当前分支已有扫码识别、手动 RTSP、Media3 RTSP 播放、基础 ONVIF WS-Discovery 和加密本地设备列表。新增的 `RemoteConnectionPolicy` 是连接路径决策模型，不是已经工作的 P2P/TURN 实现。

尚未完成：
- ONVIF SOAP GetProfiles/GetStreamUri 和设备认证。
- WebRTC 客户端、信令协议与设备身份注册。
- STUN/TURN 服务部署与凭据签发。
- 4G 摄像头厂商 SDK/协议适配器。
- Wi-Fi 摄像头边缘网关 Agent。
- 真机跨网络测试。

## 实施顺序

1. 完成 ONVIF SOAP，验证 Wi-Fi 摄像头本地流。
2. 确定一款 4G 摄像头型号，读取二维码原始内容并确认厂商/协议/SDK 授权情况。
3. 建立信令服务、STUN/TURN 与设备注册模型。
4. 为不支持原生 P2P 的 Wi-Fi 摄像头实现 OpenWrt/Linux 边缘网关 Agent。
5. 接入 WebRTC 播放器，完成 LAN → P2P → Relay 自动回退。
6. 分别使用手机流量和异地 Wi-Fi 对两类设备进行真实网络测试。

## 首轮测试矩阵

| 设备 | 手机网络 | 预期路径 |
|---|---|---|
| Wi-Fi 摄像头，同一 LAN | Wi-Fi | LAN Direct |
| Wi-Fi 摄像头，异地 | 手机流量 / 异地 Wi-Fi | P2P，失败则 Relay（需要边缘网关） |
| 4G 摄像头 | 手机流量 / 异地 Wi-Fi | 厂商授权 P2P，失败则设备端 Relay |
| 不支持 P2P 的 4G 摄像头且无设备端 Agent | 任意 | 明确提示不兼容，不可远程播放 |


## 千鸟物联官方兼容的必要条件

官方产品资料表明，千鸟物联是面向网络摄像机的专用 App，支持多设备管理、远程实时观看、双向语音、云台、录像回放、报警和设备分享。其设备接入可能包含厂商云/P2P 服务，不等同于通用 RTSP。要实现真正的生态兼容，需要厂商提供并授权：
- Android SDK/AAR 或正式 API 文档；
- 设备二维码/UID 的解析规范与绑定流程；
- 设备认证、会话信令、P2P 建链及媒体解码接口；
- PTZ、双向语音、TF/云录像、报警等功能接口；
- 测试账号、至少一台 4G 与一台 Wi-Fi 测试设备，以及 SDK 再分发许可。

在拿到上述资料之前，项目可以完成通用 ONVIF/RTSP 路径、适配器接口、设备信息识别和 UI，但不能承诺“所有千鸟物联设备”均可远程播放。官方 App 的私有协议若未经授权，不应通过复制其登录凭据、绕过认证或调用未公开接口来实现兼容。
## 2026-12-03 implementation status: ONVIF local streaming

The Android client now has an initial standards-based ONVIF Media1 flow:

1. WS-Discovery locates ONVIF NetworkVideoTransmitter services on the same LAN.
2. The user enters the camera's local ONVIF username/password (anonymous access can be tried).
3. The client calls Device GetCapabilities, reads the Media XAddr, then calls Media GetProfiles and GetStreamUri.
4. The returned RTSP URI is stored in the app's encrypted local camera store and can be played with Media3 RTSP.

Authentication currently implements WS-Security UsernameToken PasswordDigest. This is not universal: cameras requiring HTTP Digest authentication, proprietary SOAP extensions, nonstandard ONVIF behavior, or vendor-only APIs may still fail. ONVIF discovery is LAN multicast and normally does not cross routers/VLANs. A returned RTSP URI may also be reachable only from the same LAN.

### Compatibility levels

| Capability | Status |
|---|---|
| QR scanning and plain JSON/IP/RTSP parsing | Implemented, format-dependent |
| ONVIF WS-Discovery | Implemented; same-LAN multicast |
| ONVIF GetCapabilities / GetProfiles / GetStreamUri | Initial implementation; requires device testing |
| RTSP playback | Implemented through Media3; codec/auth compatibility varies |
| Camera PTZ / two-way audio / playback search / alarm events | Not implemented |
| Vendor UID / encrypted QR / proprietary P2P | Not implemented; no private-key guessing |
| Remote access through user-owned VPN or edge gateway | Architecture only; gateway not implemented |
| Vendor-cloud-free remote access for arbitrary 4G CGNAT cameras | Not possible without device-side or site-gateway outbound connectivity |

Do not label a camera as compatible until it has been tested against a real device model and firmware. The app does not send camera credentials to a vendor cloud; credentials and stream URLs are retained locally using Android encrypted preferences.
## Persistent pairing, gallery QR, three-view preview and sharing

- Live QR scanning uses a dedicated portrait-only capture activity. Gallery import uses Android's image picker and ZXing to decode QR images.
- Camera profiles (stable local record ID, display name, device identifier, host, RTSP URI) are stored in EncryptedSharedPreferences. Older saved profiles remain readable; deviceId is optional.
- Three preview slots are saved by camera record ID. The app releases player resources when backgrounded, then restores the saved slot-to-camera bindings and reconnects on resume/relaunch. This avoids rescanning/re-pairing; it does not promise uninterrupted playback while the app is closed.
- A camera can be assigned to any of the three preview slots. Three simultaneous RTSP sessions depend on phone decoding capacity, network bandwidth, and camera stream limits.
- Sharing offers phone-number SMS composer, a QR code that can be sent through WeChat, and Android system sharing. Imported shared QR JSON is recognized by the gallery/live scanner.
- Share payload contains the RTSP URL and may contain embedded credentials. It is shown with a warning and must only be sent to trusted recipients. No vendor cloud is used.

Phone-number sharing opens the user's SMS application with a prefilled message; the user confirms sending. WeChat delivery uses Android's system share sheet with the QR image. The app cannot silently send SMS or force a particular WeChat account.

## Automatic multi-view channel detection

- ONVIF Media profiles are enumerated when pairing a device. The app reads each profile's VideoSourceConfiguration / SourceToken and treats distinct source tokens as independent camera views.
- Profiles that reference the same video source (for example main-stream and sub-stream quality profiles) are grouped as one view to avoid falsely counting a single lens twice.
- Each detected source gets its own RTSP URI and is saved under the paired camera record. Up to three detected views are automatically assigned to the three preview panes; the selected channel index is persisted and restored.
- Devices that do not expose ONVIF VideoSource tokens are conservatively treated as one view. A proprietary multi-lens camera may require its documented local API or protocol support; the app cannot infer hidden channels from an arbitrary single RTSP URL.
- The preview grid hides unused panes. Detection depends on the camera exposing distinct sources through ONVIF and on the camera firmware permitting RTSP access to each source.


## Multiple camera devices and mixed live preview

The encrypted local camera store supports multiple independently paired camera devices. Each device retains its own identity, host, RTSP endpoint, and detected ONVIF channels. The three live-preview slots are shared across all paired devices, so a user can display channels from different devices together (for example, two channels from camera A and one from camera B). Auto-assignment preserves slots already occupied by other devices and fills only free slots; it does not silently replace another camera. If all three slots are occupied, additional channels remain saved in the device list and can be selected after a slot is freed. Device records and slot-to-device/channel bindings persist locally across app restarts.


## 2026-12-03 mobile network awareness increment

- The Android app now observes the system default network using `ConnectivityManager.registerDefaultNetworkCallback`.
- The header displays whether the active route is Wi-Fi, cellular/SIM, Ethernet, another network, or offline, and updates when Android changes the default route.
- This is network detection and UI status only. It does not yet establish P2P sessions, run STUN checks, negotiate WebRTC, allocate TURN credentials, or relay camera media. The UI explicitly reports that the remote P2P service is not yet connected.
- The app continues to retain paired camera records and preview assignments locally. Existing RTSP playback is not yet guaranteed to migrate a live RTSP socket between networks; reconnect behavior and transport-specific network binding remain follow-up work.
