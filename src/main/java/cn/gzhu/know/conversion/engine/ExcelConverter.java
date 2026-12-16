package cn.gzhu.know.conversion.engine;

import java.util.Optional;

/**
 * Excel 转换分支的边界：把工作表结构化并产出表结构摘要 Markdown。
 *
 * <p>
 * 所有工作表都被拒收时返回空，文档保持 UPLOADED，不写摘要。
 */
@FunctionalInterface
public interface ExcelConverter {

	Optional<ConversionResult> convert(ConversionRequest request);

}
