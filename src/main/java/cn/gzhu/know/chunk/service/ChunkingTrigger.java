package cn.gzhu.know.chunk.service;

import cn.gzhu.know.chunk.async.ChunkingTaskDispatcher;
import cn.gzhu.know.conversion.event.DocumentConvertedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class ChunkingTrigger {

	private final ChunkingTaskDispatcher dispatcher;

	public ChunkingTrigger(ChunkingTaskDispatcher dispatcher) {
		this.dispatcher = dispatcher;
	}

	@EventListener
	public void onDocumentConverted(DocumentConvertedEvent event) {
		dispatcher.dispatch(event.documentId());
	}
}
