package cn.gzhu.know.chat;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.spring.AiService;

@AiService
public interface ChatAssistant {

	@SystemMessage("你是一个企业知识问答助手。请基于事实简洁、准确地回答用户的问题；不知道的内容请直接说明不知道，不要编造。")
	String chat(String question);
}
