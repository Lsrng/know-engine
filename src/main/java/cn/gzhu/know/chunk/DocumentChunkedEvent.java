package cn.gzhu.know.chunk;

/**
 * 分块推进到 CHUNKED 且事务已提交后发布，供向量存储阶段接力。
 */
public record DocumentChunkedEvent(long documentId) {
}
