package org.example.sogone.music.dto.genre;

/** 장르의 곡 정렬 */
public enum GenreTrackSort {
	POPULAR,    // 이번 주 평가 수 (track_weekly_stats)
	TOP_RATED,  // 평균 별점 (평가 10개 이상만)
	LATEST      // 발매일
}
