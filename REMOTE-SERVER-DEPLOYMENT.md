# 自建远程连接服务部署方案

本项目确定采用用户自有 Debian/Linux 服务器作为远程连接基础设施。服务端不是“万能解码器”：摄像头端必须能主动连接服务，或具备厂商授权的 P2P SDK。普通 Wi-Fi 摄像头可通过所在局域网的边缘网关接入；封闭式 4G 摄像头若只有 UID 且没有公开 SDK/API，仍需要厂商授权。

## 服务组成
1. **Signaling API（HTTPS + WebSocket）**：设备注册、在线心跳、会话协商、用户授权和短期连接令牌。
2. **STUN**：探测 NAT 映射，辅助 P2P 建链。
3. **TURN（coturn）**：UDP 打洞失败时转发加密媒体流。
4. **Edge Agent（OpenWrt / Debian / PVE LXC）**：在 Wi-Fi 摄像头所在 LAN 内调用 ONVIF 获取 RTSP URI，将媒体安全转为 WebRTC 并主动连接服务端。
5. **Android 客户端**：连接调度顺序为 LAN Direct → 厂商 P2P / WebRTC P2P → TURN Relay。

## 需要的服务器条件
- Debian 12/13 或同类 Linux，公网 IPv4 优先；若处于 CGNAT，TURN 可用性取决于上游网络和端口映射。
- 一个域名及有效 TLS 证书。
- 防火墙开放 HTTPS/WSS TCP 443、STUN/TURN UDP 3478、TURN TCP 3478，以及配置的 relay UDP 端口范围（建议 49160-49200 起步，按并发扩容）。
- TURN 长期凭据必须由后端签发短时凭据，不要把静态 TURN 密码写入 APK。
- 监控带宽、并发会话、连接失败率和磁盘日志；默认不录制媒体。

## 设备接入边界
| 摄像头类型 | 接入方式 | 是否需要额外设备/授权 |
|---|---|---|
| ONVIF + RTSP Wi-Fi 摄像头 | 局域网发现和取流；异地通过 Edge Agent + WebRTC/TURN | 异地访问需要所在 LAN 的 Edge Agent |
| 标准 RTSP 摄像头 | 局域网 RTSP；异地由 Edge Agent 拉流 | 异地访问需要 Edge Agent |
| GB/T 28181 摄像头/NVR | SIP 注册、目录查询、媒体协商 | 需要国标接入模块和设备参数 |
| 原生 WebRTC/HLS/HTTP-FLV | 按设备公开接口接入 | 依设备鉴权方式 |
| 厂商 UID/P2P 摄像头 | 厂商 SDK/API 或厂商云授权接口 | 必须有合法 SDK/API 和账号授权 |
| 只有 UID、无公开协议的封闭 4G 摄像头 | 暂不可独立接入 | 需要厂商提供 SDK/API 或固件/设备端代理 |

## 实施阶段
### 阶段 1：协议抽象与设备身份
- Android 端使用统一 CameraIdentity、CameraEndpoint、CameraCapabilities 和 CameraProtocolAdapter。
- 保持旧版 RTSP 数据可读取；逐步把 RTSP URL 从设备身份中解耦。
- 二维码解析只提取可识别字段；UID/SN 不作为鉴权凭据。

### 阶段 2：标准协议
- 完成 ONVIF 发现、认证兼容性、设备信息、媒体配置和多视频源识别。
- 增加 HLS、HTTP-FLV、WebRTC 播放适配器（按设备实际支持启用）。
- 建立 GB/T 28181 模块，按国标设备进行注册、目录和媒体测试。

### 阶段 3：远程基础设施
- 部署 HTTPS/WSS Signaling、coturn、短时凭据签发和设备在线状态。
- 实现 Android WebRTC 播放和会话协商。
- 实现 Edge Agent，使 LAN 摄像头可通过出站加密连接进行异地访问。

### 阶段 4：厂商生态
- 按品牌/型号登记 SDK/API 许可、支持功能和固件版本。
- 先接入已取得 SDK/API 的品牌；每个适配器都要经过真机测试。
- 不反编译绕过认证、不猜测私有协议、不将设备 UID 当作密码。

## 验收标准
- 同一 LAN 内 ONVIF 摄像头可自动发现并播放。
- 手机使用移动网络访问异地 LAN 摄像头时，Edge Agent 可上线并通过 WebRTC 建立会话；P2P 失败后 TURN 可回退。
- 摄像头离线、账号错误、协议不支持、厂商 SDK 缺失和中继不可用有不同错误原因。
- 设备、通道和分享授权持久化；分享链接可撤销且默认短时有效。
- 所有媒体使用加密传输；不在日志、二维码或普通偏好设置中泄露密码。
- 每种品牌/型号/固件只有在真实设备验证后才标记为“已测试兼容”。