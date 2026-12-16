package cn.gzhu.know.document.exception;

public class DocumentNotFoundException extends RuntimeException {

	public DocumentNotFoundException() {
		super("文档不存在");
	}
}
