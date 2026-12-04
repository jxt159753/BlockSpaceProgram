# #507 冗余代码与过度设计审计

检查基线为 2026-12-04 开始审计时的 `main`，提交 `e1f01bdf1c7b3b17d27b6444d7725143049749dc`。规模统计取整棵树。逐项判断排除了 #505 涉及的方块整流罩和级间遮罩，以及未合并的 PR（含 #497）。由 `fairing_base` 生成的包络整流罩属于审计范围。[固定提交](https://github.com/jxt159753/BlockSpaceProgram/commit/e1f01bdf1c7b3b17d27b6444d7725143049749dc) · [审计要求](https://github.com/jxt159753/BlockSpaceProgram/issues/507)

建议先修正发布文案、原型复测入口和机动测试。性能方面，地图最近接近搜索在双椭圆轨道样本中可以少算约 0.30 ms。RCS 的对照出现了耗油差异，不能只按耗时选迭代上限。以下 22 项供维护者逐项决定。

## 决策表

按预计收益与工作量之比降序排列。收益从 1（局部清理）到 5（影响实测耗时或数据一致性），工作量小、中、大分别计 1、2、4。建议维持现状的项目按立即改动的净收益计 0。P-02 的收益指用测量排除全局降档，工作量指后续按布局复测。行数估算指后续采纳时的净变化。时延和玩法影响尚未验证的条目均在正文标出。

| 编号 | 摘要 | 建议 | 玩家或服主可见影响 | 工作量 | 收益/工作量 |
| --- | --- | --- | --- | --- | ---: |
| [L-01](#l-01) | 发布页仍要求玩家烘焙零件 | 修正文案 | 不再收到过时的入门指引 | 小 | 4/1 |
| [L-03](#l-03) | 两个原型开关在准备源码时即失败 | 固定复测版本 | 开发者可按记录重跑原型 | 小 | 4/1 |
| [T-02](#t-02) | 五处断言还在调用已退出飞控的 Δv 方法 | 改测飞控现用入口 | 机动回归更容易检出 | 小 | 4/1 |
| [D-01](#d-01) | 实体与轨道快照对同一对接记录采用不同错误处理 | 合并解码 | 异常存档的对接状态一致 | 中 | 5/2 |
| [P-01](#p-01) | 地图最近接近搜索固定先扫 720 步 | 限定场景试用 180 步 | 本次样本时间差小于 0.001 s | 中 | 5/2 |
| [G-01](#g-01) | 整流罩材料文件给出了不参与组装的阻力系数 | 删去内置示例字段 | 整合包作者能找到有效设置 | 小 | 2/1 |
| [T-01](#t-01) | 默认测试仍编译纯电推进的备选原型 | 移到原型开关下 | 默认玩法无变化 | 小 | 2/1 |
| [U-03](#u-03) | 旧机动摘要、标记和页码翻译还随包发布 | 删除旧键 | 当前界面无变化 | 小 | 2/1 |
| [L-02](#l-02) | 大型发动机留下了旧版 Blockbench 源文件 | 归档旧源 | 游戏模型无变化 | 小 | 2/1 |
| [D-02](#d-02) | 储箱与鼻锥分别扫描区块以恢复隐藏状态 | 合并区块扫描 | 放置和拆回外观一致 | 中 | 3/2 |
| [P-02](#p-02) | RCS 到 384 步的迭代会影响耗油 | 保留现值 | 32 喷口样本降到 96 步后耗油增加 | 中 | 3/2 |
| [U-01](#u-01) | 四向 RCS 遗留一项喷口数量常量 | 删除 | 无 | 小 | 1/1 |
| [U-02](#u-02) | 装配代码声明了未读取的空结果 | 删除 | 无 | 小 | 1/1 |
| [A-01](#a-01) | 霍曼转移的四参数重载只给测试添加默认提前量 | 收窄入口 | 无 | 小 | 1/1 |
| [C-01](#c-01) | 缺少星系数据时自动写回 M3 月轨 | 收窄旧档回退 | 旧船的参考轨道可能改变 | 中 | 2/2 |
| [C-02](#c-02) | 外壳缺少质量时用当前内置材料反算 | 停止补旧字段 | 不完整的旧外壳可能被丢弃 | 中 | 2/2 |
| [F-02](#f-02) | 随船换维度时为两套飞行读数同时取样 | 只捕获正在显示的一套 | 继续提供中央文字与飞行仪表 | 中 | 2/2 |
| [G-02](#g-02) | 镜头震动有两个关闭入口 | 保留 | 可暂时关闭并保留原强度 | 小 | 0/1 |
| [U-04](#u-04) | 方块发动机材质库有 12 个局部未用条目 | 保留同源生成 | 无 | 小 | 0/1 |
| [D-03](#d-03) | Java 和网页各有一套开普勒传播 | 保留共享算例 | 浏览器继续独立预测 | 中 | 0/2 |
| [C-03](#c-03) | 停帧交接与可选载荷承担协议回退 | 保留，删除需修改约束 | 旧端保有协商后的显示路径 | 大 | 0/4 |
| [F-01](#f-01) | 基准命令给 12 个常规源文件带来特殊处理 | 保留压测入口 | 服主仍能复现性能问题 | 大 | 0/4 |

## 规模与覆盖

按 `src/main/java` 下每个源文件的物理行计数，含空行、注释和内部类。每个文件归入其声明所在的直接包。下表的类名指顶层类型。复查步骤、零引用处置及资源入口见附录。[复查附录](复查.md)

| 包 | Java 文件 | 物理行 | 核对结果 |
| --- | ---: | ---: | --- |
| 主类 | 1 | 433 | 注册与监听器逐项追到总线、菜单和组件。压测专用组件见 F-01，其余注册项未发现孤项。 |
| `facility` | 7 | 324 | 核对两类设施、所有者解析、保存与配置。旧烘焙台等级只记警告并丢弃，未发现迁移或多余的解析接口。 |
| `part` | 50 | 4,918 | 核对模板、汇总、性能映射、壳体几何和方块恢复。见 U-01、D-02、G-01、C-02。 |
| `collision` | 4 | 631 | 核对栅格、质量与 Sable 建体。列表版 spawn 由刚体原型调用，未发现可删入口。 |
| `assembly` | 105 | 24,305 | 核对编辑、载入、拆回、分级、对接、推进和服务端配置。见 U-02、D-01、P-02、F-01。 |
| `assembly/mixin` | 2 | 41 | 重力与离座两个注入点均在清单中。未发现闲置 mixin。 |
| `orbit` | 46 | 7,858 | 核对存档、星系、轨道预测、机动、遥控和命令。见 C-01、A-01、P-01、T-02。 |
| `orbit/mixin` | 6 | 275 | 核对玩家、网络和区块跟踪的注入与访问器。未发现脱离清单的类。 |
| `sky` | 2 | 165 | 核对大气与外观载荷、颜色映射。见 C-03，其余未发现可删字段。 |
| `sky/surfacemap` | 6 | 721 | 核对采样、传输、压缩和磁盘缓存。服务端缓存含哈希和长度，客户端按哈希取文件，两端格式有不同用途，未发现可直接合并的读写器。 |
| `client` | 108 | 22,486 | 核对地图、装配界面、渲染、音效、输入和客户端配置。见 U-03、P-01、F-02、G-02。 |
| `client/mixin` | 25 | 1,055 | 核对渲染、换维度、相机、光照、声音及条件加载。停帧路径见 C-03，未发现可删的注入点。 |
| `compat/computercraft` | 1 | 504 | Lua 通过注解调用外设。零个 Java 调用者的遥测和控制方法仍是公开脚本接口，未发现可删入口。 |
| `compat/distanthorizons` | 3 | 395 | 核对 DH 事件、深度和曲率。边缘渐变的 Java 算例与着色器使用相同阈值。两端边界仍有用途，未发现可直接删除的适配。 |
| `compat/exotic_worlds` | 2 | 93 | 服务端和客户端都接入坐标环绕。默认天体查询也用于查周长，未发现可直接删除的适配。 |
| `compat/ftbteams` | 1 | 38 | 安装 FTB Teams 时由主类选择队伍所有者。未发现多余实现。 |
| `compat/iris` | 2 | 150 | 核对加载判定、云高和渲染参数传递。未发现可删的隔离层。 |
| `compat/iris/mixin` | 4 | 115 | 四个客户端注入类均列在 Iris 清单中，并用 `@Pseudo` 对应可选目标类。未发现闲置类。 |
| `webpreview` | 5 | 574 | 检查独立注册、HTTP、快照、可见性及浏览器资源。两种语言的轨道计算见 D-03。 |
| **合计** | **380** | **65,081** | 各行互斥，子包单列。 |

### 行数最多的 15 个顶层类型

| 排名 | 包 | 类型及固定源码 | 物理行 |
| ---: | --- | --- | ---: |
| 1 | assembly | [SableShipFlight](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/SableShipFlight.java) | 3,548 |
| 2 | client | [OrbitalMapScreen](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/client/OrbitalMapScreen.java) | 1,813 |
| 3 | assembly | [AssembledShipEntity](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/AssembledShipEntity.java) | 1,505 |
| 4 | orbit | [OrbitalRegion](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/orbit/OrbitalRegion.java) | 1,192 |
| 5 | client | [AssemblyScreen](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/client/AssemblyScreen.java) | 1,164 |
| 6 | assembly | [AssemblyMenu](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/AssemblyMenu.java) | 1,068 |
| 7 | client | [OrbitalMapScene](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/client/OrbitalMapScene.java) | 1,019 |
| 8 | assembly | [ShipFlightState](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/ShipFlightState.java) | 1,010 |
| 9 | assembly | [AssemblyNetworking](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/AssemblyNetworking.java) | 992 |
| 10 | assembly | [HullAssembly](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/HullAssembly.java) | 930 |
| 11 | assembly | [ShipDesign](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/ShipDesign.java) | 880 |
| 12 | assembly | [AssemblyHullEditor](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/AssemblyHullEditor.java) | 752 |
| 13 | orbit | [OrbitalTimeWarp](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/orbit/OrbitalTimeWarp.java) | 636 |
| 14 | client | [LiveShipHandoff](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/client/LiveShipHandoff.java) | 613 |
| 15 | orbit | [OrbitalNetworking](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/orbit/OrbitalNetworking.java) | 594 |

### 资源、测试和开发工具

| 范围 | 基线数量 | 核对结果 |
| --- | ---: | --- |
| `src/main/resources/assets/blockspaceprogram` | 24 个方块状态，87 JSON 模型、36 OBJ、4 MTL，80 张贴图，7 个粒子定义 | 追踪方块状态和物品模型、父模型、程序注册、模板模型、材质和粒子。U-04 只涉及一份 MTL 中的局部条目。模型和贴图未发现可确认的孤项。 |
| 声音、语言、着色器、网页 | 9 个 OGG，3 个语言文件，24 个着色器相关文件，4 个网页资源 | 9 个声音文件均有事件与声音清单入口。英文、简中各 1,018 键，繁中 577 键。旧地图键见 U-03。着色器和网页入口未发现孤项。 |
| `src/main/resources/data` | 本模组 96 个文件，`minecraft` 4 个，`sable` 2 个 | 检查 7 个数据映射、14 个标签、31 个配方、23 个战利品表，以及维度、世界预设、零件模板、天体和外壳参数。G-01 为有效读取后未参与当前玩法的参数。标签、配方和数据映射 ID 未发现孤项。 |
| 注册、配置和装载元数据 | 服务端 49 项，设施 4 项，客户端 7 项。另有 4 份 mixin 清单、访问转换器和模组元数据模板 | 对照配置声明、读取、配置界面与数据加载器。用于设定管理员上限和调画面的单读点均有入口。见 G-01、G-02、F-01。 |
| `src/test` | 123 个 Java 文件、1 个 JS 测试文件、2 个 JSON 夹具 | 读取默认构建与浏览器测试入口。T-01、T-02 是只走原型或旧入口的算例。共同输入的跨语言回归保留，见 D-03。 |
| `models/`、`sounds/` | 19 个 BBModel、5 个模型或贴图生成脚本。声音目录含来源表和生成器 | 对照可编辑源与运行时模型，找到旧大型发动机源文件 L-02。9 个声音均可从同一生成脚本追到输出，未发现多余声音源。 |
| `experiments/`、`build.gradle` | 34 个实验目录、1,191 个文件，根脚本 18 个不同的实验开关 | 核对实验说明、Gradle 入口、补丁目标和默认测试依赖。L-03 有两个能复现的准备失败，T-01 是进入日常构建的原型。照片、录音、性能记录和已定版的补丁具有独立的历史证据用途。 |

以下建议与工作量属于推断。仓内引用数、行数、字段、补丁退出码和注明环境的样本属于本次核查结果。未统计外部模组调用量或玩家使用率。

## 分项记录

每项沿用决策表编号。下列收益、行数和工作量是采纳建议后的估计。专用服计时方法和原始样本另列在附录。[复查与测量方法](复查.md)

### 没有引用的内容

<a id="u-01"></a>

#### U-01 四向推力块的喷口数量常量

- **位置**　[RcsQuadBlock.NOZZLE_COUNT](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/part/RcsQuadBlock.java#L14) · [PartRcsThruster.bake](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/part/PartRcsThruster.java#L58)
- **现状**　四向块由 #196 引入。组装时遍历六个方向，跳过安装轴两端，实际产生四个喷口。
- **问题**　`NOZZLE_COUNT = 4` 仅有声明，主代码、测试和原型中读取数均为 0。
- **建议**　删除这一行。已有朝东安装的算例直接断言四个喷口的位置与方向。
- **影响**　玩家、存档、网络、注册 ID 和数据映射均无变化。符合四向块约束。手册和 Wiki 无需修改。
- **收益和工作量**　删 1 行，小。

<a id="u-02"></a>

#### U-02 装配结果的空常量

- **位置**　[HullAssembly.AttachedParts](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/HullAssembly.java#L221) · [返回装配结果](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/HullAssembly.java#L419)
- **现状**　装配台船体编辑 #481 增加 `AttachedParts`，把设计和接触点一起返回。
- **问题**　静态字段 `AttachedParts.EMPTY` 的读取数为 0。实际返回处直接构造本次的结果。
- **建议**　删除静态字段，保留记录类型及实际构造点。
- **影响**　玩家、存档、网络和注册 ID 无变化。包依赖和装配规则照常，手册和 Wiki 无需修改。
- **收益和工作量**　删 1 行及可选的空记录体，小。

<a id="u-03"></a>

#### U-03 地图旧摘要、页码和标记文本

- **位置**　[英文词条](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/resources/assets/blockspaceprogram/lang/en_us.json#L827) · [简中](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/resources/assets/blockspaceprogram/lang/zh_cn.json#L827) · [繁中](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/resources/assets/blockspaceprogram/lang/zh_tw.json#L457) · [轨道地图](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/client/OrbitalMapScene.java)
- **现状**　`map.blockspaceprogram.node` 来自早期地图 #15，`node_count` 来自多节点规划 #305，`node_marker` 来自三维地图 #304。#387 换成带编号的节点行和标记。
- **问题**　三键各剩 3 处语言定义。#387 的差异同时显示删除了旧的条件摘要、页码和标记调用。`EngineControlScreen.text("node", ...)` 使用飞船面板的命名空间。当前地图调用使用 `node_row`、`node_row_elapsed` 和 `node_numbered_marker`。
- **建议**　从三个语言文件同步删除这三个地图键。
- **影响**　当前游戏文本、存档、协议和注册 ID 无变化。直接引用旧翻译键的外部脚本须改用新键。遵守多语言约束，手册和 Wiki 无需修改。
- **收益和工作量**　删 9 行，小。

<a id="u-04"></a>

#### U-04 方块发动机材质库的局部未用项

- **位置**　[方块材质库](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/resources/assets/blockspaceprogram/models/block/engine_bells/engine_bells.mtl) · [成品零件材质库](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/resources/assets/blockspaceprogram/models/part/engine_bells/engine_bells.mtl) · [生成器](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/models/engine_bells/generate.py#L555)
- **现状**　成品发动机 #302 和拼装喷口 #303 共用一份生成器。它把同一份 18 项材质表写到两个 OBJ 目录。
- **问题**　按 `mtllib` 解析每个 OBJ 的 `usemtl`，方块一侧实际用 6 项，其余 12 项列在附录。成品一侧 18 项都有引用，两份 MTL 文件逐字节相同。
- **建议**　保留同源生成。给方块单独维护过滤表的价值很低。
- **影响**　外观、材质路径、存档、协议和注册 ID 无变化。符合美术源文件与运行时产物同存的约束，手册和 Wiki 无需修改。
- **收益和工作量**　0 行改动，小。单独过滤至多省 12 组两行声明和空行。

### 已删除或已替换功能的残留

<a id="l-01"></a>

#### L-01 发布指南仍介绍玩家烘焙

- **位置**　[发布指南](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/docs/release.md#L7) · [BlockPartProperties](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/part/BlockPartProperties.java#L15) · [船体编码测试](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/test/java/io/github/jxt159753/blockspaceprogram/assembly/HullRegionTest.java#L54)
- **现状**　Modrinth 页面 #169 沿用早期玩家烘焙流程。#480 改为模板零件和方块船体。发布文案还指示维护者填写 `bake structures into parts`。
- **问题**　同类残留包括方块属性类注释中的 `part baking`，以及用 `BakingRange` 描述船体尺寸的测试名。发布人员照抄时会向新玩家介绍已移除的操作。
- **建议**　把发布说明改为用方块与模板零件装配。注释改称船体汇总，测试名直接写超过原 9 格范围。保留带固定旧提交链接的历史基准和模型烘焙术语。
- **影响**　修订 `docs/release.md`。未在现行玩家 Wiki 查到同类操作。符合 #480，玩家玩法、存档、协议和注册 ID 无变化。
- **收益和工作量**　更新约 3 行，小。对尚在线上的商店文案未作验证。

<a id="l-02"></a>

#### L-02 旧大型发动机的可编辑模型

- **位置**　[旧 Blockbench 文件](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/models/large_engine.bbmodel) · [模板](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/resources/data/blockspaceprogram/part_template/large_engine.json#L70) · [现行模型](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/resources/assets/blockspaceprogram/models/part/large_engine.json) · [生成脚本](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/models/engine_bells/generate.py#L566)
- **现状**　成品模板 #132 带来 10 个长方体的 `large_engine.bbmodel`。#302 将大型发动机换为由脚本生成的四喷管 OBJ。
- **问题**　模板指向 `part/large_engine`，模型 JSON 指向 `engine_bells/large_engine.obj`。生成器直接构造新几何。编辑旧 BBModel 无法更新现行资产。
- **建议**　从现行模型源目录移出旧文件，用 Git 中 #132 的版本作为历史来源。保留新模型生成器和运行时资源。
- **影响**　美术作者少维护一份误导性的源文件。游戏外观、资源 ID、存档及网络无变化。满足美术源文件约束。`docs/engines.md` 指向现行格式，Wiki 无需修改。
- **收益和工作量**　移出 1 个物理行、7,766 字节，小。

<a id="l-03"></a>

#### L-03 主构建仍公开两个已失配的补丁入口

- **位置**　[根脚本](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/build.gradle#L171) · [RCS 准备任务](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/experiments/rcs-allocation/rcs-allocation.gradle#L38) · [对接准备任务](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/experiments/docking-capacity/docking-capacity.gradle#L36)
- **现状**　RCS 原型 #138、对接容量原型 #140 均把当前 `src/main/java` 复制到输出目录，再用 Git 应用历史补丁。
- **问题**　基线实跑两个 `prepare…Sources` 任务均退出 1。前者首先在 `ShipFlightControl.java:12` 匹配失败，后者在 `ShipDesign.java:17` 失败。默认构建通过。另用 `git apply --check` 复核，原型提交 `53ddbb64` 和 `584ae48b` 均返回 0。
- **建议**　在两份原型 README 固定同时包含原型与匹配源码的提交，并把复测入口指向该版本。维护者可从当前根脚本去掉这两个开关。旧补丁和测量资料仍可查阅。
- **影响**　影响开发者启动原型的命令。符合保留原型说明和 Gradle 脚本的约定。游戏、存档、协议、注册 ID、玩家手册及 Wiki 无变化。
- **收益和工作量**　根脚本可少两段共约 8 行。各补 1 条历史复测命令，小。

### 旧存档和旧协议

<a id="c-01"></a>

#### C-01 缺少星系字段的存档会被自动改写

- **位置**　[OrbitalSavedData.get](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/orbit/OrbitalSavedData.java#L65) · [load 与 save](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/orbit/OrbitalSavedData.java#L370) · [StarSystem.LEGACY](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/orbit/StarSystem.java#L14) · [旧档测试](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/test/java/io/github/jxt159753/blockspaceprogram/orbit/OrbitalSavedDataTest.java#L73)
- **现状**　#53 引入按种子生成月轨。已初始化但没有轨道文件的世界取 M3。已有轨道文件缺 `star_system` 时也取 M3，再 `setDirty()` 写回 360 km 圆轨道。
- **问题**　两条分支处理不同情况。后者是有明确写回的旧档迁移。前者也覆盖首次给已有世界安装模组，合并处理会影响新装用户。客户端等待同步时同样用到默认系统。
- **建议**　按 `AGENTS.md` 的正式版前策略，先决定缺少 `star_system` 的轨道记录是否继续支持。若停止迁移，告警并安全丢弃不可解释的旧记录，避免用新参考系直接解释旧船。单独保留或定义已有世界首次安装的规则。
- **影响**　旧档可能失去原月轨或对应飞船，须由维护者决定。当前字段、注册 ID 和网络可保留。同步修改 `docs/orbit.md`、`docs/sky.md`，复核 Wiki「前往卫星」。旧档重启后的表现尚未验证。
- **收益和工作量**　可少约 4–10 行迁移分支及一组旧档期望。涉及旧世界，中。

<a id="c-02"></a>

#### C-02 旧外壳缺字段时重建质量和外形

- **位置**　[RevolvedShell 解码](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/part/RevolvedShell.java#L25) · [RevolvedProfile 控制环](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/part/RevolvedProfile.java#L123) · [旧罩头算例](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/test/java/io/github/jxt159753/blockspaceprogram/part/RevolvedShellTest.java#L43)
- **现状**　#290 引入外壳和质量数据。当前编码总写 `mass`，解码缺值却按内置默认材料重新计算。#415 还为早期包络整流罩保留尖拱罩头和原直线放大段。
- **问题**　新存档已保存组装质量。旧存档的材料如果来自整合包，内置材料也无法还原原质量。一个旧罩头测试专门约束从高度为零的控制环恢复旧曲线。
- **建议**　先把 `mass` 定为必填，沿用无效外壳的告警和丢弃流程。是否同时停止读取旧罩头单独决定。罩壳的合法样式、可选颜色与当前控制环仍按种类处理。
- **影响**　旧蓝图或旧船可能少一个外壳节点。须核对节点映射和重启，尚未验证。涉及正式版前存档策略。网络传输维持当前写出的字段，无注册 ID 改名。同步核对 `docs/vab.md` 及 Wiki「整流罩底座」。
- **收益和工作量**　只收紧质量可少约 5–9 行。旧罩头收益另计，中。

<a id="c-03"></a>

#### C-03 停帧交接与可选载荷是明确允许的回退

- **位置**　[交接发送](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/AssemblyNetworking.java#L382) · [无实时状态的发送点](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/SableShipFlight.java#L933) · [天空外观](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/sky/SkyNetworking.java#L47) · [颜色图协商](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/sky/surfacemap/SurfaceMapNetworking.java#L19) · [项目约束](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/AGENTS.md#L217)
- **现状**　#179、#326 保留 `flight_handoff` 与 `flight_handoff_live`。#102 的外观与颜色图通道采用可选协商。星系快照另有月轨与旧客户端是否匹配的登录检查（#53）。
- **问题**　生产 Java 源中检出 39 处 `.optional()` 和 52 处 `NetworkRegistry.hasChannel(` 所在行。数量不等于旧协议数。发送交接时既检查通道也检查实时状态。当前程序也可能传入空状态。
- **建议**　保留。若决定统一最低协议版本，删除明确要求的回退前标记**需修改约束**。逐通道处理，不能用一个批量替换代替能力协商。
- **影响**　删除会影响混合版本连接、交接画面和颜色图。涉及网络协议，复核 `docs/flight.md`、`docs/sky.md`、Wiki「第一次入轨」「服务器与多人」。存档与注册 ID 可独立维持。跨版本联机尚未验证。
- **收益和工作量**　本轮建议删 0 行。单是 `HandoffTransition` 有 299 行，含仍在使用的行为，不能全算作收益。更改协议工作量大。

### 重复实现

<a id="d-01"></a>

#### D-01 合并实体和轨道快照的对接状态解码

- **位置**　[实体读档](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/AssembledShipEntity.java#L1435) · [快照读档](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/AssembledShipEntity.java#L308) · [轨道推进调用](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/OrbitalShipPropulsion.java#L91)
- **现状**　#156 的实体读档与 #440、#493 的快照读取都解析 `ShipDockingState.Serialization.CODEC`，并在需要时按 `SourceNodes` 重排。
- **问题**　两个入口分别调用 `result()` 和 `resultOrPartial(...)`。当 Codec 返回带部分值的错误时，两者允许的结果不同。实体还会清理持久标签。正常存档共享的是编码格式，异常输入已产生两套规则。
- **建议**　提取对单个标签的解码和索引映射。让调用方继续负责取标签、日志上下文、持久数据清理及同步副作用。为同一部分错误输入对照两入口。
- **影响**　健康存档和协议格式、注册 ID 均可保留。异常对接记录应按项目约束告警并丢弃。是否能用真实坏档构造部分值尚未验证。实现时复核 `docs/flight.md` 和 Wiki「对接与空间站」的容错说明。
- **收益和工作量**　预计少 7–12 行，消除一处存档政策分歧，中。

<a id="d-02"></a>

#### D-02 一次区块加载分别查找两类隐藏方块

- **位置**　[ConnectedHullBlock.chunkLoaded](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/part/ConnectedHullBlock.java#L90) · [NoseConeBlock.chunkLoaded](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/part/NoseConeBlock.java#L62) · [Sable 查找器](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/SableHullInteractions.java#L48)
- **现状**　光滑储箱 #362 和鼻锥 #373 都需把子层级以外的隐藏方块恢复。各自监听服务端区块加载并调用 `chunk.findBlocks`，随后排到下一刻恢复。
- **问题**　同一加载事件进入两条查找路径，相同的 Sable 判定注册两次。两类方块的可见状态表示不同，但调度条件相同。区块查找会先看调色板，实际耗时尚未验证。
- **建议**　用一个区块监听器检查两种隐藏状态并调度方块自己的 tick。保留储箱形态枚举和鼻锥布尔属性各自的恢复方法。
- **影响**　玩家继续在原处看到恢复后的外壳。存档属性、网络、注册 ID 和可选 Sable 隔离均可保持。`docs/vab.md` 和 Wiki「燃料储箱」「鼻锥」的现行用法适用。
- **收益和工作量**　每次区块加载少一次 `findBlocks` 入口，预计少 10–20 行，中。

<a id="d-03"></a>

#### D-03 网页和游戏的开普勒传播各有一份实现

- **位置**　[OrbitElements.stateAt](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/orbit/OrbitElements.java#L139) · [网页 kepler.mjs](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/resources/assets/blockspaceprogram/web_preview/kepler.mjs#L32) · [共享夹具](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/test/resources/orbit/kepler-position-cases.json)
- **现状**　#43 的独立网页预览要在浏览器的时间轴上求位置。游戏和网页都实现圆锥分类、近抛物线处理和异常角求解。
- **问题**　`kepler.mjs` 共 92 行。两端须同时维护数值分支，但已经使用同一组 8 个轨道夹具，容差 1 cm。本次 Java 与 Node 校验均通过。
- **建议**　保留两端实现及共享夹具。后续改公式时先给同一个 JSON 增加回归输入。用服务端逐帧传点会增加带宽并改变浏览器按自己的时间轴预览的行为。
- **影响**　网页和飞行都维持当前行为。符合 `webpreview` 独立包约束，存档、协议及注册 ID 无变化。参考文档 `docs/web-orbit-preview.md` 和玩家 Wiki 无需更新。
- **收益和工作量**　建议删 0 行。若强行跨语言共享实现，涉及两个运行环境，工作量中。

### 精度与耗时

<a id="p-01"></a>

#### P-01 降低地图最近接近预览的粗搜索密度

- **位置**　[OrbitalApproach.closestTime](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/orbit/OrbitalApproach.java#L11) · [地图预测调用](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/orbit/OrbitalMapForecast.java#L294) · [界面刷新条件](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/client/OrbitalMapScreen.java#L390)
- **现状**　三维地图 #304 先沿每段重叠的轨迹采 720 步，再对局部最小值细化。正常 1 倍下按 1 轨道秒或数据变化刷新。接触、换轨和服务端相遇预测另有调用。
- **问题**　专用服内用实际两条圆锥轨道的同一目标函数对照。720 和 180 步各 32 个计时样本，中位数分别 0.475 与 0.174 ms。最近时刻最大差 0.000863 s，距离最大差小于 0.000001 m。玩家查看无接触预览时，这个样本的读数差很小。
- **建议**　优先在普通、单段、无表面接触的地图预览试用 180 步。擦边接触、高偏心率、多局部最小值和 SOI 拼接需单列回归，通过后再扩大范围。保留接触探测和时间加速停表的精度。
- **影响**　影响地图估算标记。若漏掉局部极小值，玩家可能看到错误交会机会。极端轨道及客户端整帧影响尚未验证。无存档、协议或注册变化。实现时复核 `docs/orbit.md` 和 Wiki「轨道地图与机动」。
- **收益和工作量**　本机该场景每次搜索约省 0.300 ms（63%），按实际轨迹段数和刷新次数计算，工作量中。[原始样本](orbit-samples.csv)

<a id="p-02"></a>

#### P-02 RCS 迭代上限存在布局相关的出力与耗油权衡

- **位置**　[分配器上限](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/RcsAllocator.java#L13) · [收敛退出](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/RcsAllocator.java#L193) · [按游戏刻复用结果](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/ShipFlightState.java#L828) · [分配原型](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/experiments/rcs-allocation/README.md)
- **现状**　#138 验证有界分配，#154 落地。每次 `solve` 最多 384 轮，允许提前收敛，也有直接返回路径。飞行按游戏刻复用开度。
- **问题**　专用服内只改临时对照副本的迭代上限。8 喷口对称布局下，384/96 两档中位数 0.135/0.138 ms，出力和耗油相同。32 喷口偏置布局下为 1.175/0.309 ms，合力差 0.0099 N，扭矩差小于样本输出精度，耗油从 1.659916 增到 1.680147 kg/s（约 1.22%）。每档每布局 32 个样本。
- **建议**　保留全局上限和提前收敛。若要按布局降档，先给不可达指令、损坏喷口、可用轮扭矩与燃料消耗规定误差上限。
- **影响**　直接采用 96 步可能缩短燃料续航。整船飞行和对接体验尚未验证。算法要遵守同一个有界分配器的约束。存档、协议和注册 ID 无变化。复核 `docs/flight.md` 及 Wiki「四向 RCS 推力块」。
- **收益和工作量**　32 喷口本次每调用约省 0.866 ms，8 喷口没测出收益。建议暂不删行，扩大工况验证的工作量中。[原始样本](rcs-samples.csv)

### 抽象层次

<a id="a-01"></a>

#### A-01 仅供测试使用的霍曼转移重载

- **位置**　[四参数与五参数 hohmann](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/orbit/OrbitalPlanner.java#L100) · [玩家入口](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/client/OrbitalMapScreen.java#L629) · [规划测试](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/test/java/io/github/jxt159753/blockspaceprogram/orbit/OrbitalPlannerTest.java#L22)
- **现状**　#421 将规划最早点火时刻作为参数。原四参数方法仍是 `public`，方法体只将 `now + NODE_LEAD_SECONDS` 转发给五参数版本。
- **问题**　按重载签名计数，四参数在主代码中 0 处、测试中 4 处调用，原型也没有调用。实际界面传入已算出的 `earliest`。四参数调用本身没有要隔离的可选依赖。
- **建议**　让测试显式传入所需提前量，或用测试私有的构造方法。对照脚本和附属文档后可收窄生产入口。
- **影响**　玩家、存档、协议及注册 ID 无变化。外部 Java 附属若直接调用这个公开重载，需要调整。查询过仓内文档，仓外调用尚未验证。`docs/orbit.md` 和 Wiki 用法无需改。
- **收益和工作量**　生产少约 4 行，测试调整 4 处，小。

### 配置与数据包字段

<a id="g-01"></a>

#### G-01 包络整流罩材料文件声明了无效的阻力旋钮

- **位置**　[内置材料](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/resources/data/blockspaceprogram/shell_material/fairing.json) · [EnvelopeFairings](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/EnvelopeFairings.java#L145) · [RevolvedShell.fairing](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/part/RevolvedShell.java#L85) · [实际数据包字段](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/docs/vab.md#L206)
- **现状**　包络整流罩 #292 使用材料数据。#415 将罩头阻力交给当前 `nose_cone_style`。内置 `shell_material/fairing.json` 仍有 `drag_coefficient: 1`。
- **问题**　通用 Codec 能读这个键。组装实际传的是 `values.dragCoefficient()`，构造器从材料读取质量和耐热，两个阻力值同时出现容易让作者改错文件。
- **建议**　从内置 `fairing.json` 去掉这一项，保留其他壳体共用的材料 Codec。手册中指向样式文件的说明已经正确。
- **影响**　新旧飞船数值、存档、协议和注册 ID 无变化。整合包调罩头阻力应改样式。符合外壳与数据驱动约束，Wiki「整流罩底座」无需调整数值。
- **收益和工作量**　删 1 行数据，小。

<a id="g-02"></a>

#### G-02 镜头震动强度零和关闭开关的效果相同

- **位置**　[ShipClientConfig](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/client/ShipClientConfig.java#L18) · [ShipCameraShake.enabled](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/client/ShipCameraShake.java#L168) · [项目约束](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/AGENTS.md#L186)
- **现状**　#188 提供 `shake_enabled` 和 0–2 的 `shake_strength`，默认分别为开启和 1。
- **问题**　采样入口同时要求开关开启和强度大于零。两个值都能停用震动，但独立开关能记住偏好的非零强度。
- **建议**　保留两项。若只留强度，须先确认习惯临时关闭震动的玩家能接受重新输入数值，并标记**需修改约束**。
- **影响**　合并会改变客户端 TOML 配置与玩家操作，对存档、网络和注册 ID 无影响。采纳合并时更新 `docs/flight.md` 及 Wiki「驾驶飞船」。使用偏好尚未验证。
- **收益和工作量**　保留为 0 行。合并约省 3–5 行，小。

### 功能的维护成本

<a id="f-01"></a>

#### F-01 内置基准场景给普通飞船增加特殊处理

- **位置**　[基准命令](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/orbit/BenchmarkCommands.java#L42) · [飞船实体](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/assembly/AssembledShipEntity.java#L168) · [专用组件](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/BlockSpaceProgram.java#L251) · [复测规程](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/docs/benchmark.md)
- **现状**　#68 加入 `/bsp_bench`，在渲染、地面、漂浮场景采样。压测布局可用 50 个模板零件，普通单次装配上限是 36。
- **问题**　6 个 `Benchmark*` 文件共 1,089 行。此外 12 个普通 Java 文件有 64 行显式提及 benchmark，涉及存盘、乘坐、移除、时间加速、CC 和网页快照。计数是维护触点，不等于可删行数。
- **建议**　保留服主可用的压测场景和特殊实体保护。若维护者今后只需开发环境的重放，再单独评估移到实验源集，并验证发布构建仍能复现性能回归。
- **影响**　迁出会影响运维命令、`benchmark_layout` 注册组件及基准网络载荷。基准实体本来不进普通存档。没有玩家使用频率数据。变更时需更新 `docs/benchmark.md`、`docs/commands.md`，复核 Wiki「服务器与多人」。
- **收益和工作量**　建议删 0 行。迁出涉及 18 个直接相关文件及基准对照的复验，工作量大。

<a id="f-02"></a>

#### F-02 换维度时捕获了两套互斥显示的仪表

- **位置**　[交接快照](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/client/LiveShipHandoff.java#L127) · [两层 HUD 的显示条件](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/client/ShipFlightClient.java#L320) · [客户端选项](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/client/ShipClientConfig.java#L27)
- **现状**　#326 在载人交接时保存飞行读数。#463 加入新仪表，同时保留玩家可选的中央文字 HUD。
- **问题**　有座位的交接无条件抓取 `FlightInstrumentSnapshot` 和 `ShipFlightClient.Hud` 两套数据。正常显示按同一个布尔值只走其一。3 个客户端文件直接处理这项选择，其中 `ShipFlightClient.renderHud` 有 16 行，`LiveShipHandoff.legacyHud` 有 8 行。
- **建议**　在交接开始时按当前设置捕获对应数据，并在本次交接期间沿用该选择。保留两个显示入口，避免让读数在设置切换时出现空帧。
- **影响**　两种显示继续满足 #463。玩家在交接中改设置时可延至交接结束生效。客户端画面尚未验证。无存档、网络或注册变化。复核 `docs/flight.md` 与 Wiki「驾驶飞船」。
- **收益和工作量**　每名有座乘员每次实时交接少一次 HUD 快照构造。预计净行数约持平，中。

### 测试覆盖

<a id="t-01"></a>

#### T-01 默认测试编译了未采用的纯电推进选项

- **位置**　[默认构建分支](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/build.gradle#L179) · [PropellantBurnTest](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/test/java/io/github/jxt159753/blockspaceprogram/experiment/propellant/PropellantBurnTest.java#L15) · [正式推进测试](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/test/java/io/github/jxt159753/blockspaceprogram/assembly/VacuumPropulsionTest.java#L30)
- **现状**　#116 比较耗油加耗电的 A 方案和只用电的 B 方案。默认测试的两例都传 `electricUsesFuel=false`，引用原型目录中的 `PropellantBurn.java`。正式实现和 `VacuumPropulsionTest` 使用 A。
- **问题**　关闭原型开关时，根脚本仍把一个实验 Java 文件加入 `compileTestJava`。即使两例都通过，也无法发现正式电推进耗油回归。
- **建议**　将两例随 `-PpropellantElectric` 执行，保留实验 README 中 B 的比较数据和复测命令。默认构建只跑正式推进验收。
- **影响**　玩家、存档、网络和注册 ID 无变化。遵守原型留存约束，更新实验 README 中“两组随默认构建执行”的说明。玩家手册和 Wiki 无需修改。
- **收益和工作量**　默认少编译 1 个实验类、少跑 2 例，根脚本可少约 3–4 行，小。

<a id="t-02"></a>

#### T-02 机动测试仍验证旧的标量剩余速度方法

- **位置**　[旧方法与现行方法](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/orbit/OrbitalMapForecast.java#L318) · [真实调用](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/main/java/io/github/jxt159753/blockspaceprogram/client/ClientManeuver.java#L169) · [两个测试](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/src/test/java/io/github/jxt159753/blockspaceprogram/orbit/OrbitalMapForecastTest.java#L18)
- **现状**　#306 的 `Execution.remainingDeltaV` 只取相对速度差的模。#420 改为 `remainingVelocity`，按实际位置修正有限时长点火的能量。
- **问题**　旧方法的 5 个调用点全在同一测试文件，生产和实验均为 0。两个算例虽有价值，其 5 处断言走不到实际制导入口。`ManeuverBudget.remainingDeltaV()` 是另一个类型的方法。
- **建议**　保留顺行和点火后传播两组工况，改从实际 `Motion`、引力参数和 `remainingVelocity` 断言大小及方向。现有位置偏差测试继续单测修正项。然后删除旧方法。
- **影响**　提高与玩家制导的关联度。存档、协议、注册 ID 和玩法无变化。方法是公开 Java 成员，仓外附属使用尚未验证。手册和 Wiki 无需修改。
- **收益和工作量**　生产删 3 行，替换 5 处测试调用，小。

## 验证记录

- 固定基线上的 `./gradlew build` 通过，122 个 JUnit 套件共 546 项测试，失败、错误、跳过均为 0。`node --test src/test/js/kepler.test.mjs` 的 8 个网页传播算例通过。
- `python3 .github/scripts/check-wiki-links.py` 通过，检查 51 个 Markdown 文件及 33 项物品索引。
- Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6 专用服实际启动，两个取样任务均正常停服。P-01 和 P-02 测的是服务器进程中的函数调用。客户端帧耗时、整船节拍和玩家使用率尚未验证。[场景与样本](复查.md#timings)
