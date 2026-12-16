package cn.gzhu.know.conversion.engine;

import java.util.List;

/**
 * 一次转换的完整产物：Markdown 正文与其引用的附属文件。
 */
public record ConversionResult(byte[] markdown, List<ConversionAsset> assets) {

	public ConversionResult {
		assets = List.copyOf(assets);
	}
}
