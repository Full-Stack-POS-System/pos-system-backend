package com.pos.backend.service;

import com.pos.backend.config.MinioProperties;
import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.SetBucketPolicyArgs;
import java.io.InputStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class MinioStorageService {

    private final MinioProperties props;
    private volatile MinioClient client;
    private volatile boolean bucketReady = false;

    public MinioStorageService(MinioProperties props) {
        this.props = props;
        if (props.enabled() && props.endpoint() != null && !props.endpoint().isBlank()) {
            this.client = MinioClient.builder()
                .endpoint(props.endpoint())
                .credentials(props.accessKey(), props.secretKey())
                .build();
        }
    }

    public boolean isAvailable() {
        if (!props.enabled() || client == null) {
            return false;
        }
        try {
            ensureBucket();
            return true;
        } catch (Exception ex) {
            log.warn("MinIO unavailable at {}: {}", props.endpoint(), ex.getMessage());
            return false;
        }
    }

    private synchronized void ensureBucket() throws Exception {
        if (bucketReady) return;
        boolean exists = client.bucketExists(
            BucketExistsArgs.builder().bucket(props.bucket()).build()
        );
        if (!exists) {
            client.makeBucket(MakeBucketArgs.builder().bucket(props.bucket()).build());
            String policy = """
                {
                  "Version": "2012-10-17",
                  "Statement": [
                    {
                      "Effect": "Allow",
                      "Principal": {"AWS": ["*"]},
                      "Action": ["s3:GetObject"],
                      "Resource": ["arn:aws:s3:::%s/*"]
                    }
                  ]
                }
                """.formatted(props.bucket());
            client.setBucketPolicy(
                SetBucketPolicyArgs.builder().bucket(props.bucket()).config(policy).build()
            );
            log.info("Created public-read MinIO bucket '{}'", props.bucket());
        }
        bucketReady = true;
    }

    /**
     * Uploads an object to MinIO and returns its public URL path (e.g. /storage/pos-images/sbx-001.jpg).
     * Returns null if MinIO is disabled or unreachable.
     */
    public String uploadObject(String objectName, InputStream inputStream, long size, String contentType) {
        if (!isAvailable()) {
            return null;
        }
        try {
            client.putObject(
                PutObjectArgs.builder()
                    .bucket(props.bucket())
                    .object(objectName)
                    .stream(inputStream, size, -1)
                    .contentType(contentType != null ? contentType : "application/octet-stream")
                    .build()
            );
            String base = props.publicUrl() != null ? props.publicUrl().replaceAll("/+$", "") : "/storage";
            return base + "/" + props.bucket() + "/" + objectName;
        } catch (Exception ex) {
            log.warn("Failed to upload '{}' to MinIO: {}", objectName, ex.getMessage());
            return null;
        }
    }
}
