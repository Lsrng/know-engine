package cn.gzhu.know.conversion.engine;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class DocumentConverterSelectionTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withUserConfiguration(MineruDocumentConverter.class, TikaDocumentConverter.class);

	@Test
	void selectsMineruByDefault() {
		runner.run(context -> assertSelected(context, MineruDocumentConverter.class));
	}

	@Test
	void selectsMineruWhenConfigured() {
		runner.withPropertyValues("conversion.engine=mineru")
			.run(context -> assertSelected(context, MineruDocumentConverter.class));
	}

	@Test
	void selectsTikaWhenConfigured() {
		runner.withPropertyValues("conversion.engine=tika")
			.run(context -> assertSelected(context, TikaDocumentConverter.class));
	}

	private static void assertSelected(AssertableApplicationContext context, Class<?> expected) {
		Map<String, DocumentConverter> converters = context.getBeansOfType(DocumentConverter.class);
		assertEquals(1, converters.size());
		assertInstanceOf(expected, converters.values().iterator().next());
	}
}
