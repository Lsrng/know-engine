package cn.gzhu.know.config;

import java.util.LinkedHashMap;
import java.util.Map;

import cn.gzhu.know.chat.ChatController;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = ChatController.class)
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

	@ExceptionHandler(RuntimeException.class)
	@ResponseStatus(HttpStatus.BAD_GATEWAY)
	public Map<String, String> handleModelFailure(RuntimeException ex) {
		log.warn("模型调用失败: {}", ex.getClass().getSimpleName());
		return error("模型调用失败，请稍后重试");
	}

	private Map<String, String> error(String message) {
		Map<String, String> body = new LinkedHashMap<>();
		body.put("error", message);
		return body;
	}
}
