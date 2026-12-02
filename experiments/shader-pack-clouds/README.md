# 卫星光影云原型

方案 A2 已在 #383 移入正式版。复测下文的原型构建前，请检出 PR #379 的合并提交 `2dac8cbc2f5e7a069d2f1b37b344dac21f13c11e`。 [正式版规则](../../docs/sky.md#iris-光影) · [原型合并提交](https://github.com/jxt159753/BlockSpaceProgram/commit/2dac8cbc2f5e7a069d2f1b37b344dac21f13c11e)

这个实验比较卫星上的光影云处理。A 和 A2 保留光影包的程序组，分别把 Iris 的 `cloudHeight` 设为 100,000 m 和 −100,000 m。第一轮的 B 使用光影包为末地声明的程序组。三个构建都按客户端同步的 `ship_flight` 参数识别无大气天体，并优先使用光影包对当前维度的精确映射。 [Issue #356](https://github.com/jxt159753/BlockSpaceProgram/issues/356)

## 构建和复测

```sh
./gradlew build
./gradlew -PshaderPackClouds=A build
./gradlew -PshaderPackClouds=A2 build
```

用 `.\gradlew.bat` 在 Windows 上执行相同的命令。常规 JAR 提供现状对照。A 和 A2 的 JAR 文件名分别以 `-shader-pack-clouds-a.jar` 和 `-shader-pack-clouds-a2.jar` 结尾。每次在客户端的 `mods/` 中放一种 JAR。可用 `-PshaderPackClouds=B` 重建第一轮的 B。

1. 启动种子为 `346169` 的 Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6 专用服。两端使用 Java 21 和 Distant Horizons 3.3.3。客户端加装 Sodium 0.8.13 和 Iris 1.8.14-beta.1。游戏视距 12 区块，DH 视距 256 区块，视角 70°。
2. 执行 `/gamerule doDaylightCycle false` 和 `/time set 6000`。固定 `x=19.5, z=3.5`。用测试探针固定 `ClientOrbitalState.orbitSeconds(float)`，卫星为 1,364.000 s，母星为 448.000 s。两处偏航分别为 −89.98327° 和 −89.99659°。卫星的相机 Y 坐标依次是 71、363、1,063 和 1,538 m。在旁观模式用传送命令时，玩家 Y 比相机低 1.62 m。
3. 用 `/dh pregen start blockspaceprogram:moon 19 3 50` 预生成卫星的 LOD。完成后用 `/dh pregen start minecraft:overworld 19 3 50` 预生成母星的 LOD。卫星 300 m 的水平、25° 和 1,000 m 的地形机位用 104 区块的卫星预生成半径。三个构建在同一机位使用相同的预生成缓存，等近处区块和 DH 网格稳定后截图。
4. 分别加载默认设置的 Complementary Reimagined r5.10 和 BSL v10.1.3。卫星海拔 0、300、1,000 和 1,475 m 各取俯仰 90°、0°、25° 和 −90°。0 m 机位的地表顶面在 Y=69，相机距地表 2 m。
5. r5.10 用 `CLOUD_SHADOWS`，BSL 用 `SHADOW_CLOUD`，比较云影开启和关闭的画面。拍卫星 28 m 的 Y=91、俯仰 32°，以及 300 m 的 Y=363、俯仰 90°。母星对照取 Y=363、俯仰 25°。在 r5.10 的 `dimension.properties` 中另把 `blockspaceprogram:moon` 加到 `dimension.world1`，取卫星 300 m 俯视。母星、`world1` 和无光影对照每个构建各取连续两帧。

种子、光照和 300 m 及以上的机位取自 #319。A 和 A2 需要 Complementary r5.6 或更高版本。旧版沿用整合包的 `world1` 映射。 [#319 的固定机位](../distant-horizons/README.md#固定机位) · [整合包的卫星光影配置](https://github.com/jxt159753/BlockSpaceProgram-Modpack/blob/main/README.md#iris-光影)

## Iris 接入

- A 和 A2 共用包装 `cloudHeight` 取值函数的 mixin。构建时写入两者各自的高度。每帧读取客户端当前维度的天体参数。Iris 已加载光影包并且没有精确维度映射时才应用高度。
- B 在 Iris 检查光影包的精确映射之后、按维度类型的 `effects` 选择程序组时运行。无大气天体可以使用光影包为 `minecraft:the_end` 声明的程序组。
- 实验 JAR 只注册所选方案的客户端 mixin。三个构建都使用 Iris 1.8.14-beta.1 的内部入口。 [维度选择源码](https://github.com/IrisShaders/Iris/blob/12ea3bf16b39c0a70ec31dc9de1483c77bd3ccc3/common/src/main/java/net/irisshaders/iris/Iris.java#L595-L622) · [云高 uniform 源码](https://github.com/IrisShaders/Iris/blob/12ea3bf16b39c0a70ec31dc9de1483c77bd3ccc3/common/src/main/java/net/irisshaders/iris/uniforms/IrisExclusiveUniforms.java#L173-L189)

## 光影包源码核对

| 光影包 | 云高取值 | 云影 |
| --- | --- | --- |
| Complementary Reimagined r5.5.1 | `CLOUD_ALT1`，缺省为 192 | 云影取样同样用包内云层 |
| Complementary Reimagined r5.10 | `CLOUD_ALT1 + (cloudHeight − 192)` | 开启 `CLOUD_SHADOWS` 时，按云层高度沿光线偏移，仍在周期云纹理上取样 |
| BSL v10.1.3 | 读取 Iris 的 `cloudHeight` | `SHADOW_CLOUD` 默认关闭。开启后按云层高度偏移取样位置 |

Complementary 的云绘制和云影使用不同的取样路径。A 把云层抬远后，云影路径仍可在云纹理上取到非零样本。 [r5.5.1 固定云高](https://github.com/ComplementaryDevelopment/ComplementaryReimagined/blob/4ce3fe197794402ae8d641da6f210a8289723092/shaders/lib/common.glsl#L735-L736) · [r5.10 云高](https://github.com/ComplementaryDevelopment/ComplementaryReimagined/blob/e10d27dec5acfb18509fdcc3cda704152dc2f7df/shaders/lib/common.glsl#L861-L868) · [r5.10 云影](https://github.com/ComplementaryDevelopment/ComplementaryReimagined/blob/e10d27dec5acfb18509fdcc3cda704152dc2f7df/shaders/lib/lighting/cloudShadows.glsl#L28-L69)

BSL 源码取自作者发布的 ZIP，SHA-1 为 `c2459c82c23dc7442eaf1976dade30c2c2f18a9f`。`SHADOW_CLOUD` 在 `shaders/lib/settings.glsl` 第 41 行默认注释，在 `shaders/lib/lighting/forwardLighting.glsl` 第 34 行控制云影调用。云和云影的入口分别在 `shaders/lib/atmospherics/clouds.glsl` 第 328 行和 `shaders/lib/lighting/shadows.glsl` 第 306–319 行。 [BSL v10.1.3](https://modrinth.com/shader/bsl-shaders/version/10.1.3)

## 第二轮实测

沿用第一轮的代码基线 `6fd474d`。专用服和客户端都装 DH 3.3.3，用服务端预生成的 LOD 数据建立客户端缓存。每个构建启动前还原缓存副本。客户端用 Linux llvmpipe，画幅为 1088×608。卫星和母星机位分别向光影包传入游戏时间 9,779 和 9,738。

### 地形就绪与光影覆盖

第一轮专用服缺少 DH。客户端日志有 `Payload distant_horizons:msg may not be sent to the server`，说明客户端无法向服务端同步 DH 数据。可疑的两组画面在 Y=363，月面的高差已超过 12 区块视距，母星机位也依赖 DH 才能显示远处的地形。在这个基线上，本模组会对缺少区块和 LOD 深度的区域绘制自己的天空和球面。第一轮没有记录截图当帧的深度，无法回溯每张图的覆盖率。

第二轮用同一卫星 300 m 俯视机位复现了这一过程。同步期间，r5.10 管线运行，`cloudHeight` 为 192，10,336 个深度采样点中有 2,152 个命中 LOD。预生成缓存加载后，同一机位的采样点全部命中 LOD。灰色球面区域随地形补齐而消失。探针在本模组覆绘天空前测近处深度，每隔 8 像素采样一次，并在截图时记录 DH 深度、Iris 管线和云高。近地机位另等区块编译完成。早期拍摄的远景只保留 LOD 深度计数，近处深度列留空。 [同步中和加载后](evidence/round-2/r510-lod-loading.webp) · [逐帧机位与深度](evidence/round-2/cameras.csv)

现状构建重拍后，母星 r5.10 的 10,336 个采样点有 5,696 个命中 LOD。与无光影画面相比，全幅 RGB 平均绝对差为 59.999。卫星 300 m 开启 r5.10 云影的画面全部采样点都命中 LOD，与无光影画面的平均绝对差为 53.016。图集三列均按相同机位保留了有光影和无光影的对照。 [光影覆盖图集](evidence/round-2/r510-shader-coverage.webp) · [覆盖对照像素统计](evidence/round-2/shader-coverage.csv) · [重算的 300 m 云影统计](evidence/pixels.csv)

两款包的 0 m 俯视图在三个构建中都达到 100% 的近处深度采样覆盖。扩大卫星缓存后，1,000 m 俯视图的 LOD 采样覆盖率由约 56.5% 升到 100%。 [逐帧机位与深度](evidence/round-2/cameras.csv)

### 默认光影包

图集中从左到右为现状、A 和 A2，从上到下为 0、300、1,000 和 1,475 m。1,475 m 是卫星的 DH 淡出终点，由本模组绘制球面。

| 光影包 | 俯视 90° | 水平 0° | 俯仰 25° | 天顶 −90° |
| --- | --- | --- | --- | --- |
| Complementary Reimagined r5.10 | [俯视](evidence/round-2/r510-moon-down.webp) | [水平](evidence/round-2/r510-moon-level.webp) | [25°](evidence/round-2/r510-moon-slant.webp) | [天顶](evidence/round-2/r510-moon-up.webp) |
| BSL v10.1.3 | [俯视](evidence/round-2/bsl-moon-down.webp) | [水平](evidence/round-2/bsl-moon-level.webp) | [25°](evidence/round-2/bsl-moon-slant.webp) | [天顶](evidence/round-2/bsl-moon-up.webp) |

96 张默认设置截图覆盖两个包、三个构建、四种高度和四个俯仰角。现状的 r5.10 在卫星 300 m 俯视可见块状云，BSL 可见体积云。A 和 A2 的图集中未见这两类云。两款包的四个天顶机位在三个构建间均逐像素相同。

### 云影

两款包的云影均默认关闭。每个构建在 28 m 和 300 m 各拍开启与关闭两组对照。统计用 1088×608 的原始帧计算。暗部像素数指开启云影后，RGB 三通道的平均值下降超过 20 的像素数。每种设置也取连续两帧，供比较开关的差值和分帧波动。 [r5.10 云影图集](evidence/round-2/r510-cloud-shadows.webp) · [BSL 云影图集](evidence/round-2/bsl-cloud-shadows.webp) · [像素统计](evidence/round-2/cloud-shadows.csv)

| 光影包和机位 | 现状暗部像素 | A 暗部像素 | A2 暗部像素 |
| --- | ---: | ---: | ---: |
| r5.10 28 m | 54,433 | 81,266 | 4,099 |
| r5.10 300 m | 139,294 | 241,610 | 19,708 |
| BSL 28 m | 144,302 | 138,920 | 13,313 |
| BSL 300 m | 69,357 | 144,550 | 19,324 |

现状和 A 在两款包的两组机位都能看到大块云影。A2 未见对应的成片暗区。A2 云影开关的全幅平均绝对差为 3.13–5.37，统计也计入了沿地形轮廓的差异。r5.10 在云层低于地表时把云影的高度衰减项设为 0。BSL 的 `cloudFadeOut` 同样在地表高过云层厚度时归零，见 `shaders/lib/lighting/shadows.glsl` 第 318 和 370 行。 [r5.10 高度衰减](https://github.com/ComplementaryDevelopment/ComplementaryReimagined/blob/e10d27dec5acfb18509fdcc3cda704152dc2f7df/shaders/lib/lighting/cloudShadows.glsl#L36-L48) · [BSL v10.1.3](https://modrinth.com/shader/bsl-shaders/version/10.1.3)

### 逐像素对照

每个机位以现状构建连续两帧间的全幅 RGB 平均绝对差为基线。A 和 A2 各用第一帧与现状第一帧比对。差值不超过同机位的基线时，判为一致。 [重复帧和跨构建数据](evidence/round-2/pixel-noise.csv)

| 机位 | 现状连拍基线 | A 与现状 | A2 与现状 |
| --- | ---: | ---: | ---: |
| 母星 r5.10 | 0.398 | 3.745 | 2.796 |
| 卫星 r5.10 显式 `world1` | 4.755 | 9.915 | 12.664 |
| 母星无光影 | 0.359 | 0.432 | 0.888 |
| 卫星无光影 | 0.539 | 0.703 | 0.965 |

8 组跨构建对照均高于对应的连拍基线。母星 r5.10 和显式 `world1` 的三个构建都读到 `cloudHeight=192.0`。r5.10 的末地体积光通过 `frameTimeCounter` 推进动画。现状构建在使用较大月面缓存重启后再拍一帧，`world1` 画面与第一次的平均绝对差为 8.091，也超过首次连拍基线 4.755。 [末地体积光源码](https://github.com/ComplementaryDevelopment/ComplementaryReimagined/blob/e10d27dec5acfb18509fdcc3cda704152dc2f7df/shaders/lib/atmospherics/volumetricLight/enderBeams.glsl#L6-L14) · [重复帧统计](evidence/round-2/pixel-noise.csv)

### 重登和构建

A 和 A2 各自重新进入保存在卫星的同一机位。探针在重登后的 r5.10 渲染帧读到 `100000.0` 和 `-100000.0`。常规、A、A2 构建各通过 386 项 JUnit 测试。Wiki 链接检查和 8 项浏览器轨道测试通过。 [重登记录](evidence/handoffs.csv)

## 第一轮实测

基线为 `6fd474d`。客户端使用 Linux、Mesa 25.0.7 的 llvmpipe、OpenGL 4.5 和 Java 21.0.13，画幅为 1088×608。白天的卫星和母星机位分别向光影包传入游戏时间 9,779 和 9,738，与 #319 相同。原始画幅的相机坐标、时间、Iris 维度选择和整幅平均 RGB 已记录。 [机位与 RGB](evidence/cameras.csv)

| 默认光影包 | 现状 | 方案 A | 方案 B |
| --- | --- | --- | --- |
| Complementary Reimagined r5.5.1 | 有云块 | 仍有云块 | 未见光影云 |
| Complementary Reimagined r5.10 | 有云块 | 未见光影云 | 未见光影云 |
| BSL v10.1.3 | 有体积云 | 未见光影云 | 未见光影云 |

现状的三款光影包在 300 m 俯视时都能看到云。A 保留原程序组。B 在三款光影包上选择末地程序，月面色调随之改变。这两个原型各有未满足的验收项，供维护者选型。 [300 m 三款光影包对照](evidence/moon-clouds-300.webp)

### 固定机位

每张图从左到右为现状、A、B。每张图从上到下为卫星海拔 0、300、1,000 和 1,475 m。0 m 相机在 Y=63，该测试点的地表顶面在 Y=69。水平和 25° 镜头里也能看到由地形背面形成的方块，可以用同位置的 B 图对照。

| 光影包 | 俯视 90° | 水平 0° | 俯仰 25° |
| --- | --- | --- | --- |
| Complementary Reimagined r5.5.1 | [图集](evidence/r551-moon-90.webp) | [图集](evidence/r551-moon-00.webp) | [图集](evidence/r551-moon-25.webp) |
| Complementary Reimagined r5.10 | [图集](evidence/r510-moon-90.webp) | [图集](evidence/r510-moon-00.webp) | [图集](evidence/r510-moon-25.webp) |
| BSL v10.1.3 | [图集](evidence/bsl-moon-90.webp) | [图集](evidence/bsl-moon-00.webp) | [图集](evidence/bsl-moon-25.webp) |

r5.10 补拍了相机 Y=209、230 和 260 m 的俯视图。探针在光影包读取 `cloudHeight` 时记录取值，现状为 192，A 为 100,000。A 在 r5.10 显式映射到 `world0` 的对照中读到 192。机位记录的 `cloud_height` 只填写探针记录到的数值。 [云层附近对照](evidence/r510-cloud-layer.webp) · [机位和云高](evidence/cameras.csv)

### 地形照明

相机海拔 28 m、俯仰 32°。把卫星轨道时钟从白天的 1,364.000 s 切到夜晚的 4,976.762 s，原版游戏时间保持 6,000。下表为 8 位全幅平均 RGB。

| 光影包 | 现状白天 | 现状夜晚 | A 白天 | A 夜晚 | B 白天 | B 夜晚 |
| --- | --- | --- | --- | --- | --- | --- |
| r5.5.1 | 125.3/91.3/62.4 | 22.3/27.2/38.0 | 123.9/89.4/59.9 | 22.5/27.5/38.6 | 41.1/32.7/59.1 | 31.0/22.9/49.0 |
| r5.10 | 120.6/95.0/62.2 | 21.7/25.7/34.3 | 120.6/95.0/62.2 | 21.7/25.7/34.3 | 49.4/37.9/68.3 | 36.3/26.4/54.1 |
| BSL v10.1.3 | 129.5/129.2/135.1 | 15.9/28.8/36.6 | 129.6/129.3/135.2 | 15.9/28.8/36.6 | 46.0/46.5/55.7 | 33.2/33.8/42.3 |

B 的三组昼夜亮度差均缩小。两版 Complementary 的日面和夜面都呈紫色。r5.10 的主世界地形程序在夜晚转换 `sunVec` 的符号来取月亮方向，末地分支直接用 `sunVec`。末地的地形光色由包内的末地常量决定。这会改变原来的昼夜光照和阴影表现。 [r5.5.1 昼夜图](evidence/r551-moon-day-night.webp) · [r5.10 昼夜图](evidence/r510-moon-day-night.webp) · [BSL 昼夜图](evidence/bsl-moon-day-night.webp) · [r5.10 光源方向](https://github.com/ComplementaryDevelopment/ComplementaryReimagined/blob/e10d27dec5acfb18509fdcc3cda704152dc2f7df/shaders/program/gbuffers_terrain.glsl#L65-L79) · [r5.10 末地色调](https://github.com/ComplementaryDevelopment/ComplementaryReimagined/blob/e10d27dec5acfb18509fdcc3cda704152dc2f7df/shaders/lib/colors/lightAndAmbientColors.glsl#L82-L99)

### 云影和帧时间

r5.10 开启 `CLOUD_SHADOWS` 后，A 在海拔 28 m 的同机位仍出现大块地面云影。相对关闭时，全幅平均 RGB 分别降低 7.39、5.66 和 3.22。整幅画面的 57,595 个像素平均 RGB 降幅超过 20。B 的对照中降幅超过 20 的像素为 0，光影包在末地程序中停用该选项。 [云影图](evidence/r510-cloud-shadows.webp) · [像素统计](evidence/pixels.csv) · [r5.10 的云影条件](https://github.com/ComplementaryDevelopment/ComplementaryReimagined/blob/e10d27dec5acfb18509fdcc3cda704152dc2f7df/shaders/lib/common.glsl#L603-L610)

r5.10 的海拔 300 m 俯视机位在各自预热后各取连续 32 帧。现状中位帧时间为 740.77 ms，P95 为 1,271.39 ms。A 的中位数为 624.63 ms，P95 为 1,051.38 ms。该组数据来自软件渲染环境，硬件显卡上的帧时间尚未验证。 [采样记录](evidence/frame-times.csv)

### 显式映射、母星和无光影对照

在 r5.10 的两种显式映射中，三个构建的 Iris 维度键均为 `blockspaceprogram:moon`，由光影包选择对应程序。海拔 300 m 的 `world0` 对照中，A、B 的 661,504 个像素各自都与现状相同。`world1` 分帧对照的全幅平均绝对 RGB 差分别为 0.796 和 2.629，逐像素一致还需复测。 [映射对照](evidence/r510-explicit-mappings.webp) · [像素统计](evidence/pixels.csv)

第一轮的高空机位主要显示本模组的球面。低空对照缺少同帧地形深度记录。母星 r5.10 和卫星 300 m 云影开启的画面与无光影画面的平均 RGB 近似，已在第二轮按地形深度核验后重拍。第一轮的原始云影像素统计存于该轮提交。 [第一轮原始统计](https://github.com/jxt159753/BlockSpaceProgram/blob/604724e665a8f6040c29cf1aecf39ded70c5fae7/experiments/shader-pack-clouds/evidence/pixels.csv)

### 维度交接和升空录像

两种原型均在卫星退出后重新登录。另用专用服的 `handoff314 small`、`handoff314 ascent` 和 `handoff314 moon` 测试指令把载人飞船分别放到母星入轨和卫星下降交接线附近。飞船实际飞经母星、轨道空间和卫星，两个交接都保留飞船 UUID。A 在抵达卫星的固定机位再次读到 `cloudHeight=100000`。B 在重登和抵达后都选中 `minecraft:the_end`。 [交接记录](evidence/handoffs.csv) · [测试指令](../seamless-handoff/README.md)

录像用 r5.10 和 A，在卫星上搭建 25 个方块的两级火箭。采用 #319 的第一人称座舱机位，起拍点附近为 `x=20.5, z=0.5`，俯仰 25°。从地面起飞时录制，直到服务端记录入轨。卫星段固定客户端轨道时钟为 1,364 s。录像中未见光影云块或明显的 NaN 色块。采集频率为 12 fps，实际渲染帧率受软件 OpenGL 限制。 [升空录像](evidence/moon-ascent-a.mp4) · [遥测](evidence/moon-ascent-a.csv) · [火箭搭建](../../wiki/第一次入轨.md)

### 构建

常规构建、`-PshaderPackClouds=A` 和 `-PshaderPackClouds=B` 各通过 386 项 JUnit 测试。Wiki 链接检查通过，浏览器轨道测试通过 8 项。分别检查了三个 JAR 的 mixin 注册。A、B 的 JAR 各注册对应客户端 mixin，常规 JAR 使用原有配置。
