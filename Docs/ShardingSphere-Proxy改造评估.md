# ShardingSphere-Proxy 改造评估

## 1. 评估结论

建议优先走“基于 ShardingSphere-Proxy 改造”的路线，再保留当前 `mysql-proxy` 自研工程作为备用验证骨架。

原因：

1. ShardingSphere-Proxy 已经具备 MySQL 协议接入、认证、SQL 解析、路由、SQL 改写、后端执行、结果归并和运维配置能力。
2. 这些能力正是自研 `mysql-proxy` 后续最重的部分，尤其是 MySQL 协议兼容和结果包编码。
3. ShardingSphere 5.5.3 根 `pom.xml` 明确 Java 8 编译目标，符合当前 Java 8 运行环境约束。
4. 你的核心差异能力是“全局索引路由”和“DML 同事务维护全局索引”，这需要改造 ShardingSphere 路由和执行链路，但不需要重写整个 proxy。

当前源码已下载到：

```text
shardingsphere-proxy/
```

该目录与 `mysql-proxy/` 平级，当前检出版本为 ShardingSphere `5.5.3`。

## 2. 与自研 Proxy 的能力重叠

ShardingSphere-Proxy 已覆盖：

1. Netty 服务端启动。
2. MySQL 前端协议。
3. MySQL `COM_QUERY`、prepared statement 等命令处理。
4. SQL Parser 与 SQLStatement 上下文。
5. 分片规则、路由上下文、SQL 改写。
6. 后端 JDBC 执行。
7. 结果集归并和 MySQL 响应包构建。
8. 配置、治理、事务和部分分布式能力。

因此继续自研 MySQL 协议层的投入产出比偏低。自研路线更适合作为理解和验证最小模型，不适合作为优先生产化路线。

## 3. 已定位的关键源码链路

### 3.1 启动和协议入口

```text
proxy/bootstrap/src/main/java/org/apache/shardingsphere/proxy/Bootstrap.java
proxy/frontend/core/src/main/java/org/apache/shardingsphere/proxy/frontend/ShardingSphereProxy.java
proxy/frontend/core/src/main/java/org/apache/shardingsphere/proxy/frontend/netty/ServerHandlerInitializer.java
```

`ShardingSphereProxy` 已经使用 Netty 启动服务端，并根据前端协议类型初始化对应 pipeline。

### 3.2 MySQL COM_QUERY 链路

```text
proxy/frontend/dialect/mysql/src/main/java/org/apache/shardingsphere/proxy/frontend/mysql/command/query/text/query/MySQLComQueryPacketExecutor.java
```

核心流程：

1. 读取 MySQL `COM_QUERY` 包。
2. 调用 `ProxySQLComQueryParser.parse(...)` 得到 `SQLStatement`。
3. 创建 `ProxyBackendHandler`。
4. 执行后端逻辑。
5. 构建 MySQL query/update response packet。

### 3.3 后端执行链路

```text
proxy/backend/core/src/main/java/org/apache/shardingsphere/proxy/backend/connector/StandardDatabaseProxyConnector.java
```

核心位置：

```text
KernelProcessor.generateExecutionContext(...)
```

该方法生成：

1. `RouteContext`
2. SQL rewrite result
3. `ExecutionContext`

然后 proxy 根据 `ExecutionContext` 执行真实后端 SQL。

### 3.4 路由主链路

```text
infra/context/src/main/java/org/apache/shardingsphere/infra/connection/kernel/KernelProcessor.java
infra/route/core/src/main/java/org/apache/shardingsphere/infra/route/engine/SQLRouteEngine.java
features/sharding/core/src/main/java/org/apache/shardingsphere/sharding/route/engine/ShardingSQLRouter.java
features/sharding/core/src/main/java/org/apache/shardingsphere/sharding/route/engine/type/ShardingRouteEngineFactory.java
features/sharding/core/src/main/java/org/apache/shardingsphere/sharding/route/engine/type/standard/ShardingStandardRouteEngine.java
```

路由流程：

```text
KernelProcessor
  -> SQLRouteEngine
  -> ShardingSQLRouter
  -> ShardingConditionEngine
  -> ShardingRouteEngineFactory
  -> ShardingStandardRouteEngine / Complex / Broadcast
  -> RouteContext
```

## 4. 全局索引能力的推荐插入点

推荐优先改造：

```text
features/sharding/core/src/main/java/org/apache/shardingsphere/sharding/route/engine/ShardingSQLRouter.java
```

理由：

1. 这里已经拿到 `QueryContext`、`SQLStatementContext`、`ShardingRule`、逻辑表名和原始 `ShardingConditions`。
2. 当前 ShardingSphere 在没有分片条件时，会进入全库/全表路由。
3. 你的全局索引目标正是在“没有分片键，但有全局索引字段”时，先通过索引表定位 shard，避免全库路由。
4. 在这里补充路由条件后，可以继续复用 ShardingSphere 原有 `ShardingStandardRouteEngine`、SQL 改写、执行和结果归并。

建议新增一个独立模块或类：

```text
features/sharding/core/src/main/java/org/apache/shardingsphere/sharding/globalindex/
```

初始类建议：

```text
GlobalIndexRule
GlobalIndexDefinition
GlobalIndexRouteDecorator
GlobalIndexLookupService
GlobalIndexRouteResult
```

## 5. 推荐改造思路

### 5.1 Select by Global Index

目标 SQL：

```sql
select * from orders where user_id = 100;
```

当 `user_id` 不是分片键，但是注册过的全局索引字段时：

1. 从 `SQLStatementContext` 提取逻辑表和谓词。
2. 判断谓词是否命中全局索引定义。
3. 查询全局索引表，得到 `shard_id` 或物理数据节点。
4. 将全局索引定位结果转换为 `RouteContext` 或补充为 `ShardingCondition`。
5. 复用 ShardingSphere 原有 rewrite 和 execute 链路。

### 5.2 Insert 维护全局索引

目标 SQL：

```sql
insert into orders(id, user_id, amount) values(1, 100, 10.5);
```

推荐接入点在后端执行前后：

```text
StandardDatabaseProxyConnector.doExecute(...)
```

或更下层的 `ProxySQLExecutor` 附近。

第一版建议只支持单 shard insert：

1. ShardingSphere 先生成单 shard `ExecutionContext`。
2. 在同一个后端连接/事务内写业务表。
3. 同事务写 `mysql_cds.cds_global_index`。
4. 全局索引失败则回滚业务写入。

### 5.3 Update/Delete 维护全局索引

第一版只支持能定位单 shard 的 update/delete。

对 update 修改全局索引字段：

1. 先定位 shard。
2. 查询旧行。
3. 更新业务表。
4. 删除旧全局索引。
5. 插入新全局索引。
6. 同事务提交。

对 delete：

1. 先定位 shard。
2. 查询旧行索引字段。
3. 删除业务表。
4. 删除全局索引。
5. 同事务提交。

## 6. 主要风险

1. ShardingSphere 原有分片规则以分片键为核心，全局索引属于新路由维度，需要谨慎接入。
2. 如果直接修改 `ShardingSQLRouter`，后续跟进上游版本会有合并成本。
3. DML 同事务维护全局索引需要确认后端连接和事务边界，不能简单异步补写。
4. 全局索引配置最好不要硬编码，应尽量复用 ShardingSphere 的规则配置体系或新增独立 YAML 配置段。
5. 复杂 SQL、join、子查询、跨 shard update/delete 第一版仍应拒绝或走原有 ShardingSphere 行为，不要扩大支持范围。

## 7. 推荐 POC 步骤

### POC 1：启动 ShardingSphere-Proxy

当前状态：源码检出和 `proxy/bootstrap` 构建已通过。

已执行验证：

```bash
mvn -pl proxy/bootstrap -am -DskipTests -DskipITs -Dcheckstyle.skip=true -Drat.skip=true -Dspotless.check.skip=true package
```

结果：

1. 构建成功，退出码为 0。
2. Maven reactor 能正常解析 `proxy/bootstrap` 及依赖模块。
3. Java 8 编译目标生效。
4. 稀疏检出过程中补充了构建需要的 `database`、`mode`、`jdbc`、`jdbc-dialect`、`agent`、`test`、`distribution` 以及 `features/*` 模块。

目标：

1. 使用 `5.5.3` 源码构建 proxy。
2. Java 8 环境可启动。
3. 配置一个标准 MySQL 后端。
4. MySQL client 可连接 proxy。

### POC 2：标准分片验证

目标：

1. 配置 `orders` 表 hash 分片。
2. 验证 `select * from orders where id = ?` 能单 shard 路由。
3. 验证不带分片键时会触发多 shard 路由。

### POC 3：全局索引路由原型

目标：

1. 增加 `mysql_cds.cds_global_index`。
2. 在 `ShardingSQLRouter` 附近增加全局索引判断。
3. `select * from orders where user_id = ?` 通过全局索引定位单 shard。
4. 验证 rewrite 后只访问目标物理表。

### POC 4：Insert 同事务写索引

目标：

1. `insert into orders(...)` 写入物理表。
2. 同事务写入全局索引表。
3. 人为制造索引写失败，业务写入必须回滚。

### POC 5：Update/Delete 闭环

目标：

1. `update by id` 能维护索引。
2. `delete by id` 能删除索引。
3. `select by user_id` 结果正确。

## 8. 推荐决策

建议暂停继续扩展自研 `mysql-proxy` 的协议层，优先基于 `shardingsphere-proxy` 做 POC。

当前建议：

1. `mysql-proxy/` 保留为最小自研骨架和备选路线。
2. `shardingsphere-proxy/` 作为主评估路线。
3. 先完成 POC 1 和 POC 2，确认源码能构建、能启动、能标准分片。
4. 再做 POC 3，验证全局索引路由是否能以较小改造接入。

如果 POC 3 改造点集中，后续主线切换为 ShardingSphere-Proxy 改造；如果改造点扩散严重，再回到自研 `mysql-proxy`。
