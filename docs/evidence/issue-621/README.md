# 繁体中文界面实测

客户端和专用服使用 Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6 和 Java 21.0.13。繁体中文截图取自 `9dcb8a4c`，分辨率为 1280 × 800，界面缩放为 2。英简联机对照在基线 `3a621e35` 加本次改动的构建上运行。 [Issue #621](https://github.com/jxt159753/BlockSpaceProgram/issues/621)

- 从指令舱座椅起飞。仪表显示「地表速度」213 m/s、「動壓」21.4 kPa 和「全船燃料」28 kg。 [飞行仪表](flight-hud.png)
- 在轨道地图点击轨迹创建节点，再点「圓化」。第 1 号节点显示 Δv 39.18 m/s，点火后的近点和远点均为 15.7 km。「設定」和「圓化」按钮均可读。 [机动节点](maneuver-node.png)
- 用造船扳手预览没有酬载的整流罩底座。底座被标红，面板显示「錯誤 1」和「整流罩底座上方沒有酬載」。 [组装错误](assembly-error.png)
- 在物品栏悬停造船扳手。提示显示「組裝 · 單塊」和「按住 I 開啟環形選單，放開即可確認」。`I` 是客户端当时绑定的按键。 [物品提示](item-tooltip.png)

`en_us` 和 `zh_cn` 客户端同时连接同一专用服，各运行 `/bsp_star_system`。两端收到 `orbit.blockspaceprogram.star_system.transfer`，参数均为 `30.15`。客户端显示如下。

| 语言 | 客户端显示 |
| --- | --- |
| `en_us` | Hohmann transfer from a 10 km circular orbit (circular approximation) takes 30.15 min. |
| `zh_cn` | 从母星海拔 10 km 圆轨道出发，按圆轨道估算的霍曼转移时间为 30.15 分钟。 |
