package cn.gzhu.know.conversion;

public class ConversionFailureException extends RuntimeException {

	public enum Reason {

		TOKEN_MISSING,

		UPLOAD_FAILED,

		SUBMISSION_REJECTED,

		REQUEST_FAILED,

		EXTRACTION_FAILED,

		TIMED_OUT,

		ARCHIVE_INVALID

	}

	private final Reason reason;

	public ConversionFailureException(Reason reason, String message) {
		super(message);
		this.reason = reason;
	}

	public ConversionFailureException(Reason reason, String message, Throwable cause) {
		super(message, cause);
		this.reason = reason;
	}

	public Reason getReason() {
		return reason;
	}
}
