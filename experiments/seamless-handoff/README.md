# 实时维度交接原型

原型的样船和客户端探针引用 `BakedPart`、`ShipFlightClient.visibleHud` 等旧接口。使用固定提交 `98263e53888895c928b5473fc99fa98ddab72f69` 构建。 [固定版本](https://github.com/jxt159753/BlockSpaceProgram/tree/98263e53888895c928b5473fc99fa98ddab72f69/experiments/seamless-handoff)

```sh
git worktree add --detach ../bsp-seamless-handoff 98263e53888895c928b5473fc99fa98ddab72f69
cd ../bsp-seamless-handoff
./gradlew -PseamlessHandoff build
```

本页保留 #314 的原型与实测。复测用的 `-PseamlessHandoff` 构建复用同一批测试飞船，`handoffMode=baseline` 选择停帧过渡，`handoffMode=live` 选择 #326 的实时交接。停包用例可以用 `-PhandoffStallMillis=6000` 延迟换维度后的服务端步骤。逐帧数据写入客户端运行目录的 `handoff326-*.csv`。 [#314 原型版本](https://github.com/jxt159753/BlockSpaceProgram/tree/523bd94eb53e9621d4c8a917e0fc20a967c92ce7/experiments/seamless-handoff)

建议继续验证方案 A。原版渲染器在 12 区块视距下，区块缓冲按需分配后，`LevelRenderer.setLevel` 从 511–683 ms 降到 8–18 ms。部分场景的最长帧达到 100 ms 目标。Iris 仍有 550–992 ms 的最长帧，大船下降时替身与真实船体也有可见差异。建议暂缓将原型用于正式版本。方案 C 可以去掉加载文字，停帧仍会保留。 [Issue #314](https://github.com/jxt159753/BlockSpaceProgram/issues/314)

## 原型

- 已协商实验载荷的一对客户端和服务端在 `flight_handoff` 前传送目标位姿、速度、角速度、轨道时钟和区域视图。旧连接继续用 #179。
- 透明接收界面保留鼠标捕获和原版 30 秒退出。达到 5 秒时才显示角落提示。星球、太阳和星空沿用轨道天空渲染。
- 替身用 `PartMeshRenderer.renderHull` 和 `AssemblyViewport.renderPart` 绘制。它用源船的光照和最后一次的 `FLIGHT_EFFECTS`。Sable 子层级可用后，替身用 150 ms 贴合实际位姿。摄像机沿用 #179 的参考系换算。
- 喷流沿用 `EnginePlumeRenderer`。原型接续喷流动画的相位和已播放的飞行循环音，并保留按天体保存的区块颜色叠加。下降的新叠加块各自淡入 0.5 秒。
- 原版渲染只在区块首次上传时申请 GPU 缓冲。交接时把旧缓冲的 GPU 释放分摊到后续帧。操作只涉及实验构建的客户端渲染。
- 新增 `HandoffSablePose` 读取 Sable 的插值位姿。实验加载后只有检测到 Sable、找到源船并收到匹配载荷时才进入替身流程。

构建开关为 `-PseamlessHandoff`。实验随 `*-seamless-handoff.jar` 打包，并与普通构建共用主模组 ID。

## 环境与复测

本体基线为 `ddc3fa1`。Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6、Java 21.0.11。客户端使用 Windows 11、GeForce RTX 5070 Laptop GPU 和 960×540 窗口。12 区块用原版渲染器。32 区块的光影组合为 Sodium 0.8.13、Iris 1.8.14-beta.1 和 Complementary Reimagined r5.5.1。

小船由指令舱、储箱和成品发动机组成，共 3 个节点。大船有 63 个节点和 8,188 个船体方块，包含成品发动机、整流罩和普通船体。测试指令把载人飞船放到交接高度附近，再由游戏正常触发交接。

1. 执行 `./gradlew -PseamlessHandoff build`。Windows 用 `.\gradlew.bat`。普通 `build` 可生成用于兼容复测的本体 JAR。
2. 准备实验运行目录。专用服和客户端用相同的 `-PhandoffRun=trial` 和 `-PhandoffMode=live`。通过 `-PhandoffFixture` 启用测试指令。分别运行 `runSeamlessHandoffServer` 和 `runSeamlessHandoffClient`。服务端和客户端的运行目录为 `runs/seamlessHandoff/trial/server` 与 `runs/seamlessHandoff/trial/client`。专用服测试前在双方的运行目录放入 Sable 2.0.6。客户端可用 `-PhandoffJoin=127.0.0.1:25565` 直接连接。
3. 单人测试只启动实验客户端，在新存档中开启指令。基线把服务端和客户端的 `handoffMode` 都切到 `baseline`。使用单独的 `handoffRun` 保存日志和世界。
4. 用 `/handoff314 small` 或 `/handoff314 large` 上船。依次执行 `/handoff314 ascent`、`/handoff314 moon`、`/handoff314 ascent`、`/handoff314 earth` 和 `/handoff314 powered`。每次等目标维度画面和船体都出来后再执行下一条命令。母星上升用第一人称。母星点火入轨和两次下降用船外视角。
5. 用 `-PhandoffHoldMillis=32000` 延后替身交回真实船体，验证鼠标在接收界面打开时还能转动。记录角落提示出现的时间和接收界面退出时间。测试完关闭该属性。
6. 从客户端和服务端的 `logs/latest.log` 取 `handoff314` 行。普通传送用 `/execute in minecraft:the_nether run tp @s 0 110 0`。兼容复测的一端用普通 JAR。无 Sable 复测用实验 JAR 启动专用服。

## 分段记录

客户端各事件以收到 `flight_handoff` 为 0 ms。名称以 `_ms` 结尾的是函数耗时。首帧分为 `world_frame` 和 `uncovered_frame`，旧停帧遮罩存在时两者会分开。最长帧取载荷前 2 秒到接收界面退出后 2 秒。录像经固定 60 fps 采样，重复帧计数会包含录制采样。服务器总耗时对上升从 `OrbitalRegion.enter` 开始，下降从 `SableShipFlight.transfer` 开始，结束于 `transfer` 返回。乘员列按迁移顺序记录各次 `changeDimension`。区段在世界高度之外时，原版可以直接标记就绪，`section_compiled` 仍以检测到已编译区段为准。 [逐场景时间](evidence/timings.csv)

`tick_ms` 记录成功交接所在的完整服务端刻。给测试服 JVM 添加 `-Dbsp.handoff.audit=true` 后，日志还会记录新船与目标位姿、线速度和角速度的差值，以及推进剂、分级和乘员的比对结果。

| 专用服测试 | 船 | 最长帧范围 | 客户端重建渲染层 |
| --- | --- | --- | --- |
| 原版 12，基线 | 小 | 566–807 ms | 511–663 ms |
| 原版 12，基线 | 大 | 745–837 ms | 631–683 ms |
| 原版 12，原型 | 小 | 53–234 ms | 8–18 ms |
| 原版 12，原型 | 大 | 29–106 ms | 8–13 ms |
| 单人原版 12，基线 | 小／大 | 593–886 ms | 564–747 ms |
| 单人原版 12，原型 | 小／大 | 50–186 ms | 7–21 ms |
| 光影 32，基线 | 小 | 520–824 ms | 6–67 ms |
| 光影 32，基线 | 大 | 540–669 ms | 6–16 ms |
| 光影 32，原型 | 小 | 595–992 ms | 5–68 ms |
| 光影 32，原型 | 大 | 550–771 ms | 7–19 ms |

原版一次母星上升基线中，释放区块缓冲用了 234 ms，创建区段网格和缓冲用了 373 ms，`Services.create` 用了 0.60 ms。同一组的原型首个目标世界画面在 65 ms 出现，Sable 船体在 561 ms 定型。大型母星再入时，原型在约 20 ms 显示首帧，约 4.6 秒换回真实子层级。

Iris 1.8.14-beta.1 的 `MixinMinecraft_PipelineManagement.iris$resetPipeline` 在切换维度时调用 `PipelineManager.destroyPipeline` 和 `preparePipeline`。贴图修正后的五次光影复测中，销毁管线耗时 10–18 ms，准备管线耗时 397–586 ms。

表格列出完整场景组。另一次光影小船点火补录在交接前后窗口内录到 4.21 秒的最长帧，`setLevel` 用了 587 ms。该长帧的其余耗时尚未定位。

原始 60 fps 光影录像里，短时间内仍出现多帧画面几乎相同。表中取载荷前 0.2 秒到载荷后 2 秒，缩小世界画面后用相邻帧的平均像素差不大于 0.10 判定。录像为固定帧率，数据包含采样产生的重复帧。 [录像逐帧比较](evidence/frame-repeats.csv)

### 服务端超过 50 ms

大型飞船的 `restoreFromOrbit` 单次就超过 100 ms。12 区块专用服中，大船下降的基线和原型各有一次总耗时超过 3 秒。原型样本总耗时 4.34 秒，`restoreFromOrbit` 占 143 ms，`changeDimension` 占 2.27 ms，移除旧船占 0.63 ms。其余开销尚未定位。

Sable 2.0.6 的 `SubLevelContainer.allocateNewSubLevel` 创建 plot 后触发 `SubLevelPhysicsSystem.onSubLevelAdded`。观察者调用 `ServerSubLevel.buildMassTracker` 和 `PhysicsPipeline.add`。公开的 `SubLevelPhysicsSystem.setPaused(boolean)` 暂停整个维度的物理系统。检查的 `ServerSubLevel`、`RigidBodyHandle` 和 `PhysicsPipeline` 公开方法里，未找到让单个已建子层级保持停用并随时激活的入口。可以先在越阈前计算目标碰撞格和质量。拆分 plot 方块写入之前，要验证未完成的子层级如何参与物理、区块跟踪和清理。

## 画面和音频

- 星球方向和视半径按载荷内同一轨道时刻计算。使用旧视角的插值位置，并将相对船体的位置与方向转换到目标参考系。母星下降的一次小船样本方向差为 1.43°，视半径差为 0.38%。 [参考系测量](evidence/sky.csv)
- 位姿表的 `raw_error` 比较替身外推与首个可用的 Sable 位姿。`last_proxy_to_real` 是最后显示的替身和切换帧间的差，包含帧间真实运动。大船下降需要明显的位置修正。现有数据无法确认 0.05 格和 0.1° 目标。 [位姿记录](evidence/pose.csv)
- 上升后仍能看到母星的区块叠加。日志记录了下降时新叠加块开始淡入的时点。原版和光影均绘出了替身和轨道天空。HUD 在重新骑乘前会短暂少显示飞行数据。原版粒子随维度卸载而清空，替身绘制的是几何喷流。
- 在光影下的点火大船截图中，取两侧各自从 `(465, 197)` 开始的 10×10 像素船体区域。截图 Rec.709 亮度均值由 216.76 降至 179.50，差 17.2%。这是旧帧与首个替身帧的样本。切换到真实船体的亮度差和各喷口的长宽差尚未逐项量化。 [点火大船截图](evidence/iris32-large-powered-up.jpg)
- 波形以 48 kHz PCM 录制，按 5 ms 窗口对比交接前电平。32 区块光影基线在小船、大船分别录到 655 ms、695 ms 的近静音间隔。原型大船和补录的新小船均未检出近静音间隔。双声道录音左侧为基线，右侧为原型。 [录音测量](evidence/audio.csv) · [小船录音](evidence/iris32-small-engine.wav) · [大船录音](evidence/iris32-large-engine.wav)
- 贴图修正后的光影大船点火复测在替身帧记录到 `proxy_engine` 和 `proxy_rcs`。两者使用交接前的喷口状态。光影复测日志里未再出现升空时的旧贴图绑定错误。

## 接收界面和兼容性

- 32 秒延时测试中，鼠标保持捕获。测试向原版鼠标流程注入两次位移，首次位移在载荷后 3.393 秒进入摄像机。提示在 5.004 秒出现，原版接收界面在 30.045 秒退出。测试延后了替身交回真船的时点。玩家在目标区块尚未到达时的落体状态还需单独复测。 [角落提示](evidence/wait-corner.jpg)
- 仅装普通 JAR 的客户端连接实验专用服，使用 `FlightLoading` 完成母星入轨。无 Sable 的实验专用服启动成功。没有飞船交接载荷的下界传送仍走原版接收界面。
- `./gradlew build` 和 `./gradlew -PseamlessHandoff build` 均通过。JAR 检查确认普通构建里没有原型类和实验 Mixin 配置。

## 并排录像

各组左侧为 #179 基线，右侧为 #314 原型。截图取载荷前和首个目标世界渲染帧附近。两张实机截图的渲染时刻有差别，星球的同一轨道时刻数据见上表。

| 场景 | 小船 | 大船 |
| --- | --- | --- |
| 母星入轨，第一人称 | [录像](evidence/iris32-small-earth-up.mp4) · [截图](evidence/iris32-small-earth-up.jpg) | [录像](evidence/iris32-large-earth-up.mp4) · [截图](evidence/iris32-large-earth-up.jpg) |
| 母星入轨，船外点火 | [录像](evidence/iris32-small-powered-up.mp4) · [截图](evidence/iris32-small-powered-up.jpg) | [录像](evidence/iris32-large-powered-up.mp4) · [截图](evidence/iris32-large-powered-up.jpg) |
| 卫星下降 | [录像](evidence/iris32-small-moon-down.mp4) · [截图](evidence/iris32-small-moon-down.jpg) | [录像](evidence/iris32-large-moon-down.mp4) · [截图](evidence/iris32-large-moon-down.jpg) |
| 母星下降 | [录像](evidence/iris32-small-earth-down.mp4) · [截图](evidence/iris32-small-earth-down.jpg) | [录像](evidence/iris32-large-earth-down.mp4) · [截图](evidence/iris32-large-earth-down.jpg) |
