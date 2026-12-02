# 随船换维度复测

环境为 Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6、Java 21.0.11 和 RTX 5070 Laptop GPU。原版客户端视距为 12 区块。光影客户端视距为 32 区块，使用 Sodium 0.8.13、Iris 1.8.14-beta.1 和 Complementary Reimagined r5.5.1。小船有 3 个节点，大船有 63 个节点和 8,188 个船体方块。 [测试飞船与命令](../../../experiments/seamless-handoff/README.md)

## 位姿与镜头

旧版在光影单人小船点火入轨时，第一帧替身在载荷后 702.37 ms 绘出，当时的 `presented` 为 0。828.48 ms 开始匹配，位姿差为 25.07 格和 7.47°。旧版从首次绘制开始逐帧累加时间，画面重建期间经过的时间没有累加。

`LiveShipHandoff.camera` 从载荷中的目标位姿开始外推。每帧追到最新服务端采样加最多 0.25 秒。Sable 有目标位姿时，替身贴合跟踪中的船体。光影首轮复测中，一帧用完了过渡计时，切回前仅画了一帧替身。最终实现以实际绘制为准，连续画满三帧已对齐的替身后切回真船。

`SableShipFlight.motion()` 通过 `PhysicsPipeline.getAngularVelocity` 读取世界坐标角速度，单位 rad/s。外推时将增量旋转左乘到朝向，并绕质心转动船体锚点。单元测试覆盖带初始倾角的世界轴旋转、匀加速、追赶和停包。 [Sable 物理接口](https://github.com/ryanhcode/sable/blob/9b1a3d1555d35db9fb7b1103701e7490f0a968b9/common/src/main/java/dev/ryanhcode/sable/api/physics/handle/RigidBodyHandle.java)

逐帧表记录 `presented`、`sampleTicks`、外推、跟踪、真船和实画位姿。位置单位为格，姿态记录为四元数。场景表给出首次可对照的位姿差、换回前最后一帧的位姿差和镜头在船体坐标内的相邻帧变化。 [场景表](measurements.csv)

原版单人小船首次入轨时，基线在 30,128.28 ms 才看见目标实体，当时接收界面已超时。临时去掉 `LocalPlayer.tick` 整刻拦截后，目标实体在 120.46 ms 可见。最终只拦截本地移动更新，保留 Sable 在刻首的解冻处理和刻末的位置回报。冷启动复测在 43.93 ms 看见目标实体，222.16 ms 交回真船。

32 组场景的最后一帧替身与同帧真船位姿差在记录精度内为零。相邻帧船相对镜头的位置变化最大为 0.000987 格，姿态变化最大为 0.150004°。原版两组的首个目标世界帧即显示实时画面，交接窗口中最长一帧为 54.47 ms。 [场景表](measurements.csv)

原版单人组使用 `c7926fb`。其余三组使用 `d8afa1f`。加入乘员同步修复后，又复测了冷启动、停包和光影专用服 RCS。

## 驾驶 HUD

在目标船体可用后，替身和真船都读目标船体的 HUD 数据。原版专用服的小船点火用例中，切换前后都显示节流 55%、一级、热负荷 45%。燃料和海拔按正常飞行数据更新。六帧表从 `-3` 到 `-1` 列出最后三帧替身，从 `0` 到 `2` 列出真船的前三帧。 [HUD 逐帧数值](hud-switch.csv)

## 光照

替身在目标维度按节点中心采样光照。天光取节点位置的值，方块光取节点与船体锚点两者中的较大值。船体网格按节点保存，烘焙时仍查询整艘船的相邻方块。

原版下使用地形的 `cutoutMipped` 和 `translucent`。仅切到地形渲染类型时实测替身偏亮。加入 Sable 的方向光后，点火大船在 `(465, 155)` 起的 10×10 像素区内，替身和真船的 Rec.709 平均亮度均为 154.07。图中从左至右是源船、替身和真船。 [原版截图](light-dedicated12-349-light.jpg)

光影单人点火大船的 `(108, 405)` 区域同样取 10×10 像素。替身为 99.74，真船为 100.30，相差 0.56%。 [光影截图](single-shader32-349-light.jpg)

原版单人点火大船的 `(505, 100)` 区域测得替身 123.16、真船 124.16，相差 0.81%。光影专用服点火大船的 `(374, 165)` 区域测得替身 155.78、真船 156.21，相差 0.28%。 [原版单人截图](current-single-vanilla12-349-light.jpg) · [光影专用服截图](final-dedicated-shader32-349-light.jpg)

## RCS 喷流

在光影专用服仰视点火大船。夹具保持 RCS 节点完好，并在目标维度继续执行相同的平移指令。源船、替身和目标船送到喷流渲染器的开度字节都是 `[0, 0, 1, 12]`。三张画面上的喷口光晕都向边缘渐隐，未见不透明色块。 [三阶段截图](shader-rcs.jpg) · [喷口开度](rcs-openings.csv)

## 停包与地表

专用服大船再入时暂停发包 6 秒。预测时间在载荷后 260.20 ms 达到 0.25 秒上限。直到 6,017.43 ms 的最后一个无跟踪帧，连续 678 帧的船体位置和姿态相同。 [停包录像](stall-earth-down.mp4) · [逐帧数据](stall-earth-down-frames.csv)

下降时，每块地表叠加层从自己的到达时间开始淡入。光影专用服的第 16 块在 470 ms 时的透明度纹理读数是 239，在到达 500 ms 后的首个采样帧变为 255。光影单人存档也观测到相同的线性变化。 [逐块透明度](fade.csv) · [月面下降录像](small-moon-down-comparison.mp4) · [母星再入录像](large-earth-down-comparison.mp4)

## 循环音

旧版 `SableShipSounds.frame` 用刻末船体位姿计算发声点，`ShipSoundClient.Listener.current` 读取的是上一渲染帧的镜头。高速飞行遇到长帧时，两次采样会拉开发声点和镜头的距离。`ShipSoundClient.Loop.update` 在音量衰减为零时停止 OpenAL 音源。旧录音的低电平在进入维度切换前已经出现，过渡持有的循环音对象无法续播一个已停止的音源。现在乘员的循环音用同一渲染帧的镜头和发声点混音。

对照用例在光影单人小船点火入轨前暂停绘制 480 ms，游戏逻辑继续运行。旧版重现 940 ms 的低电平，修复版测得 0 ms。录音左声道为旧版，右声道为修复版。 [镜头滞后录音](stale-camera-audio.flac)

在同一个光影单人存档中连续录制 5 次。测试从较低海拔开始点火，并在夹具中停用碰撞损伤，确保每次开始换维度前都有工作的发动机。按 5 ms 窗口比较交接前电平，五次低于参考电平 20 dB 的最长间隔都为 0 ms。 [五次录音](single-shader-engine.flac) · [电平记录](audio.csv)

## 启动兼容性

验收 JAR 中把 `HandoffPlotVisibilityMixin` 的三个方法名都改错。原版客户端成功进入专用服并完成小船点火交接。日志恰有一条 `Could not install all handoff visibility hooks`。无 Sable 的 NeoForge 专用服也达到 `Done`。标准 `gradlew.bat build` 和 `gradlew.bat --offline build -PseamlessHandoff` 均通过。

## 并排录像

左侧为 #326 的录制，右侧为本次在光影专用服重新录制的画面。待维护者确认。

| 场景 | 小船 | 大船 |
| --- | --- | --- |
| 母星入轨，第一人称 | [录像](small-earth-up-comparison.mp4) | [录像](large-earth-up-comparison.mp4) |
| 母星入轨，船外点火 | [录像](small-powered-up-comparison.mp4) | [录像](large-powered-up-comparison.mp4) |
| 卫星下降 | [录像](small-moon-down-comparison.mp4) | [录像](large-moon-down-comparison.mp4) |
| 母星再入 | [录像](small-earth-down-comparison.mp4) | [录像](large-earth-down-comparison.mp4) |
