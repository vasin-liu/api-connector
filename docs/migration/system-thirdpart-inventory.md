# system-thirdpart 迁移台账

旧模块的 Git 快照为 `4c16abd0f037ecfe12cd0f070336a6f7c5aa8d30`，不含本机 BaseClient、美亚等未提交修改。扫描范围为该模块 `src/main/java`。共 **427** 个显式 HTTP 操作，GET 147、POST 279、PUT 1。操作标识无重复，无未解析的字面路由。未取得生产映射导出，不能据此推断生产实际开放范围。

- [routes.json](routes.json) 每行一个映射，含版本、方法、模块内完整路径、条件、Controller、处理方法及来源行号。
- [inventory.json](inventory.json) 每行一个操作，按 revision 与 id 对应快照。输入保留声明的注解及默认值，输出为 Java 返回类型。delegates 是方法内调用线索，不能替代完整调用链。首批为 GET /map/suggestion。最新[覆盖统计](README.md)区分打包候选、暂缓和待决操作，真实流量仍由旧服务承接。
- [能力差距](engine-capability-gap.md) 解释测试证据和分批核对重点。未提供运行日志或部署参数的情况下，调用方、异常映射、计费和副作用均不得按已验证处理。BaiduMapProvider 可作为试点的 SDK 契约线索，仍需确认实际调用方。

## 范围复核

使用 Java 语法树读取直接标注 Controller 或 RestController 的顶层类，组合类和方法上的 Spring 映射，展开路径别名，区分大小写、尾斜杠和媒体条件。未指定方法的 RequestMapping 用星号表示。服务端与网关前缀由部署决定，模块资源中未找到显式 context-path 或 servlet-path。未推导框架隐式 HEAD、OPTIONS 和管理端点。

排除注释中的旧映射及 IdpsTrafficCommandProvider 的客户端声明。当前扫描器针对该版本的注解写法，继承映射、组合注解、程序注册、环境路由和将来的 RequestMethod 条件变更需额外核对。上线前应按实际环境获取映射导出并逐条解释差异。静态发现与台账初稿同源，二者一致只说明登记完整。

## 复现

生成工具使用 Python 3.12、tree-sitter 0.25.2、tree-sitter-language-pack 0.13.0。以下命令从本地 Git 对象生成独立副本。正式更新时先比较副本，按来源复核新增、删除和变更，再合并人工补录内容，避免覆盖台账。

```powershell
python docs/migration/scan.py D:/Work/99_Code/ITS/suntek-system/system-thirdpart --revision 4c16abd0f037ecfe12cd0f070336a6f7c5aa8d30 --out "$env:TEMP/thirdpart-snapshot"
```

更新扫描器时需同时检查原始参数注解是否含敏感默认值，仅提交脱敏结果。
