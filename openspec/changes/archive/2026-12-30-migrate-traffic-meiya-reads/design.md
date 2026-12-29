## Context
TrafficMeiYaClient 先 GET keyCheck，再用 KEY-USERTOKEN 查询。
## Goals / Non-Goals
仅接收原 POST 查询参数，不对外返回令牌。
## Decisions
服务端配置 APP_ID。会话默认 30 分钟。列表缺省 bayonet，流量用长整型时间戳。
## Risks / Trade-offs
过期返回失败，不重放业务请求。离线桩验证。禁用实例并回退旧网关。
