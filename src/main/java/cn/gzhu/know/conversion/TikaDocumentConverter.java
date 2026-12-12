package cn.gzhu.know.conversion;

import java.io.StringWriter;
import java.nio.charset.StandardCharsets;

import org.apache.tika.io.TikaInputStream;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.TikaCoreProperties;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.sax.ToMarkdownContentHandler;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "conversion.engine", havingValue = "tika")
public class TikaDocumentConverter implements DocumentConverter {

	@Override
	public byte[] convert(ConversionRequest request) {
		Metadata metadata = new Metadata();
		metadata.set(TikaCoreProperties.RESOURCE_NAME_KEY, request.originalFilename());
		StringWriter output = new StringWriter();
		try (TikaInputStream input = TikaInputStream.get(request.content(), metadata)) {
			new AutoDetectParser().parse(input, new ToMarkdownContentHandler(output), metadata, new ParseContext());
		}
		catch (Exception ex) {
			throw new IllegalStateException("Tika conversion failed", ex);
		}
		return output.toString().getBytes(StandardCharsets.UTF_8);
	}
}
