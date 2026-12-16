package cn.gzhu.know.conversion.event;

/**
 * 转换推进到 CONVERTED 后发布，供分块阶段接力。
 */
public record DocumentConvertedEvent(long documentId) {
}
