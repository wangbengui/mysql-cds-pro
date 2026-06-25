# CentOS 7.9 落地验证方案

## 1. 验证目标

本验证方案面向 VM + CentOS 7.9 环境，目标是验证方案一的非侵入式中间件路线是否可落地。

验证结论需要回答：

1. 不改 MySQL 源码，是否可以实现逻辑表到物理表路由。
2. `mysql-cds-proxy` 是否可以代理 MySQL 协议。
3. 全局索引是否可以支持非分片键查询。
4. 基础 DML 是否可以正确维护业务表和全局索引。
5. 常见故障是否可观测、可恢复。

## 2. VM 配置建议

最低配置：

1. CPU：4 核。
2. 内存：8 GB。
3. 磁盘：80 GB。
4. OS：CentOS 7.9 x86_64。

推荐配置：

1. CPU：8 核。
2. 内存：16 GB。
3. 磁盘：100 GB SSD。

## 3. 软件版本建议

第一版中间件不要求编译任何 MySQL 源码，也不绑定具体 MySQL 版本。后端 MySQL 可以使用任意可兼容的标准 MySQL 版本。

建议：

1. JDK：Java 8，建议 OpenJDK 1.8。
2. Maven：3.6+。
3. MySQL：任意可兼容的标准 MySQL 版本。
4. sysbench：1.0+。
5. git。
6. make。
7. systemd。

选择标准 MySQL 的理由：

1. 验证中间件不依赖定制 MySQL。
2. CentOS 7.9 上只需要安装可用的标准 MySQL 版本。
3. 如果后端 MySQL 可替换，说明架构耦合度低。

## 4. 部署拓扑

### 4.1 最小拓扑

一台 VM，启动一个 MySQL 实例：

```text
mysql-cds-proxy : 3307
mysql backend   : 3306
```

物理分片使用不同 schema/table：

```text
db_0000.orders_0000
db_0000.orders_0001
db_0001.orders_0000
db_0001.orders_0001
```

### 4.2 多实例拓扑

一台 VM，启动多个 MySQL 实例：

```text
mysql-cds-proxy : 3307
mysql node 0    : 33061
mysql node 1    : 33062
mysql node 2    : 33063
```

第一阶段先使用最小拓扑，验证成功后再进入多实例拓扑。

## 5. 目录规划

```text
/opt/mysql-cds/
  bin/
    start.sh
    stop.sh
  lib/
    mysql-cds-proxy.jar
  conf/
    proxy.yaml
    logback.xml
  logs/
    proxy.log
  run/
    proxy.pid
  sql/
    init_metadata.sql
    init_shards.sql
```

## 6. 后端 MySQL 初始化

### 6.1 元数据库

```sql
create database if not exists mysql_cds;
```

### 6.2 业务分片库

```sql
create database if not exists db_0000;
create database if not exists db_0001;
```

### 6.3 物理表

```sql
create table db_0000.orders_0000 (
  id bigint not null,
  user_id bigint not null,
  amount decimal(18,2) not null,
  create_time timestamp not null default current_timestamp,
  primary key(id),
  key idx_user_id(user_id)
) engine=InnoDB;

create table db_0000.orders_0001 like db_0000.orders_0000;
create table db_0001.orders_0000 like db_0000.orders_0000;
create table db_0001.orders_0001 like db_0000.orders_0000;
```

### 6.4 CDS 元数据

```sql
create table mysql_cds.cds_table (
  logical_schema varchar(64) not null,
  logical_table varchar(64) not null,
  route_type varchar(32) not null,
  route_column varchar(64) not null,
  shard_count int not null,
  status varchar(16) not null default 'ACTIVE',
  primary key(logical_schema, logical_table)
);

create table mysql_cds.cds_shard (
  logical_schema varchar(64) not null,
  logical_table varchar(64) not null,
  shard_id int not null,
  node_name varchar(64) not null,
  physical_schema varchar(64) not null,
  physical_table varchar(64) not null,
  status varchar(16) not null default 'ACTIVE',
  primary key(logical_schema, logical_table, shard_id)
);

create table mysql_cds.cds_index_def (
  logical_schema varchar(64) not null,
  logical_table varchar(64) not null,
  index_name varchar(64) not null,
  index_columns varchar(512) not null,
  unique_flag tinyint not null default 0,
  status varchar(16) not null default 'ACTIVE',
  primary key(logical_schema, logical_table, index_name)
);

create table mysql_cds.cds_global_index (
  logical_schema varchar(64) not null,
  logical_table varchar(64) not null,
  index_name varchar(64) not null,
  index_value_hash binary(32) not null,
  index_value varbinary(1024) not null,
  shard_id int not null,
  primary_key_hash binary(32) not null,
  primary_key_value varbinary(1024) not null,
  update_time timestamp not null default current_timestamp on update current_timestamp,
  primary key(logical_schema, logical_table, index_name, index_value_hash, primary_key_hash),
  key idx_pk(logical_schema, logical_table, primary_key_hash),
  key idx_shard(logical_schema, logical_table, shard_id)
);
```

### 6.5 路由数据

```sql
insert into mysql_cds.cds_table
  (logical_schema, logical_table, route_type, route_column, shard_count)
values
  ('app', 'orders', 'hash', 'id', 4);

insert into mysql_cds.cds_shard
  (logical_schema, logical_table, shard_id, node_name, physical_schema, physical_table)
values
  ('app', 'orders', 0, 'node_0', 'db_0000', 'orders_0000'),
  ('app', 'orders', 1, 'node_0', 'db_0000', 'orders_0001'),
  ('app', 'orders', 2, 'node_0', 'db_0001', 'orders_0000'),
  ('app', 'orders', 3, 'node_0', 'db_0001', 'orders_0001');

insert into mysql_cds.cds_index_def
  (logical_schema, logical_table, index_name, index_columns, unique_flag)
values
  ('app', 'orders', 'idx_user_id', 'user_id', 0);
```

## 7. Proxy 配置

`/opt/mysql-cds/conf/proxy.yaml`：

```yaml
proxy:
  listen: "0.0.0.0:3307"
  default_schema: "app"
  log_level: "info"

metadata:
  jdbc_url: "jdbc:mysql://127.0.0.1:3306/mysql_cds?useSSL=false&serverTimezone=Asia/Shanghai"
  username: "root"
  password: "root"
  refresh_interval_seconds: 10

backend:
  pools:
    - name: "node_0"
      jdbc_url: "jdbc:mysql://127.0.0.1:3306/?useSSL=false&serverTimezone=Asia/Shanghai"
      username: "root"
      password: "root"
      max_pool_size: 32
      min_idle: 8

sql_policy:
  allow_broadcast_select: false
  allow_cross_shard_update: false
  allow_cross_shard_delete: false
  allow_cross_shard_transaction: false
```

## 8. systemd 服务

`/etc/systemd/system/mysql-cds-proxy.service`：

```ini
[Unit]
Description=MySQL CDS Proxy
After=network.target mysqld.service

[Service]
Type=simple
User=mysqlcds
Group=mysqlcds
Environment="JAVA_OPTS=-Xms512m -Xmx1024m"
ExecStart=/opt/mysql-cds/bin/start.sh
Restart=always
RestartSec=3
LimitNOFILE=65535

[Install]
WantedBy=multi-user.target
```

启动：

```bash
systemctl daemon-reload
systemctl enable mysql-cds-proxy
systemctl start mysql-cds-proxy
systemctl status mysql-cds-proxy
```

## 9. 功能验证

### 9.1 连接验证

```bash
mysql -h127.0.0.1 -P3307 -uroot -proot app
```

预期：

```sql
select 1;
```

返回正常。

### 9.2 Insert 路由验证

```sql
insert into orders(id, user_id, amount) values(1, 100, 10.50);
insert into orders(id, user_id, amount) values(2, 101, 20.50);
insert into orders(id, user_id, amount) values(3, 102, 30.50);
```

后端检查：

```sql
select count(*) from db_0000.orders_0000;
select count(*) from db_0000.orders_0001;
select count(*) from db_0001.orders_0000;
select count(*) from db_0001.orders_0001;
```

预期：数据分布到不同物理表。

### 9.3 主键查询验证

```sql
select * from orders where id = 1;
```

预期：

1. Proxy 日志显示单 shard 路由。
2. 返回正确数据。

### 9.4 全局索引查询验证

```sql
select * from orders where user_id = 100;
```

预期：

1. Proxy 先查询 `cds_global_index`。
2. 通过索引定位 shard。
3. 返回正确数据。

### 9.5 Update 验证

```sql
update orders set amount = 99.99 where id = 1;
select * from orders where id = 1;
```

预期：目标物理表数据更新。

### 9.6 Delete 验证

```sql
delete from orders where id = 1;
select * from orders where id = 1;
select * from orders where user_id = 100;
```

预期：

1. 业务表数据删除。
2. 全局索引删除。
3. 两个查询均返回空。

### 9.7 拒绝策略验证

```sql
select * from orders;
update orders set amount = 1 where amount > 10;
delete from orders;
```

预期：返回明确错误，不允许误操作。

## 10. 性能验证

### 10.1 点查压测

使用 sysbench 或自定义脚本：

1. 预写入 10 万行。
2. 按主键随机查询。
3. 记录 QPS、P95、P99。

### 10.2 全局索引查询压测

1. 按 `user_id` 随机查询。
2. 比较主键查询和全局索引查询延迟。
3. 观察全局索引库压力。

### 10.3 写入压测

1. 连续 insert。
2. 检查业务表和全局索引记录数是否一致。
3. 观察写放大影响。

## 11. 故障验证

### 11.1 后端 MySQL 停止

操作：

```bash
systemctl stop mysqld
```

预期：

1. Proxy 返回后端不可用错误。
2. Proxy 进程不崩溃。
3. MySQL 恢复后连接池自动恢复。

### 11.2 Proxy 重启

操作：

```bash
systemctl restart mysql-cds-proxy
```

预期：

1. 元数据重新加载。
2. 后续 SQL 正常路由。

### 11.3 全局索引缺失

操作：

1. 手动删除一条 `cds_global_index`。
2. 执行 `select by user_id`。

预期：

1. 查询返回空或索引缺失错误，取决于策略。
2. 修复工具能检测差异。

## 12. 验收标准

功能验收：

1. Proxy 可被 MySQL client 连接。
2. 逻辑表 insert 能写入物理表。
3. 主键查询能单 shard 路由。
4. 全局索引查询能定位 shard。
5. update/delete 能维护全局索引。
6. 不支持 SQL 能明确拒绝。

一致性验收：

1. 插入 N 条，业务表总数等于 N。
2. 全局索引记录数符合索引定义。
3. 删除后业务表和索引均清理。
4. 修复工具能发现人为制造的不一致。

部署验收：

1. systemd 可启动、停止、重启。
2. 日志可查看。
3. 配置可刷新。
4. VM 重启后服务可恢复。

## 13. CentOS 7.9 部署约束

1. 后端使用标准 MySQL。
2. Proxy 使用 Java 8 运行，按 jar/tar 包部署。
3. 单 VM 先模拟多库多表。
4. 多实例验证使用同 VM 多 MySQL 端口。
5. 使用 systemd 管理 proxy 进程。
6. 第一阶段不引入跨实例写事务。

## 14. 结论

本验证方案可以在 CentOS 7.9 VM 上落地，并能以较低风险验证方案一的核心假设。第一版应先完成单实例多库多表闭环，再扩展到多实例和更复杂 SQL。
