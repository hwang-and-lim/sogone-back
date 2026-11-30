package org.example.sogone.external.appleMusic.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 앨범아트
 * URL 템플릿({w}x{h}), 최대 크기, 대표 배경색
 *
 * @param url
 * @param width
 * @param height
 * @param bgColor
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AppleArtwork(
	String url,
	Integer width,
	Integer height,
	String bgColor
) {
}