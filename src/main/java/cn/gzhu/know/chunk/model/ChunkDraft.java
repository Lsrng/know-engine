package cn.gzhu.know.chunk.model;

/**
 * 切分器产出的块草稿，尚未落库：{@code parentIndex} 指向列表中父块的位置，落库时换成真实主键。
 */
public record ChunkDraft(ChunkLevel level, ChunkType type, String sectionPath, String content, Integer parentIndex) {
}
