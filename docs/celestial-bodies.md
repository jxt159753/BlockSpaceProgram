# 天体数据包

文件 `data/<命名空间>/celestial_body/<路径>.json` 定义 ID 为 `<命名空间>:<路径>` 的天体。模组自带恒星 `blockspaceprogram:star`、母星 `minecraft:overworld`、霜棱 `blockspaceprogram:rime`、烁岩 `blockspaceprogram:cinder` 和卫星 `blockspaceprogram:moon`。数据包可以用同 ID 的文件覆盖它们。大气、地表外观和飞行交接高度在对应维度的 `ship_flight` 文件中定义。 [轨道数据](orbit.md) · [天体外观](sky.md)

单人游戏建档时可以直接调整四颗有地表天体的半径、重力和轨道半长轴。界面从已选数据包取值，只覆盖改动过的文件。下表列出内置值。 [单人游戏的星系设置](orbit.md#单人游戏的星系设置)

## 霜棱和烁岩

两颗行星均绕恒星公转。三个间距档位使用相同的半长轴。偏心率、倾角与相位按存档的轨道形状和种子生成。各自的维度、维度类型和基础生物群系沿用天体 ID。零海拔为 Y=63。 [地表与大气](sky.md) · [行星 #664](https://github.com/jxt159753/BlockSpaceProgram/issues/664)

| 参数 | 霜棱 Rime | 烁岩 Cinder |
| --- | ---: | ---: |
| 轨道半长轴 | 115,500 km | 55,440 km |
| 半径 | 32 km | 45 km |
| 引力参数 | 3.584 × 10⁹ m³/s² | 1.458 × 10¹⁰ m³/s² |
| 地表重力 | 3.5 m/s² | 7.2 m/s² |
| 零海拔大气密度 | 0.15 kg/m³ | 2 kg/m³ |
| 大气顶 | 2,300 m | 6,000 m |
| 大气标高 | 650 m | 1,400 m |
| 上升 / 下降交接高度 | 4,300 / 3,300 m | 8,000 / 7,000 m |
| 惯性自转周期 | 1,800 s | 2,100 s |
| 东西宽度 | 201,056 格 | 282,736 格 |

### 地形与生物群系

每颗行星有五种生物群系。维度的 `multi_noise` 生物群系源和地形高度共用两个采样值。`continentalness` 决定大片区域的地貌，`erosion` 决定冰川或裂谷从哪里穿过。谷地能横穿不同高度的山地和台地。下表省略了 `blockspaceprogram:` 前缀。

| 霜棱 | 地表 | 烁岩 | 地表 |
| --- | --- | --- | --- |
| 霜棱雪原 `rime` | 积雪覆盖缓坡，散布雪堆 | 烁岩台地 `cinder` | 台阶状岩壁露出红黄岩层，台面散落碎石 |
| 冰川谷地 `rime_glacier` | 蓝冰谷底有狭长的冰裂缝 | 熔岩裂谷 `cinder_rift` | 熔岩沿谷底流过玄武岩壁 |
| 暗色冰碛地 `rime_moraine` | 暗色裸岩与凝灰岩块交错 | 玄武岩荒原 `cinder_basalt` | 玄武岩柱之间可见熔岩和岩浆块 |
| 冰塔林 `rime_seracs` | 冰刺成群分布在雪坡上 | 熔岩盆地 `cinder_basin` | 成片的熔岩湖，岸边有玄武岩柱 |
| 霜刃山脉 `rime_peaks` | 冰雪覆盖峰顶，陡壁露出深色岩石 | 火山口高地 `cinder_caldera` | 山脊围绕下陷的火山口，局部露出熔岩 |

[霜刃山脉](evidence/planet-terrain/rime-peaks.webp) · [冰塔林](evidence/planet-terrain/rime-seracs.webp) · [烁岩台地](evidence/planet-terrain/cinder-mesa.webp) · [熔岩裂谷与玄武岩岸](evidence/planet-terrain/cinder-rift.webp)

本体不在这两颗行星上生成矿石。整合包可用 `#blockspaceprogram:bodies/rime` 和 `#blockspaceprogram:bodies/cinder` 覆盖各自的全部生物群系。旧存档已生成的区块保留原貌，新旧区块相接处可能出现高度差。

### 参考飞船

三艘参考船均为两级。每级装一台指定的发动机模板。下表列出燃料储箱方块的数量，另需下列固定零件。 [逐级清单](../src/test/resources/orbit/reference/) · [性能测试](../src/test/java/io/github/jxt159753/blockspaceprogram/part/ReferenceMissionTest.java)

- 第一级用大型发动机 `large_engine`。在发动机顶部按 3 × 3 逐层放满储箱。在最上层正中放 1 个向上的分离接口方块。
- 第二级用海平面发动机 `sea_level_engine`。喷口朝下，对准分离接口。上方同样按 3 × 3 堆放储箱。底层四边中点的外侧各装 1 个向外的着陆支架。顶层上方正中放 1 个无人控制核心，周围放 8 个降落伞。核心上方依次装 1 个核电池和 1 个指令舱座椅。
- 第一级分离时启动第二级。降落伞另设为最后一级。第二级蓄电量为 70 kJ，核电池持续发电 100 W。

| 目标 | 第一级储箱 | 第二级储箱 | 两级初始推重比 | 满油真空 Δv | 往返预算 |
| --- | ---: | ---: | --- | ---: | ---: |
| 卫星 | 27 | 9 | 2.80 / 4.89 | 4,058 m/s | 2,848 m/s |
| 霜棱 | 45 | 18 | 1.75 / 3.01 | 4,887 m/s | 3,928 m/s |
| 烁岩 | 54 | 27 | 1.40 / 2.18 | 5,139 m/s | 4,861 m/s |

预算为 `1.1 × (1300 + 200 + 2 × (出发 + 捕获 + 1.4 × 理想地面至低轨))`，速度单位为 m/s。母星入轨预留 1,300 m/s，返回母星减速预留 200 m/s。按同平面圆轨道和母星 10 km 停车轨道估算。卫星按最远档上限 600 km 计算。目标低轨高度依次为 2、6 和 10 km。实际用量随发射场、窗口、轨道面和降落方式变化。 [原型的计算依据](../experiments/planet-materials/README.md#行星和往返门槛)

## 字段

| 字段 | 含义 |
| --- | --- |
| `parent` | 父天体 ID。根天体省略此项。 |
| `radius` | 天体半径，单位为米，须为有限正数。 |
| `gravitational_parameter` | 引力参数 μ，单位为 m³/s²，须为有限正数。 |
| `star` | 可选。写 `{"color": [1.0, 0.91, 0.68], "brightness": 1.0}` 标记恒星。颜色依次为红、绿、蓝，各分量在 0–1 之间。亮度是非负的圆盘亮度倍率，不改变太阳能板的光强换算。 |
| `dimension` | 恒星必须省略此项，不能着陆。其他天体默认使用天体 ID。缺少对应维度时，开服日志会提示，天体仍参与轨道计算并显示在轨道地图上。 |
| `rotation` | 写 `{"period_seconds": 1200}` 指定自转周期，单位为秒。绕恒星公转的 `minecraft:overworld` 填平均太阳日，其他天体填惯性自转周期。绕父天体运动的天体也可写 `{"tidally_locked": true}`，使零度经线朝向父天体。两种写法选其一。 |
| `world_width` | 可选的正整数，表示维度东西方向的方块数。默认将周长 2πr 四舍五入到最近的 16 格。母星指定为 377,088 格。 |
| `orbit.semi_major_axis` | 有父天体时必填。用 `near`、`medium`、`far` 为三个档位各指定一个 `[最小值, 最大值]`，单位为米。端点须为有限正数，且最小值可等于最大值。根天体省略 `orbit`。 |

## 校验与存档

服务端在打开存档时读取天体文件。系统须有且只有一个根天体，父天体必须存在，父子关系不能成环。每个维度 ID 对应一个天体。卫星的影响球半径须大于卫星半径，整颗影响球须位于父天体地表之外，且落在父天体的影响球内。

服务端按先父后子的顺序给缺少轨道的天体抽样，使用存档中的种子、`orbit_spacing` 和 `orbit_shape`。每颗天体的抽样由种子和天体 ID 决定。原有的卫星沿用旧版抽样序列。定义无法读取或校验失败时，日志记录错误，系统退回模组自带的天体表。

轨道根数保存在 `data/blockspaceprogram_orbits.dat` 的 `star_system.orbits` 中，按天体 ID 索引。打开 0.4.4 存档会保留 `moon_orbit` 中的有效卫星轨道，补生成母星、霜棱和烁岩绕恒星的轨道。飞船相对中心天体的轨道保持不变。删除数据包后，下一次启动会在日志中记录并丢弃已经不存在的天体轨道和以它为中心的在轨飞船。天体改动须重启服务器，`/reload` 继续使用本次启动时的天体表。

## 新增一颗卫星

1. 在数据包中创建 `data/example/celestial_body/outer_moon.json`。下列定义添加 `example:outer_moon`，围绕母星运行，三个档位的轨道均在默认卫星外侧。

   ```json
   {
     "parent": "minecraft:overworld",
     "radius": 1000,
     "gravitational_parameter": 3528000,
     "rotation": {"tidally_locked": true},
     "orbit": {
       "semi_major_axis": {
         "near": [850000, 900000],
         "medium": [900000, 950000],
         "far": [950000, 1000000]
       }
     }
   }
   ```

2. 启用数据包并重启服务器。登录后，聚焦母星可见两颗卫星。
3. 如果要为新天体提供地表，定义 `example:outer_moon` 维度，或用 `dimension` 指定一个维度。该维度的近地飞行参数和外观由同 ID 的 `ship_flight` 文件提供。 [飞行参数](flight.md)

## 天体材料与钛矿

整合包添加天体材料和配方时，按下列规则确定档位，避免玩家必须先到达目的地才能造出前往那里的飞船。

1. 天体按到达所需的 Δv 从低到高排档，母星为 0 档，卫星为 1 档。
2. 一种材料的档位取出产它的天体中最低的档位。原版材料一律为 0 档。
3. 物品的档位取配方中各材料档位的最大值。
4. 前往 n 档天体所必需的零件只能用低于 n 档的材料合成。

例如，钛在母星出产，属于 0 档，可以用来造登月用的储箱。若一种合金必须用卫星独有的矿物制造，它至少是 1 档，可以做登月后的升级件。

### 生成与覆盖

生物群系标签 `#blockspaceprogram:bodies/overworld` 默认包含 `#minecraft:is_overworld`，`#blockspaceprogram:bodies/moon` 默认包含 `blockspaceprogram:moon`。整合包可以在 NeoForge 生物群系修改器的 `biomes` 字段使用这些标签。共用同一生物群系的维度也会受到修改。

`blockspaceprogram:titanium_ore` 在母星的 `underground_ores` 阶段每区块尝试 5 次，矿脉大小为 5。起点在 Y −48 至 48 之间按三角分布抽取，靠近 Y 0 的概率较高。矿脉边缘可能超出此范围。[专用服的区块采样结果](evidence/issue-663/README.md)

石头和深板岩分别按原版的 `#minecraft:stone_ore_replaceables` 和 `#minecraft:deepslate_ore_replaceables` 判定，生成钛矿石和深层钛矿石。卫星上没有钛矿。

若要替换投放规则，用优先级更高的数据包覆盖 `data/blockspaceprogram/neoforge/biome_modifier/titanium_ore.json`。要完全停用生成，写入下列内容并重启服务器。已有区块不会改变。

```json
{"type": "neoforge:none"}
```

### 通用标签与配方

两种矿石都加入方块和物品标签 `c:ores/titanium`、`c:ores`，并按岩层分别加入 `c:ores_in_ground/stone` 和 `c:ores_in_ground/deepslate`。用石镐或更好的镐开采，通常掉落 1 个粗钛，时运可以增加数量，精准采集保留原矿。粗钛加入 `c:raw_materials/titanium` 和 `c:raw_materials`，钛锭加入 `c:ingots/titanium` 和 `c:ingots`。

熔炉和高炉接受 `#c:raw_materials/titanium` 或 `#c:ores/titanium` 中的物品。每个输入冶炼成 1 枚钛锭，提供 0.7 经验，熔炉用 200 游戏刻，高炉用 100 游戏刻。燃料储箱、燃烧室、整流罩底座和中型发动机分别消耗 4、1、1 和 4 枚 `#c:ingots/titanium`。整合包可以让其他模组的钛锭加入同一个标签，也可以自行添加粉碎和洗矿等工艺。
