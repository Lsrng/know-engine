package cn.gzhu.know.tabular;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 只读数据源与执行器装配。
 *
 * <p>
 * 不把只读数据源注册成 Spring 的 {@code DataSource} Bean，避免让 Spring Boot 的主数据源自动配置退让，
 * 从而不影响 MyBatis 使用应用账号读写 {@code know} 库。
 */
@Configuration(proxyBeanMethods = false)
public class TabularQueryConfig {

	@Bean(destroyMethod = "close")
	public JdbcTabularQueryExecutor tabularQueryExecutor(@Value("${tabular.ro.url}") String url,
			@Value("${tabular.ro.username}") String username,
			@Value("${tabular.ro.password}") String password,
			@Value("${tabular.ro.maximum-pool-size:5}") int maximumPoolSize) {
		HikariDataSource dataSource = new HikariDataSource();
		dataSource.setPoolName("tabular-ro");
		dataSource.setJdbcUrl(url);
		dataSource.setUsername(username);
		dataSource.setPassword(password);
		dataSource.setMaximumPoolSize(maximumPoolSize);
		dataSource.setReadOnly(true);
		return new JdbcTabularQueryExecutor(new JdbcTemplate(dataSource), dataSource);
	}

}
