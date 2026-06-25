# 方案二：OceanBase 模式

> 当前状态：历史备选和技术对照，不作为当前实施路线。最新约束是不绑定 MySQL 版本、不修改 MySQL 源码、不改 MySQL 内核，因此本方案只用于理解完整分布式数据库能力边界。

## 1. 方案定位

本方案参考 OceanBase，把 MySQL 从单机数据库内核改造成具备统一元数据、分布式优化器、分布式执行器和分布式事务能力的数据库系统。目标是让应用连接一个逻辑数据库入口，底层由系统自动完成分片、路由、分布式执行和结果归并。

这是能力最完整、长期产品化空间最大的方向，但也是改造成本最高的方案。

## 2. 核心能力

1. 全局数据字典。
2. 分区和分片位置管理。
3. 分布式 SQL 优化器。
4. 分布式执行计划下发。
5. 跨分片结果归并。
6. 分布式事务和提交协议。
7. DDL 广播和 schema version 管理。
8. 节点故障检测、重试和恢复。

## 3. 架构图

```mermaid
flowchart TD
    APP[Application] --> FE[MySQL CDS SQL Frontend]

    FE --> DD[Global Data Dictionary]
    FE --> OPT[Distributed Optimizer]
    OPT --> PLAN[Distributed Plan]
    PLAN --> TXN[Transaction Coordinator]

    PLAN --> N1[Data Node 1]
    PLAN --> N2[Data Node 2]
    PLAN --> N3[Data Node 3]

    N1 --> P1[Partitions]
    N2 --> P2[Partitions]
    N3 --> P3[Partitions]

    N1 --> MERGE[Result Merge]
    N2 --> MERGE
    N3 --> MERGE
    MERGE --> FE
```

## 4. MySQL 现有架构挑战

MySQL 原始架构是单机数据库内核。虽然 MySQL 有 replication、partition、NDB Cluster 等能力，但普通 InnoDB SQL 执行链路默认假设数据在本机存储引擎内。

如果按 OceanBase 模式改造，需要突破以下限制：

1. Optimizer 默认面向本机表和本机索引。
2. Handler API 默认访问本机存储引擎。
3. InnoDB 事务默认是本机事务。
4. 数据字典默认描述本机对象。
5. DDL 默认只修改本机元数据。
6. 跨节点执行计划不是 MySQL Server 的原生抽象。

## 5. 关键模块设计

### 5.1 全局数据字典

需要新增全局元数据：

1. 逻辑租户。
2. 逻辑库。
3. 逻辑表。
4. 分区规则。
5. 分片副本。
6. 节点状态。
7. schema version。

建议先用 InnoDB 系统表保存，后续再考虑接入 `sql/dd/*`。

### 5.2 分布式优化器

优化器需要识别 SQL 的分布式属性：

1. 单分片查询。
2. 多分片查询。
3. 广播查询。
4. 跨分片 join。
5. 跨分片 group by。
6. 跨分片 order by limit。

第一版建议只实现单分片查询和多分片只读查询，不直接支持复杂 join。

### 5.3 分布式执行器

执行器负责：

1. 把逻辑计划拆成多个 shard 子计划。
2. 下发到对应数据节点。
3. 收集结果。
4. 做排序、聚合、limit 归并。
5. 处理部分失败和重试。

### 5.4 分布式事务

至少需要：

1. 全局事务 ID。
2. 事务参与者列表。
3. prepare 阶段。
4. commit/rollback 阶段。
5. 超时恢复机制。

第一版不建议支持跨 shard 写事务，只支持单 shard 写事务。

## 6. MySQL 源码改造点

1. `sql/sql_parse.cc`：SQL 入口和命令分发。
2. `sql/sql_lex.h`：查询语义结构。
3. Optimizer 相关模块：生成分布式执行计划。
4. Executor 相关模块：执行计划下发和结果归并。
5. `sql/handler.cc`：本机 handler 与远端执行之间的桥接。
6. `sql/dd/*`：全局数据字典扩展。
7. 事务模块：全局事务 ID、两阶段提交协调。
8. Replication/binlog：分布式写入后的 binlog 语义需要重新定义。

## 7. 实施阶段

### Phase 1：单节点模拟分布式元数据

1. 建立全局元数据表。
2. 一个 mysqld 内模拟多个 shard。
3. Optimizer 只判断单分片和多分片。
4. 执行器支持单表点查和广播查询。

### Phase 2：多节点只读查询

1. 多个 mysqld 作为 data node。
2. Front node 下发只读 SQL。
3. 支持简单结果归并。
4. 不支持跨节点写事务。

### Phase 3：单 shard 写入

1. 写入前先路由。
2. 保证单 shard 写入事务。
3. 不允许一个事务写多个 shard。
4. DDL 通过管理命令广播。

### Phase 4：跨 shard 事务探索

1. 增加事务协调器。
2. 实现 2PC。
3. 处理 prepare 后失败恢复。
4. 设计 binlog 和恢复语义。

## 8. 验证用例

第一阶段验证：

```sql
select * from orders where id = 1;
select * from orders where user_id in (100, 101);
select count(*) from orders;
```

多节点验证：

1. 启动 3 个 mysqld 实例。
2. `orders` 分布在 3 个实例。
3. Front node 根据元数据下发查询。
4. 查询结果由 Front node 归并。

## 9. 优点

1. 最接近完整分布式数据库。
2. 应用透明度最高。
3. 支持复杂能力的长期空间最大。
4. 可以演进出多租户、弹性扩容、分布式事务。

## 10. 缺点与风险

1. 工程量极大，接近重写分布式数据库。
2. 需要深入改造 optimizer、executor、transaction、metadata。
3. 正确性验证难度高。
4. CentOS 7.9 上工具链和调试成本高。
5. 短期很难达到生产可用。
6. 与 MySQL 上游后续版本合并难度大。

## 11. 可实施性判断

本方案不适合作为当前主线。当前主线是独立 `mysql-cds-proxy` + 全局索引 + 路由元数据 + 标准 MySQL 后端；本方案仅作为长期能力边界参考。

## 12. 结论

OceanBase 模式是理论最完整的方案，但与“不修改 MySQL 源码、不绑定 MySQL 版本”的当前约束不匹配。第一版应聚焦 proxy 层可路由 OLTP 场景，避免陷入完整分布式 SQL 内核重构。
