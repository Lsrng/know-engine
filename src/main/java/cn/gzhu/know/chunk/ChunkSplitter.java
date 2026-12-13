package cn.gzhu.know.chunk;

import java.util.List;

public interface ChunkSplitter {

	List<ChunkDraft> split(String markdown);
}
