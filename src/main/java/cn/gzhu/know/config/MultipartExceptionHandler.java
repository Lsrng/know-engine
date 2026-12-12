package cn.gzhu.know.config;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class MultipartExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(MultipartExceptionHandler.class);

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	@ResponseStatus(HttpStatus.PAYLOAD_TOO_LARGE)
	public Map<String, String> handleOversizedUpload(MaxUploadSizeExceededException ex) {
		log.warn("上传文件超过大小上限: {}", ex.getClass().getSimpleName());
		Map<String, String> body = new LinkedHashMap<>();
		body.put("error", "文件超过 50MB 上限");
		return body;
	}
}
