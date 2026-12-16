package cn.gzhu.know.config;

import java.util.LinkedHashMap;
import java.util.Map;

import cn.gzhu.know.chat.ChatController;
import cn.gzhu.know.document.controller.DocumentController;
import cn.gzhu.know.document.exception.DocumentDeletionException;
import cn.gzhu.know.document.exception.DocumentNotFoundException;
import cn.gzhu.know.document.exception.DocumentUploadException;
import cn.gzhu.know.document.exception.InvalidRequestException;
import cn.gzhu.know.tabular.TabularQueryController;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

@RestControllerAdvice(assignableTypes = {ChatController.class, DocumentController.class, TabularQueryController.class})
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(MethodArgumentNotValidException.class)
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public Map<String, String> handleValidation(MethodArgumentNotValidException ex) {
		String message = ex.getBindingResult().getFieldError() == null
				? "请求参数不合法"
				: ex.getBindingResult().getFieldError().getDefaultMessage();
		return error(message);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public Map<String, String> handleUnreadableBody(HttpMessageNotReadableException ex) {
		log.warn("请求体解析失败: {}", ex.getClass().getSimpleName());
		return error("请求体不是合法的 JSON");
	}

	@ExceptionHandler(DocumentNotFoundException.class)
	@ResponseStatus(HttpStatus.NOT_FOUND)
	public Map<String, String> handleDocumentNotFound(DocumentNotFoundException ex) {
		return error(ex.getMessage());
	}

	@ExceptionHandler(DocumentDeletionException.class)
	@ResponseStatus(HttpStatus.BAD_GATEWAY)
	public Map<String, String> handleDocumentDeletion(DocumentDeletionException ex) {
		return error(ex.getMessage());
	}

	@ExceptionHandler(InvalidRequestException.class)
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public Map<String, String> handleInvalidRequest(InvalidRequestException ex) {
		return error(ex.getMessage());
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public Map<String, String> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
		log.warn("请求参数类型不合法: {}", ex.getName());
		return error("请求参数不合法");
	}

	@ExceptionHandler(RuntimeException.class)
	@ResponseStatus(HttpStatus.BAD_GATEWAY)
	public Map<String, String> handleModelFailure(RuntimeException ex) {
		log.error("模型调用失败: {}", ex.getClass().getSimpleName());
		return error("模型调用失败，请稍后重试");
	}

	@ExceptionHandler(DocumentUploadException.class)
	public ResponseEntity<Map<String, String>> handleDocumentUpload(DocumentUploadException ex) {
		HttpStatus status = switch (ex.getReason()) {
			case MISSING_FILE, INVALID_FORMAT -> HttpStatus.BAD_REQUEST;
			case TOO_LARGE -> HttpStatus.PAYLOAD_TOO_LARGE;
			case STORAGE_FAILURE -> HttpStatus.BAD_GATEWAY;
		};
		return ResponseEntity.status(status).body(error(ex.getMessage()));
	}

	@ExceptionHandler({MissingServletRequestPartException.class, MissingServletRequestParameterException.class})
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public Map<String, String> handleMissingFile(Exception ex) {
		return error("请选择文件");
	}

	private Map<String, String> error(String message) {
		Map<String, String> body = new LinkedHashMap<>();
		body.put("error", message);
		return body;
	}
}
