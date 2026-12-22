package com.bydspotifymanager.app;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;

/** Java2D adapter for the Android icon renderer; patch logic stays in the shared engines. */
final class IconBrandingUtil {
    static final String ADAPTIVE_FOREGROUND_XML = "res/drawable/ic_launcher_renaissance_foreground.xml";
    static final String ADAPTIVE_FOREGROUND_PNG = "res/drawable/ic_launcher_renaissance_foreground.png";
    static final String[] DENSITY_ICONS = {
            "res/mipmap-mdpi-v4/ic_launcher_renaissance.webp",
            "res/mipmap-hdpi-v4/ic_launcher_renaissance.webp",
            "res/mipmap-xhdpi-v4/ic_launcher_renaissance.webp",
            "res/mipmap-xxhdpi-v4/ic_launcher_renaissance.webp",
            "res/mipmap-xxxhdpi-v4/ic_launcher_renaissance.webp"
    };

    private IconBrandingUtil() {}

    static boolean isDensityIcon(String path) {
        for (String candidate : DENSITY_ICONS) if (candidate.equals(path)) return true;
        return false;
    }

    static int normaliseHue(int degrees) {
        int normalized = degrees % 360;
        return normalized < 0 ? normalized + 360 : normalized;
    }

    static byte[] brandDensityIcon(byte[] data, int hueDegrees, boolean plusBadge) throws IOException {
        // Android BitmapFactory detects the image by its header. PNG payloads also work at the
        // existing .webp resource paths, preserving the locked binary resource table offsets.
        return png(renderPreview(decode(data), hueDegrees, plusBadge));
    }

    static byte[] buildAdaptiveForegroundPng(byte[] data, int hueDegrees, boolean plusBadge) throws IOException {
        BufferedImage branded = renderPreview(decode(data), hueDegrees, plusBadge);
        BufferedImage output = new BufferedImage(432, 432, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = output.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(branded, 96, 96, 240, 240, null);
        } finally { graphics.dispose(); }
        return png(output);
    }

    static byte[] retargetAdaptiveForegroundResource(byte[] resources) {
        byte[] out = IoUtil.replaceSameLength(resources, ADAPTIVE_FOREGROUND_XML.getBytes(StandardCharsets.UTF_8),
                ADAPTIVE_FOREGROUND_PNG.getBytes(StandardCharsets.UTF_8));
        return IoUtil.replaceSameLength(out, ADAPTIVE_FOREGROUND_XML.getBytes(StandardCharsets.UTF_16LE),
                ADAPTIVE_FOREGROUND_PNG.getBytes(StandardCharsets.UTF_16LE));
    }

    static BufferedImage renderPreview(BufferedImage source, int hueDegrees, boolean plusBadge) {
        int width = source.getWidth(), height = source.getHeight();
        BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int hue = normaliseHue(hueDegrees);
        float[] hsv = new float[3];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int pixel = source.getRGB(x, y);
            int alpha = pixel >>> 24;
            if (alpha != 0 && hue != 0) {
                Color.RGBtoHSB((pixel >> 16) & 255, (pixel >> 8) & 255, pixel & 255, hsv);
                if (hsv[1] > 0.05f) hsv[0] = (hsv[0] + hue / 360f) % 1f;
                pixel = (alpha << 24) | (Color.HSBtoRGB(hsv[0], hsv[1], hsv[2]) & 0xffffff);
            }
            output.setRGB(x, y, pixel);
        }
        if (plusBadge) {
            Graphics2D graphics = output.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                float cx = width * 0.78f, cy = height * 0.78f;
                float radius = Math.min(width, height) * 0.18f;
                graphics.setColor(new Color(0xe6000000, true));
                graphics.fill(new Ellipse2D.Float(cx - radius, cy - radius, radius * 2, radius * 2));
                graphics.setColor(Color.WHITE);
                graphics.setStroke(new BasicStroke(Math.max(2f, radius * 0.34f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                float arm = radius * 0.55f;
                graphics.draw(new Line2D.Float(cx - arm, cy, cx + arm, cy));
                graphics.draw(new Line2D.Float(cx, cy - arm, cx, cy + arm));
            } finally { graphics.dispose(); }
        }
        return output;
    }

    private static BufferedImage decode(byte[] bytes) throws IOException {
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(bytes));
        if (decoded == null) throw new IOException("Cannot decode Spotify launcher icon. The WebP decoder must be present.");
        return decoded;
    }

    private static byte[] png(BufferedImage image) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", bytes)) throw new IOException("Cannot encode Spotify launcher icon.");
        return bytes.toByteArray();
    }
}
