package org.example.sogone.image;

import static org.assertj.core.api.Assertions.*;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import javax.imageio.ImageIO;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.exif.ExifIFD0Directory;

class ImageResizerTest {
	private final ImageResizer resizer = new ImageResizer();

	@Test
	void 비율을_지키며_긴_변을_512로_줄이고_작은_사진은_키우지_않는다() throws Exception {
		assertSize(resizer.toJpeg(encode(image(4000, 3000, BufferedImage.TYPE_INT_RGB), "jpg"), 512), 512, 384);
		assertSize(resizer.toJpeg(encode(image(300, 1500, BufferedImage.TYPE_INT_RGB), "png"), 512), 102, 512);
		assertSize(resizer.toJpeg(encode(image(100, 50, BufferedImage.TYPE_INT_RGB), "png"), 512), 100, 50);
		assertSize(resizer.toJpeg(encode(image(5000, 2, BufferedImage.TYPE_INT_RGB), "png"), 512), 512, 1);
	}

	@Test
	void 투명한_PNG는_흰_배경의_JPG가_된다() throws Exception {
		byte[] result = resizer.toJpeg(encode(new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB), "png"), 512);
		assertThat(new Color(decode(result).getRGB(100, 100)).getRed()).isGreaterThan(250);
	}

	/** 원본 왼쪽 위만 빨간색 → 방향을 적용한 뒤 빨간색이 있어야 할 모서리 */
	@ParameterizedTest
	@CsvSource({"1,L,T", "2,R,T", "3,R,B", "4,L,B", "5,L,T", "6,R,T", "7,R,B", "8,L,B"})
	void 사진_방향을_바로잡고_사진_정보는_지운다(int orientation, String x, String y) throws Exception {
		BufferedImage source = image(400, 200, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = source.createGraphics();
		g.setColor(Color.RED);
		g.fillRect(0, 0, 60, 60);
		g.dispose();

		byte[] result = resizer.toJpeg(withOrientation(encode(source, "jpg"), orientation), 512);

		BufferedImage rotated = decode(result);
		assertThat(rotated.getWidth()).isEqualTo(orientation >= 5 ? 200 : 400);
		Color corner = new Color(rotated.getRGB(x.equals("L") ? 20 : rotated.getWidth() - 20,
			y.equals("T") ? 20 : rotated.getHeight() - 20));
		assertThat(corner.getRed()).isGreaterThan(200);
		assertThat(corner.getBlue()).isLessThan(60);
		assertThat(ImageMetadataReader.readMetadata(new ByteArrayInputStream(result))
			.getFirstDirectoryOfType(ExifIFD0Directory.class)).isNull();
	}

	@Test
	void 이미지가_아니거나_깨졌거나_지원하지_않는_형식이면_INVALID_IMAGE() throws Exception {
		byte[] jpeg = encode(image(800, 600, BufferedImage.TYPE_INT_RGB), "jpg");
		assertInvalid("<svg onload=alert(1)>".getBytes(StandardCharsets.UTF_8));
		assertInvalid(new byte[0]);
		assertInvalid(Arrays.copyOf(jpeg, 100));
		assertInvalid(encode(image(100, 100, BufferedImage.TYPE_INT_RGB), "gif"));
	}

	@Test
	void 펼치면_너무_큰_이미지는_읽기_전에_거절한다() throws Exception {
		byte[] png = encode(image(10, 10, BufferedImage.TYPE_INT_RGB), "png");
		ByteBuffer.wrap(png).putInt(16, 50_000).putInt(20, 50_000);   // PNG 헤더의 가로·세로만 바꾼 파일
		var crc = new java.util.zip.CRC32();
		crc.update(png, 12, 17);
		ByteBuffer.wrap(png).putInt(29, (int)crc.getValue());

		assertInvalid(png);
	}

	/* ========================= 헬퍼 ========================= */

	private void assertInvalid(byte[] source) {
		assertThatThrownBy(() -> resizer.toJpeg(source, 512)).isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode()).isEqualTo(ErrorCode.INVALID_IMAGE);
	}

	private static void assertSize(byte[] jpeg, int width, int height) throws Exception {
		BufferedImage image = decode(jpeg);
		assertThat(image.getWidth()).isEqualTo(width);
		assertThat(image.getHeight()).isEqualTo(height);
	}

	private static BufferedImage image(int width, int height, int type) {
		BufferedImage image = new BufferedImage(width, height, type);
		Graphics2D g = image.createGraphics();
		g.setColor(Color.BLUE);
		g.fillRect(0, 0, width, height);
		g.dispose();
		return image;
	}

	private static byte[] encode(BufferedImage image, String format) throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		assertThat(ImageIO.write(image, format, out)).isTrue();
		return out.toByteArray();
	}

	private static BufferedImage decode(byte[] bytes) throws Exception {
		return ImageIO.read(new ByteArrayInputStream(bytes));
	}

	/** JPG 맨 앞(SOI 다음)에 방향만 적은 EXIF를 넣는다 */
	private static byte[] withOrientation(byte[] jpeg, int orientation) {
		ByteBuffer exif = ByteBuffer.allocate(36);
		exif.putShort((short)0xFFE1).putShort((short)34).put("Exif\0\0".getBytes(StandardCharsets.US_ASCII));
		exif.put("MM".getBytes(StandardCharsets.US_ASCII)).putShort((short)42).putInt(8);
		exif.putShort((short)1).putShort((short)0x0112).putShort((short)3).putInt(1).putShort((short)orientation)
			.putShort((short)0).putInt(0);
		return ByteBuffer.allocate(jpeg.length + 36).put(jpeg, 0, 2).put(exif.array()).put(jpeg, 2, jpeg.length - 2)
			.array();
	}
}
