package cn.gzhu.know.excel;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import cn.gzhu.know.conversion.engine.ConversionRequest;
import cn.gzhu.know.conversion.engine.ConversionResult;
import cn.gzhu.know.conversion.engine.ExcelConverter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Excel 转换分支配接：先逐工作表结构化落库，再渲染表结构摘要 Markdown。
 */
@Component
public class ExcelSheetConverter implements ExcelConverter {

	private static final Logger log = LoggerFactory.getLogger(ExcelSheetConverter.class);

	private final ExcelSheetIngestor ingestor;

	private final ExcelSummaryMarkdown summary;

	public ExcelSheetConverter(ExcelSheetIngestor ingestor, ExcelSummaryMarkdown summary) {
		this.ingestor = ingestor;
		this.summary = summary;
	}

	@Override
	public Optional<ConversionResult> convert(ConversionRequest request) {
		ExcelIngestionResult result = ingestor.ingest(request.documentId(), request.content());
		if (!result.anyReady()) {
			log.error("Excel 转换失败，所有工作表均未结构化: documentId={}, failedSheets={}", request.documentId(),
					result.failedCount());
			return Optional.empty();
		}
		String markdown = summary.render(result);
		return Optional.of(new ConversionResult(markdown.getBytes(StandardCharsets.UTF_8), List.of()));
	}

}
