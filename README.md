# OpenSAICLink 1.1.0

面向支持 SAICLink 的 A7 车机的 Android 投屏应用，使用原生 **Java + Android Views** 开发。本 Fork 在上游投屏与触控核心基础上，提供 CarPlay 风格的分页车载主页、自定义壁纸和应用管理。

**当前正式版：1.1.0（2026-12-03）**。这是本 Fork 的版本发布；CarPlay 风格仅指界面，不代表支持 Apple CarPlay 协议。1.1.0 的 A7 实车兼容性仍需驻车验证。

- [下载安装包](https://github.com/taolei05/OpenSAIClink-Trial/releases/download/v1.1.0/OpenSAICLink-1.1.0.apk) · [正式发布页](https://github.com/taolei05/OpenSAIClink-Trial/releases/tag/v1.1.0)
- [1.1.0 发布说明](OpenSAICLink/docs/releases/1.1.0.md) · [更新日志](CHANGELOG.md)
- [开发与构建](OpenSAICLink/README.md) · [构建与签名](OpenSAICLink/docs/构建与签名.md) · [使用与实车检查](OpenSAICLink/docs/使用说明与实车检查.md)

当前源码为 **1.1.1-test9（未发布）**，最低支持 Android 10，补全车机触控服务断开、重连及手势回调超时的恢复，提供触控恢复入口。保留 test8 的方向循环修复与横屏窗口铺满处理。支持左/右横屏选择与方向锁定，可选择 Shizuku 或 Root 运行物理熄屏和主页应用强制横屏。包含默认关闭的 [USB 声音试验与独立声音日志导出](OpenSAICLink/docs/USB音频试验.md)、[低亮保持投屏](OpenSAICLink/docs/低亮保持投屏.md)，以及手动控制的 [Shizuku 物理熄屏投屏与应用横屏](OpenSAICLink/docs/Shizuku熄屏投屏.md)。此前 K80 / Android 16 已验证物理熄屏期间继续采集和异常退出后恢复显示；Android 10/11 的车机画面、触控仍待驻车验收。

## 主要功能

- 车载主页采用左侧快捷栏和应用网格，横屏每页八个图标，左右滑动继续浏览；应用数量不再限制为八个。
- 手机“应用”页统一添加任意可启动应用，支持多选，只保留一个“添加应用”入口。
- 手机端长按进入编辑模式，点击图标上的 × 移除快捷方式，点击“完成”退出；不会卸载手机应用。
- 投屏主页与预览主页长按拖动排序，拖到边缘可跨页移动，顺序自动保存；添加、移除仅在手机“应用”页进行。
- 自定义车载壁纸，支持恢复默认；图标统一圆角，优化白边和侧栏显示。
- 保留 USB 投屏、车机触控、双指手势、悬浮主页返回和诊断导出。点击应用启动仍要求先开始投屏。

## 安装与升级

当前源码和 **1.1.1-test9** 最低支持 **Android 10（API 29）**，目标 SDK 36；上方正式版 1.1.0 下载链接仍为最低 Android 14 的旧包，Android 10/11 请使用新测试包或自行构建。主要沿用上游 REDMI K80 / A7 的连接适配，新增兼容路径的实车效果仍需验证。触控恢复与验证边界见 [test9 说明](OpenSAICLink/docs/releases/1.1.1-test9.md)，方向及铺满策略见 [test8 说明](OpenSAICLink/docs/releases/1.1.1-test8.md)。

1. 从本 Fork 的 Release 下载 APK，可对照同页 `.sha256` 文件校验。
2. 本 Fork 1.1.0 沿用本次开发版本的签名，可覆盖已安装的同签名版本并保留应用列表与壁纸。
3. **上游 E6 / RC 使用另一张证书，不能直接覆盖安装。** 更换来源时先备份配置；卸载会清除应用数据。请勿为了升级先卸载当前同签名版本。
4. 开启“车机触控”无障碍服务，连接 USB 并授权屏幕共享。声音继续通过手机与车机的蓝牙连接播放。

本次发布证书 SHA-256：

```text
64b849cc99bf865cee5c6c4c7dce39f5ec2032ef07824b09efcca5a42ab2f855
```

## 源码与验证

当前应用工程在 **`OpenSAICLink/`**，请用 Android Studio 打开该目录。根目录工程和 E6 文档保留为历史资料。

构建需要 JDK 17、Android SDK 36、Build Tools 36.0.0 和 Python 3；Gradle 9.4.1 / AGP 9.2.1 由工程固定。签名材料保存在本机 `.private/`，不上传仓库，首次构建前须自行配置。完整步骤见[构建与签名](OpenSAICLink/docs/构建与签名.md)。

1.1.0 发布检查包含 14,007 项离线断言、Release 构建、Android Lint、APK 身份/签名/对齐检查和 E6 通信核心对照。具体结果及设备验证边界见[发布说明](OpenSAICLink/docs/releases/1.1.0.md)，附件提供 SHA-256 与构建记录。

部分系统图层可能不出现在共享画面，部分应用需要手机开启自动旋转。测试版可通过 Shizuku 尝试主页应用强制横屏，已运行页面可能需重新打开，不能保证所有应用排版正常。本项目不包含 USB 音频、内置地图/播放器或自动更新。

## 上游与历史资料

基于 [ZxxXinI/OpenSAIClink-Trial](https://github.com/ZxxXinI/OpenSAIClink-Trial) 二次开发，感谢上游对投屏协议、触控和实车适配的工作。下方 E6 内容保留当时状态，其中历史签名、安装包和验收结论不代表本 Fork 1.1.0 的交付结果。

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

