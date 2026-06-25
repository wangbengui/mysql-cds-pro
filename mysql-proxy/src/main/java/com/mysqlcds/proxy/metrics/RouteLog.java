package com.mysqlcds.proxy.metrics;

import com.mysqlcds.proxy.planner.RoutePlan;

import java.util.logging.Logger;

public final class RouteLog {
    private static final Logger LOGGER = Logger.getLogger(RouteLog.class.getName());

    private RouteLog() {
    }

    public static void log(long connectionId, RoutePlan routePlan, long proxyCostMs, long backendCostMs) {
        LOGGER.info("conn_id=" + connectionId
                + " sql_type=" + routePlan.getSqlType()
                + " logical_table=" + routePlan.getLogicalSchema() + "." + routePlan.getLogicalTable()
                + " route_type=" + routePlan.getRouteType()
                + " target_shards=" + routePlan.getTargetShards().size()
                + " global_index_used=" + routePlan.isGlobalIndexUsed()
                + " proxy_cost_ms=" + proxyCostMs
                + " backend_cost_ms=" + backendCostMs);
    }
}
