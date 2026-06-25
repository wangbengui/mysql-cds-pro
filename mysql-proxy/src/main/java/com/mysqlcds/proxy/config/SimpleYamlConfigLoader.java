package com.mysqlcds.proxy.config;

import com.mysqlcds.proxy.error.ConfigurationException;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class SimpleYamlConfigLoader implements ConfigLoader {
    public ProxyConfig load(String path) {
        MutableConfig config = new MutableConfig();
        String section = "";
        MutableBackendPool currentPool = null;

        try (BufferedReader reader = new BufferedReader(new FileReader(path))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = stripComment(line).trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                if (!line.startsWith(" ") && trimmed.endsWith(":")) {
                    section = trimmed.substring(0, trimmed.length() - 1);
                    continue;
                }
                if ("backend".equals(section) && trimmed.startsWith("- ")) {
                    currentPool = new MutableBackendPool();
                    config.backendPools.add(currentPool);
                    trimmed = trimmed.substring(2).trim();
                    if (trimmed.isEmpty()) {
                        continue;
                    }
                }
                KeyValue keyValue = parseKeyValue(trimmed);
                if (keyValue == null) {
                    continue;
                }
                apply(config, currentPool, section, keyValue);
            }
        } catch (IOException e) {
            throw new ConfigurationException("failed to read config: " + path, e);
        }

        return config.toProxyConfig();
    }

    private static void apply(MutableConfig config,
                              MutableBackendPool currentPool,
                              String section,
                              KeyValue keyValue) {
        if ("proxy".equals(section)) {
            if ("listen".equals(keyValue.key)) {
                config.listen = keyValue.value;
            } else if ("default_schema".equals(keyValue.key)) {
                config.defaultSchema = keyValue.value;
            } else if ("log_level".equals(keyValue.key)) {
                config.logLevel = keyValue.value;
            }
        } else if ("metadata".equals(section)) {
            if ("jdbc_url".equals(keyValue.key)) {
                config.metadataJdbcUrl = keyValue.value;
            } else if ("username".equals(keyValue.key)) {
                config.metadataUsername = keyValue.value;
            } else if ("password".equals(keyValue.key)) {
                config.metadataPassword = keyValue.value;
            } else if ("refresh_interval_seconds".equals(keyValue.key)) {
                config.refreshIntervalSeconds = parseInt(keyValue.value, keyValue.key);
            }
        } else if ("backend".equals(section) && currentPool != null) {
            applyBackendPool(currentPool, keyValue);
        } else if ("sql_policy".equals(section)) {
            applySqlPolicy(config, keyValue);
        }
    }

    private static void applyBackendPool(MutableBackendPool pool, KeyValue keyValue) {
        if ("name".equals(keyValue.key)) {
            pool.name = keyValue.value;
        } else if ("jdbc_url".equals(keyValue.key)) {
            pool.jdbcUrl = keyValue.value;
        } else if ("username".equals(keyValue.key)) {
            pool.username = keyValue.value;
        } else if ("password".equals(keyValue.key)) {
            pool.password = keyValue.value;
        } else if ("max_pool_size".equals(keyValue.key)) {
            pool.maxPoolSize = parseInt(keyValue.value, keyValue.key);
        } else if ("min_idle".equals(keyValue.key)) {
            pool.minIdle = parseInt(keyValue.value, keyValue.key);
        }
    }

    private static void applySqlPolicy(MutableConfig config, KeyValue keyValue) {
        boolean value = Boolean.parseBoolean(keyValue.value);
        if ("allow_broadcast_select".equals(keyValue.key)) {
            config.allowBroadcastSelect = value;
        } else if ("allow_cross_shard_update".equals(keyValue.key)) {
            config.allowCrossShardUpdate = value;
        } else if ("allow_cross_shard_delete".equals(keyValue.key)) {
            config.allowCrossShardDelete = value;
        } else if ("allow_cross_shard_transaction".equals(keyValue.key)) {
            config.allowCrossShardTransaction = value;
        }
    }

    private static KeyValue parseKeyValue(String trimmed) {
        int index = trimmed.indexOf(':');
        if (index < 0) {
            return null;
        }
        String key = trimmed.substring(0, index).trim();
        String value = unquote(trimmed.substring(index + 1).trim());
        return new KeyValue(key, value);
    }

    private static String stripComment(String line) {
        int index = line.indexOf('#');
        return index >= 0 ? line.substring(0, index) : line;
    }

    private static String unquote(String value) {
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private static int parseInt(String value, String key) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new ConfigurationException(key + " must be an integer: " + value, e);
        }
    }

    private static final class KeyValue {
        private final String key;
        private final String value;

        private KeyValue(String key, String value) {
            this.key = key;
            this.value = value;
        }
    }

    private static final class MutableConfig {
        private String listen;
        private String defaultSchema;
        private String logLevel;
        private String metadataJdbcUrl;
        private String metadataUsername;
        private String metadataPassword;
        private int refreshIntervalSeconds;
        private boolean allowBroadcastSelect;
        private boolean allowCrossShardUpdate;
        private boolean allowCrossShardDelete;
        private boolean allowCrossShardTransaction;
        private final List<MutableBackendPool> backendPools = new ArrayList<MutableBackendPool>();

        private ProxyConfig toProxyConfig() {
            List<BackendPoolConfig> pools = new ArrayList<BackendPoolConfig>();
            for (MutableBackendPool pool : backendPools) {
                pools.add(pool.toBackendPoolConfig());
            }
            return new ProxyConfig(
                    new ProxySection(listen, defaultSchema, logLevel),
                    new MetadataSection(metadataJdbcUrl, metadataUsername, metadataPassword, refreshIntervalSeconds),
                    new BackendSection(pools),
                    new SqlPolicy(allowBroadcastSelect, allowCrossShardUpdate,
                            allowCrossShardDelete, allowCrossShardTransaction));
        }
    }

    private static final class MutableBackendPool {
        private String name;
        private String jdbcUrl;
        private String username;
        private String password;
        private int maxPoolSize;
        private int minIdle;

        private BackendPoolConfig toBackendPoolConfig() {
            return new BackendPoolConfig(name, jdbcUrl, username, password, maxPoolSize, minIdle);
        }
    }
}
