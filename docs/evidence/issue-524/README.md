# 装配台鼻锥验收

基线为 `51681fef`，与 `v0.4.0` 发布包中的相关类一致。实测使用 Minecraft 1.21.1、NeoForge 21.1.267、Java 21 和 1200 × 800 的单人超平坦存档。光影组安装 Sable 2.0.6、Sodium 0.8.13、Iris 1.8.14-beta.1，启用 Complementary Reimagined r5.5.1。

## 移除支撑

载入一艘带两个鼻锥的船体。小鼻锥侧面保留一块与船体相连的方块，在装配台移除它正下方的支撑。0.4.0 保留了鼻锥标记方块，客户端零件图只剩下大鼻锥的外壳节点。修复后客户端收到两个鼻锥节点，经 `AssemblyViewport.renderPart` 绘制。小鼻锥按 1 m 直径显示红色尖拱，保存蓝图时报缺少支撑。 [修复前](unsupported-before.webp) · [修复后](unsupported.webp)

让小鼻锥的支撑层变成 2×1 时，视口显示原有 1 m 回退提示。在大鼻锥内放一块金块时，遮挡提示报告 1 格，视口画出红框和鼻锥。 [截面回退](fallback.webp) · [遮挡](obstructed.webp)

在修复版中移除支撑后，用空白蓝图试存，装配台拒绝保存。关闭 0.4.0 后，用修复版重新打开其单人存档。旧草稿中的小鼻锥重新显示，状态栏提示正下方需要支撑。 [重启后](legacy-draft.webp)

## 样式和染色

每张图的左侧是 1×1 顶面，右侧是 3×3 顶面。客户端零件图中的直径分别为 1 m 和 3 m。以相同的方块状态在世界中搭建试件，对照四种轮廓和染色。

| 样式及染色 | 高度 | 世界中 | 不装 Sable | Sable 2.0.6 | Iris 光影 |
| --- | --- | --- | --- | --- | --- |
| 红色尖拱 | 1.50 m、4.50 m | [截图](world-ogive.webp) | [截图](plain-ogive.webp) | [截图](sable-ogive.webp) | [截图](iris-ogive.webp) |
| 橙色锥形 | 1.00 m、3.00 m | [截图](world-cone.webp) | [截图](plain-cone.webp) | [截图](sable-cone.webp) | [截图](iris-cone.webp) |
| 黄绿色钝头 | 0.73 m、2.19 m | [截图](world-blunt.webp) | [截图](plain-blunt.webp) | [截图](sable-blunt.webp) | [截图](iris-blunt.webp) |
| 青色圆顶 | 0.60 m、1.80 m | [截图](world-dome.webp) | [截图](plain-dome.webp) | [截图](sable-dome.webp) | [截图](iris-dome.webp) |

## 旋转和其他外壳

三组都用右键拖动转满 360°，每隔 15° 取一帧。各组的 25 帧都能看到 3 m 红色尖拱。把一根金块立柱放在鼻锥后方时，重叠处显示前方鼻锥。 [0°](rotation-000.webp) · [90°](rotation-090.webp) · [180°](rotation-180.webp) · [270°](rotation-270.webp) · [后方立柱](rear-block.webp)

程序化储箱、3 m 级间段和包络整流罩的两瓣都进入客户端零件图并显示。 [程序化储箱](tank.webp) · [级间段](interstage.webp) · [包络整流罩](fairing.webp)
