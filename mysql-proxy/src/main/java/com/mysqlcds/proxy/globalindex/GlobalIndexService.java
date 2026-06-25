package com.mysqlcds.proxy.globalindex;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public interface GlobalIndexService {
    List<IndexEntry> lookup(LookupKey key);

    void insertEntries(Connection txConnection, List<IndexEntry> entries) throws SQLException;

    void deleteEntries(Connection txConnection, List<IndexEntry> entries) throws SQLException;
}
