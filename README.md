# OpenSAICLink 1.2.0

面向支持 SAICLink 的 A7 车机的 Android 投屏应用，使用原生 Java + Android Views 开发。提供分页车载主页、自定义壁纸、应用管理及车机触控。

**当前正式版：1.2.0（2026-12-27）**，最低 Android 10（API 29），目标 SDK 36。支持左／右横屏与方向锁定、手动熄屏和可选 Root／Shizuku 直接触控。车载界面采用 CarPlay 风格，连接仍使用 SAICLink 协议。

- [下载安装包](https://github.com/taolei05/OpenSAIClink-Trial/releases/download/v1.2.0/OpenSAICLink-1.2.0.apk) · [SHA-256 校验](https://github.com/taolei05/OpenSAIClink-Trial/releases/download/v1.2.0/OpenSAICLink-1.2.0.apk.sha256) · [正式发布页](https://github.com/taolei05/OpenSAIClink-Trial/releases/tag/v1.2.0)
- [1.2.0 发布说明](OpenSAICLink/docs/releases/1.2.0.md) · [更新日志](CHANGELOG.md)
- [使用与实车检查](OpenSAICLink/docs/使用说明与实车检查.md) · [开发与构建](OpenSAICLink/README.md) · [构建与签名](OpenSAICLink/docs/构建与签名.md)

## 主要功能

- 分页车载主页：侧栏时间、电量和快捷入口，横屏每页八个图标，可继续添加应用。
- 手机“应用”页统一多选添加，长按移除；投屏和预览页支持排序、边缘跨页拖动，配置自动保存。
- 自定义壁纸、双指手势、悬浮返回主页、日志导出。第三方应用仍须先投屏再启动。
- 左／右横屏和方向锁定共用同一选择，默认左横屏为摄像头左、充电口右；修复重复方向申请造成的旋转循环。
- Shizuku／Root 可选授权：手动物理熄屏、主页应用横屏，以及默认关闭的原生直接触控。保留无障碍回退和触控恢复入口。
- 按下／抬起立即处理，连续移动固定截止时间补发；触控日志异步采样，投屏可选最高 15／30 帧。
- 默认关闭的 [USB 声音试验](OpenSAICLink/docs/USB音频试验.md)、[低亮保持投屏](OpenSAICLink/docs/低亮保持投屏.md) 与 [物理熄屏和横屏](OpenSAICLink/docs/Shizuku熄屏投屏.md)。

## 安装与升级

1. 下载本 Fork 的 1.2.0 APK，可与同页 `.sha256` 文件核对。
2. 本 Fork 1.1.0 和 1.1.1 测试版可直接覆盖升级，保留设置、应用列表与壁纸，不要先卸载。上游 E6/RC 证书不同，不能直接覆盖，更换来源前先备份。
3. 开启“OpenSAICLink 车机触控”无障碍服务，连接车机 USB，开始投屏并按系统提示授权共享整个屏幕。
4. 需要直接触控时，在“设置 → 显示与操作”选择并授权 Root／Shizuku，再选择“车机触控方式 → 直接触控”。默认继续使用无障碍。

发布证书 SHA-256：

```text
64b849cc99bf865cee5c6c4c7dce39f5ec2032ef07824b09efcca5a42ab2f855
```

## 源码与验证

当前应用工程在 `OpenSAICLink/`，Android Studio 应打开该目录。构建使用 JDK 17、Android SDK 36、Build Tools 36.0.0、Gradle 9.4.1、AGP 9.2.1 和 Python 3；签名材料与本地 SDK 配置不随源码上传。

Release 构建、Android Lint、十四组离线回归，以及 APK 身份、签名、对齐和通信核心核验结果随 Release 提供。触控优化回归包含两份历史 A7 记录回放；手机安装与接口探测不能代替车机验收，详细范围见[发布说明](OpenSAICLink/docs/releases/1.2.0.md)。

实际直接触控、倒挡返回、跨机型铺满、15/30 帧手感和 USB 音频出声仍待驻车验收。Android 14 及以上尝试应用全宽横屏；Android 10–13 的固定竖屏应用受系统能力限制。已打开的旧页面可能需正常退出后重新打开。默认声音沿用蓝牙，不含内置地图、播放器或自动更新。

## 上游与历史资料

基于 [ZxxXinI/OpenSAIClink-Trial](https://github.com/ZxxXinI/OpenSAIClink-Trial) 二次开发。下方 E6 内容保留当时状态，其历史签名、安装包与验收结论不代表本 Fork 1.2.0 的交付结果。

---

# OpenSAICLink 地图投屏试验 E6

## 当前版本：E6（2026-10-24）

E6 已由用户完成 K80 实车验收并确认功能正常。移除原桌面辅助横屏，增加无障碍投屏前置、第三行三个应用位，修正双指抬起坐标，提供悬浮主页返回；USB 音频继续暂停。

- [E6 安装包](dist/OpenSAICLink-E6-0.6.0.apk)、[E6 安装与使用](E6安装与使用.md)、[GitHub Release v0.6.0-e6](https://github.com/ZxxXinI/OpenSAIClink-Trial/releases/tag/v0.6.0-e6)
- 实车验收针对同一 E6 源码的首次签名构建；仓库中的 APK 是之后用相同源码和同一测试签名重建的归档文件，签名时间不同，因此文件哈希不同。
- [E5 实车问题复盘](analysis/e5-car-20261024/E5实车问题复盘与E6修正.md)
- [E5 验证报告](E5验证报告.md)、[E4 验证报告](E4验证报告.md)
- [USB 音频留档](USB音频协议研究留档.md)

## 架构与验收目标

- 独立包名 org.opensaiclink.trial，不重签或覆盖原版 SAICLink。电脑端制作可安装 APK，实车接受性需 K80 驻车验证。
- Android USB accessory 字节流 → WL 帧解析/握手 → MediaProjection 采集 → MediaCodec H.264 → type 6 USB 输出。
- 使用 Android 平台 API，无第三方运行依赖，无原版 32 位 Native 库。前台服务负责 USB 和录屏，切换地图时持续运行。
- E6 通过用户授权的无障碍服务执行最多双指手势，提供悬浮主页入口；声音沿用手机/现有车机播放路径，USB 音频暂停。
- 原版 APK、A7 固件、新提供的库和高德车机 APK 均作为只读输入。

## 资料判断

- 实车版本 AP31_MCE_10.25_MP5_21.12_210128_R 已在另一会话与 A7 包目标版本核对；主机为嵌入式 Linux/Qt。
- 新提供的 libwlchannel.so 是 AArch64 Android JNI 库，含 WeLink_SDK、onMuReady/responseWeLink 等实现痕迹，但来源、配套 Java 层和适配性未确认。它不是完整的协议说明；E2 不加载它。
- 高德车机 APK 为 com.autonavi.amapauto 5.3.0.600050，只有 armeabi-v7a 库，属于 Android 应用，不能直接装到 A7 Linux。E2 调用手机上现有高德 com.autonavi.minimap 或百度 com.baidu.BaiduMap。
- 资料哈希及原 APK 的 SDK 指令审计保留在本地工作副本，未将原始 APK、固件和大型录屏推送到源码仓库。

## 协议边界

- WL 固定头为 8 字节，目前验证的是 ext=0 路径。复审发现 A7 对非零 ext 的长度定义与 E2 接收器不同；此前泛化的扩展长度表述撤回，详见下方复审报告。
- onHuReady 回复 onMuReady；requestWeLink 独立回复 responseWeLink。收到 config 才记录会话配置完成，不把 type 104=1 当作成功。
- 默认 protocol 2 直接发送 type 6/9；不强制加入 type 107 隧道，不假设 type 106 已实际改变块大小。
- 遵循车机发来的暂停/切出状态，记录限制消息；应用退后台本身不触发停止。
- 屏幕共享由用户授权；无障碍手势服务必须连接后才能投屏；不读取无障碍页面内容，无麦克风、定位、联系人权限，地图自行处理定位。

## 历史状态（以下保留当时的结论）

2026-10-23 追加复审：基础握手和当前 K80 视频形态匹配，完整 2711 帧原 ARM 回放通过。USB 写入停滞缺少退出和恢复，另有非零扩展头、帧率重配置、辅助 NAL 的条件性缺口。E2 安装包保持原版本，见 [E2 与 A7 协议通信复审](analysis/e2-protocol-review-20261023/E2与A7协议通信复审.md)。

E1 已完成实车配置但出现黑屏。已在 A7 原 ARM 解析函数中复现 SPS/PPS/IDR 单包不兼容；E2 改为参数分包。5027 项主机断言、3 段真实首包回归、Android 16 模拟器录屏/后台/停止/导出通过；E2 尚未安装到 K80，实际车机显示待下一次驻车验收。

- [E2 安装与驻车验证](E2安装与驻车验证.md)
- [E2 验证报告](E2验证报告.md)
- [黑屏复盘与修复](analysis/car-20261023/黑屏复盘与E2修复.md)
- [工程模式照片分析与 CarPlay](analysis/car-20261023/工程模式照片分析.md)
- [E1 验证记录](验证报告.md)
- [变更记录](变更记录.md)

## 参考

- https://developer.android.com/media/grow/media-projection
- https://developer.android.com/develop/connectivity/usb/accessory
- https://developer.android.com/studio/publish/app-signing
## 方案选择记录

| 方案 | 本轮判断 |
|---|---|
| 重签并恢复原版全屏路径 | 需处理原应用包身份、旧生命周期和多个业务模块，变更影响面较大 |
| 直接加载新提供的 libwlchannel.so | 缺配套 Java/API 文档，来源和适配性待确认 |
| 独立平台 API 试验客户端 | 选择此方案，分阶段验证 USB、录屏和视频；原版可作为对照，车机接受性仍待实测 |

## 本机复现

- 构建：准备 JDK 17、Android SDK 36（含 build-tools 36.0.0），设置 `JAVA_HOME` 和 `ANDROID_HOME`，运行 `python build.py`。仓库不保存 SDK、JDK、本地签名密钥或模拟器 AVD。
- `python build.py` 始终执行基础协议和触摸逻辑测试。需要大型实车录屏语料的回归只在本地 `analysis/` 数据存在时运行；缺失时构建信息明确记录 `SKIP`，不冒充通过。
- 设备测试脚本用于本地 K80/模拟器复现，含硬编码的 ADB 目标和本机工具路径，使用前需按实际环境修改。原始大体积诊断和证据 ZIP 未上传。
- 首次构建会创建本地测试签名。该签名只适合试验，不要作为正式生产签名来源。

## 最终验收

- 2026-10-24：用户在 K80 与目标车机上测试 E6，确认“测试没有问题”。本轮未提供新的诊断 ZIP 或照片，因此仓库不声称该反馈包含额外的量化延迟或硬件解码结果。
- 历史结论、静态协议审查、模拟器结果和用户实车反馈分别记录；前者不能替代硬件实测。

## 仓库资料边界

为避免把多 GB 的私密设备录屏和镜像纳入源码仓库，以下只保留在本机：`emulator/`、原始诊断和录屏、`evidence/`、`signing/`、解压依赖及大的分析二进制。仍提交源码、测试、精简的 JSON/日志/触控样本、说明文档及 E6 APK。用户提供的原版 SAICLink APK、车机固件和高德车机 APK 不重新分发。

## 支持

<img src="\README.assets\image-20261025204820819.png" alt="image-20261025204820819" style="zoom:33%;" />

