# Issue #319 第二轮实测

测试使用 Minecraft 1.21.1、NeoForge 21.1.267、Java 21、Sable 2.0.6 专用服和 DH 3.3.3（API 7.2.0）。光影组使用 Sodium 0.8.13、Iris 1.8.14-beta.1 和默认设置的 Complementary Reimagined r5.5.1。第二轮代码在 `ef6c26b` 构建，第一轮对照来自 `fcd046e`。

固定机位为 `x=19.5, z=3.5`，视角 70°，原版视距 12 区块，原图 1088×608。游戏时间固定为 6,000，母星与卫星的轨道时钟分别固定在 448 s 和 1,364 s。 [机位与渲染配置](cameras.csv)

| 场景 | 对照与测量 |
| --- | --- |
| 母星 25° 俯视，DH 128 和 256 区块 | [无光影](overworld-vanilla-edge.webp) · [Iris](overworld-shader-edge.webp) |
| 卫星水平视角，Iris，DH 128 和 256 区块 | [地平线对照](moon-shader-horizon.webp) · [逐列亮度](moon-horizon.csv) |
| 卫星 1,000 m，无光影，DH 128 区块 | [暗带对照](moon-vanilla-no-depth.webp) · [无深度区域平均灰度](moon-vanilla-no-depth.csv) |
| 天空与无 DH 对照 | [逐像素比较](sky-pixels.csv) |
| Iris 重建矩阵与实际上传矩阵 | [四个机位的逐纹素最大位置差](iris-matrix.csv) |

地平线按半径 12,000 m 的球体与相机视线相切的位置计算。地平线表用原始帧的 8 位灰度取第一段连续三行大于 40 的位置，超出画幅的列留空。球面以上的逐像素对照从理论边缘上方 2 px 起取样。暗带取球面边缘内侧 3 px 到最近一行 DH 深度之间、两种深度均未写入的像素。

母星 Iris 在 DH 256 区块下复测了高空预热后的实际覆盖。画面中线的首个 DH 深度位于水平距离 2,981–3,050 m，全淡出距离为 3,891.2 m。三张俯视图仍可见局部硬边。 [覆盖距离](overworld-iris-depth-edge.csv)

## 升空

沿用 `fcd046e` 的 25 格火箭、DH 256 区块和座舱视角。俯角约 25°，视角 67°。母星录到入轨交接之后，卫星录到海拔至少 1,500 m。 [相机与航迹](ascent-cameras.csv)

| 场景 | 录像与帧差 |
| --- | --- |
| 母星，无光影 | [录像](overworld-vanilla-ascent.mp4) · [淡化区间逐帧 RGB 差](overworld-vanilla-ascent.csv) |
| 母星，Iris | [录像](overworld-shader-ascent.mp4) · [淡化区间逐帧 RGB 差](overworld-shader-ascent.csv) |
| 卫星，无光影 | [录像](moon-vanilla-ascent.mp4) · [淡化区间逐帧 RGB 差](moon-vanilla-ascent.csv) |
| 卫星，Iris | [录像](moon-shader-ascent.mp4) · [淡化区间逐帧 RGB 差](moon-shader-ascent.csv) · [10.5、11.5 和 12.5 s 对照](moon-shader-ascent-10-5-to-12-5.webp) |

逐帧记录相机海拔，取跨入、经过、跨出淡化区间的相邻帧。母星区间为 1,980–3,600 m，卫星为 660–1,200 m。对发布录像缩至 64×36 后，取相邻帧每像素每通道的绝对差均值，表中以 0–255 表示。复录时用 ZGC 和 30 帧上限降低采集停顿，录像的时间基为 60 帧/秒。
