# 卫星地表亮度原型

方案 A 用数据包覆盖 `data/blockspaceprogram/ship_flight/moon.json` 的 `appearance.moon_surface`。最终高地各通道为 `0.526`，月海各通道为 `0.30508`，即高地的 58%。 [设计决策 #344](https://github.com/jxt159753/BlockSpaceProgram/issues/344)

安山岩顶面贴图的平均 RGB 为 `136/136/136`。首轮用 `136/255 ≈ 0.533333`，在同一像素开关地表叠加时亮度相同。固定机位边界两侧的地形起伏和光照仍使亮度差达到 5.1% 至 5.5%。沿用同一取样区域，将高地颜色微调至 `0.526`。

## 打包与复测

正式版内置卫星已在 `data/blockspaceprogram/ship_flight/moon.json` 写入同一组数值。复测原型时，先检出 PR #351 的合并提交 `67113bcb82de6cac04d73bfd2bc016fe4e786bc5`，再按下列步骤打包。 [原型合并提交](https://github.com/jxt159753/BlockSpaceProgram/commit/67113bcb82de6cac04d73bfd2bc016fe4e786bc5)

```powershell
.\gradlew.bat build
.\gradlew.bat -PmoonAlbedo moonAlbedoPack
```

把 `build/datapacks/moon-albedo.zip` 放进专用服存档的 `datapacks/`。运行 `/reload` 后用 `/datapack list enabled` 核对。如未启用，运行 `/datapack enable "file/moon-albedo.zip" last`。用 `/datapack disable "file/moon-albedo.zip"` 恢复现状配色。

环境为 Minecraft 1.21.1、NeoForge 21.1.267、Java 21、Sable 2.0.6 专用服。种子为 `346169`。客户端视距 12 区块、视角 70°、画幅 1088×608，全程无光影。无 DH 组使用 `0fbab42`。DH 组使用 DH 3.3.3、256 区块视距及 #319 的 `fcd046e` 构建。 [#319 固定机位原图](https://github.com/jxt159753/BlockSpaceProgram/tree/fcd046e638a3ffe887153b0f4f64cf423c19764e/experiments/distant-horizons/evidence/issue-319)

1. 用 `/gamerule doDaylightCycle false` 和 `/time set 6000` 固定游戏时间。进卫星维度，用旁观模式将相机放在 `x=19.5, z=3.5`，绝对高度为海拔加 63。旁观玩家脚下坐标再减 1.62 格。俯视设俯仰 90°，水平设 0°。
2. 固定客户端渲染的轨道时钟，并使太阳位于相机身后。15°、45° 和 75° 的轨道时刻分别为 `1923.000 s`、`1364.000 s`、`805.250 s`。对应偏航为 `−89.99552°`、`−89.98327°`、`−89.93751°`。图集使用 45° 机位。装 DH 时，等 LOD 覆盖待测区域后再取图。
3. 母星机位使用 `x=19.5, y=363, z=3.5`。按机位表固定白天和夜晚的游戏时间、轨道时刻和视角，对准卫星。采样理论圆盘内的像素并去掉边缘 1 px。 [机位记录](evidence/cameras.csv)
4. 按玩家 Wiki 的两级火箭搭建并登船，停用光影和 DH。轨道时钟从卫星太阳高度约 45° 开始，发射后持续记录直至轨道交接。 [第一次入轨](../../wiki/第一次入轨.md)

## 固定机位实测

亮度取原始 PNG 的 `0.2126 R + 0.7152 G + 0.0722 B`。无 DH、1,000 m 俯视时，用现状开关地表叠加的对照帧识别叠加轮廓。取轮廓内缩 7–24 px、外扩 7–23 px 的像素带，避开羽化区。所有配色使用相同的取样区域，边界差以外侧程序化球面亮度为分母。

| 实测太阳高度 | 现状边界差 | 方案 A 叠加亮度 | 方案 A 邻近球面亮度 | 方案 A 边界差 |
| ---: | ---: | ---: | ---: | ---: |
| 15.0049° | 49.95% | 43.21 | 45.03 | 4.04% |
| 45.0229° | 49.83% | 92.44 | 96.10 | 3.81% |
| 75.0274° | 49.74% | 115.76 | 120.16 | 3.66% |

无 DH 的 3,000 m 俯视对照中，方案 A 的画面中央看不到现状的暗色八边形。程序化月海仍比高地暗，实际地形没有对应的月海色带。 [边界 RGB](evidence/overlay-rgb.csv) · [无 DH 俯视对照](evidence/moon-no-dh-down.webp)

300 m 和 1,000 m 的两种朝向按帧缓冲深度区分原版地形、DH 和仅有球面的像素。球面区包含地表叠加。DH 深度区在 1,000 m 包含 #319 的淡化混合。水平视图的球面区按视线与半径 12,000 m 的球面是否相交取样。 [各区域平均 RGB 和像素覆盖](evidence/fixed-view-rgb.csv)

无 DH 的 300 m 俯视中，原版地形平均亮度为 120.83。周围球面从 203.75 降至 110.09，仍略暗于原版地形。DH 256 区块下，300 m 和 1,000 m 的俯视整帧亮度在现状分别为 125.86 和 186.63，方案 A 分别为 125.98 和 120.48。

| 原版视距 12 区块 | 俯视 | 水平 |
| --- | --- | --- |
| 无 DH | [现状和方案 A](evidence/moon-no-dh-down.webp) | [现状和方案 A](evidence/moon-no-dh-horizon.webp) |
| DH 256 区块 | [现状和方案 A](evidence/moon-dh256-down.webp) | [现状和方案 A](evidence/moon-dh256-horizon.webp) |

## 从母星看卫星

| 场景 | 卫星受光比例 | 现状圆盘亮度 | 方案 A 圆盘亮度 | 方案 A 周围天空亮度 | 圆盘变化 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 白天，太阳高度 27.02° | 75.8% | 187.23 | 157.25 | 109.37 | −16.01% |
| 夜晚，太阳高度 −54.02° | 96.3% | 159.22 | 90.86 | 5.87 | −42.93% |

两张方案 A 的图中都能辨认圆盘。远观亮度是否需要补偿由维护者确认。 [白天和夜晚对照](evidence/moon-from-overworld.webp) · [圆盘 RGB](evidence/overworld-disc-rgb.csv)

## 升空录像

无光影、无 DH。用同一种子的新存档发射 25 方块、1,758 kg 的两级火箭。录像长 30.12 s。视频 16.35 s 进入轨道空间，服务端交接海拔为 1,501.5 m。随后采样确认客户端恢复乘坐。飞船 UUID 保持一致，上级带有 300 kg 燃料，录像持续到飞船海拔约 3,155 m。首轮复用旧测试存档时，客户端停在交接等待提示。新存档补录确认了接管。

以采样帧前后各五帧的整帧亮度取平均。发射台、300 m、1,000 m 分别为 119.28、101.00、109.17。交接前后两个样本为 105.93 和 101.80。升空过程中未出现相对发射台的整体变亮。3,000 m 的八边形用无遮挡的固定机位俯视对照核对。 [升空录像](evidence/moon-ascent.mp4) · [录像亮度样本](evidence/ascent-camera.csv) · [轨迹](evidence/ascent-trajectory.csv) · [3,000 m 定点对照](evidence/moon-no-dh-down.webp)

## 构建

默认构建和 `-PmoonAlbedo moonAlbedoPack` 均通过。JUnit 通过 362 项。专用服用 `/reload` 应用数据包后，客户端读回了最终高地与月海颜色。
