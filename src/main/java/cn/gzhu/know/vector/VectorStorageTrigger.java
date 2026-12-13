package cn.gzhu.know.vector;

import cn.gzhu.know.chunk.DocumentChunkedEvent;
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
