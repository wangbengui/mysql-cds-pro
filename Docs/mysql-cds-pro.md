# MySQL CDS Pro 分库分表方案

CDS 暂定含义为 Cluster/Data Sharding。本方案目标是基于标准 MySQL 构建一套非侵入式分库分表能力，尽量让应用层不直接感知分片键和物理分片位置。

当前关键约束：

1. 后续使用的 MySQL 不绑定具体版本，可以是任意可兼容的标准 MySQL 版本。
2. 不基于 MySQL 9.7.0 源码基线。
3. 不修改 MySQL Server 源码、不修改 InnoDB、不修改 optimizer、不修改 handler。
4. 分库分表能力由独立中间件、路由元数据、全局索引和管理工具实现。

## 1. 核心目标

实现 MySQL 分库分表操作，对应用层做到无感或弱感。

目标拆解如下：

1. 应用仍然连接一个 MySQL 地址，不直接连接多个物理分片。
2. 应用 SQL 尽量保持普通 MySQL SQL 形态。
3. 当 SQL 带有主键、唯一键或普通索引字段时，CDS 路由层可以自动定位目标分片。
4. 当 SQL 不带可路由条件时，系统可以选择拒绝、广播、或走聚合查询计划。
5. 单实例分区、多库多表、多实例分片采用同一套路由元数据描述。

需要明确的是，“完全无感”在数据库分片场景里有天然边界：如果 SQL 没有任何可用于定位的数据条件，例如 `select * from orders where amount > 100`，系统无法凭空知道数据在哪个分片，只能广播或扫描全局索引。因此本项目更现实的目标是“对 OLTP 点查、唯一键查询、索引查询无感；对跨分片查询弱感或受限”。

## 2. 面向场景

1. 单实例分库分表：同一个 mysqld 内存在多个 schema/table shard，例如 `order_0000` 到 `order_1023`。
2. 多实例分库分表：多个标准 MySQL 实例承载不同 shard，前端 `mysql-cds-proxy` 负责路由。
3. 单实例单库分区表：可选复用 MySQL 原生 partition 能力，但不是本方案的必要依赖。

## 3. 总体结论

推荐采用“非侵入式中间件路线”：

1. 第一阶段：实现独立 `mysql-cds-proxy`，验证 MySQL 协议接入、SQL 识别、路由元数据、SQL 改写和全局索引表。
2. 第二阶段：完成单实例多库多表下的基础 DML 闭环，保证业务表与全局索引在同一个 MySQL 本地事务内一致。
3. 第三阶段：扩展为多实例路由、多 proxy 高可用、连接池治理、只读多 shard 查询和结果归并。

不修改 MySQL 源码和内核。MySQL 只作为标准后端数据库使用，分库分表相关的协议代理、SQL 解析、路由、全局索引维护和结果归并均在 proxy 层完成。更可落地的方式是先实现“可路由 OLTP 场景”，再逐步扩大 SQL 能力。

## 4. 系统架构图

### 4.1 逻辑架构

```mermaid
flowchart TD
    APP[Application / JDBC] --> FE[mysql-cds-proxy]

    FE --> Protocol[MySQL Protocol Layer]
    Protocol --> Parser[SQL Parser]
    Parser --> Router[CDS Route Planner]

    Router --> Meta[CDS Metadata]
    Router --> GI[Global Index Tables]

    Router --> Rewrite[SQL Rewriter]
    Rewrite --> Exec[Shard Executor]
    Exec --> S1[Shard 1: db_0001.tbl_0001]
    Exec --> S2[Shard 2: db_0002.tbl_0008]
    Exec --> S3[Shard N: standard MySQL]

    Exec --> Merge[Result Merge]
    Merge --> FE
    FE --> APP
```

### 4.2 非侵入式接入位置

```mermaid
flowchart LR
    APP[Application] --> JDBC[MySQL JDBC / Client]
    JDBC --> Proxy[mysql-cds-proxy]
    Proxy --> Meta[mysql_cds Metadata]
    Proxy --> GI[Global Index]
    Proxy --> Local[Local Standard MySQL]
    Proxy --> Remote[Remote Standard MySQL]
```

相关工程区域：

1. Proxy 工程：`middleware/mysql-cds-proxy`。
2. 管理工具：`mysql-cds-admin`。
3. 元数据表：`mysql_cds.cds_table`、`mysql_cds.cds_shard`、`mysql_cds.cds_index_def`。
4. 全局索引表：`mysql_cds.cds_global_index`。
5. 后端物理表：标准 MySQL 中的真实分片表。
6. 部署验证：VM + CentOS 7.9 + Java 8 + 标准 MySQL。

## 5. 方案一：全局索引 + 路由表

### 5.1 核心思想

参考 Oracle 分区表全局索引思路，为逻辑表维护一套全局索引元数据。应用查询任意已注册索引字段时，CDS 通过全局索引定位物理 shard，然后把 SQL 改写到真实物理表执行。

示例：

```sql
select * from orders where order_id = 10001;
select * from orders where user_id = 9001;
```

逻辑上 `orders` 是一张表，物理上可能是：

```text
db_0000.orders_0000
db_0000.orders_0001
db_0001.orders_0000
db_0001.orders_0001
```

全局索引保存：

```text
logical_table, index_name, index_value_hash, shard_id, physical_schema, physical_table, primary_key
```

### 5.2 查询流程

1. Proxy SQL Parser 得到查询表和谓词。
2. CDS Route Planner 判断 where 条件是否命中分片键或全局索引字段。
3. 命中时查询全局索引表，得到目标 shard。
4. 改写 SQL 的 schema/table 名称，路由到具体物理表。
5. 单 shard 查询直接返回，多 shard 查询做 merge。

### 5.3 写入流程

1. `insert` 根据 shard key 或内部分配规则确定物理分片。
2. 写真实业务表。
3. 同事务写全局索引表。
4. `update` 涉及索引字段变更时更新全局索引。
5. `delete` 删除业务行后删除全局索引。

### 5.4 优点

1. 对点查、唯一键查询非常友好。
2. 应用不必显式携带分片键，只要携带任意可路由索引字段。
3. 可以先在单实例内验证，再扩展到多实例。
4. 与 MySQL 现有 InnoDB 能力兼容度较高。

### 5.5 缺点

1. 全局索引本身是写放大，每个业务写入都要维护索引。
2. 全局索引一致性是核心难点，尤其是跨实例事务。
3. 无索引查询无法避免广播或拒绝。
4. 全局二级索引高并发写入可能成为热点。

### 5.6 可实施性判断

适合作为第一阶段 MVP。建议先支持：

1. 单表 `insert/select/update/delete`。
2. 等值谓词：`=`、`in (...)`。
3. 主键、唯一键、普通单列索引。
4. 单实例多个物理表。
5. 全局索引表先使用 InnoDB 普通表实现。

## 6. 方案二：OceanBase 模式

### 6.1 核心思想

参考 OceanBase，把单机 MySQL 扩展为分布式 SQL 数据库。系统内部有统一数据字典、分区位置信息、分布式事务、分布式执行计划、结果归并、负载均衡和容错。

### 6.2 需要改造的能力

1. 全局数据字典：逻辑表、分区、分片副本、节点状态。
2. 分布式优化器：根据统计信息选择单分片、跨分片、广播、聚合计划。
3. 分布式执行器：把子计划下发到多个节点并归并结果。
4. 分布式事务：至少需要两阶段提交或基于共识的事务协调。
5. DDL 广播与 schema version：保证多节点元数据一致。
6. 故障恢复：节点失败、部分提交、重试、回滚。

### 6.3 优点

1. 理论上能力最完整。
2. 可以处理更复杂 SQL。
3. 对应用层最接近透明。
4. 长期产品化空间最大。

### 6.4 缺点

1. 改造面极大，接近重写一个分布式数据库。
2. 与 MySQL 原有执行器、事务、复制机制耦合深。
3. 单人或小团队很难短期完成稳定版本。
4. CentOS 7.9 环境下还会遇到工具链、glibc、调试效率问题。

### 6.5 可实施性判断

不适合作为第一阶段。可以作为长期方向，但必须在 MVP 完成后再拆分子目标，例如先做分布式只读查询，再做单分片写入，最后做跨分片事务。

## 7. 方案三：CDS 虚拟表引擎

### 7.1 核心思想

当前约束下，本方案仅作为历史备选和技术对照，不作为实施路线。原因是它需要新增 MySQL 存储引擎并依赖 MySQL Handler API，违反“不修改 MySQL 源码、不绑定 MySQL 版本”的最新约束。

新增一个存储引擎，例如 `ENGINE=CDS`。应用看到的是逻辑表，CDS 引擎内部维护 shard 映射，并把读写转发到本机或远端真实 InnoDB 表。

逻辑表：

```sql
create table orders (
  id bigint primary key,
  user_id bigint,
  amount decimal(18,2),
  key idx_user_id(user_id)
) engine=CDS;
```

物理表：

```text
db_0000.orders_0000 engine=InnoDB
db_0000.orders_0001 engine=InnoDB
db_0001.orders_0000 engine=InnoDB
```

### 7.2 接入方式

1. 基于 MySQL Handler API 实现 `ha_cds`。
2. 在 `write_row()`、`update_row()`、`delete_row()`、`index_read()`、`rnd_next()` 等接口中完成路由。
3. 真实数据仍由 InnoDB 保存。
4. 元数据和全局索引由 CDS 系统表保存。

### 7.3 优点

1. 对 MySQL parser/optimizer 侵入较小。
2. 可以先实现最小 handler，再逐步增强。
3. 与现有存储引擎扩展模式一致。
4. 便于做单元测试和灰度验证。

### 7.4 缺点

1. Optimizer 对 CDS 的成本估算需要额外适配。
2. 复杂 join、order by、group by 的跨 shard 执行会很难。
3. 远端 shard 访问如果直接复用 MySQL client 协议，需要处理连接池、错误重试、事务语义。

### 7.5 可实施性判断

在早期内核方案中，这是较推荐的工程路线；但在当前最新约束下，本方案不实施。当前主线应采用独立 `mysql-cds-proxy` 中间件实现，以保证后端 MySQL 版本无关且无需维护定制 MySQL 分支。

## 8. 方案四：内核内 Proxy / Query Rewrite

### 8.1 核心思想

当前约束下，本方案仅作为历史备选和技术对照，不作为实施路线。SQL 改写能力应放在独立 proxy 中完成，而不是放入 MySQL 内核执行链路。

不新建存储引擎，而是在 SQL 执行前识别逻辑表和谓词，把 SQL 改写为真实物理表 SQL。

例如：

```sql
select * from orders where user_id = 9001;
```

改写为：

```sql
select * from db_0003.orders_0017 where user_id = 9001;
```

### 8.2 优点

1. 概念简单，适合快速验证路由能力。
2. 对存储引擎改造少。
3. 先支持简单 SQL 的速度快。

### 8.3 缺点

1. SQL 改写覆盖面会不断膨胀。
2. 复杂 SQL、子查询、视图、prepare statement 都会增加复杂度。
3. 错误处理和权限语义容易与原生 MySQL 不一致。

### 8.4 可实施性判断

作为内核内改写方案，不适合当前路线。当前可借鉴其 SQL 改写思路，但实现位置应放在独立 `mysql-cds-proxy`。

## 9. 推荐实施路线

### 9.1 Phase 0：基线工程

目标：

1. 固化 `mysql-cds-proxy` 工程基线。
2. 在 CentOS 7.9 VM 中完成 Java 8 编译、打包和运行。
3. 准备任意兼容的标准 MySQL 后端实例。
4. 建立最小运行脚本、测试数据、回归脚本。

验收：

1. `mysql-cds-proxy` 可以通过 Java 8 启动。
2. 标准 MySQL 后端实例可以连接。
3. MySQL client/JDBC 可以连接 proxy。
4. 能执行基础 SQL 透传或最小路由验证。

注意：本阶段不编译 MySQL 源码，不要求特定 MySQL 版本。CentOS 7.9 上主要关注 Java 8、Maven、标准 MySQL 客户端和 proxy 部署脚本。

### 9.2 Phase 1：单实例逻辑表路由 POC

目标：

1. 定义 CDS 元数据表。
2. 支持逻辑表到物理表映射。
3. 支持 `select/insert/delete/update` 的单 shard 路由。
4. 支持全局索引表定位。

建议元数据：

```sql
create database mysql_cds;

create table mysql_cds.cds_table (
  logical_schema varchar(64) not null,
  logical_table varchar(64) not null,
  route_type varchar(32) not null,
  shard_count int not null,
  primary key(logical_schema, logical_table)
);

create table mysql_cds.cds_shard (
  shard_id int not null primary key,
  host varchar(255) not null,
  port int not null,
  physical_schema varchar(64) not null,
  physical_table varchar(64) not null
);

create table mysql_cds.cds_global_index (
  logical_schema varchar(64) not null,
  logical_table varchar(64) not null,
  index_name varchar(64) not null,
  index_value varbinary(512) not null,
  shard_id int not null,
  primary_key_value varbinary(512) not null,
  primary key(logical_schema, logical_table, index_name, index_value)
);
```

验收 SQL：

```sql
insert into orders(id, user_id, amount) values(1, 100, 10.5);
select * from orders where id = 1;
select * from orders where user_id = 100;
update orders set amount = 11.5 where id = 1;
delete from orders where id = 1;
```

### 9.3 Phase 2：Proxy 路由和基础 DML

目标：

1. 实现 `mysql-cds-proxy` 的 SQL 解析、路由计划和 SQL 改写。
2. 实现本机多物理表路由。
3. 支持 `insert/select/update/delete` 的单 shard 执行。
4. 补齐全局索引读写和拒绝策略。

优先实现模块：

1. MySQL 协议入口。
2. SQL Parser。
3. Route Planner。
4. SQL Rewriter。
5. Shard Executor。
6. Global Index Service。

验收：

1. MySQL client/JDBC 可以连接 proxy。
2. `insert/select by primary key` 成功。
3. `select by global index` 成功。
4. 物理表中能看到真实数据。

### 9.4 Phase 3：多实例路由

目标：

1. 增加 shard 连接池。
2. 支持远端 MySQL 协议访问。
3. 实现单 shard 事务。
4. 实现多 shard 只读查询与结果归并。

验收：

1. 两个 mysqld 实例分别承载不同 shard。
2. 应用只连 CDS front node。
3. 同一逻辑表的不同数据落到不同实例。
4. 点查能自动路由到目标实例。

### 9.5 Phase 4：跨分片能力增强

目标：

1. `in` 条件多 shard 路由。
2. 简单聚合结果归并。
3. `order by limit` 归并。
4. DDL 广播。
5. 全局索引异步修复工具。

暂不建议第一版支持：

1. 任意跨 shard join。
2. 跨 shard 强一致事务。
3. 在线 rebalance。
4. 多副本一致性。

## 10. SQL 能力边界

第一版建议明确支持：

1. 单表点查。
2. 单表主键写入。
3. 单表唯一键查询。
4. 单表普通索引等值查询。
5. 单 shard 内事务。

第一版明确限制：

1. 没有 where 条件的全表查询默认拒绝，除非打开广播开关。
2. 无可路由索引的查询默认拒绝。
3. 跨 shard join 不支持。
4. 跨 shard update/delete 不支持或必须显式开启。
5. DDL 先通过管理命令执行，不直接透明广播。

## 11. CentOS 7.9 验证环境

建议 VM 配置：

1. CPU：4 核以上。
2. 内存：8 GB 以上，推荐 16 GB。
3. 磁盘：80 GB 以上。
4. OS：CentOS 7.9。

构建注意事项：

1. 使用 Java 8 编译和运行 proxy。
2. Maven 建议 3.6+。
3. 后端 MySQL 使用标准发行版本，不要求编译 MySQL 源码。
4. Proxy 按 jar/tar 包部署，并通过 systemd 管理。
5. 单 VM 可先模拟单实例多库多表，后续再模拟多 MySQL 实例。

推荐先在 CentOS 7.9 上做两个验证：

1. `mysql-cds-proxy` 能否用 Java 8 编译运行。
2. 标准 MySQL 后端是否能完成逻辑表到物理表路由验证。

## 12. 推荐最终架构

推荐采用“mysql-cds-proxy + 全局索引 + 路由元数据 + 标准 MySQL 后端”的组合方案：

```mermaid
flowchart TD
    APP[Application SQL / JDBC] --> PROXY[mysql-cds-proxy]
    PROXY --> DD[CDS Metadata Tables]
    PROXY --> GIDX[Global Index Tables]
    PROXY --> EXEC[Shard Executor]

    EXEC --> L1[Standard MySQL: db_0000.orders_0000]
    EXEC --> L2[Standard MySQL: db_0000.orders_0001]
    EXEC --> R1[Standard MySQL Instance 1]
    EXEC --> R2[Standard MySQL Instance 2]
```

核心原因：

1. 不绑定具体 MySQL 版本，后端可以使用标准 MySQL。
2. 不修改 MySQL 源码，避免维护定制数据库内核分支。
3. 可以把单实例多库多表、多实例分片统一到同一套路由元数据。
4. 全局索引能解决“应用不带分片键也能定位”的关键问题。
5. Proxy 可以多实例无状态部署，便于后续做高可用和扩容。

## 13. 下一步任务

建议按以下顺序推进：

1. 新建 `middleware/mysql-cds-proxy` Java 8 工程。
2. 设计 `mysql_cds` 元数据表初始化脚本。
3. 准备标准 MySQL 后端和物理分片表。
4. 实现 MySQL 协议入口和基础 SQL 透传。
5. 实现单实例多库多表路由。
6. 实现全局索引维护。
7. 增加最小 SQL 回归测试和 CentOS 7.9 部署脚本。

第一版成功标准：

1. 应用连接 `mysql-cds-proxy`。
2. 创建一张逻辑表。
3. 插入 1000 条数据后自动分布到多个物理表。
4. 按主键或全局索引字段查询时自动定位分片。
5. 对应用层不要求显式传入分片键。