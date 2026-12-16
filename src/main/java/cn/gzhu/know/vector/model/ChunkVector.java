package cn.gzhu.know.vector.model;

import cn.gzhu.know.chunk.model.DocumentChunk;

public record ChunkVector(DocumentChunk chunk, float[] embedding) {
}
