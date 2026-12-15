package cn.gzhu.know.document.repository;

import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicInteger;

import cn.gzhu.know.document.entity.Document;
import cn.gzhu.know.document.mapper.DocumentMapper;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MyBatisPlusDocumentRepositoryTest {

	private static final AtomicInteger SEQUENCE = new AtomicInteger();

	private JdbcTemplate jdbcTemplate;

	private MyBatisPlusDocumentRepository repository;

	@BeforeEach
	void setUp() throws Exception {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:documentrepo" + SEQUENCE.incrementAndGet() + ";DB_CLOSE_DELAY=-1;MODE=MySQL", "sa", "");
		jdbcTemplate = new JdbcTemplate(dataSource);
		jdbcTemplate.execute("CREATE TABLE document ("
				+ "id BIGINT AUTO_INCREMENT PRIMARY KEY, "
				+ "upload_user_id BIGINT, "
				+ "original_filename VARCHAR(255) NOT NULL, "
				+ "object_key VARCHAR(512) NOT NULL, "
				+ "converted_object_key VARCHAR(512), "
				+ "content_type VARCHAR(127) NOT NULL, "
				+ "extension VARCHAR(16) NOT NULL, "
				+ "size_bytes BIGINT NOT NULL, "
				+ "status VARCHAR(32) NOT NULL, "
				+ "created_at TIMESTAMP NOT NULL, "
				+ "updated_at TIMESTAMP NOT NULL, "
				+ "CONSTRAINT uk_object_key UNIQUE (object_key))");

		MybatisConfiguration configuration = new MybatisConfiguration();
		configuration.setMapUnderscoreToCamelCase(true);
		configuration.addMapper(DocumentMapper.class);
		MybatisSqlSessionFactoryBean factoryBean = new MybatisSqlSessionFactoryBean();
		factoryBean.setDataSource(dataSource);
		factoryBean.setConfiguration(configuration);
		factoryBean.afterPropertiesSet();
		SqlSessionFactory factory = factoryBean.getObject();

		repository = new MyBatisPlusDocumentRepository(
				new SqlSessionTemplate(factory).getMapper(DocumentMapper.class));
	}

	@Test
	void saveBackfillsAutoIncrementIdAndDeletesByExactObjectKey() {
		Document first = document("documents/uuid-1/report.pdf");
		Document second = document("documents/uuid-2/report.pdf");

		repository.save(first);
		repository.save(second);

		assertNotNull(first.getId());
		assertNotNull(second.getId());
		assertTrue(second.getId() > first.getId());
		assertEquals("documents/uuid-1/report.pdf", repository.findById(first.getId()).orElseThrow().getObjectKey());

		repository.deleteByObjectKey("documents/uuid-1/report.pdf");
		assertTrue(repository.findById(first.getId()).isEmpty());
		assertTrue(repository.findById(second.getId()).isPresent());

		repository.deleteByObjectKey("documents/not-there/report.pdf");
		assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM document", Integer.class));
	}

	@Test
	void rejectsDuplicateObjectKey() {
		repository.save(document("documents/uuid-same/report.pdf"));

		assertThrows(RuntimeException.class, () -> repository.save(document("documents/uuid-same/report.pdf")));
		assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM document", Integer.class));
	}

	private static Document document(String objectKey) {
		Document document = new Document();
		document.setOriginalFilename("report.pdf");
		document.setObjectKey(objectKey);
		document.setContentType("application/pdf");
		document.setExtension("pdf");
		document.setSizeBytes(10L);
		document.setStatus("UPLOADED");
		LocalDateTime now = LocalDateTime.now();
		document.setCreatedAt(now);
		document.setUpdatedAt(now);
		return document;
	}
}
