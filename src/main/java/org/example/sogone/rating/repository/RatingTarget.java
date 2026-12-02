package org.example.sogone.rating.repository;

/**
 * 평가 대상 (곡·앨범). 평가 API는 두 대상의 모양이 같아서(API 문서 6장) 테이블·컬럼 이름만 바꿔 같은 SQL을 쓴다.
 * 이 값들은 코드 안의 상수라 SQL에 이어 붙여도 안전하다
 */
public enum RatingTarget {
	TRACK("track_ratings", "track_id", "track_rating_id", "tracks"),
	ALBUM("album_ratings", "album_id", "album_rating_id", "albums");

	public final String ratingTable;     // 평가 테이블
	public final String targetColumn;    // 평가 테이블의 대상 id 컬럼
	public final String likeColumn;      // review_likes의 평가 id 컬럼
	public final String catalogTable;    // 대상(곡·앨범) 테이블

	RatingTarget(String ratingTable, String targetColumn, String likeColumn, String catalogTable) {
		this.ratingTable = ratingTable;
		this.targetColumn = targetColumn;
		this.likeColumn = likeColumn;
		this.catalogTable = catalogTable;
	}
}
