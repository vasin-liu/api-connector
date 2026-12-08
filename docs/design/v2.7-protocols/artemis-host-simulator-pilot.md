# Artemis 宿主模拟试点

在 JDK 21 下运行。脚本需要包含 SDK 1.1.3 和其依赖的本地 Maven 仓库，模块构建也使用同一仓库。

```powershell
./docs/design/v2.7-protocols/artemis-host-simulator-pilot.ps1 -MavenRepository D:/Work/98_Repository
```

如果 Maven 不在 PATH，使用 `-Maven` 指定 Maven 可执行文件。标准 Maven 测试流程在没有 SDK 类路径时跳过此试点，既有 Artemis 协议验证仍照常运行。

## 来源与用例

`suntek-system` 基线提交为 `2d8bd0bb0`。`system-thirdpart` 的 `HikvisionClient` 使用 SDK 1.1.3 的五参数 `doPostStringArtemis`，`system-sdk` 的 DTO 提供请求和响应字段。试点用独立 JVM 执行该 SDK 方法，合成样例只发送到本机回环地址。

| 操作 | 请求字段 | 响应映射 |
| --- | --- | --- |
| 剩余车位查询 | `parkSyscode` | `data` 列表包含 `parkSyscode` 和 `leftPlace` |
| 监控点查询 | `name`、`pageNo`、`pageSize` | `data` 包含分页字段与 `list`，列表项包含 `indexCode` 和 `name` |

SDK 使用小写签名字段名且省略 `Content-MD5`。运行时现有 POST 定义带 `Content-MD5`，在模拟端验证签名及摘要。SDK 请求的正文与约定样例匹配属于模拟端契约检查，SDK 签名本身未绑定正文。试点复用同一个运行时定义模板适配两个路径和请求体，运行时核心改动为零。

真实网关抽验包括 HTTPS 证书链、网关是否接受运行时的头和摘要、成功响应结构，以及部署网络条件。试点使用 HTTP loopback。

## 本机复跑记录

2026-12-08 使用 JDK 21 执行上述脚本，端到端测试通过，耗时 11.90 秒。剩余车位定义加载和执行为 1,139 ms，随后监控点定义加载和执行为 118 ms。监控点复用了原模板，只提供路径、请求体和响应样例。错误签名与错误正文摘要的脱敏诊断响应分别为 256 ms 和 17 ms。这些是单次运行的自动化测量，人工接入与排障工时待宿主试点记录。
