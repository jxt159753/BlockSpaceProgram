# #366 Iris 球面色调复测

Minecraft 1.21.1、NeoForge 21.1.267、Java 21.0.13、Sable 2.0.6 专用服。客户端使用 Sodium 0.8.13、Iris 1.8.14-beta.1 和 Mesa 25.0.7 llvmpipe。使用 Complementary Reimagined r5.10 和 BSL v10.1.3 默认设置。代码基线为包含 #383 的 `021d63b`。

世界种子为 `346169`。固定 `X = 19.5`、`Z = 3.5`、游戏时间 6,000、视角 70°、原版视距 12 区块、原始画幅 1088×608。母星的轨道时钟固定为 448.000 s，卫星为 1,364.000 s。 [原型机位](../../../experiments/shader-pack-tint/evidence/cameras.csv)

DH 组的两端均使用 Distant Horizons 3.3.3，客户端远景视距为 256 区块。客户端读取专用服的预生成缓存副本，卫星缓存半径 104 区块，母星约 50 区块。

## 固定机位图集

每行从左到右为无光影、同帧 Iris 现状（强度 `0`）和本次实现（强度 `1`）。母星机位为海拔 300、1,000、2,000、3,000 和 3,975 m。卫星机位为海拔 300、1,000 和 1,475 m。

| 环境与光影包 | 卫星俯视 | 卫星 25° | 母星俯视 | 母星 25° |
| --- | --- | --- | --- | --- |
| 无 DH，Complementary | [图集](no-dh-comp-moon-90.webp) | [图集](no-dh-comp-moon-25.webp) | [图集](no-dh-comp-overworld-90.webp) | [图集](no-dh-comp-overworld-25.webp) |
| 无 DH，BSL | [图集](no-dh-bsl-moon-90.webp) | [图集](no-dh-bsl-moon-25.webp) | [图集](no-dh-bsl-overworld-90.webp) | [图集](no-dh-bsl-overworld-25.webp) |
| DH 256，Complementary | [图集](dh256-comp-moon-90.webp) | [图集](dh256-comp-moon-25.webp) | [图集](dh256-comp-overworld-90.webp) | [图集](dh256-comp-overworld-25.webp) |
| DH 256，BSL | [图集](dh256-bsl-moon-90.webp) | [图集](dh256-bsl-moon-25.webp) | [图集](dh256-bsl-overworld-90.webp) | [图集](dh256-bsl-overworld-25.webp) |

## 同帧色差与深度遮罩

用同一帧的光影输出和深度重放强度 `0` 与 `1`。在地平线以下、地形边界两侧各取 16 px，分别计算每侧的平均 RGB。每个机位取三通道绝对差的平均值，单位为 8 位颜色值。

| 环境与光影包 | 可测接缝 | 现状中位色差 | 色调中位色差 | 原版深度像素数 | DH 深度像素数 | 深度像素变化数 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 无 DH，Complementary | 4 | 108.45 | 89.17 | 144,020 | 0 | 0 |
| 无 DH，BSL | 4 | 80.70 | 53.08 | 222,142 | 0 | 0 |
| DH 256，Complementary | 6 | 102.38 | 2.67 | 0 | 1,901,684 | 0 |
| DH 256，BSL | 7 | 87.26 | 7.31 | 0 | 2,703,492 | 0 |

无 DH 的 8 个可测接缝均改善。DH 组两款光影包的中位色差均高于 2.5。高空无地形样本的 Iris 对照中，少量像素的 RGB 通道相差最多 2 级。 [无 DH 像素与色差](no-dh-pixels.csv) · [DH 像素与色差](dh256-pixels.csv)

关闭光影包后，用同一帧颜色与深度进行对照。DH 路径重放 `021d63b` 的合成片元着色器。无 DH 路径采用 `main` 在后合成阶段直接保留的场景颜色。两组各 16 个固定机位均逐像素一致。 [同帧重放](same-frame-main.csv)

在两个构建中独立启动并截图的无 DH 对照也一并保留，其中 16 个机位有 9 个逐像素一致。 [独立截图对照](no-dh-main-pixels.csv)

Iris 的第一人称手部使用单独的深度范围。测试中 22,908 个手部像素的窗口深度均在 0.5544 至 0.5573，曾被误计入地形。取样现在跳过手部范围，合成仍使用完整的场景深度。修正后，母星 1,000 m、俯仰 25° 的第一人称机位上，手部像素逐像素一致，拟合覆盖率为 0，开关色调的整帧输出一致。无 DH 图集的原始深度中没有此范围的像素。

## 数据包与卫星光影映射

在专用服的卫星数据包内依次设为 `1`、`0`、`0.5`、`1`，每次执行 `/reload`。在线客户端均收到了新值，强度为 `0` 时取样资源数降至 0。母星 3,000 m 俯视机位在同一帧重放三个强度，`0.5` 的输出与 `0`、`1` 输出的中值每个通道最多相差 0.5 个 8 位颜色等级。 [同步记录](tint-settings.csv)

在同一帧对照整合包的 `world1` 映射。Complementary 关闭 `BORDER_FOG`，BSL 设 `FOG_DENSITY_END=0.00`、`FAR_VANILLA_FOG=1`、`LIGHT_SHAFT_END_SMOKE=0.00`。 [Complementary 对照](dh256-ComplementaryReimagined_r5.10-world1.webp) · [BSL 对照](dh256-BSL_v10.1.3-world1.webp)

## 资源回收

在 DH 组的卫星机位用 OpenGL 对象标签跟踪色调资源。初始为三个 PBO、一个帧缓冲和一个渲染缓冲。重载光影包十次，将窗口缩到 960×540 再恢复 1088×608，每次都只保留当前的 5 个对象。进入轨道空间和退出客户端时均为 0，从轨道返回卫星后为 5。16 个检查点的 `glGetError` 均为 0。 [资源计数](tint-resources.csv)

## 帧时间

软件渲染环境下，Complementary 无 DH、母星 1,000 m、俯仰 25° 的首轮 480 帧采样在 90 秒内超时。60 FPS 档的中位数和 P95 待硬件 GPU 复测。

## 升空录像

使用 Complementary Reimagined r5.10 默认设置和 DH 256 区块。按 Wiki 搭建测试火箭，从发射台起飞，第一次越过对应天体的上升交接线时进入轨道空间。云端虚拟显示以 30 FPS 录屏，沿用图集的 70° 视角。 [火箭结构](../../../wiki/第一次入轨.md)

将录屏缩到 64×36 像素。按服务端遥测时间选取淡化区间，求相邻录屏帧的全幅平均绝对 RGB 差。两次实飞的最大差均高于 2.5/255。 [逐帧差值摘要](ascent-rgb.csv)

| 天体 | 淡化区间 | 帧对 | 最大值 | P95 | 记录 |
| --- | --- | ---: | ---: | ---: | --- |
| 卫星 | 660–1,200 m | 73 | 6.65/255 | 3.19/255 | [录像](moon-ascent.mp4) · [遥测](moon-ascent.csv) |
| 母星 | 1,980–3,600 m | 156 | 3.30/255 | 0.24/255 | [录像](overworld-ascent.mp4) · [遥测](overworld-ascent.csv) |
