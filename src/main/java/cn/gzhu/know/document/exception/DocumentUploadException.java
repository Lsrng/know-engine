package cn.gzhu.know.document.exception;

public class DocumentUploadException extends RuntimeException {

	public enum Reason {
		MISSING_FILE,
		INVALID_FORMAT,
		TOO_LARGE,
		STORAGE_FAILURE
	}

	private final Reason reason;

	public DocumentUploadException(Reason reason, String message) {
		super(message);
		this.reason = reason;
	}

	public Reason getReason() {
		return reason;
	}
}
