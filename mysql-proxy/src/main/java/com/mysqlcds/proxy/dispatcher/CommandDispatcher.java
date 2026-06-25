package com.mysqlcds.proxy.dispatcher;

import com.mysqlcds.proxy.executor.ExecutionResult;
import com.mysqlcds.proxy.session.SessionState;

public interface CommandDispatcher {
    ExecutionResult dispatch(SessionState sessionState, String sql);
}
