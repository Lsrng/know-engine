package cn.gzhu.know.document.storage;

import java.io.InputStream;

public interface ObjectStorage {

	void ensureBucket(String bucket);

	boolean exists(String bucket, String key);

	void put(String bucket, String key, InputStream content, long size, String contentType);

	InputStream get(String bucket, String key);

	void delete(String bucket, String key);

	void deleteByPrefix(String bucket, String prefix);
}
