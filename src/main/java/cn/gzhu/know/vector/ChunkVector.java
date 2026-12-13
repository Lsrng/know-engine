package cn.gzhu.know.vector;

import cn.gzhu.know.chunk.DocumentChunk;

public record ChunkVector(DocumentChunk chunk, float[] embedding) {
}
