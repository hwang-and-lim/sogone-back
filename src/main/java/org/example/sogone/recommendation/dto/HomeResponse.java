package org.example.sogone.recommendation.dto;

import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 홈 화면.
 *
 * @param preparing 온보딩 직후 후보 계산이 아직 안 끝났으면 true (sections는 빈 배열). 끝났으면 빠짐
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record HomeResponse(
	Greeting greeting,
	Today today,
	List<HomeSection> sections,
	HomeSection community,
	Boolean preparing
) {
	public record Greeting(String nickname, int ratingCount) {
	}

	public record Today(LocalDate date, List<RecItem> items) {
	}
}
