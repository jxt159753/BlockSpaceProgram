# Iris 地形与球面色调衔接原型

原型在 #319 的 `AFTER_LEVEL` 后合成阶段运行。保持光影包输出的地形颜色，在地平线以下把球面颜色向光影包的地形色调靠拢。常规构建不包含该原型。 [Issue #341](https://github.com/jxt159753/BlockSpaceProgram/issues/341)

## 运行

1. 在包含 #319 第二轮后合成的版本运行 `./gradlew build -PshaderPackTint`。Windows 用 `.\gradlew.bat build -PshaderPackTint`。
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
