package com.sequel.demo.registry.infrastructure.persistence.configuration;

import dev.mortar.core.QueryRenderer;
import dev.mortar.jdbc.MortarJdbcClient;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class MortarPersistenceConfiguration {
    @Bean
    @ConditionalOnMissingBean
    MortarJdbcClient mortarJdbcClient(DataSource dataSource, QueryRenderer renderer) {
        return new MortarJdbcClient(dataSource, renderer);
    }
}
