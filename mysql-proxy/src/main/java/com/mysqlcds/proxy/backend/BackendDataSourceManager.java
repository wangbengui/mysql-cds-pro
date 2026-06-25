package com.mysqlcds.proxy.backend;

import java.sql.Connection;
import java.sql.SQLException;

public interface BackendDataSourceManager {
    Connection getConnection(String nodeName) throws SQLException;

    boolean ping(String nodeName);
}
