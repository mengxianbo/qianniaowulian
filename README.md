# 千鸟物联 Lite（本地免登录监控版）

本项目当前开发目标已调整为**独立的本地网络监控客户端**：不使用千鸟物联厂商云账号、不调用厂商云绑定/转发接口，也不包含广告、统计 SDK 或云增值业务。原官方 7.2.5 APK 是用户提供的功能与交互参考，不是本项目的代码依赖。

## 连接范围
- 本地局域网 IP / RTSP 视频流
- ONVIF WS-Discovery 局域网设备发现
- 摄像头本机用户名和密码认证仍然有效，不绕过设备访问控制
- 不承诺通过普通公网直接连接异地摄像头；跨网络访问需用户自行建立安全的 VPN/私有网络，并让手机能够路由到摄像头所在网段

## 已建立的 Android MVP
- Kotlin + AndroidX
- Android 7.0+（minSdk 24）
- 手动添加 RTSP 地址
- Media3 RTSP 播放器
- WS-Discovery 搜索 ONVIF NetworkVideoTransmitter
- 设备列表和加密本地存储
- GitHub Actions 自动构建 Debug APK

开发分支：[`local-only-mvp`](https://github.com/mengxianbo/qianniaowulian/tree/local-only-mvp)

## 当前功能边界
当前 MVP 的 ONVIF 功能仅完成设备发现，**尚未完成** ONVIF 设备认证、GetProfiles、GetStreamUri、PTZ、双向语音和录像检索。因此发现到的 ONVIF XAddr 不是 RTSP 视频地址；当前播放需要手动提供摄像头的 RTSP URL。

## 后续开发
1. ONVIF SOAP 认证与 GetDeviceInformation / GetProfiles / GetStreamUri。
2. ONVIF PTZ 控制及状态读取。
3. 多路预览、截图、本地录像与回放。
4. 按设备能力实现音频和双向语音。
5. 真机兼容性验证和正式签名发布。

## 构建
在仓库根目录执行 `gradle assembleDebug`。GitHub Actions 工作流位于 `.github/workflows/android.yml`，构建成功后会上传 `qn-local-debug-apk` artifact。Debug APK 仅供测试；正式发布需配置独立 release keystore。

## 原始参考 APK
用户提供的千鸟物联 7.2.5 APK 仅用于确认应用功能范围、交互参考和兼容性研究。新客户端采用独立 applicationId `cn.mengxianbo.qianniaolocal`，不覆盖原版应用。
