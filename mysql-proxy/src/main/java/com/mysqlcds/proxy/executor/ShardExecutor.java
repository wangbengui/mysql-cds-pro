package com.mysqlcds.proxy.executor;

import com.mysqlcds.proxy.planner.RoutePlan;

public interface ShardExecutor {
    ExecutionResult execute(RoutePlan routePlan);
}
