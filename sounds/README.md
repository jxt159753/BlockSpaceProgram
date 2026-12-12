# 飞船音效素材

`generate.py` 是所有音效的可编辑源文件。运行 `python sounds/generate.py` 可用 Python 3 和带 `libvorbis` 的 FFmpeg 重新生成。运行时文件位于 `src/main/resources/assets/blockspaceprogram/sounds/ship/`，均为 32 kHz 单声道 Ogg Vorbis。

| 文件 | 来源 | 作者 | 许可 | 处理步骤 |
| --- | --- | --- | --- | --- |
| `engine/chemical.ogg` | 原创脚本合成 | BlockSpaceProgram（Codex 合成） | PolyForm Perimeter 1.0.1 | 将三频段周期噪声与 57 Hz 基音混合，加入缓慢的燃烧脉动，再编码为 4 s 循环。 |
| `engine/electric.ogg` | 原创脚本合成 | BlockSpaceProgram（Codex 合成） | PolyForm Perimeter 1.0.1 | 用 233 Hz 基音和高频泛音模拟电推进，叠加周期气流声，再编码为 3 s 循环。 |
| `engine/ignite.ogg` | 原创脚本合成 | BlockSpaceProgram（Codex 合成） | PolyForm Perimeter 1.0.1 | 在渐起的燃气声前加入短促的点火脉冲，末尾淡出，再编码。 |
| `rcs.ogg` | 原创脚本合成 | BlockSpaceProgram（Codex 合成） | PolyForm Perimeter 1.0.1 | 将两段周期带通噪声混合为喷气声，加入轻微的幅度变化，再编码为 2 s 循环。 |
| `reentry.ogg` | 原创脚本合成 | BlockSpaceProgram（Codex 合成） | PolyForm Perimeter 1.0.1 | 将低频抖动和宽频风声混合，加入周期性阵风，再编码为 4 s 循环。 |
| `stage_separate.ogg` | 原创脚本合成 | BlockSpaceProgram（Codex 合成） | PolyForm Perimeter 1.0.1 | 叠加短促的冲击与稍后出现的机械释放声，末尾淡出，再编码。 |
| `parachute_open.ogg` | 原创脚本合成 | BlockSpaceProgram（Codex 合成） | PolyForm Perimeter 1.0.1 | 调制织物拍动声，叠加两次拉紧声，末尾淡出，再编码。 |
| `dock.ogg` | 原创脚本合成 | BlockSpaceProgram（Codex 合成） | PolyForm Perimeter 1.0.1 | 依次合成金属触碰和锁扣声，末尾淡出，再编码。 |
| `solar_panel/deploy.ogg` | 原创脚本合成 | BlockSpaceProgram（Codex 合成） | PolyForm Perimeter 1.0.1 | 叠加渐起的齿轮声、升调的电机声和两次锁扣声，末尾淡出。 |
| `solar_panel/retract.ogg` | 原创脚本合成 | BlockSpaceProgram（Codex 合成） | PolyForm Perimeter 1.0.1 | 用降调的电机声与另一组齿轮噪声表现收拢，末尾加入锁扣声。 |
| `solar_panel/break.ogg` | 原创脚本合成 | BlockSpaceProgram（Codex 合成） | PolyForm Perimeter 1.0.1 | 合成铰链断裂声，叠加三次电池片碎裂声，末尾淡出。 |
| `explosion.ogg` | 原创脚本合成 | BlockSpaceProgram（Codex 合成） | PolyForm Perimeter 1.0.1 | 将瞬时爆响与衰减的低频轰鸣混合，末尾淡出，再编码。 |

循环素材的振荡器以整周期采样，噪声滤波在编码前跨首尾连续运行。

光圈舱门的 `ship/iris_hatch/open.ogg` 和 `close.ogg` 由 `generate.py` 中的 `hatch` 原创合成。电机扫频叠加减速棘轮噪声，首尾加入门锁冲击声。两段均为单声道 32 kHz Vorbis，各 0.59 秒，无外部采样。

喷气背包循环声 `ship/jetpack.ogg` 由 `generate.py` 中的 `jetpack` 原创合成。两段带通噪声叠加低幅阀门谐波，使用整周期调制以便循环。单声道 32 kHz Vorbis，2 秒，无外部采样。

关节电机和制动声由本项目用 `generate.py` 合成，沿用项目许可。单声道 32 kHz Vorbis。电机 `ship/joint/motor.ogg` 以周期调制的齿轮噪声叠加 233 Hz 和 466 Hz 谐波，循环 2 秒。制动 `ship/joint/stop.ogg` 用两段短促的金属撞击合成，长 0.38 秒。未使用外部采样。
