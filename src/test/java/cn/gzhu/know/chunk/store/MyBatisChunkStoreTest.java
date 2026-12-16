package cn.gzhu.know.chunk.store;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import cn.gzhu.know.chunk.model.ChunkDraft;
import cn.gzhu.know.chunk.model.ChunkLevel;
import cn.gzhu.know.chunk.model.ChunkType;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

class MyBatisChunkStoreTest {

	private static final AtomicInteger SEQUENCE = new AtomicInteger();

	private JdbcTemplate jdbcTemplate;

	private MyBatisChunkStore chunkStore;

	@BeforeEach
	void setUp() throws Exception {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:chunkstore" + SEQUENCE.incrementAndGet() + ";DB_CLOSE_DELAY=-1;MODE=MySQL", "sa", "");
		jdbcTemplate = new JdbcTemplate(dataSource);
		jdbcTemplate.execute("CREATE TABLE document (id BIGINT PRIMARY KEY, status VARCHAR(32) NOT NULL, "
				+ "updated_at TIMESTAMP NOT NULL, deleted_at TIMESTAMP NULL)");
		jdbcTemplate.execute("CREATE TABLE document_chunk (id BIGINT AUTO_INCREMENT PRIMARY KEY, "
				+ "document_id BIGINT NOT NULL, parent_id BIGINT, chunk_level VARCHAR(16) NOT NULL, "
				+ "chunk_type VARCHAR(16) NOT NULL, ordinal INT NOT NULL, section_path VARCHAR(512) NOT NULL, "
				+ "content TEXT NOT NULL, char_count INT NOT NULL, content_hash CHAR(64) NOT NULL, "
				+ "created_at TIMESTAMP NOT NULL)");

		MybatisConfiguration configuration = new MybatisConfiguration();
		configuration.setMapUnderscoreToCamelCase(true);
		configuration.addMapper(DocumentMapper.class);
		configuration.addMapper(DocumentChunkMapper.class);
		MybatisSqlSessionFactoryBean factoryBean = new MybatisSqlSessionFactoryBean();
		factoryBean.setDataSource(dataSource);
		factoryBean.setConfiguration(configuration);
		factoryBean.afterPropertiesSet();
		SqlSessionFactory factory = factoryBean.getObject();

		SqlSessionTemplate template = new SqlSessionTemplate(factory);
		chunkStore = new MyBatisChunkStore(template.getMapper(DocumentChunkMapper.class),
				template.getMapper(DocumentMapper.class));
	}

	@Test
	void replaceAndMarkChunkedAdvancesConvertedDocumentAndWritesChunks() {
		jdbcTemplate.update("INSERT INTO document (id, status, updated_at, deleted_at) VALUES (1, 'CONVERTED', ?, NULL)",
				LocalDateTime.now());

		boolean replaced = chunkStore.replaceAndMarkChunked(1L,
				List.of(new ChunkDraft(ChunkLevel.LEAF, ChunkType.TEXT, "章节", "正文", null)));

		assertTrue(replaced);
		assertEquals("CHUNKED", jdbcTemplate.queryForObject(
				"SELECT status FROM document WHERE id = 1", String.class));
		assertEquals(1, jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM document_chunk WHERE document_id = 1", Integer.class));
	}

	@Test
	void replaceAndMarkChunkedAbortsWithoutChunksWhenDocumentDeleted() {
		jdbcTemplate.update("INSERT INTO document (id, status, updated_at, deleted_at) VALUES (2, 'CONVERTED', ?, ?)",
				LocalDateTime.now(), LocalDateTime.now());

		boolean replaced = chunkStore.replaceAndMarkChunked(2L,
				List.of(new ChunkDraft(ChunkLevel.LEAF, ChunkType.TEXT, "章节", "正文", null)));

		assertFalse(replaced);
		assertEquals("CONVERTED", jdbcTemplate.queryForObject(
				"SELECT status FROM document WHERE id = 2", String.class));
		assertEquals(0, jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM document_chunk WHERE document_id = 2", Integer.class));
	}
}
