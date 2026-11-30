package org.example.sogone.external.appleMusic.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 곡 조회 응답의 최상위.
 * Apple은 하나를 조회해도 배열로 주기 때문에 first 메서드로 꺼냄
 *
 * @param data
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AppleTrackResponse(
	List<AppleTrack> data
) {
	public AppleTrack first() {
		return (data == null || data.isEmpty()) ? null : data.get(0);
	}
}
