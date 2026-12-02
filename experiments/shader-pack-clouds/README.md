# 卫星光影云原型

这个实验比较两种 Iris 联动。方案 A 在光影仍使用原程序组时把 `cloudHeight` 提高到 100,000 m。方案 B 使用光影包为末地声明的程序组。两个方案按客户端同步的 `ship_flight` 参数识别无大气天体，并优先使用光影包对当前维度的精确映射。 [Issue #356](https://github.com/jxt159753/BlockSpaceProgram/issues/356)

## 构建和复测

```sh
./gradlew build
./gradlew -PshaderPackClouds=A build
./gradlew -PshaderPackClouds=B build
```

用 `./gradlew.bat` 在 Windows 上执行相同的命令。常规 JAR 提供现状对照。另两个 JAR 的文件名分别以 `-shader-pack-clouds-a.jar` 和 `-shader-pack-clouds-b.jar` 结尾。每次在客户端的 `mods/` 中放一种 JAR。

1. 启动种子为 `346169` 的 Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6 专用服。两端使用 Java 21。客户端加装 Sodium 0.8.13、Iris 1.8.14-beta.1、Distant Horizons 3.3.3。游戏视距 12 区块，DH 视距 256 区块，视角 70°。
2. 执行 `/gamerule doDaylightCycle false` 和 `/time set 6000`。固定 `x=19.5, z=3.5`。用测试探针分别把卫星和母星的客户端轨道时钟固定在 1,364.000 s 和 448.000 s。两处偏航分别为 −89.98327° 和 −89.99659°。相机 Y 坐标取 63 m 加海拔。先让近处区块和 DH 的 LOD 完成加载。
3. 依次加载默认设置的 Complementary Reimagined r5.5.1、r5.10 和 BSL v10.1.3。卫星在 0、300、1,000 和 1,475 m 各取俯仰 90°、0° 和 25°。
4. 用 Complementary r5.10 分别打开和关闭 `CLOUD_SHADOWS`，比较同一处近地地形。再在光影包副本的 `dimension.properties` 中把 `blockspaceprogram:moon` 明确映射到 `world1` 和 `world0`，用相同机位复测。

机位、种子和光照取自 #319。映射到 `world1` 的写法见整合包的 Iris 章节。 [#319 的固定机位](../distant-horizons/README.md#固定机位) · [整合包的卫星光影配置](https://github.com/jxt159753/BlockSpaceProgram-Modpack/blob/main/README.md#iris-光影)

## Iris 接入

- A 只包装 Iris 注册给光影包的 `cloudHeight` 取值函数。每帧读取客户端当前维度的天体参数。Iris 已加载光影包并且没有精确维度映射时才应用高度。
- B 在 Iris 检查光影包的精确映射之后、按维度类型的 `effects` 选择程序组时运行。无大气天体可以使用光影包为 `minecraft:the_end` 声明的程序组。
- 实验 JAR 只注册所选方案的客户端 mixin。两个方案都使用 Iris 1.8.14-beta.1 的内部入口。 [维度选择源码](https://github.com/IrisShaders/Iris/blob/12ea3bf16b39c0a70ec31dc9de1483c77bd3ccc3/common/src/main/java/net/irisshaders/iris/Iris.java#L595-L622) · [云高 uniform 源码](https://github.com/IrisShaders/Iris/blob/12ea3bf16b39c0a70ec31dc9de1483c77bd3ccc3/common/src/main/java/net/irisshaders/iris/uniforms/IrisExclusiveUniforms.java#L173-L189)

## 光影包源码核对

| 光影包 | 云高取值 | 云影 |
| --- | --- | --- |
| Complementary Reimagined r5.5.1 | `CLOUD_ALT1`，缺省为 192 | 云影取样同样用包内云层 |
| Complementary Reimagined r5.10 | `CLOUD_ALT1 + (cloudHeight − 192)` | 开启 `CLOUD_SHADOWS` 时，按云层高度沿光线偏移，仍在周期云纹理上取样 |
| BSL v10.1.3 | 读取 Iris 的 `cloudHeight` | 云影投影也读取云高，并向远处偏移取样位置 |

Complementary 的云绘制和云影使用不同的取样路径。A 把云层抬远后，云影路径仍可在云纹理上取到非零样本。 [r5.5.1 固定云高](https://github.com/ComplementaryDevelopment/ComplementaryReimagined/blob/4ce3fe197794402ae8d641da6f210a8289723092/shaders/lib/common.glsl#L735-L736) · [r5.10 云高](https://github.com/ComplementaryDevelopment/ComplementaryReimagined/blob/e10d27dec5acfb18509fdcc3cda704152dc2f7df/shaders/lib/common.glsl#L861-L868) · [r5.10 云影](https://github.com/ComplementaryDevelopment/ComplementaryReimagined/blob/e10d27dec5acfb18509fdcc3cda704152dc2f7df/shaders/lib/lighting/cloudShadows.glsl#L28-L69)

BSL 源码取自作者发布的 ZIP，SHA-1 为 `c2459c82c23dc7442eaf1976dade30c2c2f18a9f`。云和云影的入口分别在 `shaders/lib/atmospherics/clouds.glsl` 第 328 行和 `shaders/lib/lighting/shadows.glsl` 第 306–319 行。 [BSL v10.1.3](https://modrinth.com/shader/bsl-shaders/version/10.1.3)
