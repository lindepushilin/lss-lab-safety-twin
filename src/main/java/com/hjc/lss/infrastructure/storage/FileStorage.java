package com.hjc.lss.infrastructure.storage;

import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.exception.BizException;
import com.hjc.lss.config.LssProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * 本地文件存储（平面图、现场照片）。
 *
 * <p>安全约束（SRS 4.2（7））：只接受 jpg/png，单文件 ≤ 5 MB；
 * 保存时<b>不使用用户原始文件名</b>——原始名可能带 {@code ../} 路径穿越或特殊字符，
 * 统一用“年月目录 + UUID + 扩展名”，既安全又便于按时间归档。</p>
 *
 * <p>生产环境可替换为对象存储：本类只有 {@link #save} 一个对外方法，
 * 换成 OSS/MinIO 实现时业务代码无需改动。</p>
 */
@Component
public class FileStorage {

    private static final Set<String> ALLOWED_EXT = Set.of("jpg", "jpeg", "png");
    private static final long MAX_SIZE = 5L * 1024 * 1024;

    private final Path root;

    public FileStorage(LssProperties props) {
        this.root = Paths.get(props.getStorage().root()).toAbsolutePath().normalize();
    }

    /**
     * 保存上传文件。
     *
     * @param file   上传文件
     * @param subDir 子目录：plan（平面图）/ photo（现场照片）
     * @return 可直接访问的相对路径，如 {@code /uploads/photo/202612/xxx.png}
     */
    public String save(MultipartFile file, String subDir) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.FILE_TYPE_NOT_ALLOWED, "请选择要上传的图片");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new BizException(ErrorCode.FILE_TYPE_NOT_ALLOWED, "图片不能超过 5 MB");
        }
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String ext = original.contains(".")
                ? original.substring(original.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT)
                : "";
        if (!ALLOWED_EXT.contains(ext)) {
            throw new BizException(ErrorCode.FILE_TYPE_NOT_ALLOWED);
        }

        String month = LocalDate.now().toString().substring(0, 7).replace("-", "");
        String fileName = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        Path targetDir = root.resolve(subDir).resolve(month);
        try {
            Files.createDirectories(targetDir);
            file.transferTo(targetDir.resolve(fileName).toFile());
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "图片保存失败，请重试");
        }
        return "/uploads/" + subDir + "/" + month + "/" + fileName;
    }
}
