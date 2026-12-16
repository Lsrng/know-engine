package cn.gzhu.know.vector.async;

import cn.gzhu.know.vector.service.VectorStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;

@Component
public class AsyncVectorStorageTaskDispatcher implements VectorStorageTaskDispatcher {

	private static final Logger log = LoggerFactory.getLogger(AsyncVectorStorageTaskDispatcher.class);

	private final TaskExecutor executor;
	private final VectorStorageService vectorStorageService;

	public AsyncVectorStorageTaskDispatcher(TaskExecutor executor, VectorStorageService vectorStorageService) {
		this.executor = executor;
		this.vectorStorageService = vectorStorageService;
	}

	@Override
	public void dispatch(long documentId) {
		try {
			executor.execute(() -> vectorStorageService.store(documentId));
		}
		catch (RuntimeException ex) {
			log.error("向量存储任务提交失败: documentId={}, reason={}", documentId, ex.getClass().getSimpleName());
			throw ex;
		}
	}
}
