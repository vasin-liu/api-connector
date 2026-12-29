## Context
旧端 getTrackList 仅传 VIN 数组，未使用起止时间。
## Goals / Non-Goals
不承诺历史轨迹，不开放登录。
## Decisions
使用秒级时间和两位随机数按旧协议签名，令牌缓存一分钟。不足一分钟时明确失败。
## Risks / Trade-offs
禁止日志记录查询串。部署核对有效时间和登录频率。停用实例回退旧端。
