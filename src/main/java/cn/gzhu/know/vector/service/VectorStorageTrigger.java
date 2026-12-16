package cn.gzhu.know.vector.service;

import cn.gzhu.know.chunk.event.DocumentChunkedEvent;
import cn.gzhu.know.vector.async.VectorStorageTaskDispatcher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class VectorStorageTrigger {

	private final VectorStorageTaskDispatcher dispatcher;

	public VectorStorageTrigger(VectorStorageTaskDispatcher dispatcher) {
		this.dispatcher = dispatcher;
	}

	@EventListener
	public void onDocumentChunked(DocumentChunkedEvent event) {
		dispatcher.dispatch(event.documentId());
	}
}
