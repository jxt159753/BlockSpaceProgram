# Iris 地形与球面色调衔接原型

原型在 #319 的 `AFTER_LEVEL` 后合成阶段运行。保持光影包输出的地形颜色，在地平线以下把球面颜色向光影包的地形色调靠拢。正式实现随 #366 进入常规构建。这里保留原型的实测记录。 [Issue #341](https://github.com/jxt159753/BlockSpaceProgram/issues/341) · [正式实现](../../docs/sky.md#iris-光影)

## 运行

1. 检出原型 PR #352 的合并提交 `bedcd1f893324276b5d5a7b8a3410e897522ed21`。运行 `./gradlew build -PshaderPackTint`。Windows 用 `.\gradlew.bat build -PshaderPackTint`。 [PR #352](https://github.com/jxt159753/BlockSpaceProgram/pull/352)
2. 客户端装生成的 `*-shader-pack-tint.jar`、Sodium 0.8.13 和 Iris 1.8.14-beta.1。DH 组另装 DH 3.3.3，将远景设为 256 区块。原版视距设为 12 区块。
3. 使用 Minecraft 1.21.1、NeoForge 21.1.267、Java 21 和 Sable 2.0.6 专用服。固定 `x=19.5, z=3.5`、原版时间 6,000、视角 70°。母星和卫星的客户端轨道时钟分别固定为 448.000 s 和 1,364.000 s。
4. 用 `-Dbsp.shaderPackTint=false` 取得同一构建的 Iris 基线。启用原型时可用 `-Dbsp.shaderPackTint.smoothingSeconds=0.35` 指定平滑时间常数，单位为秒。

## 取样与合成

- 在球面离屏层绘制后取样。用原版深度识别原版地形，用 #319 当帧的 DH 深度和逆投影识别 DH 远景。只纳入与球面相交的视线。
- 在 GPU 上取 64×36 个像素。每个 4×4 小块累加 RGB 拟合所需的统计量。每帧最多将 11,520 字节写进三槽像素缓冲区，CPU 只读已完成的槽。读回延迟包括等待后续帧轮询的时间。
- RGB 按帧缓冲颜色分别拟合。增益限制在 0–4。球面颜色接近常量时，增益设为 1 并用均值差作偏移。残差是应用合成裁切前的均方根误差，各通道范围为 0–1。
- 有 DH 的帧用 `1 − O`，其中 `O` 取 #319 的球面不透明度。无 DH 的帧按原版地形占整幅画面的比例取权重，由 0% 到 15% 做平滑过渡。拟合系数与无 DH 的覆盖率按实际经过的时间做指数平滑，覆盖率归零时权重归零。

## 光影包源码核对

| 光影包 | 边界雾 | DH 地形的雾 | DH 近端裁切 |
| --- | --- | --- | --- |
| Complementary Reimagined r5.5.1 | 无 DH 时 `renderDistance = far`。有 DH 时取 `dhRenderDistance`，`DoBorderFog` 用这个距离归一化。 | `deferred1` 用 DH 深度重建远景位置并调用 `DoFog`。默认开启的 `ATMOSPHERIC_FOG` 和 `BORDER_FOG` 都参与计算。 | `dh_terrain` 用圆柱距离在 `0.5 × far` 到 `0.7 × far` 间过渡，再按抖动值丢弃片元。 |
| BSL v10.1.3 | 主世界的远距离雾以 `far` 起算。有 DH 时用 `max(far, dhRenderDistance)`。 | `deferred1` 对 DH 像素调用 `Fog`。主世界的密度项在 DH 路径乘 `FOG_DENSITY_LOD`，默认值为 1.00。 | `dh_terrain` 的裁切阈值为 `far + (dither − DH_OVERDRAW − 0.75) × 16`。 |

调大 `far` 会把两款光影包的 DH 近端裁切推远。装 DH 时，边界雾还受 DH 视距影响。 [Complementary 距离定义](https://github.com/ComplementaryDevelopment/ComplementaryReimagined/blob/4ce3fe197794402ae8d641da6f210a8289723092/shaders/lib/common.glsl#L645-L648) · [边界雾与大气雾](https://github.com/ComplementaryDevelopment/ComplementaryReimagined/blob/4ce3fe197794402ae8d641da6f210a8289723092/shaders/lib/atmospherics/fog/mainFog.glsl) · [DH 远景延迟合成](https://github.com/ComplementaryDevelopment/ComplementaryReimagined/blob/4ce3fe197794402ae8d641da6f210a8289723092/shaders/program/deferred1.glsl#L402-L420) · [DH 近端裁切](https://github.com/ComplementaryDevelopment/ComplementaryReimagined/blob/4ce3fe197794402ae8d641da6f210a8289723092/shaders/program/dh_terrain.glsl#L122-L126)

BSL 核对使用作者发布的 ZIP，SHA-1 为 `c2459c82c23dc7442eaf1976dade30c2c2f18a9f`。对应文件为 `shaders/lib/atmospherics/fog.glsl` 第 78–155 行、`shaders/program/deferred1.glsl` 第 456–470 行和 `shaders/program/dh_terrain.glsl` 第 144–158 行。 [BSL v10.1.3](https://modrinth.com/shader/bsl-shaders/version/10.1.3)

## 实测

后合成基线来自 #319 第二轮本地提交 `17e8773`。客户端使用 NVIDIA GeForce RTX 5070 Laptop GPU，OpenGL 4.6，画幅 1088×608。默认光影包和整合包推荐的卫星配置均用同一世界和同一组机位。 [PR #335](https://github.com/jxt159753/BlockSpaceProgram/pull/335) · [卫星配置](https://github.com/jxt159753/BlockSpaceProgram-Modpack/blob/main/README.md#iris-光影) · [机位记录](evidence/cameras.csv)

### 帧时间

Complementary 母星 1,000 m、俯仰 25°。60 FPS 档按「关、开、开、关」采样，每个状态共 480 帧。帧时间为相邻帧之间的实际间隔。

| 环境 | 关闭中位数 | 开启中位数 | 中位数变化 | P95 变化 | CPU 读回中位数 |
| --- | ---: | ---: | ---: | ---: | ---: |
| DH 256 区块 | 16.87 ms | 17.07 ms | +0.19 ms | +0.53 ms | 0.029 ms |
| 无 DH | 16.91 ms | 16.83 ms | −0.09 ms | +0.25 ms | 0.032 ms |

两组的中位帧时间变化都在 0.5 ms 内。DH 256 区块组的 P95 增加了 0.53 ms。中位异步读回延迟分别为 17.23 ms 和 16.92 ms，约为一帧。 [明细与高帧率复测](evidence/perf-summary.csv)

### 色差与拟合

以原版深度和 #319 的 DH 外缘划定地形与球面。两侧各取 16 px 的带，分别计算平均 RGB。用同一帧的光影输出分别生成现状和原型图，避免自动曝光随时间变化影响测量。下表先求三个通道绝对差的平均值，再取各可测机位的中位数，单位为 8 位颜色值。没有相邻两带的机位在 CSV 中记为无交界。

| 环境 | 光影包 | 有交界的机位 | Iris 现状 | 方案 A |
| --- | --- | ---: | ---: | ---: |
| DH 256 区块 | Complementary | 4 | 6.93 | 1.81 |
| DH 256 区块 | BSL | 4 | 6.29 | 2.20 |
| 无 DH | Complementary | 4 | 110.95 | 93.62 |
| 无 DH | BSL | 4 | 68.10 | 44.35 |

16 个可测机位的色差均下降。无 DH 时仍可看到接缝，例如母星 300 m、俯仰 25° 的 Complementary 色差由 138.20 降到 126.17。两款光影包在同帧对照中的原版深度像素均逐像素一致。 [近处地形像素对照](evidence/iris-terrain-same-frame.csv)

卫星 1,000 m、母星 3,000 m 的 DH 色调强度实测为 0.310。在卫星 1,475 m 和母星 3,975 m 的机位为 0。无 DH 时，卫星 300 m 俯视的覆盖率约为 41%，权重为 1。该高度俯仰 25° 时，约 1.43% 的覆盖率对应 0.026 的色调强度。卫星 2,000 m 的两组测试均无拟合样本。 [增益、偏移与残差](evidence/fits.csv) · [卫星 2,000 m](evidence/moon-2000.csv) · [接缝两侧 RGB](evidence/seams.csv)

### 无光影

每个固定机位用同一帧的颜色和深度输入，分别重放开启、关闭原型的后合成。DH 256 和无 DH 各 16 个机位均逐像素一致。分帧截图另存差异统计，包含区块载入和光照等原画面变化。 [同帧像素对照](evidence/no-shader-same-frame.csv) · [分帧截图差异](evidence/no-shader-pixels.csv)

### 图集

每行从左到右为无光影、Iris 现状、方案 A。母星图集覆盖 300、1,000、2,000、3,000 和 3,975 m。卫星图集覆盖 300、1,000 和 1,475 m。

| 环境与光影包 | 卫星俯视 | 卫星 25° | 母星俯视 | 母星 25° |
| --- | --- | --- | --- | --- |
| DH 256，Complementary | [图集](evidence/dh256-comp-moon-90.webp) | [图集](evidence/dh256-comp-moon-25.webp) | [图集](evidence/dh256-comp-overworld-90.webp) | [图集](evidence/dh256-comp-overworld-25.webp) |
| DH 256，BSL | [图集](evidence/dh256-bsl-moon-90.webp) | [图集](evidence/dh256-bsl-moon-25.webp) | [图集](evidence/dh256-bsl-overworld-90.webp) | [图集](evidence/dh256-bsl-overworld-25.webp) |
| 无 DH，Complementary | [图集](evidence/no-dh-comp-moon-90.webp) | [图集](evidence/no-dh-comp-moon-25.webp) | [图集](evidence/no-dh-comp-overworld-90.webp) | [图集](evidence/no-dh-comp-overworld-25.webp) |
| 无 DH，BSL | [图集](evidence/no-dh-bsl-moon-90.webp) | [图集](evidence/no-dh-bsl-moon-25.webp) | [图集](evidence/no-dh-bsl-overworld-90.webp) | [图集](evidence/no-dh-bsl-overworld-25.webp) |
| DH 256，Complementary 卫星配置 | [图集](evidence/dh256-comp-moon-moon-90.webp) | [图集](evidence/dh256-comp-moon-moon-25.webp) |  |  |
| DH 256，BSL 卫星配置 | [图集](evidence/dh256-bsl-moon-moon-90.webp) | [图集](evidence/dh256-bsl-moon-moon-25.webp) |  |  |

### 升空录像

Complementary 默认设置，DH 256 区块。沿用 #319 的两级测试飞船和第一人称机位，俯仰 25°，视角 67°。卫星从地面升到 1,500 m，母星升到轨道空间交接。把录像缩到 64×36，取淡化区间内相邻两帧的全幅平均绝对 RGB 差。

| 天体 | 0.12 s 最大值 | 0.35 s 最大值 | 0.35 s 的录像 |
| --- | ---: | ---: | --- |
| 卫星，660–1,200 m | 8.71/255 | 1.97/255 | [录像](evidence/moon-ascent.mp4) |
| 母星，1,980–3,600 m | 20.75/255 | 2.04/255 | [录像](evidence/overworld-ascent.mp4) |

0.35 s 两段录像差值最大的相邻帧未见整幅闪烁。0.12 s 两次飞行在淡化期间的最大差值更高。 [采样帧数和 P95](evidence/ascent-summary.csv)
