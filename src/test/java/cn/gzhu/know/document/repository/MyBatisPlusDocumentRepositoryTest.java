package cn.gzhu.know.document.repository;

import java.time.LocalDateTime;
import java.util.List;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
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
				+ "deleted_at TIMESTAMP NULL, "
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
	void listsActiveDocumentsNewestFirstWithOffsetAndCount() {
		repository.save(document("documents/uuid-1/report.pdf"));
		repository.save(document("documents/uuid-2/report.pdf"));
		repository.save(document("documents/uuid-3/report.pdf"));
		repository.save(document("documents/uuid-4/report.pdf"));
		jdbcTemplate.update("UPDATE document SET deleted_at = ? WHERE object_key = ?",
				LocalDateTime.of(2026, 12, 16, 10, 0), "documents/uuid-2/report.pdf");

		assertEquals(3L, repository.countActive());
		assertEquals(List.of(4L, 3L), repository.findActive(0, 2).stream().map(Document::getId).toList());
		assertEquals(List.of(1L), repository.findActive(2, 2).stream().map(Document::getId).toList());
		assertTrue(repository.findActive(3, 2).isEmpty());
	}

	@Test
	void marksDeletedOnlyOnceAndKeepsStatusAndUpdatedAt() {
		Document document = document("documents/uuid-mark/report.pdf");
		LocalDateTime updatedAt = LocalDateTime.of(2026, 12, 16, 10, 0);
		document.setUpdatedAt(updatedAt);
		repository.save(document);

		assertTrue(repository.markDeleted(document.getId()));
		assertTrue(!repository.markDeleted(document.getId()));

		Document kept = repository.findById(document.getId()).orElseThrow();
		assertNotNull(kept.getDeletedAt());
		assertEquals("UPLOADED", kept.getStatus());
		assertEquals(updatedAt, kept.getUpdatedAt());
		assertEquals(0L, repository.countActive());
	}

	@Test
	void conditionalStateTransitionsRequireActiveDocumentAndExpectedStatus() {
		Document document = document("documents/uuid-cond/report.pdf");
		repository.save(document);

		assertTrue(repository.markConverted(document.getId(), "converted/1/report.md"));
		Document converted = repository.findById(document.getId()).orElseThrow();
		assertEquals("CONVERTED", converted.getStatus());
		assertEquals("converted/1/report.md", converted.getConvertedObjectKey());
		assertFalse(repository.markConverted(document.getId(), "converted/1/other.md"));

		assertTrue(repository.markChunked(document.getId()));
		assertEquals("CHUNKED", repository.findById(document.getId()).orElseThrow().getStatus());
		assertFalse(repository.markChunked(document.getId()));

		assertTrue(repository.markVectorStored(document.getId()));
		assertEquals("VECTOR_STORED", repository.findById(document.getId()).orElseThrow().getStatus());
		assertFalse(repository.markVectorStored(document.getId()));

		Document deleted = document("documents/uuid-deleted-cond/report.pdf");
		repository.save(deleted);
		assertTrue(repository.markDeleted(deleted.getId()));
		assertFalse(repository.markConverted(deleted.getId(), "converted/x/report.md"));
		assertFalse(repository.markChunked(deleted.getId()));
		assertFalse(repository.markVectorStored(deleted.getId()));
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
