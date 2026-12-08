package local.acp.diagnostics;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.stream.FileImageInputStream;

final class AttachmentThumbnail {
    static final int SIDE = 72;

    static boolean candidate(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return switch (name.substring(name.lastIndexOf('.') + 1)) {
            case "png", "jpg", "jpeg", "gif", "bmp" -> name.contains(".");
            default -> false;
        };
    }

    // Called off the UI thread. Decode only the first frame, with bounded input and sampled output.
    static BufferedImage read(Path path) throws IOException {
        if (!Files.isRegularFile(path) || Files.size(path) > 32L*1024*1024) return null;
        try (var in = new FileImageInputStream(path.toFile())) {
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return null;
            var reader = readers.next();
            try {
                reader.setInput(in, true, true);
                int w=reader.getWidth(0), h=reader.getHeight(0);
                if (w<=0 || h<=0 || (long)w*h>32_000_000) return null;
                int step=Math.max(1,Math.max(w,h)/SIDE);
                var param=reader.getDefaultReadParam();param.setSourceSubsampling(step,step,0,0);
                var source=reader.read(0,param);
                double scale=Math.min(1.0,(double)SIDE/Math.max(w,h));
                var out=new BufferedImage(Math.max(1,(int)Math.round(w*scale)),Math.max(1,(int)Math.round(h*scale)),BufferedImage.TYPE_INT_ARGB);
                var g=out.createGraphics();
                try {g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);g.drawImage(source,0,0,out.getWidth(),out.getHeight(),null);}
                finally {g.dispose();}
                return out;
            } finally {reader.dispose();}
        }
    }
}
