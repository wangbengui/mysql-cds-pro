package com.mysqlcds.proxy.config;

public interface ConfigLoader {
    ProxyConfig load(String path);
}
