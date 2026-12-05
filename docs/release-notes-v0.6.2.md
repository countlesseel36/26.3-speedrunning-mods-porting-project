# 26.3 Speedrun Mods — v0.6.2

> [!WARNING]
> 本项目为 AI（LLM）生成移植，无人工代码审查，无法保证与原版逻辑一致，可能存在未知 bug。
> 仅限娱乐，未经 MCSR 社区认证，请勿用于提交排行榜。
>
> This project is a pure AI (LLM) generated port with no human code review. For entertainment only,
> not certified by the MCSR community, and must not be used to submit any leaderboard run.

## 相对 v0.6.1 的变化 / Changes since v0.6.1

### 修复 / Fixes

- **长时间游玩后部分宝库/时间机制卡死**：修复队列世界丢弃逻辑在并发时可能让
  `FastReset.skipSavesNow` 永久保持为 true 的问题——该状态下自动保存/暂停保存会被全部跳过，
  但区块卸载仍会单独保存，导致 `level.dat` 的世界时间落后于区块数据，
  宝库等使用绝对游戏时间的机制会一直处于“未激活/暂停更新”状态。
  Fixed a save-skip race in the queue discard path that could leave FastReset's global
  `skipSavesNow` flag stuck, suppressing all full world saves while chunk-unload saves still ran.

### 优化 / Changes

- **移除 heap 压力保护**：不再在 75% 堆占用时驱逐预览/丢弃 parked 服务器、不再压缩有效队列容量；
  仅保留每 60 秒一条 `heap trend` 只读日志（`-Dseedqueue.heapLog=false` 可关闭）。
- **卡顿看门狗**：仅在客户端 tick 超过 8 秒未推进时输出线程栈，30 秒内最多一次（正常游玩完全静默）。
- **墙上预览**：删除每次卡片激活时的区块采样调试日志；预览最小驻留时间 100ms → 200ms。
- **背包同步**：`seedqueue.inventoryResync` 默认改为 **false**（强制全量同步改为显式开启）；
  默认无需参数即可记录异常点击/同步（`ANOMALY` 日志）。
- 退出看门狗继续安静处理空闲线程池，不再刷 WARN 与线程堆栈。

### 版本 / Versions

| 模组 / Mod | 版本 / Version |
| --- | --- |
| SeedQueue | `1.1.0-rc.4+26.3` |
| WorldPreview | `6.4.0-rc.2+26.3` |
| SpeedrunAPI | `2.2.0-rc.1+26.3` |
| StandardSettings | `2.4.0-rc.1+26.3` |
| Atum | `1.5.0-rc.2+26.3` |
| FastReset | `1.7.0-rc.1+26.3` |

## 包含的模组 / Included mods

| 文件 / File | 模组 / Mod |
| --- | --- |
| `1.1.0-rc.4+26.3-SeedQueue.jar` | SeedQueue |
| `6.4.0-rc.2+26.3-WorldPreview.jar` | WorldPreview |
| `2.2.0-rc.1+26.3-Speedrun-API.jar` | SpeedrunAPI |
| `2.4.0-rc.1+26.3-StandardSettings.jar` | StandardSettings |
| `1.5.0-rc.2+26.3-Atum.jar` | Atum |
| `1.7.0-rc.1+26.3-FastReset.jar` | FastReset |

可选 / Optional：`SeedQueue-LockedPool.zip`（锁定池资源包 / locked-pool resource pack）。

## 已知问题 / Known issues

1. 远景仍为黑色 / far distance still black
2. 偶发地形闪烁 / occasional terrain flickering
3. 26.x 水面透明度存在原版回归（MC-206561）/ vanilla water transparency regression
4. 长时间游玩仍可能出现 GC 引起的偶发卡顿 / occasional GC-induced stutter in long sessions
5. 已存在存档中因旧版本保存竞争而卡死的宝库，需要游戏时间追上其记录值后才会恢复
   / vaults already frozen in existing saves recover only after game time catches up

## 安装 / Install

1. Minecraft 26.3 + Fabric Loader 0.19.5+（建议 Sodium 0.9.3）
2. 6 个 jar 放入 `mods/`，先删除旧版本
3. 可选：`SeedQueue-LockedPool.zip` 放入 `resourcepacks/` 并在游戏内启用
