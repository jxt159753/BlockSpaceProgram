# #366 Iris 球面色调复测

Minecraft 1.21.1、NeoForge 21.1.267、Java 21.0.13、Sable 2.0.6 专用服。客户端使用 Sodium 0.8.13、Iris 1.8.14-beta.1 和 Mesa 25.0.7 llvmpipe。使用 Complementary Reimagined r5.10 和 BSL v10.1.3 默认设置。代码基线为包含 #383 的 `021d63b`。

世界种子为 `346169`。固定 `X = 19.5`、`Z = 3.5`、游戏时间 6,000、视角 70°、原版视距 12 区块、原始画幅 1088×608。母星的轨道时钟固定为 448.000 s，卫星为 1,364.000 s。 [原型机位](../../../experiments/shader-pack-tint/evidence/cameras.csv)

## 固定机位图集

每行从左到右为无光影、同帧 Iris 现状（强度 `0`）和本次实现（强度 `1`）。母星机位为海拔 300、1,000、2,000、3,000 和 3,975 m。卫星机位为海拔 300、1,000 和 1,475 m。

| 环境与光影包 | 卫星俯视 | 卫星 25° | 母星俯视 | 母星 25° |
| --- | --- | --- | --- | --- |
| 无 DH，Complementary | [图集](no-dh-comp-moon-90.webp) | [图集](no-dh-comp-moon-25.webp) | [图集](no-dh-comp-overworld-90.webp) | [图集](no-dh-comp-overworld-25.webp) |
| 无 DH，BSL | [图集](no-dh-bsl-moon-90.webp) | [图集](no-dh-bsl-moon-25.webp) | [图集](no-dh-bsl-overworld-90.webp) | [图集](no-dh-bsl-overworld-25.webp) |

## 同帧色差与深度遮罩

用同一帧的光影输出和深度重放强度 `0` 与 `1`。在地平线以下、原版地形边界两侧各取 16 px，分别计算每侧的平均 RGB。每个机位取三通道绝对差的平均值，单位为 8 位颜色值。

| 环境与光影包 | 可测接缝 | 现状中位色差 | 色调中位色差 | 原版深度像素数 | 变化像素数 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 无 DH，Complementary | 4 | 108.45 | 89.17 | 144,020 | 0 |
| 无 DH，BSL | 4 | 80.70 | 53.08 | 222,142 | 0 |

无 DH 的 8 个可测接缝均改善，32 个机位的原版深度像素逐像素一致。高空无地形样本的 Iris 对照中，少量像素的 RGB 通道相差最多 2 级。 [逐机位像素与色差](no-dh-pixels.csv)

关闭光影包后，在两个构建中分别截图，16 个无 DH 机位中有 9 个逐像素一致。这组独立截图仅记录固定机位对照，同帧重放仍待验证。 [与 main 的截图对照](no-dh-main-pixels.csv)
