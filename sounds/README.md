# 飞船音效素材

`source/` 中的 12 段 FLAC 是本项目用 OpenAI Sound 生成的原创音效。没有使用外部录音、音乐或游戏采样。原始 WAV 折合为单声道，调整电平后以 32 kHz、16 位 FLAC 保存。每个文件名对应下表的同名素材，例如 `servo` 对应 `source/servo.flac`。

使用 Python 3 和带 `libvorbis` 的 FFmpeg，在仓库根目录运行 `python3 sounds/generate.py`。脚本从 FLAC 剪辑、滤波和混音，生成 `src/main/resources/assets/blockspaceprogram/sounds/ship/` 下的 17 个 32 kHz 单声道 Ogg Vorbis 文件。构建只打包 OGG。资源包可以沿用原有的声音路径和事件 ID。

## 循环音

脚本用均方根电平平衡持续声。在尾部把结尾与开头做等功率交叉淡化，从原录音连续的位置循环。化学发动机交叠 0.9 秒，再入气流交叠 0.85 秒，其余交叠 0.55 秒。表中的时长为编码前的循环周期。

| 文件 | 来源 | 作者 | 许可 | 处理步骤 |
| --- | --- | --- | --- | --- |
| `joint/motor.ogg` | `servo` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 取减速电机匀速段，保留 80 至 2,400 Hz，循环 5.60 秒。 |
| `engine/chemical.ogg` | `rocket` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 跳过点火和初段冲击，滤掉次声和尖锐高频，循环 5.30 秒。 |
| `engine/electric.ogg` | `ion`、`gas` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 在低沉的涡轮声下混入放慢的喷气声，循环 5.00 秒。 |
| `rcs.ogg` | `gas`、`pack` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 将压缩气流降速到 68%，削弱高频，混入较柔和的调压器气流，循环约 3.94 秒。 |
| `reentry.ogg` | `wind`、`pack` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 取舱壳外的持续风压声，加入很轻的中频气流，循环 6.80 秒。 |
| `jetpack.ogg` | `pack`、`ion` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 调压器气流配稍快的低频涡轮声，循环 5.15 秒。 |

## 单次音效

脚本为每个动作保留自然衰减，在剪切点做短淡化。单次音效按峰值调平。精确剪切时间、变速、频段和电平见 `generate.py`。

| 文件 | 来源 | 作者 | 许可 | 处理步骤 |
| --- | --- | --- | --- | --- |
| `joint/stop.ogg` | `servo` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 截取同一台电机停转时的制动扣合声，稍降速。 |
| `engine/ignite.ogg` | `rocket` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 截取点火时的第一段燃烧冲击，末尾 0.40 秒淡出。 |
| `stage_separate.ogg` | `latches`、`rocket` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 将接头释放声与短促的低频气流对齐。 |
| `parachute_open.ogg` | `cloth` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 保留伞布充气、绷紧和余响，滤掉低频震动。 |
| `dock.ogg` | `latches`、`hatch` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 将金属扣锁降速，混入舱门机构的低频碰合声。 |
| `solar_panel/deploy.ogg` | `panel`、`servo` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 取外展动作，调至 3 秒，电机声在末端锁定前淡出。 |
| `solar_panel/retract.ogg` | `panel`、`servo` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 取回收动作及另一段传动声，调至 3 秒。 |
| `solar_panel/break.ogg` | `fracture`、`latches` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 合并薄板断裂和轻卡扣脱离声，压低高频。 |
| `iris_hatch/open.ogg` | `hatch`、`gas` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 保留解锁声，随后放出一小段渐弱的气流。 |
| `iris_hatch/close.ogg` | `hatch`、`gas` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 先听到短促气流，滑动声以锁扣压紧结束。 |
| `explosion.ogg` | `blast` | BlockSpaceProgram（OpenAI Sound 辅助） | PolyForm Perimeter 1.0.1 | 取单次低沉爆响和自然衰减，尾部 0.45 秒淡出。 |
