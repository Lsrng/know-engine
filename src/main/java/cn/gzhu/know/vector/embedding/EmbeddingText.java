package cn.gzhu.know.vector.embedding;

import cn.gzhu.know.chunk.model.DocumentChunk;

/**
 * 构造送入嵌入模型的文本：标题路径提供上下文，正文去掉图片引用与 HTML 标签等噪声。
 */
public final class EmbeddingText {

	private static final String IMAGE_REFERENCE = "!\\[[^\\]]*\\]\\([^)]*\\)";

	private static final String HTML_TAG = "</?[a-zA-Z][^>]*>";

	private EmbeddingText() {
	}

	public static String of(DocumentChunk chunk) {
		String body = clean(chunk.getContent());
		if (body.isEmpty()) {
			return "";
		}
		String path = chunk.getSectionPath() == null ? "" : chunk.getSectionPath().trim();
		return path.isEmpty() ? body : path + "\n" + body;
	}

	static String clean(String markdown) {
		if (markdown == null) {
			return "";
		}
		String text = markdown.replaceAll(IMAGE_REFERENCE, " ").replaceAll(HTML_TAG, " ");
		text = text.replaceAll("[ \\t]+\\n", "\n").replaceAll("\\n{3,}", "\n\n");
		return text.strip();
	}
}
