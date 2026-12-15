package com.botpilot;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Captures what's on the game window (world, HUD, minimap mods, chat...) as a JPEG
 * the AI can look at. Callable from any thread.
 */
final class ScreenGrab {
	private static final int MAX_WIDTH = 1280;

	private ScreenGrab() {}

	/** Base64 JPEG of the current frame, scaled to at most 1280 px wide. */
	static String captureBase64() throws Exception {
		Minecraft mc = Minecraft.getInstance();
		CompletableFuture<BufferedImage> result = new CompletableFuture<>();
		mc.execute(() -> {
			try {
				Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
					try { result.complete(toBuffered(image)); }
					catch (Throwable t) { result.completeExceptionally(t); }
					finally { image.close(); }
				});
			} catch (Throwable t) {
				result.completeExceptionally(t);
			}
		});
		BufferedImage frame = result.get(10, TimeUnit.SECONDS);
		return Base64.getEncoder().encodeToString(jpeg(scale(frame), 0.8f));
	}

	private static BufferedImage toBuffered(NativeImage image) {
		int w = image.getWidth(), h = image.getHeight();
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < h; y++)
			for (int x = 0; x < w; x++)
				out.setRGB(x, y, image.getPixel(x, y) & 0xFFFFFF); // NativeImage pixels are ARGB
		return out;
	}

	private static BufferedImage scale(BufferedImage src) {
		if (src.getWidth() <= MAX_WIDTH) return src;
		int w = MAX_WIDTH, h = Math.round(src.getHeight() * (MAX_WIDTH / (float) src.getWidth()));
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = out.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.drawImage(src, 0, 0, w, h, null);
		g.dispose();
		return out;
	}

	private static byte[] jpeg(BufferedImage img, float quality) throws Exception {
		ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
			writer.setOutput(out);
			ImageWriteParam p = writer.getDefaultWriteParam();
			p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			p.setCompressionQuality(quality);
			writer.write(null, new IIOImage(img, null, null), p);
		} finally {
			writer.dispose();
		}
		return bytes.toByteArray();
	}
}
