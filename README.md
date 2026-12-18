<div align="center">

# PlainCraft Trek Structure Optimizer

**消除 Trek `1-B0.6.2` 上下层怪物房全图空结构起点洪水导致的 C2ME `structure_starts` 队列积压与高堆长尾，并修正扩展世界高度下的 `farm_island` 生成高度**

![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1-5D8731?style=flat-square)
![Loader](https://img.shields.io/badge/Loader-Fabric-DBD0B4?style=flat-square)
![Java](https://img.shields.io/badge/Java-21+-ED8B00?style=flat-square)
![Type](https://img.shields.io/badge/Type-Mixin%20%2B%20Datapack-4A6FA5?style=flat-square)
![License](https://img.shields.io/badge/License-未声明-7A7A7A?style=flat-square)
[![GitHub Stars](https://img.shields.io/github/stars/My-World-Traveling-the-World/PlainCraft-Trek-Structure-Optimizer?style=flat-square)](https://github.com/My-World-Traveling-the-World/PlainCraft-Trek-Structure-Optimizer/stargazers)
[![GitHub Issues](https://img.shields.io/github/issues/My-World-Traveling-the-World/PlainCraft-Trek-Structure-Optimizer?style=flat-square)](https://github.com/My-World-Traveling-the-World/PlainCraft-Trek-Structure-Optimizer/issues)

</div>

---

## 简介

`plaincraft_trek_structure_optimizer`（`0.1.2-local`）是针对 `Trek`（`mr_trek` `1-B0.6.2`）的独立 Fabric 优化与兼容模组，不修改原 Trek JAR：

1. **消除空怪物房 `StructureStart` 洪水**：提前复现原版 Features 随机链，跳过确定不会放置任何方块的空 Jigsaw 起点，根治 C2ME `structure_starts` 依赖队列积压（根因实证与压测分析见 [分析结论-20260725.md](分析结论-20260725.md)）。
2. **修正 `farm_island` 高度**：内置覆写 [`farm_island.json`](src/main/resources/data/trek/worldgen/structure/overworld/very_rare/farm_island.json) 与 [`very_rare.json`](src/main/resources/data/trek/worldgen/structure_set/overworld/very_rare.json)，将 `farm_island` 起始高度规范化为绝对高度 `200`（适配扩展高度世界）。

---

## 问题背景与工作原理

Trek `1-B0.6.2` 将 `trek:monster_room/upper/*` 与 `trek:monster_room/lower/*` 两套 StructureSet 配置为 `spacing=1, separation=0, frequency=1`，导致约 **98%** 的区块都会先构建并持久化两套 Jigsaw `StructureStart`；而真正的房间要在后续 Features 阶段通过 **4 次**（lower）或 **10 次**（upper）`1/800` 稀有度判定后才会放置，绝大多数 `StructureStart` 最终为空。

本模组通过 [`ChunkGeneratorMixin`](src/main/java/local/plaincraft/trekoptimizer/mixin/ChunkGeneratorMixin.java)（注入 `ChunkGenerator.tryGenerateStructure`，`priority = 900`）与 [`FeaturePoolElementMixin`](src/main/java/local/plaincraft/trekoptimizer/mixin/FeaturePoolElementMixin.java) 实现无损剪枝与灰度自检：

1. **版本门禁**：启动时校验 `mr_trek` 版本严格等于 `1-B0.6.2`，不匹配则自动失效（fail-safe）。
2. **复现原版 Features 随机链**：在 `tryGenerateStructure` 入口使用 `WorldgenRandom(XoroshiroRandomSource)` 复算 `decorationSeed` 与 `featureSeed(decorationSeed, structureOrdinal, stepOrdinal)`。
3. **群系与空起点分支**：
   - 若 4 / 10 次 `nextFloat() < 1/800` 任意一次通过：直接放行原版生成（`PASS_THROUGH`）。
   - 若全部失败：按对应变体高度采样群系（upper 为 `OCEAN_FLOOR_WG - 70`，lower 为 `minBuildHeight + 30`）。群系不匹配返回 `false`；群系匹配则按 `validationSampleRate` 抽样保留校验或直接返回 `true`（标记 StructureSet 已处理，但不写入空 `StructureStart`）。
4. **一致性校验**：被抽样放行的预测空起点在 `FeaturePoolElement.place` 返回时核对是否真的未放置任何方块，若意外放置则输出 `PARITY MISMATCH` 报错提示停用。

```mermaid
flowchart LR
    A["ChunkGenerator.tryGenerateStructure"] --> B{"是否 Trek 8 个怪物房变体?"}
    B -- "否" --> P["PASS_THROUGH 原版流程"]
    B -- "是" --> C["复算 decorationSeed / featureSeed 稀有度判定"]
    C -- "任一通过 (1/800)" --> P
    C -- "全部失败" --> D{"采样坐标群系匹配?"}
    D -- "否" --> F["RETURN_FALSE (跳过无效 Jigsaw)"]
    D -- "是" --> E{"命中 validationSampleRate 抽样?"}
    E -- "是" --> G["PASS_THROUGH 并记录 PENDING_SAMPLES，Feature 阶段校验 parity"]
    E -- "否" --> T["RETURN_TRUE (省略空 StructureStart 元数据)"]
```

---

## 运行环境与依赖

依据 [`src/main/resources/fabric.mod.json`](src/main/resources/fabric.mod.json) 与 [`PlainCraftTrekStructureOptimizer.java`](src/main/java/local/plaincraft/trekoptimizer/PlainCraftTrekStructureOptimizer.java)：

| 项目 | 要求 | 说明 |
|---|---|---|
| **Minecraft** | `1.21.1` | 源码使用 Mojang Official Mappings |
| **Fabric Loader** | `>=0.19.3` | 必填 |
| **Java** | `>=21` | — |
| **Trek (`mr_trek`)** | `1-B0.6.2`（`fabric.mod.json` 声明 `*`，代码运行期强校验 `1-B0.6.2`） | 版本不一致时自动禁用优化逻辑 |

---

## 配置与日志监控

首次启动会在 `config/plaincraft-trek-structure-optimizer.properties` 生成并规范化配置（不使用 JVM `-D` 系统属性）：

| 配置键 | 默认值 | 允许范围 | 说明 |
|---|---|---|---|
| `enabled` | `true` | `true` / `false` | 是否启用怪物房空起点优化 |
| `validationSampleRate` | `8` | `0..1000000` | 抽样校验率：`8` 为首轮灰度（每 8 个保留 1 个验证）；确认 `mismatch=0` 后可改为 `256`；`1` 为只校验不消除；`0` 为关闭抽样全量消除 |
| `logInterval` | `4096` | `128..1000000` | 周期遥测日志输出间隔（按调用次数） |

日志关注指标（`[PlainCraft Trek Optimizer]`）：
- `mismatch=0`、`ordinalFailures=0`
- `skippedEmpty` 持续增长、`pending` 在生成完成后接近 `0`

---

## 构建

```powershell
.\gradlew.bat build
```

输出产物位于 `build/libs/`。

---

## 已知限制

1. **Trek 版本强绑定**：代码硬编码校验 `SUPPORTED_TREK_VERSION = "1-B0.6.2"`，Trek 更新版本号后需要核对结构 ID、稀有度次数（`4/800` 与 `10/800`）及放置高度公式后方可扩展。
2. **`/locate` 行为变化**：由于不再写入不会放置任何方块的空 `StructureStart` 元数据，`/locate` 不再定位到空怪物房起点，实际可见怪物房位置与方块生成不受影响。
3. **仅作用于新生成区块**：已生成并保存的区块不会被改写；移除本模组后新区块立即恢复 Trek 原行为。

---

## 许可证

`未声明`（`src/main/resources/fabric.mod.json` 中未包含 `license` 字段，仓库内无 `LICENSE` 文件）。
---

## 🧩 云游四海生态

本项目属于 **[云游四海（PlainCraft）](https://github.com/My-World-Traveling-the-World)** Minecraft 1.21.1 Fabric 开源模组生态：

- 🌏 **[云游四海组织主页](https://github.com/My-World-Traveling-the-World)** — 全生态 44 个公开模组/组件索引与世界生成架构总览
- 🔌 **[PlainCraft-Worldgen-API](https://github.com/My-World-Traveling-the-World/PlainCraft-Worldgen-API)** — 公共世界生成与负载协同前置契约（`roadweaver_api`）
- 🌊 **[Streams-Reflowing](https://github.com/My-World-Traveling-the-World/Streams-Reflowing)** → 🏯 **[PlainCraft-Great-Wall](https://github.com/My-World-Traveling-the-World/PlainCraft-Great-Wall)** → 🛤️ **[Roadweaver-Remastered](https://github.com/My-World-Traveling-the-World/Roadweaver-Remastered)** — 主世界严格串行生成核心三部曲
