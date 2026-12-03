# 千鸟物联 Lite：远程监控架构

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
