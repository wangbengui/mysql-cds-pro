package com.mysqlcds.proxy.merger;

import com.mysqlcds.proxy.executor.ExecutionResult;

import java.util.List;

public interface ResultMerger {
    ExecutionResult merge(List<ExecutionResult> results);
}
