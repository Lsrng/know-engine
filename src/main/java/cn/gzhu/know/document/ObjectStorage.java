package cn.gzhu.know.document;

import java.io.InputStream;

public interface ObjectStorage {

	void ensureBucket(String bucket);

	void put(String bucket, String key, InputStream content, long size, String contentType);

	void delete(String bucket, String key);
}
