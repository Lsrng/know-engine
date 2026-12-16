package cn.gzhu.know.document.storage;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import cn.gzhu.know.document.exception.ObjectStorageException;

import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.ListObjectsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.Result;
import io.minio.StatObjectArgs;
import io.minio.messages.Item;
import io.minio.errors.ErrorResponseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class MinioObjectStorage implements ObjectStorage {

	private static final Logger log = LoggerFactory.getLogger(MinioObjectStorage.class);

	private final MinioClient client;

	public MinioObjectStorage(@Value("${minio.endpoint}") String endpoint,
			@Value("${minio.access-key}") String accessKey,
			@Value("${minio.secret-key}") String secretKey) {
		this.client = MinioClient.builder()
			.endpoint(endpoint)
			.credentials(accessKey, secretKey)
			.build();
	}

	@Override
	public void ensureBucket(String bucket) {
		try {
			boolean exists = client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
			if (!exists) {
				client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
			}
		}
		catch (Exception ex) {
			log.error("MinIO bucket 检查失败: {}", ex.getClass().getSimpleName());
			throw new ObjectStorageException("bucket 初始化失败", ex);
		}
	}

	@Override
	public boolean exists(String bucket, String key) {
		try {
			client.statObject(StatObjectArgs.builder().bucket(bucket).object(key).build());
			return true;
		}
		catch (ErrorResponseException ex) {
			String code = ex.errorResponse() == null ? null : ex.errorResponse().code();
			if ("NoSuchKey".equals(code) || "NoSuchObject".equals(code)) {
				return false;
			}
			log.warn("MinIO 对象存在性检查失败: {}", ex.getClass().getSimpleName());
			throw new ObjectStorageException("对象存在性检查失败", ex);
		}
		catch (Exception ex) {
			log.warn("MinIO 对象存在性检查失败: {}", ex.getClass().getSimpleName());
			throw new ObjectStorageException("对象存在性检查失败", ex);
		}
	}

	@Override
	public void put(String bucket, String key, InputStream content, long size, String contentType) {
		try {
			client.putObject(PutObjectArgs.builder()
				.bucket(bucket)
				.object(key)
				.stream(content, size, -1)
				.contentType(contentType)
				.build());
		}
		catch (Exception ex) {
			log.warn("MinIO 对象写入失败: {}", ex.getClass().getSimpleName());
			throw new ObjectStorageException("对象写入失败", ex);
		}
	}

	@Override
	public InputStream get(String bucket, String key) {
		try {
			return client.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build());
		}
		catch (Exception ex) {
			log.warn("MinIO 对象读取失败: {}", ex.getClass().getSimpleName());
			throw new ObjectStorageException("对象读取失败", ex);
		}
	}

	@Override
	public void delete(String bucket, String key) {
		try {
			client.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(key).build());
		}
		catch (Exception ex) {
			log.warn("MinIO 对象删除失败: {}", ex.getClass().getSimpleName());
			throw new ObjectStorageException("对象删除失败", ex);
		}
	}

	@Override
	public void deleteByPrefix(String bucket, String prefix) {
		if (prefix == null || prefix.isEmpty()) {
			return;
		}
		List<String> keys = new ArrayList<>();
		try {
			Iterable<Result<Item>> results = client.listObjects(ListObjectsArgs.builder()
				.bucket(bucket)
				.prefix(prefix)
				.recursive(true)
				.build());
			for (Result<Item> result : results) {
				keys.add(result.get().objectName());
			}
		}
		catch (Exception ex) {
			log.warn("MinIO 前缀对象列举失败: {}", ex.getClass().getSimpleName());
			throw new ObjectStorageException("前缀对象列举失败", ex);
		}
		for (String key : keys) {
			delete(bucket, key);
		}
	}
}
