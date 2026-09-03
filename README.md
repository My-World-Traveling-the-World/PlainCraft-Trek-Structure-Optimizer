# PlainCraft Trek Structure Optimizer

独立优化 Trek `1-B0.6.2` 的上下层怪物房结构，不修改原 Trek JAR。

Trek 当前把两套 StructureSet 配成 `spacing=1, frequency=1`，因此几乎每个区块都会先创建两个 Jigsaw StructureStart；真正的房间却要在 Features 阶段通过 `4/800` 或 `10/800` 的稀有度判断后才可能放置。

补丁按原版 Features 随机种子提前执行相同稀有度判断：

- 群系不匹配时直接返回失败，避免构建无效 Jigsaw。
- 群系匹配且全部稀有度判断失败时，视为本 StructureSet 已处理，但不写入空 StructureStart。
- 任意一次稀有度判断通过时完全交回原版。
- 每 `validationSampleRate` 个预测为空的有效起点保留一个，让原版真实执行并校验预测。

默认 `validationSampleRate=8` 用于首轮灰度验证。日志确认 `mismatch=0` 后可改为 `256`；设为 `0` 表示不保留校验样本，设为 `1` 表示只验证而不消除有效空起点。

可见房间、位置及其他结构随机序列保持不变。被删除的是不会放置任何方块的空结构元数据，因此 `/locate` 对空怪物房起点的结果会改变。
