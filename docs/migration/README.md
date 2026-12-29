# 存量迁移基线

## 2026-12-30 离线核对

| 口径 | 数量 | 证据 |
|---|---:|---|
| 旧端静态路由 | 427 | 4c16abd，按方法、路径和媒体类型条件区分 |
| JAR 覆盖 | 358 | 356 条协议操作，加本地健康检查和华为源清单 |
| 暂缓凭据返回 | 21 | [凭据类型与旧端依据](../../spec/ops/README.md) |
| 需要产品或部署决定 | 48 | [九组逐条问题](pending-decisions.json) |
| 旧样本等价通过 | 0 | 目前仅有 1 条路由的推导样例，未获得实际旧端样本 |
| 生产切流 | 0 | 原系统仍承接业务 |

JDK 21 全量 clean package 共 617 项，616 项通过。ArtemisHostSimulatorTest 因默认未配置 SDK 跳过，使用本机 SDK 依赖单独离线补跑通过。迁移工具 4 项单测通过。[100 项变更归档](../../openspec/changes/archive/)已同步 112 条新增要求，归档后 109 份主规格严格校验通过。

check_catalog.py 核对三个互斥集合是否完整覆盖 427 条。新批次完成时同步更新 inventory.json 与待决清单，避免既计入迁移又留在待决项中。以下早期批次文档中的累计数仅代表当时进度。

下一步先按[灰度和回切要求](migration-roadmap.md)选择低风险只读操作，采集授权脱敏样本和真实调用方信息。全量、增量各选一个 DataSync 任务，核对分页边界、游标、重复记录和失败恢复。写入、计费和有外部副作用的操作不双发。

[各批次运维和验证](../../spec/ops/batches.md)

[B2 高德交通](gaode-batch.md)覆盖 16 条 POST 到 GET 的签名查询。scan.py 使用 operations/gaode.json 标注批次，真实样本验收单独统计。

[B1 百度交通](traffic-batch.md)的本地契约测试独立于下方真实样本验收。scan.py 读取 Web 的 operations/traffic.json，按方法和路径标注批次。

以 api-connector 147e40e4fdda799e16e677bbf5fbc59efc1ae9a1 为引擎基线，本变更新增离线工具。旧服务版本和取样边界见[路由台账](system-thirdpart-inventory.md)，DataSync 版本及读取逻辑见[同步设计](datasync-integration-design.md)。另见[能力差距](engine-capability-gap.md)及[迁移批次与回滚](migration-roadmap.md)。

## 离线复查

从仓库根目录用 Python 3.10+ 标准库运行，无需网络、厂商凭据或另外两个仓库。沿用已提交版本生成的快照。更新来源版本后需复核台账与样例。

```powershell
python -I -B -m unittest discover -s docs/migration -v
python -I -B docs/migration/verify.py
```

本轮四项测试通过。快照与台账均为 427 项，遗漏、额外、重复、未解析均为零。覆盖以静态快照为分母，无法证明生产部署无其他路由。1 项有样例，426 项无样例。GET /map/suggestion 的四个场景均待验证，实际通过 0 项。默认命令只要求台账覆盖，未提供候选时退出码 0 不代表可切流。

## 后续验证

使用 `python -I -B docs/migration/verify.py --candidates candidate.json`。传入 UTF-8 数组，每项使用 [cases.json](cases.json) 的 id、scenario 和 request，另附 actual（结构同 expected）、origin 和 build。只允许真实候选构建填 candidate 来源和可追溯的构建号。模拟结果用 mock，缺失或模拟不会通过。来源由提供者声明，发布前复核构建及采集记录。

带候选的命令要求样例集中全部操作通过。比较约定响应头、状态、完整 JSON 和固定请求。动态字段使用单场景 ignore 数组，例如 `[{"path":"/body/timestamp","reason":"生成时间"}]`，仅豁免标量值，类型与存在性仍需匹配。输出差异路径与类别，输入文件必须事先脱敏。正式验收前先用旧服务实测修订推导样例。

从仓库根运行 `python -I -B docs/migration/check_catalog.py --jar api-connector-web/target/api-connector-web-1.0.0-SNAPSHOT.jar`，核对基线、候选分组、协议和打包内容。该命令不计为真实契约验收。

## 打包目录计数

`check_catalog.py` 的 configured 统计厂商操作，local 统计本地入口，covered 为二者之和。remaining 按 427 条基线扣除 covered。GET /healthz 由本地路由处理，打包检查核对路由常量，LocalHealthTest 通过环回 HTTP 验证响应。目录覆盖不代表旧样本验收通过。
