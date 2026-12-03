# 千鸟物联 Lite（本地版）

独立 Android 客户端原型：不接入千鸟物联云账号、厂商云绑定或云端转发。原 7.2.5 APK 仅作为用户提供的功能与界面参考，不复制其私有代码或绕过其认证。

## 当前 MVP
- Android 7.0+，Kotlin。
- 手动添加 RTSP 摄像头地址并保存设备列表。
- Media3 RTSP 实时播放。
- WS-Discovery（UDP 239.255.255.250:3702）搜索 ONVIF NetworkVideoTransmitter 服务。
- 设备信息本地加密保存。
- 不含广告、统计、账号登录或厂商云 SDK。

## 重要限制
当前版本的 ONVIF 搜索仅发现设备服务地址；尚未实现 ONVIF 用户名/密码认证、GetProfiles / GetStreamUri、PTZ、音频回传和录像检索。发现到的 ONVIF XAddr 不是 RTSP 地址，不能直接当作视频流播放。后续需完成 ONVIF SOAP 客户端，并按设备能力启用 PTZ、双向语音和录像回放。

RTSP 地址需由摄像头配置页面、说明书或 ONVIF GetStreamUri 提供。常见端口为 554，但路径因厂商而异。设备用户名密码仍由摄像头验证；本应用不绕过鉴权。

## 构建
```bash
gradle assembleDebug
```
APK 输出：`app/build/outputs/apk/debug/app-debug.apk`。GitHub Actions 自动构建并上传 Debug APK artifact。Debug 签名仅用于测试；正式发布需配置 release keystore 和 GitHub Actions Secrets。

## 后续里程碑
1. ONVIF SOAP：GetDeviceInformation、GetProfiles、GetStreamUri。
2. ONVIF PTZ：ContinuousMove、Stop、GetStatus。
3. 本地凭据安全管理和连接测试。
4. 多画面预览、截图、录像及本地回放。
5. 不同品牌 ONVIF/RTSP 设备的真机兼容性测试。
