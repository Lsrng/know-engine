package cn.gzhu.know.chunk.async;

import cn.gzhu.know.chunk.service.ChunkingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;

@Component
public class AsyncChunkingTaskDispatcher implements ChunkingTaskDispatcher {

	private static final Logger log = LoggerFactory.getLogger(AsyncChunkingTaskDispatcher.class);

	private final TaskExecutor executor;
	private final ChunkingService chunkingService;

	public AsyncChunkingTaskDispatcher(TaskExecutor executor, ChunkingService chunkingService) {
		this.executor = executor;
		this.chunkingService = chunkingService;
	}

	@Override
	public void dispatch(long documentId) {
		try {
			executor.execute(() -> chunkingService.chunk(documentId));
		}
		catch (RuntimeException ex) {
			log.error("分块任务提交失败: documentId={}, reason={}", documentId, ex.getClass().getSimpleName());
			throw ex;
		}
	}
}
