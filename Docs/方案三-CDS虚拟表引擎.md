# 方案三：CDS 虚拟表引擎

> 当前状态：历史备选和技术对照，不作为当前实施路线。最新约束是不绑定 MySQL 版本、不修改 MySQL 源码、不改 MySQL 内核，因此不新增 `ENGINE=CDS`、不实现 `ha_cds`、不维护定制 MySQL 分支。

## 1. 方案定位

本方案新增一个 MySQL 存储引擎，例如 `ENGINE=CDS`。应用看到的是逻辑表，CDS 引擎内部负责把逻辑读写路由到多个本机或远端 InnoDB 物理表。

该方案曾是内核改造方向下较推荐的工程路线。但在当前最新约束下，推荐主线已经调整为独立 `mysql-cds-proxy` 中间件。

## 2. 核心能力

1. 新增 `storage/cds` 存储引擎。
2. 逻辑表使用 `ENGINE=CDS`。
3. 真实数据仍存储在 InnoDB 物理表。
4. CDS Handler 负责路由、读写转发和结果归并。
5. 全局索引和路由元数据使用系统表保存。
6. 单实例、多物理表、多实例分片逐步演进。

## 3. 架构图

```mermaid
flowchart TD
    APP[Application] --> MYSQL[MySQL Server]
    MYSQL --> SQL[Parser / Optimizer]
    SQL --> HCDS[ha_cds Handler]

    HCDS --> META[mysql_cds Metadata]
    HCDS --> GIDX[Global Index]

    HCDS --> L1[Local InnoDB orders_0000]
    HCDS --> L2[Local InnoDB orders_0001]
    HCDS --> R1[Remote MySQL Instance 1]
    HCDS --> R2[Remote MySQL Instance 2]
```

## 4. 使用形态

应用创建逻辑表：

```sql
create table orders (
  id bigint primary key,
  user_id bigint not null,
  amount decimal(18,2),
  key idx_user_id(user_id)
) engine=CDS;
```

CDS 内部管理物理表：

```text
db_0000.orders_0000 engine=InnoDB
db_0000.orders_0001 engine=InnoDB
db_0001.orders_0000 engine=InnoDB
db_0001.orders_0001 engine=InnoDB
```

应用查询仍然访问逻辑表：

```sql
select * from orders where id = 1;
select * from orders where user_id = 100;
```

## 5. Handler 接口设计

CDS 存储引擎需要实现 MySQL Handler API 的关键方法：

1. `open()`：打开逻辑表，加载路由元数据。
2. `close()`：释放路由上下文。
3. `write_row()`：插入时选择 shard 并写物理表。
4. `update_row()`：定位旧行，执行物理更新，维护全局索引。
5. `delete_row()`：定位旧行，执行物理删除，清理全局索引。
6. `index_read()`：按主键或全局索引定位 shard。
7. `rnd_init()`：初始化全 shard 扫描。
8. `rnd_next()`：多 shard 顺序读取。
9. `records_in_range()`：给 optimizer 返回成本估算。

## 6. MySQL 源码改造点

建议新增：

```text
storage/cds/
  CMakeLists.txt
  ha_cds.h
  ha_cds.cc
  cds_metadata.h
  cds_metadata.cc
  cds_router.h
  cds_router.cc
  cds_global_index.h
  cds_global_index.cc
```

需要接入：

1. `storage/CMakeLists.txt`：注册新存储引擎目录。
2. `sql/handler.h`：理解 Handler API，不建议初期改公共接口。
3. `sql/handler.cc`：调试 handler 调用链。
4. `mysql-test/`：新增回归测试。
5. `Docs/`：维护使用和限制文档。

## 7. 路由规则

第一版建议支持：

1. Hash 路由：`hash(pk) % shard_count`。
2. Range 路由：按主键范围映射 shard。
3. Global index 路由：通过任意索引字段定位 shard。

路由结果：

```text
RouteResult {
  shard_id
  physical_schema
  physical_table
  remote_host
  remote_port
}
```

## 8. 元数据设计

```sql
create database if not exists mysql_cds;

create table mysql_cds.cds_table (
  logical_schema varchar(64) not null,
  logical_table varchar(64) not null,
  route_type varchar(32) not null,
  route_column varchar(64),
  shard_count int not null,
  primary key(logical_schema, logical_table)
);

create table mysql_cds.cds_shard (
  logical_schema varchar(64) not null,
  logical_table varchar(64) not null,
  shard_id int not null,
  node_type varchar(16) not null,
  host varchar(255),
  port int,
  physical_schema varchar(64) not null,
  physical_table varchar(64) not null,
  primary key(logical_schema, logical_table, shard_id)
);
```

## 9. 实施阶段

### Phase 1：空引擎插件

1. 新建 `storage/cds`。
2. 注册 `ENGINE=CDS`。
3. 支持 `show engines` 看到 CDS。
4. `create table ... engine=CDS` 成功。

验收：

```sql
show engines;
create table t1(id bigint primary key) engine=CDS;
```

### Phase 2：本机单物理表转发

1. 逻辑表映射到一个 InnoDB 物理表。
2. `write_row()` 转发到物理表。
3. `index_read()` 查询物理表。

验收：

```sql
insert into orders values(1, 100, 10.5);
select * from orders where id = 1;
```

### Phase 3：本机多物理表路由

1. 根据主键 hash 选择物理表。
2. 支持多个物理表写入。
3. 支持按主键定位查询。
4. 支持全 shard scan。

验收：

1. 插入 1000 行。
2. 数据分布在多个物理表。
3. 按主键查询只访问一个物理表。

### Phase 4：全局索引

1. 增加全局索引表。
2. `insert/update/delete` 维护全局索引。
3. `index_read()` 支持非分片键定位。

验收：

```sql
select * from orders where user_id = 100;
```

### Phase 5：远端 shard

1. 增加远端连接池。
2. 支持远端 MySQL 协议访问。
3. 单 shard 写入支持事务。
4. 多 shard 只读查询做结果归并。

## 10. 验证用例

基础验证：

```sql
create table orders (
  id bigint primary key,
  user_id bigint not null,
  amount decimal(18,2),
  key idx_user_id(user_id)
) engine=CDS;

insert into orders values(1, 100, 10.5);
select * from orders where id = 1;
select * from orders where user_id = 100;
update orders set amount = 20 where id = 1;
delete from orders where id = 1;
```

物理验证：

```sql
select count(*) from db_0000.orders_0000;
select count(*) from db_0000.orders_0001;
select * from mysql_cds.cds_global_index;
```

## 11. 优点

1. 与 MySQL 存储引擎扩展模型匹配。
2. 对 parser 和 optimizer 初期侵入较小。
3. 可以本机多表先验证，再扩展多实例。
4. 真实存储仍用 InnoDB，数据可靠性基础较好。
5. 适合持续迭代和回归测试。

## 12. 缺点与风险

1. Handler 层拿到的 SQL 语义有限，复杂谓词处理不如 SQL 层直接。
2. Optimizer 成本估算需要逐步适配。
3. 跨 shard join、group by、order by 需要额外执行器能力。
4. 远端访问需要处理连接池、错误重试、超时、事务语义。
5. 和 InnoDB 物理表之间的元数据一致性需要严格约束。

## 13. CentOS 7.9 注意事项

本方案当前不实施，因此不再要求在 CentOS 7.9 上编译 MySQL 源码或验证 CDS Handler。CentOS 7.9 落地验证应以 Java 8 `mysql-cds-proxy`、标准 MySQL 后端和 systemd 部署为准。

## 14. 结论

本方案仅保留为历史技术对照。当前主线是独立 proxy 中间件，后端 MySQL 可以是任意兼容的标准版本。
