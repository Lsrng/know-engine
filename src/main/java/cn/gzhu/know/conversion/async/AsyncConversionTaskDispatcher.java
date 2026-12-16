package cn.gzhu.know.conversion.async;

import cn.gzhu.know.conversion.service.ConversionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;

@Component
public class AsyncConversionTaskDispatcher implements ConversionTaskDispatcher {

	private static final Logger log = LoggerFactory.getLogger(AsyncConversionTaskDispatcher.class);

	private final TaskExecutor executor;
	private final ConversionService conversionService;

	public AsyncConversionTaskDispatcher(TaskExecutor executor, ConversionService conversionService) {
		this.executor = executor;
		this.conversionService = conversionService;
	}

	@Override
	public void dispatch(long documentId) {
		try {
			executor.execute(() -> conversionService.convert(documentId));
		}
		catch (RuntimeException ex) {
			log.error("转换任务提交失败: documentId={}, reason={}", documentId, ex.getClass().getSimpleName());
			throw ex;
		}
	}
}
