package vn.gastroai.be.config;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.boot.jpa.EntityManagerFactoryBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import com.zaxxer.hikari.HikariDataSource;

import javax.sql.DataSource;
import java.util.HashMap;
import java.util.Map;

/**
 * Datasource nội bộ — quản trị (Admin/Bác sĩ/CMS), RBAC, audit log (mục 6 đề
 * cương).
 * Song song với config/PostgresConfig (dữ liệu Bệnh nhân). Domain.admin (Admin,
 * AdminLoginHistory) chỉ scan/lưu ở đây, hoàn toàn tách
 * biệt khỏi
 * PostgresConfig — 2 EntityManagerFactory/TransactionManager/Flyway độc lập,
 * không JOIN
 * xuyên CSDL được ở tầng JPA.
 */
@Configuration
@EnableJpaRepositories(basePackages = "vn.gastroai.be.infrastructure.persistence.mysql", entityManagerFactoryRef = "mysqlEntityManagerFactory", transactionManagerRef = "mysqlTransactionManager")
public class MysqlConfig {

    @Bean(name = "mysqlDataSourceProperties")
    @ConfigurationProperties("app.datasource.mysql")
    public DataSourceProperties mysqlDataSourceProperties() {
        return new DataSourceProperties();
    }

    // Mặc định 10 (giống Hikari mặc định cũ) cho local; gói MySQL free của Clever Cloud (dùng khi
    // deploy) chỉ cho tối đa 5 connection toàn user, nên deploy cần set MYSQL_MAX_POOL_SIZE=2 (để
    // dư chỗ cho các kết nối khác/connection cũ chưa kịp giải phóng).
    @Value("${app.datasource.mysql.max-pool-size:10}")
    private int mysqlMaxPoolSize;

    @Bean(name = "mysqlDataSource")
    public DataSource mysqlDataSource(
            @Qualifier("mysqlDataSourceProperties") DataSourceProperties properties) {
        HikariDataSource dataSource = properties.initializeDataSourceBuilder()
                .type(HikariDataSource.class)
                .build();
        dataSource.setMaximumPoolSize(mysqlMaxPoolSize);
        return dataSource;
    }

    @Bean(name = "mysqlEntityManagerFactory")
    public LocalContainerEntityManagerFactoryBean mysqlEntityManagerFactory(
            @Qualifier("mysqlDataSource") DataSource dataSource) {
        Map<String, Object> jpaProperties = new HashMap<>();
        jpaProperties.put("hibernate.hbm2ddl.auto", "validate");
        jpaProperties.put("hibernate.dialect", "org.hibernate.dialect.MySQLDialect");
        return new EntityManagerFactoryBuilder(
                new HibernateJpaVendorAdapter(), ds -> jpaProperties, null)
                .dataSource(dataSource)
                .packages("vn.gastroai.be.domain.admin", "vn.gastroai.be.domain.audit")
                .persistenceUnit("mysql")
                .build();
    }

    @Bean(name = "mysqlTransactionManager")
    public PlatformTransactionManager mysqlTransactionManager(
            @Qualifier("mysqlEntityManagerFactory") LocalContainerEntityManagerFactoryBean emf) {
        return new JpaTransactionManager(emf.getObject());
    }

    @Bean(name = "mysqlFlyway", initMethod = "migrate")
    public Flyway mysqlFlyway(@Qualifier("mysqlDataSource") DataSource dataSource) {
        return Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration/mysql")
                // Xem ghi chú ở postgresFlyway (PostgresConfig) — hạ tầng free-tier đôi lúc
                // chập chờn lúc mở kết nối, tự thử lại trước khi báo lỗi.
                .connectRetries(5)
                .connectRetriesInterval(5)
                .load();
    }
}
