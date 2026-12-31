package org.example.sogone.image;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Semaphore;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.springframework.stereotype.Component;

import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.MetadataException;
import com.drew.metadata.exif.ExifIFD0Directory;

import lombok.extern.slf4j.Slf4j;

/**
 * 올린 사진을 작은 JPG로 바꾼다.
 * 확장자가 아니라 내용으로 JPG·PNG인지 확인하고, 새로 그려서 저장하므로 위치 같은 사진 정보가 남지 않는다
 */
@Slf4j
@Component
public class ImageResizer {
	private static final Set<String> FORMATS = Set.of("jpeg", "png");
	/** 파일은 작아도 펼치면 아주 큰 이미지로 메모리를 채우는 것을 막는다 */
	private static final long MAX_PIXELS = 60_000_000;
	private static final float JPEG_QUALITY = 0.85f;

	/** 동시에 여러 장을 펼쳐 메모리가 부족해지지 않게 한다 */
	private final Semaphore permits = new Semaphore(2);

	/**
	 * 비율을 지키며 긴 변을 maxSide 이하로 줄인 JPG.
	 * @throws BusinessException JPG·PNG가 아니거나 읽을 수 없으면 INVALID_IMAGE
	 */
	public byte[] toJpeg(byte[] source, int maxSide) {
		permits.acquireUninterruptibly();
		try {
			return writeJpeg(rotate(scale(read(source, maxSide), maxSide), orientation(source)));
		} catch (IOException | RuntimeException e) {   // 깨진 파일이면 ImageIO가 여러 종류의 예외를 던진다
			log.warn("이미지를 읽을 수 없음: {}", e.toString());
			throw new BusinessException(ErrorCode.INVALID_IMAGE);
		} finally {
			permits.release();
		}
	}

	private static BufferedImage read(byte[] source, int maxSide) throws IOException {
		try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(source))) {
			Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
			if (!readers.hasNext()) {
				throw new IOException("이미지가 아님");
			}
			ImageReader reader = readers.next();
			try {
				if (!FORMATS.contains(reader.getFormatName().toLowerCase(Locale.ROOT))) {
					throw new IOException("지원하지 않는 형식: " + reader.getFormatName());
				}
				reader.setInput(input, true, true);
				int width = reader.getWidth(0), height = reader.getHeight(0);
				if ((long)width * height > MAX_PIXELS) {
					throw new IOException("너무 큰 이미지: " + width + "x" + height);
				}
				// 큰 사진은 최종 크기의 2배 이상만 남기고 띄엄띄엄 읽어 메모리를 아낀다
				int step = Math.max(1, Math.max(width, height) / (maxSide * 2));
				ImageReadParam param = reader.getDefaultReadParam();
				param.setSourceSubsampling(Math.min(step, width), Math.min(step, height), 0, 0);
				return reader.read(0, param);
			} finally {
				reader.dispose();
			}
		}
	}

	/** 투명한 부분은 흰색으로 채운다 (JPG는 투명을 지원하지 않는다) */
	private static BufferedImage scale(BufferedImage image, int maxSide) {
		double ratio = Math.min(1.0, (double)maxSide / Math.max(image.getWidth(), image.getHeight()));
		int width = Math.max(1, (int)Math.round(image.getWidth() * ratio));
		int height = Math.max(1, (int)Math.round(image.getHeight() * ratio));
		BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = scaled.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.drawImage(image, 0, 0, width, height, Color.WHITE, null);
		g.dispose();
		return scaled;
	}

	/** 휴대폰 사진은 돌려서 저장하지 않고 방향 정보(EXIF 1~8)만 적어 두므로, 정보를 지우기 전에 실제로 돌린다 */
	private static BufferedImage rotate(BufferedImage image, int orientation) {
		int w = image.getWidth(), h = image.getHeight();
		AffineTransform transform = switch (orientation) {
			case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);
			case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);
			case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);
			case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
			case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);
			case 7 -> new AffineTransform(0, -1, -1, 0, h, w);
			case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);
			default -> null;
		};
		if (transform == null) {
			return image;
		}
		boolean swapped = orientation >= 5;
		BufferedImage rotated = new BufferedImage(swapped ? h : w, swapped ? w : h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = rotated.createGraphics();
		g.drawImage(image, transform, null);
		g.dispose();
		return rotated;
	}

	private static int orientation(byte[] source) {
		try {
			var exif = ImageMetadataReader.readMetadata(new ByteArrayInputStream(source))
				.getFirstDirectoryOfType(ExifIFD0Directory.class);
			return exif != null && exif.containsTag(ExifIFD0Directory.TAG_ORIENTATION)
				? exif.getInt(ExifIFD0Directory.TAG_ORIENTATION) : 1;
		} catch (ImageProcessingException | MetadataException | IOException e) {
			return 1;   // 방향 정보를 못 읽어도 사진은 쓸 수 있다
		}
	}

	private static byte[] writeJpeg(BufferedImage image) throws IOException {
		ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (var output = new MemoryCacheImageOutputStream(out)) {
			ImageWriteParam param = writer.getDefaultWriteParam();
			param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			param.setCompressionQuality(JPEG_QUALITY);
			writer.setOutput(output);
			writer.write(null, new IIOImage(image, null, null), param);
		} finally {
			writer.dispose();
		}
		return out.toByteArray();
	}
}
