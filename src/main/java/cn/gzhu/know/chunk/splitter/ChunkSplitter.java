package cn.gzhu.know.chunk.splitter;

import java.util.List;

import cn.gzhu.know.chunk.model.ChunkDraft;

public interface ChunkSplitter {

	List<ChunkDraft> split(String markdown);
}
