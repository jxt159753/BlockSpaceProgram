# 随船换维度复测

Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6、Java 21。RTX 5070 Laptop GPU 上以 960×540 录制。原版渲染用 12 区块视距，光影用 32 区块视距、Sodium 0.8.13、Iris 1.8.14-beta.1 和 Complementary Reimagined r5.5.1。

专用服与单人存档都跑过四个场景。沿用 #314 的两艘船，小船有 3 个节点，大船有 63 个节点和 8,188 个船体方块。停帧基线取自 #314 的光影专用服录屏。 [测试指令与局部环境](../../../experiments/seamless-handoff/README.md)

## 光影专用服

每段并排录像左侧为停帧基线，右侧为实时交接。八组并排录像取自 `750497f`。逐帧表记录船体坐标下的镜头偏移。修正量取开始匹配真实船体时的位姿差。验收窗口从源世界最后一帧到换回真实船体后 0.5 秒。

| 场景 | 小船 | 大船 |
| --- | --- | --- |
| 母星入轨，第一人称 | [录像](small-earth-up.mp4) · [逐帧](small-earth-up-frames.csv) | [录像](large-earth-up.mp4) · [逐帧](large-earth-up-frames.csv) |
| 母星入轨，船外点火 | [录像](small-powered-up.mp4) · [逐帧](small-powered-up-frames.csv) | [录像](large-powered-up.mp4) · [逐帧](large-powered-up-frames.csv) |
| 卫星下降 | [录像](small-moon-down.mp4) · [逐帧](small-moon-down-frames.csv) | [录像](large-moon-down.mp4) · [逐帧](large-moon-down-frames.csv) |
| 母星再入 | [录像](small-earth-down.mp4) · [逐帧](small-earth-down-frames.csv) | [录像](large-earth-down.mp4) · [逐帧](large-earth-down-frames.csv) |

- 相邻帧的相对位置变化最大约 0.0011 格，朝向变化最大约 0.151°。按同一轨道时刻计算，星球方向差小于 0.000003°，视半径差在采样精度内为零。开始匹配时，部分场景的预估位姿仍与真实位姿相差超过 1 格和 0.5°。小船点火入轨的一个样本相差 157.12 格和 21.46°。 [逐场景测量](measurements.csv)
- 大船点火的 10×10 船体区域在源船、替身和真实船体上的 Rec.709 平均亮度分别为 217.40、217.64 和 217.62。截屏中也可查看交接前后的飞行读数。 [光影截图](large-powered-up.jpg)
- 替身加入阴影绘制后，补录了点火大船的仰视画面。替身保留船底阴影，喷口的发光区域保持渐隐。同位置亮度分别为 179.73、177.54 和 183.96。 [船底截图](large-powered-underbelly.jpg)
- 专用服的大小船点火样本按 5 ms 统计，均未测出电平下降 20 dB 的间隔。大船录音左声道是停帧基线，右声道是实时交接。一次单人光影小船样本测得 835 ms 的低电平。 [大船录音](large-engine.wav) · [小船补录](small-engine.wav)

## 单人存档

- 原版渲染的相邻帧相对位姿变化最大约 0.00073 格和 0.151°。大船点火截图同位置的源船、替身和新船平均亮度为 101.87、98.87 和 128.01。 [原版截图](large-powered-up-vanilla.jpg)
- 光影的相邻帧相对位姿变化最大约 0.00033 格和 0.151°。一轮小船点火的首帧视半径测得 0.86% 差异。将源帧采样点移到换维度前后复测该用例，方向差小于 0.000003°，视半径差在采样精度内为零，同一次录音未测到 20 dB 的低电平区间。

## 暂停和兼容性

- 6 秒停包的大船再入用例中，外推时长停在 0.25 秒。等待中鼠标保持捕获并可转动。乘员本地坐标只在从世界坐标换成子层级坐标时改变，等待期间没有持续下落。 [录屏](stall-earth-down.mp4) · [逐帧](stall-earth-down-frames.csv)
- 人为延迟真实船体 32 秒时，5.0 秒样本已显示角落提示。30.5 秒样本仍处于接收界面，30.7 秒样本已退出。 [录屏](receiving-timeout.mp4) · [提示截图](receiving-hint.jpg) · [逐帧](receiving-timeout-frames.csv)
- 旧客户端连接新专用服后沿用停帧过渡。下界传送到达目标维度，未装 Sable 的专用服正常启动。两种 Gradle 构建通过。

## 待复测

正常负载下的初始位姿修正量和原版渲染换回真实船体时的亮度还有超标样本。小船循环音的重复性、RCS 喷流的全程形状和地表逐块淡入仍待核对。并排录像待维护者确认。
