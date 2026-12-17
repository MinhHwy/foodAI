package com.foodai.backend.service.impl;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import com.foodai.backend.common.error.ApiException;
import com.foodai.backend.dto.response.ImageUploadResponse;
import com.foodai.backend.exception.InvalidImageException;
import com.foodai.backend.service.CloudinaryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * [BE-05] Implementation tích hợp Cloudinary kèm chế độ lưu trữ cục bộ an toàn (local persistent fallback)
 * giúp hệ thống chạy độc lập trong Docker/clean-room khi chưa cấu hình tài khoản Cloudinary riêng.
 */
@Service
public class CloudinaryServiceImpl implements CloudinaryService {

    private static final Logger log = LoggerFactory.getLogger(CloudinaryServiceImpl.class);

    public static final Pattern SAFE_LOCAL_FILENAME =
            Pattern.compile("^food_[0-9]{13}_[a-f0-9]{32}\\.(jpg|jpeg|png|webp)$");

    private static final List<String> ALLOWED_MIME_TYPES = Arrays.asList(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/webp"
    );

    private static final long MAX_FILE_SIZE_BYTES = 10 * 1024 * 1024; // 10MB

    private final Cloudinary cloudinary;
    private final String uploadFolder;
    private final boolean localFallbackEnabled;
    private final Path localUploadDir;

    /** Legacy 1-arg constructor preserved for unit tests expecting strict Cloudinary check. */
    public CloudinaryServiceImpl(Cloudinary cloudinary) {
        this(cloudinary, "foodai/food_images", false, "./data/uploads");
    }

    @Autowired
    public CloudinaryServiceImpl(
            Cloudinary cloudinary,
            @Value("${cloudinary.folder:foodai/food_images}") String uploadFolder,
            @Value("${foodai.storage.local-fallback-enabled:true}") boolean localFallbackEnabled,
            @Value("${foodai.storage.local-dir:./data/uploads}") String localUploadDir) {
        this.cloudinary = cloudinary;
        this.uploadFolder = isBlank(uploadFolder) ? "foodai/food_images" : uploadFolder.trim();
        this.localFallbackEnabled = localFallbackEnabled;
        String dir = isBlank(localUploadDir) ? "./data/uploads" : localUploadDir.trim();
        this.localUploadDir = Paths.get(dir).toAbsolutePath().normalize();
    }

    @Override
    public ImageUploadResponse uploadFoodImage(MultipartFile file) {
        // 1. Kiểm tra file rỗng
        if (file == null || file.isEmpty()) {
            throw new InvalidImageException("Vui lòng chọn một tệp hình ảnh món ăn hợp lệ.");
        }

        // 2. Kiểm tra dung lượng file (tối đa 10MB)
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new InvalidImageException("Kích thước tệp vượt quá giới hạn 10MB cho phép.");
        }

        // 3. Kiểm tra MIME type
        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_MIME_TYPES.contains(contentType.toLowerCase(Locale.ROOT))) {
            throw new InvalidImageException("Định dạng ảnh không được hỗ trợ. Chỉ chấp nhận các định dạng: JPG, JPEG, PNG, WEBP.");
        }

        // 4. Kiểm tra đuôi mở rộng file gốc
        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null || !hasValidExtension(originalFilename)) {
            throw new InvalidImageException("Phần mở rộng tệp không hợp lệ. Vui lòng tải lên tệp ảnh hợp lệ.");
        }

        if (!isCloudinaryConfigured()) {
            if (localFallbackEnabled) {
                return saveFoodImageLocally(file, originalFilename);
            }
            requireCloudinaryConfigured();
        }

        try {
            String customPublicId = "food_" + System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 8);

            @SuppressWarnings("unchecked")
            Map<String, Object> uploadParams = ObjectUtils.asMap(
                    "folder", uploadFolder,
                    "public_id", customPublicId,
                    "resource_type", "image",
                    "overwrite", false
            );

            @SuppressWarnings("unchecked")
            Map<String, Object> uploadResult = cloudinary.uploader().upload(file.getBytes(), uploadParams);

            String publicId = (String) uploadResult.get("public_id");
            String secureUrl = (String) uploadResult.get("secure_url");
            String format = (String) uploadResult.get("format");
            Number bytesNumber = (Number) uploadResult.get("bytes");
            Number widthNumber = (Number) uploadResult.get("width");
            Number heightNumber = (Number) uploadResult.get("height");

            long bytes = bytesNumber != null ? bytesNumber.longValue() : file.getSize();
            int width = widthNumber != null ? widthNumber.intValue() : 0;
            int height = heightNumber != null ? heightNumber.intValue() : 0;

            return new ImageUploadResponse(
                    publicId,
                    secureUrl,
                    originalFilename,
                    format,
                    bytes,
                    width,
                    height
            );

        } catch (IOException | RuntimeException e) {
            log.error("Cloudinary image upload failed (exception={})", e.getClass().getSimpleName());
            throw new ApiException.ServiceUnavailableException(
                    "Tải ảnh lên dịch vụ lưu trữ (Cloudinary) thất bại. Vui lòng kiểm tra cấu hình hoặc thử lại sau.");
        }
    }

    private ImageUploadResponse saveFoodImageLocally(MultipartFile file, String originalFilename) {
        try {
            byte[] bytes = file.getBytes();
            if (bytes.length == 0 || bytes.length > MAX_FILE_SIZE_BYTES) {
                throw new InvalidImageException("Tệp hình ảnh rỗng hoặc vượt quá giới hạn 10MB.");
            }
            String detectedFormat = detectMagicImageFormat(bytes);
            if (detectedFormat == null) {
                throw new InvalidImageException("Nội dung tệp không phải định dạng ảnh hợp lệ (JPEG, PNG, WEBP).");
            }

            int width = 0;
            int height = 0;
            try {
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
                if (img != null) {
                    width = img.getWidth();
                    height = img.getHeight();
                }
            } catch (Exception ignored) {
                // WEBP without ImageIO plugin keeps dimensions 0 while magic-byte validation passes.
            }

            Files.createDirectories(localUploadDir);
            String uuidHex = UUID.randomUUID().toString().replace("-", "").toLowerCase(Locale.ROOT);
            String filename = "food_" + System.currentTimeMillis() + "_" + uuidHex + "." + detectedFormat;
            Path target = localUploadDir.resolve(filename).normalize();
            if (!target.startsWith(localUploadDir)) {
                throw new InvalidImageException("Tên tệp tải lên không hợp lệ.");
            }
            Files.write(target, bytes, StandardOpenOption.CREATE_NEW);

            return new ImageUploadResponse(
                    "local/" + filename,
                    "/api/v1/images/local/" + filename,
                    originalFilename,
                    detectedFormat,
                    bytes.length,
                    width,
                    height
            );
        } catch (InvalidImageException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            log.error("Local image fallback upload failed (exception={})", e.getClass().getSimpleName());
            throw new ApiException.ServiceUnavailableException(
                    "Không thể lưu trữ ảnh món ăn trên máy chủ cục bộ. Vui lòng thử lại sau.");
        }
    }

    @Override
    public Path resolveLocalImage(String filename) {
        if (!localFallbackEnabled || filename == null || !SAFE_LOCAL_FILENAME.matcher(filename).matches()) {
            return null;
        }
        Path target = localUploadDir.resolve(filename).normalize();
        if (!target.startsWith(localUploadDir) || !Files.isRegularFile(target)) {
            return null;
        }
        return target;
    }

    @Override
    public Map<String, Object> deleteImage(String publicId) {
        if (publicId == null || publicId.trim().isEmpty()) {
            throw new InvalidImageException("Public ID của ảnh không được để trống.");
        }
        if (localFallbackEnabled && publicId.startsWith("local/")) {
            String filename = publicId.substring("local/".length());
            if (!SAFE_LOCAL_FILENAME.matcher(filename).matches()) {
                throw new InvalidImageException("Public ID ảnh cục bộ không hợp lệ.");
            }
            try {
                Path target = localUploadDir.resolve(filename).normalize();
                boolean deleted = target.startsWith(localUploadDir) && Files.deleteIfExists(target);
                return Map.of("result", deleted ? "ok" : "not found", "storage", "local");
            } catch (IOException e) {
                log.error("Local image delete failed (exception={})", e.getClass().getSimpleName());
                throw new ApiException.ServiceUnavailableException("Xóa ảnh cục bộ thất bại.");
            }
        }
        requireCloudinaryConfigured();
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> result = cloudinary.uploader().destroy(publicId, ObjectUtils.emptyMap());
            return result;
        } catch (IOException | RuntimeException e) {
            log.error("Cloudinary image delete failed (exception={})", e.getClass().getSimpleName());
            throw new ApiException.ServiceUnavailableException(
                    "Xóa ảnh trên dịch vụ lưu trữ (Cloudinary) thất bại. Vui lòng thử lại sau.");
        }
    }

    private boolean isCloudinaryConfigured() {
        return cloudinary != null
                && cloudinary.config != null
                && !isBlank(cloudinary.config.cloudName)
                && !isBlank(cloudinary.config.apiKey)
                && !isBlank(cloudinary.config.apiSecret);
    }

    private void requireCloudinaryConfigured() {
        List<String> missing = new ArrayList<>();
        if (cloudinary == null || cloudinary.config == null) {
            missing.addAll(List.of("CLOUDINARY_CLOUD_NAME", "CLOUDINARY_API_KEY", "CLOUDINARY_API_SECRET"));
        } else {
            if (isBlank(cloudinary.config.cloudName)) missing.add("CLOUDINARY_CLOUD_NAME");
            if (isBlank(cloudinary.config.apiKey)) missing.add("CLOUDINARY_API_KEY");
            if (isBlank(cloudinary.config.apiSecret)) missing.add("CLOUDINARY_API_SECRET");
        }
        if (!missing.isEmpty()) {
            log.error("Cloudinary is not configured; missing environment variables: {}", String.join(", ", missing));
            throw new ApiException.ServiceUnavailableException(
                    "Dịch vụ lưu trữ ảnh (Cloudinary) chưa được cấu hình trên máy chủ.");
        }
    }

    private static String detectMagicImageFormat(byte[] bytes) {
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A) {
            return "png";
        }
        if (bytes.length >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "webp";
        }
        return null;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private boolean hasValidExtension(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp");
    }
}
