package org.example.sogone.user;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Optional;

import javax.imageio.ImageIO;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.image.ImageStorage;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/** 프로필 이미지 업로드 (POST /api/me/profile-image)와 이전 이미지 정리. 저장소는 mock */
class ProfileImageApiIntegrationTest extends IntegrationTestSupport {
	private static final String BASE = "https://img.test/";

	@MockitoBean
	ImageStorage imageStorage;

	private TestUser me;

	@BeforeEach
	void setUp() throws Exception {
		me = newUser();
		given(imageStorage.putJpeg(anyString(), any())).willAnswer(inv -> BASE + inv.getArgument(0));
		given(imageStorage.keyOf(any())).willAnswer(inv -> Optional.ofNullable(inv.<String>getArgument(0))
			.filter(url -> url.startsWith(BASE)).map(url -> url.substring(BASE.length())));
	}

	@Test
	void 올리면_프로필_주소가_바뀌고_다시_올리면_이전_이미지를_지운다() throws Exception {
		upload(me, png()).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.profileImageUrl", isUnder(BASE + "profiles/" + me.id() + "/")))
			.andExpect(jsonPath("$.data.nickname").isString());
		String first = imageUrl(me);
		then(imageStorage).should(never()).delete(anyString());

		upload(me, png()).andExpect(status().isOk());

		assertThat(imageUrl(me)).isNotEqualTo(first);
		then(imageStorage).should(times(1)).delete(first.substring(BASE.length()));
	}

	@Test
	void 프로필에서_바꾸거나_비우거나_탈퇴하면_올린_이미지를_지운다() throws Exception {
		upload(me, png());
		String first = imageUrl(me);
		patch(me, first);                                     // 같은 주소면 그대로 둔다
		then(imageStorage).should(never()).delete(anyString());
		patch(me, "");
		then(imageStorage).should().delete(first.substring(BASE.length()));

		upload(me, png());
		String second = imageUrl(me);
		mockMvc.perform(delete("/api/me").header(HttpHeaders.AUTHORIZATION, me.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + PASSWORD + "\"}"))
			.andExpect(status().isNoContent());
		then(imageStorage).should().delete(second.substring(BASE.length()));
	}

	@Test
	void 다른_사용자의_이미지_주소를_넣었다가_바꿔도_그_이미지는_지우지_않는다() throws Exception {
		TestUser victim = newUser();
		upload(victim, png());
		patch(me, imageUrl(victim));

		upload(me, png()).andExpect(status().isOk());
		patch(me, imageUrl(victim));
		patch(me, "");

		then(imageStorage).should(never()).delete(startsWith("profiles/" + victim.id() + "/"));
	}

	@Test
	void 잘못된_파일은_400_큰_파일은_413_로그인하지_않으면_401() throws Exception {
		upload(me, "이미지가 아님".getBytes()).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("INVALID_IMAGE"));
		upload(me, new byte[10 * 1024 * 1024 + 1]).andExpect(status().is(413))
			.andExpect(jsonPath("$.data.code").value("FILE_TOO_LARGE"));
		mockMvc.perform(multipart("/api/me/profile-image").header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.data.code").value("INVALID_INPUT"));
		mockMvc.perform(multipart("/api/me/profile-image").file(file(png()))).andExpect(status().isUnauthorized());
		then(imageStorage).should(never()).putJpeg(anyString(), any());
	}

	@Test
	void 저장소_장애면_503이고_프로필은_그대로다() throws Exception {
		given(imageStorage.putJpeg(anyString(), any()))
			.willThrow(new BusinessException(ErrorCode.EXTERNAL_API_UNAVAILABLE));
		upload(me, png()).andExpect(status().isServiceUnavailable());
		assertThat(imageUrl(me)).isNull();
	}

	@Test
	void 한_시간에_10번을_넘으면_429() throws Exception {
		for (int i = 0; i < 10; i++) {
			upload(me, png()).andExpect(status().isOk());
		}
		upload(me, png()).andExpect(status().isTooManyRequests()).andExpect(header().exists(HttpHeaders.RETRY_AFTER));
	}

	/* ========================= 헬퍼 ========================= */

	private ResultActions upload(TestUser who, byte[] content) throws Exception {
		return mockMvc.perform(multipart("/api/me/profile-image").file(file(content))
			.header(HttpHeaders.AUTHORIZATION, who.bearer()));
	}

	private void patch(TestUser who, String url) throws Exception {
		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/me")
			.header(HttpHeaders.AUTHORIZATION, who.bearer()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"profileImageUrl\":\"" + url + "\"}")).andExpect(status().isOk());
	}

	private String imageUrl(TestUser who) {
		return jdbcTemplate.queryForObject("SELECT profile_image_url FROM users WHERE id = ?", String.class, who.id());
	}

	private static org.hamcrest.Matcher<String> isUnder(String prefix) {
		return org.hamcrest.Matchers.startsWith(prefix);
	}

	private static MockMultipartFile file(byte[] content) {
		return new MockMultipartFile("file", "photo.png", "image/png", content);
	}

	private static byte[] png() throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(40, 40, BufferedImage.TYPE_INT_RGB), "png", out);
		return out.toByteArray();
	}
}
