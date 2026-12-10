# Artemis 剩余车位查询配置试点

在仓库根目录使用 JDK 21 执行。

```powershell
mvn -pl api-connector-runtime -am '-Dtest=ArtemisParkingConfigTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

验收命令读取同目录的 `hikvision-artemis-parking.yaml`，用 `Phase0ApiClient.loadPublished` 发布定义，通过 `ApiClient.execute` 查询本地模拟器。测试使用合成凭据，无需 Artemis SDK。

调用入口提供网关基址 `baseUrl`，使用 `JsonBytes` 将调用参数 `parkSyscode` 编码为含该字段的 JSON，再将编码结果作为执行变量 `bodyJson`。定义从 `secret/hikvision-artemis-parking/access-key` 和 `secret/hikvision-artemis-parking/secret-key` 解析凭据。发送与摘要管道读取同一份 `bodyJson`，结果从厂商响应的 `data` 解析。

验收覆盖两个停车场编号，其中一个包含引号。试点入口在装载定义前要求显式提供签名密钥，在执行前检查网关基址，缺失时零发送。显式检查适用于试点入口，因为 Phase 0 客户端会为未设置的凭据填入测试默认值。验签失败返回 HTTP 401 和脱敏诊断。响应超时返回 `UNKNOWN_OUTCOME`，模拟器只收到一次请求。

真实网关仍需抽验 HTTPS 证书链、网关验签和 `Content-MD5` 兼容性。

## 独立命令行示例

在仓库根目录用 JDK 21 构建示例，并生成运行时依赖类路径。

```powershell
mvn -pl api-connector-runtime -am '-DskipTests' package dependency:build-classpath '-DincludeScope=runtime' '-Dmdep.outputFile=target/parking-classpath.txt'
$parkingDependencies = (Get-Content api-connector-runtime/target/parking-classpath.txt -Raw).Trim()
$parkingClasspath = "api-connector-runtime/target/classes$([IO.Path]::PathSeparator)$parkingDependencies"
```

在进程环境中设置 `ARTEMIS_ACCESS_KEY` 和 `ARTEMIS_SECRET_KEY`。例如，模拟器在 `127.0.0.1:8080` 监听时：

```powershell
java -cp $parkingClasspath com.suntek.apiconnector.runtime.example.ArtemisParkingCli `
  docs/design/v2.7-protocols/hikvision-artemis-parking.yaml http://127.0.0.1:8080 park-first
```

本页顶部的 Maven 验收命令会自动启动本地模拟器和独立 Java 进程。成功时 stdout 输出一行 JSON，包含 `parkSyscode` 和 `leftPlace`。失败时 stderr 只输出错误类别。CLI 的 HTTP 请求超时为 8 秒，受定义中的执行期限约束。响应结果未知时不自动重放。

| 退出码 | 结果 |
| --- | --- |
| 0 | 查询成功 |
| 1 | 其他执行错误或业务响应无法解析 |
| 2 | 参数、定义或凭据配置错误 |
| 3 | 网关返回 401 或 403 |
| 4 | 超时后结果未知 |
