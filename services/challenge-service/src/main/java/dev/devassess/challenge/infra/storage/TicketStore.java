package dev.devassess.challenge.infra.storage;

import dev.devassess.platform.web.ApiException;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/** Reads the ticket texts (Markdown) from S3. */
@Component
public class TicketStore {

    private static final int MAX_BYTES = 256 * 1024;

    private final S3Client s3;
    private final ContentProperties content;

    TicketStore(S3Client s3, ContentProperties content) {
        this.s3 = s3;
        this.content = content;
    }

    public byte[] read(String key) {
        try (var object = s3.getObject(request -> request.bucket(content.bucket()).key(key))) {
            byte[] bytes = object.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) {
                object.abort();
                throw new IllegalStateException("Ticket too large: " + key);
            }
            return bytes;
        } catch (NoSuchKeyException | NoSuchBucketException e) {
            throw new ApiException(HttpStatus.NOT_FOUND, "TICKET_NOT_FOUND", "Ticket not found",
                    "The files of this challenge are missing.");
        } catch (SdkException e) {
            ApiException error = new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE",
                    "Storage unavailable", "The ticket cannot be loaded at the moment. Please try again soon.");
            error.initCause(e);
            throw error;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
