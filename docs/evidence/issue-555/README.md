# 装配视口验收

使用 Minecraft 1.21.1、NeoForge 21.1.267 和 Sable 2.0.6 专用服。另在同版本的无 Sable 专用服复测装配台。截图为简体中文界面，分辨率 1460×900，界面缩放 2。

样船有 3×3 的两段芯级、两只 1×1 助推器、3×3×2 的载荷和一片太阳能板。载荷用中心支柱抬高，让罩壳有足够空间逐渐放宽。下段是根节点。芯级的 9 个切面合为一个外缘，另外三条分离连接位于两只助推器和整流罩底座顶面。

## 同机位对照

改动前基于 `f665d3e`。正面和背面平视。斜上方视角的水平和俯视角均为 45°。

| 机位 | 改动前 | 外观 | 分段 |
| --- | --- | --- | --- |
| 正面 | [改动前](before-front.webp) | [外观](appearance-front.webp) | [分段](segments-front.webp) |
| 斜上方 45° | [改动前](before-diagonal.webp) | [外观](appearance-diagonal.webp) | [分段](segments-diagonal.webp) |
| 背面 | [改动前](before-back.webp) | [外观](appearance-back.webp) | [分段](segments-back.webp) |

## 交互

- 悬停芯级切口时，上段、载荷和整流罩保持原亮度。悬停助推器的分离动作时，仅相应助推器保持原亮度。 [芯级分离](focus-core.webp) · [助推器分离](focus-booster.webp)
- 悬停点火、整流罩和武装伞动作时，分别聚焦该级的发动机节点、两瓣整流罩和降落伞节点。 [点火](focus-ignition.webp) · [整流罩](focus-fairing.webp) · [武装伞](focus-parachute.webp)
- 鼠标指向助推器，右侧对应的点火和分离动作描金边。 [助推器悬停](hover-booster.webp)
- 在装配台预放小型发动机，空位显示绿色。放下后，在对侧以 2 重对称预放另一组，碰撞使整组显示红色。已放下的零件有一个白色空闲堆叠接口。 [可放置](placement-valid.webp) · [受阻](placement-blocked.webp) · [空闲接口](idle-connector.webp)
- 将太阳能板转向芯级后，展开范围变橙，图例显示「翼面重叠 1」。 [翼面重叠](solar-overlap.webp)
- 在世界中的零件组界面切换成分段视图。 [世界内零件组](world-assembly-segments.webp)
- 在无 Sable 专用服的装配台载入同一份蓝图，切换到分段视图。关闭装配台再打开后，仍显示分段视图。指向助推器时，它的点火和分离动作描金边。 [初始外观](no-sable-appearance.webp) · [重新打开后悬停](no-sable-hover.webp)
