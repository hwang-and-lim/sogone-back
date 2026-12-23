package org.example.sogone.external.appleMusic.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AppleAlbumResponse(
	List<AppleAlbum> data
) {
	// 없는 id면 Apple이 404를 주지만, 200 + 빈 배열인 경우도 대비해 null 반환
	public AppleAlbum first() {
		return (data == null || data.isEmpty()) ? null : data.get(0);
	}
}
