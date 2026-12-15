package cn.gzhu.know.tabular;

import java.util.List;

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

@WebMvcTest(TabularQueryController.class)
class TabularQueryControllerTest {

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private TabularQueryService queryService;

	@Test
	void returnsTabularQueryResponse() throws Exception {
		given(queryService.query("华东区 2024 年 Q3 销售额多少")).willReturn(new TabularQueryResponse(
				"查询到一行，华东区销售额为 1234 万元。", "SELECT c1, c2 FROM x1s0", List.of("c1", "c2"),
				List.of(List.of("华东", "1234")), 1, false, List.of("x1s0")));

		mvc.perform(post("/api/tabular/query")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"华东区 2024 年 Q3 销售额多少\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.answer").value("查询到一行，华东区销售额为 1234 万元。"))
			.andExpect(jsonPath("$.sql").value("SELECT c1, c2 FROM x1s0"))
			.andExpect(jsonPath("$.columns[0]").value("c1"))
			.andExpect(jsonPath("$.rows[0][1]").value("1234"))
			.andExpect(jsonPath("$.rowCount").value(1))
			.andExpect(jsonPath("$.truncated").value(false))
			.andExpect(jsonPath("$.tables[0]").value("x1s0"));
	}

	@Test
	void rejectsBlankQuestion() throws Exception {
		mvc.perform(post("/api/tabular/query")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"  \"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error").exists());
	}

	@Test
	void rejectsMalformedJson() throws Exception {
		mvc.perform(post("/api/tabular/query")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error").value("请求体不是合法的 JSON"));
	}

	@Test
	void returnsBadGatewayWhenModelFails() throws Exception {
		given(queryService.query("hello")).willThrow(new IllegalStateException("boom"));

		mvc.perform(post("/api/tabular/query")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"hello\"}"))
			.andExpect(status().isBadGateway())
			.andExpect(jsonPath("$.error").value("模型调用失败，请稍后重试"));
	}

}
