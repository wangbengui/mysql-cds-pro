package com.mysqlcds.proxy.planner;

import com.mysqlcds.proxy.metadata.Shard;

import java.util.Collections;
import java.util.List;

public final class RoutePlan {
    private final SqlType sqlType;
    private final RouteType routeType;
    private final String logicalSchema;
    private final String logicalTable;
    private final List<Shard> targetShards;
    private final List<String> rewrittenSql;
    private final boolean needMerge;
    private final boolean globalIndexUsed;
    private final String rejectReason;

    public RoutePlan(SqlType sqlType,
                     RouteType routeType,
                     String logicalSchema,
                     String logicalTable,
                     List<Shard> targetShards,
                     List<String> rewrittenSql,
                     boolean needMerge,
                     boolean globalIndexUsed,
                     String rejectReason) {
        this.sqlType = sqlType;
        this.routeType = routeType;
        this.logicalSchema = logicalSchema;
        this.logicalTable = logicalTable;
        this.targetShards = Collections.unmodifiableList(targetShards);
        this.rewrittenSql = Collections.unmodifiableList(rewrittenSql);
        this.needMerge = needMerge;
        this.globalIndexUsed = globalIndexUsed;
        this.rejectReason = rejectReason;
    }

    public SqlType getSqlType() {
        return sqlType;
    }

    public RouteType getRouteType() {
        return routeType;
    }

    public String getLogicalSchema() {
        return logicalSchema;
    }

    public String getLogicalTable() {
        return logicalTable;
    }

    public List<Shard> getTargetShards() {
        return targetShards;
    }

    public List<String> getRewrittenSql() {
        return rewrittenSql;
    }

    public boolean isNeedMerge() {
        return needMerge;
    }

    public boolean isGlobalIndexUsed() {
        return globalIndexUsed;
    }

    public String getRejectReason() {
        return rejectReason;
    }
}
