package com.mysqlcds.proxy.metadata;

import java.util.List;
import java.util.Optional;

public interface MetadataManager {
    Optional<LogicalTable> getTable(String schema, String table);

    Optional<Shard> getShard(String schema, String table, int shardId);

    List<Shard> listShards(String schema, String table);

    void refresh();
}
