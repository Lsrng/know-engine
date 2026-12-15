package cn.gzhu.know.document.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "minio.bucket-init-enabled", havingValue = "true", matchIfMissing = true)
public class MinioBucketInitializer implements ApplicationRunner {

	private final ObjectStorage storage;
	private final String bucket;

	public MinioBucketInitializer(ObjectStorage storage, @Value("${minio.bucket}") String bucket) {
		this.storage = storage;
		this.bucket = bucket;
	}

	@Override
	public void run(ApplicationArguments args) {
		storage.ensureBucket(bucket);
	}
}
