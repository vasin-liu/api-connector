# API Connector 协作约定

## 产品目标与底线

以 JDK 21 核心引擎和独立 Web 服务逐条承接 system-thirdpart 的生产契约。DataSync 负责调度、分页推进、游标和落库。接入层隔离厂商认证、签名、会话与编解码。运维控制台留待独立立项。

优先保证数据完整、调用可追溯和凭据隔离。禁止把失败伪装成空集、在未知结果时重放写入或将线上凭据、请求串及个人数据写入仓库和日志。不得把旧系统代理、空实现或协议示例计作迁移。

## 目录和变更边界

本仓库为单 Git 仓库，以根 pom.xml 的模块清单为准。system-thirdpart 和 traffic-brain-datasync 是外部只读参照。

| 位置 | 职责 |
|---|---|
| api-connector-dependencies、api-connector-parent | BOM、编译和插件 |
| api-connector-core | 不依赖 Spring 的 ApiClient 契约 |
| api-connector-runtime | 编译、流程、会话、管线与执行策略 |
| api-connector-transport、api-connector-config | HTTP 传输、定义加载 |
| api-connector-web | 兼容路由、部署配置、认证绑定、协议及契约测试 |
| docs/ | 对外文档入口。design、migration 既有技术文档保持稳定路径 |
| spec/ | 内部工作索引，按 core、idea、arch、spec、adr、ops 分工 |
| openspec/specs、openspec/changes | 行为规格、活动变更及 archive 历史 |
| docs/legacy、tmp/、各模块 target/ | 历史索引、本地临时文件、构建产物 |

## 规格驱动

1. 先读 spec/README.md 和相关行为规格。研究先记录假设和证据。新增行为先创建 OpenSpec 变更，写明范围、决策、失败场景、验收与回退。
2. 按 tasks.md 逐项实现。协议优先复用配置。通用能力缺口先更新设计和规格，禁止按厂商名称在核心分支或隐式添加脚本。
3. 对照旧控制器、服务、客户端和 SDK，核对方法、路径、输入、上下游认证、错误与响应。新实例默认关闭，固定目标源站，禁止调用方注入密钥或覆盖认证字段。
4. 每条路由使用独立预期和本地桩验证，覆盖拒绝、成功、失败、次数和敏感值。修复前保留复现，再回归。不得主动访问生产、远程数据库或计费接口。
5. 同步内部规格、台账、测试结果与剩余风险。区分配置候选、本地通过、旧样本等价、生产切流。发布前校对对外文档和版本说明。只有验收完成后才同步规格并归档，遵守用户指定的提交条件。

## 本地工作流

Windows 会话或切换目录后先运行 ldg context。工具选择用 ldg find，解释器用 ldg resolve 或 doctor。优先 ldg run 和仓库 Wrapper。遵循本机 RTK.md。结构查询优先 CodeGraph MCP，工具不可用时用本地索引或源文件。保留用户已有修改。

从根目录执行，JDK 21 下运行 Maven Wrapper。

```powershell
.\mvnw.cmd -s .mvn/settings-jdk21.xml -B -ntp -pl api-connector-web -am clean package
python -I -B -m unittest discover -s docs/migration
python -I -B docs/migration/verify.py
openspec validate --all --strict
git diff --check
```
