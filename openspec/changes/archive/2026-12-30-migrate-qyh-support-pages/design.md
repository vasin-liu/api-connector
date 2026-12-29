## Context
QyhGameVehicleGpsClient 的两个保障查询直接调用数据集，不依赖车辆登录。
## Goals / Non-Goals
保留筛选项和双层分页，不接入登录或 GPS。
## Decisions
按 GCIBaseVO 使用指定业务标识，外层字符串分页，内层数字分页。各数据集分别注入密钥。
## Risks / Trade-offs
生产凭据禁止写入文档及日志。仅使用合成回环样本。禁用对应实例回退旧入口。
