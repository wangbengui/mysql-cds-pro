# mysql-cds-proxy

Java 8 compatible MySQL sharding proxy for MySQL CDS Pro.

## Current Scope

This module is the implementation root for scheme one:

- standard MySQL backend
- standalone proxy process
- route metadata
- global index
- no MySQL source or kernel modification

The current code provides the first engineering skeleton:

- Maven Java 8 project
- immutable config model
- minimal config loader and validator
- Netty 4.1.x protocol server boundary
- HikariCP backend connection manager
- ShardingSphere SQL Parser adapter
- parser/planner/rewriter/executor metadata contracts
- metadata and global index domain models
- initial metadata and shard SQL scripts

## Not Implemented Yet

The following items are intentionally not faked:

- MySQL protocol handshake
- COM_QUERY packet decoding
- SQL table and predicate extraction from parsed AST
- route planning algorithm
- SQL rewrite
- backend execution
- MySQL result packet encoding

These should be implemented incrementally according to `Docs/方案一-中间件实施/06-proxy层系统详细设计.md`.

## Build

```bash
mvn -DskipTests package
```

## Run

```bash
bin/start.sh
```
