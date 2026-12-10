package cn.gzhu.know.chat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ChatController.class)
class ChatControllerTest {

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private ChatAssistant chatAssistant;

	@Test
	void returnsAnswer() throws Exception {
		given(chatAssistant.chat("LangChain4j 是什么？")).willReturn("一个用于构建大模型应用的 Java 框架。");

		mvc.perform(post("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"LangChain4j 是什么？\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.answer").value("一个用于构建大模型应用的 Java 框架。"));
	}

	@Test
	void rejectsBlankQuestion() throws Exception {
		mvc.perform(post("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"  \"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error").exists());
	}

	@Test
	void rejectsMalformedJson() throws Exception {
		mvc.perform(post("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error").value("请求体不是合法的 JSON"));
	}

	@Test
	void returnsBadGatewayWhenModelFails() throws Exception {
		given(chatAssistant.chat("hello")).willThrow(new IllegalStateException("boom"));

		mvc.perform(post("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"hello\"}"))
			.andExpect(status().isBadGateway())
			.andExpect(jsonPath("$.error").value("模型调用失败，请稍后重试"));
	}
}
