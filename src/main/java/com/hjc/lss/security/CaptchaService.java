package com.hjc.lss.security;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

/**
 * 图形验证码（SRS 4.2（3）：账号 + 密码 + 图形验证码）。
 *
 * <p>采用算术验证码而不是字母验证码：一是人眼识别成本低，二是避免 0/O、1/l 混淆；
 * 题目以图片形式下发，答案只存在服务端内存，校验后立即删除（一次性使用）。</p>
 *
 * <p>有效期 2 分钟；同一次登录失败后验证码即失效，防止暴力重试。</p>
 */
@Component
public class CaptchaService {

    private static final int WIDTH = 120;
    private static final int HEIGHT = 40;
    private static final long TTL_MILLIS = 120_000L;

    private final Map<String, Entry> store = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    /**
     * 生成验证码。
     *
     * @return captchaId 与 base64 图片（前端用 {@code data:image/png;base64,...} 展示）
     */
    public Captcha generate() {
        int a = random.nextInt(9) + 1;
        int b = random.nextInt(9) + 1;
        // 保证结果为非负，避免出现 “3-7” 这类不便口算的题目
        boolean plus = random.nextBoolean();
        int answer = plus ? a + b : Math.max(a, b) - Math.min(a, b);
        String text = plus ? a + "+" + b + "=?" : Math.max(a, b) + "-" + Math.min(a, b) + "=?";

        String id = UUID.randomUUID().toString().replace("-", "");
        store.put(id, new Entry(String.valueOf(answer), System.currentTimeMillis() + TTL_MILLIS));
        return new Captcha(id, draw(text));
    }

    /**
     * 校验验证码；无论成功与否都删除，保证一次性。
     *
     * @return true 表示正确且未过期
     */
    public boolean verify(String captchaId, String input) {
        Entry entry = store.remove(captchaId);
        if (entry == null || entry.expireAt < System.currentTimeMillis() || input == null) {
            return false;
        }
        return entry.code.equals(input.trim());
    }

    /** 绘制图片：随机颜色、随机旋转、干扰线与噪点 */
    private String draw(String text) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(245, 248, 252));
        g.fillRect(0, 0, WIDTH, HEIGHT);

        // 干扰线：3 条浅色曲线，既防机器识别又不影响阅读
        g.setStroke(new BasicStroke(1.2f));
        for (int i = 0; i < 3; i++) {
            g.setColor(new Color(150 + random.nextInt(80), 170 + random.nextInt(60), 200 + random.nextInt(40)));
            int x1 = random.nextInt(WIDTH / 2);
            int y1 = random.nextInt(HEIGHT);
            int x2 = WIDTH / 2 + random.nextInt(WIDTH / 2);
            int y2 = random.nextInt(HEIGHT);
            g.drawLine(x1, y1, x2, y2);
        }

        // 字符：每个字符独立旋转，字号 22
        char[] chars = text.toCharArray();
        for (int i = 0; i < chars.length; i++) {
            g.setFont(new Font("Arial", Font.BOLD, 22));
            g.setColor(new Color(20 + random.nextInt(90), 60 + random.nextInt(80), 120 + random.nextInt(60)));
            double angle = (random.nextDouble() - 0.5) * 0.5;
            int x = 12 + i * (WIDTH - 24) / chars.length;
            int y = 29 + random.nextInt(4);
            g.rotate(angle, x, y);
            g.drawString(String.valueOf(chars[i]), x, y);
            g.rotate(-angle, x, y);
        }
        // 噪点
        for (int i = 0; i < 40; i++) {
            image.setRGB(random.nextInt(WIDTH), random.nextInt(HEIGHT), 0x99AABB);
        }
        g.dispose();

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (Exception e) {
            throw new IllegalStateException("验证码生成失败", e);
        }
    }

    /** 验证码下发结构 */
    public record Captcha(String captchaId, String image) {
    }

    private static class Entry {
        private final String code;
        private final long expireAt;

        private Entry(String code, long expireAt) {
            this.code = code;
            this.expireAt = expireAt;
        }
    }
}
