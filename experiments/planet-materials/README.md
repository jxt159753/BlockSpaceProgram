# 钛与行星材料档位

两颗行星的正式数据与飞船预算检查已并入本体（#664）。原型源码和记录保留在此目录。`-PplanetMaterials` 已移除。要运行原型，请在提交 `05e81784` 之后、仍带此开关的 `f760223c2a52059eef67f816e1ba9ac05ca7895d` 上执行下方[复测步骤](#复测)。

[设计决策 #456](https://github.com/jxt159753/BlockSpaceProgram/issues/456) 采用维护者选定的 B。模组仅新增母星的钛，天体专属矿、强化零件和 Create 工艺由整合包提供。以下建议用 [#455 紧凑档 A](../star-system/scale.md) 计算。验证目录不注册正式物品、不改玩家存档。新天体名称和参数供维护者审核。

## 行星和往返门槛

| 出发地与目的地 | 档位 | 轨道半长轴 | 半径 | 地表重力 | 地表密度 | 大气顶 | 大气标高 | 自转 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 母星 | 0 | 77,000 km | 60 km | 9.8 m/s² | 原有 | 原有 | 原有 | 平均太阳日 1,200 s |
| 卫星 | 1 | 绕母星，最远档 600 km | 12 km | 原有 | 0 | 无 | 无 | 潮汐锁定 |
| 霜棱 Rime | 2 | 115,500 km | 32 km | 3.5 m/s² | 0.15 kg/m³ | 2.3 km | 650 m | 1,800 s |
| 烁岩 Cinder | 3 | 55,440 km | 45 km | 7.2 m/s² | 2 kg/m³ | 6 km | 1,400 m | 2,100 s |

[参考飞船](draft/missions) 按级列出发动机模板和方块清单。用装配台的 `StagePerformance.calculate` 读取当前模板、干质量和储量，检查每级起飞推重比大于 1。用料为 0 档。计算按同面圆轨道、对称霍曼转移、母星 10 km 停泊轨道和目标文件内的停泊高度。下表的速度单位均为 m/s。

| 目标 | 单程出发 | 单程捕获 | 理想地面至低轨 | 往返预算 | 满油真空 Δv | 余量 | 起飞推重比 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 卫星 | 240.17 | 95.87 | 148.83 | 2,847.67 | 3,691.94 | 844.27 | 2.567 |
| 霜棱 | 332.51 | 195.69 | 362.17 | 3,927.51 | 4,769.26 | 841.75 | 1.654 |
| 烁岩 | 324.68 | 262.16 | 623.41 | 4,861.15 | 5,225.10 | 363.95 | 1.337 |

预算取 `1.1 × (1300 + 200 + 2 × (出发 + 捕获 + 1.4 × 理想地面至低轨))`。母星入轨预留 1,300，返航减速预留 200，依靠母星大气和降落伞。目标起降另计 40% 损耗，全程再留 10%。这些是设计假设。实际倾角、自然轨道、真空发动机在稠密大气中的性能、着陆与热防护均需飞行验证。这里的清单能复算质量和 Δv，未包含可直接放置的三维蓝图。尤其烁岩的余量较小，若实飞失败应先扩充参考船。

## 配方与档位

[草案](draft/recipe) 在测试目录的现有配方中覆盖四个同名文件。燃料舱的四个铁锭、燃烧室的一个铁锭、整流罩底座两个铁锭中的一个改用钛锭，中型发动机的铁块改为四个钛锭。其余配方沿用。钛矿石、粗钛、钛锭分别通过 `c:ores/titanium`、`c:raw_materials/titanium`、`c:ingots/titanium` 公布，熔炉和高炉草案均支持前两种输入。发布时可从计算结果生成 `blockspaceprogram:tier/0` 等物品标签。模板按模板 ID 核对，不能将所有模板混成同一物品档位。

[计算器](test/RecipeTiers.java) 读取 [材料表](draft/tiers.json) 和配方 JSON。原版物品取 0。多个产地、同标签或多种可行配方取最低档，必需的不同材料取最高档。反复传播至没有变化，没有可达来源的闭环报错。首访目标必须严格高于每一项用料。整合包测试材料 `pack_fixture:lunar_sample` 只存在于档位表里。人工将它经标签加入真空发动机配方时，实际失败信息如下。

```text
blockspaceprogram:moon requires lower than tier 1, found tier 1 for blockspaceprogram:vacuum_engine <- #pack_fixture:lunar_inputs <- pack_fixture:lunar_sample
```

计算器覆盖当前有序、无序、模板、熔炉和高炉配方及测试表内的标签。整合包新类型、加载条件、脚本和运行时标签合并需要另接入解析。

## 地形和矿脉实测

验证基线 `05e81784`，Linux、Temurin 21.0.13、Minecraft 1.21.1、NeoForge 21.1.267 本机专用服。未装 Sable。世界种子 `9045500456`。两个新维度均复用卫星维度类型，使用独立噪声、表面规则、单群系、飞行和物理参数。烁岩有红黄分层的熔岩台地，霜棱有雪盖蓝冰山和深色低地。截图来自同一客户端，各自原点上方。天空颜色仍受共用维度类型和现有渲染器限制。

| [烁岩](evidence/cinder.png) | [霜棱](evidence/rime.png) |
| --- | --- |
| ![烁岩熔岩台地](evidence/cinder.png) | ![霜棱雪峰](evidence/rime.png) |

[测试数据包](datapack) 用 NeoForge 群系修饰器按群系标签添加两种可统计的原版标记方块。粗金块代表钛矿，粗铁块代表整合包在卫星追加的矿，两个标记都只用于临时测试世界。各取 X、Z 区块坐标 64 至 79 的正方形，统计整个建筑高度。结果按方块数计，矿脉可以越过区块边界。[逐区块记录](evidence/measurements.txt)

| 天体 | 样本区块 | 标记数 | 每区块均值 | 每区块范围 | 实际 Y |
| --- | ---: | ---: | ---: | ---: | ---: |
| 母星 | 256 | 3,439 | 13.43 | 3–22 | −49 至 47 |
| 卫星 | 256 | 4,232 | 16.53 | 7–28 | −34 至 47 |

建议母星钛矿沿用本次参数，每区块 5 次、大小 5，三角高度分布 Y −48 至 48，替换石头及深板岩。矿脉会延伸到取样高度外。一次采样不代表全局生成量。卫星只有一个生物群系，专服跳过颜色图，继续使用程序表面。母星 1,024 × 512 颜色图与未添加矿物的同种子世界哈希一致，客户端完成上传。

在卫星 `1024.5, 94, 1024.5`，同朝向对比 [原版视距 6](evidence/luna.png) 和 [加装 Distant Horizons 3.3.3](evidence/luna-dh.png)。专服未装 DH。客户端能连接、读取卫星区块、创建 DH 渲染器和加载着色器。两次观测均处于区块加载过程，能看到尚未补齐的近景。DH 提示低内存。未观察到标记矿带来的异色，长距离细节稳定后是否仍有突变或接缝尚未验证。

## 复测

从仓库根目录运行以下命令。第二条命令预期失败，用于验证不合规配方会阻止验收。去掉注入参数后应恢复通过。

```sh
./gradlew -PplanetMaterials test --tests '*PlanetMaterialsTest'
./gradlew -PplanetMaterials -PinjectLunarInput test --tests '*PlanetMaterialsTest.allReferencesUseEarlierMaterials'
```

使用独立新世界。将 `experiments/star-system/scales/A` 和 `experiments/planet-materials/datapack` 分别作为两个数据包复制到 `runs/planetMaterials/world/datapacks/`，不要加载 `draft`。在 `runs/planetMaterials/server.properties` 设置上述种子。按 [恒星原型](../star-system/scale.md#复测) 的方法设置远距、自然和种子 456，再启动 `./gradlew -PplanetMaterials runPlanetMaterials`。控制台执行 `bsp_ore_survey`，等待两行 `Ore survey result` 和两行 `Ore survey counts`。该命令分批请求区块，仅读取区块信息。群系修饰器只对新生成区块生效。

旁观模式在 `bsp_materials:cinder` 坐标 `0.5 117 0.5` 朝向 `159 40`，在 `bsp_materials:rime` 坐标 `0.5 140 0.5` 朝向 `95 39`。在卫星观测点朝向 `20 32`，区块加载后可用 `execute in blockspaceprogram:moon if block 1028 -5 1026 minecraft:raw_iron_block` 核验样本。
