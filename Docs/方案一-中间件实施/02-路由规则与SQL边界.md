# 路由规则与 SQL 边界

## 1. 设计原则

分库分表系统最危险的问题不是“不支持某些 SQL”，而是“看似支持但执行结果不正确”。因此第一版必须坚持以下原则：

1. 能确定路由就执行。
2. 不能确定路由就拒绝。
3. 多 shard 只读可以谨慎支持。
4. 多 shard 写入默认拒绝。
5. 不做字符串级 SQL 替换，必须基于 AST 改写。
6. 所有拒绝都返回清晰错误。

## 2. 路由类型

### 2.1 单 shard 路由

SQL 能定位到唯一 shard。

示例：

```sql
select * from orders where id = 1;
select * from orders where user_id = 100;
update orders set amount = 20 where id = 1;
delete from orders where id = 1;
```

单 shard 是第一版最重要的优化路径。

### 2.2 多 shard 路由

SQL 能定位到多个 shard，但不是全部。

示例：

```sql
select * from orders where id in (1, 2, 3);
```

处理方式：

1. 拆成多个 shard 查询。
2. 并发执行。
3. 归并结果。

第一版只建议支持只读 SQL。

### 2.3 广播路由

SQL 需要访问所有 shard。

示例：

```sql
select count(*) from orders;
```

第一版默认关闭广播。原因：

1. 容易误触发全库扫描。
2. 性能不可控。
3. 结果归并复杂。

可以在配置中对特定逻辑表和特定 SQL 类型打开广播。

### 2.4 拒绝路由

无法保证正确性或性能时拒绝。

示例：

```sql
update orders set amount = amount + 1 where amount > 100;
delete from orders where create_time < '2024-01-01';
select * from orders o join order_items i on o.id = i.order_id;
```

## 3. 路由算法

### 3.1 Hash 路由

适合主键或稳定分片键。

```text
shard_id = hash(route_value) % shard_count
```

要求：

1. route_value 类型稳定。
2. hash 算法固定。
3. shard_count 第一版不动态变化。

### 3.2 Range 路由

适合时间、ID 段等范围分片。

```text
route_value in [start, end) -> shard_id
```

第一版可暂缓实现，因为 range 路由涉及 split、merge 和历史分片维护。

### 3.3 全局索引路由

适合非分片键查询。

流程：

1. 提取索引字段和值。
2. 计算 `index_value_hash`。
3. 查询全局索引表。
4. 得到 shard。
5. 执行物理 SQL。

## 4. 逻辑表到物理表映射

示例：

```text
logical: app.orders

shard 0 -> db_0000.orders_0000
shard 1 -> db_0000.orders_0001
shard 2 -> db_0001.orders_0000
shard 3 -> db_0001.orders_0001
```

改写规则：

1. schema 改写为 `physical_schema`。
2. table 改写为 `physical_table`。
3. 字段名、谓词、limit 保持不变。
4. where 条件不得删除。

## 5. Select 支持边界

### 5.1 支持

```sql
select * from orders where id = 1;
select id, amount from orders where user_id = 100;
select * from orders where id in (1, 2, 3);
select count(*) from orders where id in (1, 2, 3);
```

### 5.2 有条件支持

```sql
select * from orders where id = 1 order by create_time desc limit 10;
```

条件：

1. 单 shard 时可以直接支持。
2. 多 shard 时第一版不支持跨 shard 全局排序。

### 5.3 不支持

```sql
select * from orders;
select * from orders where amount > 100;
select * from orders o join users u on o.user_id = u.id;
select user_id, count(*) from orders group by user_id;
```

原因：

1. 无路由条件。
2. 需要广播扫描。
3. 需要跨 shard join 或聚合。

## 6. Insert 支持边界

### 6.1 支持

```sql
insert into orders(id, user_id, amount) values(1, 100, 10.5);
```

要求：

1. 必须包含主键。
2. 必须包含分片键，除非主键就是分片键。
3. 必须包含需要维护的全局索引字段，或允许索引字段为空。

### 6.2 不支持

```sql
insert into orders(user_id, amount) values(100, 10.5);
insert into orders select * from tmp_orders;
```

原因：

1. 无法计算 shard。
2. `insert select` 涉及复杂源表读取和批量路由。

## 7. Update 支持边界

### 7.1 支持

```sql
update orders set amount = 20 where id = 1;
update orders set amount = 20 where user_id = 100;
```

要求：

1. where 能定位单 shard。
2. 更新全局索引字段时必须维护索引。
3. 更新分片键默认不支持。

### 7.2 不支持

```sql
update orders set amount = amount + 1 where amount > 100;
update orders set id = 2 where id = 1;
```

原因：

1. 第一条无法定位 shard。
2. 第二条修改分片键，涉及迁移数据和索引，第一版不支持。

## 8. Delete 支持边界

### 8.1 支持

```sql
delete from orders where id = 1;
delete from orders where user_id = 100;
```

要求：

1. where 能定位单 shard。
2. 删除前或删除时能得到全局索引字段值。
3. 删除业务表和删除全局索引必须在一致性模型内完成。

### 8.2 不支持

```sql
delete from orders where create_time < '2024-01-01';
delete from orders;
```

原因：

1. 多 shard 大范围删除风险高。
2. 可能造成误删。

## 9. 事务支持边界

### 9.1 支持

单 shard 事务：

```sql
begin;
insert into orders values(1, 100, 10.5);
update orders set amount = 20 where id = 1;
commit;
```

要求：

1. 一个事务内只访问一个 shard。
2. 全局索引与业务表在同一事务可提交范围内。

### 9.2 不支持

跨 shard 事务：

```sql
begin;
update orders set amount = 20 where id = 1;
update orders set amount = 30 where id = 2;
commit;
```

如果 `id=1` 和 `id=2` 路由到不同 shard，第一版拒绝。

## 10. DDL 支持边界

第一版不支持应用直接透明执行：

```sql
create table orders (...);
alter table orders add column remark varchar(255);
drop table orders;
```

建议通过管理工具执行：

```bash
mysql-cds-admin create-table orders.yaml
mysql-cds-admin alter-table orders add-column remark:varchar\(255\)
```

原因：

1. DDL 需要广播到所有物理表。
2. 元数据和物理表必须一致。
3. DDL 失败恢复复杂。

## 11. 错误策略

所有拒绝必须显式返回错误。

示例：

```text
ERROR 1105 (HY000): mysql-cds-proxy rejected SQL: no route condition found for table app.orders
ERROR 1105 (HY000): mysql-cds-proxy rejected SQL: cross shard update is disabled
ERROR 1105 (HY000): mysql-cds-proxy rejected SQL: join is unsupported in v1
```

这样做的科学性：

1. 防止误执行。
2. 让应用明确感知边界。
3. 便于后续逐步扩大支持范围。

## 12. 路由正确性论证

对于一条 SQL，路由正确性的必要条件是：

1. 能识别逻辑表。
2. 能提取确定性谓词。
3. 能根据谓词得到确定 shard 集合。
4. 改写后的物理 SQL 与原逻辑 SQL 在目标 shard 上语义等价。
5. 如果 SQL 需要多个 shard，归并规则必须语义正确。

第一版只支持满足这些条件的 SQL。其他 SQL 拒绝，是为了保证正确性优先于透明性。

## 13. 第一版推荐支持矩阵

```text
SQL 类型       单 shard      多 shard      广播
select         支持          有限支持      默认关闭
insert         支持          不支持        不支持
update         支持          不支持        不支持
delete         支持          不支持        不支持
join           不支持        不支持        不支持
ddl            管理工具      管理工具      管理工具
transaction    单 shard      不支持        不支持
```

## 14. 结论

第一版 SQL 能力边界必须保守。只要能支持核心 OLTP 场景，即按主键、分片键、全局索引字段查询和写入，就已经可以验证方案一的核心价值。
