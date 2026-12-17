package com.foodai.backend.service;

import static org.junit.jupiter.api.Assertions.*;

import com.cloudinary.Cloudinary;
import com.foodai.backend.exception.InvalidImageException;
import com.foodai.backend.service.impl.CloudinaryServiceImpl;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

class LocalStorageFallbackTest {

    @TempDir
    Path tempDir;

    private Cloudinary unconfiguredCloudinary() {
        return new Cloudinary(Map.of(
                "cloud_name", "", "api_key", "", "api_secret", "", "secure", "true"));
    }

    @Test
    void storesValidPngLocallyResolvesSafelyAndDeletesWhenCloudinaryIsUnconfigured() {
        CloudinaryServiceImpl service = new CloudinaryServiceImpl(
                unconfiguredCloudinary(), "foodai/food_images", true, tempDir.toString());

        byte[] pngMagic = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
        MockMultipartFile file = new MockMultipartFile("file", "pho_bo.png", "image/png", pngMagic);

        var res = service.uploadFoodImage(file);
        assertTrue(res.getPublicId().startsWith("local/food_"));
        assertTrue(res.getSecureUrl().startsWith("/api/v1/images/local/food_"));
        assertEquals("png", res.getFormat());

        String filename = res.getPublicId().substring("local/".length());
        Path resolved = service.resolveLocalImage(filename);
        assertNotNull(resolved);
        assertTrue(Files.isRegularFile(resolved));

        assertNull(service.resolveLocalImage("../etc/passwd"), "Path traversal must be rejected");
        assertNull(service.resolveLocalImage("not_matching_pattern.png"), "Non-canonical filenames must be rejected");

        var del = service.deleteImage(res.getPublicId());
        assertEquals("ok", del.get("result"));
        assertFalse(Files.exists(resolved));
    }

    @Test
    void rejectsDisguisedHtmlOrExecutableBytesWithPngExtension() {
        CloudinaryServiceImpl service = new CloudinaryServiceImpl(
                unconfiguredCloudinary(), "foodai/food_images", true, tempDir.toString());

        MockMultipartFile disguised = new MockMultipartFile(
                "file", "exploit.png", "image/png", "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));

        assertThrows(InvalidImageException.class, () -> service.uploadFoodImage(disguised));
    }
}
