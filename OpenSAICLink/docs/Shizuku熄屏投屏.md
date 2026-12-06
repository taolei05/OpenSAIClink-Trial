# Shizuku 物理熄屏投屏

1.1.1-test4（111），手动控制。关闭手机物理面板并保持系统和采集运行，不是按电源键锁屏，也不是车机独立桌面。

## 设置与使用

1. 在手机启动 Shizuku。ADB 模式无需 Root；重启手机后通常需要重新启动 Shizuku。
2. 打开 OpenSAICLink“设置 → 显示与操作 → 物理熄屏投屏（Shizuku）”，点击“授权 Shizuku”并在系统提示中授权。
3. 开始车机投屏后，先正常在手机操作。准备好后点击悬浮“熄屏”，或此页的“立即熄屏（已投屏时）”。正常投屏不会自动关闭面板，旧自动熄屏配置也不再读取。
4. 通过悬浮“亮屏/熄屏”手动切换。悬浮“亮屏”也恢复原手机亮度，便于查看手机。
5. 停止投屏、车机切出、锁屏或无障碍断开时恢复物理显示。重新开始投屏后仍需手动点击“熄屏”。

低亮保持投屏可同时开启：成功时物理熄屏优先；Shizuku 不可用或失败时，使用已经开启的低亮配置。没开启低亮时沿用普通亮度配置，不强制改为 1%。普通投屏不要求 Shizuku。

手机仅关闭物理面板，仍保持解锁，物理触摸也未额外禁用。不要把该功能当作锁屏或隐私保护。按电源键可能改变锁屏与采集状态；应用保留原有锁屏时禁用车机手势的检查。

## 本机检查

“本机熄屏自检（10 秒）”在屏幕共享授权后采集当前动态测试页，约两秒后熄屏，十秒后恢复。页面显示熄屏后编码帧是否增长；不会保存音视频，也不会消耗“记录下一次投屏问题”开关。

仅使用编码帧数无法保证车机实际画面正确或触控正常，仍需驻车检查动态画面、地图操作、悬浮亮屏和拔线恢复。采集期间不要运行会暂时断开无障碍服务的 UI 自动化检查，否则会触发保护并使自检无效。

## 实现与恢复

- 通过 Shizuku UserService 以 shell 身份调用底层 `SurfaceControl.setDisplayPowerMode`。Android 14 及以上显示 token 通过系统 `DisplayControl` 获取，参考 scrcpy 的系统类加载方法。只支持一个物理面板，遇到多个物理屏幕时拒绝操作，避免误关其他显示。
- `cmd display power-off 0` 在本机关闭面板后使编码停在 46 帧，因此未采用该方案。底层接口测试中熄屏时编码从 42 增至 196；用户确认手机完全熄灭。
- 应用每两秒续约；独立服务最多约八秒未收到心跳时恢复面板。应用进程 Binder 死亡时立即恢复；恢复失败保留待恢复状态并重试。进程死亡测试中 SurfaceFlinger 从 `powerMode=Off` 回到 `powerMode=On`。
- 特权接口仅允许应用 UID 调用固定的显示操作，不暴露任意命令执行。Shizuku provider 使用系统签名权限保护；不新增互联网或存储权限。
- Shizuku 服务被系统强制终止等情况无法保证所有机型的恢复行为，未做跨机型验收。测试时可用电脑在必要时通过 `cmd display power-off 0` 后接 `cmd display power-reset 0` 恢复显示；不能用这组命令判断采集已保持。

## 主页应用强制横屏

“设置 → 显示与操作 → 主页应用强制横屏（Shizuku）”默认关闭，和手动熄屏独立。仍须先开始投屏，再从车载主页点击应用；预览不启动应用。

启用后先为所选应用应用 Android 方向兼容策略，再启动应用。不强制结束第三方应用进程；已在后台的旧页面可能需要退出并重新打开，固定排版、应用主动退出兼容等情况可能无法正确横屏。不能保证所有应用都能重新排版。Android 可能缓存旧页面的方向策略；停止投屏后若旧页面仍横屏，也需要正常退出该应用再重新打开。

仅临时修改所选应用的 `OVERRIDE_ANY_ORIENTATION`（265464455）和 `OVERRIDE_LANDSCAPE_ORIENTATION_TO_REVERSE_LANDSCAPE`（266124927），以及主屏方向策略。退出应用、关闭开关、停止投屏、锁屏、无障碍断开或应用进程死亡后恢复先前配置；无心跳时独立服务在约八秒后恢复。原来未设置的兼容项恢复为未设置，已有开关恢复原值；不清除其他兼容配置。不记录第三方应用页面内容。

“强制横屏自检（5 秒）”创建一个明确要求竖屏的本应用页面，检查它收到的实际横屏配置，再释放策略。它只验证新建页面，不代表所有第三方应用已适配。K80 的单独全局锁定横屏测试仅使显示器旋转，固定竖屏页面仍有黑边，因此增加上述按应用策略。

参考：[Android 方向兼容策略](https://developer.android.com/guide/practices/device-compatibility-mode)、[Android 16 兼容更改](https://developer.android.com/about/versions/16/reference/compat-framework-changes)。

## 已验证与待验证

2026-12-06，REDMI K80（24117RK2CC）、Android 16、Shizuku 13.6.0：覆盖安装、授权状态、本机物理熄屏、编码持续增长、自检结束恢复、强制停止应用后恢复已检查。车机未连接，USB 视频输出、地图画面和车机触控仍需实车验收。USB 音频结论未改变。test4 最终构建的固定竖屏页面横屏自检通过，用户确认；系统方向与临时兼容项均恢复原值。前一整合构建的强制停止应用恢复测试也已通过。

参考：[Shizuku API](https://github.com/RikkaApps/Shizuku-API)、[scrcpy 显示电源控制](https://github.com/Genymobile/scrcpy/blob/master/server/src/main/java/com/genymobile/scrcpy/device/Device.java)、[DisplayControl](https://github.com/Genymobile/scrcpy/blob/master/server/src/main/java/com/genymobile/scrcpy/wrappers/DisplayControl.java)。第三方许可见 APK 的 `assets/licenses/`。
