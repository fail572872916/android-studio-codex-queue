package local.acp.diagnostics;

import javax.imageio.ImageIO;
import javax.swing.ImageIcon;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;

final class ClipboardImages {
    static final String PASTE_HINT = "可粘贴文字、截图，或从文件管理器复制的文件。";
    private static final long MAX_PIXELS = 20_000_000;
    private static final long MAX_BYTES = 24L * 1024 * 1024;

    private ClipboardImages() {}

    static Path save(Path directory, Image image) throws IOException {
        int width = image.getWidth(null), height = image.getHeight(null);
        if (width < 0 || height < 0) {
            var loaded = new ImageIcon(image);
            width = loaded.getIconWidth();
            height = loaded.getIconHeight();
        }
        if (width <= 0 || height <= 0) throw new IOException("无法读取剪贴板图片。");
        if ((long) width * height > MAX_PIXELS)
            throw new IOException("截图超过 2000 万像素，请缩小后再粘贴。");

        BufferedImage pixels;
        if (image instanceof BufferedImage buffered) {
            pixels = buffered;
        } else {
            pixels = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            var graphics = pixels.createGraphics();
            try {
                if (!graphics.drawImage(image, 0, 0, null)) throw new IOException("无法读取剪贴板图片。");
            } finally {
                graphics.dispose();
            }
        }

        Path file = Files.createTempFile(Files.createDirectories(directory), "截图-", ".png");
        boolean saved = false;
        try {
            if (!ImageIO.write(pixels, "png", file.toFile())) throw new IOException("无法编码剪贴板图片。");
            if (Files.size(file) > MAX_BYTES) throw new IOException("截图超过 24 MB，请缩小后再粘贴。");
            saved = true;
            return file;
        } finally {
            if (!saved) discard(file);
        }
    }

    static void discard(Path file) {
        try { Files.deleteIfExists(file); }
        catch (IOException | SecurityException ignored) {}
    }
}
