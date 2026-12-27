# OpenSAICLink

当前源码为 **1.1.1-test9**：最低 Android 10，补全车机触控服务断开、重连和手势回调超时恢复，区分系统开关与实际服务连接。保留 test8 的方向循环修复和 Android 14 及以上横屏窗口铺满处理。支持左/右横屏选择、方向锁定和 Shizuku / Root 两种特权方式，主页应用强制横屏共用相同方向。保留默认关闭的 USB 应用声音、三秒测试音、独立声音日志导出、[低亮保持投屏](docs/低亮保持投屏.md) 和 [物理熄屏投屏](docs/Shizuku熄屏投屏.md)。USB 入口和验证边界见 [USB 声音试验](docs/USB音频试验.md)。GitHub 正式发布仍为最低 Android 14 的 1.1.0；Android 10/11 需使用新测试包或当前源码构建。

本目录是当前 Android 应用工程，使用 Java 17 与 Android Views。可选物理熄屏功能接入 Shizuku API/provider 13.1.5；普通投屏不要求安装或授权 Shizuku。基于上游 E6/RC 投屏核心，增加 CarPlay 风格分页主页、自定义壁纸和应用管理。

- [下载正式版 APK](https://github.com/taolei05/OpenSAIClink-Trial/releases/download/v1.1.0/OpenSAICLink-1.1.0.apk) · [Release](https://github.com/taolei05/OpenSAIClink-Trial/releases/tag/v1.1.0)
- [发布说明](docs/releases/1.1.0.md) · [更新日志](../CHANGELOG.md)
- [使用说明](docs/使用说明与实车检查.md) · [构建与签名](docs/构建与签名.md) · [车载主页开发说明](docs/车载主页开发说明.md)

## 版本与安装

| 项目 | 值 |
| --- | --- |
| 当前源码 versionName / versionCode | 1.1.1-test9 / 116 |
| 包名 | `org.opensaiclink.trial` |
| 最低系统 / 目标 SDK | Android 10（29）/ 36 |
| UI 与语言 | 原生 Android Views / Java 17 |
| 发布签名 | 本 Fork 的独立签名，沿用本次开发签名 |

同签名开发版本可以覆盖升级。上游 E6/RC 的证书不同，无法直接覆盖；不要将旧文档中的“沿用 E6 签名”用于本 Fork。密钥和密码不随源码交付。证书指纹见[根目录 README](../README.md#安装与升级)，APK 哈希与构建结果见 Release 附件及 `dist/build-info.json`。

Android 10–13 使用旧版整屏授权；通知权限只在 Android 13 及以上请求，旧系统直接打开通知设置。Android 10 使用旧版系统栏、安全边距与物理显示尺寸接口；旋转时通过服务配置变化更新采集尺寸和触控映射。Shizuku 横屏在 Android 10–13 使用主屏旋转策略，Android 14 及以上继续使用按应用兼容项；实际效果取决于机型和应用，需真机验收。变更与验证边界见 [test5 说明](docs/releases/1.1.1-test5.md)。

## 界面与操作

- 手机保留连接、应用、设置三页。“应用”页末尾只有一个添加入口，支持一次多选，无地图/音乐分类和未安装占位；列表支持分页。
- 手机端长按图标显示 ×，点击 × 移除快捷方式，点击“完成”结束编辑；操作自动保存。
- 车载横屏每页两行四列，左右滑动翻页。侧栏显示时间、电量、前两个应用快捷入口、设置和全部应用。
- 投屏主页和预览主页均支持长按拖动排序、边缘跨页；不显示添加或移除入口。未投屏时点击图标仍提示先投屏。
- 设置 → 显示与操作 → 车载壁纸：选择图片、恢复默认、预览。图片按比例居中裁切；导入失败保留原图。
- 悬浮主页按钮用于投屏时从其他应用返回车载主页；“调暗后的亮度”调整手机屏幕亮度；“双指缩放”转发车机双指手势给手机应用。
- “低亮保持投屏”默认关闭，下次投屏生效。开启后手机调至 1% 并防止自动休眠，停止后恢复原亮度；悬浮“调亮”可临时恢复。它不是真正熄屏，不会改变电源键或绕过锁屏。
- 授权 Shizuku 后，正常投屏不会自动熄屏；先在手机操作，再手动点击悬浮“熄屏/亮屏”。保留低亮作为备用，停止后恢复。手机仍解锁，不能用电源键锁屏代替。支持单个物理显示屏的手机。
- “主页应用强制横屏”默认关闭：使用所选 Shizuku / Root，仅投屏主页打开的应用临时启用，退出后恢复方向及原兼容配置。Android 14 及以上临时请求横向全宽窗口；已在后台的页面可能需重新打开，固定排版应用仍受系统支持限制。修复说明见 [test8](docs/releases/1.1.1-test8.md)。
- 连接页的车机触控状态显示实际服务是否连接；开关已开启但未绑定时明确提示。设置 → 连接 → 恢复车机触控，可清除等待中的手势，或进入系统设置重新开启本应用服务。详见 [test9 说明](docs/releases/1.1.1-test9.md)。
- 设置 → 显示与操作 → 横屏方向：默认左横屏（摄像头左、充电口右），可选右横屏。“锁定投屏方向”默认关闭，开启后本应用页面及投屏保持所选方向，断开回到连接页也保持；主页应用强制横屏使用同一选择。系统方向在有效投屏或本应用前台锁定期间临时修改，离开并结束后恢复原值。
- 设置 → 显示与操作 → 特权方式：选择 Shizuku 或 Root，再打开“物理熄屏与方向”授权。Root 模式无需 Shizuku；本应用前台锁定也由所选方式保持，退出后恢复。普通投屏不要求任一种特权授权，详见 [test7 说明](docs/releases/1.1.1-test7.md)。

## 开发环境与命令

Android Studio 打开本目录，而非仓库根目录。需要 JDK 17、Android SDK Platform 36、Build Tools 36.0.0、Platform Tools 和 Python 3。工程固定 Gradle 9.4.1、AGP 9.2.1。

先按[构建与签名](docs/构建与签名.md)设置 `JAVA_HOME`、`ANDROID_HOME` 与 `.private/signing.properties`，再运行：

```sh
sh ./gradlew :app:assembleRelease :app:lintRelease --console=plain
python3 tests/run_offline.py
python3 tests/package_release.py --certificate-sha256 YOUR_CERTIFICATE_SHA256
```

Windows 使用 `gradlew.bat` 和 `python`；也可运行 `./build-release.ps1 -CertificateSha256 YOUR_CERTIFICATE_SHA256`。打包脚本只使用 Python 标准库及 Android Build Tools，不安装额外 Python 包，不自动生成或更换签名。

## 目录

- `app/src/main/`：界面、USB 会话、屏幕采集与触控。
- `tests/`：离线协议回放、布局/迁移/会话/壁纸测试、发布核验脚本。
- `docs/`：使用、开发、签名与发布文档。
- `dist/`：构建记录；APK 和校验文件发布到 GitHub Release。

旧九宫格布局可迁移为有序分页列表；新版 `apps2:` 格式不支持直接交给旧版读取。首次迁移保存旧布局备份。不要直接降级 APK，需要回退时用相同签名和更高 versionCode 构建修复版，并先备份配置。

1.1.0 的离线回归与打包检查不替代 A7 实车验收。声音继续通过蓝牙；部分系统图层不可投屏，个别应用需要自动旋转或有自己的横屏限制。
