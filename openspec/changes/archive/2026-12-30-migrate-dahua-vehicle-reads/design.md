## Context
旧 TrafficDaHuaClient 用 web 客户端、V1.0 和双 POST 登录。默认申请 86400 秒。
## Goals / Non-Goals
只处理无 method 的挑战。不开放凭据或登录令牌，不实现保活调度。
## Decisions
复用引擎既有五段摘要和会话。先登录再发送查询。带 method 或非 MD5 的挑战停止。请求按 DTO 过滤，检索默认 1/1000。缺少 code 时要求存在业务数据。
## Risks / Trade-offs
带 method 的现场实例暂不能切流。禁用读取实例可回退，写入不在本批范围。
## 登录体白名单
旧示例默认把所有执行变量写入 JSON。Web 额外持有业务输入、源站和内部请求号，不能进入登录体。为 codec.json 步骤增加 input.fields，按声明顺序仅收集指定执行变量，空清单、重复、缺失或与 object 混用均失败。未配置时保持既有行为。
