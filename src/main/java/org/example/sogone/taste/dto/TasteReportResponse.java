package org.example.sogone.taste.dto;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 취향 리포트 (요청할 때 계산). 단계에 따라 들어 있는 필드가 다르다.
 * LOCKED: ratingCount·nextLevel / BASIC: + 별점 분포·장르 Top 5·최애 아티스트 / DETAILED: + 연대·태그·keyword
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TasteReportResponse(
	Level level,
	int ratingCount,
	NextLevel nextLevel,
	ScoreDistribution scoreDistribution,
	List<GenreRatio> topGenres,
	List<DecadeRatio> decades,
	List<TagCount> topTags,
	List<ArtistStat> topArtists,
	String keyword,
	Instant computedAt
) {
	public enum Level {
		LOCKED, BASIC, DETAILED
	}

	public enum Tendency {
		GENEROUS, BALANCED, STRICT
	}

	public record NextLevel(Level level, int requiredCount, int remaining) {
	}

	/**
	 * @param histogram 점수 1~10(★0.5~5.0)별 개수
	 * @param average   화면값 평균 (★, 소수 한 자리)
	 */
	public record ScoreDistribution(List<Integer> histogram, Double average, Tendency tendency) {
	}

	public record GenreRatio(Genre genre, double ratio) {
	}

	public record Genre(Long id, String name) {
	}

	public record DecadeRatio(int decade, double ratio) {
	}

	public record TagCount(Tag tag, int count) {
	}

	public record Tag(Long id, String name) {
	}

	public record ArtistStat(Artist artist, int ratingCount, Double average) {
	}

	public record Artist(String appleId, String name, String artworkUrl) {
	}
}
