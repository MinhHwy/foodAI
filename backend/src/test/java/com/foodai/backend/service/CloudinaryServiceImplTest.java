package com.foodai.backend.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import com.foodai.backend.common.error.ApiException;
import com.foodai.backend.service.impl.CloudinaryServiceImpl;
import java.io.IOException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** DB-independent unit tests for BUG-003 Cloudinary config validation and safe error handling. */
class CloudinaryServiceImplTest {

    private static MockMultipartFile validPng() {
        return new MockMultipartFile("file", "banh_mi.png", "image/png", new byte[]{1, 2, 3, 4});
    }

    private static Cloudinary configuredSpy(Uploader uploader) {
        Cloudinary cloudinary = spy(new Cloudinary(Map.of(
                "cloud_name", "demo-cloud", "api_key", "demo-key", "api_secret", "demo-secret", "secure", "true")));
        doReturn(uploader).when(cloudinary).uploader();
        return cloudinary;
    }

    @Test
    void missingCloudinaryCredentialsThrows503WithoutCallingSdk() {
        Cloudinary unconfigured = new Cloudinary(Map.of(
                "cloud_name", "", "api_key", "", "api_secret", "", "secure", "true"));
        CloudinaryServiceImpl service = new CloudinaryServiceImpl(unconfigured);

        var ex = assertThrows(ApiException.ServiceUnavailableException.class,
                () -> service.uploadFoodImage(validPng()));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        assertTrue(ex.getMessage().contains("Cloudinary"));
    }

    @Test
    void cloudinaryRuntimeFailureThrows503InsteadOfUnhandled500() throws Exception {
        Uploader uploader = mock(Uploader.class);
        when(uploader.upload(any(byte[].class), any(Map.class)))
                .thenThrow(new RuntimeException("Invalid api_key"));

        CloudinaryServiceImpl service = new CloudinaryServiceImpl(configuredSpy(uploader));
        var ex = assertThrows(ApiException.ServiceUnavailableException.class,
                () -> service.uploadFoodImage(validPng()));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        assertFalse(ex.getMessage().contains("demo-key"));
        assertFalse(ex.getMessage().contains("demo-secret"));
    }

    @Test
    void cloudinaryIoFailureThrows503Safely() throws Exception {
        Uploader uploader = mock(Uploader.class);
        when(uploader.upload(any(byte[].class), any(Map.class)))
                .thenThrow(new IOException("Connection reset"));

        CloudinaryServiceImpl service = new CloudinaryServiceImpl(configuredSpy(uploader));
        var ex = assertThrows(ApiException.ServiceUnavailableException.class,
                () -> service.uploadFoodImage(validPng()));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
    }

    @Test
    void validUploadReturnsCloudinaryMetadata() throws Exception {
        Uploader uploader = mock(Uploader.class);
        when(uploader.upload(any(byte[].class), any(Map.class))).thenReturn(Map.of(
                "public_id", "foodai/food_images/food_1",
                "secure_url", "https://res.cloudinary.com/demo-cloud/image/upload/v1/food_1.png",
                "format", "png",
                "bytes", 4,
                "width", 640,
                "height", 480
        ));

        CloudinaryServiceImpl service = new CloudinaryServiceImpl(configuredSpy(uploader));
        var res = service.uploadFoodImage(validPng());
        assertEquals("foodai/food_images/food_1", res.getPublicId());
        assertEquals("https://res.cloudinary.com/demo-cloud/image/upload/v1/food_1.png", res.getSecureUrl());
        assertEquals(640, res.getWidth());
        assertEquals(480, res.getHeight());
    }
}
