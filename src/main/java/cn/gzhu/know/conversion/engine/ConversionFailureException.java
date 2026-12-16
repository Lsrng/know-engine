package cn.gzhu.know.conversion.engine;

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

	private final String detail;

	public ConversionFailureException(Reason reason, String message) {
		this(reason, "", message, null);
	}

	public ConversionFailureException(Reason reason, String detail, String message) {
		this(reason, detail, message, null);
	}

	public ConversionFailureException(Reason reason, String message, Throwable cause) {
		this(reason, "", message, cause);
	}

	public ConversionFailureException(Reason reason, String detail, String message, Throwable cause) {
		super(message, cause);
		this.reason = reason;
		this.detail = detail;
	}

	public Reason getReason() {
		return reason;
	}

	/**
	 * 上游返回的非敏感定位信息，例如 HTTP 状态码或 MinerU 业务码；不含请求体、URL 与密钥。
	 */
	public String getDetail() {
		return detail;
	}
}
