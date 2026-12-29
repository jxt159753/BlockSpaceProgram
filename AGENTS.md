# BlockSpaceProgram 项目要求

本文件是所有参与者共同遵守的项目要求，包括 Codex、Claude 和其他编程助手。Claude 另读 `CLAUDE.md` 中的补充说明。

## 项目定位

BlockSpaceProgram 是 [BlockSpaceProgram 整合包](https://github.com/jxt159753/BlockSpaceProgram-Modpack)的自制模组，整合包受《坎巴拉太空计划》启发。工业、物理、任务和地形优先交给整合包里的现有模组，本模组只补齐它们覆盖不到的部分：方块造船、飞船装配与飞行、轨道层、再入和天空渲染。 [路线图 #24](https://github.com/jxt159753/BlockSpaceProgram/issues/24)

- 目标环境为 Minecraft 1.21.1、NeoForge 21.1.267、Java 21，构建用 ModDevGradle。
- Sable 2.0.6 负责近地刚体物理。客户端和专用服都通过 NeoForge Jar-in-Jar 加载随本模组分发的原版 Sable。
- 科技树、合同和任务在整合包仓库用 KubeJS 和任务模组编写。任务模组由 jxt159753/BlockSpaceProgram-Modpack#8 决定。本模组只提供事件和数据接口。
- 做新功能前先确认现有模组能否覆盖。能覆盖的交给整合包，不在本模组里重写。
- 许可证为 PolyForm Perimeter 1.0.1。0.2.0 及更早的版本按 MIT 发布。

## 分工

| 角色 | 负责 | 不做 |
| --- | --- | --- |
| Claude | 写 issue 和设计决策，设计架构，维护路线图、本文件和架构文档，按需审查 PR | 默认不写 `src/` 下的实现代码 |
| Codex | 按 issue 编写代码、测试、原型和玩家文档，提交 PR | 不自行决定 issue 未覆盖的架构问题 |
| 维护者 | 拍板设计决策，合并 PR | |

一般流程：issue → `codex/issue-<编号>-<英文短名>` 分支 → PR → 维护者合并。带 `设计决策` 标签的 issue 先由 Codex 做原型验证，维护者拍板后把结论写进 issue 的「决定」一节。

## 按任务查阅架构

动手前读 issue 的任务、验收项和已有决定，再按下表读相关文档。跨领域改动要核对每个受影响的领域。包依赖、存档兼容、多语言和资源许可等通用要求见本文的[架构约束](#架构约束)。

| 改动范围 | 必读文档 |
| --- | --- |
| 船体、零件图、外壳、对接、扳手、蓝图、装配台、关节 | [飞船数据与装配](docs/architecture/assembly.md) |
| 发动机、燃料、RCS、反作用轮、发电与充电 | [推进与电力](docs/architecture/propulsion.md) |
| 驾驶、遥控、仪表、镜头、舱外活动、气动、再入与回收 | [飞行](docs/architecture/flight.md) |
| 天体定义、地图、轨道传播、机动、时间加速与维度交接 | [轨道](docs/architecture/orbit.md) |
| 世界外壳、飞行特效、音效、天空、天气与光影兼容 | [渲染与音效](docs/architecture/rendering.md) |

阅读专题文档时，先核对相关功能的实现状态。

- 未特别标注的条目按**已实现**处理。修改前对照当前代码和测试，保留既有约束。
- 标为**已决定，待实现**的条目记录对应 issue 的目标。不要假定相关类、配置或接口已经存在。实现时在同一 PR 中更新对应条目的状态。
- 标为**待决策**的事项只引用设计决策 issue。由维护者拍板后再写入结论。

## 开发规范

### 分支与提交

- 从最新的 `main` 拉出 `codex/issue-<编号>-<英文短名>` 分支，一个 issue 对应一个分支和一个 PR。
- 带 `0.5.0` 标签的 issue 改从最新的 `dev/0.5.0` 拉分支，PR 也以 `dev/0.5.0` 为目标。
- 提交信息和 PR 标题用中文，以动词开头概括改动，例如「实现飞船分级分离与残骸管理」。
- 不提交 `runs/`、`build/` 和 `.claude/settings.local.json`。

### 实现范围

- 只做 issue 中列出的任务，不顺手重构无关代码。
- issue 没写清的小细节，选最简单的方案，并在 PR 的「改动」中写明。
- 维护者已在 issue 的「决定」或「任务」中明确批准的变更，按结论实施。若需新增包或依赖、改动存档或网络格式、违反包依赖方向，或修改其他 issue 依赖的接口，先核对批准范围。超出范围的部分先在 issue 中留言，确认后再实现。

### 代码

- 代码、注释和配置项说明用英文。
- 玩家可见的文字遵守[多语言要求](#多语言)。

### 验证

CI 在每次推送时运行以下三项检查，均须通过。在仓库根目录运行，Windows 用 `.\gradlew.bat` 替换 `./gradlew`。 [构建工作流](.github/workflows/build.yml)

```sh
python3 .github/scripts/check-wiki-links.py
./gradlew build --no-daemon
node --test src/test/js/kepler.test.mjs
```

按改动范围验证。涉及多项时逐项核对，在 PR 中分别写明实测结果和未测原因。

| 改动 | 验证 |
| --- | --- |
| 纯文档 | 核对内容、相对链接和锚点。改动 Wiki 时运行链接检查。改动本文件时用 `wc -c AGENTS.md` 检查字节数 |
| 纯计算 | 在 `src/test` 对应包中补 JUnit 4 测试，运行 Gradle 构建 |
| 网页轨道预览 | 运行上面的 Node.js 轨道传播测试 |
| 游戏内行为、网络或存档 | 在专用服实测，涉及网络时核对客户端与服务端，涉及存档时完整重启服务器后再核对 |
| Sable 联动 | 在专用服的 `mods/` 中只放本模组的发行 JAR，确认内置的 Sable 及其依赖正常加载，复测受影响的飞行功能 |
| 客户端画面 | 进游戏检查相关场景和受影响的渲染组合。只通过编译时标注「待复测」 |

记录实际测试版本。目标环境为 Minecraft 1.21.1、NeoForge 21.1.267，涉及 Sable 时用 2.0.6，涉及 Create 机构时加装 Create 6.0.10。

- 脚本在后台启动的验证客户端不抓鼠标，以免把维护者的鼠标限制在窗口里或移到窗口中央。探针模组用客户端 mixin 在 `MouseHandler#grabMouse` 开头取消调用，由 JVM 参数 `-Dbspqa.noMouseGrab=true` 开关，启动脚本默认传入。视角用 `setYRot` 和 `setXRot` 设定。不要改用 `releaseMouse()`，它会先把鼠标移到窗口中央。需要手动操作时，启动时去掉这个参数。这个 mixin 只放在 `runs/` 下的探针里，不进 `src/`。

### PR 与 issue 更新

PR 正文使用以下结构：

```markdown
Closes #<编号>

## 改动

- 玩家可见的行为和主要实现方式

## 验收

- [x] 逐条照抄 issue 的验收项，写明实测结果和数值
- [ ] 未完成或未实测的项保持未勾选，并说明原因

## 验证

- 实测环境、场景和构建结果
```

- 创建 PR 后，在关联 issue 中勾选已完成的任务和已实测通过的验收项。追加或更新「验收记录」，写明实测环境、结果和 PR 链接。没有关联 issue 时省略 `Closes` 行和回填步骤。
- 不要自己合并 PR，由维护者合并。

### 原型

- 设计决策所需的原型放在 `experiments/<名称>/` 中，包含 `README.md` 和一个 Gradle 脚本，在 `build.gradle` 中用 Gradle 属性开关，参考 `physicsDrop`。 [Gradle 脚本](experiments/physics-drop/physics-drop.gradle) · [复测说明](experiments/physics-drop/README.md)
- 原型的 README 写明实测环境、各验证项的观测结果和复测步骤。
- 默认构建不编译、不运行原型的代码和测试。原型的测试只在打开对应的 Gradle 属性时运行（#511）。
- 用补丁修改正式代码的原型，补丁与 `main` 失配后，从 `build.gradle` 去掉它的开关。README 开头写明补丁能应用的固定提交和在该提交上的复测命令，补丁和测量记录留在原处（#511）。

### 文档与 Wiki

- `docs/` 是参考手册，写精确规则、公式和数据包字段。新增的文档要在 `README.md` 中加上链接。
- 本文件只保留通用要求和索引。领域规则写入 `docs/architecture/`，保留对应的 issue 编号。Codex 默认最多加载 32 KiB 的项目指令，根文件尽量控制在 25 KiB 以内。 [Codex 项目指令说明](https://developers.openai.com/codex/guides/agents-md/)
- `wiki/` 是玩家 Wiki 的源文件，目前只有简体中文（#249）。合并到 `main` 后，`.github/workflows/wiki.yml` 把它整体发布到 GitHub Wiki。不在网页上编辑 Wiki，网页上的改动会在下次发布时被覆盖。
- 玩家可见的行为变化须在同一个 PR 中更新 `docs/` 和 `wiki/` 中讲到它的页面。Wiki 只写 `main` 已有或在本 PR 一并实现的功能。不照搬 `docs/`，精确规则链接到 `docs/` 的对应小节。写作和截图要求见 #249 的「写作要求」。
- Wiki 页面的文件名用中文页名，空格写成 `-`。页名发布后不再修改。
- 新手手册是 Patchouli 书 `blockspaceprogram:guide`（#571、#595），分为新手训练、航天基础、进阶任务、界面速查和常见问题五类（#595、#596、#597）。训练和任务每步一个操作，写明看到什么算做对、关键读数和必须照做的原因。航天基础先讲现象和做法，公式放在最后。手册中写到的规则和数值，Wiki 中都要有，反过来不要求。手册不给每个方块和物品单独写页面，精确规则也不写进手册，每个条目末尾链接到对应的 Wiki 页或小节。`book.json` 放在 `data/`，正文按语言放在 `assets/blockspaceprogram/patchouli_books/guide/<语言>/`，`en_us` 和 `zh_cn` 的条目、页数和页面类型一一对应。合成页引用配方 ID，按键用 `$(k:…)`，不手写配方和按键。改动手册写到的配方、按键、组装或飞行步骤时，在同一个 PR 中更新手册的两种语言。
- 手册和 Wiki 的示意图（#596）为原创，图上只用不随语言变化的符号，例如 Ap、Pe 和箭头，中英文共用同一张图。可编辑的源文件和生成脚本放在仓库根目录的 `guide/diagrams/`，不打进 JAR。生成的 PNG 分别提交到 `assets/blockspaceprogram/textures/gui/guide/` 和 `wiki/images/`，构建不运行脚本。
- 每个方块和物品在 Wiki 上都有一页，列在 `wiki/方块与物品.md` 中（#375）。物品页按现有页面的结构写：开头一两句介绍，接着是信息框，以及「获取」「用法」「相关方块和物品」「延伸阅读」几节。
  - 新增方块或物品时，在同一个 PR 中新增页面并加入索引。删除方块或物品时，一并删除页面。
  - 改动配方或默认数值时，同步更新信息框，以及教程页中写到的同一数值。
  - 「相关方块和物品」是双向的。其他页面正文中，方块和物品名第一次出现时写成链接，例如 `[**燃烧室**](燃烧室)`。
- `.github/scripts/check-wiki-links.py` 在每次推送时运行，不通过时构建失败。它检查页面链接、锚点和图片，还检查三件事：物品模型和零件模板都已列入索引，物品名第一次出现带链接，相关关系是双向的。

## 架构约束

### 包结构与依赖方向

| 包 | 内容 |
| --- | --- |
| `facility` | 设施等级的存储、等级归属的解析、上限配置 |
| `part` | 零件数据、连接接口、零件模板、发动机部件的识别与汇总 |
| `collision` | 零件碰撞体与碰撞格 |
| `assembly` | 装配台、世界内组装、蓝图、飞船实体、飞行、着陆、分级、推进计算 |
| `orbit` | 天体、开普勒传播、轨道存档、机动节点、地图的轨道预测和标记、飞船与轨道层的交接、舱外飞行 |
| `sky` | 天空数据同步，天体颜色图的采样、缓存和发送 |
| `client` | 界面、渲染、按键、客户端状态 |

包之间只允许依赖表中位置更靠前的包。所有包都可以引用主类 `BlockSpaceProgram` 中的注册对象。

- 装配台、发射台和世界内组装都要查设施等级，因此 `facility` 排在最前。`facility` 只提供等级和上限的查询，各处的上限检查写在 `assembly` 中。
- 轨道层执行机动时需要读取飞船的推进数据，因此 `orbit` 位于 `assembly` 之后。
- 客户端代码只放在 `client` 包。其他包中只有注册网络包的 `*Networking` 类可以引用 `client`，引用限于客户端处理入口。
- 轨道力学、Δv 和投影这类纯计算不引用 Minecraft 类型，以便在 `src/test` 中直接写单元测试。

### 与整合包的边界

- 本仓库的开发和验收不依赖整合包。只装本模组就能运行，测试 Create 机构时再加装 Create。验收写在这样的环境里，不写整合包实例。
- issue 的依赖只能从整合包指向本仓库。整合包 issue 可以依赖本仓库的 issue，本仓库的 issue 不依赖整合包 issue。整合包需要新接口时，在本仓库另开 issue。
- 本模组代码引用的内容由本模组自带，例如卫星维度 `blockspaceprogram:moon`、天体参数和零件属性。整合包用同 ID 的数据包或配置覆盖默认值，例如替换卫星地形（jxt159753/BlockSpaceProgram-Modpack#2）。
- 在整合包实例上的复测写在整合包仓库的 issue 里。

### 内置与可选依赖

- Sable 类型只在专门的类中引用，例如 `SableShipFlight`、`SableShipJoints`、`ShipCollisionBody` 和 `SableShipRendering`。Sable 是双端必需依赖。升级时核对再分发许可和通知，保留原始 JAR。用 `git grep -nF dev.ryanhcode.sable -- src/main/java` 核对引用点。
- 注入 Sable 内部类的 mixin 用 `@Pseudo` 按类名指定目标，不引用 Sable 的类。目前只有 `HandoffPlotVisibilityMixin`，在替身期间隐藏真实船体的子层级（#326）。新增这类 mixin 前，先在 issue 中说明为什么不能用 Sable 的公开接口。
- 其他模组的联动放在 `compat/<模组 ID>` 包中，入口用 `isLoaded` 守住，不拆成单独的 JAR。已接入 CC:Tweaked（#42、#44）、Iris（#51、#52）、FTB Teams（#21、#69）、Exotic Worlds（#165）、Distant Horizons（#298、#319）和 AE2（#529）。 [供电接口](docs/architecture/propulsion.md#地面供电与喷气背包充电)
- 包结构表中的包不能引用 `compat`。联动的实现由主类在 `isLoaded` 判断后接入。例如 `facility` 定义解析等级归属的接口，装了 FTB Teams 时，主类把它换成 `compat/ftbteams` 中的实现。
- 母星东西环绕由 Exotic Worlds 实现，本模组不重写地形环绕、实体越缝和原版网络包的改写。`compat/exotic_worlds` 只负责本模组自己的周长、坐标比较和网络包（#165）。
- Distant Horizons 的联动只在客户端生效（#298、#319）。`compileOnly` 引用 DH API 7.2.0（LGPL-3.0-only），API 版本不符时不启用。`client` 包定义远景接口，`compat/distanthorizons` 实现它。DH 的设置只用 API 的临时覆盖值和逐帧事件调整，不写进 DH 的配置文件，也不覆盖会写回配置文件的 `renderingEnabled()`。某一项已被其他模组覆盖时，本模组不动它。
- 新增依赖（包括 `compileOnly`）属于架构决策，须先在 issue 中定下。复制其他模组的源码之前，须确认其许可证允许以 PolyForm Perimeter 1.0.1 再授权，例如 MIT、Apache-2.0 和 BSD，并保留原有的版权和许可证声明。GPL、LGPL 这类著佐权许可的代码不能复制进来。把其他模组打包进本模组的 JAR 之前，须确认其许可证允许再分发，并随 JAR 附上它的许可证。只在编译期引用公开 API 的不受此限，例如 FTB Teams（All Rights Reserved）。
- Patchouli 只通过数据文件接入（#571）。手册定义、自动发书的成就、战利品表和配方都带 `neoforge:conditions` 的 `mod_loaded` 条件。代码不引用 Patchouli 的类，不加 `compileOnly`，也不建 `compat/patchouli` 包。不装 Patchouli 时没有手册，模组照常加载。

### 注册、附属与存档兼容

- 本体内容在 `BlockSpaceProgram.java` 中集中注册。
- 将来可能拆成附属的功能从一开始就使用独立的包和自己的注册类，本体代码不引用它们。目前只有服务器网页轨道预览（#43）。
- 生涯模式的内容写在整合包仓库。本模组只提供设施等级和可配置的上限检查（#21）。等级按 FTB Teams 的队伍记录，没装 FTB Teams 时按玩家记录，由命令设置（#69）。
- 本体通过自定义 NeoForge 事件对外提供接口，例如入轨、着陆、分级分离、SOI 变更（#20）、飞行阶段（#268）、返回母星（#389）、远程驾驶（#414）和删除飞船（#427）。KubeJS 联动和附属都基于这一套事件。
- 1.0.0 正式版发布之前，注册 ID、存档字段、数据组件、`SavedData` 和网络包的格式都可以改名或删除，不做迁移，也不为旧存档保留已删除的内容。维护者于 2026-12-01 确认。
- 读到无法解析的旧数据时，记录警告并丢弃这一项，服务器和客户端都不能崩溃。
- 改名或删除注册 ID 时，在 PR 的「改动」中列出，方便整合包同步修改脚本、任务和数据包。
- 1.0.0 起注册 ID 不再改名。存档格式的变化须能读取旧数据，新字段要有默认值。

### 数据驱动

- 玩家或整合包作者可能要调整的数值放在数据包或配置文件里，不写死在代码中。
- 零件属性用数据映射 `data_maps/block/part_properties.json`，天体参数放在 `data/<命名空间>/ship_flight/<维度路径>.json`，修改后可用 `/reload` 生效。
- 天体外观参数写在 `ship_flight` 文件的 `appearance` 对象中。生物群系的地表颜色用数据映射 `data_maps/worldgen/biome/surface_color.json`。
- 拼装发动机的推力、耗电和比冲档位用数据映射 `data_maps/block/engine_performance.json`，以燃烧室方块为键。成品发动机的模板放在 `data/<命名空间>/part_template/<名称>.json`，配方类型为 `blockspaceprogram:part_template`。
- 降落伞和 RCS 的性能参数分别用数据映射 `data_maps/block/parachute_performance.json` 和 `data_maps/block/rcs_performance.json`，以伞包方块和 RCS 方块为键。四向推力块的参数按单个喷嘴计。
- 着陆支架的行程、接地速度上限、伸出长度、外展角和收放时长用数据映射 `data_maps/block/landing_leg_performance.json`，以支腿方块为键（#266、#297）。
- 太阳能板的功率、翼面长度、收放时长和动压上限用数据映射 `data_maps/block/solar_panel_performance.json`，以太阳能板方块为键（#469）。
- 造船扳手能旋转的方块由方块标签 `#blockspaceprogram:wrench_rotatable` 决定（#360）。扳手只改名为 `facing` 的方向属性和名为 `axis` 的轴属性。
- 光滑外壳的面密度、体密度和耐热温度放在 `data/<命名空间>/shell_material/<种类>.json`，种类为 `interstage`、`fairing`、`tank` 和 `nose_cone`（#290、#359）。级间段和程序化储箱的阻力系数 `drag_coefficient` 也放在这里。程序化储箱的每立方米容量 `fuel_density` 也在 `tank` 中（#293）。
- 鼻锥的样式只有 `ogive`、`cone`、`blunt` 和 `dome` 四种，每种的长径比 `length_ratio` 和阻力系数 `drag_coefficient` 放在 `data/<命名空间>/nose_cone_style/<样式>.json`（#359）。数据包只能调数值，不能新增样式。鼻锥和包络整流罩的阻力系数取样式文件，整流罩取所选罩头的样式（#415），都不取 `shell_material` 中的同名字段（#510）。
- Sable 的维度物理参数放在 `data/<命名空间>/dimension_physics/` 中，例如 `universal_drag`。整合包可用同名数据包覆盖。
- 服务器管理员调整的参数放在 `blockspaceprogram-server.toml`（`ModConfigSpec`）。
- 玩家自己调整的画面和声音参数放在客户端配置 `blockspaceprogram-client.toml`，例如镜头震动（#188）。配置类放在 `client` 包，专用服不加载。

### 多语言

- 玩家可见的文字使用语言键，同时写入 `lang/en_us.json` 和 `lang/zh_cn.json`。`en_us` 是缺键时的回退语言，必须完整。
- 语言键沿用现有格式 `<功能>.blockspaceprogram.<名称>`，例如 `assembly.blockspaceprogram.save`、`flight.blockspaceprogram.status`。注册对象的键由注册 ID 决定，例如 `block.blockspaceprogram.launch_pad`。
- 新增可获取的方块或物品时，随实现一起添加中英文用途说明。用途键用 `tooltip.blockspaceprogram.<注册名>`，用法键用 `tooltip.blockspaceprogram.<注册名>.usage.<序号>`，从 1 开始。
- 服务端发给玩家的文字用 `Component.translatable` 构造，原样发给客户端，由每个客户端按自己的语言显示。包括聊天消息、动作栏、命令反馈，以及物品和实体的自定义名称。
- 不在服务端用 `getString()` 或 `Language.getInstance()` 把要给玩家看的文字解析成字符串。专用服只加载 `en_us`，其他玩家会看到英文。单人游戏里解析出的是房主的语言，所以这类错误在单人游戏里看不出来。
- 数据包中玩家可见的字段用文本组件（`ComponentSerialization.CODEC`），不用纯字符串。本模组自带的数据写成 `{"translate": "<键>", "fallback": "<英文>"}`，键写进语言文件。整合包作者也可以直接写字符串。
- 将来可能拆成附属的功能（目前是 #43），注册对象以外的语言键使用独立的功能前缀，不与本体共用，例如 `web_preview.blockspaceprogram.*`。拆分时把这些键整段移到附属的语言文件，键名不变。

### 美术与音效资源

- 本模组的方块、物品和零件模型使用本模组自带的贴图，不引用原版贴图（#114）。贴图和模型须为原创，或者采用允许以 PolyForm Perimeter 1.0.1 再授权的许可，例如 CC0 和 MIT。不复制原版资源，也不提交在原版贴图上修改出来的图。
- 方块模型默认用 Blockbench 导出的原版 JSON（#113）。必须表达复杂曲面时，可以用 NeoForge 的 OBJ 加载器。使用前复测邻面剔除和 Iris 光影，并在 PR 中记录零件网格的顶点数。光滑外壳的网格在运行时按剖面生成，不用模型文件（#290）。
- 方块模型不超出方块已占用的格子。跨格的外形由多个方块分块拼成，例如喷管段。 [世界外壳与邻接模型](docs/architecture/rendering.md#世界外壳)
- 成品零件的显示模型放在 `assets/<命名空间>/models/part/`。模型 0–16 的坐标按三个轴分别映射到零件包围盒。模板不写 `display_model` 时，用默认模型 `blockspaceprogram:part/generic`（#480）。
- 可编辑的源文件放在仓库根目录的 `models/`，包括 `.bbmodel` 和可编辑的 OBJ，不打进 JAR。运行时用的 JSON、OBJ 和 MTL 放在 `src/main/resources/assets/`。
- 用脚本生成的模型，例如发动机的钟形喷管和圆口（#302、#303），脚本同样放在 `models/`。生成的 OBJ、MTL、模型 JSON 和贴图提交到 `src/main/resources/assets/`。构建不运行脚本，也不依赖 Python。
- 特效粒子使用本模组注册的粒子类型和自带贴图，不复用原版粒子。尾焰贴图放在 `textures/effect/`，粒子贴图放在 `textures/particle/`。
- 音效注册为本模组自己的音效事件，ID 形如 `blockspaceprogram:ship.engine.chemical`（#186）。资源包可以按同名事件替换声音。
- 音效素材须为自制，或者采用 CC0。不引用原版音效事件，也不复制原版的 `.ogg`。
- 运行时的 OGG 放在 `src/main/resources/assets/blockspaceprogram/sounds/`，用单声道，才能按位置衰减。可编辑的源文件和生成脚本放在仓库根目录的 `sounds/`，不打进 JAR。`sounds/README.md` 逐个文件记录来源、作者、许可和处理步骤。

## 写作风格

issue、PR 和文档遵守以下风格。

- 用中文书写。代码标识符、文件路径、命令和 JSON 键用反引号。
- 用短句，一句只说一件事，不写空话和宣传语。
- 写具体的数值、版本和环境，例如「下降速度约 0.83 m/s」「Sable 2.0.6 专用服」。
- 推断和实测分开写，未验证的内容标明「尚未验证」。
- 链接放在段末，多个链接用「 · 」分隔。引用整合包仓库的 issue 写全称，例如 `jxt159753/BlockSpaceProgram-Modpack#3`。
- 引用第三方源码时，链接到固定的提交，不链接分支。
