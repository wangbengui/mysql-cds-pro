# 方案四：内核内 SQL 改写

> 当前状态：历史备选和技术对照，不作为当前实施路线。最新约束是不绑定 MySQL 版本、不修改 MySQL 源码、不改 MySQL 内核，因此 SQL 改写能力应放在独立 `mysql-cds-proxy` 中完成。

## 1. 方案定位

本方案不新增存储引擎，而是在 MySQL SQL 执行链路中识别逻辑表、谓词和路由条件，把应用提交的逻辑 SQL 改写成访问真实物理库表的 SQL。

该方案适合做技术对照，用来理解“应用访问逻辑表，系统自动路由到物理表”的用户体验。但当前不在 MySQL 内核中实现，相关能力应迁移到 proxy 层。

## 2. 核心能力

1. 识别逻辑表。
2. 解析 `where` 条件中的路由字段。
3. 查询路由元数据或全局索引。
4. 把逻辑表名改写成物理表名。
5. 对单 shard SQL 直接执行。
6. 对多 shard SQL 生成多个子 SQL 并归并结果。

## 3. 架构图

```mermaid
flowchart TD
    APP[Application SQL] --> MYSQL[MySQL Server]
    MYSQL --> PARSE[sql_parse / parser]
    PARSE --> REWRITE[CDS SQL Rewrite]
    REWRITE --> META[Route Metadata]
    REWRITE --> GIDX[Global Index]
    REWRITE --> SQL1[Physical SQL 1]
    REWRITE --> SQL2[Physical SQL 2]
    SQL1 --> INNODB1[InnoDB Table 1]
    SQL2 --> INNODB2[InnoDB Table 2]
    INNODB1 --> MERGE[Result Merge]
    INNODB2 --> MERGE
```

## 4. 改写示例

应用 SQL：

```sql
select * from orders where user_id = 100;
```

通过全局索引定位后，改写为：

```sql
select * from db_0001.orders_0017 where user_id = 100;
```

多 shard 查询：

```sql
select * from orders where user_id in (100, 101);
```

改写为多个物理 SQL：

```sql
select * from db_0001.orders_0017 where user_id in (100);
select * from db_0002.orders_0003 where user_id in (101);
```

## 5. MySQL 源码改造点

优先关注：

1. `sql/sql_parse.cc`：SQL 命令入口，适合做 POC 接入点。
2. `sql/sql_lex.h`：读取 `Query_block` 中的表和谓词信息。
3. `sql/table.cc`：逻辑表到物理表的打开过程可能需要适配。
4. `sql/dd_table_share.cc`：表定义加载和缓存。
5. `sql/handler.cc`：物理表最终访问入口。

POC 阶段建议尽量少改公共结构，先在 SQL 执行入口做受限场景验证。

## 6. 元数据设计

```sql
create database if not exists mysql_cds;

create table mysql_cds.cds_rewrite_rule (
  logical_schema varchar(64) not null,
  logical_table varchar(64) not null,
  route_column varchar(64) not null,
  route_type varchar(32) not null,
  shard_count int not null,
  primary key(logical_schema, logical_table)
);

create table mysql_cds.cds_physical_table (
  logical_schema varchar(64) not null,
  logical_table varchar(64) not null,
  shard_id int not null,
  physical_schema varchar(64) not null,
  physical_table varchar(64) not null,
  primary key(logical_schema, logical_table, shard_id)
);
```

如果支持“应用不带分片键”，需要结合全局索引表：

```sql
create table mysql_cds.cds_global_index (
  logical_schema varchar(64) not null,
  logical_table varchar(64) not null,
  index_name varchar(64) not null,
  index_value_hash binary(32) not null,
  shard_id int not null,
  primary_key_value varbinary(1024) not null,
  primary key(logical_schema, logical_table, index_name, index_value_hash)
);
```

## 7. 执行流程

### 7.1 Select

1. SQL 进入 `dispatch_sql_command()`。
2. 判断 SQL 是否访问 CDS 逻辑表。
3. 从谓词中提取路由字段。
4. 如果命中路由字段，计算 shard。
5. 如果命中全局索引字段，查询全局索引得到 shard。
6. 改写表名并执行物理 SQL。
7. 返回结果。

### 7.2 Insert

1. 解析插入字段和值。
2. 根据主键或分片键计算 shard。
3. 改写目标表名。
4. 执行物理插入。
5. 写全局索引。

### 7.3 Update

1. 要求 `where` 可定位单 shard。
2. 如果更新索引字段，需要维护全局索引。
3. 多 shard update 默认拒绝。

### 7.4 Delete

1. 要求 `where` 可定位单 shard。
2. 先查询主键和索引信息。
3. 删除物理表数据。
4. 删除全局索引。

## 8. 支持范围

第一版支持：

1. 单表查询。
2. `where col = const`。
3. `where col in (...)`。
4. `insert values`。
5. 单 shard `update/delete`。

第一版不支持：

1. 跨 shard join。
2. 子查询。
3. 复杂表达式路由。
4. prepare statement 的完整覆盖。
5. 视图、触发器、存储过程中的透明改写。
6. 任意 DDL 自动广播。

## 9. 实施阶段

### Phase 1：只读 POC

1. 支持 `select * from logical_table where id = ?`。
2. 根据 hash 规则改写到物理表。
3. 返回单 shard 查询结果。

验收：

```sql
select * from orders where id = 1;
```

### Phase 2：写入 POC

1. 支持 `insert values`。
2. 写入物理表。
3. 写入全局索引。

验收：

```sql
insert into orders(id, user_id, amount) values(1, 100, 10.5);
```

### Phase 3：全局索引查询

1. 支持非分片键索引查询。
2. 查询全局索引定位 shard。
3. 改写并访问物理表。

验收：

```sql
select * from orders where user_id = 100;
```

### Phase 4：多 shard 只读

1. 支持 `in (...)`。
2. 拆分多个物理 SQL。
3. 归并结果。

## 10. 验证用例

```sql
create table db_0000.orders_0000 (
  id bigint primary key,
  user_id bigint,
  amount decimal(18,2)
) engine=InnoDB;

create table db_0000.orders_0001 like db_0000.orders_0000;

insert into orders values(1, 100, 10.5);
select * from orders where id = 1;
select * from orders where user_id = 100;
update orders set amount = 20 where id = 1;
delete from orders where id = 1;
```

验收标准：

1. 应用 SQL 使用逻辑表名。
2. MySQL 实际访问物理表。
3. 单 shard 查询结果正确。
4. 不支持的 SQL 能给出明确错误。

## 11. 优点

1. POC 速度最快。
2. 不需要先实现新存储引擎。
3. 可以快速验证路由元数据和全局索引模型。
4. 便于和传统 proxy 方案做效果对比。

## 12. 缺点与风险

1. SQL 语法覆盖面极难做全。
2. 子查询、join、prepare、视图等场景复杂。
3. 改写后权限、错误码、执行计划可能和原生 MySQL 不一致。
4. 多 shard 查询结果归并会不断侵入 executor。
5. 长期维护成本高。

## 13. 与当前 Proxy 主线的关系

本方案中的 SQL 识别、路由和改写思路可以作为当前 `mysql-cds-proxy` 的技术参考：

1. 先验证逻辑表、路由元数据、全局索引是否可行。
2. 再把稳定逻辑沉淀到独立 proxy 的 SQL Parser、Route Planner 和 SQL Rewriter 模块。
3. 避免进入 MySQL 内核、Handler API 或定制存储引擎路线。

## 14. 结论

本方案仅保留为历史技术对照。当前建议在独立 `mysql-cds-proxy` 中实现最小闭环：逻辑表 SQL 能被自动路由到物理表；验证成功后继续增强 proxy，而不是迁移到 MySQL 内核或 `CDS 虚拟表引擎`。
