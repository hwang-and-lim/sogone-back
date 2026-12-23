package org.example.sogone.external.appleMusic.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 제네릭으로 앨범, 아티스트, 곡을 공통을로 사용
 * next는 더보기 페이지에 사용
 *
 * @param data
 * @param next
 * @param <T>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AppleRelationship<T>(
	List<T> data,
	String next
) {
	public T first() {
		return (data == null || data.isEmpty()) ? null : data.get(0);
	}
}
