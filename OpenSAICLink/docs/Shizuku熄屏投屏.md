# Shizuku 物理熄屏投屏

1.1.1-test3（110），默认关闭。关闭手机物理面板并保持系统和采集运行，不是按电源键锁屏，也不是车机独立桌面。

## 设置与使用

1. 在手机启动 Shizuku。ADB 模式无需 Root；重启手机后通常需要重新启动 Shizuku。
2. 打开 OpenSAICLink“设置 → 显示与操作 → 物理熄屏投屏（Shizuku）”，点击“授权 Shizuku”并在系统提示中授权。
3. 开启“投屏后自动关闭手机屏幕”。重新开始车机投屏，画面成功编码约两秒后才关闭面板。
4. 可通过车机上的悬浮“亮屏/熄屏”临时切换。悬浮“亮屏”也恢复原手机亮度，便于查看手机。
5. 停止投屏、车机切出、锁屏或无障碍断开时恢复物理显示。下一次投屏才重新尝试自动熄屏，避免抢回用户手动亮屏。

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

## 已验证与待验证

2026-12-06，REDMI K80（24117RK2CC）、Android 16、Shizuku 13.6.0：覆盖安装、授权状态、本机物理熄屏、编码持续增长、自检结束恢复、强制停止应用后恢复已检查。车机未连接，USB 视频输出、地图画面和车机触控仍需实车验收。USB 音频结论未改变。

参考：[Shizuku API](https://github.com/RikkaApps/Shizuku-API)、[scrcpy 显示电源控制](https://github.com/Genymobile/scrcpy/blob/master/server/src/main/java/com/genymobile/scrcpy/device/Device.java)、[DisplayControl](https://github.com/Genymobile/scrcpy/blob/master/server/src/main/java/com/genymobile/scrcpy/wrappers/DisplayControl.java)。第三方许可见 APK 的 `assets/licenses/`。
