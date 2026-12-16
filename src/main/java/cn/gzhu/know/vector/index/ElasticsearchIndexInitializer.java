package cn.gzhu.know.vector.index;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class ElasticsearchIndexInitializer implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(ElasticsearchIndexInitializer.class);

	private final ChunkIndex chunkIndex;

	public ElasticsearchIndexInitializer(ChunkIndex chunkIndex) {
		this.chunkIndex = chunkIndex;
	}

	@Override
	public void run(ApplicationArguments args) {
		try {
			chunkIndex.ensureIndex();
		}
		catch (RuntimeException ex) {
			log.error("向量索引初始化失败: reason={}", ex.getClass().getSimpleName());
		}
	}
}
