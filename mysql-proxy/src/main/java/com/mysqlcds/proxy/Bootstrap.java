package com.mysqlcds.proxy;

import com.mysqlcds.proxy.backend.BackendDataSourceManager;
import com.mysqlcds.proxy.backend.HikariBackendDataSourceManager;
import com.mysqlcds.proxy.config.ConfigLoader;
import com.mysqlcds.proxy.config.ConfigValidator;
import com.mysqlcds.proxy.config.ProxyConfig;
import com.mysqlcds.proxy.config.SimpleYamlConfigLoader;
import com.mysqlcds.proxy.config.StandardConfigValidator;
import com.mysqlcds.proxy.protocol.ProtocolServer;
import com.mysqlcds.proxy.protocol.NettyProtocolServer;

import java.util.logging.Logger;

public final class Bootstrap {
    private static final Logger LOGGER = Logger.getLogger(Bootstrap.class.getName());

    private Bootstrap() {
    }

    public static void main(String[] args) throws Exception {
        String configPath = args.length > 0 ? args[0] : "conf/proxy.yaml";

        ConfigLoader loader = new SimpleYamlConfigLoader();
        ConfigValidator validator = new StandardConfigValidator();
        ProxyConfig config = loader.load(configPath);
        validator.validate(config);

        BackendDataSourceManager backendManager =
                new HikariBackendDataSourceManager(config.getBackend());
        ProtocolServer protocolServer = new NettyProtocolServer(config, backendManager);

        LOGGER.info("starting mysql-cds-proxy with config: " + configPath);
        protocolServer.start();
    }
}
