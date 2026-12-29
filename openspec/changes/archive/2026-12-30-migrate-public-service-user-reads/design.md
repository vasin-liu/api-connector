## Context
旧 PublicServiceController 经 PublicServiceInvokeService 调用 PublicServiceClient。isExistUser 将 userCodes 改名为 codes，getUserInfoByIdCard 原样传递 idCard。PublicServiceResult 与 PublicServiceBaseResult 均采用 OpCode、OpDesc、Data。

## Goals / Non-Goals
仅迁移两条 GET。登录、菜单、设备权限、同步和写入不在本次范围内。

## Decisions
使用独立默认关闭的 PUBLIC_READS 实例，仅允许已授权的内部调用方访问固定源站。存在性查询返回动态布尔映射。证件查询按 SysManageUser 的六个字段转换大小写。OpCode 不为 0 时丢弃数据并返回失败。缺少有效上游状态则拒绝响应。

## Risks / Trade-offs
旧代码曾忽略 OpCode，现场须用脱敏样本确认大小写和错误语义。禁止记录查询串与响应内容，部署前核对访问日志和访问范围。关闭该实例并将两条路径切回旧入口即可回退。


响应投影新增保留标记 $booleanMap 与 $string，分别检查动态对象的布尔值和单个文本字段。保留原有字段别名语法，类型异常统一按无效上游响应处理。
