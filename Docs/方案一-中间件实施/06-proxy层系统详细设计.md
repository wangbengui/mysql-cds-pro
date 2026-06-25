# Proxy 层系统详细设计

## 1. 设计目标

`mysql-cds-proxy` 必须使用 Java 实现，并尽量兼容 Java 8。本文给出 proxy 层第一版开发的系统详细设计。

第一版目标：

1. Java 应用通过 MySQL JDBC 连接 proxy。
2. Proxy 使用 Java 8 编译运行。
3. Proxy 监听 MySQL 协议端口。
4. Proxy 解析 SQL 并识别逻辑表。
5. Proxy 根据元数据和全局索引生成路由计划。
6. Proxy 改写 SQL 并转发到后端 MySQL。
7. Proxy 支持基础 `insert/select/update/delete`。
8. Proxy 对不支持 SQL 返回明确错误。
9. Proxy 不修改 MySQL 源码和内核。

## 2. Java 8 技术约束

第一版按照 Java 8 兼容设计：

1. 源码级别：`sourceCompatibility = 1.8` 或 Maven `maven.compiler.source=1.8`。
2. 不使用 Java 9+ 模块系统。
3. 不使用 `var`、record、sealed class、switch expression、virtual thread。
4. 并发模型使用 Java 8 线程池、Netty EventLoop 或 NIO。
5. 配置文件使用 YAML 或 properties。
6. 打包为可执行 tar 包或 fat jar。

推荐基础组件：

1. 网络协议层：Netty 4.1.x。
2. 后端 JDBC：MySQL Connector/J 8.x，运行时兼容 Java 8 的版本。
3. 连接池：HikariCP 3.x 或 Druid，优先选择 Java 8 兼容版本。
4. SQL Parser：优先选择 Java 可用的 MySQL SQL parser，例如 Apache ShardingSphere SQL Parser 或 Druid SQL Parser。
5. 日志：SLF4J + Logback。
6. 构建：Maven 或 Gradle，建议 Maven，便于 CentOS 7.9 企业环境落地。

## 3. 总体架构

```mermaid
flowchart TD
    Client[Java / MySQL Client] --> Protocol[MySQL Protocol Server]
    Protocol --> Session[Session Manager]
    Session --> Dispatcher[Command Dispatcher]
    Dispatcher --> Parser[SQL Parser]
    Parser --> Planner[Route Planner]
    Planner --> Meta[Metadata Manager]
    Planner --> GIndex[Global Index Manager]
    Planner --> Rewriter[SQL Rewriter]
    Rewriter --> Executor[Shard Executor]
    Executor --> Pool[Backend DataSource Manager]
    Pool --> Backend[Backend MySQL]
    Executor --> Merger[Result Merger]
    Merger --> Protocol
```

## 4. 工程目录

```text
middleware/mysql-cds-proxy/
  pom.xml
  bin/
    start.sh
    stop.sh
  conf/
    proxy.yaml
    logback.xml
  sql/
    init_metadata.sql
    init_shards.sql
  src/
    main/
      java/
        com/mysqlcds/proxy/
          Bootstrap.java
          config/
          protocol/
          session/
          dispatcher/
          parser/
          planner/
          metadata/
          globalindex/
          rewriter/
          executor/
          backend/
          merger/
          error/
          metrics/
          admin/
      resources/
    test/
      java/
        com/mysqlcds/proxy/
```

## 5. Maven 编译约束

```xml
<properties>
  <maven.compiler.source>1.8</maven.compiler.source>
  <maven.compiler.target>1.8</maven.compiler.target>
  <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
</properties>
```

建议使用 Maven Shade 或 assembly 打包：

```text
mysql-cds-proxy-${version}.tar.gz
```

包结构：

```text
mysql-cds-proxy/
  lib/
  conf/
  bin/
  sql/
```

## 6. 核心类设计

### 6.1 ProxyConfig

```java
public final class ProxyConfig {
    private ProxySection proxy;
    private MetadataSection metadata;
    private BackendSection backend;
    private SqlPolicy sqlPolicy;
}

public final class ProxySection {
    private String listen;
    private String defaultSchema;
    private String logLevel;
}

public final class MetadataSection {
    private String jdbcUrl;
    private String username;
    private String password;
    private int refreshIntervalSeconds;
}

public final class SqlPolicy {
    private boolean allowBroadcastSelect;
    private boolean allowCrossShardUpdate;
    private boolean allowCrossShardDelete;
    private boolean allowCrossShardTransaction;
}
```

### 6.2 LogicalTable

```java
public final class LogicalTable {
    private String logicalSchema;
    private String logicalTable;
    private String routeType;
    private String routeColumn;
    private int shardCount;
    private String status;
    private List<GlobalIndexDef> indexes;
}
```

### 6.3 Shard

```java
public final class Shard {
    private String logicalSchema;
    private String logicalTable;
    private int shardId;
    private String nodeName;
    private String physicalSchema;
    private String physicalTable;
    private String status;
}
```

### 6.4 RoutePlan

```java
public final class RoutePlan {
    private SqlType sqlType;
    private RouteType routeType;
    private String logicalSchema;
    private String logicalTable;
    private List<Shard> targetShards;
    private List<String> rewrittenSql;
    private boolean needMerge;
    private boolean globalIndexUsed;
    private String rejectReason;
}

public enum RouteType {
    SINGLE_SHARD,
    MULTI_SHARD,
    BROADCAST,
    REJECT
}
```

### 6.5 SessionState

```java
public final class SessionState {
    private long connectionId;
    private String user;
    private String currentSchema;
    private boolean autocommit = true;
    private boolean inTransaction = false;
    private Integer transactionShardId;
}
```

## 7. 请求处理流程

### 7.1 COM_QUERY 主流程

```text
1. protocol 读取 COM_QUERY。
2. dispatcher 判断命令类型。
3. parser 解析 SQL AST。
4. planner 生成 RoutePlan。
5. 如果 RoutePlan=REJECT，返回错误。
6. rewriter 生成物理 SQL。
7. executor 选择后端 DataSource 执行。
8. merger 处理结果。
9. protocol 返回 MySQL 响应包。
```

### 7.2 Select by Primary Key

```text
select * from orders where id = 1
  -> extract table orders
  -> extract predicate id = 1
  -> find route column id
  -> shard_id = hash(1) % shard_count
  -> rewrite table
  -> execute one backend SQL
```

### 7.3 Select by Global Index

```text
select * from orders where user_id = 100
  -> extract table orders
  -> user_id is global index
  -> query cds_global_index
  -> get shard_id
  -> rewrite table
  -> execute one backend SQL
```

### 7.4 Insert

```text
insert into orders(id, user_id, amount) values(1, 100, 10.5)
  -> extract values
  -> route by id
  -> begin backend transaction
  -> insert physical table
  -> insert global index
  -> commit
```

### 7.5 Update

第一版只支持能定位单 shard 的 update。

```text
update orders set amount = 20 where id = 1
  -> route by id
  -> execute physical update
```

如果更新全局索引字段：

```text
update orders set user_id = 200 where id = 1
  -> select old row for update
  -> update physical table
  -> delete old global index
  -> insert new global index
  -> commit
```

### 7.6 Delete

```text
delete from orders where id = 1
  -> route by id
  -> select old row for update
  -> delete physical table
  -> delete global index
  -> commit
```

## 8. 模块详细设计

### 8.1 config

职责：

1. 读取 YAML。
2. 校验必填字段。
3. 提供不可变配置对象。

接口：

```java
public interface ConfigLoader {
    ProxyConfig load(String path);
}

public interface ConfigValidator {
    void validate(ProxyConfig config);
}
```

### 8.2 protocol

职责：

1. 监听 TCP。
2. 完成 MySQL handshake。
3. 解析基础命令。
4. 返回 OK、ERR、ResultSet。

第一版支持：

1. COM_QUERY
2. COM_PING
3. COM_QUIT

第一版暂不支持：

1. COM_STMT_PREPARE
2. COM_STMT_EXECUTE
3. LOAD DATA
4. SSL 握手

### 8.3 session

职责：

1. 保存连接状态。
2. 处理 `use db`。
3. 记录事务状态。
4. 限制跨 shard 事务。

规则：

1. 一个事务第一次访问 shard 后绑定 `transactionShardId`。
2. 后续访问不同 shard 直接拒绝。
3. autocommit 模式每条写 SQL 独立事务。

### 8.4 parser

职责：

1. SQL 转 AST。
2. 提取 SQL 类型。
3. 提取逻辑表。
4. 提取 where 等值谓词。
5. 提取 insert 字段和值。

输出：

```java
public final class ParsedSql {
    private String rawSql;
    private SqlType sqlType;
    private List<TableRef> tables;
    private List<Predicate> predicates;
    private List<InsertRow> insertRows;
    private List<SetColumn> setColumns;
}
```

约束：

1. 不做字符串替换。
2. 不支持 SQL 直接返回 `UnsupportedSqlException`。
3. join 第一版拒绝。

### 8.5 metadata

职责：

1. 从 MySQL 加载元数据。
2. 缓存逻辑表。
3. 缓存 shard 映射。
4. 缓存全局索引定义。
5. 支持定时刷新。

接口：

```java
public interface MetadataManager {
    Optional<LogicalTable> getTable(String schema, String table);
    Optional<Shard> getShard(String schema, String table, int shardId);
    List<Shard> listShards(String schema, String table);
    void refresh();
}
```

Java 8 没有 `var`，`Optional` 可用，但禁止使用 Java 9+ API。

### 8.6 planner

职责：

1. 根据 `ParsedSql` 生成 `RoutePlan`。
2. 判断单 shard、多 shard、广播或拒绝。
3. 决定是否需要全局索引。

核心算法：

```text
if table not managed:
  passthrough or reject by policy
if SQL has route column equality:
  hash route
else if SQL has global index equality:
  global index route
else if select and broadcast allowed:
  broadcast
else:
  reject
```

写操作规则：

1. insert 必须能计算单 shard。
2. update 必须能定位单 shard。
3. delete 必须能定位单 shard。
4. 跨 shard 写默认拒绝。

### 8.7 globalindex

职责：

1. 查询全局索引定位 shard。
2. insert 写全局索引。
3. update 维护旧索引和新索引。
4. delete 删除索引。

接口：

```java
public interface GlobalIndexService {
    List<IndexEntry> lookup(LookupKey key);
    void insertEntries(Connection txConnection, List<IndexEntry> entries) throws SQLException;
    void deleteEntries(Connection txConnection, List<IndexEntry> entries) throws SQLException;
}
```

一致性要求：

1. 单实例模式下必须与业务表同事务提交。
2. 唯一索引依赖 MySQL 唯一约束。
3. 失败必须 rollback。

### 8.8 rewriter

职责：

1. 将逻辑 schema/table 改写为物理 schema/table。
2. 保留原 where 条件。
3. 生成一条或多条物理 SQL。

接口：

```java
public interface SqlRewriter {
    List<String> rewrite(ParsedSql parsedSql, RoutePlan routePlan);
}
```

约束：

1. 基于 AST 改写。
2. 不允许简单字符串替换。
3. 改写后 SQL 必须带物理 schema。

### 8.9 backend

职责：

1. 管理后端 MySQL DataSource。
2. 按 node name 获取 DataSource。
3. 支持连接超时。
4. 支持健康检查。

接口：

```java
public interface BackendDataSourceManager {
    DataSource getDataSource(String nodeName);
    boolean ping(String nodeName);
}
```

### 8.10 executor

职责：

1. 执行单 shard SQL。
2. 并发执行多 shard SQL。
3. 控制事务。
4. 返回结果集或 OK 包。

规则：

1. 单 shard 写操作在一个后端事务内执行。
2. 多 shard select 可以并发。
3. 多 shard update/delete 拒绝。

### 8.11 merger

职责：

1. 单 shard 结果直接返回。
2. 多 shard select 拼接结果。
3. `count(*)` 后续可求和。

第一版限制：

1. 不支持跨 shard order by。
2. 不支持跨 shard group by。
3. 不支持 join。

## 9. 错误码设计

建议统一返回 MySQL `HY000` 通用错误，同时 message 带明确原因。

```text
ERROR 1105 (HY000): mysql-cds-proxy rejected SQL: no route condition found for app.orders
ERROR 1105 (HY000): mysql-cds-proxy rejected SQL: cross shard update is disabled
ERROR 1105 (HY000): mysql-cds-proxy backend error: node_0 unavailable
ERROR 1105 (HY000): mysql-cds-proxy global index conflict: idx_user_id
```

内部异常：

```java
public class UnsupportedSqlException extends RuntimeException {}
public class NoRouteException extends RuntimeException {}
public class CrossShardWriteException extends RuntimeException {}
public class BackendUnavailableException extends RuntimeException {}
```

## 10. 日志与观测

每条 SQL 记录 route log：

```json
{
  "conn_id": 1001,
  "sql_type": "select",
  "logical_table": "app.orders",
  "route_type": "single_shard",
  "target_shards": [1],
  "global_index_used": false,
  "proxy_cost_ms": 2,
  "backend_cost_ms": 5
}
```

指标：

1. QPS
2. SQL 类型计数
3. route type 计数
4. reject 计数
5. backend latency
6. global index lookup latency
7. connection pool usage
8. JVM heap 使用量
9. GC 次数和耗时

## 11. 配置设计

```yaml
proxy:
  listen: "0.0.0.0:3307"
  default_schema: "app"
  log_level: "info"

jvm:
  xms: "512m"
  xmx: "1024m"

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

## 12. 第一版开发顺序

1. Maven 工程初始化。
2. 配置加载。
3. 后端 DataSource 管理。
4. MySQL 协议入口。
5. `select 1` 透传。
6. 元数据加载。
7. SQL parser。
8. 主键 select 路由。
9. insert 路由。
10. 全局索引写入。
11. 全局索引查询。
12. update/delete。
13. 拒绝策略。
14. 日志和指标。
15. systemd 部署包。

## 13. 集成测试设计

### 13.1 测试环境

```text
proxy: 127.0.0.1:3307
mysql: 127.0.0.1:3306
schema: mysql_cds, db_0000, db_0001
java: 1.8
```

### 13.2 测试用例

1. 启动 proxy。
2. MySQL client 连接 proxy。
3. `select 1`。
4. insert 逻辑表。
5. 检查物理表落片。
6. 检查全局索引写入。
7. select by primary key。
8. select by global index。
9. update by primary key。
10. delete by primary key。
11. 不支持 SQL 被拒绝。

## 14. 完成定义

Proxy 层第一版完成标准：

1. Java 8 可编译。
2. Java 8 可运行。
3. Java/MySQL client 能连接 proxy。
4. 基础 DML 可走逻辑表。
5. 主键路由正确。
6. 全局索引路由正确。
7. 写入和索引在同事务内提交。
8. 不支持 SQL 明确拒绝。
9. route log 可观测。
10. CentOS 7.9 VM 可部署运行。
11. 后端 MySQL 无源码改造。
